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

/** One requested image in memory. Only voice capture may open Wi-Fi. Never save, delete or trigger a shutter. */
final class PocketPhotos implements EyevueWifiImporter.Listener {
    private static final String AP = "approved_media_name", OWNER = "approved_media_owner";
    private static final String LAST = "approved_media_last";
    private final Context context;
    private final GlassesBackgroundService host;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final PowerManager.WakeLock cpu;
    private final EyevueWifiImporter importer;
    private boolean opened, requested, acknowledged, nameSeen, previewPending;
    private int packets;
    private long lastPacketAt;
    private byte[] pendingOriginal;
    private long openedAt, requestedAt;
    private boolean allowSetup, previewOnly;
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

    static String previous(Context ctx,String name) {
        if (name == null || name.isEmpty() || !name.equals(trusted(ctx))) return null;
        return PocketMode.prefs(ctx).getString(LAST,null);
    }

    PocketPhotos(GlassesBackgroundService host) {
        this.host = host;
        context = host.getApplicationContext();
        importer = new EyevueWifiImporter(context,this);
        cpu = context.getSystemService(PowerManager.class).newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,"AI안경:photo");
        cpu.setReferenceCounted(false);
    }

    void shutter(boolean frontButton) {
        long now = SystemClock.elapsedRealtime();
        if (lastShot != 0 && now - lastShot < 400L) return;
        lastShot = now;
        cancel();
        owner = PocketMode.prefs(context).getString(GlassesBackgroundService.KEY_MAC,"");
        previewOnly=frontButton;
        approved=frontButton?"":trusted(context,owner);
        allowSetup=!frontButton && unlocked();
        int id = ++token;
        shot = new FastCapture(true,false,now);
        shot.requireWritten();
        shot.shutter(now);
        cpu.acquire(PocketShot.CAPTURE_LIMIT_MS + 1500L);
        timer.postDelayed(()->checkCompletion(id,true),PocketShot.CAPTURE_LIMIT_MS);
    }

    void photoPacket(){
        if(shot==null || !shot.waitingForCompletion())return;
        packets++;
        lastPacketAt=SystemClock.elapsedRealtime();
    }

    private void checkCompletion(int id,boolean allowTail){
        if(id!=token || shot==null || !shot.waitingForCompletion())return;
        // If the JPEG just arrived, let the pending preview grace timer finish.
        // Do not re-open the shutter or start Wi-Fi on a partial frame.
        if(allowTail && (previewPending || (packets>0 &&
                SystemClock.elapsedRealtime()-lastPacketAt<=FastCapture.PREVIEW_GRACE_MS))){
            timer.postDelayed(()->checkCompletion(id,false),FastCapture.PREVIEW_GRACE_MS+100L);
            return;
        }
        if(previewOnly){
            String reason=packets>0?PocketShot.PARTIAL:PocketShot.NO_PREVIEW;
            defer(reason+"\n촬영 응답 "+(acknowledged?"있음":"없음")+" · 사진 조각 "+packets+"개"
                    +"\n사진 채널 "+(host.photoReady()?"연결됨":"등록 실패"));
            return;
        }
        String cause=pendingOriginal!=null?PocketShot.UNCONFIRMED:
                packets>0?PocketShot.PARTIAL:acknowledged?PocketShot.NO_COMPLETION:PocketShot.NO_RESPONSE;
        defer(cause+"\n촬영 응답 "+(acknowledged?"있음":"없음")+" · 사진 조각 "+packets+"개");
    }

    private boolean unlocked() {
        return PocketMode.visible() && !context.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()
                && context.getSystemService(PowerManager.class).isInteractive();
    }
    void acknowledge() {
        // Completion and acknowledgement arrive over different notification paths.
        // Accept an out-of-order ACK only while this capture is still active.
        if (shot == null || acknowledged) return;
        acknowledged = true;
        // An ACK only accepts the shutter request. Do not switch radios here.
        shot.acknowledge();
        if(pendingOriginal!=null && host.descriptionRequested())deliver(pendingOriginal,null,true);
    }
    // The service resets the frame assembler at the physical shutter. Only
    // completed JPEGs decoded from the active device reach this method.
    void bleImage(byte[] jpeg,int width,int height) {
        if(shot==null || !host.descriptionRequested() || !OriginalPhoto.complete(jpeg))return;
        if(!previewOnly){
            if(OriginalPhoto.fullSize(width,height))bleOriginal(jpeg);
            else previewComplete();
            return;
        }
        SharedPreferences p=PocketMode.prefs(context);
        if(owner.isEmpty() || !owner.equalsIgnoreCase(p.getString(GlassesBackgroundService.KEY_MAC,""))
                || !p.getBoolean(PocketMode.PHOTO_AUTO,true)){cancel();return;}
        if(packets==0 || !PocketShot.validPreview(jpeg,width,height))return;
        cancel();
        host.photoState("블루투스 사진 수신 · "+width+"×"+height);
        host.photoResult(jpeg,true);
    }
    private void previewComplete() {
        if (shot == null || !shot.waitingForCompletion() || previewPending) return;
        previewPending = true;
        final int id = token;
        timer.postDelayed(() -> {
            if (id == token) written();
        }, FastCapture.PREVIEW_GRACE_MS);
    }
    void written() {
        if (previewOnly || shot == null || !host.descriptionRequested() || !shot.written()) return;
        final int id = token;
        if (cpu.isHeld()) cpu.release();
        cpu.acquire(PocketShot.COPY_LIMIT_MS + 1500L);
        timer.postDelayed(() -> {
            if (id == token) defer("원본 수신 시간 초과");
        },PocketShot.COPY_LIMIT_MS);
        timer.postDelayed(() -> open(id,false),FastCapture.AFTER_CAPTURE_MS);
    }

    private boolean eligible(int id) {
        if (previewOnly || id != token || shot == null) return false;
        SharedPreferences p = PocketMode.prefs(context);
        if (!host.descriptionRequested() || !p.getBoolean(PocketMode.PHOTO_AUTO,true) || owner.isEmpty()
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
        if (opened || !eligible(id) || shot.waitingForCompletion()) return;
        opened = host.write(0x39,0x30);
        if (!opened) {
            // Retry only an unqueued BLE write. Never send another shutter or
            // repeat a network request after an Android refusal or timeout.
            if (!retry) timer.postDelayed(() -> open(id,true),650L);
            else defer("안경에 Wi-Fi 시작 요청 실패");
            return;
        }
        openedAt = SystemClock.elapsedRealtime();
        host.photoState("안경 Wi-Fi 준비 중");
        // A saved name identifies the glasses but does not mean the AP is up.
        // Prefer its announcement, with a bounded fallback for silent firmware.
        timer.postDelayed(() -> connect(id),approved.isEmpty() ? 1900L : 1200L);
    }

    void announced(String name) {
        if (!opened || !exactName(name) || shot == null) return;
        if (approved.isEmpty() && requested) return;
        if (approved.isEmpty() && allowSetup && unlocked()) approved = name;
        if (!approved.equals(name)) { defer("안경 Wi-Fi 이름 불일치"); return; }
        final int id = token;
        if (nameSeen || requested) return;
        nameSeen = true;
        long wait = Math.max(0L,openedAt + 450L - SystemClock.elapsedRealtime());
        timer.postDelayed(() -> connect(id),wait);
    }
    private void connect(int id) {
        if (id != token || !opened || requested || shot == null) return;
        if (!eligible(id)) return;
        requested = true;
        requestedAt = SystemClock.elapsedRealtime();
        host.photoState("3200×2400 원본 확인 중");
        String previous = !approved.isEmpty() && approved.equals(trusted(context,owner))
                ? PocketMode.prefs(context).getString(LAST,null) : null;
        importer.begin(approved,previous,shot);
    }
    private void bleOriginal(byte[] jpeg) {
        if(shot==null || !host.descriptionRequested() || !OriginalPhoto.complete(jpeg))return;
        if(acknowledged)deliver(jpeg,null,true);
        else if(pendingOriginal==null)pendingOriginal=jpeg;
    }
    @Override public void status(String message) {}
    @Override public void idleLinkLost() {}
    @Override public void original(byte[] jpeg,String path,long elapsed) {
        if (shot == null || !requested || !host.descriptionRequested()) return;
        if (approved.isEmpty()) approved = importer.actualName();
        deliver(jpeg,path,shot.confirmedCapture() && importer.uniqueSuccessor());
    }
    private void deliver(byte[] jpeg,String path,boolean matched) {
        if (!owner.equalsIgnoreCase(PocketMode.prefs(context)
                .getString(GlassesBackgroundService.KEY_MAC,""))) { cancel(); return; }
        if (!OriginalPhoto.complete(jpeg)) { defer("원본 손상"); return; }
        if (path != null) confirmed(context,owner,approved,path);
        String status = matched ? "원본 수신 · 3200×2400" :
                !shot.confirmedCapture() ? "촬영 확인 신호 부족" : "새 사진 한 장을 구분하지 못했어.";
        cancel();
        host.photoState(status);
        host.photoResult(jpeg,matched);
    }
    @Override public void failed(String message) {
        String m = message == null ? "" : message;
        if (m.contains("[W1-S]")) {
            String detail = nameSeen ? "안경 Wi-Fi 이름 수신" : "저장된 Wi-Fi 이름 사용";
            defer("등록한 안경 Wi-Fi 연결 실패\n" + detail + String.format(java.util.Locale.KOREA,
                    " · 연결 시도 %.1f초", (SystemClock.elapsedRealtime()-requestedAt)/1000d));
        } else if (m.contains("[W1-P]")) defer("안경 Wi-Fi 검색 중 연결 실패");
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
        previewOnly=false;
        pendingOriginal=null;
        packets=0;
        lastPacketAt=0;
        releaseLink();
        requested = acknowledged = nameSeen = previewPending = false;
        if (cpu.isHeld()) cpu.release();
    }
}
