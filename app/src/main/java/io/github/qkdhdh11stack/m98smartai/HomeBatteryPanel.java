package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

/** A read-only, two-row status card. All network work stops when Home leaves the foreground. */
final class HomeBatteryPanel {
    private static final int GREEN = 0xff62daa6, DIM = 0xff99a8be, WHITE = 0xffedf3ff;
    private static final int WARNING = 0xffffb269;
    private final Activity home;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Row glasses, watch;
    private final TextView connection;
    private boolean visible;
    private int request;
    private boolean watchLinked, watchFresh, charging;
    private String watchState = "확인 중";
    private String watchId;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, k) -> {
        if (visible) drawRows();
    };

    HomeBatteryPanel(Activity activity, LinearLayout card) {
        home = activity;
        prefs = home.getSharedPreferences(GlassesBackgroundService.PREFS, Context.MODE_PRIVATE);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad=dp(Mint.compact(home)?12:16);
        card.setPadding(pad,dp(12),pad,dp(12));
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xff214347,0xff1e3d43,0xff172a33});
        bg.setCornerRadius(dp(22));
        card.setBackground(bg);
        LinearLayout header=Mint.box(home,false);
        connection=label(13,Mint.GREEN,true);
        connection.setMaxLines(1);
        connection.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(connection,Mint.lp(0,-2,1));
        TextView model=label(12,Mint.HINT,true);
        model.setText("M98");
        model.setLetterSpacing(.08f);
        header.addView(model);
        card.addView(header,-1,-2);
        android.widget.ImageView image=new android.widget.ImageView(home);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        image.setImageResource(R.drawable.mint_glasses);
        image.setPadding(0,dp(4),0,dp(4));
        int drawingHeight=Mint.compact(home)?98:Math.min(135,
                Math.max(110,home.getResources().getConfiguration().screenWidthDp*32/100));
        card.addView(image,-1,dp(drawingHeight));
        LinearLayout levels=Mint.box(home,false);
        card.addView(levels,-1,-2);
        glasses=new Row(levels,"안경","logo",false);
        View divider=new View(home);
        divider.setBackgroundColor(0x4879abac);
        levels.addView(divider,dp(1),dp(18));
        watch=new Row(levels,"워치","watch",true);
    }

    void resume() {
        visible = true;
        prefs.registerOnSharedPreferenceChangeListener(listener);
        watchState = "확인 중";
        watchLinked = watchFresh = charging = false;
        ensureGlassesConnection();
        drawRows();
        pollWatch();
    }

    void pause() {
        visible = false;
        ++request;
        main.removeCallbacksAndMessages(null);
        prefs.unregisterOnSharedPreferenceChangeListener(listener);
    }

    private boolean allowed() {
        return Build.VERSION.SDK_INT < 31 || home.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureGlassesConnection() {
        String mac = prefs.getString(GlassesBackgroundService.KEY_MAC, "");
        if (!allowed() || !prefs.getBoolean(GlassesBackgroundService.KEY_KEEP, true)
                || mac.isEmpty() || GlassesBackgroundService.isLinked(mac)) return;
        try {
            home.startForegroundService(new Intent(home, GlassesBackgroundService.class)
                    .putExtra(GlassesBackgroundService.EXTRA_MAC, mac));
        } catch (RuntimeException unavailable) {
            prefs.edit().putString(GlassesBackgroundService.KEY_STATUS, "설정에서 연결").apply();
        }
    }

    private void drawRows() {
        long now = System.currentTimeMillis();
        String mac = prefs.getString(GlassesBackgroundService.KEY_MAC, "");
        boolean keep = prefs.getBoolean(GlassesBackgroundService.KEY_KEEP, true);
        boolean linked = keep && allowed() && GlassesBackgroundService.isLinked(mac);
        String state = prefs.getString(GlassesBackgroundService.KEY_STATUS, "연결 대기");
        if (!allowed()) state = "권한 확인";
        else if (mac.isEmpty()) state = "연결 안 됨";
        else if (!keep) state = "자동 연결 꺼짐";
        else if (linked) state = GlassesBackgroundService.hasOutput(mac) ? "연결됨" : GlassesReconnect.AUDIO_WAIT;
        else if ("연결됨".equals(state) || GlassesReconnect.AUDIO_WAIT.equals(state)) state = "연결 확인 중";
        boolean same = !mac.isEmpty() && mac.equalsIgnoreCase(prefs.getString(DevicePower.OWNER, mac));
        int level = same ? prefs.getInt(DevicePower.PERCENT, -1) : -1;
        long time = prefs.getLong(DevicePower.TIME, 0L);
        boolean waiting = linked && !GlassesBackgroundService.hasOutput(mac);
        if (linked && !waiting && !PowerReadings.usable(level, time, now)) state = "연결됨 · 잔량 대기";
        connection.setText("●  "+state);
        connection.setTextColor(waiting ? WARNING : linked ? Mint.GREEN : Mint.HINT);
        connection.setOnClickListener(waiting ? v -> {
            try { home.startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); }
            catch (android.content.ActivityNotFoundException ignored) { }
        } : null);
        connection.setClickable(waiting);
        connection.setContentDescription(waiting ? state+" · 블루투스 설정 열기" : state);
        glasses.set(state, linked, level, time, linked && now - time < 300_000L, now);

        String storedId = prefs.getString(DevicePower.WATCH_ID, "");
        boolean useWatch = !storedId.isEmpty() && (watchId == null || watchId.equals(storedId));
        watch.set(charging && watchFresh ? "연결됨 · 충전 중" : watchState, watchLinked,
                useWatch ? prefs.getInt(DevicePower.WATCH, -1) : -1,
                prefs.getLong(DevicePower.WATCH_TIME, 0L), watchFresh && watchLinked, now);
    }

    private boolean current(int token) { return visible && token == request; }

    private void endPoll(int token, boolean connected, String status, byte[] data) {
        if (!current(token)) return;
        ++request;
        watchLinked = connected;
        watchState = status;
        int percent = PowerReadings.watch(data);
        watchFresh = PowerReadings.valid(percent);
        charging = watchFresh && data[1] == 1;
        if (watchFresh) {
            prefs.edit().putInt(DevicePower.WATCH, percent).putString(DevicePower.WATCH_ID, watchId)
                    .putLong(DevicePower.WATCH_TIME, System.currentTimeMillis()).apply();
        }
        drawRows();
    }

    private void pollWatch() {
        if (!visible) return;
        final int token = ++request;
        main.postDelayed(this::pollWatch, 60_000L);
        main.postDelayed(() -> endPoll(token, false, "연결 확인 필요", null), 15_000L);
        try {
            Wearable.getNodeClient(home).getConnectedNodes().addOnCompleteListener(nodes -> {
                if (!current(token)) return;
                if (!nodes.isSuccessful()) {
                    endPoll(token, false, "연결 확인 필요", null);
                    return;
                }
                Node selected = null;
                String previous = prefs.getString(DevicePower.WATCH_ID, "");
                for (Node candidate : nodes.getResult()) {
                    if (candidate.getId().equals(previous)) { selected = candidate; break; }
                    if (selected == null || (!selected.isNearby() && candidate.isNearby())) selected = candidate;
                }
                if (selected == null) {
                    watchId = null;
                    endPoll(token, false, "연결 안 됨", null);
                    return;
                }
                watchId = selected.getId();
                if (!watchLinked || !watchId.equals(previous)) {
                    watchLinked = true;
                    watchFresh = false;
                    watchState = "연결됨 · 잔량 확인 중";
                    drawRows();
                }
                main.postDelayed(() -> endPoll(token, true, "워치 앱 확인", null), 8000L);
                try {
                    Wearable.getMessageClient(home).sendRequest(watchId, PowerReadings.WATCH_PATH,
                            new byte[]{1}).addOnCompleteListener(reply -> {
                        if (!current(token)) return;
                        byte[] value = reply.isSuccessful() ? reply.getResult() : null;
                        endPoll(token, true, value == null ? "워치 앱 확인" :
                                PowerReadings.watch(value) < 0 ? "잔량 확인 필요" : "연결됨", value);
                    });
                } catch (RuntimeException error) { endPoll(token, true, "워치 앱 확인", null); }
            });
        } catch (RuntimeException error) { endPoll(token, false, "연결 확인 필요", null); }
    }

    private int dp(float value) {
        return Math.round(home.getResources().getDisplayMetrics().density * value);
    }

    private TextView label(float size, int color, boolean bold) {
        TextView view = new TextView(home);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setIncludeFontPadding(false);
        return view;
    }

    private final class Row {
        final TextView number=label(17,Mint.TEXT,true);
        final Meter meter=new Meter(home);
        final LinearLayout row=Mint.box(home,false);
        final String name;
        Row(LinearLayout parent,String title,String icon,boolean end) {
            name=title;
            row.setGravity((end?Gravity.END:Gravity.START)|Gravity.CENTER_VERTICAL);
            parent.addView(row,Mint.lp(0,-2,1));
            row.addView(Mint.icon(home,icon,Mint.HINT,18),dp(19),dp(24));
            TextView label=Mint.text(home,title,13,Mint.HINT,true);
            Mint.single(label,10,13);
            label.setGravity(Gravity.CENTER);
            row.addView(label,dp(34),dp(26));
            number.setGravity(Gravity.CENTER);
            Mint.single(number,11,17);
            row.addView(number,dp(Mint.compact(home)?41:46),dp(28));
            row.addView(meter,dp(23),dp(11));
            row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
        void set(String state,boolean linked,int percent,long at,boolean live,long now) {
            boolean known=PowerReadings.usable(percent,at,now);
            String value=known?percent+"%":"—";
            number.setText(value);
            number.setTextColor(!known||!live?Mint.MUTED:percent<=20?WARNING:Mint.TEXT);
            row.setContentDescription(name+", "+state+", "+(known?(live?"":"최근 측정 ")+value:"잔량 미확인"));
            row.setTooltipText(name+" · "+state+(known&&!live?" · 최근 측정값":""));
            meter.level=known?percent:-1;
            meter.tint=!known||!live?Mint.MUTED:percent<=20?WARNING:Mint.GREEN;
            meter.invalidate();
        }
    }

    private final class Meter extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int level = -1, tint = DIM;
        Meter(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float width = getWidth() - dp(4), height = getHeight();
            float border = dp(1.3f), inset = dp(2.6f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(border);
            paint.setColor(tint);
            c.drawRoundRect(border/2, border/2, width - border/2, height - border/2,
                    dp(3), dp(3), paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawRoundRect(width + dp(1), height * .3f, getWidth(), height * .7f, dp(1), dp(1), paint);
            if (level > 0) c.drawRoundRect(inset, inset, inset + (width - 2 * inset) * level / 100f,
                    height - inset, dp(1), dp(1), paint);
        }
    }
}
