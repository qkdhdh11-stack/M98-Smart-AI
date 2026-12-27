package io.github.qkdhdh11stack.m98smartai;

import android.media.*;
import java.nio.*;
import java.util.function.Consumer;

/** A single Opus codec for the whole stream. Produce 100 ms of PCM16 at a time. */
final class StreamDecoder implements AutoCloseable {
    private MediaCodec codec;
    private int channels=1,rate=48000,offset;
    private long time;
    private byte[] block=new byte[3200];
    private final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    private final Consumer<byte[]> next;
    StreamDecoder(Consumer<byte[]> next){this.next=next;}
    void push(byte[] frame)throws Exception{
        if(codec==null){
            MediaFormat fmt=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS,48000,1);
            fmt.setByteBuffer("csd-0",ByteBuffer.wrap(new byte[]{79,112,117,115,72,101,97,100,1,1,0,0,(byte)128,62,0,0,0,0,0}));
            fmt.setByteBuffer("csd-1",ByteBuffer.allocate(8));fmt.setByteBuffer("csd-2",ByteBuffer.allocate(8));
            codec=MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS);
            codec.configure(fmt,null,null,0);codec.start();
        }
        int slot=codec.dequeueInputBuffer(12000);
        if(slot<0){drain();slot=codec.dequeueInputBuffer(12000);}
        if(slot<0)throw new IllegalStateException();
        ByteBuffer buf=codec.getInputBuffer(slot);buf.clear();buf.put(frame);
        codec.queueInputBuffer(slot,0,frame.length,time,0);time+=20000;drain();
    }
    private void drain(){
        while(true){
            int n=codec.dequeueOutputBuffer(info,0);
            if(n==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                MediaFormat f=codec.getOutputFormat();rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                if(rate%16000!=0||rate<16000||channels<1||channels>2)throw new IllegalStateException();
                continue;
            }
            if(n<0)return;
            try{
                ByteBuffer b=codec.getOutputBuffer(n).order(ByteOrder.LITTLE_ENDIAN);
                b.position(info.offset);b.limit(info.offset+info.size);
                int k=channels*(rate/16000);
                while(b.remaining()>=2*k){
                    int sample=0;
                    for(int i=0;i<k;i++)sample+=b.getShort();
                    sample/=k;
                    block[offset++]=(byte)sample;block[offset++]=(byte)(sample>>8);
                    if(offset==block.length){byte[] out=block;offset=0;block=new byte[3200];next.accept(out);}
                }
            }finally{codec.releaseOutputBuffer(n,false);}
        }
    }
    public void close(){if(codec!=null){codec.release();codec=null;}offset=0;time=0;}
}
