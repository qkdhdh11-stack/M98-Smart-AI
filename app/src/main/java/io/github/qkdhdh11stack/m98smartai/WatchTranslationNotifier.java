package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;

/**
 * User-triggered phone notification for Galaxy Watch mirroring.
 * Notification delivery to a watch still depends on Galaxy Wearable settings.
 */
final class WatchTranslationNotifier {
    // v2: an old v1 channel can have user-modified importance which Android
    // intentionally will not let the app silently reset.
    static final String CHANNEL_ID = "m98_translation_manual_v2";
    private final Context context;
    private final NotificationManager manager;
    private int notificationId = 22049;
    private String lastFailure = "";

    WatchTranslationNotifier(Context context) {
        this.context = context.getApplicationContext();
        manager = (NotificationManager) this.context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "AI안경 번역 알림", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("워치7 미러링을 위한 사용자가 직접 요청한 한국어 번역 알림");
            manager.createNotificationChannel(channel);
        }
    }

    boolean hasPermission() {
        return Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED;
    }

    String diagnostic() {
        if (!hasPermission()) return "Android 알림 권한 미허용";
        if (manager == null) return "알림 서비스 사용 불가";
        if (!manager.areNotificationsEnabled()) return "앱 전체 알림 차단 상태";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = manager.getNotificationChannel(CHANNEL_ID);
            if (ch == null) return "번역 알림 채널을 찾을 수 없음";
            if (ch.getImportance() == NotificationManager.IMPORTANCE_NONE)
                return "번역 알림 채널이 차단됨";
            return "앱 알림 허용 · 채널 중요도 " + ch.getImportance();
        }
        return "앱 알림 허용";
    }

    boolean showTranslation(String korean) {
        lastFailure = "";
        if (korean == null || korean.trim().isEmpty()) {
            lastFailure = "번역 문장 없음";
            return false;
        }
        String state = diagnostic();
        if (!hasPermission() || manager == null || !manager.areNotificationsEnabled()
                || state.contains("차단") || state.contains("찾을 수 없음")) {
            lastFailure = state;
            return false;
        }
        String content = korean.trim();
        if (content.length() > 1600) content = content.substring(0, 1600);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("AI안경 · 한국어 번역")
                .setContentText(content)
                .setStyle(new Notification.BigTextStyle().bigText(content))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setOnlyAlertOnce(false);
        try {
            manager.notify(++notificationId, builder.build());
            return true;
        } catch (SecurityException | IllegalArgumentException e) {
            lastFailure = e.getClass().getSimpleName();
            return false;
        }
    }

    String failureReason() {
        return lastFailure.isEmpty() ? diagnostic() : lastFailure;
    }
}
