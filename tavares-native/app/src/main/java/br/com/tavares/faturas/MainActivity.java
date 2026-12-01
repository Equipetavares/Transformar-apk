package br.com.tavares.faturas;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
 private final int GOLD=0xffffc400, BLACK=0xff151515, GRAY=0xffe8e8e8;
 private final String CNPJ="70.240.971/0001-94", VALOR="R$ 5.600,00";
 private android.content.SharedPreferences prefs;
 private LinearLayout body;
 private EditText nf,cliente,doc,end,email;
 private TextView venc,auto;
 private Calendar due;
 private File pending;
 private Bitmap logo;
 private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 private String fmt(Date d,String p){return new SimpleDateFormat(p,new Locale("pt","BR")).format(d);}
 private String get(String k){return prefs.getString(k,"");}
 private String issuer(){return "70.240.971 THIAGO DE OLIVEIRA TAVARES";}
 private String issuerAddress(){return "Rua Francisca Beralde Paolini, 19, Anexo B, Caximba, Curitiba/PR, CEP 81495-010";}
 private String issuerEmail(){return prefs.getString("email","equipe.tavarez@gmail.com");}
 private File folder(){File f=new File(getFilesDir(),"faturas");f.mkdirs();return f;}
 @Override public void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("dados",MODE_PRIVATE);logo=BitmapFactory.decodeResource(getResources(),R.drawable.logo);getWindow().setStatusBarColor(BLACK);getWindow().setNavigationBarColor(BLACK); home(); if(!prefs.getBoolean("configured",false)) settings();}
 private TextView text(String s,int size,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(BLACK);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
 private void init(String title){
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(20),dp(16),dp(20),dp(24));body.setBackgroundColor(0xfffafafa);scroll.addView(body);setContentView(scroll);
  ImageView im=new ImageView(this);im.setImageBitmap(logo);im.setScaleType(ImageView.ScaleType.FIT_CENTER);body.addView(im,new LinearLayout.LayoutParams(-1,dp(90)));
  TextView t=text(title,24,true);body.addView(t);t.setPadding(0,dp(12),0,dp(8));
 }
 private void label(String s){TextView t=text(s,14,true);t.setPadding(0,dp(12),0,dp(2));body.addView(t);}
 private EditText input(String title,String value,int max,int type){
  label(title);EditText e=new EditText(this);e.setSingleLine(true);e.setTextSize(16);e.setTextColor(BLACK);e.setInputType(type);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});e.setText(value);body.addView(e,new LinearLayout.LayoutParams(-1,dp(48)));return e;
 }
 private void btn(String s,Runnable action,boolean primary){
  Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextColor(BLACK);b.setBackgroundTintList(ColorStateList.valueOf(primary?GOLD:GRAY));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(52));p.topMargin=dp(9);body.addView(b,p);b.setOnClickListener(v->action.run());
 }
 private void note(String s){TextView t=text(s,14,false);t.setPadding(0,dp(8),0,dp(8));body.addView(t);}
 private String val(EditText e){return e.getText().toString().trim();}
 private void home(){
  init("Nova fatura");note("Valor mensal fixo: "+VALOR+"  •  PIX CNPJ");
  auto=text("",14,true);body.addView(auto); refreshDates();
  nf=input("Número da NFS-e *","",24,InputType.TYPE_CLASS_TEXT);
  cliente=input("Razão social / nome do contratante *",get("lastName"),120,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
  doc=input("CNPJ / CPF do contratante *",get("lastDoc"),24,InputType.TYPE_CLASS_TEXT);
  end=input("Endereço do contratante",get("lastAddress"),150,InputType.TYPE_CLASS_TEXT);
  email=input("E-mail do contratante",get("lastEmail"),80,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
  label("Vencimento *");due=null;venc=text("Selecionar data",17,true);venc.setPadding(dp(12),dp(13),dp(12),dp(13));venc.setBackgroundColor(GRAY);body.addView(venc);venc.setOnClickListener(v->pickDate());
  btn("Emitir fatura em PDF",()->issue(),true);
  btn("Histórico de faturas",()->history(),false);btn("Configurar dados do prestador",()->settings(),false);
  note("Documento comercial sem valor fiscal. Emita a NFS-e separadamente no portal nacional.");
 }
 private void refreshDates(){if(auto!=null){Date d=new Date();auto.setText("Emissão: "+fmt(d,"dd/MM/yyyy")+"   •   Competência: "+fmt(d,"MM/yyyy"));}}
 @Override protected void onResume(){super.onResume();refreshDates();}
 private void pickDate(){Calendar c=due==null?Calendar.getInstance():due;new DatePickerDialog(this,(v,y,m,d)->{due=Calendar.getInstance();due.clear();due.set(y,m,d);venc.setText(fmt(due.getTime(),"dd/MM/yyyy"));},c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show();}
 private void settings(){
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(20),0,dp(20),0);
  String[] labels={"Razão social do favorecido","Endereço comercial (CCMEI)","E-mail","Telefone (opcional)"};String[] values={issuer(),issuerAddress(),issuerEmail(),get("phone")};String[] keys={"issuer","address","email","phone"};EditText[] edits=new EditText[4];
  for(int i=0;i<4;i++){panel.addView(text(labels[i],13,true));edits[i]=new EditText(this);edits[i].setSingleLine(true);edits[i].setFilters(new InputFilter[]{new InputFilter.LengthFilter(i==1?150:100)});edits[i].setText(values[i]);if(i<2)edits[i].setEnabled(false);panel.addView(edits[i]);}
  ScrollView s=new ScrollView(this);s.addView(panel);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Dados fixos do prestador").setMessage("Dados do prestador conforme CCMEI. Confirme se o CNPJ "+CNPJ+" está cadastrado como chave PIX. Os demais dados ficam somente no seu aparelho.").setView(s).setPositiveButton("Salvar",null).setNegativeButton("Voltar",null).create();
  dialog.setOnShowListener(v->dialog.getButton(-1).setOnClickListener(w->{if(val(edits[0]).isEmpty()){edits[0].setError("Obrigatório");return;}android.content.SharedPreferences.Editor ed=prefs.edit();for(int i=2;i<4;i++)ed.putString(keys[i],val(edits[i]));if(ed.putBoolean("configured",true).commit()){dialog.dismiss();}else toast("Falha ao salvar configuração.");}));dialog.show();
 }
 private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 private JSONArray records(){try{return new JSONArray(prefs.getString("history","[]"));}catch(Exception e){return new JSONArray();}}
 private void issue(){
  if(!prefs.getBoolean("configured",false)){settings();return;}
  if(val(nf).isEmpty()){nf.setError("Informe a NFS-e");return;}
  if(val(cliente).isEmpty()){cliente.setError("Informe o contratante");return;}
  if(val(doc).isEmpty()){doc.setError("Informe CPF ou CNPJ");return;}
  if(due==null){toast("Selecione o vencimento.");return;}
  new AlertDialog.Builder(this).setTitle("Confirmar emissão").setMessage("NFS-e "+val(nf)+"\n"+val(cliente)+"\n"+VALOR+"\nVencimento: "+fmt(due.getTime(),"dd/MM/yyyy")).setNegativeButton("Cancelar",null).setPositiveButton("Emitir",(d,w)->generate()).show();
 }
 private void generate(){
  File f=null;
  try{
   Date now=new Date();long seq=prefs.getLong("seq",0)+1;
   String id="FAT-"+fmt(now,"yyyy")+"-"+String.format(Locale.US,"%06d",seq)+"-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.US);
   JSONObject r=new JSONObject();r.put("id",id);r.put("nf",val(nf));r.put("client",val(cliente));r.put("doc",val(doc));r.put("address",val(end));r.put("email",val(email));r.put("date",fmt(now,"dd/MM/yyyy"));r.put("month",fmt(now,"MM/yyyy"));r.put("due",fmt(due.getTime(),"dd/MM/yyyy"));
   f=new File(folder(),id+".pdf");makePdf(r,f);JSONArray a=records();a.put(r);
   if(!prefs.edit().putLong("seq",seq).putString("history",a.toString()).putString("lastName",val(cliente)).putString("lastDoc",val(doc)).putString("lastAddress",val(end)).putString("lastEmail",val(email)).commit())throw new IOException("Não foi possível salvar histórico.");
   File saved=f;home();new AlertDialog.Builder(this).setTitle("Fatura emitida").setMessage(id+"\n"+VALOR).setPositiveButton("Compartilhar PDF",(d,w)->share(saved)).setNeutralButton("Salvar PDF",(d,w)->export(saved)).setNegativeButton("Fechar",null).show();
  }catch(Exception e){if(f!=null)f.delete();toast("Erro ao emitir: "+e.getMessage());}
 }
 private void history(){
  init("Histórico de faturas");btn("Voltar / nova fatura",()->home(),true);JSONArray a=records();note(a.length()+" fatura(s) emitida(s)");
  for(int i=a.length()-1;i>=0;i--){JSONObject r=a.optJSONObject(i);if(r==null)continue;String id=r.optString("id");File f=new File(folder(),id+".pdf");label(id);note(r.optString("client")+" • NFS-e "+r.optString("nf")+"\nEmissão "+r.optString("date")+" • Vencimento "+r.optString("due")+" • "+VALOR);
   btn("Abrir / compartilhar / salvar",()->new AlertDialog.Builder(this).setTitle(id).setItems(new String[]{"Abrir PDF","Compartilhar PDF","Salvar cópia"},(d,w)->{if(w==0)open(f);else if(w==1)share(f);else export(f);}).show(),false);
  }
 }
 private Uri uri(File f){return FileProvider.getUriForFile(this,getPackageName()+".files",f);}
 private boolean exists(File f){if(!f.isFile()){toast("Arquivo indisponível.");return false;}return true;}
 private void share(File f){if(!exists(f))return;Intent i=new Intent(Intent.ACTION_SEND);i.setType("application/pdf");i.putExtra(Intent.EXTRA_STREAM,uri(f));i.setClipData(ClipData.newRawUri("Fatura",uri(f)));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Enviar fatura"));}
 private void open(File f){if(!exists(f))return;Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri(f),"application/pdf");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(i);}catch(ActivityNotFoundException e){toast("Nenhum leitor PDF instalado. Use compartilhar ou salvar.");}}
 private void export(File f){if(!exists(f))return;pending=f;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/pdf");i.putExtra(Intent.EXTRA_TITLE,f.getName());startActivityForResult(i,77);}
 @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==77&&result==RESULT_OK&&pending!=null&&data!=null){try(InputStream in=new FileInputStream(pending);OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("Destino indisponível");byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);toast("PDF salvo.");}catch(Exception e){toast("Erro ao salvar: "+e.getMessage());}}pending=null;}
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 private void rect(Canvas c,float x,float y,float w,float h,int color){p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawRect(x,y,x+w,y+h,p);}
 private void line(Canvas c,float x,float y,float w){p.setColor(0xffc5c5c5);p.setStrokeWidth(.6f);c.drawLine(x,y,x+w,y,p);}
 private void txt(Canvas c,String s,float x,float y,float size,boolean bold){p.setColor(BLACK);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));p.setTextSize(size);c.drawText(s,x,y,p);}
 private void right(Canvas c,String s,float x,float y,float size,boolean bold){p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));p.setTextSize(size);txt(c,s,x-p.measureText(s),y,size,bold);}
 private void wrap(Canvas c,String s,int x,int top,int width,float size,boolean bold,int maxLines){TextPaint t=new TextPaint(Paint.ANTI_ALIAS_FLAG);t.setColor(BLACK);t.setTextSize(size);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));StaticLayout l=StaticLayout.Builder.obtain(s,0,s.length(),t,width).setIncludePad(false).setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build();c.save();c.translate(x,top);l.draw(c);c.restore();}
 private void section(Canvas c,int y,int h,String title){rect(c,24,y,547,h,0xfffdfdfd);p.setColor(0xffbcbcbc);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.7f);c.drawRect(24,y,571,y+h,p);p.setStyle(Paint.Style.FILL);rect(c,24,y,547,22,GRAY);rect(c,24,y,284,22,GOLD);txt(c,title,34,y+15,11,true);}
 private void makePdf(JSONObject r,File f)throws Exception{
  PdfDocument pdf=new PdfDocument();
  try{
   PdfDocument.Page pg=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,1).create());Canvas c=pg.getCanvas();c.drawColor(Color.WHITE);
   c.drawBitmap(logo,null,new RectF(30,29,271,100),p);rect(c,283,31,2,65,GOLD);txt(c,"FATURA DE",296,51,19,true);txt(c,"PRESTAÇÃO DE SERVIÇOS",296,74,14,true);txt(c,"Documento comercial",296,92,10,false);
   rect(c,24,108,547,5,GOLD);rect(c,478,108,93,5,BLACK);
   txt(c,r.getString("id"),30,130,12,true);right(c,"Emissão: "+r.getString("date"),565,130,11,false);
   section(c,143,126,"DADOS DO PRESTADOR");
   txt(c,"Tavares Soluções Administrativas",34,180,12,true);wrap(c,"Razão social: "+issuer(),34,187,527,10,false,2);
   txt(c,"CNPJ: "+CNPJ+"  |  Microempreendedor Individual (MEI)",34,216,10,false);wrap(c,"Endereço: "+issuerAddress(),34,222,527,10,false,2);
   wrap(c,"E-mail: "+issuerEmail()+(get("phone").isEmpty()?"":"   •   Telefone: "+get("phone")),34,248,527,9,false,2);
   section(c,280,112,"DADOS DO CONTRATANTE");
   wrap(c,"Razão social: "+r.getString("client"),34,308,527,10,true,2);
   txt(c,"CNPJ/CPF: "+r.getString("doc"),34,342,10,false);wrap(c,"Endereço: "+r.getString("address"),34,349,527,10,false,2);wrap(c,"E-mail: "+r.getString("email"),34,375,527,9,false,1);
   section(c,403,131,"DESCRIÇÃO DOS SERVIÇOS");
   rect(c,34,434,527,27,0xffeeeeee);wrap(c,"Prestação mensal de serviços de armazenamento, depósito e guarda de bens.",42,440,510,11,true,2);
   txt(c,"Código de Tributação Nacional: 11.04.01",34,477,10,false);txt(c,"Local da prestação: Fazenda Rio Grande/PR",34,492,10,false);
   txt(c,"NFS-e nº: "+r.getString("nf"),34,507,10,true);txt(c,"Competência: "+r.getString("month"),34,523,10,true);right(c,"Vencimento: "+r.getString("due"),561,523,10,true);
   section(c,545,108,"VALORES");
   txt(c,"Valor mensal dos serviços",38,582,11,false);right(c,VALOR,557,582,11,false);line(c,34,588,527);
   txt(c,"Descontos",38,604,11,false);right(c,"R$ 0,00",557,604,11,false);
   rect(c,34,612,527,31,GOLD);txt(c,"VALOR TOTAL A PAGAR",42,632,12,true);right(c,VALOR,550,633,18,true);
   section(c,664,110,"FORMA DE PAGAMENTO");
   rect(c,34,695,527,69,0xfffff7dc);txt(c,"PIX",44,724,20,true);rect(c,93,703,2,50,GOLD);
   txt(c,"Chave PIX (CNPJ): "+CNPJ,105,713,11,true);txt(c,"Favorecido / razão social recebedora:",105,730,10,true);wrap(c,issuer(),105,737,446,10,false,2);
   wrap(c,"Documento comercial sem valor fiscal, vinculado à NFS-e indicada. Não substitui a nota fiscal.",30,791,535,9,false,2);
   rect(c,24,817,547,5,GOLD);rect(c,478,817,93,5,BLACK);
   pdf.finishPage(pg);try(FileOutputStream o=new FileOutputStream(f)){pdf.writeTo(o);}
  }finally{pdf.close();}
 }
}
