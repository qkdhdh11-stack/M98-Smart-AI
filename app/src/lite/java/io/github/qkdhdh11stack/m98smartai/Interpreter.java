package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.io.ByteArrayOutputStream;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.android.gms.tasks.Tasks;

/** Each press starts a new instance. All queues are bounded. */
final class Interpreter {
    private final Context app;
    private final KoreanStream cloud;
    private final Consumer<String> status,read;
    private final Thread receiver;
    private volatile boolean stopped;
    private final ArrayBlockingQueue<byte[]> packets=new ArrayBlockingQueue<>(100);
    private final ThreadPoolExecutor local=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(2),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final ByteArrayOutputStream phrase=new ByteArrayOutputStream();
    private final Deque<byte[]> history=new ArrayDeque<>();
    private boolean talking;
    private int tail;
    Interpreter(Context app,Consumer<String> status,Consumer<String> read){
        this.app=app;this.status=status;this.read=read;
        cloud=new KoreanStream(app,status);
        receiver=new Thread(this::receive,"m98-opus");receiver.start();
    }
    void pause(boolean value){cloud.pauseForPhoto(value);}
    void offer(byte[] packet){
        byte[] frame=Arrays.copyOfRange(packet,5,45);
        if(!packets.offer(frame)){packets.poll();packets.offer(frame);}
    }
    private void receive(){
        try(StreamDecoder decoder=new StreamDecoder(this::audio)){
            while(!stopped){
                cloud.poll();
                byte[] packet=packets.poll(500,TimeUnit.MILLISECONDS);
                if(packet==null)continue;
                try{decoder.push(packet);}catch(Exception error){decoder.close();status.accept("안경 음성 복구 중");}
            }
        }catch(InterruptedException ignored){}
    }
    private void audio(byte[] block){
        if(stopped)return;
        history.addLast(block);
        if(history.size()>5)history.removeFirst();
        byte[] window=new byte[history.size()*3200];int pos=0;
        for(byte[] b:history){System.arraycopy(b,0,window,pos,b.length);pos+=b.length;}
        VoiceEndpointDetector.Window w=VoiceEndpointDetector.analyze(window,16000,1,500,1000,true);
        boolean voiced=w!=null && w.speech && w.quietMs<155;
        if(voiced)tail=0;else tail++;
        if(!voiced && !talking)return;
        if(!talking){talking=true;phrase.write(window,0,window.length);}
        else phrase.write(block,0,block.length);
        boolean done=tail>=6;
        if(cloud.available()){
            byte[] p=phrase.toByteArray();
            if(cloud.feed(p,voiced))phrase.reset();
        }
        if(done || phrase.size()>=144000){
            if(phrase.size()>=9600 && !cloud.available()){
                byte[] p=phrase.toByteArray();local.execute(()->translate(p));
            }
            phrase.reset();history.clear();talking=false;
        }
    }
    static Translator translator(String lang){
        return Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(TravelPolicy.language(lang))
            .setTargetLanguage("ko").build());
    }
    static void prepare(String lang)throws Exception{
        try(Translator t=translator(lang)){
            Tasks.await(t.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build()),240,TimeUnit.SECONDS);
        }
    }
    private void translate(byte[] data){
        if(stopped || cloud.available())return;
        try{
            String[] src=OfflineVoice.detect(app,new OpusPcmDecoder.Result(data,16000,1,1));
            if(stopped||cloud.available()||!Controls.foreign(src[0],src[1]))return;
            try(Translator t=translator(src[0])){
                String result=Tasks.await(t.translate(src[1]),9,TimeUnit.SECONDS);
                if(!stopped && !cloud.available() && result.matches("(?s).*[가-힣].*"))read.accept(result);
            }
        }catch(Exception error){if(!stopped&&!cloud.available())status.accept("오프라인 언어팩을 확인하세요");}
    }
    void stop(){stopped=true;cloud.cancel();receiver.interrupt();packets.clear();local.shutdownNow();}
}
