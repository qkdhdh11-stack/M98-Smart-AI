package io.github.qkdhdh11stack.m98smartai;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.Consumer;

/** Convert decoded Opus to one 16 kHz mono stream. Keep FIR history and
 * decimation phase across callbacks, including partial 100 ms blocks. */
final class SpeechPcm {
    private final Consumer<byte[]> output;
    private byte[] block=new byte[3200];
    private int used,phase,head,factor;
    private float[] kernel,history;
    SpeechPcm(Consumer<byte[]> output){this.output=output;}

    // Odd length symmetric FIR with 0.625 ms group delay for 32/48 kHz.
    // Reject energy above the new Nyquist band before decimation.
    private void configure(int step){
        if(step==factor)return;
        if(step<1||step>6)throw new IllegalArgumentException();
        factor=step;phase=head=0;
        int mid=10*step;
        kernel=new float[2*mid+1];history=new float[kernel.length];
        double sum=0,cutoff=.445/step;
        for(int i=-mid;i<=mid;i++){
            double w=.54+.46*Math.cos(Math.PI*i/mid);
            double v=i==0?2*cutoff:Math.sin(2*Math.PI*cutoff*i)/(Math.PI*i);
            kernel[i+mid]=(float)(w*v);sum+=kernel[i+mid];
        }
        for(int i=0;i<kernel.length;i++)kernel[i]/=sum;
    }
    void accept(ByteBuffer data,int rate,int channels){
        if(rate<16000||rate%16000!=0||channels<1||channels>2||data.remaining()%(2*channels)!=0)
            throw new IllegalArgumentException();
        configure(rate/16000);
        while(data.hasRemaining()){
            int mono=data.getShort();
            if(channels==2)mono=(mono+data.getShort())/2;
            if(factor>1){
                history[head]=mono;
                if(++head==history.length)head=0;
                if(++phase<factor)continue;
                phase=0;
                float acc=0;
                int j=head;
                for(float c:kernel){
                    acc+=c*history[j];
                    if(++j==history.length)j=0;
                }
                mono=Math.max(-32768,Math.min(32767,Math.round(acc)));
            }
            block[used++]=(byte)mono;block[used++]=(byte)(mono>>8);
            if(used==block.length)emit();
        }
    }
    private void emit(){
        byte[] out=block;
        block=new byte[3200];used=0;output.accept(out);
    }
    // Used by finite microphone checks. No padding is transmitted live.
    void finish(){if(used>0)emit();}
    void clear(){
        if(history!=null)Arrays.fill(history,0f);
        Arrays.fill(block,(byte)0);phase=head=used=0;
    }
}
