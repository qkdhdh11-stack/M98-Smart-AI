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
        getWindow().setStatusBarColor(Color.rgb(248, 250, 254));
        getWindow().setNavigationBarColor(Color.rgb(248, 250, 254));
        if (Build.VERSION.SDK_INT >= 23)
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(248, 250, 254));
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
        eyebrow.setTextColor(Color.rgb(79, 111, 175));
        eyebrow.setTextSize(12);
        eyebrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        body.addView(eyebrow);

        TextView heading = new TextView(this);
        heading.setText("나만의 AI 안경");
        heading.setTextSize(30);
        heading.setTextColor(Color.rgb(29, 44, 70));
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(8));
        body.addView(heading);

        TextView desc = new TextView(this);
        desc.setText("원하는 기능을 선택해 줘.\n필요할 때만 듣고, 말하고, 번역할게.");
        desc.setTextSize(14);
        desc.setTextColor(Color.rgb(108, 121, 139));
        desc.setLineSpacing(dp(3), 1f);
        body.addView(desc);

        addRow(body,
                "🎙", "AI 대화", "야! 안경 · 질문과 답변", 0, 0xFFE7EDFF,
                "🌐", "대화 통역", "원문·한국어 이력", 1, 0xFFE4F5EF);
        addRow(body,
                "📺", "실시간 통역", "TV·주변 외국어를 한국어로", 2, 0xFFFFEFDF,
                "⌚", "워치 전송", "직전 한국말을 현지어로", 3, 0xFFF0EAFB);
        addRow(body,
                "📷", "사진 설명", "이게 뭐야? · 사물 알아보기", 4, 0xFFFFE8EF,
                "🔗", "안경 연결", "연결 상태 · 블루투스", 5, 0xFFE5F3FB);
        TextView footer = new TextView(this);
        footer.setText("설정 및 도구");
        footer.setTextColor(Color.rgb(35, 51, 79));
        footer.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        footer.setTextSize(17);
        footer.setPadding(dp(4), dp(25), 0, dp(10));
        body.addView(footer);
        LinearLayout settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.HORIZONTAL);
        settings.setGravity(Gravity.CENTER_VERTICAL);
        settings.setPadding(dp(18), dp(17), dp(18), dp(17));
        settings.setBackground(round(Color.WHITE, 18));
        settings.setOnClickListener(v -> openFeature(6));
        settings.setClickable(true);
        settings.setFocusable(true);
        TextView settingsLabel = new TextView(this);
        settingsLabel.setText("⚙  AI 설정 · 스피커 · 진단");
        settingsLabel.setTextColor(Color.rgb(43, 58, 85));
        settingsLabel.setTextSize(16);
        settings.addView(settingsLabel);
        body.addView(settings, new LinearLayout.LayoutParams(-1, -2));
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
        name.setTextColor(Color.rgb(30, 45, 74));
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setTextSize(16);
        name.setPadding(0, dp(10), 0, dp(4));
        card.addView(name);
        TextView caption = new TextView(this);
        caption.setText(detail);
        caption.setTextSize(11);
        caption.setTextColor(Color.rgb(87, 103, 126));
        card.addView(caption);
    }
    private void openFeature(int feature) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("feature", feature);
        startActivity(intent);
    }
}
