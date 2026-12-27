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
    private long version=-1,playing=-1;
    private boolean reading,follow=true;
    Conversation(Activity a){
        super(a,android.R.style.Theme_Material_NoActionBar);
        owner=a;db=CaptionLog.get(a);prefs=PocketMode.prefs(a);
    }
    private int dp(int n){return Math.round(n*owner.getResources().getDisplayMetrics().density);}
    private GradientDrawable surface(int color){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(18));return g;
    }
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
        b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->action.run());return b;
    }
    protected void onCreate(Bundle saved){
        super.onCreate(saved);
        LinearLayout page=box(true);page.setBackgroundColor(0xff090f14);
        page.setOnApplyWindowInsetsListener((v,i)->{
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(dp(14)+a.left,dp(6)+a.top,dp(14)+a.right,dp(6)+a.bottom);return i;
        });
        LinearLayout head=box(false);
        head.addView(button("‹  홈",this::dismiss));
        TextView title=text("통역",22,white);title.setTypeface(null,1);
        head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        head.addView(button("기록 삭제",this::clearLog));page.addView(head,-1,-2);
        LinearLayout bar=box(false);bar.setBackground(surface(0xff19262f));
        language=button("",this::choose);label();
        bar.addView(language,new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(text("⇄",22,dim));
        TextView ko=text("한국어",16,white);ko.setGravity(Gravity.CENTER);
        bar.addView(ko,new LinearLayout.LayoutParams(0,-2,1));page.addView(bar,-1,-2);
        state=text("",13,dim);page.addView(state,-1,-2);
        FrameLayout body=new FrameLayout(owner);
        list=new ListView(owner);list.setDivider(null);list.setAdapter(adapter);
        list.setVerticalScrollBarEnabled(true);list.setItemsCanFocus(true);
        body.addView(list,-1,-1);
        empty=text("안경 뒷버튼을 눌러 시작하세요.\n\n외국어는 안경으로 들려줘요.\n한국어는 선택한 언어로 표시돼요.\n▶ 재생을 누르면 휴대폰에서 읽어 줘요.",16,dim);
        empty.setGravity(Gravity.CENTER);body.addView(empty,-1,-1);list.setEmptyView(empty);
        page.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout bottom=box(false);
        bottom.addView(text("길게 눌러 복사",13,dim),new LinearLayout.LayoutParams(0,-2,1));
        bottom.addView(button("최신 대화 ↓",()->{follow=true;bottom();}));
        page.addView(bottom,-1,-2);setContentView(page);
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int mode){
                if(mode==SCROLL_STATE_TOUCH_SCROLL)follow=false;
                if(mode==SCROLL_STATE_IDLE && list.getLastVisiblePosition()==rows.size()-1 && !list.canScrollVertically(1))follow=true;
            }
            public void onScroll(AbsListView v,int first,int count,int total){}
        });
    }
    private void label(){language.setText(TextReply.names[TextReply.selected(owner)]+"  ▾");}
    private void choose(){
        new AlertDialog.Builder(owner).setTitle("한국어를 번역할 언어")
            .setSingleChoiceItems(TextReply.names,TextReply.selected(owner),(d,i)->{
                prefs.edit().putInt("localLanguage",i).apply();label();d.dismiss();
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
            boolean active=!GlassesBackgroundService.liveText.isEmpty();
            state.setText(db.error?"기록 저장 공간 확인":active?"●  통역 중   ·   외국어 자동 감지":"●  대화 기록   ·   휴대폰에 저장됨");
            state.setTextColor(db.error?0xffff9688:active?0xffffd65c:dim);
            if(!reading && version!=db.revision){
                reading=true;long readVersion=db.revision;
                int from=Math.max(0,rows.size()-40);
                db.read(from==0?0:rows.get(from).id,result->{
                    reading=false;
                    if(!isShowing()||from>rows.size())return;
                    version=readVersion;
                    rows.subList(from,rows.size()).clear();rows.addAll(result);
                    adapter.notifyDataSetChanged();if(follow)bottom();
                });
            }
            main.postDelayed(this,350);
        }
    };
    protected void onStart(){
        super.onStart();
        phone=new SpeechOutput(owner,msg->main.post(()->{
            if(!isShowing()||playing<0||msg.contains("시작")||msg.contains("준비됨"))return;
            playing=-1;adapter.notifyDataSetChanged();
            if(!msg.contains("완료"))toast(msg);
        }));
        main.post(tick);
    }
    protected void onStop(){
        main.removeCallbacksAndMessages(null);
        if(phone!=null)phone.close();playing=-1;super.onStop();
    }
    private void toast(String s){Toast.makeText(owner,s,Toast.LENGTH_SHORT).show();}
    private void play(CaptionLog.Line line){
        if(playing==line.id){phone.stop();playing=-1;adapter.notifyDataSetChanged();return;}
        if(!phone.isReady()){toast("휴대폰 음성 엔진을 확인해 주세요");return;}
        int i=Arrays.asList(TextReply.names).indexOf(line.target);if(i<0)return;
        String tag=new String[]{"en-US","th-TH","zh-CN","ja-JP","vi-VN","fil-PH","id-ID","es-ES","fr-FR","de-DE","it-IT","pt-BR"}[i];
        phone.stop();playing=line.id;adapter.notifyDataSetChanged();
        phone.interpret(line.ko,Locale.forLanguageTag(tag),false,false);
    }
    private void clearLog(){
        new AlertDialog.Builder(owner).setTitle("통역 기록을 모두 삭제할까요?")
            .setMessage("삭제한 기록은 복구할 수 없어요. 통역 중이라면 이후 대화부터 다시 저장해요.")
            .setNegativeButton("취소",null).setPositiveButton("삭제",(d,i)->{
                phone.stop();playing=-1;
                db.clear(ok->{if(ok){rows.clear();version=-1;follow=true;adapter.notifyDataSetChanged();}else toast("삭제 실패");});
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
            meta.addView(text((reply?"한국어 → "+row.target:"외국어 → 한국어")+"  ·  "+clock.format(new Date(row.time)),12,reply?mint:0xffa9cfff),
                new LinearLayout.LayoutParams(0,-2,1));
            if(reply&&!row.ko.isEmpty()&&!row.ko.startsWith("번역 실패")){
                meta.addView(button(playing==row.id?"■ 중지":"▶ 재생",()->play(row)));
            }
            card.addView(meta,-1,-2);
            if(!row.src.isEmpty())card.addView(text(row.src,16,dim),-1,-2);
            if(!row.ko.isEmpty())card.addView(text(row.ko,reply?20:17,reply?mint:white),-1,-2);
            else if(reply)card.addView(text("번역 대기",14,dim),-1,-2);
            card.setOnLongClickListener(v->{
                owner.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("통역",row.text()));
                toast("원문과 번역을 복사했어요");return true;
            });
            return outer;
        }
    }
}
