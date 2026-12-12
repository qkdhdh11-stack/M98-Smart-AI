package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;

/**
 * On-device Korean speech recognition using prerecorded glasses PCM.
 * Device recognition providers may not implement EXTRA_AUDIO_SOURCE.
 * Must be called on main thread. No paid API and no network fallbacks.
 */
final class LocalSpeechTranscriber {
    interface Listener {
        void message(String text);
        void recognized(String text);
        void finished();
    }
    private final Context context;
    private final Listener listener;
    private SpeechRecognizer recognizer;
    private ParcelFileDescriptor inputSide;
    private ParcelFileDescriptor outputSide;
    private boolean busy;
    private int session = 0;
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final long STT_MAX_MS = 18000L;

    LocalSpeechTranscriber(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    boolean isBusy() { return busy; }

    void start(byte[] pcm, int sampleRate, int channelCount) {
        start(pcm, sampleRate, channelCount, false);
    }

    // The system-engine path is used ONLY after the user explicitly taps its test button.
    // Some default recognizers may process speech online even with PREFER_OFFLINE.
    void start(byte[] pcm, int sampleRate, int channelCount, boolean useSystemEngine) {
        if (busy) {
            listener.message("이미 음성 인식 중");
            return;
        }
        if (Build.VERSION.SDK_INT < 33) {
            listener.message("녹음된 음성 전달 기능은 Android 13 이상 필요");
            listener.finished();
            return;
        }
        if (!useSystemEngine && !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            listener.message("휴대폰에 온디바이스 음성인식 엔진이 없음. 자동으로 온라인 전환하지 않음.");
            listener.finished();
            return;
        }
        if (useSystemEngine && !SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.message("기본 음성인식 엔진을 사용할 수 없음");
            listener.finished();
            return;
        }
        if (pcm == null || pcm.length == 0 || sampleRate <= 0 || channelCount != 1) {
            listener.message("지원되는 PCM 음성 없음");
            listener.finished();
            return;
        }

        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            inputSide = pipe[0];
            outputSide = pipe[1];
            recognizer = useSystemEngine
                    ? SpeechRecognizer.createSpeechRecognizer(context)
                    : SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
            listener.message(useSystemEngine
                    ? "기본 음성인식 엔진 테스트 (인터넷 처리 가능 · 사용자가 직접 실행)"
                    : "오프라인 전용 음성인식 엔진 테스트");
            busy = true;
            final int currentSession = ++session;
            main.postDelayed(() -> {
                if (busy && session == currentSession) {
                    listener.message("음성인식 시간 제한 · 장치의 오프라인 엔진 확인 필요");
                    stop();
                }
            }, STT_MAX_MS);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    listener.message("안경 음성 → 한국어 변환 시작 (" +
                            (useSystemEngine ? "기본 엔진" : "오프라인 엔진") + ")");
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rms) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onError(int error) {
                    String detail = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                            ? "한국어를 이 인식 엔진에서 지원하지 않음"
                            : error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                            ? "한국어 인식 모델을 사용할 수 없음"
                            : error == SpeechRecognizer.ERROR_CLIENT
                            ? "음성 입력 경로 또는 엔진 호환성 문제"
                            : "인식 엔진 또는 녹음 PCM 입력 호환성 확인 필요";
                    listener.message("음성인식 오류 " + error + " · " + detail
                            + (useSystemEngine ? " (기본 엔진)" : " (온디바이스 엔진)"));
                    stop();
                }
                @Override public void onResults(Bundle results) {
                    ArrayList<String> items = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (items == null || items.isEmpty())
                        listener.message("인식된 단어가 없음");
                    else {
                        listener.message("인식 결과: " + items.get(0));
                        listener.recognized(items.get(0));
                    }
                    stop();
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.KOREAN.toLanguageTag());
            intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, inputSide);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, sampleRate);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, channelCount);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,
                    AudioFormat.ENCODING_PCM_16BIT);
            recognizer.startListening(intent);

            // Write decoded audio at real time; some recognizers expect a live source.
            ParcelFileDescriptor sink = outputSide;
            outputSide = null;
            new Thread(() -> {
                try (FileOutputStream stream = new FileOutputStream(sink.getFileDescriptor())) {
                    int bytesPerSecond = sampleRate * channelCount * 2;
                    int bytesPerChunk = Math.max(640, bytesPerSecond / 10);
                    for (int at = 0; at < pcm.length; at += bytesPerChunk) {
                        int n = Math.min(bytesPerChunk, pcm.length - at);
                        stream.write(pcm, at, n);
                        Thread.sleep(Math.max(1, (long)n * 1000L / bytesPerSecond));
                    }
                    stream.flush();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IOException ignored) {
                    // The recognizer may close the reader early.
                } finally {
                    try { sink.close(); } catch (IOException ignored) {}
                }
            }, "m98-local-stt-feed").start();
            listener.message("인식기 입력: 안경에서 녹음한 PCM 사용 요청 (장치 지원 여부 시험 중)");
        } catch (Exception e) {
            listener.message("음성인식 시작 실패: " + e.getClass().getSimpleName()
                    + " / " + e.getMessage());
            stop();
        }
    }

    void stop() {
        session++;
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        if (inputSide != null) {
            try { inputSide.close(); } catch (IOException ignored) {}
            inputSide = null;
        }
        if (outputSide != null) {
            try { outputSide.close(); } catch (IOException ignored) {}
            outputSide = null;
        }
        busy = false;
        listener.finished();
    }
}
