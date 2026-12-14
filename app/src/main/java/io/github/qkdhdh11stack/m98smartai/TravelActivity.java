package io.github.qkdhdh11stack.m98smartai;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.text.method.LinkMovementMethod;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** User-driven preparation. Download tasks never retain a microphone or start a background listener. */
public final class TravelActivity extends Activity {
    private static final AtomicBoolean working=new AtomicBoolean();
    private static volatile boolean stop;
    private static volatile String status="";
    private static volatile Set<String> available=Collections.emptySet();
    private static volatile Set<String> passed=Collections.emptySet();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private LinearLayout page;
    private TextView summary,progress;
    private Button all,test,common;
    private SpeechOutput checkVoice;
    private final Map<String,Button> rows=new LinkedHashMap<>();
    private final Runnable tick=new Runnable(){ public void run(){render();ui.postDelayed(this,800L);} };
    private int dp(int v){return Mint.dp(this,v);}
    private TextView text(String s,int size,int color,boolean bold){
        TextView v=Mint.text(this,s,size,color,bold);v.setLineSpacing(dp(3),1);
        page.addView(v,Mint.gap(this,-1,-2,0,10));return v;
    }
    private Button action(String name,String icon,boolean primary,View.OnClickListener handler){
        Button b=Mint.action(this,name,icon,primary);b.setOnClickListener(handler);
        page.addView(b,Mint.gap(this,-1,dp(51),0,9));return b;
    }
    private void message(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=Mint.box(this,true);Mint.edges(this,root,17,8);
        LinearLayout top=Mint.box(this,false);
        top.addView(Mint.tool(this,"back","뒤로 가기",v->finish()),dp(44),dp(44));
        TextView heading=Mint.text(this,"언어팩 관리",21,Mint.TEXT,true);heading.setGravity(Gravity.CENTER);
        top.addView(heading,Mint.lp(0,-2,1));
        top.addView(Mint.tool(this,"help","이용 안내와 라이선스",v->info()),dp(44),dp(44));
        root.addView(top,-1,dp(62));
        ScrollView scroll=new ScrollView(this);
        page=Mint.box(this,true);page.setPadding(0,0,0,dp(36));scroll.addView(page,-1,-2);
        root.addView(scroll,Mint.lp(-1,0,1));
        summary=text("언어팩 확인 중",20,Mint.GREEN,true);
        progress=text("",14,Mint.HINT,false);progress.setMinLines(2);
        Switch toggle=new Switch(this);toggle.setChecked(Travel.forced(this));
        toggle.setText("오프라인 통역 우선");toggle.setTextColor(Mint.TEXT);toggle.setTextSize(16);
        toggle.setPadding(dp(15),dp(10),dp(13),dp(10));toggle.setBackground(Mint.round(this,Mint.CARD,18));
        toggle.setOnCheckedChangeListener((b,checked)->{
            PocketMode.prefs(this).edit().putBoolean(Travel.MODE,checked).apply();
            message(checked?"통역과 안경 받아쓰기를 휴대폰에서 처리해요.":"연결이 끊기면 기기 내 통역을 사용해요.");
        });
        page.addView(toggle,Mint.gap(this,-1,dp(57),0,9));
        text("대화 통역에서 인터넷이 끊기면 저장된 언어팩을 자동으로 사용해요. 위 스위치를 켜면 연결 중에도 언어팩을 먼저 써요.",13,Mint.MUTED,false);
        all=action("여행 12개 언어 받기","download",true,v->{
            if(working.get()){stop=true;status="현재 작업을 마친 뒤 멈춰요.";render();return;}
            if(!Travel.online(this,true)){message("인터넷이 되는 Wi-Fi에 연결해 주세요.");return;}
            new AlertDialog.Builder(this).setTitle("여행 언어팩 준비")
                .setMessage("한국어와 여행용 외국어 12개에 필요한 파일만 Wi-Fi로 받아요. 약 400 MB의 여유 공간을 준비해 주세요. 준비 후 양방향 번역을 확인해요.")
                .setNegativeButton("취소",null).setPositiveButton("받기",(d,i)->runJob(TravelPolicy.TRIP,true)).show();
        });
        test=action("받은 언어팩 양방향 점검","check",false,v->runJob(WatchLanguages.CODES,false));
        action("한국어 오프라인 음성 확인","sound",false,v->{
            if(checkVoice!=null)checkVoice.close();
            checkVoice=new SpeechOutput(getApplicationContext(),status->runOnUiThread(()->{
                if(isDestroyed()||isFinishing()||checkVoice==null)return;
                if(status.contains("출력 준비됨"))checkVoice.speakInLanguage("안녕하세요. 오프라인 한국어 음성 확인입니다.",Locale.KOREAN,true);
                else if(status.contains("완료"))message("한국어 읽기 완료 · 워치 음성은 별도로 확인해 주세요.");
                else if(status.contains("오류")||status.contains("실패")||status.contains("음성팩"))message("휴대폰의 한국어 음성팩과 음량을 확인해 주세요.");
            }));
        });
        action("바로 쓰는 여행 문장 96개","lang",false,v->cards());
        text("여행 언어팩",18,Mint.TEXT,true);
        common=textButton("한국어 공통팩",page);
        common.setOnClickListener(v->{
            if(working.get())return;
            if(available.contains("ko"))removeConfirm("ko");
            else message("외국어 하나를 받으면 한국어도 같이 받아요.");
        });
        for(String l:TravelPolicy.TRIP)row(l,page);
        LinearLayout extra=Mint.box(this,true);
        action("다른 외국어 18개 보기","down",false,v->{
            boolean show=extra.getVisibility()!=View.VISIBLE;
            extra.setVisibility(show?View.VISIBLE:View.GONE);
            ((Button)v).setText(show?"다른 언어 접기":"다른 외국어 18개 보기");
        });
        extra.setVisibility(View.GONE);page.addView(extra,-1,-2);
        for(String code:WatchLanguages.CODES)if(!Arrays.asList(TravelPolicy.TRIP).contains(code))row(code,extra);
        text("받은 언어를 눌러 통역 언어로 선택할 수 있어요. 기기에서 소리까지 들으려면 폰과 워치에 해당 언어 음성팩도 있어야 해요.",13,Mint.HINT,false);
        text("Google 번역으로 제공되는 자동 번역은 오류가 있을 수 있어요. 중요한 내용은 원문과 함께 확인하세요.",13,Mint.MUTED,false);
        action("사용 방법 · 출처와 라이선스","help",false,v->info());
        setContentView(root);
    }
    private Button textButton(String label,LinearLayout parent){
        Button b=Mint.action(this,label,null,false);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        parent.addView(b,Mint.gap(this,-1,dp(49),0,6));return b;
    }
    private void row(String lang,LinearLayout parent) {
        Button b=textButton(Travel.name(lang),parent);
        rows.put(lang,b);
        b.setOnClickListener(v->{
            if(working.get()){message("진행 중인 작업이 끝나면 선택해 주세요.");return;}
            if(!TravelPolicy.pair(available,"ko",lang)){
                if(!Travel.online(this,true)){message("Wi-Fi 연결이 필요해요.");return;}
                runJob(new String[]{lang},true);return;
            }
            AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(Travel.name(lang))
                .setPositiveButton("이 언어 사용",(dialog,i)->{
                    PocketMode.prefs(this).edit().putString(PocketMode.WATCH_LANG,lang)
                        .putInt("interpret_source",WatchLanguages.index(lang)).putInt("interpret_target",5).apply();
                    message(Travel.name(lang)+" 통역과 워치 전송을 선택했어요.");
                    finish();
                }).setNegativeButton("닫기",null);
            if(!"en".equals(lang))d.setNeutralButton("팩 삭제",(dialog,i)->removeConfirm(lang));
            d.show();
        });
    }
    private void removeConfirm(String code){
        new AlertDialog.Builder(this).setTitle(Travel.name(code)+" 언어팩을 삭제할까요?")
            .setMessage("ko".equals(code)?"한국어 오프라인 통역이 중단돼요. Wi-Fi에서 다시 받을 수 있어요.":"필요할 때 다시 받을 수 있어요.")
            .setNegativeButton("취소",null).setPositiveButton("삭제",(d,i)->{
                if(!working.compareAndSet(false,true))return;
                new Thread(()->{
                    try{
                        Travel.remove(code);available=Travel.installed();
                        HashSet<String> left=new HashSet<>(passed);
                        if("ko".equals(code))left.clear();else left.remove(code);
                        passed=left;status="언어팩을 삭제했어요.";
                    }catch(Exception e){status="언어팩 삭제를 완료하지 못했어요.";}
                    finally{working.set(false);}
                },"remove-pack").start();
            }).show();
    }
    private static void prepare(Context c,String[] list,boolean download){
        int ok=0,bad=0,done=0;Set<String> verified=new HashSet<>(passed);
        try{
            available=Travel.installed();
            status="내장 음성 인식 모델 확인 중";
            OfflineVoice.prepare(c);
            for(String lang:list){
                if(stop)break;
                ++done;
                if(!download && !TravelPolicy.pair(available,"ko",lang))continue;
                verified.remove(lang);
                String tag=Travel.name(lang)+"  "+done+" / "+list.length;
                try{
                    if(download){
                        if(!Travel.online(c,true)){status="Wi-Fi가 끊겼어요. 연결 후 다시 받아 주세요.";return;}
                        status=tag+" · Wi-Fi로 받는 중";
                        Travel.download(c,lang);
                        available=Travel.installed();
                    }
                    status=tag+" · 양방향 확인 중";
                    String result=Travel.translateLocal("안녕하세요. 물 한 잔 주세요.","ko",lang);
                    String back=Travel.translateLocal(result,lang,"ko");
                    if(result.isEmpty()||back.isEmpty()||result.equals("안녕하세요. 물 한 잔 주세요."))throw new IOException();
                    verified.add(lang);ok++;
                }catch(Exception error){bad++;}
                passed=new HashSet<>(verified);
            }
            status=(stop?"중지했어요. ":"")+"양방향 점검 "+ok+"개 통과"+(bad>0?" · "+bad+"개 재확인 필요":"")+
                (ok==0 && bad==0?" · 언어팩을 먼저 받아 주세요.":" · 발음은 따로 확인해 주세요.");
        }catch(Exception e){status=Travel.error(e);}
        finally{working.set(false);}
    }
    private void runJob(String[] list,boolean download){
        if(!working.compareAndSet(false,true))return;
        stop=false;status="준비 중";render();
        Context app=getApplicationContext();
        new Thread(()->prepare(app,list,download),"travel-packs").start();
    }
    private void render(){
        boolean busy=working.get();
        if(busy)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        int count=0;
        for(String code:TravelPolicy.TRIP)if(TravelPolicy.pair(available,"ko",code))count++;
        summary.setText("여행용 "+count+" / 12개 준비");
        progress.setText(status.isEmpty()?"음성 인식 내장 · 한국어 공통팩은 첫 언어와 함께 받아요.":status);
        all.setText(busy?"지금 작업 후 중지":count==12?"여행 12개 다시 확인":"여행 12개 언어 받기");
        test.setEnabled(!busy);
        common.setText("한국어 공통팩     "+(available.contains("ko")?"받음":"준비 전"));
        String selected=PocketMode.prefs(this).getString(PocketMode.WATCH_LANG,"ja");
        for(String code:rows.keySet()){
            Button b=rows.get(code);
            boolean ready=TravelPolicy.pair(available,"ko",code);
            b.setText(Travel.name(code)+(selected.equals(code)?"  · 선택됨":"")+"     "+
                (ready?(passed.contains(code)?"✓ 양방향 확인":"받음 · 점검 가능"):"Wi-Fi로 받기"));
            b.setTextColor(ready?Mint.GREEN:Mint.TEXT);
        }
    }
    private void cards(){
        String[] languages=new String[TravelPolicy.TRIP.length];
        for(int i=0;i<languages.length;i++)languages[i]=Travel.name(TravelPolicy.TRIP[i]);
        new AlertDialog.Builder(this).setTitle("여행 문장 · 언어 선택").setItems(languages,(d,i)->{
            String code=TravelPolicy.TRIP[i];
            new AlertDialog.Builder(this).setTitle(languages[i]).setItems(TravelPhrases.KO,(b,j)->{
                String text=TravelPhrases.forCode(code)[j];
                TextView big=Mint.text(this,text,25,Mint.TEXT,true);big.setPadding(dp(22),dp(25),dp(22),dp(22));
                new AlertDialog.Builder(this).setTitle(TravelPhrases.KO[j]).setView(big).setNegativeButton("닫기",null)
                    .setPositiveButton("워치로 보내기",(a,k)->new WatchSpeechSender(this).speak(text,code,
                        (sent,info)->runOnUiThread(()->message(info)))).show();
            }).show();
        }).show();
    }
    private void info(){
        StringBuilder s=new StringBuilder("여행 전에 필요한 언어팩을 받아 두세요. 대화 통역에서 언어를 고르고 통역 시작을 누르면 연결 상태에 따라 자동으로 전환돼요.\n\n안경 뒷버튼이나 헤이 엘리스로 불러서 “통역 시작”이라고 말하면 상대방의 다음 한 문장을 한국어로 들려줘요. “물 한 잔 주세요. 이거 워치로 보내줘”라고 하면 내 말만 번역해 보내요.\n\n기기 안에서 음성은 Whisper로 받아쓰고 문장은 Google 번역을 사용해요. 기계 번역의 정확성과 신뢰성에 대한 명시적 또는 묵시적 보증은 없어요. 번역 오류가 있을 수 있어요.\nhttps://cloud.google.com/translate\nhttps://translate.google.com/\n\n");
        try(BufferedReader in=new BufferedReader(new InputStreamReader(getAssets().open("whisper_licenses.txt"),"UTF-8"))){
            String l;while((l=in.readLine())!=null)s.append(l).append('\n');
        }catch(IOException ignored){}
        TextView content=Mint.text(this,s.toString(),14,Mint.TEXT,false);
        android.text.util.Linkify.addLinks(content,android.text.util.Linkify.WEB_URLS);
        content.setLinkTextColor(Mint.GREEN);content.setMovementMethod(LinkMovementMethod.getInstance());
        content.setPadding(dp(22),dp(15),dp(22),dp(18));ScrollView scroll=new ScrollView(this);scroll.addView(content);
        new AlertDialog.Builder(this).setTitle("언어팩 사용 안내").setView(scroll).setPositiveButton("닫기",null).show();
    }
    @Override protected void onResume(){
        super.onResume();ui.post(tick);
        if(!working.get())new Thread(()->{
            try{Set<String> models=Travel.installed();if(!working.get())available=models;}
            catch(Exception e){if(!working.get())status="언어팩 목록을 확인하지 못했어요.";}
        },"installed-packs").start();
    }
    @Override protected void onPause(){
        ui.removeCallbacks(tick);
        if(checkVoice!=null){checkVoice.close();checkVoice=null;}
        super.onPause();
    }
}
