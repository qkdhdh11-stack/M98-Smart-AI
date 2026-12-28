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
    private CaptionLog(Context c){app=c;replies.allowCoreThreadTimeOut(true);corrections.allowCoreThreadTimeOut(true);}
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final LinkedHashMap<Long,Line> rows=new LinkedHashMap<>();
    private final ThreadPoolExecutor replies=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(64));
    private final ThreadPoolExecutor prefixWorker=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,
        new SynchronousQueue<>());
    // Background work must never queue ahead of a new first translation.
    private final ThreadPoolExecutor corrections=new ThreadPoolExecutor(2,2,20,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(8));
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
        final boolean reviewed;
        // A reply and its pending caption share this token. Retries, new input
        // and corrected text get a new one, even when the row ID stays fixed.
        final Object ticket;
        Line(Line base,String answer){
            id=base.id;time=base.time;session=base.session;src=base.src;target=base.target;
            reviewed=base.reviewed;ko=answer;ticket=base.ticket;
        }
        Line(long id,long at,long epoch,String input,String output,String lang){
            this(id,at,epoch,input,output,lang,false);
        }
        Line(long id,long at,long epoch,String input,String output,String lang,boolean revised){
            ticket=new Object();reviewed=revised;
            this.id=id;time=at;session=Long.toString(epoch);src=input;ko=output;target=lang;
        }
    }
    synchronized void clear(){
        generation++;
        replies.getQueue().clear();corrections.getQueue().clear();
        if(current!=null){current.resetTurn();current.previous=null;current.verdicts.clear();current.review.reset();}
        rows.clear();revision++;
        Runnable callback=onReset;
        if(callback!=null)ui.post(callback);
    }
    synchronized List<Line> snapshot(){return new ArrayList<>(rows.values());}
    final class Session {
        final SpeechReview review=new SpeechReview();
        private Part previous;
        private int sealedGroup=-1;
        private final class Part {
            final long id=++serial,at=System.currentTimeMillis();
            final int language=TextReply.selected(app);
            final StringBuilder in=new StringBuilder(),out=new StringBuilder();
            boolean inDone,outDone,korean;
            int group=review.group();
            long received=System.nanoTime();
            Part lead;
            boolean shortStop;
            String joinedTail;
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
                if(source.korean){
                    Part p=source;
                    Line pending=rows.get(p.id);
                    request(pending,p.language,true,true);
                    if(p.lead!=null||p.joinedTail!=null){
                        // Output transcription may trail the input callback.
                        if(p.lead!=null&&!p.lead.outDone)ui.postDelayed(()->check(p,pending),450);
                        else check(p,pending);
                    }else reviewStart(p,pending);
                }
                sealedGroup=source.group;
                previous=!source.korean&&!ends(source.in.toString())?source:null;
                source=null;
            }
            prune();
        }
        // Keep only a short verdict for each of the last three Korean checks.
        private final TreeMap<Long,String> verdicts=new TreeMap<>();
        private void verdict(long id,String value){
            verdicts.put(id,value);
            while(verdicts.size()>3)verdicts.pollFirstEntry();
        }
        String reviewSummary(){
            synchronized(CaptionLog.this){
                return verdicts.isEmpty()?"":"\n앞말 확인 · "+String.join(" / ",verdicts.values());
            }
        }
        private boolean active(Line base){
            Line displayed=rows.get(base.id);
            return current==this&&displayed!=null&&displayed.ticket==base.ticket;
        }
        private void correct(Line base,Line lead,String corrected,int language){
            String text=corrected.trim();
            if(!active(base)||text.isBlank()||text.equals(base.src))return;
            long epoch=generation;
            verdict(base.id,"보정 번역 중");
            try{
                corrections.execute(()->{
                    synchronized(CaptionLog.this){
                        if(epoch!=generation||!active(base)||lead!=null&&rows.get(lead.id)!=lead)return;
                    }
                    String answer;
                    try{answer=TextReply.translate(app,language,text,true,true);}
                    catch(Exception failure){answer="";}
                    synchronized(CaptionLog.this){
                        if(epoch!=generation||!active(base)||lead!=null&&rows.get(lead.id)!=lead)return;
                        if(answer==null||answer.isBlank()||answer.startsWith("번역 실패")){
                            verdict(base.id,"보정 번역 실패");return;
                        }
                        // Publish a complete source/translation pair in one change.
                        Line slot=lead==null?base:lead;
                        if(lead!=null)rows.remove(base.id);
                        rows.put(slot.id,new Line(slot.id,slot.time,epoch,text,answer,base.target,true));
                        verdict(base.id,"보정");changed();
                    }
                });
            }catch(RejectedExecutionException busy){verdict(base.id,"보정 대기 초과");}
        }
        private void reviewStart(Part p,Line pending){
            byte[] clip=p.group==sealedGroup?null:review.prefixClip(p.group,pending.src);
            if(clip==null){
                verdict(p.id,p.group==sealedGroup?"같은 구간":"대상 외");
                return;
            }
            verdict(p.id,"확인 중");
            final long epoch=generation;
            class Result implements Runnable {
                boolean used;
                public void run(){finish("","시간 초과");}
                void finish(String text,String score){
                    synchronized(CaptionLog.this){
                        if(used)return;
                        used=true;
                        ui.removeCallbacks(this);
                        if(generation!=epoch||!active(pending))return;
                        String why=score;
                        if("high".equals(score)||"strong".equals(score)||"fair".equals(score)){
                            if(SpeechReview.hasPrefix(text,pending.src,!"fair".equals(score),"high".equals(score))){
                                correct(pending,null,text,p.language);return;
                            }else why=SpeechReview.letters(text).equals(SpeechReview.letters(pending.src))
                                    ?"일치":"불일치";
                        }
                        verdict(p.id,why);
                    }
                }
            }
            Result result=new Result();
            // A deadline for background work only. The initial request is already in flight.
            ui.postDelayed(result,5000);
            try{
                prefixWorker.execute(()->{
                    String heard="",score="판단 보류";
                    try{
                        if(epoch==generation){
                            String[] r=OfflineVoice.review(app,clip);
                            if("timeout".equals(r[0]))score="시간 초과";
                            else if(!r[1].isBlank()){heard=r[1];score=r[0];}
                        }
                    }catch(Exception|LinkageError error){score="확인 실패";}
                    finally{Arrays.fill(clip,(byte)0);}
                    result.finish(heard,score);
                });
            }catch(RejectedExecutionException busy){
                Arrays.fill(clip,(byte)0);
                result.finish("","확인 중복");
            }
        }
        private void check(Part p,Line pending){synchronized(CaptionLog.this){
            if(!active(pending))return;
            long epoch=generation;
            Line lead=p.lead==null?null:rows.get(p.lead.id);
            String tail=lead==null?p.joinedTail:pending.src;
            if(tail==null||tail.isBlank()){return;}
            boolean overlap=lead!=null&&SpeechReview.overlaps(lead.ko,tail);
            if(lead!=null&&!overlap){return;}
            byte[] clip=review.clip(p.group);
            try{
                corrections.execute(()->{
                    String heard="";
                    boolean foreignVoice=false;
                    try{
                        if(clip!=null&&generation==epoch){
                            String[] result=OfflineVoice.detect(app,new OpusPcmDecoder.Result(clip,16000,1,1));
                            if("ko".equals(result[0]))heard=result[1];
                            else foreignVoice=!result[0].isBlank()&&!"und".equals(result[0]);
                        }
                    }catch(Exception ignored){}finally{if(clip!=null)Arrays.fill(clip,(byte)0);}
                    synchronized(CaptionLog.this){
                        if(!active(pending))return;
                        boolean agrees=SpeechReview.agrees(heard,tail);
                        boolean same=lead!=null&&rows.get(lead.id)==lead;
                        // Never use a foreign fragment as the Korean source.
                        // Prefer the local transcript. A reconstruction from an
                        // overlapping Korean caption must be visibly labelled.
                        if(same&&overlap&&!foreignVoice){
                            correct(pending,lead,agrees?heard:lead.ko,p.language);
                        }else if(lead==null&&agrees){
                            correct(pending,null,heard,p.language);
                        }
                    }
                });
            }catch(RejectedExecutionException busy){if(clip!=null)Arrays.fill(clip,(byte)0);}
        }}
        private void prune(){
            while(!foreign.isEmpty()&&(foreign.size()>24||foreign.peek().inDone&&foreign.peek().outDone))
                foreign.remove();
        }
        void offline(String a,String b){synchronized(CaptionLog.this){
            if(current!=this)return;
            seal();resetTurn();previous=null;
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
            ui.postDelayed(timer,source.shortStop?1650:delay);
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
            if(source.shortStop&&Character.isLetterOrDigit(piece.trim().charAt(0))){
                source.joinedTail="";
                source.shortStop=false;
                betweenTurns=true;
            }
            if(source.joinedTail!=null)source.joinedTail+=piece;
            if(text.length()>0 && (betweenTurns||now-lastKoreanNanos>=850_000_000L)
                    && !Character.isWhitespace(text.charAt(text.length()-1))
                    && Character.isLetterOrDigit(piece.charAt(0)))text.append(' ');
            betweenTurns=false;
            lastKoreanNanos=now;
            source.received=now;
            text.append(piece);source.publish();
            String sentence=text.toString().trim();
            source.shortStop=source.joinedTail==null&&source.lead==null&&
                (sentence.endsWith(".")||sentence.endsWith("。"))&&
                SpeechReview.letters(sentence).length()<=6&&
                !sentence.matches("^(네|아니요|아뇨|감사합니다|고맙습니다|안녕하세요|죄송합니다)[.。]$");
            if(ends(piece)&&!source.shortStop||text.length()>1200)seal();
            else waitForKorean();
        }
        private void input(String piece,String code){
            if(piece.isBlank()&&source==null)return;
            boolean hangul=Transcript.korean(piece);
            boolean words=piece.codePoints().anyMatch(Character::isLetter);
            boolean ko=hangul||code.startsWith("ko")&&source!=null&&source.korean;
            if(source!=null&&source.korean&&words&&(source.language!=TextReply.selected(app)
                    ||source.shortStop&&review.group()!=source.group))seal();
            if(source!=null&&words&&ko!=source.korean){
                boolean marked=code.startsWith("ko")||(!code.isEmpty()&&!code.equals("und")&&!hangul);
                if(betweenTurns||marked||hangul&&piece.trim().length()>1||!hangul&&piece.trim().length()>3)seal();
            }
            if(source==null){
                if(piece.isBlank())return;
                if(!ko)for(Part p:foreign)if(p.in.length()==0){source=p;break;}
                if(source==null){
                    source=new Part();source.korean=ko;
                    if(ko&&previous!=null&&previous.id+1==source.id&&previous.group==source.group
                        &&previous.language==source.language&&source.received-previous.received<2800000000L
                        &&!previous.in.toString().isBlank())source.lead=previous;
                    previous=null;
                    if(!ko)foreign.add(source);
                }
            }
            if(source.korean){koreanInput(piece);return;}
            source.received=System.nanoTime();source.group=review.group();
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
            clear();review.close();current=null;
        }}
    }
    synchronized void typed(String message,int language,boolean toLocal){
        if(current!=null&&current.source!=null&&current.source.korean)current.seal();
        Line line=new Line(++serial,System.currentTimeMillis(),generation,message,"",
            toLocal?TextReply.names[language]:"");
        rows.put(line.id,line);changed();request(line,language,true,toLocal);
    }
    synchronized void retry(Line failed){
        int language=Arrays.asList(TextReply.names).indexOf(failed.target);
        if(language<0||rows.get(failed.id)!=failed||!failed.ko.startsWith("번역 실패"))return;
        Line next=new Line(failed.id,failed.time,generation,failed.src,"",failed.target,failed.reviewed);
        rows.put(next.id,next);changed();request(next,language,true,true);
    }
    private void request(Line line,int language,boolean remote,boolean toLocal){
        long epoch=generation;
        try{
            replies.execute(()->{
                synchronized(CaptionLog.this){
                    if(epoch!=generation||rows.get(line.id)!=line)return;
                }
                String answer;
                try{answer=TextReply.translate(app,language,line.src,remote,toLocal);}
                catch(Exception unavailable){answer="번역 실패 · 응답을 확인할 수 없어요";}
                complete(epoch,line,answer);
            });
        }catch(RejectedExecutionException busy){complete(epoch,line,"번역 실패 · 요청이 많아요");}
    }
    private synchronized void complete(long epoch,Line line,String answer){
        if(epoch!=generation||rows.get(line.id)!=line)return;
        rows.put(line.id,new Line(line,answer));changed();
    }
}
