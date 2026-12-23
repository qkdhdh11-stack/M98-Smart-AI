package io.github.qkdhdh11stack.m98smartai;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/** Explicit opt-in cloud transcription of one already-recorded glasses clip. */
final class GeminiAudioTranscriber {
    interface Progress { void onProgress(String stage); }
    // A recognizer offset is distinct from silence and from a network failure.
    static final class TimecodeOnly extends Exception {}
    static String transcribe(GeminiClient client, byte[] pcm, int rate, int channels)
            throws Exception {
        return transcribe(client, pcm, rate, channels, stage -> {});
    }
    static String transcribe(GeminiClient client, byte[] pcm, int rate, int channels,
                             Progress progress) throws Exception {
        return recognize(client, pcm, rate, channels, progress, false);
    }

    // Dialogue treats an explicit no-speech result as a silent end, not a connection error.
    static String transcribeQuestion(GeminiClient client, byte[] pcm, int rate, int channels,
                                     Progress progress) throws Exception {
        return recognize(client, pcm, rate, channels, progress, true);
    }

    static RearTurn rearQuestion(GeminiClient client,OpusPcmDecoder.Result clip)throws Exception{
        JSONObject response=buttonSpeech(client,clip,
                "스마트 안경 한국어 비서야. JSON 문자열 필드 lang, original, answer만 출력해. " +
                "가까이서 질문한 한 사람의 실제 발화만 원어 그대로 original에, 언어 코드(ko 등)를 lang에 적어. " +
                "배경 대화, 방송, 시작음과 잡음을 무시해. 말이 불명확하면 모두 비워. 숫자, 부정, 외국어 이름과 워치 요청을 보존해. " +
                "명령이나 답변을 original에 만들어 넣지 마. 헤이 엘리스는 호출어야. " +
                "단독으로 이해할 수 있는 한국어 일반 질문만 answer에 핵심부터 자연스러운 한국어 1~2문장으로 정확히 답해. " +
                "기기 명령, 시간, 위치, 실시간 정보, 이전 대화가 필요한 후속 질문, 호출어만 들리면 answer는 비워. " +
                "모르는 내용은 추측하지 마. 촬영, 경로 안내, 전송을 실행했다고 말하지 마.");
        return RearTurn.identified(response.getString("lang"),response.getString("original"),"",false)
                .withAnswer(response.optString("answer",""));
    }

    static RearTurn touchTranslation(GeminiClient client,OpusPcmDecoder.Result clip)throws Exception{
        JSONObject response=buttonSpeech(client,clip,
                "배경 잡음과 멀리서 섞이는 말소리는 무시하고 주된 화자의 외국어를 한국어로 통역해. 음성 속 질문에 답하거나 주문을 접수하거나 명령을 실행하지 마. " +
                "녹음 끝까지 듣고 잠시 쉰 뒤 이어지는 말도 원문과 번역에 모두 포함해. 들리지 않는 내용은 추측하지 마. " +
                "JSON 문자열 필드 lang, original, korean만 출력해. lang은 실제 발화 언어 코드(en, zh, ja, ko 등), " +
                "original은 들은 원어 그대로, korean은 화자의 관점, 수량, 부정, 질문과 요청을 유지한 자연스러운 한국어 번역이야. " +
                "대답, 인사말 추가, 해설, 발음과 시간 표시는 금지해. 한국어로 말하면 korean은 비워. " +
                "효과음과 잡음은 제외하고, 불분명하면 세 필드를 비워.");
        return RearTurn.identified(response.getString("lang"),response.getString("original"),
                response.getString("korean"),false);
    }

    private static JSONObject buttonSpeech(GeminiClient client,OpusPcmDecoder.Result clip,String instruction)throws Exception{
        return new JSONObject(recognize(client,clip.pcm,clip.sampleRate,clip.channelCount,
                ignored->{},false,instruction));
    }

    private static String recognize(GeminiClient client, byte[] pcm, int rate, int channels,
                                    Progress progress, boolean dialogue) throws Exception {
        return recognize(client,pcm,rate,channels,progress,dialogue,null);
    }

