package io.github.qkdhdh11stack.m98smartai.wear;

import android.content.Context;
import android.content.SharedPreferences;
import io.github.qkdhdh11stack.m98smartai.WatchLanguages;
import android.content.Intent;
import android.util.Log;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.WearableListenerService;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/** Receives translated text; speech starts only after a watch button press. */
public final class WatchSpeechService extends WearableListenerService {
    public static final String PATH = "/m98/translate/speak/v1";
    public static final String ACTION_TRANSLATION_UPDATED = "io.github.qkdhdh11stack.m98smartai.wear.TRANSLATION_UPDATED";
    public static final String PREFS = "watch_translations";
    public static final String KEY_TEXT = "last_text";
    public static final String KEY_LANG = "last_language";
    static final String KEY_ID = "translation_id";
    public static final String KEY_VIBRATE = "vibrate_on_receive";
    private static final String TAG = "AIWatchSpeech";

    private static final String RECEIVED = "translation_received", ELAPSED = "translation_elapsed";
    private static final android.os.Handler TIMER = new android.os.Handler(android.os.Looper.getMainLooper());
    private static Runnable cleanup;

    static long remaining(Map<String,?> snapshot) {
        Object wall=snapshot.get(RECEIVED), elapsed=snapshot.get(ELAPSED);
        if (!(wall instanceof Long) || !(elapsed instanceof Long)) return 0;
        return WatchTileCard.remaining((Long)wall,(Long)elapsed,System.currentTimeMillis(),
                android.os.SystemClock.elapsedRealtime());
    }

    // Expiry is absolute. A swipe, app restart or speech tap cannot renew it.
    static synchronized Map<String,?> latest(Context context) {
        SharedPreferences data=context.getSharedPreferences(PREFS,MODE_PRIVATE);
        Map<String,?> snapshot=data.getAll();
        if (snapshot.containsKey(KEY_TEXT)) {
            long left=remaining(snapshot);
            if (left==0 || !snapshot.containsKey(KEY_ID)) {
                erase(data);
                return data.getAll();
            }
            if (cleanup==null) schedule(context,(String)snapshot.get(KEY_ID),left);
        }
        return snapshot;
    }

    private static void erase(SharedPreferences data) {
        if (cleanup!=null) TIMER.removeCallbacks(cleanup);
        cleanup=null;
        data.edit().remove(KEY_TEXT).remove(KEY_LANG).remove(KEY_ID)
                .remove(RECEIVED).remove(ELAPSED).apply();
    }

    private static void schedule(Context context,String id,long delay) {
        Context app=context.getApplicationContext();
        if (cleanup!=null) TIMER.removeCallbacks(cleanup);
        cleanup=()->expire(app,id);
        TIMER.postDelayed(cleanup,delay);
    }
    private static synchronized void expire(Context context,String id) {
        SharedPreferences data=context.getSharedPreferences(PREFS,MODE_PRIVATE);
        if (!id.equals(data.getString(KEY_ID,null))) return;
        long left=remaining(data.getAll());
        if (left>0) { schedule(context,id,left); return; }
        erase(data);
        WatchArrival.clear(context);
        AiTranslationTileService.refresh(context);
    }
    private static synchronized void save(Context context, String text, String lang) {
        String id=UUID.randomUUID().toString();
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_TEXT, text).putString(KEY_LANG, lang).putString(KEY_ID,id)
                .putLong(RECEIVED,System.currentTimeMillis())
                .putLong(ELAPSED,android.os.SystemClock.elapsedRealtime()).apply();
        schedule(context,id,WatchTileCard.DISPLAY_MS);
    }

    /** New languages use a receipt. The battery request and five original languages are unchanged. */
    @Override public com.google.android.gms.tasks.Task<byte[]> onRequest(
            String nodeId, String path, byte[] request) {
        if(WatchLanguages.EXTENDED_PATH.equals(path))
            return com.google.android.gms.tasks.Tasks.forResult(new byte[]{(byte)(receive(request)?1:0)});
        if (!"/m98/battery/v1".equals(path) || request == null || request.length != 1 || request[0] != 1)
            return null;
        int percent = -1;
        boolean charging = false;
        Intent state = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (state != null) {
            int level = state.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int scale = state.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1);
            if (scale > 0 && level >= 0 && level <= scale)
                percent = Math.round(100f * level / scale);
            charging = state.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
                    == android.os.BatteryManager.BATTERY_STATUS_CHARGING;
        }
        if (percent < 0) {
            android.os.BatteryManager battery = getSystemService(android.os.BatteryManager.class);
            if (battery != null) {
                int value = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (value >= 0 && value <= 100) percent = value;
                charging = battery.isCharging();
            }
        }
        return com.google.android.gms.tasks.Tasks.forResult(
                new byte[]{(byte)percent, (byte)(charging ? 1 : 0)});
    }

    @Override public void onMessageReceived(MessageEvent event) {
        if(WatchRoute.PATH.equals(event.getPath())){
            boolean walking = WatchRoute.current() != null;
            if(WatchRoute.accept(event.getData())) {
                sendBroadcast(new Intent(WatchRoute.UPDATED).setPackage(getPackageName()));
                // Route progress changes every few seconds. The tile only needs the button.
                if (walking != (WatchRoute.current() != null)) AiTranslationTileService.refresh(this);
            }
            return;
        }
        if(PATH.equals(event.getPath()))receive(event.getData());
    }
    private boolean receive(byte[] payload) {
        if(payload==null)return false;
        try {
            if (payload.length > 9000)
                throw new IllegalArgumentException("번역 문장 크기 제한 초과");
            JSONObject data = new JSONObject(new String(payload, StandardCharsets.UTF_8));
            String text = data.optString("text", "").trim();
            String lang = data.optString("lang", "");
            if (text.isEmpty() || text.length() > 1600)
                throw new IllegalArgumentException("빈 번역 또는 길이 제한");
            if (WatchLayout.locale(lang)==null) throw new IllegalArgumentException("지원되지 않는 언어");
            save(this, text, lang);
            TileVoice.translated();
            Intent update = new Intent(ACTION_TRANSLATION_UPDATED);
            update.setPackage(getPackageName());
            sendBroadcast(update);
            AiTranslationTileService.refresh(this);
            WatchArrival.received(this);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Invalid translation message");
            return false;
        }
    }
}
