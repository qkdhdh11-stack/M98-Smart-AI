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
    // A preview is for local, non-actionable questions only. Keep the normal
    // multilingual decoder for the complete recording, including all commands.
    static synchronized String[] shortKorean(Context c,OpusPcmDecoder.Result clip)throws IOException{
        if(Thread.currentThread().isInterrupted())return null;
        float[] audio=TravelPolicy.mono(clip.pcm,clip.sampleRate,clip.channelCount);
        if(audio==null || audio.length>96000)return null;
        prepare(c);
        if(Thread.currentThread().isInterrupted())return null;
        byte[] data=decode(audio,"ko-short");
        if(data==null || Thread.currentThread().isInterrupted())return null;
        return ShortRecognition.localQuestion(new String(data,StandardCharsets.UTF_8));
    }
    // The tag and transcription must come from the same decode under the model lock.
    static synchronized String[] detect(Context c,OpusPcmDecoder.Result clip)throws IOException{
        float[] audio=TravelPolicy.mono(clip.pcm,clip.sampleRate,clip.channelCount);
        if(audio==null)return new String[]{"",""};
        prepare(c);
        byte[] data=decode(audio,"auto");
        if(data==null)throw new IOException("안경 음성의 언어를 확인하지 못했어요.");
        String[] parts=new String(data,StandardCharsets.UTF_8).split("\n",2);
        if(parts.length!=2)return new String[]{"",""};
        parts[1]=TravelPolicy.clean(parts[1]);
        return parts;
    }
    private OfflineVoice(){}
}
