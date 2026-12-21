package io.github.qkdhdh11stack.m98smartai.wear;

import android.Manifest;
import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.media.AudioAttributes;
import android.provider.Settings;
import android.util.Log;

/** Watch-local arrival alert. The notification and PendingIntent never contain a sentence. */
final class WatchArrival {
    static final String OPEN = "io.github.qkdhdh11stack.m98smartai.wear.SHOW_LATEST";
    private static final String OLD_CHANNEL = "translation_arrival";
    private static final String CHANNEL = "translation_arrival_all";
    private static final String ASKED = "asked_watch_notifications";
    private static final int NOTIFICATION = 1903;
    private static final int PERMISSION = 1904;

    static void askOnce(Activity activity) {
        if (Build.VERSION.SDK_INT < 33 || activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        android.content.SharedPreferences prefs = activity.getSharedPreferences(WatchSpeechService.PREFS,Context.MODE_PRIVATE);
        if (prefs.getBoolean(ASKED,false)) return;
        prefs.edit().putBoolean(ASKED,true).apply();
        activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION);
    }

    static void clear(Context context) {
        try {
            NotificationManager manager=context.getSystemService(NotificationManager.class);
            if(manager!=null) manager.cancel(NOTIFICATION);
        } catch (RuntimeException ignored) {}
    }

    // The old app created a silent lock-only channel. Use the new all-screen
    // channel only for untouched defaults. Respect user changes on either channel.
    private static String channel(NotificationManager manager) {
        if(manager.getNotificationChannel(CHANNEL)!=null)return CHANNEL;
        NotificationChannel old=manager.getNotificationChannel(OLD_CHANNEL);
        if(old!=null && (old.hasUserSetSound() || old.hasUserSetImportance()
                || old.getImportance()!=NotificationManager.IMPORTANCE_HIGH
                || old.getSound()!=null || !old.shouldVibrate()))return OLD_CHANNEL;
        NotificationChannel channel=new NotificationChannel(CHANNEL,"번역 도착",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(Settings.System.DEFAULT_NOTIFICATION_URI,
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[]{0,180});
        manager.createNotificationChannel(channel);
        return CHANNEL;
    }

    static void settings(Activity activity) {
        try {
            NotificationManager manager=activity.getSystemService(NotificationManager.class);
            Intent page=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE,activity.getPackageName());
            if(manager!=null && manager.areNotificationsEnabled()){
                Intent detail=new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE,activity.getPackageName())
                        .putExtra(Settings.EXTRA_CHANNEL_ID,channel(manager));
                try {activity.startActivity(detail);return;} catch(android.content.ActivityNotFoundException ignored){}
            }
            activity.startActivity(page);
        } catch(RuntimeException unavailable) {
            android.widget.Toast.makeText(activity,"워치 설정에서 AI안경 알림을 확인해 주세요.",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    static void received(Context context) {
        try {
            PowerManager power=context.getSystemService(PowerManager.class);
            KeyguardManager keys=context.getSystemService(KeyguardManager.class);
            boolean interactive=power!=null && power.isInteractive();
            boolean locked=keys!=null && (keys.isKeyguardLocked() || keys.isDeviceLocked());
            boolean allowAwake=context.getSharedPreferences(WatchSpeechService.PREFS,Context.MODE_PRIVATE)
                    .getBoolean(WatchSpeechService.KEY_VIBRATE,true);
            if(interactive && !locked && !allowAwake){
                clear(context);
                return;
            }
            if (Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) return;
            NotificationManager manager=context.getSystemService(NotificationManager.class);
            if(manager==null || !manager.areNotificationsEnabled())return;
            String selected=channel(manager);
            Intent open=new Intent(context,WatchActivity.class).setAction(OPEN)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap=PendingIntent.getActivity(context,NOTIFICATION,open,
                    PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification alert=new Notification.Builder(context,selected)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("번역이 도착했어요")
                    .setContentText("눌러서 최신 번역 보기")
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setTimeoutAfter(WatchTileCard.DISPLAY_MS)
                    .setOnlyAlertOnce(false)
                    .setLocalOnly(true).setAutoCancel(true).setContentIntent(tap).build();
            manager.notify(NOTIFICATION,alert);
        } catch (RuntimeException unavailable) {
            Log.w("AIWatch","Arrival alert unavailable");
        }
    }
    private WatchArrival() {}
}
