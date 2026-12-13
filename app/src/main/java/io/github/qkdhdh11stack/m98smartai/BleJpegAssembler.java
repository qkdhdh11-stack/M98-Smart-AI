package io.github.qkdhdh11stack.m98smartai;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Experimental RX(52 58) JPEG thumbnail reassembly.
 * The precise M98 chunk header is not yet verified. Keep several bounded
 * header-offset candidates, and accept only a completely decodable JPEG.
 * Never write images to disk. No photo bytes or user content in logs.
 */
final class BleJpegAssembler {
    private static final int MAX_JPEG_BYTES = 2 * 1024 * 1024;
    private static final int MAX_PACKETS = 4000;
    private static final int[] CONTINUATION_OFFSETS = {3, 4, 5, 6, 7, 8};
    static final class Result {
        final byte[] jpeg;
        final Bitmap bitmap;
        final int packetCount;
        Result(byte[] jpeg, Bitmap bitmap, int packets) {
            this.jpeg = jpeg;
            this.bitmap = bitmap;
            this.packetCount = packets;
        }
    }
    private static final class Candidate {
        final int offset;
        final ByteArrayOutputStream payload = new ByteArrayOutputStream();
        Candidate(int offset) { this.offset = offset; }
    }

    private final ArrayList<Candidate> candidates = new ArrayList<>();
    private int packets;
    private int invalid;
    private String lastStatus = "촬영 명령 대기";

    synchronized void reset() {
        candidates.clear();
        packets = 0;
        invalid = 0;
        lastStatus = "사진 수신 대기";
    }

    synchronized int getPacketCount() { return packets; }
    synchronized int getInvalidCount() { return invalid; }
    synchronized String getStatus() { return lastStatus; }

    synchronized Result accept(byte[] packet) {
        if (packet == null || packet.length < 5 ||
                (packet[0] & 255) != 0x52 || (packet[1] & 255) != 0x58) {
            invalid++;
            return null;
        }
        if (packets >= MAX_PACKETS) {
            lastStatus = "사진 패킷 상한 초과 · 촬영 재시도 필요";
            // Recover for the next photo rather than becoming permanently blocked.
            reset();
            return null;
        }
        packets++;
        if (candidates.isEmpty()) {
            // Only start a new JPEG if an actual SOI marker was observed.
            // This prevents arbitrarily interpreting unknown metadata as image bytes.
            for (int i = 2; i < Math.min(packet.length - 2, 28); i++) {
                if ((packet[i] & 255) == 0xFF && (packet[i + 1] & 255) == 0xD8 &&
                        (packet[i + 2] & 255) == 0xFF) {
                    for (int offset : CONTINUATION_OFFSETS) {
                        Candidate candidate = new Candidate(offset);
                        candidate.payload.write(packet, i, packet.length - i);
                        candidates.add(candidate);
                    }
                    lastStatus = "JPEG 시작 표시 확인 · 이어지는 패킷 복원 중";
                    break;
                }
            }
            if (candidates.isEmpty()) {
                if (packets < 40) lastStatus = "RX 패킷 수신 · JPEG 시작 위치 탐색 중";
                else lastStatus = "RX 수신 중이지만 JPEG 시작 위치 미확인 · 청크 헤더 분석 필요";
                return null;
            }
        } else {
            for (Candidate candidate : candidates) {
                if (packet.length > candidate.offset &&
                        candidate.payload.size() + packet.length - candidate.offset <= MAX_JPEG_BYTES) {
                    candidate.payload.write(packet, candidate.offset,
                            packet.length - candidate.offset);
                }
            }
        }

        for (Candidate candidate : candidates) {
            if (candidate.payload.size() > MAX_JPEG_BYTES) continue;
            byte[] bytes = candidate.payload.toByteArray();
            if (bytes.length < 30) continue;
            int end = -1;
            // Last bytes may include packet padding after EOI.
            for (int i = Math.max(2, bytes.length - packet.length - 4);
                    i < bytes.length - 1; i++) {
                if ((bytes[i] & 255) == 0xFF && (bytes[i + 1] & 255) == 0xD9) {
                    end = i + 2;
                    break;
                }
            }
            if (end > 0) {
                byte[] jpeg = Arrays.copyOf(bytes, end);
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
                if (options.outWidth <= 0 || options.outHeight <= 0 ||
                        options.outWidth > 4096 || options.outHeight > 4096) continue;
                options.inJustDecodeBounds = false;
                options.inSampleSize = options.outWidth > 1024 || options.outHeight > 1024 ? 2 : 1;
                Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
                if (bitmap != null) {
                    lastStatus = "JPEG 복원 성공 " + bitmap.getWidth() + "x" +
                            bitmap.getHeight() + " (" + packets + "패킷)";
                    int completedPackets = packets;
                    candidates.clear();
                    packets = 0;
                    invalid = 0;
                    return new Result(jpeg, bitmap, completedPackets);
                }
            }
        }
        if (packets % 100 == 0) lastStatus = "JPEG 복원 시도 중 · " + packets + "패킷";
        return null;
    }
}
