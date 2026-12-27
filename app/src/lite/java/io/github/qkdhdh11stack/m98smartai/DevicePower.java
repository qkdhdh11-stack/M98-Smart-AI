package io.github.qkdhdh11stack.m98smartai;

import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.UUID;

/** Shared by the active screen and the existing BLE connection service. */
final class DevicePower {
    static final UUID SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    static final UUID LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    static final String PERCENT = "glasses_battery";
    static final String TIME = "glasses_battery_measured_at";
    static final String OWNER = "glasses_battery_owner";
    static final String WATCH = "watch_percent";
    static final String WATCH_TIME = "watch_measured_at";
    static final String WATCH_ID = "watch_battery_owner";
    private DevicePower() {}

    static BluetoothGattCharacteristic characteristic(BluetoothGatt device) {
        BluetoothGattService service = device.getService(SERVICE);
        return service == null ? null : service.getCharacteristic(LEVEL);
    }

    static void readAfterSubscriptions(BluetoothGatt device) {
        try {
            BluetoothGattCharacteristic c = characteristic(device);
            if (c != null && (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0)
                device.readCharacteristic(c);
        } catch (SecurityException ignored) { }
    }

    static void record(Context context, BluetoothGatt device, int percent) {
        if (device == null || !PowerReadings.valid(percent)) return;
        SharedPreferences prefs = context.getSharedPreferences(GlassesBackgroundService.PREFS, Context.MODE_PRIVATE);
        String mac = device.getDevice().getAddress();
        if (!mac.equalsIgnoreCase(prefs.getString(GlassesBackgroundService.KEY_MAC, ""))) return;
        prefs.edit().putString(OWNER, mac).putInt(PERCENT, percent)
                .putLong(TIME, System.currentTimeMillis()).apply();
    }
}

