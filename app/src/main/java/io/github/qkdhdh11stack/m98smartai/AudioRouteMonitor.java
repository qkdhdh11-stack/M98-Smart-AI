package io.github.qkdhdh11stack.m98smartai;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;

/**
 * Observe Android media output devices without forcibly rerouting audio.
 * An M98 BLE GATT control connection DOES NOT prove speaker/A2DP routing.
 * The phone/Android route picker remains the authoritative route selector.
 */
final class AudioRouteMonitor {
    interface Listener { void changed(String route); }

    private final AudioManager audioManager;
    private final Listener listener;
    private final Handler handler;
    private final AudioDeviceCallback callback;
    private boolean registered;

    AudioRouteMonitor(Context context, Handler handler, Listener listener) {
        this.audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        this.handler = handler;
        this.listener = listener;
        this.callback = new AudioDeviceCallback() {
            @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) { announce(); }
            @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) { announce(); }
        };
    }

    void start() {
        if (registered || audioManager == null) return;
        registered = true;
        audioManager.registerAudioDeviceCallback(callback, handler);
        announce();
    }

    void close() {
        if (registered && audioManager != null) {
            audioManager.unregisterAudioDeviceCallback(callback);
        }
        registered = false;
    }

    String describeOutputs() {
        if (audioManager == null) return "오디오 관리자를 사용할 수 없음";
        AudioDeviceInfo[] outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        List<String> bluetooth = new ArrayList<>();
        List<String> wired = new ArrayList<>();
        for (AudioDeviceInfo output : outputs) {
            int type = output.getType();
            String name = output.getProductName() == null ?
                    "이름 없는 장치" : output.getProductName().toString();
            if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
                    (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) {
                bluetooth.add(name + " (" + category(type) + ")");
            } else if (type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                wired.add(name);
            }
        }
        // This reports available devices, not a guarantee of the TTS playback route.
        if (!bluetooth.isEmpty()) return "Bluetooth 출력 장치 감지: " +
                android.text.TextUtils.join(", ", bluetooth) +
                "\n실제 TTS 출력 경로는 휴대폰 미디어 출력 설정에서 확인";
        if (!wired.isEmpty()) return "유선 출력 장치 감지: " +
                android.text.TextUtils.join(", ", wired);
        return "휴대폰 스피커 등 기본 출력 사용 가능 · 안경 미디어 출력 미감지";
    }

    private String category(int type) {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return "A2DP 미디어";
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return "SCO 통화";
        return "Bluetooth LE 오디오";
    }

    void announce() { listener.changed(describeOutputs()); }
}
