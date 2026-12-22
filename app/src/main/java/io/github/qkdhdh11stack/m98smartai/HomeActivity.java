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
    private static final String PHOTO_HINT = "안경으로 찍고 묻기";
    private static final String SETUP_HINT = "잠금 중 사진 설명을 쓰려면 Wi-Fi 원본을 한 번 받아 줘.";
    private TextView pocketState, photoSubtitle;
    private LinearLayout photoCard;
    private String photoDetails = "";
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
        if (photoSubtitle == null) return;
        String note = "";
        boolean review = false;
        if (enabled && phase == PocketMode.IDLE && PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true)) {
            note = PocketMode.photoNote();
            review = PocketMode.photoNeedsReview();
            if (note.isEmpty() && PocketMode.READY.equals(status) && PocketPhotos.trusted(this).isEmpty()) {
                note = SETUP_HINT;
                review = true;
            }
        }
        // Reuse the existing subtitle. A separate note would steal height from
        // both weighted rows and move their tap targets as the status changes.
        photoDetails = note;
        photoSubtitle.setText(photoSummary(note));
        photoSubtitle.setTextColor(review ? 0xffffc173 : Mint.MUTED);
        photoCard.setContentDescription("사진 설명, " + (note.isEmpty() ? PHOTO_HINT : note));
    };

    private static String photoSummary(String note) {
        if (note.isEmpty()) return PHOTO_HINT;
        if (SETUP_HINT.equals(note)) return "Wi-Fi 등록 필요";
        int end = note.indexOf('\n');
        String reason = end < 0 ? note : note.substring(0,end);
        if (reason.contains("Wi-Fi") && reason.endsWith("연결 실패")) return "Wi-Fi 연결 실패";
        if (reason.startsWith("원본 수신 ·")) return "원본 수신 완료";
        if (reason.startsWith("새 사진 한 장")) return "새 사진 확인 필요";
        return reason.isEmpty() ? "최근 촬영 정보" : reason;
    }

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
        String[] details={"질문하고 답변 듣기","두 언어로 대화하기","","현지어로 보여주기",PHOTO_HINT};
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
        if (id == 4) {
            photoCard = card;
            photoSubtitle = info;
            info.setLines(1);
            info.setEllipsize(android.text.TextUtils.TruncateAt.END);
        } else info.setMaxLines(2);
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
        photos.setText("안경 촬영 시 자동 설명");
        photos.setChecked(PocketMode.prefs(this).getBoolean(PocketMode.PHOTO_AUTO,true));
        new android.app.AlertDialog.Builder(this)
                .setTitle("주머니 모드 켜기")
                .setMessage("뒷버튼을 한 번 누르고 시작음 뒤에 말해 줘. 한국어는 AI가 답하고 외국어는 한국어로 통역해 줘. 다시 누르면 멈춰. ‘헤이 엘리스’로 AI를 부를 수도 있어.\n\n‘AI 대화 → 안경 버튼 사용법’에서 터치로 통역을 켜면 대기 중 터치 한 번으로 한 문장씩 통역해. 잠금 중에도 원문과 번역은 ‘대화 통역 → 기록’에 남아. 온라인에서는 안경 음성을 Gemini에 보내.\n\n자동 설명을 켜면 앞버튼으로 찍은 원본을 Gemini에 보내 설명해 줘. 폰에 자동 저장하지 않아. 처음엔 ‘사진 설명’에서 Wi-Fi로 원본을 한 번 받아 줘.")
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
        if (feature == 4 && !photoDetails.isEmpty())
            intent.putExtra(MainActivity.EXTRA_PHOTO_NOTE, photoDetails);
        startActivity(intent);
    }
}
