package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * Optional phone notification for translated Korean text.
 * Galaxy Watch7 can display it if Samsung wearable notification mirroring
 * is enabled by the user. No direct Wear OS connection and no watch TTS.
 * Only posts after explicit user tap, never on automatic ASR or translation.
 */
final class WatchTranslationNotifier {
    static final String CHANNEL_ID = "m98_translation_manual_v1";
    private final Context context;
    private final NotificationManager manager;

    WatchTranslationNotifier(Context context) {
        this.context = context.getApplicationContext();
        manager = (NotificationManager)this.context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "워치 번역 알림", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("사용자가 직접 선택한 번역만 워치 미러링용 알림으로 표시");
            manager.createNotificationChannel(channel);
        }
    }

    boolean hasPermission() {
        return Build.VERSION.SDK_INT < 33 ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED;
    }

    boolean showTranslation(String korean) {
        if (!hasPermission() || manager == null || korean == null ||
                korean.trim().isEmpty()) return false;
        String content = korean.trim();
        if (content.length() > 1600) content = content.substring(0, 1600);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ?
                new Notification.Builder(context, CHANNEL_ID) : new Notification.Builder(context);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("재훈이안경 · 한국어 번역")
                .setContentText(content)
                .setStyle(new Notification.BigTextStyle().bigText(content))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setOnlyAlertOnce(true);
        manager.notify(22049, builder.build());
        return true;
    }
}
