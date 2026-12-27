package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.media.AudioAttributes;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.os.Handler;
import android.os.Looper;
import java.util.Locale;

/** Local Android Korean TTS. The actual playback route to M98 depends on phone BT media routing. */
final class SpeechOutput {
    interface Listener { void status(String message); }
    private final Context app;
    private TranslationPlayer routed;
    private TextToSpeech tts;
    private android.speech.tts.Voice fixedKorean;
    private android.speech.tts.Voice installedVoice(Locale language){
        boolean korean="ko".equals(language.getLanguage());
        if(korean&&fixedKorean!=null)return fixedKorean;
        android.speech.tts.Voice best=null;
        int bestScore=Integer.MIN_VALUE;
        for(android.speech.tts.Voice v:tts.getVoices()){
            if(v.isNetworkConnectionRequired()||!v.getLocale().getLanguage().equals(language.getLanguage()))continue;
            if(v.getFeatures()!=null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))continue;
            int score=v.getQuality()+(korean&&"KR".equals(v.getLocale().getCountry())?1000:0);
            if(best==null||score>bestScore||score==bestScore&&v.getName().compareTo(best.getName())<0){
                best=v;bestScore=score;
            }
        }
        if(korean)fixedKorean=best;
        return best;
    }
    private boolean ready;
    private String currentId;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    SpeechOutput(Context context, Listener listener) {
        app=context.getApplicationContext();
        this.listener = listener;
        tts = new TextToSpeech(context.getApplicationContext(), result -> {
            ready = result == TextToSpeech.SUCCESS;
            if (ready && tts != null) {
                int language = tts.setLanguage(Locale.KOREAN);
                if (language == TextToSpeech.LANG_MISSING_DATA ||
                        language == TextToSpeech.LANG_NOT_SUPPORTED) {
                    ready = false;
                    listener.status("한국어 TTS 음성팩이 없습니다.");
                } else {
                    tts.setAudioAttributes(new AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build());
                    tts.setSpeechRate(1.0f);
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(String id) {
                            progress(id, "AI 음성 재생 시작", false);
                        }
                        @Override public void onDone(String id) {
                            progress(id, "AI 음성 재생 완료", true);
                        }
                        @Override public void onError(String id) {
                            progress(id, "TTS 재생 중 오류", true);
                        }
                    });
                    listener.status("휴대폰 한국어 음성 출력 준비됨");
                }
            } else listener.status("Android TTS 엔진 초기화 실패");
        });
    }

    private void progress(String id, String message, boolean ended) {
        main.post(() -> {
            if (id == null || !id.equals(currentId)) return;
            if(routed!=null){
                if(!ended)return; // Synthesis start is not playback start.
                if("AI 음성 재생 완료".equals(message))routed.play();
                else finishRoute(id,message);
                return;
            }
            if (ended) currentId = null;
            listener.status(message);
        });
    }

    boolean isReady() { return ready; }

    void speak(String text) {
        speakInLanguage(text, Locale.KOREAN);
    }

    // TTS is played via Android media audio routing; M98 A2DP must be selected.
    void speakInLanguage(String text, Locale language) { speakInLanguage(text,language,false); }
    void speakInLanguage(String text, Locale language,boolean offline) {
        output(text,language,offline,null);
    }

    void interpret(String text,Locale language,boolean offline,boolean glasses){
        output(text,language,offline,glasses);
    }
    private void finishRoute(String id,String status){
        if(!id.equals(currentId))return;
        stop();
        listener.status(status);
    }
    private void output(String text,Locale language,boolean offline,Boolean glasses) {
        if(routed!=null || (glasses!=null && currentId!=null))stop();
        if (!ready || tts == null) {
            listener.status("TTS 엔진이 준비되지 않았습니다.");
            return;
        }
        if (text == null || text.trim().isEmpty()) return;
        if (language == null) language = Locale.KOREAN;
        int supported = tts.setLanguage(language);
        if (supported == TextToSpeech.LANG_MISSING_DATA ||
                supported == TextToSpeech.LANG_NOT_SUPPORTED) {
            listener.status("선택한 언어의 음성팩을 사용할 수 없어. 휴대폰 TTS 언어를 확인해 줘.");
            return;
        }
        if(offline) {
            try {
                android.speech.tts.Voice selected=installedVoice(language);
                if(selected==null || tts.setVoice(selected)!=TextToSpeech.SUCCESS){
                    listener.status("선택한 언어의 음성팩이 필요해요.");return;
                }
            }catch(RuntimeException e){listener.status("선택한 언어의 음성팩을 확인해 주세요.");return;}
        }
        currentId = "m98-" + System.nanoTime();
        if(glasses!=null){
            String id=currentId;
            routed=new TranslationPlayer(main,()->listener.status("AI 음성 재생 시작"),
                    ()->finishRoute(id,glasses?"안경 음성 출력 실패":"휴대폰 스피커 출력 실패"),
                    ()->finishRoute(id,"AI 음성 재생 완료"));
            routed.synthesize(app,tts,id,text,glasses);
            return;
        }
        int code = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, currentId);
        if (code != TextToSpeech.SUCCESS) {
            currentId = null;
            listener.status("Android TTS 재생 요청 실패");
        }
    }

    boolean hasUtterance() { return currentId != null; }
    void stop() {
        currentId = null;
        if(routed!=null){routed.close();routed=null;}
        if (tts != null) tts.stop();
    }
    void close() {
        stop();
        if (tts != null) { tts.shutdown(); tts = null; }
        ready = false;
    }
}

