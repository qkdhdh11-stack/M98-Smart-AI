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
    private HomeBatteryPanel batteryPanel;
    private android.widget.Switch pocketToggle;
    private TextView pocketState;
    private boolean binding;
    private final PocketMode.Screen listener = (status, phase, question, answer) -> {
        if (pocketState == null) return;
        boolean enabled = PocketMode.enabled(this);
        binding = true;
        pocketToggle.setChecked(enabled);
        binding = false;
        pocketState.setText(enabled ? status : "화면을 잠가도 안경으로 대화하고 촬영해.");
        pocketState.setTextColor(enabled ? 0xff88dfbc : 0xffb3bdcf);
    };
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

        TextView heading = new TextView(this);
        heading.setText("나만의 AI 안경");
        heading.setTextSize(27);
        heading.setTextColor(Color.rgb(235, 237, 243));
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(8));
        body.addView(heading);

        LinearLayout connection = new LinearLayout(this);
        connection.setBackground(round(Color.rgb(23, 29, 40), 18));
        LinearLayout.LayoutParams connectionParams = new LinearLayout.LayoutParams(-1, -2);
        connectionParams.topMargin = dp(12);
        connectionParams.bottomMargin = dp(8);
        body.addView(connection, connectionParams);
        batteryPanel = new HomeBatteryPanel(this, connection);
        // Read-only status. The Settings tile alone opens connection controls.
        connection.setClickable(false);
        connection.setFocusable(false);

        LinearLayout pocket = new LinearLayout(this);
        pocket.setOrientation(LinearLayout.VERTICAL);
        pocket.setPadding(dp(16),dp(6),dp(14),dp(11));
        pocket.setBackground(round(0xff162328,18));
        body.addView(pocket,new LinearLayout.LayoutParams(-1,-2));
        pocketToggle = new android.widget.Switch(this);
        pocketToggle.setText("주머니 모드");
        pocketToggle.setTextSize(17);
        pocketToggle.setTextColor(Color.WHITE);
        pocketToggle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        pocketToggle.setMinHeight(dp(44));
        pocketToggle.setThumbTintList(android.content.res.ColorStateList.valueOf(0xfff4c919));
        pocket.addView(pocketToggle,new LinearLayout.LayoutParams(-1,-2));
        pocketState = new TextView(this);
        pocketState.setTextSize(13);
        pocket.addView(pocketState);
        pocketToggle.setOnCheckedChangeListener((button, checked) -> {
            if (binding) return;
            if (!checked) {
                PocketMode.configure(this,false);
                refreshConnectionMode();
            } else {
                binding = true;
                button.setChecked(false);
                binding = false;
                enablePocket();
            }
        });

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
        recentHeading.setPadding(dp(6), dp(16), 0, dp(7));
        body.addView(recentHeading);

        recentActivityArea = new LinearLayout(this);
        recentActivityArea.setOrientation(LinearLayout.VERTICAL);
        body.addView(recentActivityArea, new LinearLayout.LayoutParams(-1, -2));
        refreshRecentActivity();
        setContentView(scroll);
    }
    private void addRow(LinearLayout parent,
            String iconA, String titleA, String detailA, int idA, int colorA,
            String iconB, String titleB, String detailB, int idB, int colorB) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(10);
        parent.addView(row, layout);
        addCard(row, iconA, titleA, detailA, idA, colorA);
        addCard(row, iconB, titleB, detailB, idB, colorB);
    }
    private void addCard(LinearLayout row, String icon, String title,
            String detail, int id, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(9), dp(10));
        card.setBackground(round(color, 20));
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription(title + ", " + detail);
        card.setOnClickListener(v -> openFeature(id));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(124), 1f);
        p.setMargins(dp(4), 0, dp(4), 0);
        row.addView(card, p);
        TextView symbol = new TextView(this);
        symbol.setText(icon);
        symbol.setTextSize(26);
        card.addView(symbol);
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(Color.rgb(232, 235, 241));
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setTextSize(16);
        name.setPadding(0, dp(7), 0, dp(3));
        card.addView(name);
        TextView caption = new TextView(this);
        caption.setText(detail);
        caption.setTextSize(11);
        caption.setTextColor(Color.rgb(165, 171, 183));
        card.addView(caption);
    }
    private void enablePocket() {
        if (PocketMode.prefs(this).getString(GlassesBackgroundService.KEY_MAC,"").isEmpty() ||
                (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            android.widget.Toast.makeText(this,"설정에서 내 안경을 먼저 연결해 줘.",android.widget.Toast.LENGTH_LONG).show();
            openFeature(6);
            return;
        }
        android.widget.CheckBox photos = new android.widget.CheckBox(this);
        photos.setPadding(dp(8),dp(8),dp(12),dp(10));
        photos.setText("안경 Wi-Fi 원본 저장 및 사진 설명");
        photos.setChecked(PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true));
        new android.app.AlertDialog.Builder(this)
                .setTitle("주머니 모드 켜기")
                .setMessage("뒷버튼이나 ‘헤이 엘리스’로 불러 줘. 뒷버튼을 다시 누르면 멈추고, 답변 중에 터치하면 새 질문을 받아.\n\n호출 후 안경 음성은 Gemini로 전송돼. 답변 뒤 5초 동안 다음 말을 기다려. 폰 마이크는 켜지지 않아.\n\n앞버튼으로 찍고 5초 안에 “이거 뭐야?”라고 물어봐. 요청이 없으면 사진만 저장해. 사진 설명에는 원본이 필요해. 처음엔 ‘AI 사진 설명’에서 Wi-Fi로 한 번 받아 줘.")
                .setView(photos)
                .setNegativeButton("취소",null)
                .setPositiveButton("켜기",(dialog,which) -> {
                    PocketMode.prefs(this).edit().putBoolean(PocketMode.PHOTO_AUTO,photos.isChecked()).apply();
                    PocketMode.configure(this,true);
                    if (!PocketMode.ensure(this)) {
                        PocketMode.configure(this,false);
                        pocketState.setText("연결을 다시 확인해 줘.");
                        return;
                    }
                    java.util.ArrayList<String> permissions = new java.util.ArrayList<>();
                    if (photos.isChecked() && Build.VERSION.SDK_INT >= 33 &&
                            checkSelfPermission(android.Manifest.permission.NEARBY_WIFI_DEVICES)
                                    != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        permissions.add(android.Manifest.permission.NEARBY_WIFI_DEVICES);
                    if (Build.VERSION.SDK_INT >= 33 &&
                            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        permissions.add(android.Manifest.permission.POST_NOTIFICATIONS);
                    if (!permissions.isEmpty()) requestPermissions(permissions.toArray(new String[0]),177);
                }).show();
    }

    private void refreshConnectionMode() {
        if (!PocketMode.prefs(this).getBoolean(GlassesBackgroundService.KEY_KEEP,true)) return;
        try { startForegroundService(new Intent(this,GlassesBackgroundService.class)); }
        catch (RuntimeException ignored) { }
    }

    @Override protected void onResume() {
        super.onResume();
        refreshRecentActivity();
        PocketMode.attach(listener);
        batteryPanel.resume();
    }

    @Override protected void onPause() {
        PocketMode.detach(listener);
        batteryPanel.pause();
        super.onPause();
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
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("feature", feature);
        startActivity(intent);
    }
}
