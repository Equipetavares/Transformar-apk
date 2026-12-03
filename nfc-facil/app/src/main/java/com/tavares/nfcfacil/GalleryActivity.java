package com.tavares.nfcfacil;

import android.app.*;
import android.os.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

public class GalleryActivity extends Activity {
    private NfcAdapter galleryReader;
    private static final int IMPORT=100, BACKUP=101, RESTORE=102;
    private static final int INK=0xff123a4a, GREEN=0xff007060;
    private final ExecutorService io=Executors.newSingleThreadExecutor(), thumbs=Executors.newFixedThreadPool(2);
    private final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<String,Bitmap>(16*1024*1024){
        @Override protected int sizeOf(String key,Bitmap b){return b.getByteCount();}
    };
    private File root; private Spinner albums; private GridView grid; private TextView info;
    private LinearLayout controls; private boolean busy=false;
    private String current="Todas as fotos", importAlbum="Geral";
    private final ArrayList<File> photos=new ArrayList<>();
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(INK);return t;}
    private Button button(LinearLayout p,String label,Runnable run){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(v->{if(!busy)run.run();});p.addView(b,new LinearLayout.LayoutParams(-1,dp(48)));return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        root=new File(getFilesDir(),"gallery");root.mkdirs();new File(root,"Geral").mkdirs();
        if(state!=null){current=state.getString("album","Todas as fotos");importAlbum=state.getString("import","Geral");}
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(dp(16),dp(12),dp(16),dp(8));layout.setBackgroundColor(0xfff7fafa);
        setContentView(layout);
        if(Build.VERSION.SDK_INT>=35){
            layout.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(dp(16)+b.left,dp(12)+b.top,dp(16)+b.right,dp(8)+b.bottom);return i;});layout.requestApplyInsets();
        }
        TextView title=text("Minha galeria",27);title.setTypeface(null,Typeface.BOLD);layout.addView(title);
        layout.addView(text("Tavares NFC • Fotos privadas no aparelho",14));
        controls=new LinearLayout(this);controls.setOrientation(1);layout.addView(controls);
        button(controls,"Voltar para NFC",()->finish());
        button(controls,"+ Criar álbum",()->newAlbum());
        albums=new Spinner(this);controls.addView(albums,new LinearLayout.LayoutParams(-1,dp(45)));
        button(controls,"+ Adicionar fotos",()->choosePhotos());
        LinearLayout backupRow=new LinearLayout(this);controls.addView(backupRow);
        Button save=new Button(this), restore=new Button(this);save.setText("Salvar backup");restore.setText("Restaurar backup");save.setAllCaps(false);restore.setAllCaps(false);
        backupRow.addView(save,new LinearLayout.LayoutParams(0,dp(48),1));backupRow.addView(restore,new LinearLayout.LayoutParams(0,dp(48),1));
        save.setOnClickListener(v->{if(!busy)backupPicker();});restore.setOnClickListener(v->{if(!busy)restorePicker();});
        info=text("",14);layout.addView(info);
        grid=new GridView(this);grid.setNumColumns(3);grid.setHorizontalSpacing(dp(5));grid.setVerticalSpacing(dp(5));grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        layout.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        grid.setOnItemClickListener((p,v,pos,id)->{if(!busy&&pos<photos.size())viewPhoto(photos.get(pos));});
        refreshAlbums();
    }
    @Override protected void onResume(){
        super.onResume();
        galleryReader=NfcAdapter.getDefaultAdapter(this);
        if(galleryReader!=null){
            try{
                galleryReader.enableReaderMode(this,tag->{},
                    MainActivity.POLL_FLAGS|NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,null);
            }catch(RuntimeException ignored){galleryReader=null;}
        }
    }
    @Override protected void onPause(){
        if(galleryReader!=null){
            try{galleryReader.disableReaderMode(this);}catch(RuntimeException ignored){}
            galleryReader=null;
        }
        super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("album",current);b.putString("import",importAlbum);}
    private File[] directories(){File[] a=root.listFiles(File::isDirectory);if(a==null)return new File[0];Arrays.sort(a,Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));return a;}
    private File[] images(File dir){File[] a=dir.listFiles(f->f.isFile()&&!f.getName().startsWith("."));return a==null?new File[0]:a;}
    private void refreshAlbums(){
        ArrayList<String> names=new ArrayList<>();names.add("Todas as fotos");for(File f:directories())names.add(f.getName());
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        albums.setAdapter(a);int p=names.indexOf(current);albums.setSelection(Math.max(0,p));
        albums.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){current=names.get(pos);refreshPhotos();}
        });if(p<0)current=names.get(0);refreshPhotos();
    }
    private void refreshPhotos(){
        photos.clear();for(File dir:directories())if(current.equals("Todas as fotos")||current.equals(dir.getName()))Collections.addAll(photos,images(dir));
        photos.sort((a,b)->Long.compare(b.lastModified(),a.lastModified()));
        grid.setAdapter(new PhotoAdapter());if(!busy)info.setText(photos.size()+" foto(s) • Toque para ampliar");
    }
    private boolean safeName(String s){return s!=null&&!s.isEmpty()&&!s.equals(".")&&!s.equals("..")&&!s.startsWith(".")&&!s.contains("/")&&!s.contains("\\")&&s.length()<=120&&!s.matches(".*[\\p{Cntrl}].*");}
    private void newAlbum(){
        EditText e=new EditText(this);e.setSingleLine();e.setHint("Ex.: Família, viagens, trabalho");
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Novo álbum").setView(e).setNegativeButton("Cancelar",null).setPositiveButton("Criar",null).create();
        d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{String n=e.getText().toString().trim();if(!safeName(n)||n.equalsIgnoreCase("Todas as fotos")||n.length()>60){e.setError("Use um nome válido de até 60 caracteres");return;}File f=new File(root,n);if(!f.isDirectory()&&!f.mkdir()){e.setError("Não foi possível criar o álbum");return;}current=n;d.dismiss();refreshAlbums();}));d.show();
    }
    private void choosePhotos(){
        importAlbum=current.equals("Todas as fotos")?"Geral":current;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        startActivityForResult(i,IMPORT);
    }
    private void backupPicker(){
        new AlertDialog.Builder(this).setTitle("Salvar cópia da galeria").setMessage("O backup contém suas fotos originais em um ZIP sem senha. Escolha um local seguro, como Drive, se disponível. Não há sincronização automática.").setNegativeButton("Cancelar",null).setPositiveButton("Escolher local",(d,w)->{
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Tavares-NFC-"+System.currentTimeMillis()+".zip");startActivityForResult(i,BACKUP);
        }).show();
    }
    private void restorePicker(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,RESTORE);
    }
    @Override protected void onActivityResult(int req,int code,Intent data){
        super.onActivityResult(req,code,data);if(code!=RESULT_OK||data==null||busy)return;
        if(req==IMPORT){
            LinkedHashSet<Uri> uris=new LinkedHashSet<>();if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());if(data.getData()!=null)uris.add(data.getData());
            final File dir=new File(root,importAlbum);
            runJob("Importando fotos…",()->{int ok=0,fail=0;for(Uri u:uris){try{importPhoto(u,dir);ok++;}catch(Exception e){fail++;}}return ok+" importada(s), "+fail+" não importada(s).";});
        }else if(req==BACKUP&&data.getData()!=null){Uri u=data.getData();runJob("Salvando backup…",()->exportZip(u));}
        else if(req==RESTORE&&data.getData()!=null){Uri u=data.getData();runJob("Restaurando backup…",()->restoreZip(u));}
    }
    private interface Job{String run() throws Exception;}
    private void runJob(String label,Job job){
        if(busy)return;busy=true;info.setText(label);albums.setEnabled(false);
        io.execute(()->{String message;try{message=job.run();}catch(Exception e){message="Não concluído: "+(e.getMessage()==null?"erro de armazenamento":e.getMessage());}final String m=message;
            runOnUiThread(()->{if(isFinishing()||isDestroyed())return;busy=false;albums.setEnabled(true);refreshAlbums();info.post(()->info.setText(m));Toast.makeText(this,m,Toast.LENGTH_LONG).show();});});
    }
    private String displayName(Uri uri){
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()){String n=c.getString(0);if(n!=null){n=n.replaceAll("[/\\\\\\p{Cntrl}]","_");if(n.length()>75)n=n.substring(0,75);if(safeName(n))return n;}}}catch(Exception ignored){}
        return "foto";
    }
    private void importPhoto(Uri uri,File dir)throws Exception{
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Álbum indisponível");
        File dest=new File(dir,UUID.randomUUID()+"_"+displayName(uri));File tmp=File.createTempFile(".import-",".part",dir);
        try{try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){if(in==null)throw new IOException("Foto indisponível");copy(in,out);}
            if(!validImage(tmp))throw new IOException("Imagem não reconhecida");if(!tmp.renameTo(dest))throw new IOException("Não foi possível salvar a foto");
        }finally{tmp.delete();}
    }
    private boolean validImage(File f){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getAbsolutePath(),o);return o.outWidth>0&&o.outHeight>0;}
    private static void copy(InputStream in,OutputStream out)throws IOException{byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
    private String exportZip(Uri uri)throws Exception{
        int n=0;OutputStream raw=getContentResolver().openOutputStream(uri,"w");if(raw==null)throw new IOException("Destino indisponível");
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(raw))){
            for(File dir:directories()){zip.putNextEntry(new ZipEntry("TavaresNFC/"+dir.getName()+"/"));zip.closeEntry();
                for(File f:images(dir)){ZipEntry entry=new ZipEntry("TavaresNFC/"+dir.getName()+"/"+f.getName());entry.setTime(f.lastModified());zip.putNextEntry(entry);try(InputStream in=new FileInputStream(f)){copy(in,zip);}zip.closeEntry();n++;}}
        }return "Backup salvo: "+n+" foto(s). Confira o envio no provedor escolhido.";
    }
    private String restoreZip(Uri uri)throws Exception{
        int restored=0,skipped=0;InputStream raw=getContentResolver().openInputStream(uri);if(raw==null)throw new IOException("Arquivo indisponível");
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(raw))){ZipEntry entry;while((entry=zip.getNextEntry())!=null){
            String[] p=entry.getName().split("/",-1);
            if(p.length!=3||!p[0].equals("TavaresNFC")||!safeName(p[1])||p[1].equalsIgnoreCase("Todas as fotos"))throw new IOException("Backup inválido; itens anteriores podem ter sido restaurados");
            File dir=new File(root,p[1]);if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Álbum indisponível");
            if(entry.isDirectory()&&p[2].isEmpty()){zip.closeEntry();continue;}
            if(entry.isDirectory()||!safeName(p[2]))throw new IOException("Nome inválido no backup");
            File dest=new File(dir,p[2]);if(dest.exists()){skipped++;zip.closeEntry();continue;}
            File tmp=File.createTempFile(".restore-",".part",dir);
            try{try(OutputStream out=new FileOutputStream(tmp)){copy(zip,out);}if(!validImage(tmp))throw new IOException("Imagem inválida no backup");if(!tmp.renameTo(dest))throw new IOException("Erro ao restaurar");if(entry.getTime()>0)dest.setLastModified(entry.getTime());restored++;}finally{tmp.delete();}
            zip.closeEntry();
        }}return restored+" restaurada(s), "+skipped+" já existente(s).";
    }
    private Bitmap sampled(File f,int max){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getAbsolutePath(),o);int size=1;while(Math.max(o.outWidth,o.outHeight)/size>max*2)size*=2;o.inJustDecodeBounds=false;o.inSampleSize=size;return BitmapFactory.decodeFile(f.getAbsolutePath(),o);}
    private class PhotoAdapter extends BaseAdapter{
        public int getCount(){return photos.size();}public Object getItem(int p){return photos.get(p);}public long getItemId(int p){return p;}
        public View getView(int p,View old,android.view.ViewGroup parent){
            ImageView v=old instanceof ImageView?(ImageView)old:new ImageView(GalleryActivity.this);int side=Math.max(dp(75),(getResources().getDisplayMetrics().widthPixels-dp(48))/3);
            v.setLayoutParams(new AbsListView.LayoutParams(-1,side));v.setScaleType(ImageView.ScaleType.CENTER_CROP);v.setBackgroundColor(0xffdbe8e8);
            File f=photos.get(p);String key=f.getAbsolutePath();v.setTag(key);v.setContentDescription(f.getName());Bitmap b=cache.get(key);v.setImageBitmap(b);
            if(b==null&&!thumbs.isShutdown())thumbs.execute(()->{Bitmap image=sampled(f,side);if(image!=null){cache.put(key,image);runOnUiThread(()->{if(key.equals(v.getTag()))v.setImageBitmap(image);});}});return v;
        }
    }
    private void viewPhoto(File f){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        panel.addView(image,new LinearLayout.LayoutParams(-1,Math.min(getResources().getDisplayMetrics().heightPixels/2,dp(480))));
        String name=f.getName();int p=name.indexOf('_');if(p>=0)name=name.substring(p+1);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(name).setView(panel).setPositiveButton("Fechar",null).setNeutralButton("Mover",(a,b)->movePhoto(f)).setNegativeButton("Excluir",(a,b)->confirmDelete(f)).create();d.show();
        thumbs.execute(()->{Bitmap b=sampled(f,1200);runOnUiThread(()->{if(d.isShowing())image.setImageBitmap(b);});});
    }
    private void movePhoto(File f){
        ArrayList<String> names=new ArrayList<>();for(File dir:directories())if(!dir.equals(f.getParentFile()))names.add(dir.getName());
        if(names.isEmpty()){Toast.makeText(this,"Crie outro álbum primeiro.",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle("Mover para álbum").setItems(names.toArray(new String[0]),(d,w)->{File target=new File(new File(root,names.get(w)),f.getName());if(!target.exists()&&f.renameTo(target)){cache.remove(f.getAbsolutePath());refreshPhotos();}else Toast.makeText(this,"Não foi possível mover.",Toast.LENGTH_SHORT).show();}).show();
    }
    private void confirmDelete(File f){new AlertDialog.Builder(this).setTitle("Excluir esta cópia?").setMessage("Remove a foto apenas da galeria Tavares NFC.").setNegativeButton("Cancelar",null).setPositiveButton("Excluir",(d,w)->{if(f.delete()){cache.remove(f.getAbsolutePath());refreshPhotos();}else Toast.makeText(this,"Não foi possível excluir.",Toast.LENGTH_SHORT).show();}).show();}
    @Override public void onBackPressed(){if(busy){Toast.makeText(this,"Há uma operação de fotos em andamento.",Toast.LENGTH_SHORT).show();return;}super.onBackPressed();}
    @Override protected void onDestroy(){super.onDestroy();io.shutdown();thumbs.shutdown();}
}
