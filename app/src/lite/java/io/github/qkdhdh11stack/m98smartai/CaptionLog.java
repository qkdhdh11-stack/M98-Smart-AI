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
        private final class Part {
            final long id=++serial,at=System.currentTimeMillis();
            final int language=TextReply.selected(app);
            final StringBuilder in=new StringBuilder(),out=new StringBuilder();
            boolean inDone,outDone,korean;
            void publish(){
                Line line=new Line(id,at,generation,in.toString().trim(),out.toString().trim(),
                    korean?TextReply.names[language]:"");
                rows.put(id,line);changed();
            }
        }
        // Input and translated text are independent streams. A Korean reply must
        // never consume a late Korean translation belonging to the previous speaker.
        private final ArrayDeque<Part> foreign=new ArrayDeque<>();
        private Part source;
        private Runnable timer;
        private boolean betweenTurns;
        private long lastKoreanNanos;
        Session(){synchronized(CaptionLog.this){clear();current=this;}}
        private void resetTurn(){
            if(timer!=null)ui.removeCallbacks(timer);
            timer=null;source=null;foreign.clear();betweenTurns=false;
        }
        private void seal(){
            if(timer!=null)ui.removeCallbacks(timer);
            timer=null;betweenTurns=false;
            if(source!=null){
                source.inDone=true;
                if(source.korean)request(rows.get(source.id),source.language,true,true);
                source=null;
            }
            prune();
        }
        private void prune(){
            while(!foreign.isEmpty()&&(foreign.size()>24||foreign.peek().inDone&&foreign.peek().outDone))
                foreign.remove();
        }
        void offline(String a,String b){synchronized(CaptionLog.this){
            if(current!=this)return;
            seal();resetTurn();
            if(a.isBlank()&&b.isBlank())return;
            Part p=new Part();p.in.append(a);p.out.append(b);
            p.korean=Transcript.korean(a)&&b.isBlank();p.publish();
            if(p.korean)request(rows.get(p.id),p.language,false,true);
        }}
        void live(String a,String b,boolean done){live(a,b,done,"");}
        void live(String a,String b,boolean done,String code){synchronized(CaptionLog.this){
            if(current!=this)return;
            for(String piece:segments(a))input(piece,code);
            for(String piece:segments(b))output(piece);
            if(done){
                // A server turn may end in the middle of a spoken Korean sentence.
                // Do not extend the idle deadline on empty server messages.
                if(source!=null&&source.korean){
                    betweenTurns=true;
                    foreign.clear();
                }else{seal();resetTurn();}
            }
        }}
        private List<String> segments(String text){
            ArrayList<String> parts=new ArrayList<>();
            int from=0;
            for(int i=0;i<text.length();i++){
                char c=text.charAt(i);
                if("!?。！？\n".indexOf(c)>=0||c=='.'&&(i+1==text.length()||Character.isWhitespace(text.charAt(i+1)))){
                    while(i+1<text.length()&&".?!。！？".indexOf(text.charAt(i+1))>=0)i++;
                    parts.add(text.substring(from,i+1));from=i+1;
                }
            }
            if(from<text.length())parts.add(text.substring(from));
            return parts;
        }
        private boolean ends(String text){
            String trimmed=text.trim();
            return text.endsWith("\n")||!trimmed.isEmpty()&&".!?。！？".indexOf(trimmed.charAt(trimmed.length()-1))>=0;
        }
        private void waitForKorean(){
            if(timer!=null)ui.removeCallbacks(timer);
            String text=source.in.toString().trim();
            // Unpunctuated polite endings can settle quickly. Allow extra time
            // for modifiers, connective endings and dependent nouns.
            int delay=2000;
            if(text.endsWith("요")||text.endsWith("니다")||text.endsWith("니까"))delay=900;
            else if(text.endsWith(" 수")||text.endsWith("지")||text.endsWith("은")||
                    text.endsWith("는")||text.endsWith("운")||text.endsWith("고")||
                    text.endsWith("을")||text.endsWith("를")||text.endsWith(","))delay=3000;
            timer=new Runnable(){public void run(){synchronized(CaptionLog.this){
                if(current==Session.this&&timer==this)seal();
            }}};
            ui.postDelayed(timer,delay);
        }
        private void koreanInput(String piece){
            StringBuilder text=source.in;
            long now=System.nanoTime();
            // Keep subword deltas intact. Restore word spacing where separate
            // turns omit the leading space. A line break is not punctuation.
            piece=piece.replace('\n',' ').replace('\r',' ');
            if(piece.isBlank()){
                if(text.length()>0&&!Character.isWhitespace(text.charAt(text.length()-1)))text.append(' ');
                return;
            }
            if(text.length()>0 && (betweenTurns||now-lastKoreanNanos>=850_000_000L)
                    && !Character.isWhitespace(text.charAt(text.length()-1))
                    && Character.isLetterOrDigit(piece.charAt(0)))text.append(' ');
            betweenTurns=false;
            lastKoreanNanos=now;
            text.append(piece);source.publish();
            if(ends(piece)||text.length()>1200)seal();
            else waitForKorean();
        }
        private void input(String piece,String code){
            if(piece.isBlank()&&source==null)return;
            boolean hangul=Transcript.korean(piece);
            boolean words=piece.codePoints().anyMatch(Character::isLetter);
            boolean ko=hangul||code.startsWith("ko")&&source!=null&&source.korean;
            if(source!=null&&source.korean&&words&&source.language!=TextReply.selected(app))seal();
            if(source!=null&&words&&ko!=source.korean){
                boolean marked=code.startsWith("ko")||(!code.isEmpty()&&!code.equals("und")&&!hangul);
                if(betweenTurns||marked||hangul&&piece.trim().length()>1||!hangul&&piece.trim().length()>3)seal();
            }
            if(source==null){
                if(piece.isBlank())return;
                if(!ko)for(Part p:foreign)if(p.in.length()==0){source=p;break;}
                if(source==null){
                    source=new Part();source.korean=ko;
                    if(!ko)foreign.add(source);
                }
            }
            if(source.korean){koreanInput(piece);return;}
            source.in.append(piece);source.publish();
            if(ends(piece)||source.in.length()>1200)seal();
        }
        private void output(String piece){
            Part target=null;
            for(Part p:foreign)if(!p.outDone){target=p;break;}
            if(target==null){
                if(piece.isBlank()||source!=null&&source.korean)return;
                target=new Part();foreign.add(target);
            }
            target.out.append(piece);target.outDone=ends(piece)||target.out.length()>1200;
            target.publish();prune();
        }
        void finish(){synchronized(CaptionLog.this){
            if(current!=this)return;
            clear();current=null;
        }}
    }
    synchronized void typed(String message,int language,boolean toLocal){
        if(current!=null&&current.source!=null&&current.source.korean)current.seal();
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
