package io.github.qkdhdh11stack.m98smartai.wear;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Toast;
import java.util.Locale;
import java.util.Map;

/** One bounded, user-initiated utterance independent of any activity or tile service instance.
 * All state transitions run on the main looper. No microphone or audio on tile refresh. */
final class TileVoice {
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static TileVoice active;
    private final Context app;
    private final String id;
    private final Runnable timeout = () -> finish("음성 재생 시간이 지났어요.");
    private TextToSpeech engine;

    private TileVoice(Context context, String id) {
        this.app = context.getApplicationContext();
        this.id = id;
    }
    static boolean playing(String id) {
        return active != null && active.id.equals(id);
    }
    static void stop() {
        if (active != null) active.finish(null);
    }
    static void translated() {
        UI.post(() -> {
            if (active != null && !active.current()) active.finish(null);
        });
    }
    private boolean current() {
        return id.equals(app.getSharedPreferences(WatchSpeechService.PREFS,Context.MODE_PRIVATE)
                .getString(WatchSpeechService.KEY_ID,null));
    }
    static void start(Context context, String id) {
        if (id == null || id.isEmpty() || playing(id)) return;
        stop();
        TileVoice job = new TileVoice(context,id);
        if (!job.current()) return;
        active = job;
        UI.postDelayed(job.timeout,10000L);
        try {
            job.engine = new TextToSpeech(job.app, status -> UI.post(() -> job.startReading(status)));
        } catch (RuntimeException unavailable) {
            job.finish("워치 음성 설정을 확인해 주세요.");
        }
    }
    private void startReading(int status) {
        if (active != this) return;
        if (status != TextToSpeech.SUCCESS || engine == null) {
            finish("워치 음성 설정을 확인해 주세요."); return;
        }
        try {
            Map<String,?> latest = WatchSpeechService.latest(app);
            if (!id.equals(latest.get(WatchSpeechService.KEY_ID))) { finish(null); return; }
            String text = (String)latest.get(WatchSpeechService.KEY_TEXT);
            Locale locale = WatchLayout.locale((String)latest.get(WatchSpeechService.KEY_LANG));
            if (text == null || text.isEmpty() || locale == null) { finish(null); return; }
            AudioManager audio = app.getSystemService(AudioManager.class);
            if (audio == null || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                finish("워치 미디어 음량을 올려 주세요."); return;
            }
            engine.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            if (engine.setLanguage(locale) < 0) { finish("워치 음성팩을 확인해 주세요."); return; }
            engine.setSpeechRate(.95f);
            engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String ignored) {}
                @Override public void onDone(String ignored) { UI.post(() -> finish(null)); }
                @Override public void onStop(String ignored, boolean interrupted) { UI.post(() -> finish(null)); }
                @Override public void onError(String ignored) { UI.post(() -> finish("음성을 재생하지 못했어요.")); }
            });
            UI.removeCallbacks(timeout);
            UI.postDelayed(timeout,Math.min(300000L,20000L + 200L*text.length()));
            if (!current()) { finish(null); return; }
            if (engine.speak(text,TextToSpeech.QUEUE_FLUSH,null,id) != TextToSpeech.SUCCESS)
                finish("음성을 재생하지 못했어요.");
        } catch (RuntimeException unavailable) { finish("워치 음성 설정을 확인해 주세요."); }
    }
    private void finish(String warning) {
        if (active != this) return;
        active = null;
        UI.removeCallbacks(timeout);
        if (engine != null) {
            try { engine.stop(); } catch (RuntimeException ignored) {}
            try { engine.shutdown(); } catch (RuntimeException ignored) {}
            engine = null;
        }
        AiTranslationTileService.refresh(app);
        if (warning != null) Toast.makeText(app,warning,Toast.LENGTH_SHORT).show();
    }
}
