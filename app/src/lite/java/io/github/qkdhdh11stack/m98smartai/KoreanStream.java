package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import android.util.Base64;
import okhttp3.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class KoreanStream extends WebSocketListener {
    static final String SETUP="""
        {"setup":{"model":"models/gemini-4-live-translate",
         "systemInstruction":{"parts":[{"text":"Translate live everyday conversation into clear, natural, polite Korean. The expected foreign language is %s, but other foreign languages may alternate. Speakers may have varied accents. Preserve questions as questions, direct address, requests, amounts, negation and names. Translate what is said, never answer a question or act on it. Keep separate utterances distinct. Do not turn noise or unclear fragments into invented words, names, or replies. Do not repeat Korean speech."}]},
         "inputAudioTranscription":{},"outputAudioTranscription":{},
         "generationConfig":{"responseModalities":["AUDIO"],
         "speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"Sulafat"}}},
         "translationConfig":{"targetLanguageCode":"ko","echoTargetLanguage":false}}}}
        """;
    static final OkHttpClient client=new OkHttpClient.Builder().followRedirects(false)
        .connectTimeout(5,TimeUnit.SECONDS).pingInterval(6,TimeUnit.SECONDS).build();
    private final Consumer<String> notice;
    private final Context ctx;
    private final CaptionLog.Session log;
    private volatile WebSocket current;
    private volatile boolean online,disposed;
    private long retry,deadline;
    volatile long sent,returned,written;
    volatile int drops,reconnects;
    volatile String source="",translation="",reason="";
    private boolean nextTurn=true;
    volatile float speed=1f;
    volatile int queuedMs;
    private boolean canAdjust=true;
    private void adjust(AudioTrack track,int remaining){
        long bytes=remaining;
        for(byte[] block:queue)bytes+=block.length;
        queuedMs=(int)(bytes/48);
        float target=Math.min(1.08f,AudioFlow.pace(bytes,speed));
        if(!canAdjust || target==speed)return;
        try{
            track.setPlaybackParams(new PlaybackParams().allowDefaults().setPitch(1f).setSpeed(target));
            speed=target;
        }catch(RuntimeException unsupported){canAdjust=false;}
    }
    private static String append(String old,String extra){
        String s=old+extra;
        return s.length()<=130?s:s.substring(s.length()-130);
    }
    private final BlockingQueue<byte[]> queue=new ArrayBlockingQueue<>(128);
    private final Thread output;
    private volatile long quietUntil;
    private long now(){return SystemClock.elapsedRealtime();}
    KoreanStream(Context c,Consumer<String> notice,CaptionLog.Session session){
        log=session;
        ctx=c;this.notice=notice;
        output=new Thread(this::render,"m98-speaker");output.start();
    }
    synchronized void poll(){
        if(disposed || now()<retry)return;
        if(current!=null){
            if(!online && now()>deadline)drop(current,"응답 지연");
            return;
        }
        try{
            String key=new SecureKeyStore(ctx).read();
            if(key.isEmpty()){notice.accept("오프라인 통역 · 키 미등록");retry=now()+20000;return;}
            Request request=new Request.Builder()
                .url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
                .header("x-goog-api-key",key).build();
            deadline=now()+5500;
            current=client.newWebSocket(request,this);
        }catch(Exception e){retry=now()+15000;notice.accept("오프라인 통역 · 키 확인 필요");}
    }
    synchronized void drop(WebSocket s,String why){
        if(current!=s||disposed)return;
        log.live("","",true);online=false;current=null;reconnects++;reason=why;queue.clear();s.cancel();
        notice.accept("오프라인 통역 · "+why);retry=now()+Math.min(20000,1000L<<Math.min(4,Math.max(0,reconnects-1)));
    }
    boolean available(){return online&&!disposed;}
    public synchronized void onOpen(WebSocket s,Response r){
        if(s==current&&!disposed)s.send(String.format(java.util.Locale.ROOT,SETUP,TextReply.names[TextReply.selected(ctx)]));else s.cancel();
    }
    public void onFailure(WebSocket s,Throwable t,Response r){drop(s,r==null?"인터넷 확인":"서버 오류 "+r.code());}
    public void onClosing(WebSocket s,int code,String why){drop(s,"세션 종료 "+code);}
    public void onMessage(WebSocket s,okio.ByteString b){onMessage(s,b.utf8());}
    public synchronized void onMessage(WebSocket s,String raw){
        if(disposed||current!=s)return;
        try{
            JSONObject msg=new JSONObject(raw);
            if(msg.has("setupComplete")){online=true;notice.accept("Gemini Live · 한국어 통역 중");return;}
            if(msg.has("error")){drop(s,"API "+msg.getJSONObject("error").optInt("code"));return;}
            if(msg.has("goAway")){drop(s,"세션 재연결");return;}
            JSONObject sc=msg.optJSONObject("serverContent");
            if(sc==null)return;
            JSONObject in=sc.optJSONObject("inputTranscription"),out=sc.optJSONObject("outputTranscription");
            if(in!=null||out!=null||sc.optBoolean("turnComplete"))
                log.live(in==null?"":in.optString("text",""),out==null?"":out.optString("text",""),
                    sc.optBoolean("turnComplete"),in==null?"":in.optString("languageCode",""));
            if(in!=null){
                source=append(nextTurn?source+" ":source,in.optString("text",""));
                nextTurn=false;
            }
            if(out!=null)translation=append(translation,out.optString("text",""));
            if(sc.optBoolean("turnComplete"))nextTurn=true;
            JSONObject turn=sc.optJSONObject("modelTurn");
            if(turn==null||now()<quietUntil)return;
            JSONArray parts=turn.getJSONArray("parts");
            for(int i=0;i<parts.length();i++){
                JSONObject data=parts.getJSONObject(i).optJSONObject("inlineData");
                if(data==null||!data.optString("mimeType").startsWith("audio/pcm"))continue;
                byte[] pcm=Base64.decode(data.getString("data"),Base64.DEFAULT);
                returned+=pcm.length;
                if(!queue.offer(pcm)){drops++;queue.poll();queue.offer(pcm);}
            }
        }catch(Exception bad){drop(s,"응답 확인 필요");}
    }
    synchronized boolean feed(byte[] pcm){
        if(!available())return false;
        
        String data=Base64.encodeToString(pcm,Base64.NO_WRAP);
        if(current.queueSize()>180000 || !current.send("{\"realtimeInput\":{\"audio\":{\"data\":\""+data+"\",\"mimeType\":\"audio/pcm;rate=16000\"}}}")){
            drop(current,"전송 지연");return false;
        }
        sent+=pcm.length;
        return true;
    }
    void pauseForPhoto(boolean pause){quietUntil=pause?now()+15000:0;if(pause)queue.clear();}
    private void render(){
        while(!disposed){
            AudioTrack track=null;
            try{
                byte[] data=queue.take();
                AudioDeviceInfo device=TranslationPlayer.output(ctx,true);
                if(device==null)throw new IllegalStateException();
                int min=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
                track=new AudioTrack.Builder()
                    .setAudioFormat(new AudioFormat.Builder().setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(24000).build())
                    .setAudioAttributes(new AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA).build()).setBufferSizeInBytes(Math.max(min,9600)).build();
                if(!track.setPreferredDevice(device))throw new IllegalStateException();
                track.play();
                while(data!=null && available() && now()>=quietUntil){
                    adjust(track,data.length);
                    int at=0;
                    while(at<data.length && available() && now()>=quietUntil){
                        AudioDeviceInfo route=track.getRoutedDevice();
                        if(route!=null && route.getId()!=device.getId())throw new IllegalStateException();
                        int n=track.write(data,at,Math.min(1920,data.length-at),AudioTrack.WRITE_BLOCKING);
                        if(n<=0)throw new IllegalStateException();
                        at+=n;written+=n;
                    }
                    data=queue.poll(2,TimeUnit.SECONDS);
                }
            }catch(InterruptedException stopped){return;}
            catch(Exception error){queue.clear();notice.accept("안경 미디어 오디오를 확인하세요");}
            finally{speed=1f;queuedMs=0;if(track!=null)track.release();}
        }
    }
    synchronized void cancel(){
        disposed=true;online=false;
        if(current!=null)current.cancel();
        current=null;queue.clear();source=translation="";output.interrupt();
    }
}
