package io.github.qkdhdh11stack.m98smartai;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/** Keep speech order during startup. Only drop expired audio on prolonged outages. */
final class AudioFlow {
    private final ArrayDeque<byte[]> preRoll=new ArrayDeque<>();
    private float gain=1;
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
        int scale=Math.min(12,Math.max(1,15000/Math.max(1,max)));
        for(int i=0;i<raw.length;i+=2){
            int x=(short)((raw[i]&255)|(raw[i+1]<<8))*scale;
            probe[used++]=(byte)x;probe[used++]=(byte)(x>>8);
        }
        if(max<35 || max>6000){hang=0;return false;}
        byte[] samples=used==probe.length?probe:java.util.Arrays.copyOf(probe,used);
        VoiceEndpointDetector.Window window=VoiceEndpointDetector.analyze(samples,16000,1,500,1000,true);
        if(window!=null && window.speech && window.quietMs<150)hang=3;
        else if(hang>0)hang--;
        return hang>0;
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
        peaks[head++%peaks.length]=max;
        int recent=0;for(int v:peaks)recent=Math.max(recent,v);recentPeak=recent;
        // Preserve the previous response for normal speech. Extend gain only for weak voiced blocks.
        boolean voiced=speech(block,max);
        float limit=23500f/Math.max(1,max);
        float target=voiced?Math.min(8f,Math.max(2f,8000f/max)):(max<90?1f:Math.min(3f,1f+max/450f));
        float before=Math.min(gain,Math.max(1f,limit));
        target=Math.max(1f,Math.min(target,limit));
        gain=max<35?1f:before+(target<before?.42f:voiced?.58f:.32f)*(target-before);
        applied=gain;
        for(int i=0;i<block.length;i+=2){
            int x=(short)((block[i]&255)|(block[i+1]<<8));
            int y=Math.min(32767,Math.max(-32768,Math.round(x*(before+(gain-before)*Math.min(1f,(i+2f)/Math.min(320,block.length))))));
            block[i]=(byte)y;block[i+1]=(byte)(y>>8);
        }
    }
}
