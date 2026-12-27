package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;

/**
 * M98 AA15 RX envelopes. Verified with a camera capture containing one length
 * notification, 26 offset-addressed ranges and one completion notification.
 * No raw frame logging. Never search through protocol bytes for JPEG markers.
 */
final class M98PhotoFrames {
    private static final int START = 0x97, DATA = 0x98, END = 0x99;
    private byte[] buffer;
    private int written;
    private String status;

    M98PhotoFrames() { reset(); }

    void reset() {
        buffer = null;
        written = 0;
        status = "촬영 대기";
    }

    String status() { return status; }

    private byte[] reject(String message) {
        reset();
        status = message;
        return null;
    }

    private static int word(byte[] packet) {
        return ((packet[5] & 255) << 24) | ((packet[6] & 255) << 16)
                | ((packet[7] & 255) << 8) | (packet[8] & 255);
    }

    byte[] receive(byte[] packet) {
        if (packet == null || packet.length < 2 || packet[0] != 0x52 || packet[1] != 0x58)
            return null;
        int n = packet.length;
        if (n < 9 || n > 517 || packet[n - 2] != 0x58 || packet[n - 1] != 0x52
                || ((packet[2] & 255) << 8 | (packet[3] & 255)) != n - 6)
            return reject("사진 조각 길이 오류");
        int kind = packet[4] & 255;
        if (kind != START && kind != DATA && kind != END) return null;
        int sum = 0;
        for (int i = 4; i < n - 3; i++) sum += packet[i] & 255;
        if ((byte) sum != packet[n - 3]) return reject("사진 조각 검증 실패");

        if (kind == START) {
            reset();
            if (n != 13 || word(packet) < 100 || word(packet) > 2_097_152)
                return reject("지원하지 않는 사진 크기");
            buffer = new byte[word(packet)];
            status = "사진 수신 중";
            return null;
        }
        if (buffer == null) return null;
        if (kind == DATA) {
            int count = n - 12;
            if (count <= 0 || word(packet) != written || count > buffer.length - written)
                return reject("사진 조각 누락 또는 순서 오류");
            System.arraycopy(packet, 9, buffer, written, count);
            written += count;
            return null;
        }
        if (n != 9 || written != buffer.length || !OriginalPhoto.complete(buffer))
            return reject("불완전한 사진");
        // Padding may follow EOI. It is transport padding, not image data.
        while (buffer[written - 1] == 0) written--;
        byte[] result = written == buffer.length ? buffer : Arrays.copyOf(buffer, written);
        reset();
        status = "사진 수신 완료";
        return result;
    }
}