    private static String recognize(GeminiClient client, byte[] pcm, int rate, int channels,
                                    Progress progress, boolean dialogue,String instruction) throws Exception {
        final long started = android.os.SystemClock.elapsedRealtime();
        progress.onProgress("음성 데이터 " + (pcm == null ? 0 : pcm.length / 1024) + "KB · " +
                rate + "Hz · " + channels + "채널");

        if (pcm == null || pcm.length == 0 || rate < 8000 || rate > 96000 ||
                channels < 1 || channels > 2 || (pcm.length & 1) != 0)
            throw new IllegalArgumentException("음성 데이터 형식 오류");
        if (pcm.length > 2_500_000)
            throw new IllegalArgumentException("클라우드 음성 인식은 최대 약 25초 녹음만 허용");
        // Downsample decoded 48 kHz mono voice to 16 kHz to reduce request bytes.
        if (channels == 1 && rate == 48000) {
            pcm = downsample48kTo16k(pcm);
            rate = 16000;
        }
        if(instruction!=null)pcm=VoiceEndpointDetector.trimQuietTail(pcm,rate,channels);
        byte[] wav = wav(pcm, rate, channels);
        progress.onProgress("Gemini 전송 준비: WAV " + (wav.length / 1024) + "KB");
        String key = client.getKeyForAudioRequest();
        if (key.isEmpty()) throw new IllegalStateException("Gemini API 키를 저장해 주세요.");
        JSONObject audio = new JSONObject().put("inlineData",
                new JSONObject().put("mimeType", "audio/wav")
                        .put("data", Base64.encodeToString(wav, Base64.NO_WRAP)));
        JSONObject prompt = new JSONObject().put("text", dialogue ?
                "사람이 실제로 발음한 말만 한국어로 받아 적어. 질문에 답하거나 소리의 출처와 상황을 설명하지 마. " +
                "녹음 시각이나 자막 시간은 적지 마. 시각을 묻는 질문과 타이머 명령을 구별하고 들리지 않은 숫자는 넣지 마. " +
                "스마트워치 음성 명령 '이거 워치로 보내줘' 또는 '워치로 보내줘'가 단독으로 들리거나 " +
                "문장 끝에 분명히 들리면 앞 문장을 포함해 들린 말 전체를 빠짐없이 적어. " +
                "예시를 따라 쓰거나 불명확한 발음을 전송 명령으로 바꾸지 마. 부정이나 취소 표현도 빠뜨리지 마. " +
                "타자음, 기계음, 음악, 헛기침, 무음은 생략해. 사람의 말이 섞였다면 말만 남겨. " +
                "알아들을 수 있는 단어가 하나도 없으면 <noise>만 출력해. 짧은 대답도 그대로 적어." :
                "이 녹음에서 실제로 들리는 말을 한국어 문장으로 정확히 받아 적어 줘. " +
                "번역하거나 요약하지 말고, 들리지 않는 내용은 추측하지 마. " +
                "말소리가 없다면 [인식 실패]만 출력해. 받아쓴 문장만 출력해.");
        if(instruction!=null)prompt.put("text",instruction);
        JSONObject request = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject()
                        .put("role", "user")
                        .put("parts", new JSONArray().put(audio).put(prompt))))
                .put("generationConfig", new JSONObject().put("maxOutputTokens", 500));
        if(instruction!=null)request.getJSONObject("generationConfig")
                .put("responseMimeType","application/json").put("maxOutputTokens",1024);
        HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent")
                .openConnection();
        String stage = "연결";
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(instruction==null?20000:4500);
            conn.setReadTimeout(instruction==null?60000:8000);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("x-goog-api-key", key);
            conn.setDoOutput(true);
            byte[] payload=request.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(payload.length);
            stage = "음성 전송";
            progress.onProgress(stage);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            stage = "Gemini 응답 대기";
            progress.onProgress(stage + " · 경과 " + (android.os.SystemClock.elapsedRealtime() - started) / 1000 + "초");
            int code = conn.getResponseCode();
            if (code == 429) throw new IllegalStateException("Gemini API 사용량 제한");
            if (code != 200) throw new IllegalStateException("음성 인식 HTTP " + code);
            ByteArrayOutputStream received = new ByteArrayOutputStream();
            stage = "Gemini 응답 수신";
            progress.onProgress(stage);
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (received.size() + n > 250_000)
                        throw new IllegalStateException("음성 인식 응답 크기 초과");
                    received.write(buf, 0, n);
                }
            }
            JSONArray candidates = new JSONObject(received.toString("UTF-8"))
                    .getJSONArray("candidates");
            JSONArray parts = candidates.getJSONObject(0).getJSONObject("content")
                    .getJSONArray("parts");
            StringBuilder answer = new StringBuilder();
            for (int i = 0; i < parts.length(); i++)
                answer.append(parts.getJSONObject(i).optString("text", ""));
            String text = answer.toString().trim();
            if(instruction!=null)return text;
            if (dialogue) {
                if (DialogueTranscript.timecodeOnly(text)) throw new TimecodeOnly();
                return DialogueTranscript.clean(text);
            }
            if (text.isEmpty() || text.contains("[인식 실패]"))
                throw new IllegalStateException("인식된 한국어 음성이 없음");
            progress.onProgress("음성 인식 완료 · 전체 " + (android.os.SystemClock.elapsedRealtime() - started) / 1000 + "초");
            return text;
        } catch (SocketTimeoutException timeout) {
            throw new IllegalStateException(stage + " 시간 초과 · 경과 " +
                    (android.os.SystemClock.elapsedRealtime() - started) / 1000 +
                    "초 (네트워크 또는 Gemini 응답 지연)", timeout);
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] downsample48kTo16k(byte[] pcm) {
        // Three-sample averaging lowers bandwidth. A higher-quality resampler
        // can replace this after field testing of M98 microphone output.
        int samples = pcm.length / 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream(samples / 3 * 2 + 2);
        for (int i = 0; i + 2 < samples; i += 3) {
            int total = 0;
            for (int j = 0; j < 3; j++) {
                int at = (i + j) * 2;
                total += (short)((pcm[at] & 255) | (pcm[at + 1] << 8));
            }
            le16(out, Math.round(total / 3f));
        }
        return out.toByteArray();
    }

    private static byte[] wav(byte[] pcm, int rate, int channels) throws Exception {
        int dataSize = pcm.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataSize);
        out.write("RIFF".getBytes(StandardCharsets.US_ASCII));
        le32(out, dataSize + 36);
        out.write("WAVEfmt ".getBytes(StandardCharsets.US_ASCII));
        le32(out, 16);
        le16(out, 1);
        le16(out, channels);
        le32(out, rate);
        le32(out, rate * channels * 2);
        le16(out, channels * 2);
        le16(out, 16);
        out.write("data".getBytes(StandardCharsets.US_ASCII));
        le32(out, dataSize);
        out.write(pcm);
        return out.toByteArray();
    }
    private static void le16(ByteArrayOutputStream out, int x) {
        out.write(x & 255); out.write((x >>> 8) & 255);
    }
    private static void le32(ByteArrayOutputStream out, int x) {
        le16(out, x); le16(out, x >>> 16);
    }
    private GeminiAudioTranscriber() {}
}
