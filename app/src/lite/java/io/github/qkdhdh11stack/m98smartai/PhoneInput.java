package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import java.util.Arrays;
import java.util.function.Consumer;

/** Session-only phone input. Keep the media output routed to the glasses.
 * Never start SCO and never silently substitute another microphone. */
final class PhoneInput {
    private final Context app;
    private volatile boolean closed;
    private AudioRecord live;
    PhoneInput(Context app){this.app=app;}

    void capture(Consumer<byte[]> deliver) throws InterruptedException {
        if(closed)return;
        AudioManager audio=app.getSystemService(AudioManager.class);
        AudioDeviceInfo mic=null;
        for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_INPUTS)){
            if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){mic=d;break;}
        }
        if(mic==null||audio.isMicrophoneMute())throw new IllegalStateException();
        int rate=16000, channels=AudioFormat.CHANNEL_IN_MONO, enc=AudioFormat.ENCODING_PCM_16BIT;
        int size=AudioRecord.getMinBufferSize(rate,channels,enc);
        if(size<=0)throw new IllegalStateException();
        int source=Boolean.parseBoolean(audio.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED))
                ?MediaRecorder.AudioSource.UNPROCESSED:MediaRecorder.AudioSource.VOICE_RECOGNITION;
        AudioRecord record=new AudioRecord.Builder()
                .setAudioSource(source)
                .setAudioFormat(new AudioFormat.Builder().setEncoding(enc).setChannelMask(channels)
                        .setSampleRate(rate).build())
                .setBufferSizeInBytes(Math.max(size,12800)).build();
        byte[] block=new byte[3200];
        try{
            if(record.getState()!=AudioRecord.STATE_INITIALIZED||!record.setPreferredDevice(mic))
                throw new IllegalStateException();
            synchronized(this){
                if(closed)return;
                record.startRecording();
                live=record;
            }
            long waiting=SystemClock.elapsedRealtime();
            boolean routed=false;
            int pos=0;
            while(!closed){
                int n=record.read(block,pos,block.length-pos,AudioRecord.READ_NON_BLOCKING);
                if(closed)return;
                if(n<0||record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
                if(n==0){
                    if(SystemClock.elapsedRealtime()-waiting>2000)throw new IllegalStateException();
                    Thread.sleep(8);
                    continue;
                }
                pos+=n;
                if(pos<block.length)continue;
                pos=0;
                AudioDeviceInfo actual=record.getRoutedDevice();
                if(actual==null&&!routed&&SystemClock.elapsedRealtime()-waiting<1000)continue;
                if(actual==null||actual.getType()!=AudioDeviceInfo.TYPE_BUILTIN_MIC||audio.isMicrophoneMute())
                    throw new IllegalStateException();
                AudioRecordingConfiguration config=record.getActiveRecordingConfiguration();
                if(config!=null&&config.isClientSilenced())throw new IllegalStateException();
                routed=true;waiting=SystemClock.elapsedRealtime();
                byte[] out=block;block=new byte[3200];
                if(!closed)deliver.accept(out);
            }
        }finally{
            Arrays.fill(block,(byte)0);
            synchronized(this){
                if(live!=null)stopCapture();
                record.release();
            }
        }
    }
    private void stopCapture(){
        try{live.stop();}catch(RuntimeException ignored){}finally{live=null;}
    }
    synchronized void close(){
        closed=true;
        if(live!=null)stopCapture();
    }
}
