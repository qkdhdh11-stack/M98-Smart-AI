package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.media.AudioAttributes;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;

/** Local Android Korean TTS. The actual playback route to M98 depends on phone BT media routing. */
final class SpeechOutput {
    interface Listener { void status(String message); }
    private TextToSpeech tts;
    private boolean ready;
    private final Listener listener;

    SpeechOutput(Context context, Listener listener) {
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
                    tts.setSpeechRate(1.05f);
                    listener.status("휴대폰 한국어 음성 출력 준비됨");
                }
            } else listener.status("Android TTS 엔진 초기화 실패");
        });
    }

    void speak(String text) {
        if (!ready || tts == null) {
            listener.status("TTS 엔진이 준비되지 않았습니다.");
            return;
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "m98-" + System.nanoTime());
    }

    void stop() { if (tts != null) tts.stop(); }
    void close() {
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        ready = false;
    }
}
