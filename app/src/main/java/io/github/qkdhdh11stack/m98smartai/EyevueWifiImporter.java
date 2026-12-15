package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PatternMatcher;
import android.graphics.BitmapFactory;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Explicit, user-initiated EyeVue family media-AP importer.
 *
 * BLE triggers OPEN_WIFI and supplies an SSID. The AP exposes an HTTP file list
 * and full-res JPEG files. Keep the approved network only while the activity
 * owns the transfer or a bounded repeat-shot window. Never delete glasses media.
 * No background network switching; only this session's sockets use Network.
 */
final class EyevueWifiImporter {
    interface Listener {
        void status(String message);
        void original(byte[] jpeg, String remoteName, long elapsedMs);
        void failed(String message);
        void idleLinkLost();
        default void choose(List<String> names, java.util.function.IntConsumer pick) { pick.accept(-1); }
    }
    private static final int MAX_JPEG = 12_000_000;
    private static final String PASSWORD = "12345678";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ConnectivityManager connectivity;
    private final Listener listener;
    private ConnectivityManager.NetworkCallback callback;
    private volatile boolean finished;
    private boolean downloading;
    private long beganAt;
    private volatile int generation;
    private int linkId;
    private Network held;
    private volatile String lastHost;
    private FastCapture shot;
    private long listStarted;
    private boolean unique;
    private String connectedName = "";
    String actualName() { return connectedName; }

    private String selectedName(Network network) {
        if (Build.VERSION.SDK_INT < 29) return "";
        try {
            NetworkCapabilities caps = connectivity.getNetworkCapabilities(network);
            if (caps != null && caps.getTransportInfo() instanceof android.net.wifi.WifiInfo) {
                String ssid = ((android.net.wifi.WifiInfo)caps.getTransportInfo()).getSSID();
                if (ssid != null && ssid.length() > 2 && ssid.startsWith("\"") && ssid.endsWith("\""))
                    ssid = ssid.substring(1,ssid.length()-1);
                if (ssid != null && ssid.length() <= 32 &&
                        (ssid.startsWith(OriginalPhoto.M98_PREFIX) || ssid.startsWith("DH-WIFI"))) return ssid;
            }
        } catch (RuntimeException unavailable) { }
        return "";
    }
    boolean uniqueSuccessor() { return unique; }

