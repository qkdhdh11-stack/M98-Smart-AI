package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.media.*;
import android.os.*;
import java.util.*;
import java.util.function.*;

/** Standalone, in-memory check. No interpreter, network, disk, or handset mic. */
final class MicCheck {
    private final Context app;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable stopInput;
    private final Consumer<String> finished,progress;
    private final List<byte[]> frames=new ArrayList<>(250);
    private volatile boolean closed;
    private boolean recording=true;
    private Thread worker;
    private int bad;
    MicCheck(Context app,Runnable stop,Consumer<String> progress,Consumer<String> finish){
        this.app=app;stopInput=stop;this.progress=progress;finished=finish;
    }
    void begin(){
        progress.accept("안경 마이크 준비 중…");
        ui.postDelayed(()->{
            if(recording&&frames.isEmpty())end("음성 신호 없음 · 안경 연결을 확인하세요");
        },3000);
    }
    void offer(byte[] packet){
        if(closed||!recording)return;
        if(!OpusFrameBuffer.isAudioPacket(packet)){bad++;return;}
        frames.add(Arrays.copyOfRange(packet,5,45));
        int count=frames.size();
        if(count==1){
            ui.removeCallbacksAndMessages(null);
            ui.postDelayed(this::playOnce,5000);
        }
        if(count==1)progress.accept("처음 1초는 조용히 있어 주세요.");
        else if((count-1)%50==0)progress.accept("지금 말하세요  ·  "+(5-(count-1)/50)+"초");
        if(count>=250)playOnce();
    }
    private void stop(){
        if(recording){recording=false;stopInput.run();}
    }
    private static void erase(List<byte[]> list){
        for(byte[] b:list)Arrays.fill(b,(byte)0);
        list.clear();
    }
    private void playOnce(){
        if(closed||!recording)return;
        ui.removeCallbacksAndMessages(null);stop();
        if(frames.size()<100){end("음성이 너무 짧아요 · 안경 수신 "+frames.size()+"개");return;}
        progress.accept("마이크 꺼짐 · 재생 준비 중…");
        List<byte[]> clip=new ArrayList<>(frames);frames.clear();
        ui.postDelayed(()->end("테스트 시간 초과 · 안경 연결을 확인하세요"),24000);
        worker=new Thread(()->{
            OpusPcmDecoder.Result raw=null,play=null;
            byte[] filtered=null;
            String result="안경 음성 해독 실패";
            try{
                if(closed)return;
                raw=OpusPcmDecoder.decode(clip);
                if(closed)return;
                int peak=0;
                for(int i=0;i+1<raw.pcm.length;i+=2)
                    peak=Math.max(peak,Math.abs((int)(short)((raw.pcm[i]&255)|(raw.pcm[i+1]<<8))));
                String info=String.format(Locale.KOREA,"수신 %.1f초 · 최대 입력 %.2f%% · 오류 %d",
                    clip.size()/50f,peak*100f/32768,bad);
                if(peak==0)result="무음만 들어왔어요\n"+info;
                else{
                    // One constant gain for the whole clip keeps onset and pauses intact.
                    play=OpusPcmDecoder.withPlaybackGain(raw,Math.min(32f,12000f/peak));
                    result="잡음 감소 처리 실패";
                    filtered=HissFilter.reduce(play.pcm,play.sampleRate,play.channelCount);
                    result="안경 출력 확인 필요\n"+info;
                    listen(play,filtered);
                    result="재생 완료 · 잡음과 첫 단어를 비교해 주세요.\n"+info;
                }
            }catch(Exception ignored){}
            finally{
                erase(clip);
                if(filtered!=null)Arrays.fill(filtered,(byte)0);
                if(raw!=null)Arrays.fill(raw.pcm,(byte)0);
                if(play!=null)Arrays.fill(play.pcm,(byte)0);
                String message=result;
                if(!closed)ui.post(()->end(message));
            }
        },"m98-local-check");worker.start();
    }
    private void listen(OpusPcmDecoder.Result clip,byte[] filtered)throws Exception{
        int hz=clip.sampleRate,ch=clip.channelCount;
        if(closed||hz<8000||hz>48000||(ch!=1&&ch!=2))throw new IllegalStateException();
        AudioDeviceInfo output=TranslationPlayer.output(app,true);
        if(output==null)throw new IllegalStateException();
        int mask=ch==1?AudioFormat.CHANNEL_OUT_MONO:AudioFormat.CHANNEL_OUT_STEREO;
        int min=AudioTrack.getMinBufferSize(hz,mask,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException();
        AudioTrack t=new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(new AudioFormat.Builder().setSampleRate(hz).setChannelMask(mask)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(min,hz*ch/4)).build();
        try{
            if(!t.setPreferredDevice(output)||closed)throw new IllegalStateException();
            t.setVolume(0f);t.play();
            // Warm the Bluetooth route with silence so playback does not swallow the first word.
            byte[] silence=new byte[(hz/50)*ch*2];
            long deadline=SystemClock.elapsedRealtime()+1700;
            int written=0;
            while(!closed&&SystemClock.elapsedRealtime()<deadline){
                int n=t.write(silence,0,silence.length,AudioTrack.WRITE_NON_BLOCKING);
                if(n<0)throw new IllegalStateException();
                written+=n;
                AudioDeviceInfo d=t.getRoutedDevice();
                if(d!=null&&d.getId()==output.getId()&&written>=hz*ch)break;
                Thread.sleep(8);
            }
            if(closed||written<hz*ch)throw new IllegalStateException();
            requireRoute(t,output);
            t.setVolume(.7f);
            // Keep one route and one volume through both clips and the digital zero reference.
            byte[][] parts={clip.pcm,new byte[hz*ch*4],filtered};
            String[] labels={"① 원음","2초 무음 · 쉬익 소리가 들리나요?","② 잡음 감소"};
            for(int i=0;i<parts.length;i++){
                final String label=labels[i];
                int queued=Math.max(0,written/(2*ch)-t.getPlaybackHeadPosition());
                ui.postDelayed(()->{if(!closed)progress.accept(label);},queued*1000/hz);
                byte[] part=parts[i];
                for(int off=0;off<part.length;){
                    requireRoute(t,output);
                    int n=t.write(part,off,Math.min(silence.length,part.length-off),AudioTrack.WRITE_NON_BLOCKING);
                    if(n<0)throw new IllegalStateException();
                    if(n==0)Thread.sleep(8);
                    off+=n;written+=n;
                }
            }
            while(t.getPlaybackHeadPosition()<written/(2*ch)){requireRoute(t,output);Thread.sleep(15);}
            Thread.sleep(200);
        }finally{
            try{t.setVolume(0);t.pause();t.flush();}catch(RuntimeException ignored){}
            t.release();
        }
    }
    private void requireRoute(AudioTrack t,AudioDeviceInfo expected){
        AudioDeviceInfo d=t.getRoutedDevice();
        if(closed||d==null||d.getId()!=expected.getId())throw new IllegalStateException();
    }
    void end(String message){
        if(closed)return;
        closed=true;ui.removeCallbacksAndMessages(null);stop();erase(frames);
        if(worker!=null)worker.interrupt();
        finished.accept(message);
    }
}
