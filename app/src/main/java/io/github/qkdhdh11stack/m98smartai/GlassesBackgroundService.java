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

/** One connected-device service owns the paired BLE link. Pocket dialogue requires opt-in. */
public final class GlassesBackgroundService extends Service implements PocketSession.Host {
    public static final String PREFS = "ai_glasses_background";
    public static final String KEY_MAC = "selected_mac";
    public static final String KEY_KEEP = "keep_connected";
    public static final String KEY_STATUS = "connection_state";
    public static final String EXTRA_MAC = "bluetooth_mac";
    private static final String CHANNEL = "glasses_connection";
    private static final int NOTIFICATION_ID = 1016;
    private static final UUID CONTROL = uuid("AA12");
    private static final UUID PHOTO = uuid("AA15");
    private static final UUID AUDIO = uuid("AA14");
    private static final UUID CCCD = uuid("2902");
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BleJpegAssembler assembler = new BleJpegAssembler();
    private final java.util.ArrayDeque<BluetoothGattDescriptor> pendingSubscriptions =
            new java.util.ArrayDeque<>();
    private final java.util.concurrent.ExecutorService saving =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile BluetoothGatt gatt;
    private volatile boolean active;
    private static volatile String connectedMac;
    static boolean isLinked(String mac) {
        return mac != null && !mac.isEmpty() && mac.equalsIgnoreCase(connectedMac);
    }
    private int attempt;
    private String address;
    private int connectionGeneration;
    private static final long MAX_RETRY_MS = 5 * 60_000L;
    private GlassesPhotoLibrary photos;
    private static final String ACTION_STOP = "m98.pocket.STOP";
    private static final String ACTION_OFF = "m98.pocket.OFF";
    private static final UUID WRITE = uuid("AA13");
    private BluetoothGattCharacteristic writer;
    private boolean subscribed, audioReady;
    private volatile PocketSession pocket;
    private PocketPhotos transfer;
    private String notificationState;
    private boolean notificationBusy, notificationPocket;
    static volatile boolean locationReady;
    private void promote(boolean visible) {
        int flags=android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
        boolean permit=armed() && LocationControls.enabled(this) &&
                (visible || locationReady);
        String label=notificationState==null?"안경 연결 대기 중":notificationState;
        locationReady=false;
        if(Build.VERSION.SDK_INT>=29 && permit) {
            try {
                locationReady=true;
                startForeground(NOTIFICATION_ID,notification(label,notificationBusy),flags |
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
                return;
            } catch(RuntimeException denied){ locationReady=false; }
        }
        if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION_ID,notification(label,notificationBusy),flags);
        else {
            startForeground(NOTIFICATION_ID,notification(label,notificationBusy));
            locationReady=permit;
        }
    }
    private final android.content.BroadcastReceiver audioLost = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (pocket != null) pocket.stop();
        }
    };

    private boolean armed() {
        return active && address != null && address.equalsIgnoreCase(PocketMode.prefs(this)
                .getString(PocketMode.DEVICE,"")) && PocketMode.enabled(this);
    }

    private void applyMode() {
        if (!armed() || !subscribed || writer == null || !audioReady) {
            releasePocket();
            String hint = !armed() ? PocketMode.OFF :
                    subscribed ? "안경 버튼 신호 연결 실패" : "안경 연결 대기 중";
            PocketMode.changed(null,hint);
            state(hint,false);
            return;
        }
        if (pocket == null) {
            pocket = new PocketSession(this,this);
            pocket.ready();
        }
    }
    private void releasePocket() {
        if (transfer != null) transfer.cancel();
        if (pocket != null) { pocket.close(); pocket = null; }
        PocketMode.changed(null, PocketMode.enabled(this) ? "안경 연결 대기 중" : PocketMode.OFF);
    }
    private void resetLink() {
        releasePocket();
        writer = null;
        pendingMtu = null;
        audioReady = subscribed = false;
        pendingSubscriptions.clear();
        assembler.reset();
    }
    private PendingIntent action(String name, int id) {
        Intent intent = new Intent(this,GlassesBackgroundService.class).setAction(name);
        return PendingIntent.getService(this,id,intent,PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private Notification notification(String label, boolean busy) {
        boolean enabled = armed();
        Intent open = new Intent(this,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent click = PendingIntent.getActivity(this,1,open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(enabled ? (locationReady?"AI 안경 · 주머니 모드 · 위치 요청 가능":"AI 안경 · 주머니 모드") : "AI 안경 · 연결 유지")
                .setContentText(enabled ? label : "안경 연결과 사진 수신 대기")
                .setShowWhen(false).setOnlyAlertOnce(true).setContentIntent(click)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true);
        if (enabled && busy) b.addAction(new Notification.Action.Builder(
                android.R.drawable.ic_media_pause,"AI 중지",action(ACTION_STOP,2)).build());
        if (enabled) b.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
                "주머니 모드 끄기",action(ACTION_OFF,3)).build());
        return b.build();
    }
    @Override public void state(String label, boolean busy) {
        if (!active || (label.equals(notificationState) && busy == notificationBusy && armed() == notificationPocket)) return;
        notificationState = label;
        notificationBusy = busy;
        notificationPocket = armed();
        try { getSystemService(NotificationManager.class).notify(NOTIFICATION_ID,notification(label,busy)); }
        catch (RuntimeException ignored) {}
    }
    @Override public void resetCamera() { assembler.reset(); }
    @Override public void shutterObserved() { assembler.reset(); transfer.shutter(); }
    @Override public void cancelTransfer() { if (transfer != null) transfer.cancel(); }
    @Override public void voiceFinished() { transfer.voiceFinished(); }
    boolean idleForPhoto() {
        return pocket != null && armed() &&
                (pocket.phase == PocketMode.IDLE || pocket.waitingForOriginal());
    }
    boolean photoMic() { return pocket != null && pocket.takingPhotoCommand(); }
    void photoResult(byte[] data,boolean matched) {
        if (pocket != null) pocket.photoResult(data,matched);
    }
    void photoState(String label) { if (pocket != null) pocket.photoStatus(label); }

    @Override public boolean write(int command, int value) {
        if (!((command == 0x57 || command == 0x56) && value == 0 ||
                command == 0x22 && value == 0x31 || command == 0x39 && value == 0x30)) return false;
        return queueWrite(new byte[]{(byte)0xab,0x55,0,3,(byte)command,(byte)value,(byte)(command+value)});
    }
    void endPhotoNetwork() {
        queueWrite(new byte[]{(byte)0xab,0x55,0,4,0x44,0x30,1,0x75});
    }
    @SuppressWarnings("deprecation")
    private boolean queueWrite(byte[] packet) {
        BluetoothGatt target = gatt;
        BluetoothGattCharacteristic c = writer;
        if (target == null || c == null || !hasPermission()) return false;
        try {
            if (Build.VERSION.SDK_INT >= 33) return target.writeCharacteristic(c,packet,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS;
            c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            return c.setValue(packet) && target.writeCharacteristic(c);
        } catch (RuntimeException failure) { return false; }
    }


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
        transfer = new PocketPhotos(this,photos,saving);
        android.content.IntentFilter filter = new android.content.IntentFilter(
                android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(audioLost,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(audioLost,filter);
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
        String op = intent == null ? null : intent.getAction();
        if (ACTION_OFF.equals(op)) PocketMode.configure(this,false);
        if (ACTION_STOP.equals(op) && pocket != null) pocket.stop();
        String requested = intent == null ? null : intent.getStringExtra(EXTRA_MAC);
        if (requested == null || requested.isEmpty()) requested =
                getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_MAC, "");
        if (requested == null || !requested.matches("(?i)[a-f0-9]{2}(:[a-f0-9]{2}){5}")) {
            stopSelf();
            return START_NOT_STICKY;
        }
        boolean visible=intent!=null && intent.getBooleanExtra(LocationControls.VISIBLE,false);
        if (active && requested.equals(address)) {
            if(visible || (locationReady && (!armed() || !LocationControls.enabled(this)))) {
                try { promote(visible); } catch(RuntimeException denied){locationReady=false;}
            }
            if (subscribed && armed() && !audioReady) {
                close(gatt);
                gatt = null;
                reconnect();
                return START_STICKY;
            }
            applyMode();
            return START_STICKY;
        }
        resetLink();
        if (gatt != null) {
            pendingSubscriptions.clear();
            close(gatt);
            gatt = null;
        }
        connectedMac = null;
        address = requested;
        attempt = 0;
        active = true;
        updateStatus("연결 중");
        try {
            promote(visible);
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
        resetLink();
        connectedMac = null;
        state("안경 재연결 대기",false);
        updateStatus("재연결 대기");
        attempt = Math.min(attempt + 1, 16);
        int token = ++connectionGeneration;
        // Back off gradually, but keep listening for the glasses after a reboot.
        // A user can switch this off from Settings; do not poll the microphone.
        long delay = Math.min(MAX_RETRY_MS, 2000L * (1L << Math.min(attempt - 1, 8)));
        handler.postDelayed(() -> connect(token), delay);
    }

    private BluetoothGatt pendingMtu;

    private void discoverOnce(BluetoothGatt current) {
        if (!active || current != gatt || pendingMtu != current) return;
        pendingMtu = null;
        try {
            if (hasPermission() && current.discoverServices()) return;
        } catch (SecurityException ignored) { }
        close(current);
        gatt = null;
        reconnect();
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
                    updateStatus("안경 신호 확인 중");
                    assembler.reset();
                    pendingMtu = current;
                    final int token = connectionGeneration;
                    handler.postDelayed(() -> {
                        if (active && current == gatt && token == connectionGeneration && !subscribed) {
                            close(current); gatt = null; reconnect();
                        }
                    },12000L);
                    try {
                        if (hasPermission() && current.requestMtu(517)) {
                            handler.postDelayed(() -> discoverOnce(current), 1800L);
                        } else discoverOnce(current);
                    } catch (RuntimeException ignored) { discoverOnce(current); }
                } else {
                    close(current);
                    if (gatt == current) gatt = null;
                    reconnect();
                }
            });
        }
        @Override public void onMtuChanged(BluetoothGatt current, int mtu, int status) {
            handler.post(() -> discoverOnce(current));
        }

        @Override public void onServicesDiscovered(BluetoothGatt current, int status) {
            handler.post(() -> subscribe(current,status));
        }
        private void subscribe(BluetoothGatt current,int status) {
            if (!active || current != gatt || status != BluetoothGatt.GATT_SUCCESS) return;
            BluetoothGattService service = current.getService(CONTROL);
            if (service == null || !hasPermission()) return;
            pendingSubscriptions.clear();
            writer = service.getCharacteristic(WRITE);
            // AA14 carries commands and audio in addition to battery, AA15 carries photos.
            for (UUID type : new UUID[]{AUDIO, PHOTO}) {
                BluetoothGattCharacteristic characteristic = service.getCharacteristic(type);
                if (characteristic == null) continue;
                try {
                    if (!current.setCharacteristicNotification(characteristic, true)) continue;
                    BluetoothGattDescriptor descriptor = characteristic.getDescriptor(CCCD);
                    if (descriptor != null) pendingSubscriptions.add(descriptor);
                } catch (SecurityException ignored) { }
            }
            BluetoothGattCharacteristic battery = DevicePower.characteristic(current);
            if (battery != null && (battery.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                try {
                    BluetoothGattDescriptor cccd = battery.getDescriptor(CCCD);
                    if (cccd != null && current.setCharacteristicNotification(battery, true))
                        pendingSubscriptions.add(cccd);
                } catch (SecurityException ignored) { }
            }
            enableNextSubscription(current);
        }

        @Override public void onCharacteristicRead(BluetoothGatt current,
                BluetoothGattCharacteristic c, byte[] value, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS && DevicePower.LEVEL.equals(c.getUuid()))
                receive(current, c.getUuid(), value);
        }
        @Override @SuppressWarnings("deprecation")
        public void onCharacteristicRead(BluetoothGatt current, BluetoothGattCharacteristic c, int status) {
            if (Build.VERSION.SDK_INT < 33) onCharacteristicRead(current, c, c.getValue(), status);
        }

        @Override public void onDescriptorWrite(BluetoothGatt current,
                BluetoothGattDescriptor descriptor, int status) {
            handler.post(() -> {
                if (active && current == gatt) {
                    if (AUDIO.equals(descriptor.getCharacteristic().getUuid()))
                        audioReady = status == BluetoothGatt.GATT_SUCCESS;
                    enableNextSubscription(current);
                }
            });
        }
        @Override public void onCharacteristicChanged(BluetoothGatt current,
                BluetoothGattCharacteristic characteristic, byte[] value) {
            receive(current, characteristic.getUuid(), value);
        }
        @Override @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt current,
                BluetoothGattCharacteristic characteristic) {
            if (Build.VERSION.SDK_INT < 33)
                receive(current, characteristic.getUuid(), characteristic.getValue());
        }
    };

    @SuppressWarnings("deprecation")
    private void enableNextSubscription(BluetoothGatt current) {
        if (!active || current != gatt || !hasPermission()) return;
        BluetoothGattDescriptor next = pendingSubscriptions.poll();
        if (next == null) {
            if (!audioReady && armed()) { close(current); gatt = null; reconnect(); return; }
            connectedMac = address;
            attempt = 0;
            subscribed = true;
            updateStatus("연결됨");
            DevicePower.readAfterSubscriptions(current);
            applyMode();
            return;
        }
        boolean started = false;
        try {
            if (Build.VERSION.SDK_INT >= 33)
                started = current.writeDescriptor(next,
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                        android.bluetooth.BluetoothStatusCodes.SUCCESS;
            else {
                next.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                started = current.writeDescriptor(next);
            }
        } catch (Exception ignored) { }
        if (!started) handler.post(() -> enableNextSubscription(current));
    }

    private void receive(BluetoothGatt current, UUID source, byte[] bytes) {
        if (!active || current != gatt || bytes == null) return;
        // Serialize control, voice, battery and photo notifications in arrival order.
        if (bytes.length > 1024) return;
        if (AUDIO.equals(source) && bytes.length > 4 && bytes[4] == 0x46 && pocket == null) return;
        byte[] value = bytes.clone();
        handler.post(() -> {
            if (!active || current != gatt) return;
            if (DevicePower.LEVEL.equals(source)) {
                DevicePower.record(this,current,PowerReadings.standard(value));
                return;
            }
            if (AUDIO.equals(source)) {
                if (value.length < 5) return;
                int kind = value[4] & 255;
                if (kind == 0x53) DevicePower.record(this,current,PowerReadings.m98(value));
                else if (pocket != null && armed()) {
                    if (kind == 0x46) pocket.packet(value);
                    else if (kind == 0x25) transfer.announced(OriginalPhoto.mediaSsid(value));
                    else {
                        if (pocket.phase == PocketMode.SPEAKING) pocket.signals.control(value);
                        GlassesControls.Event event = GlassesControls.parse(value);
                        if (event == GlassesControls.Event.CAPTURE_ACK) transfer.acknowledge();
                        if (event == GlassesControls.Event.CAPTURE_DONE) transfer.written();
                        pocket.event(event);
                    }
                }
                return;
            }
            if (!PHOTO.equals(source) || value.length < 5) return;
            BleJpegAssembler.Result image = assembler.accept(value);
            if (image == null || !OriginalPhoto.complete(image.jpeg)) return;
            if (pocket != null && armed()) pocket.image(image.jpeg);
            if (OriginalPhoto.fullSize(image.width,image.height)) {
                transfer.bleOriginal(image.jpeg);
            } else if (pocket != null) transfer.written();
        });
    }

    private void close(BluetoothGatt current) {
        if (current == null) return;
        try { if (hasPermission()) current.disconnect(); }
        catch (Exception ignored) { }
        current.close();
    }

    @Override public void onDestroy() {
        locationReady=false;
        active = false;
        resetLink();
        try { unregisterReceiver(audioLost); } catch (RuntimeException ignored) {}
        connectedMac = null;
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
