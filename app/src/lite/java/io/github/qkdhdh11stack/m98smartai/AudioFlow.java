package io.github.qkdhdh11stack.m98smartai;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/** Keep speech order during startup. Only drop expired audio on prolonged outages. */
final class AudioFlow {
    private final ArrayDeque<byte[]> preRoll=new ArrayDeque<>();
    private float gain=1;
    int peak;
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
        int max=0;
        for(int i=0;i<block.length;i+=2)
            max=Math.max(max,Math.abs((int)(short)((block[i]&255)|(block[i+1]<<8))));
        peak=max;
        float ceiling=Math.min(4f,23500f/Math.max(1,max));
        float target=max<90?1f:Math.max(1f,ceiling);
        gain=target<gain?target:gain+.18f*(target-gain);
        for(int i=0;i<block.length;i+=2){
            int x=(short)((block[i]&255)|(block[i+1]<<8));
            int y=Math.min(32767,Math.max(-32768,Math.round(x*gain)));
            block[i]=(byte)y;block[i+1]=(byte)(y>>8);
        }
    }
}