    EyevueWifiImporter(Context context, Listener listener) {
        this.listener = listener;
        connectivity = (ConnectivityManager) context.getApplicationContext()
                .getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    boolean canReuse() { return held != null && callback != null && finished; }

    boolean reuse(String previous, FastCapture current) {
        if (!canReuse() || !current.reuse || !current.valid()) return false;
        int token = ++generation;
        choosing = false;
        selected = null;
        shot = current;
        downloading = true;
        finished = false;
        beganAt = android.os.SystemClock.elapsedRealtime();
        listStarted = 0;
        current.connected(current.tappedAt);
        listener.status("Wi-Fi 연결 재사용 · 새 사진 확인 중…");
        handler.postDelayed(() -> fail(token, "새 원본 대기 시간 초과 [W4]"), 12000L);
        startDownload(held, token, previous, true);
        return true;
    }

    private boolean choosing;
    private String selected;
    void begin(String ssid, String previousPhoto, FastCapture current) {
        begin(ssid,previousPhoto,current,false);
    }
    void begin(String ssid, String previousPhoto, FastCapture current, boolean choose) {
        cancel();
        choosing = choose;
        selected = null;
        unique = false;
        connectedName = "";
        final int link = ++linkId;
        shot = current;
        listStarted = 0;
        if (Build.VERSION.SDK_INT < 29 || connectivity == null) {
            listener.failed("이 기기의 Android 버전에서는 원본 Wi-Fi 연결을 지원하지 않아.");
            return;
        }
        downloading = false;
        finished = false;
        beganAt = android.os.SystemClock.elapsedRealtime();
        int token = ++generation;
        listener.status("안경 Wi-Fi 찾는 중… 연결 창에서 ‘연결’을 눌러 줘.");
        try {
            WifiNetworkSpecifier.Builder builder = new WifiNetworkSpecifier.Builder();
            String networkName = ssid == null ? "" : ssid.trim();
            if (networkName.length() > 0 && networkName.length() <= 32) {
                builder.setSsid(networkName);
            } else {
                builder.setSsidPattern(new PatternMatcher(OriginalPhoto.M98_PREFIX,
                        PatternMatcher.PATTERN_PREFIX));
            }
            builder.setWpa2Passphrase(PASSWORD);
            NetworkRequest request = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(builder.build())
                    .build();
            final String source = networkName.isEmpty() ? "P" : "S";
            callback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    handler.post(() -> {
                        if (token != generation || finished || downloading) return;
                        downloading = true;
                        held = network;
                        connectedName = networkName.isEmpty() ? selectedName(network) : networkName;
                        current.connected(android.os.SystemClock.elapsedRealtime());
                        long time = android.os.SystemClock.elapsedRealtime() - beganAt;
                        listener.status("Wi-Fi 연결 " + time + "ms · 사진 목록 확인 중…");
                        startDownload(network, token, previousPhoto, true);
                    });
                }
                @Override public void onUnavailable() {
                    // The system also delivers this when the user declines. Do not
                    // reopen the dialog automatically or presume distance was the cause.
                    handler.post(() -> {
                        if (token != generation || finished || downloading) return;
                        long elapsed = android.os.SystemClock.elapsedRealtime() - beganAt;
                        fail(token, String.format(java.util.Locale.KOREA,
                                "Wi-Fi 연결 안 됨 · %.1f초 [W1-%s]", elapsed / 1000.0, source));
                    });
                }
                @Override public void onLost(Network network) {
                    handler.post(() -> {
                        if (link != linkId || !network.equals(held)) return;
                        held = null;
                        if (finished) {
                            cancel();
                            listener.idleLinkLost();
                        } else fail(generation, "전송 중 Wi-Fi 연결 끊김 [W2]");
                    });
                }
            };
            connectivity.requestNetwork(request, callback, PocketShot.WIFI_SEARCH_MS);
            handler.postDelayed(() -> fail(token, "원본 전송 시간 초과 [W4]"), 45000L);
        } catch (SecurityException e) {
            fail(token, "Wi-Fi 연결 권한을 확인해 줘.");
        } catch (Exception e) {
            fail(token, "Wi-Fi 요청 실패: " + e.getClass().getSimpleName());
        }
    }

    private void startDownload(Network network, int token, String previousPhoto, boolean first) {
        if (token != generation || finished) return;
        long now = android.os.SystemClock.elapsedRealtime();
        long delay = shot.waitForFile(now, previousPhoto != null);
        if (delay > 0) {
            handler.postDelayed(() -> startDownload(network, token, previousPhoto, first), Math.min(80L, delay));
            return;
        }
        if (listStarted == 0) listStarted = now;
        new Thread(() -> fetchLatest(network, token, previousPhoto, first),
                "eyevue-wifi-original").start();
    }

    private void fetchLatest(Network network, int token, String previousPhoto, boolean first) {
        final boolean listOnly = choosing;
        final String pick = selected;
        try {
            String failure = "안경에서 응답이 없어.";
            boolean retryRead = false;
            String primary = "192.168.169.1", alternate = "192.168.49.207";
            for (String host : alternate.equals(lastHost) ? new String[]{alternate, primary}
                    : new String[]{primary, alternate}) {
                if (token != generation || finished) return;
                boolean reachedCamera = false;
                String stage = "사진 목록";
                try {
                    String json = new String(get(network, host, "app/getfilelist", 512_000),
                            java.nio.charset.StandardCharsets.UTF_8);
                    JSONObject root = new JSONObject(json);
                    if (!root.has("result")) continue;
                    reachedCamera = true;
                    if (token != generation || finished) return;
                    lastHost = host;
                    if (root.optInt("result", -1) != 0)
                        throw new IllegalStateException("사진 목록을 불러오지 못했어.");
                    JSONArray groups = root.optJSONArray("info");
                    if (groups == null) throw new IllegalStateException("안경 사진 목록 형식을 확인해야 해.");
                    List<String> filenames = new ArrayList<>();
                    for (int i = 0; i < groups.length(); ++i) {
                        JSONObject group = groups.optJSONObject(i);
                        if (group == null) continue;
                        JSONArray files = group.optJSONArray("files");
                        if (files == null) continue;
                        for (int j = 0; j < files.length(); ++j) {
                            JSONObject file = files.optJSONObject(j);
                            if (file == null) continue;
                            String name = OriginalPhoto.path(file.optString("name", ""));
                            if (name != null) filenames.add(name);
                        }
                    }
                    if (filenames.isEmpty()) {
                        retryRead = true;
                        throw new IllegalStateException("저장된 원본이 아직 없어.");
                    }
                    // Compare camera file names first, even across DCIM subdirectories.
                    filenames.sort((left, right) -> {
                        String a = left.substring(left.lastIndexOf('/') + 1);
                        String b = right.substring(right.lastIndexOf('/') + 1);
                        int cmp = b.compareToIgnoreCase(a);
                        return cmp != 0 ? cmp : right.compareToIgnoreCase(left);
                    });
                    if (listOnly) {
                        handler.post(() -> {
                            if (token != generation || finished || !choosing) return;
                            listener.choose(Collections.unmodifiableList(filenames), index -> {
                                if (token != generation || finished || !choosing) return;
                                choosing = false;
                                if (index < 0 || index >= filenames.size()) { fail(token,"사진 선택 취소"); return; }
                                selected = filenames.get(index);
                                startDownload(network,token,null,true);
                            });
                        });
                        return;
                    }
                    if (pick != null && !filenames.contains(pick))
                        throw new IllegalStateException("선택한 원본이 안경에 없어.");
                    String latest = pick == null ? filenames.get(0) : pick;
                    // Poll the directory, never the shutter. Never fall through to an old image.
                    if (latest.equals(previousPhoto)) {
                        handler.post(() -> {
                            if (token != generation || finished) return;
                            if (android.os.SystemClock.elapsedRealtime() - listStarted >= 3400L) {
                                fail(token, "새 원본을 확인하지 못했어. [W3]");
                                return;
                            }
                            listener.status("새 원본을 기다리는 중…");
                            handler.postDelayed(() -> startDownload(network, token, previousPhoto, first), 200L);
                        });
                        return;
                    }
                    // Only a single new name after the known prior capture can be
                    // described by the locked phone. A gap is safe to save but ambiguous.
                    final boolean matched = PocketShot.singleNewFile(filenames,previousPhoto,latest);
                    stage = "원본 수신";
                    if (token != generation || finished) return;
                    handler.post(() -> {
                        if (token == generation && !finished)
                            listener.status("고화질 원본 내려받는 중…");
                    });
                    byte[] jpeg = get(network, host, latest, MAX_JPEG);
                    if (!OriginalPhoto.complete(jpeg)) {
                        retryRead = true;
                        throw new IllegalStateException("사진의 일부가 누락됐어.");
                    }
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
                    if (!OriginalPhoto.fullSize(bounds.outWidth, bounds.outHeight))
                        throw new IllegalStateException("3200×2400 필요 · 수신 " +
                                bounds.outWidth + "×" + bounds.outHeight);
                    final long elapsed = android.os.SystemClock.elapsedRealtime() - beganAt;
                    handler.post(() -> {
                        if (token != generation || finished) return;
                        // Keep processing on this single approved link until the UI confirms save.
                        finished = true;
                        // Pending timeouts have a download token; do not drop queued onLost.
                        unique = matched;
                        listener.original(jpeg, latest, elapsed);
                    });
                    return;
                } catch (Exception error) {
                    String detail = error instanceof IllegalStateException ? error.getMessage()
                            : error instanceof java.net.SocketTimeoutException ? "응답 시간 초과"
                            : error instanceof java.io.IOException ? "안경과 통신 실패" : "안경 응답 형식 확인 필요";
                    retryRead = retryRead || error instanceof java.io.IOException;
                    failure = stage + " · " + detail;
                    if (reachedCamera) break;
                }
            }
            if (first && retryRead && android.os.SystemClock.elapsedRealtime() - beganAt < 33000L) {
                handler.post(() -> {
                    if (token != generation || finished) return;
                    listener.status("원본을 한 번 더 확인 중…");
                    handler.postDelayed(() -> startDownload(network, token, previousPhoto, false), 900L);
                });
                return;
            }
            final String reason = failure + " [W3]";
            handler.post(() -> fail(token, reason));
        } catch (Exception error) {
            handler.post(() -> fail(token, "원본을 가져올 수 없어. 다시 시도해 줘."));
        }
    }

    private static byte[] get(Network network, String host, String path, int max) throws Exception {
        HttpURLConnection connection = (HttpURLConnection)
                network.openConnection(new URL("http://" + host + "/" + path));
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(6000);
            connection.setRequestMethod("GET");
            connection.setUseCaches(false);
            if (connection.getResponseCode() != 200)
                throw new IllegalStateException("안경 HTTP " + connection.getResponseCode());
            try (InputStream in = connection.getInputStream();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] chunk = new byte[16384];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    if (bytes.size() + n > max)
                        throw new IllegalStateException("사진 데이터가 허용 크기를 초과했어.");
                    bytes.write(chunk, 0, n);
                }
                long length = connection.getContentLengthLong();
                if (length >= 0 && length != bytes.size())
                    throw new IllegalStateException("전송된 파일 길이가 맞지 않아.");
                return bytes.toByteArray();
            }
        } finally { connection.disconnect(); }
    }

    private void fail(int token, String reason) {
        if (token != generation || finished) return;
        finish();
        listener.failed(reason);
    }

    private void finish() {
        finished = true;
        release();
    }

    void cancel() {
        ++generation;
        finished = true;
        release();
    }

    private void release() {
        ++linkId;
        held = null;
        shot = null;
        // Private handler: remove the prior timeout and any pending in-network retry.
        handler.removeCallbacksAndMessages(null);
        if (callback != null) {
            try { connectivity.unregisterNetworkCallback(callback); }
            catch (Exception ignored) { }
            callback = null;
        }
    }
}
