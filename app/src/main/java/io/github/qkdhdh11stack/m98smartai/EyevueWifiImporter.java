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
    private volatile boolean finished;
    private boolean downloading;
    private long beganAt;
    private volatile int generation;

    EyevueWifiImporter(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        connectivity = (ConnectivityManager) this.context
                .getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    void begin(String ssid) {
        cancel();
        if (Build.VERSION.SDK_INT < 29 || connectivity == null) {
            listener.failed("이 기기의 Android 버전에서는 원본 Wi-Fi 연결을 지원하지 않아.");
            return;
        }
        downloading = false;
        finished = false;
        beganAt = android.os.SystemClock.elapsedRealtime();
        int token = ++generation;
        listener.status("안경 Wi-Fi 찾는 중… 연결 창이 뜨면 안경을 선택해 줘.");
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
                    handler.post(() -> {
                        if (token != generation || finished || downloading) return;
                        downloading = true;
                        long time = android.os.SystemClock.elapsedRealtime() - beganAt;
                        listener.status("Wi-Fi 연결 " + time + "ms · 사진 목록 확인 중…");
                        new Thread(() -> fetchLatest(network, token), "eyevue-wifi-original").start();
                    });
                }
                @Override public void onUnavailable() {
                    handler.post(() -> fail(token,
                            "안경 Wi-Fi에 연결하지 못했어. 안경을 가까이 두고 다시 시도해 줘."));
                }
                @Override public void onLost(Network network) {
                    handler.post(() -> fail(token, "사진 수신 전에 안경 Wi-Fi 연결이 끊어졌어."));
                }
            };
            connectivity.requestNetwork(request, callback, 25000);
            handler.postDelayed(() -> fail(token, "사진 받는 시간이 초과됐어. 원본 가져오기를 다시 눌러 줘."), 45000L);
        } catch (SecurityException e) {
            fail(token, "Wi-Fi 연결 권한을 확인해 줘.");
        } catch (Exception e) {
            fail(token, "Wi-Fi 요청 실패: " + e.getClass().getSimpleName());
        }
    }

    private void fetchLatest(Network network, int token) {
        try {
            String failure = "안경에서 응답이 없어.";
            for (String host : new String[]{"192.168.169.1", "192.168.49.207"}) {
                if (token != generation || finished) return;
                boolean reachedCamera = false;
                String stage = "사진 목록";
                try {
                    String json = new String(get(network, host, "app/getfilelist", 512_000),
                            java.nio.charset.StandardCharsets.UTF_8);
                    JSONObject root = new JSONObject(json);
                    if (!root.has("result")) continue;
                    reachedCamera = true;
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
                    if (filenames.isEmpty())
                        throw new IllegalStateException("저장된 원본이 없어. 안경 버튼으로 촬영한 뒤 가져와 줘.");
                    // Compare camera file names first, even across DCIM subdirectories.
                    Collections.sort(filenames, (left, right) -> {
                        String a = left.substring(left.lastIndexOf('/') + 1);
                        String b = right.substring(right.lastIndexOf('/') + 1);
                        int cmp = b.compareToIgnoreCase(a);
                        return cmp != 0 ? cmp : right.compareToIgnoreCase(left);
                    });
                    String latest = filenames.get(0);
                    stage = "원본 수신";
                    if (token != generation || finished) return;
                    handler.post(() -> {
                        if (token == generation && !finished)
                            listener.status("고화질 원본 내려받는 중…");
                    });
                    byte[] jpeg = get(network, host, latest, MAX_JPEG);
                    if (!OriginalPhoto.complete(jpeg))
                        throw new IllegalStateException("사진 일부가 누락됐어. 다시 가져와 줘.");
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
                    if (!OriginalPhoto.fullSize(bounds.outWidth, bounds.outHeight))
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
                    String detail = error instanceof IllegalStateException ? error.getMessage()
                            : error instanceof java.net.SocketTimeoutException ? "응답 시간 초과"
                            : error instanceof java.io.IOException ? "안경과 통신 실패" : "안경 응답 형식 확인 필요";
                    failure = stage + " · " + detail;
                    if (reachedCamera) break;
                }
            }
            final String reason = failure;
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
        if (callback != null) {
            try { connectivity.unregisterNetworkCallback(callback); }
            catch (Exception ignored) { }
            callback = null;
        }
    }
}
