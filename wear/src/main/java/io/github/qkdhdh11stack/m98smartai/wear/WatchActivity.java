package io.github.qkdhdh11stack.m98smartai.wear;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Displays the newest translated text while it is spoken by the watch. */
public final class WatchActivity extends Activity {
    private TextView translationView;
    private TextView languageView;
    private final BroadcastReceiver translationReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            showLatestTranslation();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(16, 12, 16, 12);

        TextView title = new TextView(this);
        title.setText("AI안경 · 워치7");
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        languageView = new TextView(this);
        languageView.setTextSize(13);
        languageView.setGravity(Gravity.CENTER);
        root.addView(languageView);

        ScrollView scroller = new ScrollView(this);
        translationView = new TextView(this);
        translationView.setTextSize(19);
        translationView.setGravity(Gravity.CENTER);
        translationView.setTextIsSelectable(true);
        translationView.setPadding(6, 12, 6, 12);
        scroller.addView(translationView);
        root.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1f));

        Button repeat = new Button(this);
        repeat.setText("🔊 마지막 번역 다시 말하기");
        repeat.setOnClickListener(v -> {
            if (!WatchSpeechService.repeatLast(this)) {
                translationView.setText("아직 휴대폰에서 받은 번역이 없어요.");
            }
        });
        root.addView(repeat);
        setContentView(root);
        showLatestTranslation();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(WatchSpeechService.ACTION_TRANSLATION_UPDATED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(translationReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(translationReceiver, filter);
        }
        showLatestTranslation();
    }

    @Override protected void onStop() {
        unregisterReceiver(translationReceiver);
        super.onStop();
    }

    private void showLatestTranslation() {
        String translated = getSharedPreferences(WatchSpeechService.PREFS, MODE_PRIVATE)
                .getString(WatchSpeechService.KEY_TEXT, "");
        String lang = getSharedPreferences(WatchSpeechService.PREFS, MODE_PRIVATE)
                .getString(WatchSpeechService.KEY_LANG, "");
        translationView.setText(translated.isEmpty()
                ? "휴대폰에서 번역하면 현지어 문장이 여기에 표시돼요."
                : translated);
        String name;
        switch (lang) {
            case "ja": name = "일본어"; break;
            case "en": name = "영어"; break;
            case "zh": name = "중국어"; break;
            case "vi": name = "베트남어"; break;
            case "th": name = "태국어"; break;
            default: name = "현지어 번역"; break;
        }
        languageView.setText(name);
    }
}
