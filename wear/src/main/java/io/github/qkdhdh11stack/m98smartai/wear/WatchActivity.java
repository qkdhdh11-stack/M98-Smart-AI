package io.github.qkdhdh11stack.m98smartai.wear;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.os.*;
import android.speech.tts.*;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.Map;

/** A round translation reader. Only a tap on the visible sentence's button can start speech. */
public final class WatchActivity extends Activity {
    private static final int ACCENT=0xff64e8c5, LIGHT=0xfff4fafc, INK=0xff0b302b;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private FrameLayout face;
    private WatchRoute route;
    private boolean showTranslation;
    private final Runnable resetTranslation=()->{ if (this.visible) showLatest(); };
    private final Runnable expiry=()->routeChanged();
    private void routeChanged(){
        ui.removeCallbacks(expiry);
        WatchRoute.Frame f=WatchRoute.current();
        if(f==null)showTranslation=false;
        else ui.postDelayed(expiry,Math.max(200L,WatchRoute.LIFETIME_MS+200L-(SystemClock.elapsedRealtime()-f.received)));
        boolean display=f!=null && !showTranslation;
        if(display && route.getVisibility()!=View.VISIBLE)halt();
        route.setVisibility(display?View.VISIBLE:View.GONE);
        if(display){
            route.setContentDescription("도보 경로. "+f.hint+". 탭하여 확대 또는 축소. 길게 누르면 번역.");
            route.invalidate();
        }
    }
    private TextView language, sentence;
    private ScrollView scroller;
    private Button play;
    private String code="",text="",utterance;
    private String translationId;
    private boolean openLatest;
    private boolean pending,ready,visible;
    private int epoch;
    private TextToSpeech tts;
    private SharedPreferences data;
    private final BroadcastReceiver update=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(WatchRoute.UPDATED.equals(intent.getAction())){routeChanged();return;}
            showTranslation=WatchRoute.current()!=null;
            showLatest();routeChanged();
        }
    };
    private GradientDrawable bg(int color) {
        GradientDrawable d=new GradientDrawable();
        d.setCornerRadius(600);
        d.setColor(color);
        return d;
    }
    private void band(View v,int area,int d) {
        WatchLayout.Box box=WatchLayout.band(d,area);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(box.width,box.height,
                Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        p.topMargin=(face.getHeight()-d)/2+box.top;
        v.setLayoutParams(p);
    }
    private void fit() {
        int d=Math.min(face.getWidth(),face.getHeight());
        if(d<100)return;
        band(language,WatchLayout.LANGUAGE,d);
        band(scroller,WatchLayout.TEXT,d);
        band(play,WatchLayout.PLAY,d);
        WatchLayout.Box room=WatchLayout.band(d,WatchLayout.TEXT);
        int pad=Math.max(2,d/64);
        sentence.setPadding(pad,0,pad,0);
        String value=sentence.getText().toString();
        TextPaint paint=new TextPaint(sentence.getPaint());
        int min=Math.round(d*.083f);
        int px=Math.round(d*(text.isEmpty()?.083f:.129f));
        for(;px>min;px-=2) {
            paint.setTextSize(px);
            StaticLayout size=StaticLayout.Builder.obtain(value,0,value.length(),paint,room.width-2*pad)
                    .setIncludePad(true).setLineSpacing(0,1.04f).build();
            if(size.getHeight()<=room.height)break;
        }
        sentence.setTextSize(TypedValue.COMPLEX_UNIT_PX,Math.max(min,px));
        scroller.post(()->scroller.scrollTo(0,0));
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        openLatest = fromNotification(getIntent());
        getWindow().setDecorFitsSystemWindows(false);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        data=getSharedPreferences(WatchSpeechService.PREFS,MODE_PRIVATE);
        face=new FrameLayout(this);
        face.setBackgroundColor(0xff071016);
        language=new TextView(this);
        language.setGravity(Gravity.CENTER);
        language.setTextColor(ACCENT);
        language.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        language.setIncludeFontPadding(false);
        language.setMaxLines(1);
        language.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,TypedValue.COMPLEX_UNIT_SP);
        language.setBackground(bg(0xff193632));
        language.setOnClickListener(v->{
            boolean next=!data.getBoolean(WatchSpeechService.KEY_VIBRATE,false);
            data.edit().putBoolean(WatchSpeechService.KEY_VIBRATE,next).apply();
            refreshHeader();
            toast(next?"화면 켜짐 상태의 번역 진동 켬":"화면 켜짐 상태의 번역 진동 끔");
        });
        face.addView(language);
        scroller=new ScrollView(this);
        scroller.setFillViewport(true);
        scroller.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroller.setScrollbarFadingEnabled(false);
        scroller.setVerticalScrollBarEnabled(true);
        scroller.setFocusable(true);
        scroller.setOnGenericMotionListener((v,e)->{
            if(e.getAction()!=MotionEvent.ACTION_SCROLL ||
                    !e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER))return false;
            int dy=Math.round(-e.getAxisValue(MotionEvent.AXIS_SCROLL)*
                    ViewConfiguration.get(this).getScaledVerticalScrollFactor());
            scroller.scrollBy(0,dy);
            return true;
        });
        sentence=new TextView(this);
        sentence.setTextColor(LIGHT);
        sentence.setGravity(Gravity.CENTER);
        sentence.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        sentence.setLineSpacing(0,1.04f);
        sentence.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        sentence.setTextSize(18);
        scroller.addView(sentence,new ScrollView.LayoutParams(-1,-2));
        face.addView(scroller);
        play=new Button(this);
        play.setAllCaps(false);
        play.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        play.setGravity(Gravity.CENTER);
        play.setMaxLines(1);
        play.setIncludeFontPadding(false);
        play.setMinHeight(0);play.setMinimumHeight(0);
        play.setMinWidth(0);play.setMinimumWidth(0);
        play.setStateListAnimator(null);
        play.setBackgroundTintList(null);
        play.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,TypedValue.COMPLEX_UNIT_SP);
        play.setPadding(4,0,4,0);
        play.setOnClickListener(v->toggleSpeech());
        face.addView(play);
        route=new WatchRoute(this);
        route.setVisibility(View.GONE);
        route.setOnLongClickListener(v->{showTranslation=true;routeChanged();toast("언어를 길게 누르면 경로로 돌아가요.");return true;});
        language.setOnLongClickListener(v->{
            if(WatchRoute.current()==null)return false;
            showTranslation=false;routeChanged();return true;
        });
        face.addView(route,-1,-1);
        face.addOnLayoutChangeListener((v,l,t,r,b,pl,pt,pr,pb)->{
            if(r-l!=pr-pl||b-t!=pb-pt)fit();
        });
        setContentView(face);
        WatchArrival.askOnce(this);
    }
    private void toggleSpeech() {
        if (utterance != null || pending) { halt(); return; }
        if (text.isEmpty() || !visible || WatchLayout.locale(code) == null) return;
        if (!java.util.Objects.equals(translationId,WatchSpeechService.latest(this).get(WatchSpeechService.KEY_ID))) {
            showLatest();
            return;
        }
        pending = true;
        controls();
        if (ready) speak();
        else if (tts == null) initSpeech();
    }

    private static boolean fromNotification(Intent intent) {
        return intent != null && WatchArrival.OPEN.equals(intent.getAction());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openLatest = fromNotification(intent);
        if (visible) displayLatest();
    }

    private void displayLatest() {
        if (openLatest) {
            showTranslation = true;
            openLatest = false;
        }
        showLatest();
        routeChanged();
    }

    @Override protected void onResume() {
        super.onResume();
        showLatest();
        if (route.getVisibility() != View.VISIBLE) WatchArrival.clear(this);
    }
    private void refreshHeader() {
        boolean vibrate=data.getBoolean(WatchSpeechService.KEY_VIBRATE,false);
        String name=text.isEmpty()?"번역 대기 중":WatchLayout.label(code);
        language.setText(name+(vibrate?"  •":""));
        language.setContentDescription(name+", 화면 켜짐 상태의 번역 진동 "+(vibrate?"켜짐":"꺼짐")+", 눌러서 변경");
    }
    private void controls() {
        boolean busy=pending||utterance!=null;
        boolean have=!text.isEmpty() && WatchLayout.locale(code)!=null;
        play.setEnabled(have || busy);
        play.setText(pending?"준비 중":busy?"멈추기":"말하기");
        play.setContentDescription(busy?"현지어 읽기 멈추기":"화면의 현지어 문장 말하기");
        play.setTextColor(!have?0xffafc2cb:busy?ACCENT:INK);
        play.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x50ffffff),
                bg(!have?0xff1a2b34:busy?0xff21443f:ACCENT),bg(LIGHT)));
    }
    private void showLatest() {
        ui.removeCallbacks(resetTranslation);
        Map<String,?> latest=WatchSpeechService.latest(this);
        if (visible && latest.containsKey(WatchSpeechService.KEY_TEXT))
            ui.postDelayed(resetTranslation,WatchSpeechService.remaining(latest));
        String id=(String)latest.get(WatchSpeechService.KEY_ID);
        String next=latest.get(WatchSpeechService.KEY_TEXT) instanceof String ?
                (String)latest.get(WatchSpeechService.KEY_TEXT):"";
        String lang=latest.get(WatchSpeechService.KEY_LANG) instanceof String ?
                (String)latest.get(WatchSpeechService.KEY_LANG):"";
        // Clear the display without cutting off speech the user already started.
        if((!next.equals(text)||!lang.equals(code)||!java.util.Objects.equals(translationId,id))
                && !(next.isEmpty() && utterance!=null)) halt();
        text=next;code=lang;translationId=id;
        refreshHeader();
        Locale locale=WatchLayout.locale(code);
        if(locale!=null)sentence.setTextLocale(locale);
        sentence.setText(text.isEmpty()?"폰에서 번역을 보내면\n여기에 표시돼요.":text);
        controls();
        fit();
    }
    private void toast(String message) {Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}
    private void halt() {
        pending=false;
        utterance=null;
        if(tts!=null && ready)tts.stop();
        controls();
    }
    private void initSpeech() {
        int token=++epoch;
        try {
            tts=new TextToSpeech(getApplicationContext(),status->ui.post(()->{
                if(token!=epoch || !visible || tts==null)return;
                if(status!=TextToSpeech.SUCCESS){resetEngine();toast("워치 음성 설정을 확인해 주세요.");return;}
                ready=true;
                tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                    @Override public void onStart(String id){}
                    @Override public void onDone(String id){done(id,false);}
                    @Override public void onError(String id){done(id,true);}
                    @Override public void onStop(String id,boolean interrupted){done(id,false);}
                });
                if(pending)speak();
            }));
            ui.postDelayed(()->{
                if(token==epoch && !ready) {
                    resetEngine();
                    if(visible)toast("음성을 준비하지 못했어요. 다시 눌러 주세요.");
                }
            },10000);
        } catch(RuntimeException e){resetEngine();toast("워치의 음성 엔진을 확인해 주세요.");}
    }
    private void done(String id,boolean error) {
        ui.post(()->{
            if(!visible||id==null||!id.equals(utterance))return;
            utterance=null;
            controls();
            if(error)toast("워치의 언어 음성팩과 연결을 확인해 주세요.");
        });
    }
    private void speak() {
        if(!visible||!pending||!ready||tts==null)return;
        // The reader may have been waiting for the voice engine while a new message arrived.
        if (!java.util.Objects.equals(translationId,WatchSpeechService.latest(this).get(WatchSpeechService.KEY_ID))) {
            halt();
            showLatest();
            return;
        }
        pending=false;
        controls();
        Locale locale=WatchLayout.locale(code);
        if(locale==null||text.isEmpty())return;
        AudioManager sound=getSystemService(AudioManager.class);
        if(sound==null||sound.getDevices(AudioManager.GET_DEVICES_OUTPUTS).length==0){
            toast("워치 소리 출력을 확인해 주세요.");return;
        }
        if(sound.getStreamVolume(AudioManager.STREAM_MUSIC)==0) {
            toast("워치 미디어 음량을 올려 주세요.");return;
        }
        try {
            if(tts.setLanguage(locale)<0) {
                toast(WatchLayout.label(code)+" 음성팩을 확인해 주세요.");return;
            }
            final String id="local-"+System.nanoTime();
            utterance=id;
            controls();
            tts.setSpeechRate(.95f);
            if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,id)!=TextToSpeech.SUCCESS)done(id,true);
        } catch(RuntimeException error) {
            halt();toast("읽을 수 없어요. 워치 음성 설정을 확인해 주세요.");
        }
    }
    private void resetEngine(){
        ++epoch;
        halt();
        if(tts!=null){tts.shutdown();tts=null;}
        ready=false;
    }
    @Override protected void onStart() {
        super.onStart();
        visible=true;
        TileVoice.stop();
        IntentFilter filter=new IntentFilter(WatchSpeechService.ACTION_TRANSLATION_UPDATED);
        filter.addAction(WatchRoute.UPDATED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(update,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(update,filter);
        displayLatest();
    }
    @Override protected void onStop(){
        visible=false;
        unregisterReceiver(update);
        resetEngine();
        ui.removeCallbacksAndMessages(null);
        super.onStop();
    }
}
