package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.concurrent.ExecutorService;

/** One optional original copy after a physical shutter. No scan loop, shutter, AI or delete. */
final class PocketPhotos implements EyevueWifiImporter.Listener {
    private static final String AP = "approved_media_name", OWNER = "approved_media_owner";
    private static final String LAST = "approved_media_last";
    private final Context context;
    private final GlassesBackgroundService host;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final PowerManager.WakeLock cpu;
    private final EyevueWifiImporter importer;
    private final GlassesPhotoLibrary library;
    private final ExecutorService disk;
    private boolean opened, requested, complete, saving, scheduled, acknowledged;
    private boolean allowSetup;
    private String approved, owner;
    private int token;
    private long lastShot;
    private FastCapture shot;

    private static boolean exactName(String name) {
        return name != null && (name.startsWith(OriginalPhoto.M98_PREFIX) || name.startsWith("DH-WIFI"))
                && name.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 32;
    }
    static void confirmed(Context ctx, String owner, String name, String path) {
        if (owner == null || owner.isEmpty() || OriginalPhoto.path(path) == null) return;
        SharedPreferences prefs = PocketMode.prefs(ctx);
        if (!owner.equalsIgnoreCase(prefs.getString(GlassesBackgroundService.KEY_MAC,""))) return;
        if (!exactName(name)) {
            // A successful family search without a readable SSID cannot bind a
            // new file to an older, potentially different access point.
            if (owner.equalsIgnoreCase(prefs.getString(OWNER,"")))
                prefs.edit().remove(AP).remove(OWNER).remove(LAST).apply();
            return;
        }
        prefs.edit().putString(AP,name).putString(OWNER,owner).putString(LAST,path).apply();
    }
    static String trusted(Context ctx) {
        return trusted(ctx,PocketMode.prefs(ctx).getString(GlassesBackgroundService.KEY_MAC,""));
    }
    static String trusted(Context ctx,String device) {
        SharedPreferences p = PocketMode.prefs(ctx);
        String paired = p.getString(GlassesBackgroundService.KEY_MAC,"");
        String name = p.getString(AP,"");
        return !paired.isEmpty() && paired.equalsIgnoreCase(device) && paired.equalsIgnoreCase(p.getString(OWNER,""))
                && exactName(name) && OriginalPhoto.path(p.getString(LAST,null)) != null ? name : "";
    }

