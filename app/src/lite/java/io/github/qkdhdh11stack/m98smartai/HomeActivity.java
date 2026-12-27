package io.github.qkdhdh11stack.m98smartai;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.graphics.drawable.GradientDrawable;
import android.widget.*;
import java.util.*;

public final class HomeActivity extends Activity {
    private SharedPreferences p;
    private Conversation conversation;
    private boolean opened;
    private TextView lamp,detail,device,pack,report;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable update=new Runnable(){
        public void run(){
            String v=GlassesBackgroundService.liveText;
            if(v.isEmpty())opened=false;
            else if(!opened && !isFinishing() && hasWindowFocus())openConversation();
            report.setVisibility(v.isEmpty()?View.GONE:View.VISIBLE);
            report.setText(v);timer.postDelayed(this,650);
        }
    };
    private Button connect,key;
    private final int mint=0xff71e8c2,white=0xfff5fcff,dim=0xffb3c5cd;
    private final SharedPreferences.OnSharedPreferenceChangeListener change=(s,k)->render();
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private GradientDrawable bg(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(radius));g.setColor(color);return g;
    }
    private LinearLayout group(LinearLayout parent){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(18),dp(16),dp(18),dp(16));l.setBackground(bg(0xff172932,20));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(14);parent.addView(l,lp);return l;
    }
    private TextView line(LinearLayout parent,String s,int size,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setPadding(0,dp(3),0,dp(3));t.setLineSpacing(dp(2),1);t.setTypeface(null,size>=18?1:0);
        parent.addView(t,-1,-2);return t;
    }
    private Button action(LinearLayout box,String text,Runnable go){
        Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setTextSize(15);b.setTextColor(mint);
        b.setBackground(bg(0xff204540,14));b.setOnClickListener(v->go.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(50));lp.topMargin=dp(10);box.addView(b,lp);return b;
    }
    public void onCreate(Bundle saved){
        super.onCreate(saved);p=PocketMode.prefs(this);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff0c171f);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(dp(20)+a.left,a.top+dp(24),dp(20)+a.right,a.bottom+dp(36));return i;
        });
        scroll.addView(root);setContentView(scroll);
        line(root,"M98 Lite  1.0.6",28,white);
        device=line(root,"",15,dim);
        LinearLayout state=group(root);
        lamp=line(state,"",23,mint);detail=line(state,"",15,white);
        action(state,"통역 대화 · 기록 보기",this::openConversation);
        report=line(state,"",14,dim);report.setVisibility(View.GONE);
        connect=action(state,"안경 연결",this::toggle);
        LinearLayout guide=group(root);
        line(guide,"앞버튼   사진 설명",18,white);
        line(guide,"앞버튼으로 찍은 사진의 미리보기를 받아 설명해요. 자동 재촬영은 하지 않아요.",14,dim);
        line(guide,"\n뒷버튼   연속 통역",18,white);
        line(guide,"외국어를 한국어로 들려줘요. 한국어는 선택한 언어로 표시하고 ▶ 재생을 눌러야 휴대폰으로 읽어 줘요. 다시 뒷버튼을 누르면 통역이 끝나요.",14,dim);
        LinearLayout settings=group(root);
        line(settings,"통역 준비",18,white);
        line(settings,"온라인 통역을 켜면 주변 소리가 무음 구간까지 계속 Gemini로 전송돼요. 앞버튼을 누르면 사진 미리보기를 보내요. 한국어 문장도 번역을 위해 전송하며 API 비용이 발생할 수 있어요. 원문과 번역은 이 휴대폰에 삭제할 때까지 저장돼요.",14,dim);
        key=action(settings,"Gemini 키 등록",this::editKey);
        pack=line(settings,"",14,dim);
        action(settings,"오프라인 언어팩 준비",this::packs);
        line(root,"\n처음에는 191 앱과 EyeVue의 연결을 끄고, 휴대폰에서 안경의 미디어 오디오를 켜 주세요. 연결 후 화면을 잠그세요.",14,dim);
        line(root,"오프라인 통역은 기기 내 Whisper와 Google 번역을 사용해요.",13,dim);
        if(p.getBoolean("enabled",false)&&allowed())start();
        root.post(()->{if(!isFinishing()&&!isDestroyed())openConversation();});
    }
    protected void onResume(){super.onResume();timer.post(update);p.registerOnSharedPreferenceChangeListener(change);render();}
    protected void onPause(){p.unregisterOnSharedPreferenceChangeListener(change);timer.removeCallbacks(update);report.setText("");super.onPause();}
    private void render(){
        boolean enabled=p.getBoolean("enabled",false),linked=enabled&&p.getBoolean("connected",false);
        String addr=p.getString("address","");
        int level=p.getInt(DevicePower.PERCENT,-1);
        boolean valid=linked && addr.equals(p.getString(DevicePower.OWNER,"")) && PowerReadings.valid(level)
            && System.currentTimeMillis()-p.getLong(DevicePower.TIME,0)<900000;
        device.setText((linked?p.getString("name","M98")+" 연결됨":enabled?"연결 대기":"연결 꺼짐")+"   ·   배터리 "+(valid?level+"%":"—"));
        String label=enabled?p.getString("light","대기"):"대기";
        lamp.setText("●  "+label);
        lamp.setTextColor(switch(label){case "작업 중"->0xffffd452;case "완료"->0xff66ed96;case "확인 필요"->0xffff9985;default->dim;});
        detail.setText(!enabled?"안경을 먼저 연결하세요":p.getString("state","연결 중")+(linked&&!p.getBoolean("photos",false)?"\n미리보기 채널 미연결":""));
        connect.setText(enabled?"안경 연결 종료":"안경 연결");
        key.setText(p.getBoolean("hasKey",false)?"Gemini 키 변경 또는 삭제":"Gemini 키 등록");
        pack.setText(p.getString("packs","인터넷이 끊기면 준비한 언어팩으로 통역해요."));
    }
    private void message(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    private boolean allowed(){return checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==0;}
    private void start(){
        try{startForegroundService(new Intent(this,GlassesBackgroundService.class));}
        catch(RuntimeException e){p.edit().putBoolean("enabled",false).apply();message("블루투스 권한을 확인하세요");}
    }
    private void toggle(){
        if(p.getBoolean("enabled",false)){
            p.edit().putBoolean("enabled",false).apply();stopService(new Intent(this,GlassesBackgroundService.class));return;
        }
        if(!allowed()||(!p.getBoolean("asked",false)&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)){
            p.edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT,android.Manifest.permission.POST_NOTIFICATIONS},12);return;
        }
        BluetoothAdapter bt=getSystemService(BluetoothManager.class).getAdapter();
        if(bt==null||!bt.isEnabled()){message("블루투스를 켜 주세요");return;}
        ArrayList<BluetoothDevice> list=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
        for(BluetoothDevice d:bt.getBondedDevices()){
            String name=d.getName();
            if(name!=null && (name.toLowerCase(Locale.ROOT).contains("m98")||name.toLowerCase(Locale.ROOT).contains("eyevue"))){
                list.add(d);labels.add(name+"  ·  "+d.getAddress().substring(12));
            }
        }
        if(list.isEmpty()){message("블루투스 설정에서 M98을 먼저 페어링하세요");return;}
        new AlertDialog.Builder(this).setTitle("연결할 안경").setItems(labels.toArray(new String[0]),(d,i)->{
            p.edit().putString("address",list.get(i).getAddress()).putString("name",list.get(i).getName())
                .putBoolean("enabled",true).putString("light","대기").putString("state","연결 중").apply();start();
        }).show();
    }
    public void onRequestPermissionsResult(int id,String[] names,int[] grants){
        super.onRequestPermissionsResult(id,names,grants);
        if(id==12){if(allowed())toggle();else message("근처 기기 권한이 필요해요");}
    }
    private void openConversation(){
        opened=true;
        if(conversation!=null && conversation.isShowing())return;
        conversation=new Conversation(this);conversation.show();
    }
    @Override protected void onDestroy(){
        if(conversation!=null)conversation.dismiss();
        super.onDestroy();
    }
    private void editKey(){
        EditText entry=new EditText(this);entry.setSingleLine();entry.setInputType(129);entry.setHint("Gemini API 키 붙여넣기");
        entry.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog box=new AlertDialog.Builder(this).setTitle("Gemini 키").setView(entry)
            .setMessage("이 휴대폰에 암호화해 보관해요. 변경 후 통역을 다시 시작하세요.")
            .setPositiveButton("저장",(d,i)->{
                String v=entry.getText().toString().trim();if(v.isEmpty())return;
                try{new SecureKeyStore(this).save(v);p.edit().putBoolean("hasKey",true).apply();message("저장했어요");}
                catch(Exception e){message("저장하지 못했어요");}
            }).setNeutralButton("삭제",(d,i)->{new SecureKeyStore(this).delete();p.edit().putBoolean("hasKey",false).apply();})
            .setNegativeButton("취소",null).create();
        box.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);box.show();
    }
    private static final java.util.concurrent.atomic.AtomicBoolean fetching=new java.util.concurrent.atomic.AtomicBoolean();
    private void packs(){
        String[] names={"영어","태국어","중국어","일본어","베트남어","필리핀어","인도네시아어","스페인어","프랑스어","독일어","이탈리아어","포르투갈어"};
        String[] codes={"en","th","zh","ja","vi","fil","id","es","fr","de","it","pt"};
        boolean[] use=new boolean[names.length];use[0]=use[1]=true;
        new AlertDialog.Builder(this).setTitle("Wi-Fi로 언어팩 준비").setMultiChoiceItems(names,use,(d,i,b)->use[i]=b)
            .setPositiveButton("준비",(d,i)->{
                if(!fetching.compareAndSet(false,true)){message("이미 준비 중이에요");return;}
                new Thread(()->{
                    ArrayList<String> ok=new ArrayList<>(),bad=new ArrayList<>();
                    try{
                        for(int k=0;k<codes.length;k++)if(use[k]){
                            p.edit().putString("packs","● 작업 중 · "+names[k]).apply();
                            try{Interpreter.prepare(codes[k]);ok.add(names[k]);}catch(Exception e){bad.add(names[k]);}
                        }
                        p.edit().putString("packs",(ok.isEmpty()?"":"준비 완료 · "+String.join(", ",ok))+
                            (bad.isEmpty()?"":"  확인 필요 · "+String.join(", ",bad))).apply();
                    }finally{fetching.set(false);}
                },"lite-packs").start();
            }).setNegativeButton("취소",null).show();
    }
}
