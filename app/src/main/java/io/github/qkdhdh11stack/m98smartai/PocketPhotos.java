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
    private String approved;
    private int token;
    private long lastShot;
    private FastCapture shot;

    static void confirmed(Context ctx, String owner, String name, String path) {
        if (owner == null || owner.isEmpty() || OriginalPhoto.path(path) == null) return;
        SharedPreferences prefs = PocketMode.prefs(ctx);
        if ((name == null || name.isEmpty()) && owner.equalsIgnoreCase(prefs.getString(OWNER,""))) name = prefs.getString(AP,"");
        if (name == null || !(name.startsWith(OriginalPhoto.M98_PREFIX) || name.startsWith("DH-WIFI"))) return;
        prefs.edit().putString(AP,name).putString(OWNER,owner).putString(LAST,path).apply();
    }
    static String trusted(Context ctx) {
        SharedPreferences p = PocketMode.prefs(ctx);
        String paired = p.getString(GlassesBackgroundService.KEY_MAC,"");
        return !paired.isEmpty() && paired.equalsIgnoreCase(p.getString(OWNER,"")) ? p.getString(AP,"") : "";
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
        approved = trusted(context);
        allowSetup = unlocked();
        int id = ++token;
        shot = new FastCapture(false,false,now);
        shot.shutter(now);
        cpu.acquire(11000L);
        timer.postDelayed(() -> {
            if (id == token && !complete) failed("안경에서 원본을 확인해 줘.");
        },9500L);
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
        cpu.acquire(18000L);
        timer.postDelayed(() -> {
            if (id == token) failed("원본 연결 대기 종료");
        },16500L);
        timer.postDelayed(() -> {
            if (id != token || saving) return;
            if (!host.idleForPhoto()) { cancel(); return; }
            if (!PocketMode.prefs(context).getBoolean(PocketMode.PHOTO_AUTO,true) ||
                    Build.VERSION.SDK_INT < 29 || (approved.isEmpty() && !(allowSetup && unlocked())) ||
                    context.checkSelfPermission(Build.VERSION.SDK_INT >= 33
                      ? Manifest.permission.NEARBY_WIFI_DEVICES : Manifest.permission.ACCESS_FINE_LOCATION)
                      != PackageManager.PERMISSION_GRANTED) { failed("원본 수동 수신 필요"); return; }
            opened = host.write(0x39,0x30);
            if (!opened) { failed("원본 연결 대기 종료"); return; }
            host.photoState("3200×2400 원본 확인 중");
            timer.postDelayed(() -> connect(id),1900L);
        },320L);
    }

    void announced(String name) {
        if (!opened || name == null || shot == null) return;
        if (approved.isEmpty() && allowSetup && unlocked() &&
                (name.startsWith(OriginalPhoto.M98_PREFIX) || name.startsWith("DH-WIFI"))) approved = name;
        if (!approved.equals(name)) { failed("안경 Wi-Fi를 다시 확인해 줘."); return; }
        final int id = token;
        timer.postDelayed(() -> connect(id),450L);
    }
    private void connect(int id) {
        if (id != token || !opened || requested || shot == null) return;
        if (!host.idleForPhoto()) { cancel(); return; }
        if (trusted(context).isEmpty() && !(allowSetup && unlocked())) { failed("연결 승인 필요"); return; }
        requested = true;
        String previous = trusted(context).isEmpty() ? null : PocketMode.prefs(context).getString(LAST,null);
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
                    if (path != null) confirmed(context,PocketMode.prefs(context)
                            .getString(GlassesBackgroundService.KEY_MAC,""),approved,path);
                    cancel();
                    host.photoState("원본 저장 완료 · 3200×2400");
                    host.photoResult(jpeg,matched);
                });
            } catch (Exception error) {
                timer.post(() -> { if (id == token) failed("새 원본을 확인해 줘."); });
            }
        });
    }
    @Override public void failed(String message) {
        cancel();
        host.photoState("원본 복사 보류 · 사진 설명에서 다시 받기");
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
