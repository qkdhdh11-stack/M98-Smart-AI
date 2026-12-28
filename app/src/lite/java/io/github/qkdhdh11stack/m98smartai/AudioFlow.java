package io.github.qkdhdh11stack.m98smartai;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/** Keep speech order during startup. Only drop expired audio on prolonged outages. */
final class AudioFlow {
    private final ArrayDeque<byte[]> preRoll=new ArrayDeque<>();
    int peak;
    private final int[] peaks=new int[20];
    private int head;
    volatile int recentPeak;
    boolean speechEnergy;
    private final double[] levels=new double[20],ordered=new double[20];
    private int filled;

    // Playback backlog in 24 kHz mono PCM16 bytes, with hysteresis.
    static float pace(long bytes,float old){
        if(bytes>=72000 || old>=1.15f && bytes>=48000)return 1.15f;
        if(bytes>=33600 || old>1f && bytes>=14400)return 1.08f;
        return 1f;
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

    // Read-only meters and boundaries for caption review. No samples are
    // changed or discarded. The online stream includes every quiet frame.
    void measure(byte[] block){
        int max=0;
        long energy=0;
        for(int i=0;i+1<block.length;i+=2){
            int x=(short)((block[i]&255)|(block[i+1]<<8));
            max=Math.max(max,Math.abs(x));
            energy+=(long)x*x;
        }
        peak=max;
        double power=energy/(double)Math.max(1,block.length/2);
        System.arraycopy(levels,0,ordered,0,filled);
        java.util.Arrays.sort(ordered,0,filled);
        double floor=filled<3?0:ordered[filled/5];
        speechEnergy=max>=12&&power>Math.max(9,1.45*floor);
        levels[head]=power;
        peaks[head]=max;
        head=(head+1)%peaks.length;
        filled=Math.min(filled+1,levels.length);
        int recent=0;
        for(int value:peaks)recent=Math.max(recent,value);
        recentPeak=recent;
    }
}
