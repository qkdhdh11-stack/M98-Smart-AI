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
    private TextView lamp,detail,pack,report;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable update=new Runnable(){
        public void run(){
            String v=GlassesBackgroundService.liveText;
            if(v.isEmpty())opened=false;
            else if(!opened && !isFinishing() && hasWindowFocus())openConversation(0);
            if(report!=null){report.setVisibility(v.isEmpty()?View.GONE:View.VISIBLE);report.setText(v);}
            if(report!=null&&!v.isEmpty())timer.postDelayed(this,1000);
        }
    };
    private Button key;
    private final int mint=0xff71e8c2,white=0xfff5fcff,dim=0xffb3c5cd;
    private final SharedPreferences.OnSharedPreferenceChangeListener change=(s,k)->{
        render();timer.removeCallbacks(update);timer.post(update);
    };
    public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus&&p!=null){timer.removeCallbacks(update);timer.post(update);}
    }
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private GradientDrawable bg(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(radius));g.setColor(color);return g;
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
    private TextView connected,battery,photoDetail;
    private boolean launchPending=true,requesting;
    private TextView phoneButton,glassesButton;
    private Boolean shownInput;
    private boolean phoneSelected(){return p.getBoolean(GlassesBackgroundService.PHONE,true);}
    private boolean phoneAllowed(){return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==0;}
    private TextView micButton(LinearLayout row,boolean phone){
        TextView b=label(phone?"휴대폰":"안경",15,dim,true);
        b.setMinimumHeight(dp(48));b.setGravity(Gravity.CENTER);
        b.setFocusable(true);b.setOnClickListener(v->selectMic(phone));
        stretch(row,b);return b;
    }
    private void styleMic(TextView button,boolean selected){
        button.setSelected(selected);
        button.setTextColor(selected?0xff0b2723:dim);
        button.setBackground(bg(selected?mint:0x00000000,12));
        button.setContentDescription(button.getText()+" 마이크");
    }
    private boolean inputBusy(){
        GlassesBackgroundService service=GlassesBackgroundService.currentService();
        return service!=null&&service.inputBusy();
    }
    private void askForMic(){
        if(requesting)return;
        requesting=true;
        p.edit().putBoolean("phoneAsked",true).apply();
        requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},14);
    }
    private void selectMic(boolean phone){
        if(requesting)return;
        if(inputBusy()){
            if(phone!=phoneSelected())message("통역이나 테스트를 멈춘 뒤 바꿀 수 있어요.");
            return;
        }
        if(phone&&!phoneAllowed()){askForMic();return;}
        p.edit().putBoolean(GlassesBackgroundService.PHONE,phone).apply();
        render();
        if(allowed()&&p.getBoolean("enabled",false))start();
    }
    private AlertDialog chooser;
    private LinearLayout status;
    private final int card=0xff192832;
    private LinearLayout layout(boolean row){
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(row)v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private TextView label(String s,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);
        if(bold)v.setTypeface(null,1);
        return v;
    }
    private void gap(LinearLayout row,int n){row.addView(new Space(this),dp(n),dp(n));}
    private void stretch(LinearLayout row,View v){row.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private void tap(View v,int color,int r,Runnable click){
        v.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33aaeedd),bg(color,r),null));
        v.setFocusable(true);v.setOnClickListener(x->click.run());
    }
    private void shortcut(LinearLayout root,int symbol,String name,int color,int tint,Runnable click){
        LinearLayout row=layout(true);
        row.setMinimumHeight(dp(82));
        row.setPadding(dp(16),dp(14),dp(16),dp(14));
        tap(row,card,20,click);row.setContentDescription(name);
        FrameLayout icon=new FrameLayout(this);icon.setBackground(bg(tint,15));
        icon.addView(new DashboardIcon(this,symbol,color),new FrameLayout.LayoutParams(dp(27),dp(27),Gravity.CENTER));
        row.addView(icon,dp(48),dp(48));gap(row,14);
        stretch(row,label(name,18,white,true));gap(row,6);
        row.addView(new DashboardIcon(this,6,dim),dp(17),dp(17));
        gap(root,12);root.addView(row,ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    public void onCreate(Bundle saved){
        super.onCreate(saved);p=PocketMode.prefs(this);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xff0b151c);
        LinearLayout root=layout(false);
        root.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(dp(18)+a.left,a.top+dp(18),dp(18)+a.right,a.bottom+dp(18));return i;
        });
        scroll.addView(root);setContentView(scroll);
        LinearLayout top=layout(true);
        tap(top,0xff183331,18,this::connectionOptions);
        top.setMinimumHeight(dp(56));top.setPadding(dp(16),dp(12),dp(16),dp(12));
        connected=label("",16,mint,true);stretch(top,connected);
        battery=label("",16,white,true);top.addView(battery);
        root.addView(top,-1,-2);
        gap(root,12);
        LinearLayout mics=layout(true);
        mics.setBackground(bg(card,18));
        mics.setPadding(dp(16),dp(4),dp(4),dp(4));
        mics.addView(label("통역 마이크",15,white,true));gap(mics,10);
        phoneButton=micButton(mics,true);
        glassesButton=micButton(mics,false);
        root.addView(mics,-1,-2);
        gap(root,4);
        shortcut(root,0,"실시간 대화 통역",mint,0xff1c3d3c,()->openConversation(0));
        shortcut(root,1,"마주보고 통역",0xffd1b0ff,0xff342e48,()->openConversation(1));
        shortcut(root,3,"사진 설명",0xffa9c4ff,0xff233852,this::photo);
        status=layout(false);status.setPadding(dp(10),dp(16),dp(8),dp(4));
        lamp=label("",14,dim,true);detail=label("",15,dim,false);status.addView(lamp);gap(status,4);status.addView(detail);
        root.addView(status,-1,-2);
    }
    private void help(){
        new AlertDialog.Builder(this).setTitle("안경 사용법").setMessage(
            "앱을 열면 등록한 안경에 자동으로 연결해요. 연결 후에는 화면을 잠가도 안경 버튼을 사용할 수 있어요. 연결을 끊거나 안경을 바꾸려면 상단 연결 상태를 누르세요. 휴대폰의 블루투스에서 안경 미디어 오디오도 켜 주세요.\n\n뒷버튼 · 연속 통역\n홈에서 통역 마이크를 선택하세요. 뒷버튼을 한 번 누르면 선택한 마이크로 통역하고 한국어 통역은 안경으로 들려요. 다시 누르면 마이크가 꺼지고 대화가 지워져요. 안경은 연결된 채로 대기해요. 한국어를 현지어로 번역한 문장은 재생을 눌러야 휴대폰에서 읽어 줘요.\n\n앞버튼 · 사진 설명\n한 번 누르면 사진 미리보기를 받아 설명해요. 자동으로 다시 찍지 않아요.")
            .setPositiveButton("닫기",null).show();
    }
    private void photo(){
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=layout(false);box.setPadding(dp(24),dp(14),dp(24),dp(8));
        scroll.addView(box);
        photoDetail=line(box,"",19,white);render();
        AlertDialog d=new AlertDialog.Builder(this).setTitle("사진 설명").setView(scroll).setPositiveButton("닫기",null).create();
        d.setOnDismissListener(x->photoDetail=null);d.show();
    }
    private void settings(){
        ScrollView scroll=new ScrollView(this);LinearLayout box=layout(false);
        box.setPadding(dp(18),dp(10),dp(18),dp(12));scroll.addView(box);
        action(box,"안경 사용법",this::help);
        action(box,"안경 마이크 테스트",this::micTest);
        key=action(box,"Gemini 키",this::editKey);
        action(box,"오프라인 언어팩 준비",this::packs);
        pack=line(box,"",14,dim);
        line(box,"온라인 통역 중에는 선택한 마이크가 받은 소리(무음 구간 포함)와 번역할 문장이 Gemini로 전송돼요. 앞버튼으로 찍은 사진 미리보기도 전송돼요. API 비용이 발생할 수 있어요.",14,dim);
        line(box,"버전 1.0.26",13,dim);
        report=line(box,GlassesBackgroundService.liveText,14,dim);render();
        AlertDialog d=new AlertDialog.Builder(this).setTitle("설정").setView(scroll).setPositiveButton("닫기",null).create();
        d.setOnDismissListener(x->{key=null;pack=report=null;});d.show();timer.removeCallbacks(update);timer.post(update);
    }
    private AlertDialog micDialog;
    private MicCheck testing;
    private void micTest(){
        if(micDialog!=null)return;
        LinearLayout box=layout(false);
        box.setPadding(dp(22),dp(12),dp(22),dp(8));
        TextView state=line(box,"‘지금 말하세요’가 뜨면 5초 동안 말해 주세요.",18,white);
        gap(box,10);
        line(box,"안경이 받은 소리를 증폭 없이 한 번만 재생해요.\n테스트 음성은 저장하거나 서버로 보내지 않아요.",14,dim);
        gap(box,10);
        Button start=action(box,"5초 테스트 시작",()->{});
        start.setOnClickListener(v->{
            if(testing!=null){testing.end("테스트를 중지했어요.");return;}
            GlassesBackgroundService service=GlassesBackgroundService.currentService();
            if(service==null){state.setText("먼저 안경을 연결하세요.");return;}
            start.setText("테스트 중지");
            testing=service.startCheck(state::setText,message->{
                testing=null;state.setText(message);start.setText("5초 테스트 시작");
            });
        });
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        micDialog=new AlertDialog.Builder(this).setTitle("안경 마이크 테스트")
            .setView(scroll).setPositiveButton("닫기",null).create();
        micDialog.setOnDismissListener(d->{
            if(testing!=null)testing.end("테스트를 중지했어요.");
            micDialog=null;
        });
        micDialog.show();
        micDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override protected void onStart(){
        super.onStart();
        // Also handle reentry from the launcher when Android reuses the task.
        launchPending=true;
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);launchPending=true;
    }
    @Override protected void onResume(){
        super.onResume();timer.post(update);p.registerOnSharedPreferenceChangeListener(change);render();
        if(launchPending){
            launchPending=false;
            if(allowed()||!p.getBoolean("asked",false))connect(false);
        }
    }
    protected void onPause(){
        if(testing!=null)testing.end("테스트를 중지했어요.");
        p.unregisterOnSharedPreferenceChangeListener(change);timer.removeCallbacks(update);if(report!=null)report.setText("");super.onPause();
    }
    private void render(){
        boolean phone=phoneSelected();
        if(shownInput==null||shownInput!=phone){
            styleMic(phoneButton,phone);styleMic(glassesButton,!phone);shownInput=phone;
        }
        boolean enabled=p.getBoolean("enabled",false),linked=enabled&&p.getBoolean("connected",false);
        String addr=p.getString("address","");
        int level=p.getInt(DevicePower.PERCENT,-1);
        boolean valid=linked && addr.equals(p.getString(DevicePower.OWNER,"")) && PowerReadings.valid(level)
            && System.currentTimeMillis()-p.getLong(DevicePower.TIME,0)<900000;
        connected.setText(linked?"●  연결됨":enabled?"●  연결 대기":"●  연결 안 됨");
        connected.setTextColor(linked?mint:enabled?0xffffd452:dim);
        battery.setText("배터리  "+(valid?level+"%":"—"));
        String label=enabled?p.getString("light","대기"):"대기";
        status.setVisibility("대기".equals(label)?View.GONE:View.VISIBLE);
        lamp.setText(GlassesBackgroundService.lampText(label));
        lamp.setTextColor(GlassesBackgroundService.lampColor(label));
        String desc=!enabled?"상단 연결 상태를 눌러 연결하세요":p.getString("state","연결 중");
        boolean photos=linked&&p.getBoolean("photos",false);
        String explanation=GlassesBackgroundService.photoText;
        if("사진 설명 완료".equals(desc)&&!explanation.isEmpty())detail.setText(explanation);
        else detail.setText(desc);
        if(photoDetail!=null){
            String info=!linked?"안경 연결을 기다리고 있어요.":!photos?"사진 수신 연결을 확인해 주세요.":"안경 앞버튼을 한 번 누르세요.";
            if(!explanation.isEmpty())info=explanation;
            else if(linked&&("확인 필요".equals(label)||desc.startsWith("미리보기")))info=desc;
            photoDetail.setText(info);
        }
        if(key!=null)key.setText(p.getBoolean("hasKey",false)?"Gemini 키 변경 또는 삭제":"Gemini 키 등록");
        if(pack!=null)pack.setText(p.getString("packs","인터넷이 끊기면 준비한 언어팩으로 통역해요."));
    }
    private void message(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    private boolean allowed(){return checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==0;}
    private void start(){
        if(phoneSelected()&&!phoneAllowed()&&!p.getBoolean("phoneAsked",false)){
            askForMic();return;
        }
        try{startForegroundService(new Intent(this,GlassesBackgroundService.class)
                .putExtra(GlassesBackgroundService.VISIBLE,true));}
        catch(RuntimeException e){p.edit().putBoolean("enabled",false).apply();message("블루투스 권한을 확인하세요");}
    }
    private void connectionOptions(){
        boolean enabled=p.getBoolean("enabled",false);
        String[] actions=enabled?new String[]{"설정","연결할 안경 선택","연결 종료"}:new String[]{"설정","안경 연결"};
        new AlertDialog.Builder(this).setTitle("안경 연결")
            .setItems(actions,(d,i)->{
                if(i==0){settings();return;}
                if(i==1){connect(enabled);return;}
                p.edit().putBoolean("enabled",false).putBoolean("connected",false).apply();
                stopService(new Intent(this,GlassesBackgroundService.class));
            }).setNegativeButton("닫기",null).show();
    }
    private void connect(boolean choose){
        if(requesting||isFinishing()||isDestroyed()||chooser!=null)return;
        if(!allowed()||(!p.getBoolean("asked",false)&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)){
            requesting=true;p.edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT,android.Manifest.permission.POST_NOTIFICATIONS},choose?13:12);return;
        }
        String saved=p.getString("address","");
        if(!choose&&BluetoothAdapter.checkBluetoothAddress(saved)){
            if(!p.getBoolean("enabled",false)){
                p.edit().putBoolean("enabled",true).putBoolean("connected",false)
                    .putString("light","대기").putString("state","안경 연결 중").apply();
            }
            start();return;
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
        if(!choose&&list.size()==1){useDevice(list.get(0));return;}
        chooser=new AlertDialog.Builder(this).setTitle("연결할 안경").setItems(labels.toArray(new String[0]),(d,i)->{
            useDevice(list.get(i));
        }).setNegativeButton("취소",null).create();
        chooser.setOnDismissListener(d->chooser=null);chooser.show();
    }
    private void useDevice(BluetoothDevice selected){
        if(p.getBoolean("enabled",false)&&selected.getAddress().equals(p.getString("address",""))){start();return;}
        p.edit().putString("address",selected.getAddress()).putString("name",selected.getName())
            .putBoolean("enabled",true).putBoolean("connected",false).putString("light","대기").putString("state","연결 중").apply();
        start();
    }
    public void onRequestPermissionsResult(int id,String[] names,int[] grants){
        super.onRequestPermissionsResult(id,names,grants);
        if(id==14){
            requesting=false;
            if(phoneAllowed()){
                if(!inputBusy())selectMic(true);
            }else{
                message("휴대폰 마이크를 쓰려면 마이크 권한을 허용해 주세요.");
                if(allowed()&&p.getBoolean("enabled",false))start();
            }
            return;
        }
        if(id==12||id==13){
            requesting=false;
            if(allowed())connect(id==13);
            else message("안경에 연결하려면 근처 기기 권한이 필요해요");
        }
    }
    private void openConversation(int mode){
        opened=true;
        if(conversation!=null && conversation.isShowing())return;
        conversation=new Conversation(this);conversation.show();conversation.enter(mode);
    }
    @Override protected void onDestroy(){
        if(micDialog!=null)micDialog.dismiss();
        if(chooser!=null)chooser.dismiss();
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
