package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * One explicitly authorized still-image question to Gemini.
 * Never uploads images on BLE reception, gallery selection or app start.
 * Photo + question are used in this one HTTPS request and not stored to disk.
 */
final class GeminiVisionClient {
    private static final String URL_TEXT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent";
    private final SecureKeyStore keyStore;
    GeminiVisionClient(Context context) { keyStore = new SecureKeyStore(context); }

    String describe(byte[] jpeg, String question) throws Exception {
        if (jpeg == null || jpeg.length < 20 || jpeg.length > 1_500_000)
            throw new IllegalArgumentException("사진 크기는 1.5MB 이하 JPEG여야 합니다.");
        if ((jpeg[0] & 255) != 255 || (jpeg[1] & 255) != 216)
            throw new IllegalArgumentException("JPEG 형식이 아닙니다.");
        String key = keyStore.read();
        if (key.isEmpty()) throw new IllegalStateException("Gemini API 키가 없습니다.");
        String prompt = question == null || question.trim().isEmpty() ?
                "사진에서 핵심 사물과 상황만 한국어로 자연스럽게 1~3문장으로 설명해 줘. " +
                "화면 캡처에 있는 댓글, 사용자 이름, 날짜, 메뉴, 작은 글씨는 읽지 마. " +
                "사용자가 글자를 읽어 달라고 요청할 때만 글자를 읽어 줘." :
                question.trim() + "\n핵심 사물 위주로 간결하게 설명해 줘. 글자 읽기를 요청하지 않았다면 댓글이나 UI 글자는 낭독하지 마.";
        if (prompt.length() > 1200) throw new IllegalArgumentException("질문 길이 초과");

        JSONObject inlineData = new JSONObject()
                .put("mimeType", "image/jpeg")
                .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP));
        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", prompt))
                .put(new JSONObject().put("inlineData", inlineData));
        JSONObject payload = new JSONObject()
                .put("contents", new JSONArray().put(
                        new JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 350));

        HttpURLConnection connection = (HttpURLConnection)new URL(URL_TEXT).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(9000);
            connection.setReadTimeout(18000);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("x-goog-api-key", key);
            connection.setDoOutput(true);
            byte[] request = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = connection.getOutputStream()) { os.write(request); }
            int code = connection.getResponseCode();
            if (code == 429) throw new IllegalStateException("무료 API 한도 도달 · 재요청/유료 전환 안 함");
            if (code == 403 || code == 401) throw new IllegalStateException("API 키 권한 또는 설정 오류");
            if (code != 200) throw new IllegalStateException("사진 분석 HTTP 오류 " + code);
            byte[] response;
            try (InputStream is = connection.getInputStream();
                    ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
                byte[] block = new byte[8192];
                int count;
                while ((count = is.read(block)) >= 0) {
                    if (buf.size() + count > 300000)
                        throw new IllegalStateException("사진 분석 응답이 너무 큼");
                    buf.write(block, 0, count);
                }
                response = buf.toByteArray();
            }
            JSONObject root = new JSONObject(new String(response, StandardCharsets.UTF_8));
            JSONArray candidates = root.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0)
                throw new IllegalStateException("사진 분석 응답 없음");
            JSONArray responseParts = candidates.getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts");
            StringBuilder output = new StringBuilder();
            for (int i = 0; i < responseParts.length(); i++) {
                output.append(responseParts.getJSONObject(i).optString("text", ""));
            }
            String answer = output.toString().trim();
            if (answer.isEmpty()) throw new IllegalStateException("사진 분석 답변이 비어 있음");
            return answer;
        } finally {
            connection.disconnect();
        }
    }
}
