package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.OutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Explicit opt-in Gemini text endpoint. One request per user action.
 * No client-side billing or background retries. A user must separately ensure
 * the API project is configured to avoid paid billing; app cannot enforce this.
 * Local SharedPreferences is private but not equivalent to a server-side secret vault.
 */
final class GeminiClient {
    private static final String PREFS = "m98_local_settings";
    private static final String KEY_PREF = "gemini_api_key";
    private static final String MODEL = "gemini-2.5-flash";
    private static final String API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/" + MODEL + ":generateContent";
    private static final int MAX_HISTORY_PARTS = 8;
    private final Context context;
    private final List<String[]> history = new ArrayList<>();

    GeminiClient(Context appContext) { this.context = appContext.getApplicationContext(); }

    boolean hasKey() { return !getKey().isEmpty(); }

    synchronized void clearHistory() { history.clear(); }

    void saveKey(String entered) {
        // No logging or printing of API key. Stored only in the private app preferences.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_PREF, entered == null ? "" : entered.trim()).apply();
    }

    private String getKey() {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getString(KEY_PREF, "");
    }

    synchronized String ask(String text) throws Exception {
        if (TextUtils.isEmpty(text) || text.trim().isEmpty())
            throw new IllegalArgumentException("질문이 비어 있습니다.");
        String key = getKey();
        if (key.isEmpty()) throw new IllegalStateException("설정에서 Gemini 무료 API 키를 입력해 주세요.");
        JSONObject payload = new JSONObject();
        payload.put("systemInstruction", new JSONObject()
                .put("parts", new JSONArray().put(new JSONObject().put("text",
                        "너는 스마트 안경의 한국어 음성 비서다. 짧고 자연스럽고 정확하게 한국어로 대답한다. " +
                        "확실하지 않은 사실은 추측하지 않는다. 지금 날짜나 시간은 질문에 제공된 휴대폰 현지 정보를 사용한다. " +
                        "사용자가 명령하지 않으면 타인에게 외국어로 대신 말하지 않는다."))));
        JSONArray contents = new JSONArray();
        for (String[] turn : history) contents.put(content(turn[0], turn[1]));
        String contextual = "휴대폰 현지 날짜/시간: " +
                new java.text.SimpleDateFormat("yyyy-MM-dd E HH:mm z", java.util.Locale.KOREA)
                        .format(new java.util.Date()) + "\n사용자: " + text.trim();
        contents.put(content("user", contextual));
        payload.put("contents", contents);
        payload.put("generationConfig", new JSONObject().put("maxOutputTokens", 300));

        HttpURLConnection connection = (HttpURLConnection) new URL(API_URL).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(9000);
        connection.setReadTimeout(14000);
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        connection.setRequestProperty("x-goog-api-key", key);
        connection.setDoOutput(true);
        try {
            byte[] data = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = connection.getOutputStream()) { out.write(data); }
            int code = connection.getResponseCode();
            if (code == 429) throw new IllegalStateException("무료 API 한도/요청 횟수 제한. 추가 유료 요청은 하지 않았습니다.");
            if (code == 401 || code == 403) throw new IllegalStateException("Gemini API 키/권한을 확인해 주세요.");
            if (code != 200) throw new IllegalStateException("Gemini 연결 오류 HTTP " + code);
            String response;
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[4096];
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > 256_000) throw new IllegalStateException("AI 응답 크기 제한 초과");
                    out.write(buffer, 0, n);
                }
                response = out.toString("UTF-8");
            }
            JSONObject root = new JSONObject(response);
            JSONArray candidates = root.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0)
                throw new IllegalStateException("AI가 응답을 반환하지 않았습니다.");
            JSONObject first = candidates.getJSONObject(0);
            JSONObject content = first.optJSONObject("content");
            JSONArray parts = content == null ? null : content.optJSONArray("parts");
            StringBuilder reply = new StringBuilder();
            if (parts != null) for (int i = 0; i < parts.length(); i++) {
                String part = parts.getJSONObject(i).optString("text", "");
                if (!part.isEmpty()) reply.append(part);
            }
            String answer = reply.toString().trim();
            if (answer.isEmpty()) throw new IllegalStateException("AI 텍스트 응답이 비어 있습니다.");
            history.add(new String[]{"user", text.trim()});
            history.add(new String[]{"model", answer});
            while (history.size() > MAX_HISTORY_PARTS) history.remove(0);
            return answer;
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject content(String role, String text) throws Exception {
        return new JSONObject().put("role", role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }
}
