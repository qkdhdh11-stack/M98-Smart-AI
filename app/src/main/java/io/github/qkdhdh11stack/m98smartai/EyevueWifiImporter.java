package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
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
import java.util.Locale;

/**
 * Explicit, user-initiated EyeVue family media-AP importer.
 *
 * BLE triggers OPEN_WIFI and supplies an SSID. The AP exposes an HTTP file list
 * and full-res JPEG files. AP details derive from tested E09/TK8, not yet verified
 * against the user's M98 firmware. Never delete glasses media.
 * No background network switching; only this session's sockets use Network.
 */
final class EyevueWifiImporter {
    interface Listener {
        void status(String message);
        void original(byte[] jpeg, String remoteName, long elapsedMs);
        void failed(String message);
    }
    private static final int MAX_JPEG = 12_000_000;
    private static final String PASSWORD = "12345678";
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ConnectivityManager connectivity;
    private final Listener listener;
    private ConnectivityManager.NetworkCallback callback;
    private boolean finished;
    private long beganAt;
    private int generation;

    EyevueWifiImporter(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        connectivity = (ConnectivityManager) this.context
                .getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    boolean concurrencySupported() {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            WifiManager manager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            return manager != null && manager.isStaConcurrencyForLocalOnlyConnectionsSupported();
        } catch (RuntimeException ignored) { return false; }
    }

    void begin(String ssid) {
        cancel();
        if (Build.VERSION.SDK_INT < 29 || connectivity == null) {
            listener.failed("이 기기의 Android 버전에서는 원본 Wi-Fi 연결을 지원하지 않아.");
            return;
        }
        finished = false;
        beganAt = android.os.SystemClock.elapsedRealtime();
        int token = ++generation;
        listener.status("안경 Wi-Fi 찾는 중… (동시 연결 " +
                (concurrencySupported() ? "지원" : "미확인/미지원") + ")");
        try {
            WifiNetworkSpecifier.Builder builder = new WifiNetworkSpecifier.Builder();
            String networkName = ssid == null ? "" : ssid.trim();
            if (networkName.length() > 0 && networkName.length() <= 32) {
                builder.setSsid(networkName);
            } else {
                // E09/TK8 reference name; an M98 may announce a different SSID.
                builder.setSsidPattern(new PatternMatcher("DH-WIFI", PatternMatcher.PATTERN_PREFIX));
            }
            builder.setWpa2Passphrase(PASSWORD);
            NetworkRequest request = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(builder.build())
                    .build();
            callback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    if (token != generation || finished) return;
                    final long connectedAt = android.os.SystemClock.elapsedRealtime();
                    handler.post(() -> listener.status("안경 Wi-Fi 연결: " +
                            (connectedAt - beganAt) + "ms · 사진 목록 확인 중…"));
                    new Thread(() -> fetchLatest(network, token), "eyevue-wifi-original").start();
                }
                @Override public void onUnavailable() {
                    handler.post(() -> fail(token,
                            "안경 Wi-Fi를 찾지 못했어. 안경이 AP 모드인지 확인 필요."));
                }
                @Override public void onLost(Network network) {
                    handler.post(() -> fail(token, "사진 수신 전에 안경 Wi-Fi 연결이 끊어졌어."));
                }
            };
            connectivity.requestNetwork(request, callback, 25000);
        } catch (SecurityException e) {
            fail(token, "Wi-Fi 연결 권한이 없어. 위치/주변 기기 권한을 확인해 줘.");
        } catch (Exception e) {
            fail(token, "Wi-Fi 요청 실패: " + e.getClass().getSimpleName());
        }
    }

    private void fetchLatest(Network network, int token) {
        try {
            Exception lastError = null;
            for (String host : new String[]{"192.168.169.1", "192.168.49.207"}) {
                try {
                    String json = new String(get(network, host, "app/getfilelist", 512_000),
                            java.nio.charset.StandardCharsets.UTF_8);
                    JSONObject root = new JSONObject(json);
                    if (root.optInt("result", -1) != 0)
                        throw new IllegalStateException("사진 목록 응답 오류");
                    JSONArray groups = root.optJSONArray("info");
                    if (groups == null) throw new IllegalStateException("파일 목록이 비어 있음");
                    List<String> filenames = new ArrayList<>();
                    for (int i = 0; i < groups.length(); ++i) {
                        JSONObject group = groups.optJSONObject(i);
                        if (group == null) continue;
                        JSONArray files = group.optJSONArray("files");
                        if (files == null) continue;
                        for (int j = 0; j < files.length(); ++j) {
                            JSONObject file = files.optJSONObject(j);
                            if (file == null) continue;
                            String name = file.optString("name", "");
                            // Only fetch photos, never private audio/video or arbitrary paths.
                            if (name.matches("(?i)[a-z0-9_-]+/[a-z0-9_.-]+\\.jpe?g"))
                                filenames.add(name);
                        }
                    }
                    if (filenames.isEmpty())
                        throw new IllegalStateException("안경 원본 사진 목록이 비어 있어.");
                    // Camera filenames contain sortable date/times; choose the newest.
                    Collections.sort(filenames, Collections.reverseOrder());
                    String latest = filenames.get(0);
                    handler.post(() -> {
                        if (token == generation && !finished)
                            listener.status("고화질 원본 내려받는 중…");
                    });
                    byte[] jpeg = get(network, host, latest, MAX_JPEG);
                    if (jpeg.length < 100 || (jpeg[0] & 255) != 0xff ||
                            (jpeg[1] & 255) != 0xd8)
                        throw new IllegalStateException("원본 JPEG 형식 오류");
                    int end = jpeg.length;
                    while (end > 3 && end > jpeg.length - 4 && jpeg[end - 1] == 0) end--;
                    if ((jpeg[end - 2] & 255) != 0xff || (jpeg[end - 1] & 255) != 0xd9)
                        throw new IllegalStateException("JPEG 끝부분이 누락되었어.");
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
                    if (bounds.outWidth < 800 || bounds.outHeight < 600)
                        throw new IllegalStateException("원본 해상도가 낮아: " +
                                bounds.outWidth + "×" + bounds.outHeight);
                    final long elapsed = android.os.SystemClock.elapsedRealtime() - beganAt;
                    handler.post(() -> {
                        if (token != generation || finished) return;
                        finish();
                        listener.original(jpeg, latest, elapsed);
                    });
                    return;
                } catch (Exception error) {
                    lastError = error;
                }
            }
            throw lastError == null ? new IllegalStateException("원본 다운로드 실패") : lastError;
        } catch (Exception error) {
            handler.post(() -> fail(token, error.getMessage() == null ?
                    error.getClass().getSimpleName() : error.getMessage()));
        }
    }

    private static byte[] get(Network network, String host, String path, int max) throws Exception {
        HttpURLConnection connection = (HttpURLConnection)
                network.openConnection(new URL("http://" + host + "/" + path));
        try {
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
        if (callback != null) {
            try { connectivity.unregisterNetworkCallback(callback); }
            catch (Exception ignored) { }
            callback = null;
        }
    }
}
