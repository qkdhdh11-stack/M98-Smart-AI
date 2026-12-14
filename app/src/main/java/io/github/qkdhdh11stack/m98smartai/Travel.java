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
        Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model),25,TimeUnit.SECONDS);
    }
    static final class Text {
        final String value; final boolean offline,card;
        Text(String text,boolean onDevice){this(text,onDevice,false);}
        Text(String text,boolean onDevice,boolean fixed){value=text;offline=onDevice;card=fixed;}
    }
    static String translateLocal(String input,String from,String to)throws Exception{
        if(input==null||input.trim().isEmpty()||input.length()>1600)throw new IOException("한 문장씩 말해 주세요.");
        if(from.equals(to))return input;
        Set<String> models=installed();
        for(String code:new String[]{from,to})if(!TravelPolicy.ready(models,code))
            throw new IOException(name(code)+" 언어팩이 필요해요. 대화 통역 오른쪽 위의 언어팩을 눌러 주세요.");
        Translator t=client(from,to);
        try {
            String answer=Tasks.await(t.translate(input.trim()),18,TimeUnit.SECONDS);
            if(answer==null||answer.trim().isEmpty())throw new IOException("번역 결과가 없어요.");
            return answer.trim();
        }finally{t.close();}
    }
    static Text translate(Context c,GeminiClient g,String value,String from,String to,boolean stayLocal)throws Exception{
        return translate(c,g,value,from,to,stayLocal,()->true);
    }
    static Text translate(Context c,GeminiClient g,String value,String from,String to,boolean stayLocal,
                          java.util.function.BooleanSupplier current)throws Exception{
        if(!current.getAsBoolean())throw new java.util.concurrent.CancellationException();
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
        if(!local(c)&&g.hasKey()){
            try{return GeminiAudioTranscriber.transcribeQuestion(g,audio.pcm,audio.sampleRate,audio.channelCount,ignored->{});}
            catch(Exception failed){weak();}
        }
        return OfflineVoice.recognize(c,audio.pcm,audio.sampleRate,audio.channelCount,"ko");
    }
    static String error(Exception e){
        return e instanceof IOException && e.getMessage()!=null ? e.getMessage() :
            "오프라인 통역을 준비하지 못했어요. 언어팩을 확인해 주세요.";
    }
    private Travel(){}
}
