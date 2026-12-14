package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;

/** Explicit single foreground window. Never switch to a cloud recognizer. */
final class VoiceTrigger {
    interface Listener {
        void detected(String command);
        void ended(String message);
    }
    private static final String UNAVAILABLE = "휴대폰에서 한국어 기기 내 인식을 사용할 수 없어. 안경 호출이나 대화 시작을 사용해 줘.";
    private final Handler timer = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private long deadline;
    private int serial;
    private Listener listener;

    boolean armed() { return listener != null; }

    void start(Context context, Listener result) {
        cancel();
        listener = result;
        deadline = SystemClock.elapsedRealtime() + 20000L;
        timer.postDelayed(() -> finish("호출 대기가 끝났어."), 20000L);
        try {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                finish(UNAVAILABLE);
                return;
            }
            listen(context);
        } catch (RuntimeException unavailable) { finish(UNAVAILABLE); }
    }

    private void listen(Context context) {
        if (!armed()) return;
        if (SystemClock.elapsedRealtime() >= deadline) { finish("호출 대기가 끝났어."); return; }
        final int turn = ++serial;
        try {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
            recognizer.setRecognitionListener(new RecognitionListener() {
                private boolean current() { return armed() && turn == serial; }
                private void retry() {
                    if (!current()) return;
                    release();
                    timer.postDelayed(() -> listen(context), 350L);
                }
                @Override public void onResults(Bundle bundle) {
                    if (!current()) return;
                    if (SystemClock.elapsedRealtime() >= deadline) { finish("호출 대기가 끝났어."); return; }
                    ArrayList<String> results = bundle == null ? null :
                            bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (results != null && !results.isEmpty()) {
                        WakePhrase.Result wake = WakePhrase.parse(results.get(0));
                        if (wake.invoked) {
                            Listener callback = listener;
                            cancel();
                            callback.detected(wake.command);
                            return;
                        }
                    }
                    retry();
                }
                @Override public void onError(int code) {
                    if (!current()) return;
                    if (code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || code == SpeechRecognizer.ERROR_NO_MATCH)
                        retry();
                    else finish(UNAVAILABLE + " (" + code + ")");
                }
                @Override public void onReadyForSpeech(Bundle params) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rms) {}
                @Override public void onBufferReceived(byte[] bytes) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int event, Bundle params) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR");
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            recognizer.startListening(intent);
        } catch (RuntimeException problem) { finish(UNAVAILABLE); }
    }

    private void finish(String message) {
        Listener callback = listener;
        cancel();
        if (callback != null) callback.ended(message);
    }

    void cancel() {
        listener = null;
        timer.removeCallbacksAndMessages(null);
        release();
    }

    private void release() {
        ++serial;
        SpeechRecognizer old = recognizer;
        recognizer = null;
        if (old != null) {
            try { old.cancel(); } catch (RuntimeException ignored) {}
            try { old.destroy(); } catch (RuntimeException ignored) {}
        }
    }
}
