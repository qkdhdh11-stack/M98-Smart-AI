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
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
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
    private volatile BluetoothGatt gatt;
    private volatile boolean active;
    private static volatile String connectedMac;
    static boolean isLinked(String mac) {
        return mac != null && !mac.isEmpty() && mac.equalsIgnoreCase(connectedMac);
    }
    private int attempt;
    private String address;
    private int connectionGeneration;
    private boolean linkUp, discovering, radioListener, outputListener;
    private BluetoothGattDescriptor pendingDescriptor;
    private AudioManager audio;
    private String deviceName;
    private boolean mediaAvailable;
    private static volatile String audioMac;
    static boolean hasOutput(String mac) {
        return isLinked(mac) && mac.equalsIgnoreCase(audioMac);
    }
    @Override public boolean glassesAudio() {
        return mediaAvailable && hasOutput(address) && selectedOutput();
    }
    private static final String ACTION_STOP = "m98.pocket.STOP";
    private static final String ACTION_OFF = "m98.pocket.OFF";
    private static final UUID WRITE = uuid("AA13");
    private BluetoothGattCharacteristic writer;
    private boolean subscribed, audioReady, photoReady;
    private int photoRetries;
    boolean photoReady() { return photoReady; }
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
            handler.postDelayed(GlassesBackgroundService.this::refreshAudio,350L);
        }
    };

    private final AudioDeviceCallback outputs = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) { refreshAudio(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) { refreshAudio(); }
    };

    private boolean selectedOutput() {
        if (audio == null || !hasPermission()) return false;
        try {
            for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int type = device.getType();
                if (type != AudioDeviceInfo.TYPE_BLUETOOTH_A2DP &&
                        type != AudioDeviceInfo.TYPE_BLE_HEADSET) continue;
                String mac = Build.VERSION.SDK_INT >= 28 ? device.getAddress() : "";
                if (GlassesReconnect.sameOutput(address,mac,deviceName,
                        String.valueOf(device.getProductName()))) return true;
            }
        } catch (RuntimeException unavailable) { }
        return false;
    }

    private void refreshAudio() {
        if (!selected()) return;
        boolean linked = selectedOutput();
        if (mediaAvailable == linked) return;
        mediaAvailable = linked;
        if (subscribed) {
            publishLink();
            if (pocket != null) {
                if (!linked && pocket.phase!=PocketMode.IDLE) pocket.stop();
                pocket.ready();
            }
        } else if (linked && !linkUp) {
            // If Android restored media before BLE, give the existing registration
            // time to finish, then replace it once if it never reports a connection.
            if (gatt == null) schedule(0);
            else {
                int token=connectionGeneration;
                handler.postDelayed(() -> {
                    if (token==connectionGeneration && selected() && mediaAvailable && !linkUp) {
                        dropClient();
                        schedule(0);
                    }
                },GlassesReconnect.RETURN_GRACE_MS);
            }
        }
    }

    private void publishLink() {
        connectedMac=address;
        audioMac=mediaAvailable ? address : null;
        updateStatus(mediaAvailable ? "연결됨" : GlassesReconnect.AUDIO_WAIT);
    }

    private boolean selected() {
        if (!active || address==null) return false;
        android.content.SharedPreferences prefs=PocketMode.prefs(this);
        return prefs.getBoolean(KEY_KEEP,true) && address.equalsIgnoreCase(prefs.getString(KEY_MAC,""));
    }

    private BluetoothAdapter adapter() {
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        return manager == null ? null : manager.getAdapter();
    }

    private final android.content.BroadcastReceiver radio = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction()) || !selected()) return;
            try {
                // Check the adapter directly. Never accept addresses or state from the sender.
                BluetoothAdapter bt=adapter();
                if (bt==null || !bt.isEnabled()) radioOff();
                else if (gatt==null && hasPermission()) { attempt=0; schedule(0); }
            } catch (SecurityException denied) { radioOff(); }
        }
    };

    private void radioOff() {
        dropClient();
        mediaAvailable=false;
        waiting(hasPermission() ? GlassesReconnect.RADIO_OFF : "블루투스 권한 확인");
        if (!radioListener && hasPermission()) schedule(60000L);
    }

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
        ++connectionGeneration;
        linkUp = discovering = false;
        pendingDescriptor = null;
        connectedMac = audioMac = null;
        releasePocket();
        writer = null;
        pendingMtu = null;
        photoRetries = 0;
        photoReady = audioReady = subscribed = false;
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
    @Override public void shutterObserved(boolean frontButton) { assembler.reset(); transfer.shutter(frontButton); }
    @Override public void cancelTransfer() { if (transfer != null) transfer.cancel(); }
    boolean descriptionRequested() {
        return pocket != null && armed() && pocket.waitingForPhoto() && pocket.phase == PocketMode.PHOTO;
    }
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
        if (!linkUp || !subscribed || target == null || c == null || !hasPermission()) return false;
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
        transfer = new PocketPhotos(this);
        android.content.IntentFilter filter = new android.content.IntentFilter(
                android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(audioLost,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(audioLost,filter);
        audio=getSystemService(AudioManager.class);
        try {
            if (audio!=null) { audio.registerAudioDeviceCallback(outputs,handler); outputListener=true; }
        } catch (RuntimeException unavailable) { }
        try {
            android.content.IntentFilter radioFilter=new android.content.IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
            if (Build.VERSION.SDK_INT>=33) registerReceiver(radio,radioFilter,Context.RECEIVER_EXPORTED);
            else registerReceiver(radio,radioFilter);
            radioListener=true;
        } catch (RuntimeException unavailable) { }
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
        // Ignore a delayed start intent for a pair that has since been changed.
        if (!requested.equalsIgnoreCase(PocketMode.prefs(this).getString(KEY_MAC,""))) {
            if (!selected()) stopSelf();
            return START_NOT_STICKY;
        }
        if (active && requested.equalsIgnoreCase(address)) {
            if(visible || (locationReady && (!armed() || !LocationControls.enabled(this)))) {
                try { promote(visible); } catch(RuntimeException denied){locationReady=false;}
            }
            if (subscribed && armed() && (!audioReady || writer==null)) {
                reconnect();
                return START_STICKY;
            }
            if (gatt==null && hasPermission()) schedule(0);
            refreshAudio();
            if (subscribed) applyMode();
            return START_STICKY;
        }
        dropClient();
        address = requested;
        mediaAvailable=false;
        deviceName=null;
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
        schedule(800L);
        return START_STICKY;
    }

    private boolean hasPermission() {
        return Build.VERSION.SDK_INT < 31 ||
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private void schedule(long delay) {
        if (!selected() || gatt!=null) return;
        final int token=++connectionGeneration;
        handler.postDelayed(() -> connect(token),delay);
    }

    private void connect(int token) {
        if (token != connectionGeneration || gatt!=null || !selected()) return;
        if (!hasPermission()) { radioOff(); return; }
        try {
            BluetoothAdapter bt = adapter();
            if (bt==null || !bt.isEnabled()) { radioOff(); return; }
            if (GlassesReconnect.RADIO_OFF.equals(notificationState)) waiting(GlassesReconnect.WAITING);
            BluetoothDevice device = bt.getRemoteDevice(address);
            deviceName=device.getName();
            mediaAvailable=selectedOutput();
            // One passive request remains registered while the pair is out of range.
            gatt=device.connectGatt(this,true,callback,BluetoothDevice.TRANSPORT_LE);
            if (gatt==null) reconnect();
        } catch (RuntimeException error) {
            Log.w("GlassesBackground","BLE connection attempt failed",error);
            reconnect();
        }
    }

    private void waiting(String message) {
        updateStatus(message);
        state(message,false);
        if (armed()) PocketMode.changed(null,message);
    }

    private void dropClient() {
        BluetoothGatt previous=gatt;
        gatt=null;
        resetLink();
        close(previous);
    }

    private void reconnect() {
        dropClient();
        if (!selected()) return;
        waiting(GlassesReconnect.WAITING);
        attempt=Math.min(8,attempt+1);
        schedule(GlassesReconnect.retryMs(attempt));
    }

    private void lost(BluetoothGatt current, int status, int state) {
        if (current!=gatt) return;
        if (!selected() || !hasPermission()) { dropClient(); return; }
        // Keep the autoConnect client on an ordinary range loss. A failed
        // registration or failed setup needs a fresh client instead.
        if (state==BluetoothProfile.STATE_DISCONNECTED && subscribed &&
                status!=BluetoothGatt.GATT_FAILURE && status!=133) {
            resetLink();
            waiting(GlassesReconnect.WAITING);
            return;
        }
        reconnect();
    }

    private BluetoothGatt pendingMtu;

    private void discoverOnce(BluetoothGatt current) {
        if (!linkUp || current != gatt || pendingMtu != current || !selected()) return;
        pendingMtu = null;
        try {
            if (hasPermission() && current.discoverServices()) { discovering=true; return; }
        } catch (RuntimeException ignored) { }
        reconnect();
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt current,
                int status, int state) {
            // Some handsets deliver the connection callback immediately, before
            // connectGatt returns; serialize state handling on the main handler.
            handler.post(() -> {
                if (!active || current != gatt) return;
                if (!selected()) { dropClient(); return; }
                if (status == BluetoothGatt.GATT_SUCCESS &&
                        state == BluetoothProfile.STATE_CONNECTED) {
                    if (linkUp) return;
                    linkUp=true;
                    ++connectionGeneration;
                    updateStatus("안경 신호 확인 중");
                    assembler.reset();
                    pendingMtu = current;
                    final int token = connectionGeneration;
                    handler.postDelayed(() -> {
                        if (active && current == gatt && token == connectionGeneration && !subscribed) {
                            reconnect();
                        }
                    },12000L);
                    try {
                        if (hasPermission() && current.requestMtu(517)) {
                            handler.postDelayed(() -> {
                                if (token==connectionGeneration) discoverOnce(current);
                            }, 1800L);
                        } else discoverOnce(current);
                    } catch (RuntimeException ignored) { discoverOnce(current); }
                } else if (state==BluetoothProfile.STATE_DISCONNECTED || status!=BluetoothGatt.GATT_SUCCESS) {
                    lost(current,status,state);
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
            if (!linkUp || current!=gatt || !discovering || !selected()) return;
            discovering=false;
            if (status!=BluetoothGatt.GATT_SUCCESS || !hasPermission()) { reconnect(); return; }
            BluetoothGattService service = current.getService(CONTROL);
            if (service==null) { reconnect(); return; }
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
                if (linkUp && selected() && current == gatt && descriptor!=null && descriptor==pendingDescriptor) {
                    pendingDescriptor=null;
                    if (AUDIO.equals(descriptor.getCharacteristic().getUuid()))
                        audioReady = status == BluetoothGatt.GATT_SUCCESS;
                    if (PHOTO.equals(descriptor.getCharacteristic().getUuid()))
                        photoReady = status == BluetoothGatt.GATT_SUCCESS;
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
        if (!linkUp || current != gatt || subscribed || !hasPermission() || !selected()) return;
        BluetoothGattDescriptor next = pendingSubscriptions.poll();
        if (next == null) {
            if (!audioReady || writer==null) { reconnect(); return; }
            // Retry only a missing AA15 notification subscription, never the shutter.
            if (!photoReady && photoRetries < 2) {
                photoRetries++;
                handler.postDelayed(() -> {
                    if (current != gatt || !linkUp || subscribed || !selected() || !hasPermission()) return;
                    try {
                        BluetoothGattService service = current.getService(CONTROL);
                        BluetoothGattCharacteristic c = service == null ? null : service.getCharacteristic(PHOTO);
                        if (c != null && c.getDescriptor(CCCD) != null && current.setCharacteristicNotification(c,true))
                            pendingSubscriptions.add(c.getDescriptor(CCCD));
                    } catch (SecurityException ignored) {}
                    enableNextSubscription(current);
                }, 180L * photoRetries);
                return;
            }
            attempt = 0;
            subscribed = true;
            mediaAvailable=selectedOutput();
            publishLink();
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
        if (started) pendingDescriptor=next;
        else enableNextSubscription(current);
    }

    private void receive(BluetoothGatt current, UUID source, byte[] bytes) {
        if (!active || current != gatt || bytes == null) return;
        // Serialize control, voice, battery and photo notifications in arrival order.
        if (bytes.length > 1024) return;
        if (AUDIO.equals(source) && bytes.length > 4 && bytes[4] == 0x46 && pocket == null) return;
        byte[] value = bytes.clone();
        handler.post(() -> {
            if (!active || !linkUp || current != gatt) return;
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
                        pocket.replyControl(value);
                        GlassesControls.Event event = GlassesControls.parse(value);
                        if (event == GlassesControls.Event.CAPTURE_ACK) transfer.acknowledge();
                        if (event == GlassesControls.Event.CAPTURE_DONE) transfer.written();
                        pocket.event(event);
                    }
                }
                return;
            }
            if (!PHOTO.equals(source) || value.length < 5) return;
            if(pocket!=null && armed() && value[0]==0x52 && value[1]==0x58)transfer.photoPacket();
            BleJpegAssembler.Result image = assembler.accept(value);
            if (image == null || !OriginalPhoto.complete(image.jpeg)) return;
            if (pocket == null || !armed()) return;
            transfer.bleImage(image.jpeg,image.width,image.height);
        });
    }

    private void close(BluetoothGatt current) {
        if (current == null) return;
        try { if (hasPermission()) current.disconnect(); }
        catch (Exception ignored) { }
        try { current.close(); } catch (RuntimeException ignored) { }
    }

    @Override public void onDestroy() {
        locationReady=false;
        active = false;
        dropClient();
        try { unregisterReceiver(audioLost); } catch (RuntimeException ignored) {}
        if (radioListener) try { unregisterReceiver(radio); } catch (RuntimeException ignored) {}
        if (outputListener) try { audio.unregisterAudioDeviceCallback(outputs); } catch (RuntimeException ignored) {}
        updateStatus("대기");
        ++connectionGeneration;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
