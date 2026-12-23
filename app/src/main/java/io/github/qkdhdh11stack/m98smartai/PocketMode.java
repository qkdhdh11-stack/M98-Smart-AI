package io.github.qkdhdh11stack.m98smartai;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.lang.ref.WeakReference;

/** Main-thread bridge between the connection service and the visible phone UI. */
final class PocketMode {
    static final String ENABLED = "pocket_controls_enabled";
    static final String DEVICE = "pocket_device";
    static final String PHOTO_AUTO = "pocket_wifi_copy";
    static final String WATCH_LANG = "pocket_watch_lang";
    static final String READY = "안경 버튼 대기 중";
    static final String OFF = "주머니 모드 꺼짐";
    static final int IDLE = 0, HEARING = 1, THINKING = 2, SPEAKING = 3, PHOTO = 4;
    interface Screen { void render(String state, int phase, String question, String answer); }
    private static WeakReference<Screen> view = new WeakReference<>(null);
    private static PocketSession current;
    private static String state = "안경 연결 대기 중";
    private PocketMode() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(GlassesBackgroundService.PREFS, Context.MODE_PRIVATE);
    }
    private static final String TAP_DEVICE = "interpret_tap_glasses";
    static boolean tapEnabled(Context context) {
        SharedPreferences p = prefs(context);
        String mac = p.getString(GlassesBackgroundService.KEY_MAC,"");
        return !mac.isEmpty() && mac.equalsIgnoreCase(p.getString(TAP_DEVICE,""));
    }
    static void setTapEnabled(Context context, boolean enable) {
        SharedPreferences p = prefs(context);
        String mac = p.getString(GlassesBackgroundService.KEY_MAC,"");
        if (enable && !mac.isEmpty()) p.edit().putString(TAP_DEVICE,mac).apply();
        else p.edit().remove(TAP_DEVICE).apply();
    }

    static boolean enabled(Context context) {
        SharedPreferences p = prefs(context);
        String mac = p.getString(GlassesBackgroundService.KEY_MAC,"");
        return !mac.isEmpty() && mac.equalsIgnoreCase(p.getString(DEVICE,"")) &&
                p.getBoolean(GlassesBackgroundService.KEY_KEEP,true) && p.getBoolean(ENABLED,false);
    }
    static void configure(Context context, boolean enable) {
        SharedPreferences p = prefs(context);
        SharedPreferences.Editor update = p.edit().putBoolean(ENABLED,enable);
        if (enable) update.putString(DEVICE,p.getString(GlassesBackgroundService.KEY_MAC,""))
                .putBoolean(GlassesBackgroundService.KEY_KEEP,true);
        else update.remove(DEVICE);
        update.apply();
        if (!enable && current != null) current.stop();
        state = enable ? "안경 연결 대기 중" : OFF;
        render();
    }
    static boolean ensure(Activity owner) {
        if (!enabled(owner)) return false;
        try {
            owner.startForegroundService(new Intent(owner,GlassesBackgroundService.class)
                    .putExtra(LocationControls.VISIBLE,true)
                    .putExtra(GlassesBackgroundService.EXTRA_MAC,
                            prefs(owner).getString(GlassesBackgroundService.KEY_MAC,"")));
            return true;
        } catch (RuntimeException unavailable) {
            state = "연결을 다시 켜 줘.";
            render();
            return false;
        }
    }
    static void attach(Screen screen) { view = new WeakReference<>(screen); render(); }
    static void detach(Screen screen) { if (view.get() == screen) view.clear(); }
    static void changed(PocketSession session, String label) {
        current = session;
        state = label;
        render();
    }
    static void render() {
        Screen screen = view.get();
        if (screen == null) return;
        PocketSession s = current;
        screen.render(state, s == null ? IDLE : s.phase,
                s == null ? "" : s.question, s == null ? "" : s.answer);
    }
    static boolean visible() { return view.get() != null; }
    static boolean available() { return current != null && current.mediaReady(); }
    static boolean waitingForAudio() { return current != null && !current.mediaReady(); }
    // One last capture per purpose, independent of the service session. Only
    // store the endpoint summary, never a recording, transcript or API error.
    private static String captureKey(boolean touch){
        return touch?"last_touch_capture":"last_question_capture";
    }
    static String rememberCapture(Context c,boolean touch,String summary){
        SharedPreferences p=prefs(c);
        String device=p.getString(GlassesBackgroundService.KEY_MAC,"");
        if(device.isEmpty())return summary;
        String key=captureKey(touch);
        String stamp=new java.text.SimpleDateFormat("MM.dd HH:mm:ss",java.util.Locale.KOREA)
                .format(new java.util.Date());
        String note=stamp+"\n"+summary;
        p.edit().putString(key+"_device",device).putString(key,note).apply();
        return note;
    }
    static String appendTouchTiming(Context c,String note,String detail){
        if(note.isEmpty() || detail.isEmpty())return note;
        SharedPreferences p=prefs(c);
        String key=captureKey(true);
        String device=p.getString(GlassesBackgroundService.KEY_MAC,"");
        if(device.isEmpty() || !device.equalsIgnoreCase(p.getString(key+"_device",""))
                || !note.equals(p.getString(key,"")))return note;
        String updated=note+"\n"+detail;
        p.edit().putString(key,updated).apply();
        return updated;
    }
    static String captureNote(Context c,boolean touch){
        SharedPreferences p=prefs(c);
        String key=captureKey(touch);
        String device=p.getString(GlassesBackgroundService.KEY_MAC,"");
        if(device.isEmpty() || !device.equalsIgnoreCase(p.getString(key+"_device","")))return "";
        String note=p.getString(key,"");
        if(!note.isEmpty() && current!=null && current.captureNote.startsWith(note+"\n"))
            return current.captureNote;
        return note;
    }
    static String replyTiming() { return current==null ? "" : current.timing.summary(); }
    static String replySignals() { return current==null ? "" : current.signals.summary(); }
    static String photoNote() { return current == null ? "" : current.photoNote(); }
    static boolean photoNeedsReview() { return current != null && current.photoNeedsReview(); }
    static void talk() {
        if (current != null) current.phoneButton();
        else render();
    }
    static void interrupt() {
        if (current != null) current.interrupt();
    }
}
