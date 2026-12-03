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
        button(root,"Apagar conteúdo",()->new AlertDialog.Builder(this).setTitle("Apagar chip?")
          .setMessage("O conteúdo NDEF será substituído por um registro vazio. Aproxime somente o chip correto.")
          .setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(d,w)->arm("erase",new NdefMessage(new NdefRecord(NdefRecord.TNF_EMPTY,null,null,null)),false)).show());
        button(root,"Cancelar operação",()->{mode="idle";status.setText("Operação cancelada.");});
        status=text("Pronto. Escolha uma operação.",17,GREEN); status.setTypeface(null,Typeface.BOLD); root.addView(status);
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
        pending=msg; repeat=again; mode=action; result.setText("");
        status.setText("Aproxime o chip da parte traseira do celular.");
    }
    @Override protected void onResume(){
        super.onResume();
        if(adapter!=null) adapter.enableReaderMode(this,this,NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NFC_B|NfcAdapter.FLAG_READER_NFC_F|NfcAdapter.FLAG_READER_NFC_V|NfcAdapter.FLAG_READER_NFC_BARCODE,null);
    }
    @Override protected void onPause(){mode="idle"; if(adapter!=null) adapter.disableReaderMode(this);super.onPause();}
    @Override public void onTagDiscovered(Tag tag){
        String op=mode;
        if(op.equals("idle")||!busy.compareAndSet(false,true)) return;
        NdefMessage msg=pending; boolean again=repeat;
        try {
            Ndef n=Ndef.get(tag);
            String summary;
            if(op.equals("read")){
                if(n==null) throw new Exception("Chip sem NDEF legível ou incompatível.");
                try {n.connect(); summary="Capacidade: "+n.getMaxSize()+" bytes | "+(n.isWritable()?"regravável":"somente leitura")+"\n"+describe(n.getNdefMessage());} finally {n.close();}
                mode="idle";
                final String value=summary; runOnUiThread(()->{status.setText("Leitura concluída.");result.setText(value);});
            } else {
                if(msg==null) throw new Exception("Nenhum conteúdo selecionado.");
                boolean verified=false;
                if(n!=null){
                    try {n.connect();
                        if(!n.isWritable()) throw new Exception("Chip bloqueado contra gravação.");
                        if(msg.toByteArray().length>n.getMaxSize()) throw new Exception("Conteúdo maior que a capacidade do chip.");
                        n.writeNdefMessage(msg);
                        NdefMessage check=n.getNdefMessage();
                        if(check==null||!Arrays.equals(msg.toByteArray(),check.toByteArray())) throw new Exception("Gravação não confirmada; leia o chip novamente.");
                        verified=true;
                    }finally{n.close();}
                } else {
                    NdefFormatable f=NdefFormatable.get(tag);
                    if(f==null) throw new Exception("Chip incompatível com NDEF.");
                    if(op.equals("erase")) throw new Exception("Chip não formatado.");
                    try{f.connect();f.format(msg);}finally{f.close();}
                }
                if(!again) mode="idle";
                final boolean ok=verified;
                runOnUiThread(()->{
                    if(op.equals("write")){count++;counter.setText("Gravados nesta sessão: "+count);}
                    status.setText((ok?"Operação confirmada.":"Gravado e formatado; use Ler para conferir.")+(again?" Retire o chip e aproxime o próximo.":""));
                    result.setText(describe(msg));
                });
            }
        }catch(Exception e){mode="idle";runOnUiThread(()->status.setText("Não concluído: "+(e.getMessage()==null?"aproxime novamente o chip.":e.getMessage())));}
        finally{busy.set(false);}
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
