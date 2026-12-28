package io.github.qkdhdh11stack.m98smartai;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/** Keep speech order during startup. Only drop expired audio on prolonged outages. */
final class AudioFlow {
    private final ArrayDeque<byte[]> preRoll=new ArrayDeque<>();
    private final HissFilter.Live hiss=new HissFilter.Live();
    private float gain=1,voiceEnvelope;
    private float previous,filtered;
    // Continuous 75 Hz high-pass. Keep every sample and avoid pumping ambient
    // rumble up to the level of a weak syllable.
    private void filter(byte[] block){
        for(int i=0;i<block.length;i+=2){
            int x=(short)((block[i]&255)|(block[i+1]<<8));
            filtered=0.9855f*(x-previous)+0.971f*filtered;
            previous=x;
            int y=Math.max(-32768,Math.min(32767,Math.round(filtered)));
            block[i]=(byte)y;block[i+1]=(byte)(y>>8);
        }
    }
    int peak;
    private final int[] peaks=new int[20];
    private final int[] leveled=new int[20];
    volatile int sentPeak;
    private int head,hang;
    private final byte[] probe=new byte[16000];
    private int used;
    volatile int recentPeak;
    volatile float applied=1;
    // Playback backlog in 24 kHz mono PCM16 bytes, with hysteresis.
    static float pace(long bytes,float old){
        if(bytes>=72000 || old>=1.15f && bytes>=48000)return 1.15f;
        if(bytes>=33600 || old>1f && bytes>=14400)return 1.08f;
        return 1f;
    }
    private boolean speech(byte[] raw,int max){
        if(raw.length!=3200)return false;
        if(used==probe.length){
            System.arraycopy(probe,3200,probe,0,used-3200);used-=3200;
        }
        int scale=Math.min(96,Math.max(1,15000/Math.max(1,max)));
        for(int i=0;i<raw.length;i+=2){
            int x=(short)((raw[i]&255)|(raw[i+1]<<8))*scale;
            probe[used++]=(byte)x;probe[used++]=(byte)(x>>8);
        }
        if(max<12 || max>6000){hang=0;return false;}
        byte[] samples=used==probe.length?probe:java.util.Arrays.copyOf(probe,used);
        VoiceEndpointDetector.Window window=VoiceEndpointDetector.analyze(samples,16000,1,500,1000,true);
        if(window!=null&&!window.steadyTail&&(window.possibleOnset||window.speech&&window.quietMs<150))hang=4;
        else if(hang>0)hang--;
        return hang>0;
    }
    // Inspect the current 100 ms before sending it. A rising syllable may
    // precede the pitch detector. Reject single clicks and stationary hiss.
    private static boolean onset(byte[] block,int peak){
        if(block.length!=3200||peak<12||peak>2200)return false;
        long min=Long.MAX_VALUE,max=0,total=0;
        for(int i=0;i<3200;i+=320){
            long energy=0;
            for(int j=i;j<i+320;j+=2){
                int x=(short)((block[j]&255)|(block[j+1]<<8));
                energy+=x*x;
            }
            min=Math.min(min,energy);max=Math.max(max,energy);total+=energy;
        }
        return max>=160L*4*4&&max>min*4&&total>max*1.35&&total>25L*peak*peak;
    }
    void hold(byte[] block){
        if(preRoll.size()==20)preRoll.removeFirst();
        preRoll.addLast(block);
    }
    void clear(){preRoll.clear();}
    boolean send(byte[] block,Predicate<byte[]> sender){
        hold(block);
        while(!preRoll.isEmpty()){
            if(!sender.test(preRoll.getFirst()))return false;
            preRoll.removeFirst();
        }
        return true;
    }
    void level(byte[] block){
        if(block.length==3200)filter(block);
        int max=0;
        for(int i=0;i<block.length;i+=2)
            max=Math.max(max,Math.abs((int)(short)((block[i]&255)|(block[i+1]<<8))));
        peak=max;
        int slot=head;head=(head+1)%peaks.length;peaks[slot]=max;
        int recent=0;for(int v:peaks)recent=Math.max(recent,v);recentPeak=recent;
        boolean voiced=speech(block,max);
        boolean start=!voiced&&onset(block,max);
        // Estimate the level and onset on unattenuated PCM. Do not let automatic
        // gain compensate for the noise we removed. Preserve the peak limiter.
        hiss.process(block,voiced||start);
        int ceiling=max;
        for(int i=0;i<block.length;i+=2)
            ceiling=Math.max(ceiling,Math.abs((int)(short)((block[i]&255)|(block[i+1]<<8))));
        float limit=23500f/Math.max(1,ceiling);
        // Keep the last vowel from pulling room noise up during the next pause.
        voiceEnvelope=Math.max(max,voiceEnvelope*.68f);
        float target=voiced?Math.min(24f,Math.max(2f,8000f/voiceEnvelope)):
            start?Math.min(12f,Math.max(2f,5000f/voiceEnvelope)):(max<90?1f:Math.min(3f,1f+max/450f));
        float before=Math.min(gain,Math.max(1f,limit));
        target=Math.max(1f,Math.min(target,limit));
        gain=max<12?1f:before+(target<before?(voiced?.42f:.78f):voiced||start?.85f:.32f)*(target-before);
        applied=gain;
        int out=0;
        for(int i=0;i<block.length;i+=2){
            int x=(short)((block[i]&255)|(block[i+1]<<8));
            int y=Math.min(32767,Math.max(-32768,Math.round(x*(before+(gain-before)*Math.min(1f,(i+2f)/Math.min(320,block.length))))));
            out=Math.max(out,Math.abs(y));
            block[i]=(byte)y;block[i+1]=(byte)(y>>8);
        }
        leveled[slot]=out;int high=0;for(int value:leveled)high=Math.max(value,high);sentPeak=high;
    }
}
