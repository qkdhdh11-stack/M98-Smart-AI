package io.github.qkdhdh11stack.m98smartai;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** App-private SQLite. All reads and writes are serialized away from audio and UI. */
final class CaptionLog extends SQLiteOpenHelper {
    private static CaptionLog instance;
    static synchronized CaptionLog get(Context c){
        if(instance==null)instance=new CaptionLog(c.getApplicationContext());
        return instance;
    }
    private final Context app;
    private final ExecutorService replies=Executors.newFixedThreadPool(2);
    private CaptionLog(Context c){super(c,"interpretations.db",null,1);app=c;}
    public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE lines(id INTEGER PRIMARY KEY AUTOINCREMENT, session TEXT, num INTEGER, at_ms INTEGER, src TEXT, ko TEXT, target TEXT, UNIQUE(session,num))");
    }
    public void onUpgrade(SQLiteDatabase db,int a,int b){}
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile long generation;
    volatile long revision;
    volatile boolean error;
    static final class Line {
        final long id,time;final String session,src,ko,target;
        Line(Cursor c){id=c.getLong(0);session=c.getString(1);time=c.getLong(2);src=c.getString(3);ko=c.getString(4);target=c.getString(5);}
        String text(){return src+(src.isEmpty()||ko.isEmpty()?"":"\n")+ko;}
    }
    final class Session {
        private final String key=UUID.randomUUID().toString();
        private final Transcript turn=new Transcript();
        private long seen=generation;
        private boolean closed,online;
        private ScheduledFuture<?> finishKorean;
        private int language;
        synchronized void offline(String a,String b){add("","",true);online=false;add(a,b,true);}
        synchronized void live(String a,String b,boolean done){online=true;add(a,b,done);}
        private ScheduledFuture<?> pending;
        synchronized void add(String src,String ko,boolean finish){
            if(closed)return;
            if(seen!=generation){seen=generation;turn.next();}
            if(!turn.hasText())language=TextReply.selected(app);
            turn.add(src,ko,System.currentTimeMillis());
            if(finishKorean!=null)finishKorean.cancel(false);
            if(!finish && turn.reverse()){
                int idx=turn.index();
                finishKorean=worker.schedule(()->{synchronized(this){
                    if(!closed && idx==turn.index() && turn.reverse())add("","",true);
                }},850,TimeUnit.MILLISECONDS);
            }
            if(finish||turn.full()){
                if(pending!=null)pending.cancel(false);
                pending=null;save(true);turn.next();
            }else if(turn.hasText()&&pending==null){
                pending=worker.schedule(()->{synchronized(this){pending=null;if(!closed)save(false);}},220,TimeUnit.MILLISECONDS);
            }
        }
        private void save(boolean done){
            if(!turn.hasText()||seen!=generation)return;
            final long epoch=seen;
            int index=turn.index();
            boolean keep=turn.keep();
            boolean reverse=turn.reverse(),remote=online;
            String input=turn.source();int choice=language;
            ContentValues values=new ContentValues();
            values.put("session",key);values.put("num",index);values.put("at_ms",turn.time());
            values.put("src",turn.source());values.put("ko",turn.result());values.put("target",reverse?TextReply.names[choice]:"");
            worker.execute(()->{
                if(epoch!=generation)return;
                try{
                    SQLiteDatabase db=getWritableDatabase();
                    String where="session=? AND num=?";
                    String[] args={key,Integer.toString(index)};
                    if(!keep)db.delete("lines",where,args);
                    else if(db.update("lines",values,where,args)==0)db.insertOrThrow("lines",null,values);
                    error=false;
                    if(reverse&&done&&keep)replies.execute(()->{
                        if(epoch!=generation)return;
                        String output;
                        try{output=TextReply.translate(app,choice,input,remote);}
                        catch(Exception unavailable){output="번역 실패 · 연결 또는 언어팩 확인";}
                        ContentValues result=new ContentValues();result.put("ko",output);
                        worker.execute(()->{
                            if(epoch!=generation)return;
                            try{getWritableDatabase().update("lines",result,where,args);}
                            catch(RuntimeException problem){error=true;}
                            revision++;
                        });
                    });
                }catch(RuntimeException e){error=true;}
                revision++;
            });
        }
        synchronized void finish(){add("","",true);closed=true;}
    }
    private final String manualKey=UUID.randomUUID().toString();
    private int serial;
    void typed(String message,int language,boolean toLocal){
        long epoch=generation,at=System.currentTimeMillis();
        int number=++serial;
        worker.execute(()->{
            if(epoch!=generation)return;
            ContentValues v=new ContentValues();
            v.put("session",manualKey);v.put("num",number);v.put("at_ms",at);
            v.put("src",message);v.put("ko","");v.put("target",toLocal?TextReply.names[language]:"");
            try{
                long id=getWritableDatabase().insertOrThrow("lines",null,v);
                revision++;
                replies.execute(()->{
                    if(epoch!=generation)return;
                    String answer;
                    try{answer=TextReply.translate(app,language,message,true,toLocal);}
                    catch(Exception unavailable){answer="번역 실패 · 연결 또는 언어팩 확인";}
                    ContentValues update=new ContentValues();update.put("ko",answer);
                    worker.execute(()->{
                        if(epoch!=generation)return;
                        try{getWritableDatabase().update("lines",update,"id=?",new String[]{Long.toString(id)});}
                        catch(RuntimeException e){error=true;}
                        revision++;
                    });
                });
            }catch(RuntimeException failed){error=true;revision++;}
        });
    }
    void read(long from,Consumer<List<Line>> callback){
        worker.execute(()->{
            ArrayList<Line> rows=new ArrayList<>();
            try(Cursor c=getReadableDatabase().rawQuery(
                "SELECT id,session,at_ms,src,ko,target FROM lines WHERE id>=? ORDER BY id",new String[]{Long.toString(from)})){
                while(c.moveToNext())rows.add(new Line(c));
            }catch(RuntimeException e){error=true;}
            ui.post(()->callback.accept(rows));
        });
    }
    void clear(Consumer<Boolean> complete){
        generation++;
        worker.execute(()->{
            try{getWritableDatabase().delete("lines",null,null);error=false;}
            catch(RuntimeException ex){error=true;}
            revision++;boolean ok=!error;ui.post(()->complete.accept(ok));
        });
    }
}
