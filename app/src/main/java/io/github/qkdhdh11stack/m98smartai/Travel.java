package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.net.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.*;
import com.google.mlkit.nl.translate.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.io.IOException;

/** Only explicit Wi-Fi preparation can download models. Translate and recognize run off the UI thread. */
final class Travel {
    static final String MODE="on_device_interpretation";
    static final String ATTRIBUTION="Google 번역 · 오프라인";
    private static volatile long fallbackUntil;
    static boolean forced(Context c){return PocketMode.prefs(c).getBoolean(MODE,false);}
    static boolean online(Context c,boolean wifi){
        try{
            ConnectivityManager manager=c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities n=manager.getNetworkCapabilities(manager.getActiveNetwork());
            return n!=null && n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                && (!wifi || n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
        }catch(RuntimeException unavailable){return false;}
    }
    static void weak(){fallbackUntil=android.os.SystemClock.elapsedRealtime()+90000L;}
    static void reconnected(){fallbackUntil=0;}
    static boolean local(Context c){
        return forced(c)||!online(c,false)||android.os.SystemClock.elapsedRealtime()<fallbackUntil;
    }
    // Called once on confirmed speech, on a worker. A miss can be retried by recognize().
    static void prepareVoice(Context c, boolean foreign) {
        try {
            if (foreign || local(c)) OfflineVoice.prepare(c.getApplicationContext());
        } catch (IOException | RuntimeException ignored) { }
    }
    static String name(String code){return "ko".equals(code)?"한국어":WatchLanguages.label(code);}
    static Set<String> installed() throws Exception {
        Set<String> result=new HashSet<>();
        Set<TranslateRemoteModel> models=Tasks.await(RemoteModelManager.getInstance()
            .getDownloadedModels(TranslateRemoteModel.class),12,TimeUnit.SECONDS);
        for(TranslateRemoteModel m:models)result.add(m.getLanguage());
        return result;
    }
    static Translator client(String from,String to){
        return Translation.getClient(new TranslatorOptions.Builder()
            .setSourceLanguage(TravelPolicy.language(from)).setTargetLanguage(TravelPolicy.language(to)).build());
    }
    // Retain one idle language pair for consecutive sentences. Never share a client
    // with an in-flight task or keep the translated sentences in this cache.
    private static final class ReadyPair {
        final String from, to;
        final Translator translator;
        final long generation;
        ReadyPair(String from,String to,long generation) {
            this.from=from;this.to=to;this.generation=generation;
            translator=client(from,to);
        }
    }
    private static final long KEEP_MS=60_000L;
    private static final java.util.concurrent.ScheduledThreadPoolExecutor cleanup=timer();
    private static java.util.concurrent.ScheduledThreadPoolExecutor timer(){
        java.util.concurrent.ScheduledThreadPoolExecutor t=new java.util.concurrent.ScheduledThreadPoolExecutor(1,r->{
            Thread worker=new Thread(r,"translation-release");
            worker.setDaemon(true);
            return worker;
        });
        t.setRemoveOnCancelPolicy(true);
        t.setKeepAliveTime(15,TimeUnit.SECONDS);
        t.allowCoreThreadTimeOut(true);
        return t;
    }
    private static ReadyPair idle;
    private static long generation, expires;
    private static java.util.concurrent.ScheduledFuture<?> expiry;

    private static synchronized void discardIdle() {
        if(expiry!=null)expiry.cancel(false);
        expiry=null;
        if(idle!=null){idle.translator.close();idle=null;}
    }
    private static synchronized void invalidatePairs() {
        generation++;
        discardIdle();
    }
    private static ReadyPair acquire(String from,String to)throws Exception {
        long token;
        synchronized(Travel.class) {
            if(idle!=null && idle.from.equals(from) && idle.to.equals(to) &&
                    android.os.SystemClock.elapsedRealtime()<expires) {
                ReadyPair cached=idle;
                idle=null;
                expiry.cancel(false);
                expiry=null;
                return cached;
            }
            token=generation;
            discardIdle();
        }
        Set<String> models=installed();
        for(String code:new String[]{from,to})if(!TravelPolicy.ready(models,code))
            throw new IOException(name(code)+" 언어팩이 필요해요. 대화 통역 오른쪽 위의 언어팩을 눌러 주세요.");
        return new ReadyPair(from,to,token);
    }
    private static synchronized void release(ReadyPair pair,boolean reusable) {
        if(!reusable || pair.generation!=generation){pair.translator.close();return;}
        discardIdle();
        idle=pair;
        expires=android.os.SystemClock.elapsedRealtime()+KEEP_MS;
        long deadline=expires;
        expiry=cleanup.schedule(()->{
            synchronized(Travel.class) {
                if(idle==pair && expires==deadline)discardIdle();
            }
        },KEEP_MS,TimeUnit.MILLISECONDS);
    }
    static void download(Context c,String language)throws Exception{
        if(!online(c,true))throw new IOException("Wi-Fi 연결을 확인해 주세요.");
        Translator t=client("ko",language);
        try{
            Tasks.await(t.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build()),240,TimeUnit.SECONDS);
        }finally{t.close();}
    }
    static void remove(String code)throws Exception{
        if("en".equals(code))return;
        TranslateRemoteModel model=new TranslateRemoteModel.Builder(TravelPolicy.language(code)).build();
        invalidatePairs();
        try { Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model),25,TimeUnit.SECONDS); }
        finally { invalidatePairs(); }
    }
    static final class Text {
        final String value; final boolean offline,card;
        Text(String text,boolean onDevice){this(text,onDevice,false);}
        Text(String text,boolean onDevice,boolean fixed){value=text;offline=onDevice;card=fixed;}
    }
    static String translateLocal(String input,String from,String to)throws Exception{
        if(input==null||input.trim().isEmpty()||input.length()>1600)throw new IOException("한 문장씩 말해 주세요.");
        if(from.equals(to))return input;
        ReadyPair pair=acquire(from,to);
        boolean success=false;
        try {
            String answer=Tasks.await(pair.translator.translate(input.trim()),18,TimeUnit.SECONDS);
            if(answer==null||answer.trim().isEmpty())throw new IOException("번역 결과가 없어요.");
            success=true;
            return answer.trim();
        }finally{release(pair,success);}
    }
    static Text translate(Context c,GeminiClient g,String value,String from,String to,boolean stayLocal)throws Exception{
        return translate(c,g,value,from,to,stayLocal,()->true);
    }
    static Text translate(Context c,GeminiClient g,String value,String from,String to,boolean stayLocal,
                          java.util.function.BooleanSupplier current)throws Exception{
        if(!current.getAsBoolean())throw new java.util.concurrent.CancellationException();
        if("ko".equals(from) && "zh".equals(to)){
            String exact=TravelPhrases.quickChinese(value);
            if(exact!=null)return new Text(exact,false,true);
        }
        if(!stayLocal && !local(c) && g!=null && g.hasKey()){
            try{
                String answer=from.equals("ko")&&!to.equals("ko") ? g.translateForSpeaking(value,to)
                        :g.translateToLanguage(value,name(to));
                return new Text(answer,false);
            }catch(Exception unavailable){
                if(!current.getAsBoolean())throw new java.util.concurrent.CancellationException();
                if(online(c,false))weak();
            }
        }
        if(!current.getAsBoolean())throw new java.util.concurrent.CancellationException();
        try{return new Text(translateLocal(value,from,to),true);}
        catch(Exception missing){
            String card=TravelPhrases.find(value,from,to);
            if(card!=null)return new Text(card,false,true);
            throw missing;
        }
    }
    static Text outbound(Context c,GeminiClient g,String value,String to)throws Exception{
        return translate(c,g,value,"ko",to,false);
    }
    static String hear(Context c,GeminiClient g,OpusPcmDecoder.Result audio)throws Exception{
        String cloud = null;
        if(!local(c)&&g.hasKey()){
            try{cloud=GeminiAudioTranscriber.transcribeQuestion(g,audio.pcm,audio.sampleRate,audio.channelCount,ignored->{});}
            catch(GeminiAudioTranscriber.TimecodeOnly offset){
                // Retry this already captured clip locally once. Stay online for the next turn.
            }
            catch(Exception failed){weak();}
        }
        if (cloud!=null) {
            return checkClock(c,audio,cloud);
        }
        return OfflineVoice.recognize(c,audio.pcm,audio.sampleRate,audio.channelCount,"ko");
    }
    private static String checkClock(Context c,OpusPcmDecoder.Result audio,String cloud){
        if (!OfflineQuickAnswer.timerRequest(WakePhrase.parse(cloud).command)) return cloud;
        // Only a clear current-time question can replace a suspected timer
        // misrecognition. Never promote a second-pass watch/camera command.
        try {
            String retry=OfflineVoice.recognize(c,audio.pcm,audio.sampleRate,audio.channelCount,"ko");
            if (OfflineQuickAnswer.clockQuestion(WakePhrase.parse(retry).command)) return retry;
        } catch (Exception unavailable) {
            // The local timer response is truthful even if recognition fails.
        }
        return cloud;
    }

    static RearTurn rear(Context c,GeminiClient client,OpusPcmDecoder.Result audio,
                         java.util.function.BooleanSupplier current)throws Exception{
        return rear(c,client,audio,current,null);
    }
    static RearTurn rear(Context c,GeminiClient client,OpusPcmDecoder.Result audio,
                         java.util.function.BooleanSupplier current,ShortRecognition.Preview preview)throws Exception{
        if(!current.getAsBoolean())return RearTurn.quiet();
        String[] detected=null;
        String source="휴대폰";
        if(!local(c) && client.hasKey()){
            long durationMs=audio.pcm.length*1000L/(2L*audio.sampleRate*audio.channelCount);
            RearTurn heard=null;
            if(durationMs<=6000){
                String[] early=preview==null?null:preview.ready();
                if(early!=null && "ko".equals(early[0]) && OfflineQuickAnswer.shortQuestion(early[1]))
                    return RearTurn.identified("ko",early[1],"",true).via("휴대폰 · 미리 인식");
                ShortRecognition.Result result=ShortRecognition.run(
                        ()->GeminiAudioTranscriber.rearQuestion(client,audio),
                        ()->preview==null?OfflineVoice.detect(c,audio):
                                ShortRecognition.verifyPreview(preview.result(),()->OfflineVoice.detect(c,audio),current),
                        current,ShortRecognition.DELAY_MS);
                if(!current.getAsBoolean())return RearTurn.quiet();
                if(result.failure)weak();
                heard=result.online;
                detected=result.detected;
                if(heard==null && !result.failure && ShortRecognition.previewRequest(detected))
                    return RearTurn.identified("ko",detected[1],"",true).via("휴대폰 · 미리보기 명령 확인");
                if(heard==null && result.quick() && !result.failure)
                    source=preview==null?"휴대폰 빠른 인식":"휴대폰 · 미리 인식";
                else source="온라인 후 휴대폰";
            }else{
                try{heard=GeminiAudioTranscriber.rearQuestion(client,audio);}
                catch(Exception failed){if(current.getAsBoolean())weak();}
                source="온라인 후 휴대폰";
            }
            if(!current.getAsBoolean())return RearTurn.quiet();
            if(heard!=null && heard.translated())return RearTurn.quiet();
            if(heard!=null && !heard.source.isEmpty()){
                if(!OfflineQuickAnswer.timerRequest(WakePhrase.parse(heard.source).command))return heard;
                if(detected!=null){
                    if("ko".equals(detected[0]) && OfflineQuickAnswer.clockQuestion(detected[1]))
                        return RearTurn.identified("ko",detected[1],"",true).via("휴대폰 시각 재확인");
                    return heard;
                }
                String checked=checkClock(c,audio,heard.source);
                return RearTurn.question(checked).via("온라인 · 타이머 확인");
            }
        }
        if(!current.getAsBoolean())return RearTurn.quiet();
        if(preview!=null){
            // A partial recording must never become an action, watch message or translation.
            String[] early=detected!=null?detected:preview.result();
            detected=early!=null && "ko".equals(early[0]) && OfflineQuickAnswer.shortQuestion(early[1])?early:null;
        }
        if(!current.getAsBoolean())return RearTurn.quiet();
        if(detected==null)detected=OfflineVoice.detect(c,audio);
        if(!current.getAsBoolean())return RearTurn.quiet();
        return RearTurn.identified(detected[0],detected[1],"",true).via(source);
    }

    // A touch never runs an AI question, short-answer shortcut or device command.
    static RearTurn interpretTouch(Context c,GeminiClient client,OpusPcmDecoder.Result audio,
                                   java.util.function.BooleanSupplier current)throws Exception{
        if(!current.getAsBoolean())return RearTurn.quiet();
        if(!local(c) && client.hasKey()){
            return ShortRecognition.interpret(
                    ()->current.getAsBoolean()?GeminiAudioTranscriber.touchTranslation(client,audio):RearTurn.quiet(),
                    ()->interpretLocal(c,client,audio,()->current.getAsBoolean() && !Thread.currentThread().isInterrupted()),
                    current,1800L);
        }
        return interpretLocal(c,client,audio,current);
    }
    private static RearTurn interpretLocal(Context c,GeminiClient client,OpusPcmDecoder.Result audio,
                                           java.util.function.BooleanSupplier current)throws Exception{
        if(!current.getAsBoolean())return RearTurn.quiet();
        String[] detected=OfflineVoice.detect(c,audio);
        String lang=detected[0], text=detected[1];
        if(text.isEmpty() || !current.getAsBoolean())return RearTurn.quiet();
        if("ko".equals(lang))return RearTurn.identified(lang,text,"",true);
        for(String code:WatchLanguages.CODES){
            if(!TravelPolicy.language(code).equals(lang))continue;
            Text result=translate(c,client,text,code,"ko",true,current);
            return RearTurn.identified(code,text,result.value,true);
        }
        throw new IOException("이 언어의 오프라인 통역을 지원하지 않아요.");
    }

    static String error(Exception e){
        return e instanceof IOException && e.getMessage()!=null ? e.getMessage() :
            "오프라인 통역을 준비하지 못했어요. 언어팩을 확인해 주세요.";
    }
    private Travel(){}
}
