package io.github.qkdhdh11stack.m98smartai;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.*;

/** Shared native controls and color roles for Mint Night. No network resources. */
final class Mint {
    static final int BG=0xff0d151c, CARD=0xff19262f, TEXT=0xfff4fafc, MUTED=0xff9cacb9,
            HINT=0xffb6c6ce, LINE=0xff2d3b45, GREEN=0xff64e8c5, INK=0xff0b302b,
            SOFT=0xff1d3736, RAIL=0xff1c2a33, BLUE=0xffa9bcff, PEACH=0xffffc799,
            LILAC=0xffc5a9ff, STOP=0xffffaea8, STOP_BG=0xff3c292c;
    static int dp(Context c,int units) { return Math.round(c.getResources().getDisplayMetrics().density * units); }
    static boolean compact(Context c) {
        android.content.res.Configuration config=c.getResources().getConfiguration();
        return config.screenHeightDp < 700 || config.screenWidthDp < 360;
    }
    static void edges(Activity a,View page, int sides,int bottom) {
        edges(a.getWindow(),page,sides,bottom);
    }
    static void edges(android.view.Window window,View page,int sides,int bottom) {
        Context a=page.getContext();
        if(Build.VERSION.SDK_INT>=30) window.setDecorFitsSystemWindows(false);
        page.setBackgroundColor(BG);
        page.setOnApplyWindowInsetsListener((v,w)->{
            int l=0,r=0,t=0,b=0;
            if(Build.VERSION.SDK_INT>=30) {
                android.graphics.Insets s=w.getInsets(WindowInsets.Type.systemBars() |
                        WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                t=s.top; b=s.bottom; l=s.left; r=s.right;
            }
            v.setPadding(dp(a,sides)+l,t,dp(a,sides)+r,dp(a,bottom)+b);
            return w;
        });
    }
    static LinearLayout box(Context c,boolean vertical) {
        LinearLayout result=new LinearLayout(c);
        result.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!vertical){result.setGravity(Gravity.CENTER_VERTICAL);result.setBaselineAligned(false);}
        return result;
    }
    static LinearLayout.LayoutParams lp(int w,int h,float weight) {
        return new LinearLayout.LayoutParams(w,h,weight);
    }
    static LinearLayout.LayoutParams gap(Context c,int w,int h,float weight,int top) {
        LinearLayout.LayoutParams p=lp(w,h,weight);
        p.topMargin=dp(c,top);
        return p;
    }
    static void detach(View v) {
        if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);
    }
    static GradientDrawable round(Context c,int color,int r) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c,r));
        return d;
    }
    static Drawable surface(Context c,int color,int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x2964e8c5),
                round(c,color,radius),round(c,0xffffffff,radius));
    }
    static TextView text(Context c,String s,int size,int color,boolean bold) {
        TextView v=new TextView(c);
        v.setIncludeFontPadding(false);
        v.setText(s);
        v.setTextColor(color);
        v.setTextSize(size);
        v.setLetterSpacing(-.022f);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        return v;
    }
    static void single(TextView v,int min,int max) {
        v.setMaxLines(1);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setAutoSizeTextTypeUniformWithConfiguration(min,max,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    }
    static MintIcon symbol(Context c,String n,int color,int size) {
        return new MintIcon(n,color,dp(c,size));
    }
    static ImageView icon(Context c,String n,int color,int size) {
        ImageView image=new ImageView(c);
        image.setImageDrawable(symbol(c,n,color,size));
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }
    static ImageView tool(Context c,String n,String desc,View.OnClickListener click) {
        ImageView i=icon(c,n,TEXT,23);
        i.setContentDescription(desc);
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        i.setBackground(surface(c,CARD,28));
        i.setFocusable(true);
        i.setOnClickListener(click);
        return i;
    }
    static void mark(TextView v,String n,int color,int size) {
        v.setCompoundDrawablePadding(dp(v.getContext(),6));
        v.setCompoundDrawablesRelative(n==null?null:symbol(v.getContext(),n,color,size),null,null,null);
    }
    static TextView label(Context c,String icon,String text,int color) {
        TextView v=text(c,text,14,color,true);
        v.setGravity(Gravity.CENTER_VERTICAL);
        mark(v,icon,color,18);
        return v;
    }
    static void talkAction(Button b,String icon,boolean enabled,boolean stop,boolean playing) {
        b.setEnabled(enabled);
        int bg=enabled ? (stop?STOP_BG:GREEN) : SOFT;
        int fg=enabled ? (stop?STOP:INK) : MUTED;
        style(b,icon,bg,fg,17,playing?12:22,true);
    }
    static void style(Button b,String icon,int bg,int fg,int sp,int pad) {
        style(b,icon,bg,fg,sp,pad,false);
    }
    private static void style(Button b,String icon,int bg,int fg,int sp,int pad,boolean explicitColors) {
        Context c=b.getContext();
        b.setAllCaps(false);
        b.setIncludeFontPadding(false);
        b.setStateListAnimator(null);
        b.setMinimumWidth(0); b.setMinWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setBackgroundTintList(null);
        if (explicitColors) {
            // The dialogue renderer already resolved the button's current state.
            b.setTextColor(fg);
            b.setBackground(surface(c,bg,17));
        } else {
            b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},
                    new int[]{bg==GREEN?0xff55736d:0xff84939d,fg}));
            GradientDrawable normal=round(c,bg,17);
            normal.setColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},
                    new int[]{bg==GREEN?0xff293f40:CARD,bg}));
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35ffffff),normal,round(c,TEXT,17)));
        }
        b.setPadding(dp(c,pad),0,dp(c,pad),0);
        b.setLetterSpacing(-.018f);
        mark(b,icon,fg,sp>=16?21:18);
        single(b,Math.max(11,sp-4),sp);
    }
    static Button action(Context c,String title,String icon,boolean primary) {
        Button b=new Button(c);
        b.setText(title);
        style(b,icon,primary?GREEN:RAIL,primary?INK:TEXT,16,14);
        return b;
    }
    static void help(Activity a) {
        LinearLayout sheet=box(a,true);
        int inset=dp(a,20);
        sheet.setPadding(inset,inset,inset,inset);
        sheet.setBackground(round(a,CARD,24));
        sheet.addView(text(a,"안경 버튼 안내",21,TEXT,true));
        String[][] options={{"camera","앞버튼","자동 설명을 켜면 앞버튼을 누를 때마다 블루투스 미리보기를 Gemini에 보내 설명해요. 새로 찍으려면 뒷버튼으로 “미리보기 찍어 줘”라고 해도 돼요. 고화질 원본은 폰의 ‘사진 설명 → 안경 촬영’에서 Wi-Fi로 받아요."},
                {"mic","뒷버튼","AI에게 질문할 때 한 번 누르고 시작음 뒤에 한국어로 말해 주세요. 답변 중 다시 누르면 멈춰요."},
                {"wave","터치로 통역","아래 스위치와 주머니 모드를 켜 주세요. 대기 중 안경을 한 번 터치하고 시작음 뒤에 상대방이 말하면 한국어로 통역해 안경으로 들려줘요. 주변이 시끄러워 듣기가 계속되면 한 번 더 터치해서 그때까지 들은 말을 통역할 수 있어요. 폰이 잠겨 있어도 대화 통역의 ‘기록’에 원문과 번역이 남아요."},
                {"watch","워치 전송","“물 한 잔 주세요. 워치로 보내줘”라고 말하세요. 직전 말을 보내려면 답변이 끝난 후 다시 호출해서 “워치로 보내줘”라고 하세요."},
                {"send","날씨와 길찾기","홈에서 위치를 켜고 “현재 날씨는?” 또는 “서울역까지 길 안내해 줘”라고 해 보세요."},
                {"logo","헤이 엘리스","안경의 음성 호출어예요. 잠금 상태에서는 주머니 모드를 켜 주세요."}};
        TextView touchNote=text(a,"",14,TEXT,false);
        TextView questionNote=text(a,"",14,TEXT,false);
        for(String[] row:options) {
            sheet.addView(label(a,row[0],row[1],GREEN),gap(a,-1,-2,0,17));
            sheet.addView(text(a,row[2],14,TEXT,false),gap(a,-1,-2,0,5));
            if ("wave".equals(row[0])) {
                Switch tap=new Switch(a);
                tap.setText("이 안경에서 터치로 통역 (시험)");
                tap.setTextColor(GREEN);
                tap.setTextSize(15);
                tap.setMinHeight(dp(a,48));
                tap.setSwitchPadding(dp(a,10));
                tap.setChecked(PocketMode.tapEnabled(a));
                boolean paired=!PocketMode.prefs(a).getString(GlassesBackgroundService.KEY_MAC,"").isEmpty();
                tap.setEnabled(paired);
                tap.setOnCheckedChangeListener((button,on)->PocketMode.setTapEnabled(a,on));
                sheet.addView(tap,gap(a,-1,-2,0,4));
                sheet.addView(text(a,paired ? "대기 중 터치 신호를 보내는 안경에서만 돼요. 온라인에서는 음성을 Gemini로 보내요. 저절로 시작하면 꺼 주세요. 답변 중 끼어들기는 폰 버튼을 이용하세요."
                        : "먼저 내 안경을 연결해 주세요.",13,HINT,false),gap(a,-1,-2,0,2));
                sheet.addView(label(a,"wave","최근 터치 통역",GREEN),gap(a,-1,-2,0,13));
                sheet.addView(touchNote,gap(a,-1,-2,0,5));
                String signals=PocketMode.replySignals();
                if (!signals.isEmpty()) sheet.addView(text(a,signals,13,HINT,false),gap(a,-1,-2,0,7));
            }
        }
        sheet.addView(label(a,"mic","최근 질문 듣기",GREEN),gap(a,-1,-2,0,17));
        sheet.addView(questionNote,gap(a,-1,-2,0,5));
        Runnable refresh=()->{
            String tap=PocketMode.captureNote(a,true);
            String question=PocketMode.captureNote(a,false);
            touchNote.setText(tap.isEmpty()?"아직 터치 통역 수신 정보가 없어요.":tap);
            questionNote.setText(question.isEmpty()?"아직 음성 질문 수신 정보가 없어요.":question);
        };
        android.content.SharedPreferences store=PocketMode.prefs(a);
        android.content.SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->refresh.run();
        String timing=PocketMode.replyTiming();
        if (!timing.isEmpty()) {
            sheet.addView(label(a,"wave","최근 음성 답변 시간",GREEN),gap(a,-1,-2,0,17));
            sheet.addView(text(a,timing,14,TEXT,false),gap(a,-1,-2,0,5));
        }
        Button exit=action(a,"닫기","check",true);
        sheet.addView(exit,gap(a,-1,dp(a,50),0,18));
        ScrollView scroll=new ScrollView(a);
        scroll.addView(sheet);
        AlertDialog dialog=new AlertDialog.Builder(a).setView(scroll).create();
        exit.setOnClickListener(v->dialog.dismiss());
        dialog.setOnDismissListener(d->store.unregisterOnSharedPreferenceChangeListener(listener));
        dialog.show();
        store.registerOnSharedPreferenceChangeListener(listener);
        refresh.run();
        if(dialog.getWindow()!=null)dialog.getWindow().setBackgroundDrawable(round(a,CARD,24));
    }
    static void open(Activity a,int id) {
        if(id<0) {
            a.startActivity(new Intent(a,HomeActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } else a.startActivity(new Intent(a,MainActivity.class).putExtra("feature",id));
    }
    static View nav(Activity a,int current) {
        LinearLayout row=box(a,false);
        int[] ids={-1,7,6};
        String[] icon={"home","picture","settings"}, title={"홈","사진첩","설정"};
        for(int i=0;i<3;i++){
            final int id=ids[i];
            int color=current==id?GREEN:MUTED;
            TextView t=text(a,title[i],12,color,true);
            t.setGravity(Gravity.CENTER);
            t.setCompoundDrawablePadding(dp(a,4));
            t.setCompoundDrawables(null,symbol(a,icon[i],color,23),null,null);
            t.setBackground(surface(a,0x00000000,16));
            t.setSelected(current==id);
            t.setOnClickListener(v->{ if(current!=id) {
                open(a,id);
                if(current>=0 && id>=0)a.finish();
            }});
            row.addView(t,lp(0,dp(a,62),1));
        }
        LinearLayout outer=box(a,true);
        View line=new View(a);
        line.setBackgroundColor(LINE);
        outer.addView(line,-1,Math.max(1,dp(a,1)));
        outer.addView(row,-1,-2);
        return outer;
    }

    /** Let a weighted screen scroll as a whole if the keyboard or landscape leaves too little space. */
    static LinearLayout body(LinearLayout page,int minHeight) {
        Context c=page.getContext();
        ScrollView scroll=new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout inside=new LinearLayout(c) {
            @Override protected void onMeasure(int width,int height) {
                int min=dp(getContext(),minHeight);
                if(MeasureSpec.getMode(height)==MeasureSpec.UNSPECIFIED || MeasureSpec.getSize(height)<min)
                    height=MeasureSpec.makeMeasureSpec(min,MeasureSpec.EXACTLY);
                super.onMeasure(width,height);
            }
        };
        inside.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(inside,new ScrollView.LayoutParams(-1,-2));
        page.addView(scroll,lp(-1,0,1));
        return inside;
    }

    /** Decorative voice indicator. Invalidate only while the current answer is audible. */
    static final class Wave extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean active;
        Wave(Context c) {super(c);paint.setColor(GREEN);paint.setStrokeCap(Paint.Cap.ROUND);}
        void playing(boolean speaking) {active=speaking;invalidate();}
        @Override protected void onDraw(Canvas c) {
            float step=Math.min(dp(getContext(),7),getWidth()/36f);
            float mid=getHeight()/2f;
            double time=active?android.os.SystemClock.uptimeMillis()/270d:0;
            paint.setStrokeWidth(step*.54f);
            for(int i=-17;i<=17;i++) {
                float strength=1-Math.abs(i)/21f;
                float h=active?(float)(mid*(.11+.77*strength*Math.abs(Math.cos(i*.39+time)))):
                        mid*(.06f+.09f*strength);
                paint.setAlpha((int)((active?255:115)*strength));
                float x=getWidth()*.5f+i*step;
                c.drawLine(x,mid-h,x,mid+h,paint);
            }
            if(active && isShown() && getWindowVisibility()==VISIBLE)postInvalidateDelayed(70L);
        }
    }
    private Mint() {}
}
