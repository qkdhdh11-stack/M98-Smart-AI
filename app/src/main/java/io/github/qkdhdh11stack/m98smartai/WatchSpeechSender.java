package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Sends only user-approved translated text to a connected Wear OS node. */
final class WatchSpeechSender {
    interface Listener {
        void completed(boolean success, String status);
    }
    static final String PATH = "/m98/translate/speak/v1";
    private final Context context;

    WatchSpeechSender(Context context) {
        this.context = context.getApplicationContext();
    }

    void speak(String translated, String code, Listener listener) {
        if (translated == null || translated.trim().isEmpty()) {
            listener.completed(false, "먼저 현지어 번역을 해 줘.");
            return;
        }
        if (!("ja".equals(code) || "en".equals(code) || "zh".equals(code)
                || "vi".equals(code) || "th".equals(code))) {
            listener.completed(false, "워치 출력 언어가 지원되지 않아.");
            return;
        }
        if (translated.trim().length() > 1600) {
            listener.completed(false, "번역문이 너무 길어. 문장을 나눠 보내 줘.");
            return;
        }
        new Thread(() -> {
            try {
                JSONObject json = new JSONObject()
                        .put("text", translated.trim())
                        .put("lang", code);
                byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
                if (bytes.length > 9000) {
                    listener.completed(false, "번역문이 너무 길어. 문장을 나눠 보내 줘.");
                    return;
                }
                List<Node> nodes = Tasks.await(Wearable.getNodeClient(context).getConnectedNodes());
                if (nodes == null || nodes.isEmpty()) {
                    listener.completed(false, "연결된 워치가 없어. Galaxy Wearable 연결 상태를 확인해 줘.");
                    return;
                }
                int success = 0;
                for (Node node : nodes) {
                    try {
                        Tasks.await(Wearable.getMessageClient(context)
                                .sendMessage(node.getId(), PATH, bytes));
                        success++;
                    } catch (Exception ignored) {
                        // Each target node may be independently unreachable.
                    }
                }
                if (success > 0)
                    listener.completed(true, "워치에 번역을 보냈어. 워치에서 ‘말하기’를 누르면 읽어 줘.");
                else listener.completed(false, "워치 메시지 전송 실패 · 워치 앱 설치 및 연결을 확인해 줘.");
            } catch (Exception e) {
                listener.completed(false, "워치 전송 오류: " + e.getClass().getSimpleName());
            }
        }, "m98-watch-speech").start();
    }
}
