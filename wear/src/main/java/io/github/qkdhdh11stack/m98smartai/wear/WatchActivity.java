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
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shows translated text prominently; speaking requires tapping the bottom button. */
public final class WatchActivity extends Activity {
    private TextView translationView;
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
        root.setPadding(8, 8, 8, 8);

        ScrollView scroller = new ScrollView(this);
        translationView = new TextView(this);
        translationView.setTextSize(28);
        translationView.setGravity(Gravity.CENTER);
        translationView.setTextIsSelectable(true);
        translationView.setPadding(6, 20, 6, 10);
        scroller.setFillViewport(true);
        scroller.addView(translationView);
        root.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1f));

        Button repeat = new Button(this);
        repeat.setText("🔊 말하기");
        repeat.setTextSize(13);
        repeat.setAllCaps(false);
        repeat.setMinHeight(40);
        repeat.setMinimumHeight(40);
        repeat.setPadding(10, 0, 10, 0);
        repeat.setOnClickListener(v -> {
            if (!WatchSpeechService.repeatLast(this)) {
                translationView.setText("아직 휴대폰에서 받은 번역이 없어요.");
            }
        });
        root.addView(repeat);

        CheckBox vibrate = new CheckBox(this);
        vibrate.setText("번역 도착 시 진동");
        vibrate.setTextSize(11);
        vibrate.setChecked(getSharedPreferences(WatchSpeechService.PREFS, MODE_PRIVATE)
                .getBoolean(WatchSpeechService.KEY_VIBRATE, false));
        vibrate.setOnCheckedChangeListener((button, checked) ->
                getSharedPreferences(WatchSpeechService.PREFS, MODE_PRIVATE)
                        .edit().putBoolean(WatchSpeechService.KEY_VIBRATE, checked).apply());
        root.addView(vibrate);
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
        translationView.setText(translated.isEmpty()
                ? "휴대폰에서 번역하면 현지어 문장이 여기에 표시돼요."
                : translated);

    }
}
