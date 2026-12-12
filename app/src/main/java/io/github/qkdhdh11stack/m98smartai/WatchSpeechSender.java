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
        new Thread(() -> {
            try {
                JSONObject json = new JSONObject()
                        .put("text", translated.trim())
                        .put("lang", code);
                byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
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
                    listener.completed(true, "워치에 현지어 음성 재생을 요청했어. 워치용 AI안경 앱 설치와 언어 음성팩이 필요해.");
                else listener.completed(false, "워치 메시지 전송 실패 · 워치 앱 설치 및 연결을 확인해 줘.");
            } catch (Exception e) {
                listener.completed(false, "워치 전송 오류: " + e.getClass().getSimpleName());
            }
        }, "m98-watch-speech").start();
    }
}
