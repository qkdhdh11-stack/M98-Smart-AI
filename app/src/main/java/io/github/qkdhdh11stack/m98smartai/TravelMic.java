package io.github.qkdhdh11stack.m98smartai;

import android.media.*;
import android.os.SystemClock;
import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** One foreground sentence from the phone. Never started by the pocket service. */
final class TravelMic {
    interface Listener { void ready(); void speechStarted(); void recognizing(); void result(String text,String error); }
    private volatile boolean cancelled;
    private volatile AudioRecord active;
    void cancel(){
        cancelled=true;
        AudioRecord r=active;
        if(r!=null)try{r.stop();}catch(RuntimeException ignored){}
    }
    void start(Context c,String lang,Listener listener){
        new Thread(()->{
            try{
                byte[] pcm=capture(listener);
                if(cancelled)return;
                String value="";
                if(pcm!=null){
                    listener.recognizing();
                    value=OfflineVoice.recognize(c,pcm,16000,1,lang);
                }
                if(!cancelled)listener.result(value,null);
            }catch(Exception failure){
                if(!cancelled)listener.result("",failure instanceof java.io.IOException?
                        Travel.error(failure):"마이크를 열지 못했어요. 권한을 확인해 주세요.");
            }
        },"travel-mic").start();
    }
    private byte[] capture(Listener listener)throws Exception{
        int channel=AudioFormat.CHANNEL_IN_MONO,format=AudioFormat.ENCODING_PCM_16BIT;
        int min=AudioRecord.getMinBufferSize(16000,channel,format);
        if(min<=0)throw new IllegalStateException();
        AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,channel,format,Math.max(32000,min*2));
        active=mic;
        try{
            if(cancelled)return null;
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
            listener.ready();
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            byte[] chunk=new byte[6400],prior=null;
            boolean heard=false;
            int quiet=0;
            long start=SystemClock.elapsedRealtime();
            while(!cancelled && data.size()<16000*2*21 && SystemClock.elapsedRealtime()-start<23000){
                int count=mic.read(chunk,0,chunk.length,AudioRecord.READ_BLOCKING);
                if(count<=0){if(cancelled)return null;throw new IllegalStateException();}
                boolean voiced=VoiceEndpointDetector.containsSpeech(count==chunk.length?chunk:Arrays.copyOf(chunk,count),16000,1,0);
                if(!heard && !voiced){
                    prior=Arrays.copyOf(chunk,count);
                    if(SystemClock.elapsedRealtime()-start>19000)break;
                    continue;
                }
                if(!heard){
                    listener.speechStarted();
                    if(prior!=null)data.write(prior);
                }
                heard=true;data.write(chunk,0,count);
                quiet=voiced?0:quiet+count;
                if(quiet>=32000)break;
            }
            return heard?data.toByteArray():null;
        }finally{
            active=null;
            try{mic.stop();}catch(RuntimeException ignored){}
            mic.release();
        }
    }
}
