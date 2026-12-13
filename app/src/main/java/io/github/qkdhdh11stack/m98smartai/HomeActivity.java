package io.github.qkdhdh11stack.m98smartai;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A simple home screen. Each tile opens a focused view in MainActivity. */
public final class HomeActivity extends Activity {
    private LinearLayout recentActivityArea;
    private TextView connectionInfoView;
    private TextView connectionDotView;
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
    private GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(9, 10, 13));
        getWindow().setNavigationBarColor(Color.rgb(9, 10, 13));
        // Dark system bars: use light status/navigation icons.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(9, 10, 13));
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() |
                        android.view.WindowInsets.Type.displayCutout());
                view.setPadding(0, bars.top, 0, bars.bottom);
            } else view.setPadding(0, insets.getSystemWindowInsetTop(),
                    0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(24), dp(20), dp(30));
        scroll.addView(body);

        TextView eyebrow = new TextView(this);
        eyebrow.setText("AI GLASSES  |  SMART ASSISTANT");
        eyebrow.setTextColor(Color.rgb(137, 159, 211));
        eyebrow.setTextSize(12);
        eyebrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        body.addView(eyebrow);

        TextView heading = new TextView(this);
        heading.setText("나만의 AI 안경");
        heading.setTextSize(30);
        heading.setTextColor(Color.rgb(235, 237, 243));
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(8));
        body.addView(heading);

        TextView desc = new TextView(this);
        desc.setText("필요할 때만 듣고, 말하고, 번역할게.");
        desc.setTextSize(14);
        desc.setTextColor(Color.rgb(160, 166, 181));
        desc.setLineSpacing(dp(3), 1f);
        body.addView(desc);

        LinearLayout connection = new LinearLayout(this);
        connection.setOrientation(LinearLayout.HORIZONTAL);
        connection.setGravity(Gravity.CENTER_VERTICAL);
        connection.setPadding(dp(16), dp(15), dp(15), dp(15));
        connection.setBackground(round(Color.rgb(23, 29, 40), 18));
        LinearLayout.LayoutParams connectionParams = new LinearLayout.LayoutParams(-1, -2);
        connectionParams.topMargin = dp(19);
        connectionParams.bottomMargin = dp(8);
        body.addView(connection, connectionParams);
        TextView connectionIcon = new TextView(this);
        connectionIcon.setText("●");
        connectionDotView = connectionIcon;
        connectionIcon.setTextColor(Color.rgb(110, 158, 231));
        connectionIcon.setTextSize(23);
        connection.addView(connectionIcon, new LinearLayout.LayoutParams(dp(34), -2));
        LinearLayout connectionText = new LinearLayout(this);
        connectionText.setOrientation(LinearLayout.VERTICAL);
        connection.addView(connectionText, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView connectionHeading = new TextView(this);
        connectionHeading.setText("내 안경");
        connectionHeading.setTextColor(Color.rgb(231, 236, 247));
        connectionHeading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        connectionHeading.setTextSize(15);
        connectionText.addView(connectionHeading);
        TextView connectionInfo = new TextView(this);
        connectionInfo.setText("연결 상태 확인 중");
        connectionInfoView = connectionInfo;
        connectionInfo.setTextSize(12);
        connectionInfo.setTextColor(Color.rgb(155, 166, 187));
        connectionText.addView(connectionInfo);
        TextView connectionArrow = new TextView(this);
        connectionArrow.setText("›");
        connectionArrow.setTextSize(28);
        connectionArrow.setTextColor(Color.rgb(155, 166, 187));
        connection.addView(connectionArrow);
        connection.setOnClickListener(v -> openFeature(6));
        connection.setClickable(true);
        connection.setFocusable(true);

        // Second approved dark layout: only the functions people actually use.
        addRow(body,
                "🎙", "AI 대화", "말하고 답변 듣기", 0, 0xFF1D2637,
                "🌐", "대화 통역", "상대방 말 번역", 1, 0xFF182B29);
        addRow(body,
                "📷", "AI 사진 설명", "사진 보고 알려주기", 4, 0xFF33232C,
                "🖼", "사진첩", "보관한 사진 보기", 7, 0xFF25283C);
        addRow(body,
                "⌚", "워치 전송", "내가 먼저 하고 싶은 말", 3, 0xFF292337,
                "⚙", "설정", "연결 · 진단", 6, 0xFF1B2A33);

        TextView recentHeading = new TextView(this);
        recentHeading.setText("최근 활동");
        recentHeading.setTextColor(Color.rgb(230, 233, 243));
        recentHeading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        recentHeading.setTextSize(16);
        recentHeading.setPadding(dp(6), dp(22), 0, dp(9));
        body.addView(recentHeading);

        recentActivityArea = new LinearLayout(this);
        recentActivityArea.setOrientation(LinearLayout.VERTICAL);
        body.addView(recentActivityArea, new LinearLayout.LayoutParams(-1, -2));
        refreshRecentActivity();
        refreshConnectionState();
        setContentView(scroll);
    }
    private void addRow(LinearLayout parent,
            String iconA, String titleA, String detailA, int idA, int colorA,
            String iconB, String titleB, String detailB, int idB, int colorB) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(12);
        parent.addView(row, layout);
        addCard(row, iconA, titleA, detailA, idA, colorA);
        addCard(row, iconB, titleB, detailB, idB, colorB);
    }
    private void addCard(LinearLayout row, String icon, String title,
            String detail, int id, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(17), dp(10), dp(12));
        card.setBackground(round(color, 20));
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription(title + ", " + detail);
        card.setOnClickListener(v -> openFeature(id));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(150), 1f);
        p.setMargins(dp(4), 0, dp(4), 0);
        row.addView(card, p);
        TextView symbol = new TextView(this);
        symbol.setText(icon);
        symbol.setTextSize(29);
        card.addView(symbol);
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(Color.rgb(232, 235, 241));
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setTextSize(16);
        name.setPadding(0, dp(10), 0, dp(4));
        card.addView(name);
        TextView caption = new TextView(this);
        caption.setText(detail);
        caption.setTextSize(11);
        caption.setTextColor(Color.rgb(165, 171, 183));
        card.addView(caption);
    }
    @Override protected void onResume() {
        super.onResume();
        refreshRecentActivity();
        refreshConnectionState();
    }

    private void refreshConnectionState() {
        if (connectionInfoView == null || connectionDotView == null) return;
        android.content.SharedPreferences preferences = getSharedPreferences(
                GlassesBackgroundService.PREFS, MODE_PRIVATE);
        String mac = preferences.getString(GlassesBackgroundService.KEY_MAC, "");
        boolean enabled = preferences.getBoolean(GlassesBackgroundService.KEY_KEEP, true);
        String state = preferences.getString(GlassesBackgroundService.KEY_STATUS, "대기");
        if (mac.isEmpty()) {
            connectionInfoView.setText("설정에서 안경을 연결해 줘");
            connectionDotView.setTextColor(Color.rgb(130, 135, 147));
        } else if (!enabled) {
            connectionInfoView.setText("자동 연결 꺼짐 · 설정에서 변경");
            connectionDotView.setTextColor(Color.rgb(130, 135, 147));
        } else {
            connectionInfoView.setText(state + " · 눌러서 설정");
            connectionDotView.setTextColor("연결됨".equals(state) ?
                    Color.rgb(88, 201, 152) : Color.rgb(110, 158, 231));
        }
    }

    private void refreshRecentActivity() {
        if (recentActivityArea == null) return;
        recentActivityArea.removeAllViews();
        String[] names = {"AI 대화", "대화 통역", "", "워치 전송",
                "AI 사진 설명", "", "설정", "사진첩"};
        android.content.SharedPreferences pref = getSharedPreferences(
                "recent_feature_history", MODE_PRIVATE);
        String saved = pref.getString("latest", "");
        if (saved.isEmpty()) {
            TextView note = new TextView(this);
            note.setText("최근 사용한 기능이 여기에 표시돼.");
            note.setTextSize(13);
            note.setTextColor(Color.rgb(151, 160, 177));
            note.setPadding(dp(14), dp(12), 0, dp(12));
            recentActivityArea.addView(note);
            return;
        }
        int shown = 0;
        for (String value : saved.split(",")) {
            if (shown >= 2) break;
            int feature;
            try { feature = Integer.parseInt(value); }
            catch (NumberFormatException ignored) { continue; }
            if (feature < 0 || feature >= names.length || names[feature].isEmpty()) continue;
            TextView recent = new TextView(this);
            recent.setText("↗  " + names[feature] + "                              ›");
            recent.setTextSize(14);
            recent.setTextColor(Color.rgb(223, 228, 238));
            recent.setPadding(dp(16), dp(12), dp(12), dp(12));
            recent.setBackground(round(Color.rgb(23, 26, 34), 12));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(6);
            recentActivityArea.addView(recent, params);
            final int id = feature;
            recent.setOnClickListener(v -> openFeature(id));
            shown++;
        }
    }

    private void openFeature(int feature) {
        if (feature != 6) {
            android.content.SharedPreferences pref = getSharedPreferences(
                    "recent_feature_history", MODE_PRIVATE);
            String prior = pref.getString("latest", "");
            java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
            ids.add(Integer.toString(feature));
            for (String id : prior.split(",")) {
                if (!id.isEmpty()) ids.add(id);
                if (ids.size() >= 2) break;
            }
            pref.edit().putString("latest", android.text.TextUtils.join(",", ids)).apply();
            refreshRecentActivity();
        }
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("feature", feature);
        startActivity(intent);
    }
}
