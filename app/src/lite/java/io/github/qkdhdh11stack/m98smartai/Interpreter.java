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
    private final CaptionLog.Session log;
    private final KoreanStream cloud;
    private final Consumer<String> status,read;
    private final Thread receiver;
    private final PhoneInput phone;
    private final Runnable inputFailed;
    private volatile boolean stopped;
    private final ArrayBlockingQueue<byte[]> packets=new ArrayBlockingQueue<>(100);
    private final ThreadPoolExecutor local=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(2),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final ByteArrayOutputStream phrase=new ByteArrayOutputStream();
    private final Deque<byte[]> history=new ArrayDeque<>();
    private boolean talking;
    private final AudioFlow flow=new AudioFlow();
    private volatile int decoded,lost,errors,localCount;
    private volatile String localSource="",localResult="";
    String report(){
        return String.format(Locale.KOREA,"%s %.1f초  ·  송신 %.1f초  ·  수신 %.1f초\n재생 %.1f초  ·  최근 2초 최대 %.1f%%  ·  오프라인 %d회\n원음 · 증폭 없음 · 재생 대기 %.1f초 · %.2f배속\n누락 %d  ·  해독 오류 %d  ·  재연결 %d %s",
            phone==null?"안경":"휴대폰",decoded/10f,cloud.sent/32000f,cloud.returned/48000f,cloud.written/48000f,
            flow.recentPeak*100f/32768,localCount,cloud.queuedMs/1000f,cloud.speed,lost+cloud.drops,errors,cloud.reconnects,cloud.reason)+log.reviewSummary();
    }
    String captions(){
        String a=cloud.available()?cloud.source:localSource,b=cloud.available()?cloud.translation:localResult;
        return "인식 원문\n"+(a.isEmpty()?"…":a)+"\n\n한국어 통역\n"+(b.isEmpty()?"…":b);
    }
    private int tail;
    Interpreter(Context app,Consumer<String> status,Consumer<String> read,boolean usePhone,Runnable inputFailed){
        this.inputFailed=inputFailed;
        phone=usePhone?new PhoneInput(app):null;
        this.app=app;this.status=status;this.read=read;
        log=CaptionLog.get(app).new Session();
        cloud=new KoreanStream(app,status,log);
        receiver=new Thread(this::receive,usePhone?"m98-phone":"m98-opus");receiver.start();
    }
    void pause(boolean value){cloud.pauseForPhoto(value);}
    void offer(byte[] packet){
        if(phone!=null||stopped)return;
        byte[] frame=Arrays.copyOfRange(packet,5,45);
        if(!packets.offer(frame)){lost++;packets.poll();packets.offer(frame);}
    }
    private void receive(){
        if(phone!=null){
            try{
                phone.capture(block->{
                    if(stopped)return;
                    cloud.poll();
                    audio(block);
                });
            }catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
            catch(RuntimeException failed){/* Stop this session instead of changing sources. */}
            finally{if(!stopped)inputFailed.run();}
            return;
        }
        try(StreamDecoder decoder=new StreamDecoder(this::audio)){
            while(!stopped){
                cloud.poll();
                byte[] packet=packets.poll(120,TimeUnit.MILLISECONDS);
                // A final buffered decoder output can arrive after a BLE burst.
                try{if(packet==null)decoder.drain();else decoder.push(packet);}catch(Exception error){errors++;decoder.close();status.accept("안경 음성 복구 중");}
            }
        }catch(InterruptedException ignored){}
    }
    private void audio(byte[] block){
        if(stopped)return;
        // Use one unmodified 16 kHz mono block for recognition and review.
        flow.measure(block);
        decoded++;
        log.review.add(block,flow.speechEnergy);
        // Stream every block, even quiet syllables. Local speech detection is offline-only.
        if(cloud.available()){
            if(flow.send(block,cloud::feed)){
                phrase.reset();history.clear();talking=false;tail=0;
                return;
            }
        }else flow.hold(block);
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
        boolean done=tail>=9 && phrase.size()>=57600;
        if(done || phrase.size()>=224000){
            if(phrase.size()>=9600 && !cloud.available()){
                flow.clear();byte[] p=phrase.toByteArray();local.execute(()->translate(p));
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
            if(stopped||cloud.available())return;
            localSource=src[1];
            if("ko".equals(src[0]) && Transcript.korean(src[1])){log.offline(src[1],"");return;}
            if(!Controls.foreign(src[0],src[1]))return;
            try(Translator t=translator(src[0])){
                String result=Tasks.await(t.translate(src[1]),9,TimeUnit.SECONDS);
                if(!stopped && !cloud.available() && result.matches("(?s).*[가-힣].*")){log.offline(src[1],result);localResult=result;localCount++;read.accept(result);}
            }
        }catch(Exception error){if(!stopped&&!cloud.available())status.accept("오프라인 언어팩을 확인하세요");}
    }
    void stop(){stopped=true;if(phone!=null)phone.close();log.finish();cloud.cancel();receiver.interrupt();packets.clear();local.shutdownNow();}
}
