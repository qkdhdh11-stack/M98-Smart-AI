package io.github.qkdhdh11stack.m98smartai.wear;

import android.Manifest;
import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.util.Log;

/** Watch-local arrival alert. The notification and PendingIntent never contain a sentence. */
final class WatchArrival {
    static final String OPEN = "io.github.qkdhdh11stack.m98smartai.wear.SHOW_LATEST";
    private static final String CHANNEL = "translation_arrival";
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

    static void received(Context context) {
        try {
            PowerManager power=context.getSystemService(PowerManager.class);
            KeyguardManager keys=context.getSystemService(KeyguardManager.class);
            boolean asleep=power!=null && !power.isInteractive();
            boolean locked=keys!=null && (keys.isKeyguardLocked() || keys.isDeviceLocked());
            if (!asleep && !locked) {
                clear(context);
                // The reader's vibration switch controls arrivals with the screen on.
                if (context.getSharedPreferences(WatchSpeechService.PREFS, Context.MODE_PRIVATE)
                        .getBoolean(WatchSpeechService.KEY_VIBRATE,false)) {
                    Vibrator motor=context.getSystemService(Vibrator.class);
                    if (motor!=null && motor.hasVibrator())
                        motor.vibrate(VibrationEffect.createOneShot(100,VibrationEffect.DEFAULT_AMPLITUDE));
                }
                return;
            }
            if (Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) return;
            NotificationManager manager=context.getSystemService(NotificationManager.class);
            if (manager==null || !manager.areNotificationsEnabled()) return;
            NotificationChannel channel=new NotificationChannel(CHANNEL,"잠금 화면 번역 도착",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setSound(null,null);
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0,150});
            manager.createNotificationChannel(channel);
            Intent open=new Intent(context,WatchActivity.class).setAction(OPEN)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap=PendingIntent.getActivity(context,NOTIFICATION,open,
                    PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification alert=new Notification.Builder(context,CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("번역이 도착했어요")
                    .setContentText("눌러서 최신 번역 보기")
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setTimeoutAfter(WatchTileCard.DISPLAY_MS)
                    .setLocalOnly(true).setAutoCancel(true).setContentIntent(tap).build();
            manager.notify(NOTIFICATION,alert);
        } catch (RuntimeException unavailable) {
            Log.w("AIWatch","Arrival alert unavailable");
        }
    }
    private WatchArrival() {}
}