    PocketPhotos(GlassesBackgroundService host, GlassesPhotoLibrary lib, ExecutorService executor) {
        this.host = host;
        context = host.getApplicationContext();
        library = lib;
        disk = executor;
        importer = new EyevueWifiImporter(context,this);
        cpu = context.getSystemService(PowerManager.class).newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,"AI안경:photo");
        cpu.setReferenceCounted(false);
    }

    void shutter() {
        long now = SystemClock.elapsedRealtime();
        if (lastShot != 0 && now - lastShot < 400L) return;
        lastShot = now;
        cancel();
        owner = PocketMode.prefs(context).getString(GlassesBackgroundService.KEY_MAC,"");
        approved = trusted(context,owner);
        allowSetup = unlocked();
        int id = ++token;
        shot = new FastCapture(false,false,now);
        shot.shutter(now);
        cpu.acquire(PocketShot.CAPTURE_LIMIT_MS + 1500L);
        timer.postDelayed(() -> {
            if (id == token && !complete && !saving) defer("촬영 완료 신호 없음");
        },PocketShot.CAPTURE_LIMIT_MS);
    }

    private boolean unlocked() {
        return PocketMode.visible() && !context.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()
                && context.getSystemService(PowerManager.class).isInteractive();
    }
    void acknowledge() { if (shot != null && !complete) acknowledged = true; }
    void written() {
        if (shot == null || complete || saving) return;
        complete = true;
        shot.written();
        voiceFinished();
    }
    void voiceFinished() {
        if (shot == null || !complete || saving || scheduled || host.photoMic()) return;
        scheduled = true;
        final int id = token;
        if (cpu.isHeld()) cpu.release();
        cpu.acquire(PocketShot.COPY_LIMIT_MS + 1500L);
        timer.postDelayed(() -> {
            if (id == token && !saving) defer("원본 수신 시간 초과");
        },PocketShot.COPY_LIMIT_MS);
        timer.postDelayed(() -> open(id,false),320L);
    }

    private boolean eligible(int id) {
        if (id != token || saving || shot == null) return false;
        SharedPreferences p = PocketMode.prefs(context);
        if (!host.idleForPhoto() || !p.getBoolean(PocketMode.PHOTO_AUTO,true) || owner.isEmpty()
                || !owner.equalsIgnoreCase(p.getString(GlassesBackgroundService.KEY_MAC,""))) {
            cancel();
            return false;
        }
        if (Build.VERSION.SDK_INT < 29) { defer("Wi-Fi 수신은 Android 10부터 지원"); return false; }
        if (context.checkSelfPermission(Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.NEARBY_WIFI_DEVICES : Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            defer(Build.VERSION.SDK_INT >= 33 ? "주변 기기 권한 필요" : "위치 권한 필요");
            return false;
        }
        android.net.wifi.WifiManager wifi = context.getSystemService(android.net.wifi.WifiManager.class);
        if (wifi == null || !wifi.isWifiEnabled()) { defer("휴대폰 Wi-Fi 꺼짐"); return false; }
        if ((approved.isEmpty() || !approved.equals(trusted(context,owner))) && !(allowSetup && unlocked())) {
            defer("안경 Wi-Fi 등록 필요");
            return false;
        }
        return true;
    }
    private void open(int id,boolean retry) {
        if (opened || !eligible(id)) return;
        opened = host.write(0x39,0x30);
        if (!opened) {
            // Retry only an unqueued BLE write. Never send another shutter or
            // repeat a network request after an Android refusal or timeout.
            if (!retry) timer.postDelayed(() -> open(id,true),650L);
            else defer("안경에 Wi-Fi 시작 요청 실패");
            return;
        }
        host.photoState("3200×2400 원본 확인 중");
        timer.postDelayed(() -> connect(id),1900L);
    }

    void announced(String name) {
        if (!opened || !exactName(name) || shot == null) return;
        if (approved.isEmpty() && requested) return;
        if (approved.isEmpty() && allowSetup && unlocked()) approved = name;
        if (!approved.equals(name)) { defer("안경 Wi-Fi 이름 불일치"); return; }
        final int id = token;
        timer.postDelayed(() -> connect(id),450L);
    }
    private void connect(int id) {
        if (id != token || !opened || requested || shot == null) return;
        if (!eligible(id)) return;
        requested = true;
        String previous = !approved.isEmpty() && approved.equals(trusted(context,owner))
                ? PocketMode.prefs(context).getString(LAST,null) : null;
        importer.begin(approved,previous,shot);
    }
    void bleOriginal(byte[] jpeg) {
        if (shot == null) {
            disk.execute(() -> { try { library.save(jpeg); } catch (Exception ignored) {} });
            return;
        }
        save(jpeg,null,acknowledged);
    }
    @Override public void status(String message) {}
    @Override public void idleLinkLost() {}
    @Override public void original(byte[] jpeg,String path,long elapsed) {
        if (approved.isEmpty()) approved = importer.actualName();
        save(jpeg,path,acknowledged && complete && importer.uniqueSuccessor());
    }
    private void save(byte[] jpeg,String path,boolean matched) {
        if (shot == null || saving || !OriginalPhoto.complete(jpeg)) return;
        final int id = token;
        saving = true;
        releaseLink();
        disk.execute(() -> {
            try {
                library.save(jpeg,true);
                timer.post(() -> {
                    if (id != token) return;
                    if (!owner.equalsIgnoreCase(PocketMode.prefs(context)
                            .getString(GlassesBackgroundService.KEY_MAC,""))) { cancel(); return; }
                    if (path != null) confirmed(context,owner,approved,path);
                    cancel();
                    host.photoState(matched ? "원본 저장 완료 · 3200×2400" : "원본 저장 완료 · 촬영 일치 미확인");
                    host.photoResult(jpeg,matched);
                });
            } catch (Exception error) {
                timer.post(() -> { if (id == token) defer(error instanceof IllegalStateException &&
                        error.getMessage() != null && error.getMessage().startsWith("이미 받은") ?
                        "이미 받은 원본" : "원본 저장 실패"); });
            }
        });
    }
    @Override public void failed(String message) {
        String m = message == null ? "" : message;
        if (m.contains("[W1-S]")) defer("등록한 안경 Wi-Fi 연결 실패");
        else if (m.contains("[W1-P]")) defer("안경 Wi-Fi 검색 중 연결 실패");
        else if (m.contains("[W2]")) defer("수신 중 Wi-Fi 끊김");
        else if (m.contains("[W3]")) defer("새 원본을 찾지 못함");
        else if (m.contains("[W4]")) defer("원본 수신 시간 초과");
        else if (m.contains("권한")) defer("Wi-Fi 권한 확인 필요");
        else if (m.contains("3200×2400")) defer("원본 해상도 불일치");
        else defer("원본 수신 실패");
    }
    private void defer(String reason) {
        if (shot == null) return;
        cancel();
        host.photoState(reason);
        host.photoResult(null,false);
    }
    private void releaseLink() {
        importer.cancel();
        if (opened) host.endPhotoNetwork();
        opened = false;
    }
    void cancel() {
        ++token;
        timer.removeCallbacksAndMessages(null);
        if (shot != null) shot.stop();
        shot = null;
        releaseLink();
        requested = complete = saving = scheduled = acknowledged = false;
        if (cpu.isHeld()) cpu.release();
    }
}
