package io.github.qkdhdh11stack.m98smartai;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;
import java.io.File;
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
    private LinearLayout recentPhotoRow;
    private TextView recentPhotoNote;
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

        addRow(body,
                "🎙", "AI 대화", "야! 안경 · 질문과 답변", 0, 0xFF1D2637,
                "🌐", "대화 통역", "원문·한국어 이력", 1, 0xFF182B29);
        addRow(body,
                "📺", "실시간 통역", "TV·주변 외국어를 한국어로", 2, 0xFF32271E,
                "⌚", "워치 전송", "직전 한국말을 현지어로", 3, 0xFF292337);
        addRow(body,
                "📷", "사진 설명", "사진 촬영 · AI 분석", 4, 0xFF33232C,
                "⚙", "설정", "연결 · 계정 · 진단", 6, 0xFF1B2A33);
        TextView galleryHeading = new TextView(this);
        galleryHeading.setText("최근 사진");
        galleryHeading.setTextColor(Color.rgb(230, 233, 243));
        galleryHeading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        galleryHeading.setTextSize(17);
        galleryHeading.setPadding(dp(4), dp(22), 0, dp(8));
        body.addView(galleryHeading);

        recentPhotoRow = new LinearLayout(this);
        recentPhotoRow.setOrientation(LinearLayout.HORIZONTAL);
        recentPhotoRow.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(recentPhotoRow, new LinearLayout.LayoutParams(-1, dp(94)));
        recentPhotoNote = new TextView(this);
        recentPhotoNote.setTextColor(Color.rgb(153, 164, 184));
        recentPhotoNote.setTextSize(12);
        recentPhotoNote.setPadding(dp(5), dp(4), 0, 0);
        body.addView(recentPhotoNote);
        refreshRecentPhotos();
        refreshConnectionState();

        TextView footer = new TextView(this);
        footer.setText("설정 및 도구");
        footer.setTextColor(Color.rgb(230, 232, 239));
        footer.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        footer.setTextSize(17);
        footer.setPadding(dp(4), dp(25), 0, dp(10));
        body.addView(footer);
        LinearLayout settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.HORIZONTAL);
        settings.setGravity(Gravity.CENTER_VERTICAL);
        settings.setPadding(dp(18), dp(17), dp(18), dp(17));
        settings.setBackground(round(Color.rgb(25, 27, 33), 18));
        settings.setOnClickListener(v -> openFeature(6));
        settings.setClickable(true);
        settings.setFocusable(true);
        TextView settingsLabel = new TextView(this);
        settingsLabel.setText("⚙  고급 설정 · 진단");
        settingsLabel.setTextColor(Color.rgb(218, 222, 233));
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
        if (recentPhotoRow != null) refreshRecentPhotos();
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

    private void refreshRecentPhotos() {
        if (recentPhotoRow == null || recentPhotoNote == null) return;
        recentPhotoRow.removeAllViews();
        File directory = new File(getFilesDir(), "glasses_photos");
        File[] photos = directory.listFiles(file ->
                file.isFile() && file.getName().endsWith(".jpg"));
        if (photos == null || photos.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("📷  안경에서 받은 사진이 여기에 표시돼요.");
            empty.setTextColor(Color.rgb(166, 177, 197));
            empty.setTextSize(13f);
            empty.setGravity(Gravity.CENTER_VERTICAL);
            empty.setPadding(dp(14), 0, dp(12), 0);
            empty.setBackground(round(Color.rgb(25, 29, 39), 18));
            empty.setOnClickListener(v -> openFeature(4));
            recentPhotoRow.addView(empty, new LinearLayout.LayoutParams(-1, -1));
            recentPhotoNote.setText("사진을 수신하면 앱 안의 보관함에 저장해요.");
            return;
        }
        java.util.Arrays.sort(photos, (a, b) -> b.getName().compareTo(a.getName()));
        int count = Math.min(photos.length, 3);
        for (int i = 0; i < count; i++) {
            ImageView photo = new ImageView(this);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 8;
            Bitmap thumbnail = BitmapFactory.decodeFile(photos[i].getAbsolutePath(), opts);
            if (thumbnail != null) photo.setImageBitmap(thumbnail);
            photo.setBackground(round(Color.rgb(28, 33, 43), 14));
            photo.setClipToOutline(true);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f);
            p.setMargins(dp(4), 0, dp(4), 0);
            recentPhotoRow.addView(photo, p);
            photo.setOnClickListener(v -> openFeature(4));
        }
        recentPhotoNote.setText("저장된 사진 " + photos.length + "장 · 누르면 사진 보관함 열기");
    }

    private void openFeature(int feature) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("feature", feature);
        startActivity(intent);
    }
}
