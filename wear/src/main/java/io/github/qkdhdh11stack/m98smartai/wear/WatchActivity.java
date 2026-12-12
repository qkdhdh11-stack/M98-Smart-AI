package io.github.qkdhdh11stack.m98smartai.wear;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Simple watch UI; all playback originates from explicit phone/watch interaction. */
public final class WatchActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16, 12, 16, 12);
        TextView title = new TextView(this);
        title.setText("AI안경 · 워치7");
        title.setTextSize(19);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        TextView details = new TextView(this);
        details.setText("휴대폰 AI안경에서 번역을 전송하면 이 워치가 현지어로 말해요.");
        details.setGravity(Gravity.CENTER);
        details.setTextSize(13);
        root.addView(details);
        Button repeat = new Button(this);
        repeat.setText("마지막 번역 다시 말하기");
        repeat.setOnClickListener(v -> {
            if (!WatchSpeechService.repeatLast(this)) {
                details.setText("아직 휴대폰에서 받은 번역이 없어요.");
            }
        });
        root.addView(repeat);
        setContentView(root);
    }
}
