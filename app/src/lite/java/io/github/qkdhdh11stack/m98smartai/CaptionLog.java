package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

/** One in-memory conversation shared by both layouts. Never persist transcript data. */
final class CaptionLog {
    private static CaptionLog instance;
    static synchronized CaptionLog get(Context c){
        if(instance==null)instance=new CaptionLog(c.getApplicationContext());
        return instance;
    }
    private final Context app;
    private CaptionLog(Context c){app=c;replies.allowCoreThreadTimeOut(true);}
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final LinkedHashMap<Long,Line> rows=new LinkedHashMap<>();
    private final ThreadPoolExecutor replies=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(64));
    private Session current;
    private long serial;
    volatile long generation,revision;
    volatile Runnable onReset,onChange;
    private void changed(){
        revision++;
        Runnable r=onChange;
        if(r!=null&&!ui.hasCallbacks(r))ui.postDelayed(r,100);
    }
    static final class Line {
        final long id,time;final String session,src,ko,target;
        Line(long id,long at,long epoch,String input,String output,String lang){
            this.id=id;time=at;session=Long.toString(epoch);src=input;ko=output;target=lang;
        }
    }
    synchronized void clear(){
        generation++;
        replies.getQueue().clear();
        if(current!=null)current.resetTurn();
        rows.clear();revision++;
        Runnable callback=onReset;
        if(callback!=null)ui.post(callback);
    }
    synchronized List<Line> snapshot(){return new ArrayList<>(rows.values());}
    final class Session {
        private final Transcript turn=new Transcript();
        private long row;
        private int language;
        private boolean online;
        private Runnable timer;
        Session(){synchronized(CaptionLog.this){clear();current=this;}}
        void offline(String a,String b){synchronized(CaptionLog.this){
            if(current!=this)return;
            add("","",true);online=false;add(a,b,true);
        }}
        void live(String a,String b,boolean done){synchronized(CaptionLog.this){
            if(current!=this)return;
            online=true;add(a,b,done);
        }}
        private void resetTurn(){
            if(timer!=null)ui.removeCallbacks(timer);
            timer=null;row=0;turn.next();
        }
        private void add(String src,String ko,boolean finish){
            if(!turn.hasText())language=TextReply.selected(app);
            turn.add(src,ko,System.currentTimeMillis());
            if(timer!=null)ui.removeCallbacks(timer);
            timer=null;
            boolean done=finish||turn.full();
            if(turn.keep()){
                if(row==0)row=++serial;
                boolean reverse=turn.reverse();
                Line line=new Line(row,turn.time(),generation,turn.source(),turn.result(),
                    reverse?TextReply.names[language]:"");
                rows.put(row,line);changed();
                if(reverse&&done)request(line,language,online,true);
                else if(reverse){
                    timer=new Runnable(){public void run(){synchronized(CaptionLog.this){
                        if(current==Session.this&&timer==this)add("","",true);
                    }}};
                    ui.postDelayed(timer,850);
                }
            }
            if(done)resetTurn();
        }
        void finish(){synchronized(CaptionLog.this){
            if(current!=this)return;
            clear();current=null;
        }}
    }
    synchronized void typed(String message,int language,boolean toLocal){
        Line line=new Line(++serial,System.currentTimeMillis(),generation,message,"",
            toLocal?TextReply.names[language]:"");
        rows.put(line.id,line);changed();request(line,language,true,toLocal);
    }
    private void request(Line line,int language,boolean remote,boolean toLocal){
        long epoch=generation;
        try{
            replies.execute(()->{
                if(epoch!=generation)return;
                String answer;
                try{answer=TextReply.translate(app,language,line.src,remote,toLocal);}
                catch(Exception unavailable){answer="번역 실패 · 연결 또는 언어팩 확인";}
                complete(epoch,line,answer);
            });
        }catch(RejectedExecutionException busy){complete(epoch,line,"번역 실패 · 요청이 많아요");}
    }
    private synchronized void complete(long epoch,Line line,String answer){
        if(epoch!=generation||rows.get(line.id)!=line)return;
        rows.put(line.id,new Line(line.id,line.time,epoch,line.src,answer,line.target));changed();
    }
}
