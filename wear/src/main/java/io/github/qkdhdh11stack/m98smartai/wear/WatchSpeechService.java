package io.github.qkdhdh11stack.m98smartai.wear;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Receives explicit text-to-speech instructions from the paired phone app. */
public final class WatchSpeechService extends WearableListenerService {
    public static final String PATH = "/m98/translate/speak/v1";
    private static final String TAG = "AIWatchSpeech";
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static TextToSpeech tts;
    private static boolean ready;
    private static String pendingText;
    private static Locale pendingLocale;
    private static String lastText;
    private static Locale lastLocale;

    @Override public void onMessageReceived(MessageEvent event) {
        if (!PATH.equals(event.getPath())) return;
        try {
            if (event.getData().length > 9000)
                throw new IllegalArgumentException("번역 문장 크기 제한 초과");
            JSONObject data = new JSONObject(new String(event.getData(), StandardCharsets.UTF_8));
            String text = data.optString("text", "").trim();
            String lang = data.optString("lang", "");
            if (text.isEmpty() || text.length() > 1600)
                throw new IllegalArgumentException("빈 번역 또는 길이 제한");
            Locale locale;
            switch (lang) {
                case "ja": locale = Locale.JAPANESE; break;
                case "en": locale = Locale.ENGLISH; break;
                case "zh": locale = Locale.SIMPLIFIED_CHINESE; break;
                case "vi": locale = new Locale("vi"); break;
                case "th": locale = new Locale("th"); break;
                default: throw new IllegalArgumentException("지원되지 않는 언어");
            }
            lastText = text;
            lastLocale = locale;
            main.post(() -> speak(getApplicationContext(), text, locale));
        } catch (Exception e) {
            Log.w(TAG, "Invalid voice message", e);
        }
    }

    static boolean repeatLast(Context context) {
        if (lastText == null || lastLocale == null) return false;
        speak(context.getApplicationContext(), lastText, lastLocale);
        return true;
    }

    private static synchronized void speak(Context context, String text, Locale locale) {
        pendingText = text;
        pendingLocale = locale;
        if (tts == null) {
            tts = new TextToSpeech(context, result -> {
                ready = result == TextToSpeech.SUCCESS;
                if (!ready) {
                    Log.e(TAG, "Watch TTS init failed");
                    return;
                }
                tts.setAudioAttributes(new AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA).build());
                flushPending();
            });
        } else if (ready) {
            flushPending();
        }
    }

    private static synchronized void flushPending() {
        if (!ready || tts == null || pendingText == null) return;
        int supported = tts.setLanguage(pendingLocale);
        if (supported == TextToSpeech.LANG_NOT_SUPPORTED
                || supported == TextToSpeech.LANG_MISSING_DATA) {
            Log.e(TAG, "Watch voice pack missing: " + pendingLocale);
            pendingText = null;
            return;
        }
        tts.speak(pendingText, TextToSpeech.QUEUE_FLUSH, null,
                "ai-watch-" + System.nanoTime());
        pendingText = null;
    }
}
