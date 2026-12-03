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
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity implements NfcAdapter.ReaderCallback {
    private NfcAdapter adapter;
    private EditText input;
    private Spinner kind;
    private TextView status, result, counter;
    private CheckBox batch;
    private volatile String mode = "idle";
    private volatile NdefMessage pending;
    private volatile boolean repeat;
    private final AtomicBoolean busy = new AtomicBoolean();
    private int count = 0;
    private int detections=0;
    private TextView radioState, diagnostic;
    private Spinner transport;
    private boolean readerActive=false, dispatchActive=false, resumed=false;
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable timeout=()->{
        if(!busy.get()&&!mode.equals("idle")) {
            mode="idle";
            status.setText("Nenhum chip detectado. Retire a capa, deslize a tag pela traseira e tente outro modo NFC.");
        }
    };
    private final BroadcastReceiver nfcState=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            refreshRadio();
            if(adapter!=null&&adapter.isEnabled()&&resumed) configureTransport();
            else {mode="idle";timer.removeCallbacks(timeout);}
        }
    };
    private boolean receiverRegistered=false;
    private final java.util.HashSet<String> batchIds=new java.util.HashSet<>();
    private String tagInfo(Tag t){
        StringBuilder id=new StringBuilder();
        for(byte b:t.getId())id.append(String.format(java.util.Locale.US,"%02X",b&255));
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
        button(root,"Minha galeria de fotos",()->{mode="idle";startActivity(new Intent(this,GalleryActivity.class));}).setTextColor(GREEN);
        radioState=text("",14,GREEN);root.addView(radioState);refreshRadio();
        button(root,"Configurações NFC do celular",()->{mode="idle";startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));});
        root.addView(text("Grave suas placas em três passos: escolha, cole e aproxime.",16,INK));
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
        counter=text("Gravados nesta sessão: 0",14,GREEN); root.addView(counter);
        button(root,"3. Gravar NFC",()->armWrite()).setTextColor(GREEN);
        button(root,"Ler um chip",()->arm("read",null,false));
        button(root,"Testar detecção do chip",()->arm("detect",null,false));
        root.addView(text("Modo de comunicação NFC",14,INK));
        transport=new Spinner(this);
        String[] methods={"Automático Android (recomendado)","Leitor nativo NDEF","Diagnóstico bruto (somente detecção)"};
        ArrayAdapter<String> modes=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,methods);
        modes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);transport.setAdapter(modes);
        transport.setSelection(getPreferences(MODE_PRIVATE).getInt("transport",0));
        root.addView(transport,new LinearLayout.LayoutParams(-1,dp(48)));
        transport.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
                if(busy.get())return;
                getPreferences(MODE_PRIVATE).edit().putInt("transport",pos).apply();
                mode="idle";timer.removeCallbacks(timeout);configureTransport();
            }
        });
        button(root,"Apagar conteúdo",()->new AlertDialog.Builder(this).setTitle("Apagar chip?")
          .setMessage("O conteúdo NDEF será substituído por um registro vazio. Aproxime somente o chip correto.")
          .setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(d,w)->arm("erase",new NdefMessage(new NdefRecord(NdefRecord.TNF_EMPTY,null,null,null)),false)).show());
        button(root,"Cancelar operação",()->{if(busy.get()){status.setText("A operação física já começou. Mantenha o chip próximo.");return;}mode="idle";timer.removeCallbacks(timeout);status.setText("Operação cancelada.");});
        status=text("Pronto. Escolha uma operação.",17,GREEN); status.setTypeface(null,Typeface.BOLD); root.addView(status);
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
                } else if(!s.contains("://")) s="https://"+s;
                Uri uri=Uri.parse(s);
                if(!("https".equalsIgnoreCase(uri.getScheme())||"http".equalsIgnoreCase(uri.getScheme()))||uri.getHost()==null||s.matches(".*\\s.*")) throw new IllegalArgumentException("Informe um link HTTP ou HTTPS válido.");
                rec=NdefRecord.createUri(uri);
            }
            arm("write",new NdefMessage(rec),batch.isChecked());
        }catch(Exception e){status.setText(e.getMessage());}
    }
    private void arm(String action,NdefMessage msg,boolean again){
        if(busy.get()){status.setText("Aguarde a operação em andamento.");return;}
        if(adapter==null){status.setText("Este aparelho não possui NFC.");return;}
        if(!adapter.isEnabled()){status.setText("Ative o NFC nas configurações.");startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));return;}
        if(transport.getSelectedItemPosition()==2&&!action.equals("detect")){
            status.setText("O diagnóstico bruto não grava NDEF. Selecione Automático ou Leitor nativo.");return;
        }
        if(!readerActive&&!dispatchActive)configureTransport();
        if(!readerActive&&!dispatchActive){status.setText("Não foi possível ativar o leitor NFC. Reabra o aplicativo.");return;}
        pending=msg; repeat=again;batchIds.clear(); mode=action; result.setText("");
        status.setText("Aguardando chip: aproxime da traseira e mantenha parado até a confirmação.");
        timer.removeCallbacks(timeout);timer.postDelayed(timeout,25000);
    }
    private void stopTransport(){
        if(adapter==null)return;
        if(dispatchActive)try{adapter.disableForegroundDispatch(this);}catch(Exception ignored){}
        if(readerActive)try{adapter.disableReaderMode(this);}catch(Exception ignored){}
        readerActive=false;dispatchActive=false;
    }
    private void configureTransport(){
        if(!resumed||adapter==null||!adapter.isEnabled()||transport==null)return;
        stopTransport();
        int selected=transport.getSelectedItemPosition();
        try{
            if(selected==0){
                Intent target=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                int flags=PendingIntent.FLAG_UPDATE_CURRENT;
                if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
                PendingIntent delivery=PendingIntent.getActivity(this,0,target,flags);
                adapter.enableForegroundDispatch(this,delivery,null,null);
                dispatchActive=true;
            }else{
                int flags=NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NFC_B|NfcAdapter.FLAG_READER_NFC_F|NfcAdapter.FLAG_READER_NFC_V|NfcAdapter.FLAG_READER_NFC_BARCODE;
                if(selected==2)flags|=NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK;
                Bundle extras=new Bundle();extras.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY,250);
                adapter.enableReaderMode(this,this,flags,extras);readerActive=true;
            }
            refreshRadio();
        }catch(Exception e){if(status!=null)status.setText("Falha ao iniciar NFC: "+e.getClass().getSimpleName());}
    }
    @Override protected void onResume(){
        super.onResume();resumed=true;refreshRadio();configureTransport();
        IntentFilter filter=new IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED);
        if(!receiverRegistered){
            if(Build.VERSION.SDK_INT>=33)registerReceiver(nfcState,filter,Context.RECEIVER_EXPORTED);
            else registerReceiver(nfcState,filter);
            receiverRegistered=true;
        }
    }
    @Override protected void onPause(){
        resumed=false;stopTransport();
        if(receiverRegistered){unregisterReceiver(nfcState);receiverRegistered=false;}
        super.onPause();
    }
    @Override protected void onStop(){mode="idle";timer.removeCallbacks(timeout);super.onStop();}
    @Override protected void onDestroy(){timer.removeCallbacksAndMessages(null);worker.shutdown();super.onDestroy();}
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(intent==null)return;
        Tag tag;
        if(Build.VERSION.SDK_INT>=33)tag=intent.getParcelableExtra(NfcAdapter.EXTRA_TAG,Tag.class);
        else tag=intent.getParcelableExtra(NfcAdapter.EXTRA_TAG);
        if(tag!=null)acceptTag(tag);
    }
    @Override public void onTagDiscovered(Tag tag){runOnUiThread(()->acceptTag(tag));}
    private void acceptTag(Tag tag){
        if(isFinishing()||isDestroyed())return;
        detections++;String details=tagInfo(tag);
        diagnostic.setText("Detecções nesta sessão: "+detections+"\n"+details);
        String op=mode;
        if(op.equals("idle")){
            if(!busy.get())status.setText("Chip detectado. Escolha Ler ou Gravar e aproxime novamente.");
            return;
        }
        if(!busy.compareAndSet(false,true))return;
        timer.removeCallbacks(timeout);
        NdefMessage msg=pending;boolean again=repeat;
        String uid=Arrays.toString(tag.getId());
        if(again&&batchIds.contains(uid)){busy.set(false);status.setText("Este chip já foi gravado. Aproxime outro.");timer.postDelayed(timeout,25000);return;}
        status.setText("Chip detectado! Mantenha o celular próximo.");
        worker.execute(()->processTag(tag,op,msg,again,uid,details));
    }
    private void processTag(Tag tag,String op,NdefMessage msg,boolean again,String uid,String details){
        String message,output=details;boolean success=false,verified=false;
        try{
            Ndef n=Ndef.get(tag);
            if(op.equals("detect")){
                message="Detecção física confirmada.";
                output+="\n"+(n!=null?"NDEF disponível":NdefFormatable.get(tag)!=null?"Formatável como NDEF":"NDEF não informado neste modo ou chip incompatível.");
                success=true;
            }else if(op.equals("read")){
                if(n==null){
                    message="Chip detectado, sem conteúdo NDEF acessível.";
                    output+="\n"+(NdefFormatable.get(tag)!=null?"Chip vazio ou formatável como NDEF.":"Chip não oferece NDEF ao Android. Verifique o tipo da tag.");
                }else{
                    try{n.connect();output+="\nTipo: "+n.getType()+"\nCapacidade: "+n.getMaxSize()+" bytes | "+(n.isWritable()?"regravável":"somente leitura")+"\n"+describe(n.getNdefMessage());}finally{n.close();}
                    message="Leitura concluída.";
                }
                success=true;
            }else{
                if(msg==null)throw new IOException("Nenhum conteúdo selecionado.");
                if(n!=null){
                    try{
                        n.connect();
                        if(!n.isWritable())throw new IOException("Chip bloqueado contra gravação.");
                        if(msg.toByteArray().length>n.getMaxSize())throw new IOException("Conteúdo excede a capacidade: "+n.getMaxSize()+" bytes.");
                        n.writeNdefMessage(msg);
                        NdefMessage check=n.getNdefMessage();
                        if(check==null||!Arrays.equals(msg.toByteArray(),check.toByteArray()))throw new IOException("Gravação não confirmada. Leia novamente antes de usar.");
                        verified=true;
                    }finally{n.close();}
                }else{
                    NdefFormatable f=NdefFormatable.get(tag);
                    if(f==null)throw new IOException("Chip detectado, mas não aceita NDEF pelo Android. Verifique se é NTAG213/215/216 ou outra tag NDEF compatível.");
                    if(op.equals("erase"))throw new IOException("Chip não formatado.");
                    try{f.connect();f.format(msg);}finally{f.close();}
                }
                success=true;output+="\n"+describe(msg);
                message=verified?(op.equals("erase")?"Conteúdo apagado e verificado.":"NFC gravado e verificado!"): "Chip formatado e gravado. Retire e use Ler para confirmar.";
            }
        }catch(Exception e){
            message="Falha: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());
            if(e instanceof TagLostException)message="Chip afastado durante a operação. Aproxime e mantenha parado.";
        }
        final boolean ok=success;final String report=output, msgUi=message;
        runOnUiThread(()->{
            busy.set(false);if(isFinishing()||isDestroyed())return;
            boolean keep=ok&&again&&op.equals("write")&&!mode.equals("idle")&&resumed;
            mode=keep?"write":"idle";
            if(ok&&op.equals("write")){batchIds.add(uid);count++;counter.setText("Gravados nesta sessão: "+count);}
            result.setText(report);status.setText(msgUi+(keep?" Retire o chip e aproxime o próximo.":""));
            if(keep){timer.removeCallbacks(timeout);timer.postDelayed(timeout,25000);}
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
