package io.github.qkdhdh11stack.m98smartai;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class Conversation extends Dialog {
    private final Activity owner;
    private final CaptionLog db;
    private final SharedPreferences prefs;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ArrayList<CaptionLog.Line> rows=new ArrayList<>();
    private final Lines adapter=new Lines();
    private final SimpleDateFormat clock=new SimpleDateFormat("HH:mm",Locale.KOREA);
    private final SimpleDateFormat stamp=new SimpleDateFormat("M월 d일  HH:mm",Locale.KOREA);
    private final int dim=0xffadbdc6,white=0xfff4f9fc,mint=0xff72e9cb;
    private ListView list;
    private TextView state,language,empty;
    private SpeechOutput phone;
    private LinearLayout face,historyActions,directionBar;
    private TextView selectedLang,opposite,subtitle;
    private boolean typingKorean=false;
    private FrameLayout history;
    private TextView modeKey,erase,listen;
    private Side upper,lower;
    private final class Side extends BaseAdapter {
        final ListView panel=new ListView(owner);
        final boolean foreign;
        boolean auto=true;
        Side(boolean foreign){
            this.foreign=foreign;
            panel.setDivider(null);panel.setAdapter(this);
            panel.setOnScrollListener(new AbsListView.OnScrollListener(){
                public void onScrollStateChanged(AbsListView v,int state){
                    if(state==SCROLL_STATE_TOUCH_SCROLL)auto=false;
                    if(state==SCROLL_STATE_IDLE && !panel.canScrollVertically(1))auto=true;
                }
                public void onScroll(AbsListView v,int first,int count,int total){}
            });
        }
        void refresh(){
            notifyDataSetChanged();
            if(auto && !logMode)panel.post(()->{
                if(auto && !logMode && isShowing()){
                    panel.setSelection(getCount()-1);
                    panel.post(()->{
                        if(!auto||panel.getChildCount()==0)return;
                        int diff=panel.getChildAt(panel.getChildCount()-1).getBottom()-panel.getHeight();
                        if(diff>0)panel.scrollListBy(diff);
                    });
                }
            });
        }
        public int getCount(){return Math.max(1,rows.size());}
        public CaptionLog.Line getItem(int i){return rows.isEmpty()?null:rows.get(i);}
        public long getItemId(int i){return rows.isEmpty()?0:getItem(i).id;}
        public View getView(int i,View ignored,ViewGroup parent){
            CaptionLog.Line row=getItem(i);
            if(row==null){
                TextView hint=text(foreign?"…":"안경 뒷버튼을 누르거나 텍스트를 입력하세요.",16,dim);
                hint.setGravity(Gravity.CENTER);return hint;
            }
            boolean reply=!row.target.isEmpty();
            String shown=foreign?(reply?row.ko:row.src):(reply?row.src:row.ko);
            boolean translated=foreign==reply;
            LinearLayout card=box(true);card.setPadding(dp(4),dp(4),dp(4),dp(5));
            if(i==0||!row.session.equals(rows.get(i-1).session)){
                TextView date=text(stamp.format(new Date(row.time)),12,dim);date.setGravity(Gravity.CENTER);
                card.addView(date,-1,-2);
            }
            String prefix=!foreign&&reply&&row.reviewed?"보정 · ":"";
            TextView words=text(shown.isEmpty()?"…":prefix+shown,foreign?20:17,translated?mint:white);
            words.setBackground(surface(translated?0xff12342f:0xff1b222b));
            words.setPadding(dp(13),dp(10),dp(13),dp(10));
            words.setOnLongClickListener(v->{
                if(shown.isEmpty())return false;
                owner.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("통역",shown));
                toast("복사했어요");return true;
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.setMargins(translated?0:dp(25),0,translated?dp(25):0,0);
            card.addView(words,lp);
            if(!foreign&&reply&&row.ko.startsWith("번역 실패")){
                card.addView(button("다시 시도",()->db.retry(row)));
            }else if(!foreign&&reply&&!row.ko.isEmpty()){
                TextView replay=button(playing==row.id?"■ 중지":"▶ "+row.target+" 재생",()->play(row));
                LinearLayout.LayoutParams playBox=new LinearLayout.LayoutParams(-2,-2);playBox.gravity=Gravity.END;playBox.topMargin=dp(5);card.addView(replay,playBox);
            }
            return card;
        }
    }
    private boolean logMode;
    private CaptionLog.Line current;
    private void redraw(){
        adapter.notifyDataSetChanged();
        if(!logMode){upper.refresh();lower.refresh();}
        current=null;
        for(int i=rows.size()-1;i>=0;i--){
            CaptionLog.Line x=rows.get(i);
            if(!x.target.isEmpty()&&x.target.equals(TextReply.names[TextReply.selected(owner)])){
                if(!x.ko.isEmpty()&&!x.ko.startsWith("번역 실패"))current=x;
                break;
            }
        }
        boolean canPlay=current!=null;
        listen.setEnabled(playing!=-1||canPlay);
        listen.setAlpha(listen.isEnabled()?1f:.4f);
        listen.setText(playing!=-1?"■  중지":"▶  재생");
    }
    private void switchMode(){
        logMode=!logMode;
        history.setVisibility(logMode?View.VISIBLE:View.GONE);
        historyActions.setVisibility(history.getVisibility());erase.setVisibility(history.getVisibility());
        face.setVisibility(logMode?View.GONE:View.VISIBLE);
        directionBar.setVisibility(history.getVisibility());
        subtitle.setText(logMode?"대화 모드":"마주보기");
        modeKey.setText(logMode?"마주보기":"대화 모드");
        if(logMode){follow=true;bottom();}else{upper.auto=lower.auto=true;redraw();}
    }
    void enter(int mode){
        if(mode==1&&logMode)switchMode();
        if(mode==2)main.post(()->{if(isShowing())input(true);});
    }
    private void input(boolean toLocal){
        int code=TextReply.selected(owner);
        boolean[] forward={toLocal};
        LinearLayout sheet=box(true);
        sheet.setPadding(dp(18),dp(14),dp(18),dp(10));sheet.setBackground(surface(0xff232d35));
        EditText edit=new EditText(owner);edit.setHint("텍스트 입력");edit.setTextColor(white);edit.setHintTextColor(dim);
        edit.setMaxLines(5);edit.setMinLines(2);edit.setGravity(Gravity.TOP|Gravity.START);
        edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(800)});
        Dialog dialog=new Dialog(owner);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        TextView direction=button("",()->{});
        Runnable label=()->direction.setText(forward[0]?"한국어     ⇄     "+TextReply.names[code]:TextReply.names[code]+"     ⇄     한국어");
        direction.setOnClickListener(v->{forward[0]=!forward[0];label.run();});label.run();
        sheet.addView(direction,-1,-2);sheet.addView(edit,-1,-2);
        LinearLayout actions=box(false);actions.addView(button("전체 삭제",()->edit.setText("")));
        actions.addView(new Space(owner),new LinearLayout.LayoutParams(0,1,1));
        actions.addView(button("취소",dialog::dismiss));space(actions);
        TextView go=button("  번역  ",()->{
            String value=edit.getText().toString().trim();
            if(value.isEmpty())return;
            db.typed(value,code,forward[0]);dialog.dismiss();
        });
        go.setBackground(surface(0xff164e48));actions.addView(go);
        sheet.addView(actions,-1,-2);dialog.setContentView(sheet);
        Window win=dialog.getWindow();win.setGravity(Gravity.BOTTOM);
        win.setBackgroundDrawableResource(android.R.color.transparent);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        edit.requestFocus();dialog.show();win.setLayout(-1,-2);
    }
    private long version=-1,playing=-1;
    private boolean follow=true;
    Conversation(Activity a){
        super(a,android.R.style.Theme_Material_NoActionBar);
        owner=a;db=CaptionLog.get(a);prefs=PocketMode.prefs(a);
    }
    private int dp(int n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    private GradientDrawable surface(int color){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(18));return g;
    }
    private void space(LinearLayout row){row.addView(new Space(owner),dp(7),dp(7));}
    private LinearLayout box(boolean vertical){
        LinearLayout l=new LinearLayout(owner);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    private TextView text(String s,int size,int color){
        TextView t=new TextView(owner);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setLineSpacing(dp(2),1);t.setPadding(dp(8),dp(5),dp(8),dp(5));return t;
    }
    private TextView button(String s,Runnable action){
        TextView b=text(s,15,mint);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(46));
        b.setMinWidth(dp(46));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x446ee9cb),surface(0xff192932),null));
        b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->action.run());return b;
    }
    protected void onCreate(Bundle saved){
        super.onCreate(saved);
        LinearLayout page=box(true);page.setBackgroundColor(0xff0b151c);
        page.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(dp(14)+a.left,dp(6)+a.top,dp(14)+a.right,dp(6)+a.bottom);return i;
        });
        LinearLayout head=box(false);
        TextView settings=button("‹",this::dismiss);settings.setContentDescription("내 안경 홈으로");
        settings.setTextColor(white);settings.setTextSize(27);head.addView(settings,dp(48),dp(48));
        LinearLayout titles=box(true);
        TextView title=text("통역",21,white);title.setTypeface(null,1);title.setPadding(dp(6),0,0,0);
        subtitle=text("대화 모드",13,dim);subtitle.setPadding(dp(6),0,0,dp(4));
        titles.addView(title);titles.addView(subtitle);
        head.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        modeKey=button("마주보기",this::switchMode);head.addView(modeKey);space(head);
        erase=button("⋮",()->new AlertDialog.Builder(owner).setItems(new String[]{"안경 연결 및 설정","전체 기록 삭제"},(d,i)->{if(i==0)dismiss();else clearLog();}).show());
        erase.setContentDescription("설정과 기록 관리");erase.setTextSize(23);
        head.addView(erase,dp(48),dp(48));page.addView(head,-1,-2);
        directionBar=box(false);directionBar.setPadding(0,dp(8),0,0);
        selectedLang=button("",this::choose);selectedLang.setTextColor(white);
        opposite=button("",this::choose);opposite.setTextColor(white);
        directionBar.addView(selectedLang,new LinearLayout.LayoutParams(0,-2,1));
        TextView swap=button("⇆",()->{typingKorean=!typingKorean;label();});
        swap.setContentDescription("텍스트 번역 방향 바꾸기");swap.setTextSize(21);swap.setTextColor(dim);
        space(directionBar);directionBar.addView(swap,dp(48),dp(46));space(directionBar);
        directionBar.addView(opposite,new LinearLayout.LayoutParams(0,-2,1));
        page.addView(directionBar,-1,-2);
        state=text("",13,dim);page.addView(state,-1,-2);
        face=box(true);
        LinearLayout top=box(true);top.setRotation(180);
        language=button("",this::choose);label();
        LinearLayout topBar=box(false);topBar.setPadding(0,dp(6),0,dp(6));topBar.addView(language);
        topBar.addView(new Space(owner),new LinearLayout.LayoutParams(0,1,1));
        topBar.addView(button("↓",()->{upper.auto=true;upper.refresh();}));
        space(topBar);topBar.addView(button("⌨",()->input(false)));top.addView(topBar,-1,-2);
        upper=new Side(true);
        top.addView(upper.panel,new LinearLayout.LayoutParams(-1,0,1));
        face.addView(top,new LinearLayout.LayoutParams(-1,0,1));
        View divider=new View(owner);divider.setBackgroundColor(0xff52616c);face.addView(divider,-1,dp(1));
        LinearLayout low=box(true),lowBar=box(false);
        lowBar.setPadding(0,dp(6),0,dp(6));lowBar.addView(button("한국어  ▾",this::choose));
        space(lowBar);lowBar.addView(button("↓",()->{lower.auto=true;lower.refresh();}));
        lowBar.addView(new Space(owner),new LinearLayout.LayoutParams(0,1,1));
        listen=button("▶  재생",()->{
            if(playing!=-1){phone.stop();playing=-1;redraw();}
            else if(current!=null)play(current);
        });
        listen.setBackground(surface(0xff143932));listen.setEnabled(false);lowBar.addView(listen);
        low.addView(lowBar,-1,-2);
        lower=new Side(false);
        low.addView(lower.panel,new LinearLayout.LayoutParams(-1,0,1));
        TextView keyboard=button("⌨   텍스트 입력",()->input(true));keyboard.setBackground(surface(0xff19262f));
        low.addView(keyboard,-1,-2);face.addView(low,new LinearLayout.LayoutParams(-1,0,1));
        page.addView(face,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout body=history=new FrameLayout(owner);body.setVisibility(View.GONE);
        list=new ListView(owner);list.setDivider(null);list.setAdapter(adapter);
        list.setVerticalScrollBarEnabled(true);list.setItemsCanFocus(true);
        body.addView(list,-1,-1);
        empty=text("안경 뒷버튼을 눌러 시작하세요.\n다시 누르면 대화가 모두 사라져요.\n\n외국어는 안경으로 들려줘요.\n한국어는 선택한 언어로 표시돼요.\n▶ 재생을 누르면 휴대폰에서 읽어 줘요.",16,dim);
        empty.setOnClickListener(v->input(typingKorean));empty.setGravity(Gravity.CENTER);body.addView(empty,-1,-1);list.setEmptyView(empty);
        page.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bottom=historyActions=box(false);bottom.setVisibility(View.GONE);
        bottom.addView(button("⌨   텍스트 입력",()->input(typingKorean)),new LinearLayout.LayoutParams(0,-2,1));
        space(bottom);bottom.addView(button("최신 대화 ↓",()->{follow=true;bottom();}));
        page.addView(bottom,-1,-2);setContentView(page);switchMode();
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int mode){
                if(mode==SCROLL_STATE_TOUCH_SCROLL)follow=false;
                if(mode==SCROLL_STATE_IDLE && list.getLastVisiblePosition()==rows.size()-1 && !list.canScrollVertically(1))follow=true;
            }
            public void onScroll(AbsListView v,int first,int count,int total){}
        });
    }
    private void label(){
        String target=TextReply.names[TextReply.selected(owner)]+"  ▾";
        language.setText(target);
        selectedLang.setText(typingKorean?"한국어  ▾":target);
        opposite.setText(typingKorean?target:"한국어  ▾");
    }
    private void choose(){
        new AlertDialog.Builder(owner).setTitle("한국어를 번역할 언어")
            .setSingleChoiceItems(TextReply.names,TextReply.selected(owner),(d,i)->{
                prefs.edit().putInt("localLanguage",i).apply();label();d.dismiss();redraw();
            }).show();
    }
    private void bottom(){
        if(rows.isEmpty())return;
        list.post(()->{
            if(!follow||rows.isEmpty()||!isShowing())return;
            list.setSelection(rows.size()-1);
            list.post(()->{
                if(!follow||list.getChildCount()==0)return;
                View last=list.getChildAt(list.getChildCount()-1);
                if(last.getBottom()>list.getHeight())list.scrollListBy(last.getBottom()-list.getHeight());
            });
        });
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!isShowing())return;
            String light=prefs.getBoolean("enabled",false)?prefs.getString("light","대기"):"대기";
            boolean linked=prefs.getBoolean("connected",false)&&prefs.getBoolean("enabled",false);
            String status=linked?prefs.getString("state","대기"):"‹  내 안경에서 연결하세요";
            state.setText(GlassesBackgroundService.lampText(light)+"  ·  "+status);
            state.setOnClickListener(v->dismiss());
            state.setTextColor(GlassesBackgroundService.lampColor(light));
            syncRows();

        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener stateChanged=(prefs,key)->{
        if(!main.hasCallbacks(tick))main.post(tick);
    };
    private long epoch=-1;
    private final Runnable resetView=()->{if(isShowing())syncRows();};
    private void syncRows(){
        if(version==db.revision)return;
        boolean reset;
        synchronized(db){
            reset=epoch!=db.generation;epoch=db.generation;
            version=db.revision;rows.clear();rows.addAll(db.snapshot());
        }
        if(reset){
            if(playing!=-1)phone.stop();
            playing=-1;follow=upper.auto=lower.auto=true;
            upper.notifyDataSetChanged();lower.notifyDataSetChanged();
        }
        redraw();if(logMode&&follow)bottom();
    }
    protected void onStart(){
        super.onStart();
        phone=new SpeechOutput(owner,msg->main.post(()->{
            if(!isShowing()||playing<0||msg.contains("시작")||msg.contains("준비됨"))return;
            playing=-1;redraw();
            if(!msg.contains("완료"))toast(msg);
        }));
        prefs.registerOnSharedPreferenceChangeListener(stateChanged);
        db.onReset=resetView;db.onChange=resetView;main.post(tick);
    }
    protected void onStop(){
        prefs.unregisterOnSharedPreferenceChangeListener(stateChanged);
        if(db.onReset==resetView)db.onReset=null;
        if(db.onChange==resetView)db.onChange=null;
        rows.clear();current=null;version=-1;
        main.removeCallbacksAndMessages(null);
        if(phone!=null)phone.close();playing=-1;super.onStop();
    }
    private void toast(String s){Toast.makeText(owner,s,Toast.LENGTH_SHORT).show();}
    private void play(CaptionLog.Line line){
        if(epoch!=db.generation)return;
        if(playing==line.id){phone.stop();playing=-1;redraw();return;}
        if(!phone.isReady()){toast("휴대폰 음성 엔진을 확인해 주세요");return;}
        int i=Arrays.asList(TextReply.names).indexOf(line.target);if(i<0)return;
        String tag=new String[]{"en-US","th-TH","zh-CN","ja-JP","vi-VN","fil-PH","id-ID","es-ES","fr-FR","de-DE","it-IT","pt-BR"}[i];
        phone.stop();playing=line.id;redraw();
        phone.interpret(line.ko,Locale.forLanguageTag(tag),false,false);
    }
    private void clearLog(){
        new AlertDialog.Builder(owner).setTitle("통역 기록을 모두 삭제할까요?")
            .setMessage("삭제한 기록은 복구할 수 없어요. 통역 중이라면 이후 대화부터 다시 표시해요.")
            .setNegativeButton("취소",null).setPositiveButton("삭제",(d,i)->{
                phone.stop();playing=-1;
                db.clear();syncRows();
            }).show();
    }
    private final class Lines extends BaseAdapter {
        public int getCount(){return rows.size();}
        public CaptionLog.Line getItem(int i){return rows.get(i);}
        public long getItemId(int i){return rows.get(i).id;}
        public boolean hasStableIds(){return true;}
        public View getView(int i,View ignored,ViewGroup parent){
            CaptionLog.Line row=rows.get(i);boolean reply=!row.target.isEmpty();
            LinearLayout outer=box(true);outer.setPadding(0,dp(4),0,dp(4));
            if(i==0||!row.session.equals(rows.get(i-1).session)){
                TextView date=text(stamp.format(new Date(row.time)),13,dim);date.setGravity(Gravity.CENTER);
                outer.addView(date,-1,-2);
            }
            LinearLayout card=box(true);card.setPadding(dp(7),dp(6),dp(7),dp(7));
            card.setBackground(surface(reply?0xff123b37:0xff17212d));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.setMargins(reply?dp(24):0,0,reply?0:dp(24),0);outer.addView(card,lp);
            LinearLayout meta=box(false);
            meta.addView(text((reply?"한국어 → "+row.target:"외국어 → 한국어")+(row.reviewed?" · 보정":"")+"  ·  "+clock.format(new Date(row.time)),12,reply?mint:0xffa9cfff),
                new LinearLayout.LayoutParams(0,-2,1));
            if(reply&&row.ko.startsWith("번역 실패")){
                meta.addView(button("다시 시도",()->db.retry(row)));
            }else if(reply&&!row.ko.isEmpty()){
                meta.addView(button(playing==row.id?"■ 중지":"▶ 재생",()->play(row)));
            }
            card.addView(meta,-1,-2);
            if(!row.src.isEmpty())card.addView(text(row.src,16,dim),-1,-2);
            if(!row.ko.isEmpty())card.addView(text(row.ko,reply?20:17,reply?mint:white),-1,-2);
            else if(reply)card.addView(text("번역 대기",14,dim),-1,-2);

            return outer;
        }
    }
}
