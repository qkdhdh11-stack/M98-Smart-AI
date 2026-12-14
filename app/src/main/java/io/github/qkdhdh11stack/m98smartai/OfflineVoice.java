package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Worker thread only. Fresh language context each turn, no recordings saved. */
final class OfflineVoice {
    private static native boolean setup(AssetManager manager);
    private static native void unload();
    private static native byte[] decode(float[] mono,String language);
    private static final ScheduledExecutorService TIMER=Executors.newSingleThreadScheduledExecutor();
    private static boolean loaded;
    private static long generation;
    private static ScheduledFuture<?> eviction;
    private static synchronized void release(long token) {
        if(token!=generation || !loaded)return;
        unload();loaded=false;
    }
    static synchronized void prepare(Context context)throws IOException{
        try {
            if(!loaded){
                System.loadLibrary("m98speech");
                if(!setup(context.getAssets()))throw new IOException("음성 모델을 열 수 없어요.");
                loaded=true;
            }
            if(eviction!=null)eviction.cancel(false);
            long token=++generation;
            eviction=TIMER.schedule(()->release(token),75,TimeUnit.SECONDS);
        }catch(LinkageError bad){throw new IOException("이 기기에서 오프라인 음성 인식을 열 수 없어요.",bad);}
    }
    static synchronized String recognize(Context c,byte[] pcm,int hz,int channels,String code)throws IOException{
        float[] audio=TravelPolicy.mono(pcm,hz,channels);
        if(audio==null)return "";
        prepare(c);
        byte[] text=decode(audio,TravelPolicy.language(code));
        if(text==null)throw new IOException("오프라인 음성 인식을 마치지 못했어요.");
        return TravelPolicy.clean(new String(text,StandardCharsets.UTF_8));
    }
    private OfflineVoice(){}
}
