package com.tavares.nfcfacil;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.nfc.*;
import android.nfc.tech.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.Arrays;

public class MainActivity extends Activity {
    private NfcAdapter adapter;
    private EditText input;
    private Spinner kind;
    private TextView status, result, counter;
    private CheckBox batch;
    private enum Action { READ, WRITE, ERASE, DETECT }
    static final int POLL_FLAGS = NfcAdapter.FLAG_READER_NFC_A
        | NfcAdapter.FLAG_READER_NFC_B | NfcAdapter.FLAG_READER_NFC_F
        | NfcAdapter.FLAG_READER_NFC_V | NfcAdapter.FLAG_READER_NFC_BARCODE
        | NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS;
    private static final long WAIT_MS=45000;
    private static final class Scan {
        final Action action;
        final NdefMessage message;
        final boolean batch;
        final java.util.HashSet<String> completed=new java.util.HashSet<>();
        String verifyUid;
        Scan(Action action,NdefMessage message,boolean batch){
            this.action=action;this.message=message;this.batch=batch;
        }
    }
    // The main thread owns operations; the NFC callback snapshots the armed operation.
    private volatile Scan scan;
    private boolean busy, resumed, readerActive, rawReader, receiverRegistered;
    private int readerGeneration;
    private int count, detections;
    private TextView radioState, diagnostic;
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable timeout=()->{
        if(scan==null||busy)return;
        boolean verification=scan.verifyUid!=null;
        finishScan();
        status.setText(verification
            ?"A gravação não foi confirmada. Toque em Ler NFC e confira o conteúdo."
            :"Nenhum chip detectado. Retire a capa, afaste o chip e aproxime-o de novo pela traseira. Se não funcionar, toque em Testar detecção.");
    };
    private final BroadcastReceiver nfcState=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            refreshRadio();
            if(!resumed||adapter==null)return;
            if(adapter.isEnabled()){
                if(!ensureReader(scan!=null&&scan.action==Action.DETECT)){
                    status.setText("Não foi possível iniciar o leitor NFC.");
                }
            }else{
                if(scan!=null){
                    finishScan();
                    status.setText("NFC desligado. Ative-o e escolha a operação novamente.");
                }
                stopReader();
            }
        }
    };
    private String tagInfo(Tag t){
        StringBuilder id=new StringBuilder();
        byte[] uid=t.getId();
        if(uid!=null)for(byte b:uid)id.append(String.format(java.util.Locale.US,"%02X",b&255));
        return "UID: "+id+"\nTecnologias: "+Arrays.toString(t.getTechList()).replace("android.nfc.tech.","");
    }
    private void refreshRadio(){
        if(radioState!=null)radioState.setText("NFC: "+(adapter==null?"não disponível neste aparelho":adapter.isEnabled()?"ATIVADO":"DESATIVADO")+" | "+Build.MANUFACTURER+" "+Build.MODEL+" | Android "+Build.VERSION.RELEASE);
    }
    private static final int INK=Color.rgb(18,58,74), GREEN=Color.rgb(0,112,96);
    private int dp(int n){ return Math.round(n*getResources().getDisplayMetrics().density); }
    private TextView text(String s,int size,int color){
        TextView v=new TextView(this); v.setText(s); v.setTextSize(size); v.setTextColor(color);
        v.setPadding(0,dp(7),0,dp(7)); return v;
    }
    private Button button(LinearLayout root,String label,Runnable action){
        Button b=new Button(this); b.setText(label); b.setAllCaps(false); b.setTextSize(16);
        b.setOnClickListener(v->action.run()); root.addView(b,new LinearLayout.LayoutParams(-1,dp(53))); return b;
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        if(Build.VERSION.SDK_INT>=35) getWindow().setDecorFitsSystemWindows(false);
        adapter=NfcAdapter.getDefaultAdapter(this);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(dp(22),dp(24),dp(22),dp(24));
        root.setBackgroundColor(Color.rgb(247,250,250)); scroll.addView(root); setContentView(scroll);
        if(Build.VERSION.SDK_INT>=35) {
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom); return insets;
            });
            scroll.requestApplyInsets();
        }
        TextView heading=text("Tavares NFC",32,INK); heading.setTypeface(null,Typeface.BOLD); root.addView(heading);
        button(root,"Minha galeria de fotos",()->{if(!busy)startActivity(new Intent(this,GalleryActivity.class));}).setTextColor(GREEN);
        radioState=text("",14,GREEN);root.addView(radioState);refreshRadio();
        button(root,"Configurações NFC do celular",this::openNfcSettings);
        root.addView(text("Escolha Ler ou Gravar antes de aproximar o chip. Para abrir o link gravado, saia do app e aproxime o chip de novo.",16,INK));
        root.addView(text("1. O que deseja gravar?",17,INK));
        kind=new Spinner(this);
        String[] types={"Link / site / cartão digital","Avaliações Google","WhatsApp","Instagram","Texto livre"};
        ArrayAdapter<String> choices=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,types);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        kind.setAdapter(choices); root.addView(kind,new LinearLayout.LayoutParams(-1,dp(52)));
        root.addView(text("2. Informe o conteúdo",17,INK));
        input=new EditText(this); input.setTextSize(17); input.setSingleLine(false); input.setMinLines(2);
        input.setHint("https://..."); root.addView(input,new LinearLayout.LayoutParams(-1,-2));
        batch=new CheckBox(this); batch.setText("Gravar vários chips com o mesmo conteúdo"); root.addView(batch);
        counter=text("Gravados e verificados nesta sessão: 0",14,GREEN); root.addView(counter);
        button(root,"3. Gravar NFC",this::armWrite).setTextColor(GREEN);
        button(root,"Ler NFC",()->arm(Action.READ,null,false));
        button(root,"Testar detecção do chip",()->arm(Action.DETECT,null,false));
        status=text("Pronto. Escolha uma operação.",17,GREEN);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setTypeface(null,Typeface.BOLD);root.addView(status);
        button(root,"Apagar conteúdo",()->new AlertDialog.Builder(this).setTitle("Apagar chip?")
          .setMessage("O conteúdo do chip será substituído por um registro vazio. Aproxime somente o chip correto.")
          .setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(d,w)->arm(Action.ERASE,
             new NdefMessage(new NdefRecord(NdefRecord.TNF_EMPTY,null,null,null)),false)).show());
        button(root,"Cancelar operação",()->{
            if(busy){status.setText("A operação já começou. Mantenha o chip próximo.");return;}
            finishScan();status.setText("Operação cancelada.");
        });
        diagnostic=text("Detecções nesta sessão: 0",14,INK);diagnostic.setTextIsSelectable(true);root.addView(diagnostic);
        result=text("",15,INK); result.setTextIsSelectable(true); root.addView(result);
        button(root,"Copiar resultado",()->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("NFC",result.getText()));});
        kind.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
          public void onNothingSelected(android.widget.AdapterView<?> p){}
          public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){
            String[] hints={"https://...","Cole o link de avaliações do Google","5511999999999 ou https://wa.me/...","@perfil ou https://instagram.com/...","Digite o texto"};
            input.setHint(hints[pos]);
          }
        });
    }
    private void armWrite(){
        if(busy){status.setText("Aguarde a operação em andamento.");return;}
        finishScan();
        String s=input.getText().toString().trim(); int k=kind.getSelectedItemPosition();
        if(s.isEmpty()){input.setError("Preencha o conteúdo"); return;}
        try {
            NdefRecord rec;
            if(k==4) rec=NdefRecord.createTextRecord("pt",s);
            else {
                if(k==2 && !s.contains("://")){
                    s=s.replaceAll("[^0-9]","");
                    if(s.length()<8||s.length()>15) throw new IllegalArgumentException("Use o DDI e o número completo.");
                    s="https://wa.me/"+s;
                } else if(k==3 && !s.contains("://")){
                    s=s.replaceFirst("^@","");
                    if(!s.matches("[A-Za-z0-9._]+")) throw new IllegalArgumentException("Informe o perfil ou um link completo.");
                    s="https://www.instagram.com/"+s+"/";
                }
                rec=NdefRecord.createUri(WebLink.normalize(s));
            }
            arm(Action.WRITE,new NdefMessage(rec),batch.isChecked());
        }catch(IllegalArgumentException e){
            finishScan();
            input.setError(e.getMessage());
            status.setText("Link não gravado. Corrija o endereço no campo acima.");
        }
    }
    private void openNfcSettings(){
        if(busy)return;
        try{startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));}
        catch(ActivityNotFoundException e){startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));}
    }
    private void arm(Action action,NdefMessage message,boolean again){
        if(busy){status.setText("Aguarde a operação em andamento.");return;}
        finishScan();
        if(adapter==null){status.setText("Este aparelho não possui NFC compatível.");return;}
        if(!adapter.isEnabled()){status.setText("Ative o NFC nas configurações e tente novamente.");openNfcSettings();return;}
        if(!resumed)return;
        android.view.inputmethod.InputMethodManager keyboard=
            (android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(input.getWindowToken(),0);
        input.clearFocus();
        Scan next=new Scan(action,message,again);
        scan=next;
        result.setText("");
        status.setText("Aproxime o chip da traseira do celular. Se já estava encostado, afaste e aproxime de novo.");
        if(ensureReader(action==Action.DETECT))waitForTag();
        else{
            finishScan();
            status.setText("Não foi possível iniciar o leitor NFC. Volte ao app e tente novamente.");
        }
    }
    private boolean ensureReader(boolean raw){
        if(!resumed||adapter==null||!adapter.isEnabled())return false;
        if(readerActive&&rawReader==raw)return true;
        int nextGeneration=readerGeneration+1;
        int flags=POLL_FLAGS;
        // Raw detection is separate because it hides the NDEF technologies used for I/O.
        if(raw)flags|=NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK;
        try{
            adapter.enableReaderMode(this,tag->{
                Scan armed=scan;
                if(armed!=null)timer.post(()->{
                    if(readerGeneration==nextGeneration)acceptTag(armed,tag);
                });
            },flags,null);
            readerGeneration=nextGeneration;
            readerActive=true;
            rawReader=raw;
            return true;
        }catch(RuntimeException e){return false;}
    }
    private void waitForTag(){
        timer.removeCallbacks(timeout);
        timer.postDelayed(timeout,WAIT_MS);
    }
    private void finishScan(){
        // Keep reader mode active even when idle so the system cannot dispatch URLs.
        scan=null;
        timer.removeCallbacks(timeout);
    }
    private void stopReader(){
        readerGeneration++;
        if(readerActive){
            try{adapter.disableReaderMode(this);}catch(RuntimeException ignored){}
            readerActive=false;
        }
    }
    @Override protected void onResume(){
        super.onResume();resumed=true;refreshRadio();
        if(adapter!=null&&!receiverRegistered){
            IntentFilter filter=new IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(nfcState,filter,Context.RECEIVER_EXPORTED);
            else registerReceiver(nfcState,filter);
            receiverRegistered=true;
        }
        if(adapter!=null&&adapter.isEnabled()&&!ensureReader(false)){
            status.setText("Não foi possível iniciar o leitor NFC.");
        }
    }
    @Override protected void onPause(){
        resumed=false;
        if(scan!=null){
            finishScan();
            status.setText("Sessão interrompida. Escolha a operação novamente. Se estava gravando, leia o chip para conferir.");
        }
        stopReader();
        if(receiverRegistered){unregisterReceiver(nfcState);receiverRegistered=false;}
        super.onPause();
    }
    @Override protected void onDestroy(){timer.removeCallbacksAndMessages(null);worker.shutdown();super.onDestroy();}
    private void acceptTag(Scan current,Tag tag){
        if(!resumed||isFinishing()||isDestroyed()||scan!=current||busy)return;
        String details=tagInfo(tag);
        diagnostic.setText("Detecções nesta sessão: "+(++detections)+"\n"+details);
        byte[] id=tag.getId();
        String uid=id==null||id.length==0?null:Arrays.toString(id);
        boolean verifying=current.verifyUid!=null;
        if(verifying&&!current.verifyUid.equals(uid)){
            status.setText("Para confirmar, aproxime o mesmo chip que acabou de gravar.");
            waitForTag();return;
        }
        if(!verifying&&uid!=null&&current.batch&&current.completed.contains(uid)){
            status.setText("Este chip já foi gravado. Afaste-o e aproxime outro.");
            waitForTag();return;
        }
        busy=true;timer.removeCallbacks(timeout);
        status.setText("Chip detectado. Mantenha-o próximo.");
        worker.execute(()->processTag(current,tag,uid,details,verifying));
    }
    private void processTag(Scan current,Tag tag,String uid,String details,boolean verifying){
        String feedback,output=details;
        boolean ok=false,needsRetap=false;
        NdefMessage requested=current.message;
        try{
            Ndef ndef=Ndef.get(tag);
            switch(current.action){
                case DETECT:
                    feedback="Chip detectado. Para ver ou gravar o conteúdo, use Ler NFC ou Gravar NFC.";
                    break;
                case READ:
                    if(ndef==null){
                        feedback=NdefFormatable.get(tag)!=null
                            ?"Chip detectado, ainda sem formato NDEF. Você pode gravar um link nele."
                            :"Chip detectado, mas o Android não conseguiu ler conteúdo NDEF.";
                    }else{
                        try(Ndef connected=ndef){
                            connected.connect();
                            output+="\nTipo: "+connected.getType()+" | Capacidade: "+connected.getMaxSize()+" bytes | "
                                +(connected.isWritable()?"regravável":"somente leitura")+"\n"+describe(connected.getNdefMessage());
                        }
                        feedback="Leitura concluída.";
                    }
                    break;
                default:
                    if(ndef!=null){
                        try(Ndef connected=ndef){
                            connected.connect();
                            if(!verifying){
                                if(!connected.isWritable())throw new IOException("Chip somente leitura ou bloqueado.");
                                int capacity=connected.getMaxSize();
                                if(requested.toByteArray().length>capacity)
                                    throw new IOException("O conteúdo não cabe. Capacidade: "+capacity+" bytes.");
                                connected.writeNdefMessage(requested);
                            }
                            if(!requested.equals(connected.getNdefMessage()))
                                throw new IOException("Gravação não confirmada. Use Ler NFC antes de utilizar o chip.");
                        }
                        feedback=current.action==Action.ERASE?"Conteúdo apagado e verificado.":"NFC gravado e verificado!";
                        output+="\n"+describe(requested);
                    }else if(verifying){
                        throw new IOException("O Android ainda não conseguiu reler o chip. Use Ler NFC antes de utilizá-lo.");
                    }else{
                        NdefFormatable format=NdefFormatable.get(tag);
                        if(format==null)throw new IOException("Chip detectado, mas o Android não oferece gravação NDEF para ele. Para placas de links, use uma tag NDEF compatível, como NTAG213, 215 ou 216.");
                        if(current.action==Action.ERASE)throw new IOException("Este chip ainda não tem formato NDEF.");
                        try(NdefFormatable connected=format){
                            connected.connect();connected.format(requested);
                        }
                        needsRetap=uid!=null;
                        feedback=needsRetap
                            ?"Chip formatado. Afaste e aproxime o mesmo chip para confirmar a gravação."
                            :"Chip formatado, mas sem identificador para conferir automaticamente. Afaste-o e toque em Ler NFC.";
                    }
            }
            ok=!needsRetap&&(current.action!=Action.WRITE||ndef!=null);
        }catch(TagLostException e){
            feedback="Chip afastado cedo demais. Mantenha-o parado até a confirmação. Se tentou gravar, leia o chip antes de repetir.";
        }catch(Exception e){
            feedback="Falha NFC: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());
        }
        final boolean success=ok,retap=needsRetap;
        final String report=output,display=feedback;
        runOnUiThread(()->{
            busy=false;
            if(!resumed||scan!=current||isFinishing()||isDestroyed())return;
            result.setText(report);
            if(retap){
                current.verifyUid=uid;
                status.setText(display);
                waitForTag();
                return;
            }
            current.verifyUid=null;
            if(success&&current.action==Action.WRITE){
                if(uid!=null)current.completed.add(uid);
                counter.setText("Gravados e verificados nesta sessão: "+(++count));
            }
            if(success&&current.batch&&uid!=null){
                status.setText(display+" Afaste o chip e aproxime o próximo.");
                waitForTag();
            }else{
                finishScan();
                status.setText(display);
            }
        });
    }
    private String describe(NdefMessage message){
        if(message==null) return "Chip vazio.";
        StringBuilder out=new StringBuilder();
        for(NdefRecord r:message.getRecords()){
            Uri uri=r.toUri(); if(uri!=null){out.append(uri).append('\n');continue;}
            byte[] p=r.getPayload();
            if(r.getTnf()==NdefRecord.TNF_EMPTY) out.append("Registro vazio");
            else if(r.getTnf()==NdefRecord.TNF_WELL_KNOWN&&Arrays.equals(r.getType(),NdefRecord.RTD_TEXT)&&p.length>0){
                int skip=1+(p[0]&63);
                if(skip<=p.length) out.append(new String(p,skip,p.length-skip,(p[0]&128)!=0?StandardCharsets.UTF_16:StandardCharsets.UTF_8));
                else out.append("Texto inválido");
            } else out.append("Registro não exibido: ").append(p.length).append(" bytes");
            out.append('\n');
        }
        return out.toString().trim();
    }
}
