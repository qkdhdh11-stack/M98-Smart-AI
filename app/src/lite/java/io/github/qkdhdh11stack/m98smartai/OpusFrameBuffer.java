package io.github.qkdhdh11stack.m98smartai;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * M98 notification audio packet parser and short-lived RAM frame queue.
 *
 * On-device test observed AC 55 [length] 46 [40-byte Opus payload] [checksum].
 * This is deliberately only a parser and staging queue, NOT a decoder/player.
 * No frames are written to disk or sent over the network.
 */
final class OpusFrameBuffer {
    static final int FRAME_BYTES = 40;
    static final int PACKET_BYTES = 46;
    static final int MAX_BUFFERED_FRAMES = 500; // About ten seconds at 50 packets/sec.

    private int capacity = MAX_BUFFERED_FRAMES;
    // Match the existing 25-second question limit. Manual diagnostic playback
    // retains its original ten-second limit.
    synchronized void startQuestion() {
        clear();
        capacity=1250;
    }

    private final ArrayDeque<byte[]> frames = new ArrayDeque<>();
    private int accepted;
    private int rejected;
    private String rejectionSample = "";

    synchronized boolean offer(byte[] notification) {
        if (!isAudioPacket(notification)) {
            rejected++;
            if (rejectionSample.isEmpty()) rejectionSample = describePacket(notification);
            return false;
        }
        if (frames.size() >= capacity) {
            // Drop old data instead of growing memory without limit.
            frames.removeFirst();
        }
        frames.addLast(Arrays.copyOfRange(notification, 5, 45));
        accepted++;
        return true;
    }

    static boolean isAudioPacket(byte[] packet) {
        if (packet == null || packet.length != PACKET_BYTES ||
                (packet[0] & 0xff) != 0xAC || (packet[1] & 0xff) != 0x55 ||
                (packet[4] & 0xff) != 0x46) return false;
        int count = ((packet[2] & 0xff) << 8) | (packet[3] & 0xff);
        if (count != PACKET_BYTES - 4) return false;
        int sum = 0;
        for (int i = 4; i < packet.length - 1; i++) sum = (sum + (packet[i] & 0xff)) & 0xff;
        return sum == (packet[packet.length - 1] & 0xff);
    }

    private static String describePacket(byte[] p) {
        if (p == null) return "null packet";
        if (p.length < 6) return "packet too short length=" + p.length;
        int declared = ((p[2] & 255) << 8) | (p[3] & 255);
        int sum = 0;
        for (int i = 4; i < p.length - 1; i++) sum = (sum + (p[i] & 255)) & 255;
        return "actualLen=" + p.length + " declaredLen=" + declared
                + " header=" + String.format(java.util.Locale.US,
                    "%02X %02X %02X %02X %02X",
                    p[0] & 255, p[1] & 255, p[2] & 255, p[3] & 255, p[4] & 255)
                + " sum=" + String.format(java.util.Locale.US, "%02X", sum)
                + " tail=" + String.format(java.util.Locale.US, "%02X", p[p.length - 1] & 255);
    }

    synchronized String firstRejection() { return rejectionSample; }

    /** Recent frames only: low-memory sample for end-of-speech detection. */
    synchronized java.util.List<byte[]> recentFrames(int maxFrames) {
        java.util.ArrayList<byte[]> copy = new java.util.ArrayList<>();
        int skip = Math.max(0, frames.size() - Math.max(1, maxFrames));
        for (byte[] frame : frames) {
            if (skip-- > 0) continue;
            copy.add(Arrays.copyOf(frame, frame.length));
        }
        return copy;
    }

    synchronized java.util.List<byte[]> snapshot() {
        java.util.ArrayList<byte[]> copy = new java.util.ArrayList<>(frames.size());
        for (byte[] frame : frames) copy.add(Arrays.copyOf(frame, frame.length));
        return copy;
    }

    synchronized byte[] poll() {
        return frames.pollFirst();
    }

    synchronized int queueSize() {
        return frames.size();
    }

    synchronized int acceptedCount() {
        return accepted;
    }

    synchronized int rejectedCount() {
        return rejected;
    }

    synchronized void clear() {
        frames.clear();
        capacity=MAX_BUFFERED_FRAMES;
        accepted = 0;
        rejected = 0;
        rejectionSample = "";
    }
}

