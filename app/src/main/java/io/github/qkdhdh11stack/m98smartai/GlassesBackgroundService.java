package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import java.util.UUID;

/**
 * The background BLE PHOTO receiver is separate from MainActivity.
 * Keep an explicit visible notification and keep only one owner of the BLE link.
 * Mic/AI interpretation is NOT activated by this service.
 * Actual BLE photo format and hardware-triggered transfer still require device tests.
 */
public final class GlassesBackgroundService extends Service {
    public static final String PREFS = "ai_glasses_background";
    public static final String KEY_MAC = "selected_mac";
    public static final String KEY_KEEP = "keep_connected";
    public static final String KEY_STATUS = "connection_state";
    public static final String EXTRA_MAC = "bluetooth_mac";
    private static final String CHANNEL = "glasses_connection";
    private static final int NOTIFICATION_ID = 1016;
    private static final UUID CONTROL = uuid("AA12");
    private static final UUID PHOTO = uuid("AA15");
    private static final UUID CCCD = uuid("2902");
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BleJpegAssembler assembler = new BleJpegAssembler();
    private final java.util.concurrent.ExecutorService saving =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile BluetoothGatt gatt;
    private boolean active;
    private int attempt;
    private String address;
    private int connectionGeneration;
    private static final long MAX_RETRY_MS = 5 * 60_000L;
    private GlassesPhotoLibrary photos;

    private void updateStatus(String status) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_STATUS, status).apply();
    }

    private static UUID uuid(String code) {
        return UUID.fromString("0000" + code.toLowerCase() + "-0000-1000-8000-00805f9b34fb");
    }

    @Override public void onCreate() {
        super.onCreate();
        photos = new GlassesPhotoLibrary(this);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "AI 안경 연결 유지", NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_KEEP, true)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String requested = intent == null ? null : intent.getStringExtra(EXTRA_MAC);
        if (requested == null || requested.isEmpty()) requested =
                getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_MAC, "");
        if (requested == null || !requested.matches("(?i)[a-f0-9]{2}(:[a-f0-9]{2}){5}")) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (active && requested.equals(address) && gatt != null)
            return START_STICKY;
        if (gatt != null) {
            close(gatt);
            gatt = null;
        }
        address = requested;
        attempt = 0;
        active = true;
        updateStatus("연결 중");
        Intent open = new Intent(this, HomeActivity.class);
        PendingIntent click = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ?
                new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification notice = builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("AI 안경 · 사진 자동 수신 대기")
                .setContentText("안경 연결을 유지합니다. 알림을 누르면 앱이 열려요.")
                .setContentIntent(click).setOngoing(true).build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notice,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } else startForeground(NOTIFICATION_ID, notice);
        } catch (Exception exception) {
            Log.w("GlassesBackground", "Foreground notification unavailable", exception);
            stopSelf();
            return START_NOT_STICKY;
        }
        int token = ++connectionGeneration;
        handler.postDelayed(() -> connect(token), 800L);
        return START_STICKY;
    }

    private boolean hasPermission() {
        return Build.VERSION.SDK_INT < 31 ||
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private void connect(int token) {
        if (!active || token != connectionGeneration) return;
        if (!hasPermission()) { reconnect(); return; }
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            reconnect();
            return;
        }
        try {
            BluetoothDevice device = adapter.getRemoteDevice(address);
            // autoConnect lets Android wait for the paired glasses to be in BLE range.
            BluetoothGatt next = device.connectGatt(this, true, callback,
                    BluetoothDevice.TRANSPORT_LE);
            if (next == null) reconnect();
            else gatt = next;
        } catch (Exception error) {
            Log.w("GlassesBackground", "BLE connection attempt failed", error);
            reconnect();
        }
    }

    private void reconnect() {
        if (!active) return;
        updateStatus("재연결 대기");
        attempt = Math.min(attempt + 1, 16);
        int token = ++connectionGeneration;
        // Back off gradually, but keep listening for the glasses after a reboot.
        // A user can switch this off from Settings; do not poll the microphone.
        long delay = Math.min(MAX_RETRY_MS, 2000L * (1L << Math.min(attempt - 1, 8)));
        handler.postDelayed(() -> connect(token), delay);
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt current,
                int status, int state) {
            // Some handsets deliver the connection callback immediately, before
            // connectGatt returns; serialize state handling on the main handler.
            handler.post(() -> {
                if (!active || current != gatt) { close(current); return; }
                if (status == BluetoothGatt.GATT_SUCCESS &&
                        state == BluetoothProfile.STATE_CONNECTED) {
                    updateStatus("연결됨");
                    attempt = 0;
                    try { if (hasPermission()) current.discoverServices(); }
                    catch (SecurityException ignored) {
                        close(current);
                        gatt = null;
                        reconnect();
                    }
                } else {
                    close(current);
                    if (gatt == current) gatt = null;
                    reconnect();
                }
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt current, int status) {
            if (!active || current != gatt || status != BluetoothGatt.GATT_SUCCESS) return;
            BluetoothGattService service = current.getService(CONTROL);
            BluetoothGattCharacteristic characteristic = service == null ?
                    null : service.getCharacteristic(PHOTO);
            if (characteristic == null || !hasPermission()) return;
            try {
                if (!current.setCharacteristicNotification(characteristic, true)) return;
                BluetoothGattDescriptor desc = characteristic.getDescriptor(CCCD);
                if (desc != null) {
                    if (Build.VERSION.SDK_INT >= 33)
                        current.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    else {
                        desc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                        current.writeDescriptor(desc);
                    }
                }
            } catch (SecurityException ignored) { }
        }
        @Override public void onCharacteristicChanged(BluetoothGatt current,
                BluetoothGattCharacteristic characteristic, byte[] value) {
            receive(current, characteristic.getUuid(), value);
        }
        @Override @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt current,
                BluetoothGattCharacteristic characteristic) {
            receive(current, characteristic.getUuid(), characteristic.getValue());
        }
    };

    private void receive(BluetoothGatt current, UUID source, byte[] bytes) {
        if (!active || current != gatt || !PHOTO.equals(source) ||
                bytes == null || bytes.length < 5) return;
        BleJpegAssembler.Result image = assembler.accept(bytes);
        if (image != null) {
            byte[] original = image.jpeg;
            saving.execute(() -> {
                try { photos.save(original); }
                catch (Exception e) {
                    Log.w("GlassesBackground", "Photo save failed", e);
                }
            });
        }
    }

    private void close(BluetoothGatt current) {
        if (current == null) return;
        try { if (hasPermission()) current.disconnect(); }
        catch (Exception ignored) { }
        current.close();
    }

    @Override public void onDestroy() {
        active = false;
        updateStatus("대기");
        ++connectionGeneration;
        handler.removeCallbacksAndMessages(null);
        close(gatt);
        gatt = null;
        saving.shutdown();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
