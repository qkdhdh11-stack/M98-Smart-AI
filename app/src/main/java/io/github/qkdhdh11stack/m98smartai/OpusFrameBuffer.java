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
    static final int MAX_BUFFERED_FRAMES = 150; // About three seconds at 50 packets/sec.

    private final ArrayDeque<byte[]> frames = new ArrayDeque<>();
    private int accepted;
    private int rejected;

    synchronized boolean offer(byte[] notification) {
        if (!isAudioPacket(notification)) {
            rejected++;
            return false;
        }
        if (frames.size() >= MAX_BUFFERED_FRAMES) {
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
        if (count != PACKET_BYTES - 3) return false;
        int sum = 0;
        for (int i = 4; i < packet.length - 1; i++) sum = (sum + (packet[i] & 0xff)) & 0xff;
        return sum == (packet[packet.length - 1] & 0xff);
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
        accepted = 0;
        rejected = 0;
    }
}
