package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

/** Restore the user's already-enabled glasses connection after device restart. */
public final class GlassesBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent incoming) {
        String action = incoming == null ? null : incoming.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)) return;
        if (!context.getSharedPreferences(GlassesBackgroundService.PREFS,
                Context.MODE_PRIVATE).getBoolean(GlassesBackgroundService.KEY_KEEP, true))
            return;
        String address = context.getSharedPreferences(GlassesBackgroundService.PREFS,
                Context.MODE_PRIVATE).getString(GlassesBackgroundService.KEY_MAC, "");
        if (!address.matches("(?i)[a-f0-9]{2}(:[a-f0-9]{2}){5}")) return;
        if (Build.VERSION.SDK_INT >= 31 &&
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                        != PackageManager.PERMISSION_GRANTED) return;
        Intent start = new Intent(context, GlassesBackgroundService.class);
        start.putExtra(GlassesBackgroundService.EXTRA_MAC, address);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(start);
            else context.startService(start);
        } catch (RuntimeException failure) {
            Log.w("GlassesBoot", "Cannot start glasses service at boot", failure);
        }
    }
}
