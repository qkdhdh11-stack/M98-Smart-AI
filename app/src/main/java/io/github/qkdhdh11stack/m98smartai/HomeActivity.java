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
    private HomeBatteryPanel batteryPanel;
    private android.widget.Switch pocketToggle;
    private TextView pocketState, photoNote;
    private boolean binding;
    private LocationControls location;
    private final PocketMode.Screen listener = (status, phase, question, answer) -> {
        if (pocketState == null) return;
        boolean enabled = PocketMode.enabled(this);
        binding = true;
        pocketToggle.setChecked(enabled);
        binding = false;
        pocketState.setText(enabled ? status : "화면을 잠가도 안경으로 대화하고 촬영해.");
        pocketState.setTextColor(enabled ? Mint.GREEN : Mint.MUTED);
        if (photoNote == null) return;
        String note = "";
        boolean review = false;
        if (enabled && phase == PocketMode.IDLE && PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true)) {
            note = PocketMode.photoNote();
            review = PocketMode.photoNeedsReview();
            if (note.isEmpty() && PocketMode.READY.equals(status) && PocketPhotos.trusted(this).isEmpty()) {
                note = "잠금 중 사진 설명을 쓰려면 Wi-Fi 원본을 한 번 받아 줘.";
                review = true;
            }
        }
        photoNote.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
        photoNote.setText(note + (review ? "\n사진 설명 열기  ›" : ""));
        photoNote.setTextColor(review ? 0xffffc173 : Mint.MUTED);
        photoNote.setOnClickListener(review ? v -> openFeature(4) : null);
        photoNote.setClickable(review);
    };
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout screen=Mint.box(this,true);
        Mint.edges(this,screen,Mint.compact(this)?14:18,2);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        screen.addView(scroll,Mint.lp(-1,0,1));
        LinearLayout body=Mint.box(this,true);
        body.setPadding(0,dp(6),0,dp(14));
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        LinearLayout title=Mint.box(this,false);
        title.addView(Mint.text(this,"내 안경",25,Mint.TEXT,true),Mint.lp(0,-2,1));
        title.addView(Mint.tool(this,"help","안경 버튼 안내",v->Mint.help(this)),dp(46),dp(46));
        body.addView(title,-1,dp(56));
        LinearLayout connection=Mint.box(this,true);
        batteryPanel=new HomeBatteryPanel(this,connection);
        body.addView(connection,Mint.gap(this,-1,-2,0,6));

        LinearLayout pocket=Mint.box(this,false);
        pocket.setPadding(dp(13),dp(12),dp(12),dp(12));
        pocket.setBackground(Mint.surface(this,Mint.CARD,19));
        body.addView(pocket,Mint.gap(this,-1,-2,0,13));
        android.widget.ImageView icon=Mint.icon(this,"pocket",Mint.GREEN,23);
        icon.setBackground(Mint.round(this,Mint.SOFT,13));
        pocket.addView(icon,dp(40),dp(40));
        LinearLayout caption=Mint.box(this,true);
        caption.setPadding(dp(10),0,dp(6),0);
        pocket.addView(caption,Mint.lp(0,-2,1));
        caption.addView(Mint.text(this,"주머니 모드",16,Mint.TEXT,true));
        pocketState=Mint.text(this,"안경 연결 대기 중",12,Mint.MUTED,false);
        pocketState.setMaxLines(2);
        pocketState.setEllipsize(android.text.TextUtils.TruncateAt.END);
        caption.addView(pocketState,Mint.gap(this,-1,-2,0,3));
        pocketToggle=new android.widget.Switch(this);
        pocketToggle.setShowText(false);
        pocketToggle.setSwitchMinWidth(dp(45));
        pocketToggle.setMinHeight(dp(48));
        pocketToggle.setContentDescription("주머니 모드");
        int[][] states={{android.R.attr.state_checked},{}};
        pocketToggle.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{Mint.GREEN,Mint.HINT}));
        pocketToggle.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{0xff337c72,Mint.LINE}));
        pocket.addView(pocketToggle,-2,-2);
        pocket.setOnClickListener(v->pocketToggle.performClick());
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

        photoNote = Mint.text(this,"",13,Mint.MUTED,false);
        photoNote.setPadding(dp(14),dp(8),dp(14),dp(8));
        photoNote.setMinHeight(dp(48));
        photoNote.setVisibility(View.GONE);
        body.addView(photoNote,Mint.gap(this,-1,-2,0,2));
        addRow(body,0,4);
        addRow(body,1,3);
        LinearLayout navigation=Mint.box(this,false);
        android.widget.Button directions=Mint.action(this,"길찾기","send",false);
        directions.setOnClickListener(v->startActivity(new Intent(this,DirectionsActivity.class)));
        navigation.addView(directions,Mint.lp(0,-1,1));
        navigation.addView(new View(this),dp(11),1);
        location=new LocationControls(this);
        navigation.addView(location.button,Mint.lp(0,-1,1));
        body.addView(navigation,Mint.gap(this,-1,dp(52),0,12));
        screen.addView(Mint.nav(this,-1),-1,-2);
        setContentView(screen);
    }
    private void addRow(LinearLayout body,int first,int second) {
        LinearLayout row=Mint.box(this,false);
        body.addView(row,Mint.gap(this,-1,-2,1,12));
        addCard(row,first);
        row.addView(new View(this),dp(11),1);
        addCard(row,second);
    }
    private void addCard(LinearLayout parent,int id) {
        String[] icons={"wave","lang","","watch","camera"};
        String[] names={"AI 대화","대화 통역","","워치 전송","사진 설명"};
        String[] details={"질문하고 답변 듣기","두 언어로 대화하기","","현지어로 보여주기","안경으로 찍고 묻기"};
        int[] colors={Mint.GREEN,Mint.PEACH,0,Mint.LILAC,Mint.BLUE};
        LinearLayout card=Mint.box(this,true);
        int pad=dp(Mint.compact(this)?12:16);
        card.setPadding(pad,dp(14),pad,dp(14));
        card.setBackground(Mint.surface(this,Mint.CARD,20));
        card.setMinimumHeight(dp(Mint.compact(this)?108:122));
        card.setContentDescription(names[id]+", "+details[id]);
        card.setFocusable(true);
        card.setOnClickListener(v->openFeature(id));
        LinearLayout glyphs=Mint.box(this,false);
        glyphs.addView(Mint.icon(this,icons[id],colors[id],30),dp(31),dp(31));
        glyphs.addView(new View(this),Mint.lp(0,1,1));
        glyphs.addView(Mint.icon(this,"arrow",Mint.MUTED,17),dp(19),dp(20));
        card.addView(glyphs,-1,dp(32));
        card.addView(new View(this),Mint.lp(-1,dp(10),1));
        TextView name=Mint.text(this,names[id],18,Mint.TEXT,true);
        Mint.single(name,14,19);
        card.addView(name,-1,dp(29));
        TextView info=Mint.text(this,details[id],12,Mint.MUTED,false);
        info.setMaxLines(2);
        card.addView(info,Mint.gap(this,-1,-2,0,2));
        parent.addView(card,Mint.lp(0,-1,1));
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
        photos.setText("안경 원본으로 사진 설명");
        photos.setChecked(PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true));
        new android.app.AlertDialog.Builder(this)
                .setTitle("주머니 모드 켜기")
                .setMessage("뒷버튼이나 ‘헤이 엘리스’로 불러 줘. 뒷버튼을 다시 누르면 멈춰. ‘안경 버튼 사용법’에서 터치로 끼어들기를 켜면 답변 도중 안경을 한 번 눌러 새 질문을 할 수 있어.\n\n호출 후 안경 음성은 Gemini로 전송돼. 답변 뒤 " + VoiceEndpointDetector.FOLLOW_UP_LABEL + " 동안 다음 말을 기다려. 폰 마이크는 켜지지 않아.\n\n앞버튼을 누른 직후부터 촬영 완료 후 " + VoiceEndpointDetector.FOLLOW_UP_LABEL + " 안에 “이거 뭐야?”라고 물어봐. 설명을 요청한 사진만 3200×2400 원본으로 Gemini에 보내. 폰에는 자동 저장하지 않아. 처음엔 ‘사진 설명’에서 Wi-Fi로 한 번 받아 줘.")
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
        PocketMode.attach(listener);
        batteryPanel.resume();
        location.refresh();
        if(LocationControls.enabled(this) && PocketMode.enabled(this))PocketMode.ensure(this);
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==LocationControls.PERMISSION)location.permissionResult();
    }
    @Override protected void onPause() {
        PocketMode.detach(listener);
        batteryPanel.pause();
        super.onPause();
    }

    private void openFeature(int feature) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("feature", feature);
        startActivity(intent);
    }
}
