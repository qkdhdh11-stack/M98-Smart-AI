package io.github.qkdhdh11stack.m98smartai;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Offline Opus -> PCM decoder using the built-in Android media codec.
 * Decodes buffered frames only after the microphone has been stopped.
 * Audio stays in app memory; it is not written to disk or uploaded.
 */
final class OpusPcmDecoder {
    private static final int OUTPUT_RATE = 48000;
    private static final long WAIT_US = 10_000L;

    static final class Result {
        final byte[] pcm;
        final int sampleRate;
        final int channelCount;
        final int decodedBuffers;
        Result(byte[] pcm, int sampleRate, int channelCount, int decodedBuffers) {
            this.pcm = pcm;
            this.sampleRate = sampleRate;
            this.channelCount = channelCount;
            this.decodedBuffers = decodedBuffers;
        }
    }

    private static ByteBuffer opusHead() {
        ByteBuffer b = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN);
        b.put("OpusHead".getBytes(StandardCharsets.US_ASCII));
        b.put((byte)1); // version
        b.put((byte)1); // 1 channel (mono)
        b.putShort((short)0); // zero pre-skip for short test clips
        b.putInt(16000); // original input sample rate observed on M98
        b.putShort((short)0); // gain
        b.put((byte)0); // channel mapping family
        b.flip();
        return b;
    }

    private static ByteBuffer nanoseconds(long n) {
        ByteBuffer b = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder());
        b.putLong(n);
        b.flip();
        return b;
    }

    static Result decode(List<byte[]> frames) throws Exception {
        if (frames == null || frames.isEmpty()) throw new IllegalArgumentException("음성 프레임 없음");
        MediaCodec codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS);
        try {
            MediaFormat format = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_OPUS, OUTPUT_RATE, 1);
            format.setByteBuffer("csd-0", opusHead());
            format.setByteBuffer("csd-1", nanoseconds(0));
            format.setByteBuffer("csd-2", nanoseconds(0));
            codec.configure(format, null, null, 0);
            codec.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            boolean inputDone = false, outputDone = false;
            int nextFrame = 0, decoded = 0, rate = OUTPUT_RATE, channels = 1;
            int noProgress = 0;
            while (!outputDone && noProgress < 350) {
                boolean progressed = false;
                if (!inputDone) {
                    int idx = codec.dequeueInputBuffer(WAIT_US);
                    if (idx >= 0) {
                        ByteBuffer in = codec.getInputBuffer(idx);
                        if (in == null) throw new IllegalStateException("null input buffer");
                        in.clear();
                        if (nextFrame < frames.size()) {
                            byte[] packet = frames.get(nextFrame);
                            in.put(packet);
                            codec.queueInputBuffer(idx, 0, packet.length,
                                    nextFrame * 20_000L, 0);
                            nextFrame++;
                        } else {
                            codec.queueInputBuffer(idx, 0, 0,
                                    nextFrame * 20_000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        }
                        progressed = true;
                    }
                }

                int idx = codec.dequeueOutputBuffer(info, WAIT_US);
                if (idx >= 0) {
                    ByteBuffer out = codec.getOutputBuffer(idx);
                    if (out != null && info.size > 0) {
                        out.position(info.offset);
                        out.limit(info.offset + info.size);
                        byte[] chunk = new byte[info.size];
                        out.get(chunk);
                        pcm.write(chunk);
                        decoded++;
                    }
                    outputDone = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(idx, false);
                    progressed = true;
                } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat resultFormat = codec.getOutputFormat();
                    if (resultFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        rate = resultFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    if (resultFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = resultFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                    // PCM_16 is expected; refuse unsupported formats instead of noisy playback.
                    if (resultFormat.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            resultFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) !=
                                    AudioFormat.ENCODING_PCM_16BIT) {
                        throw new IllegalStateException("PCM 16비트 출력 형식이 아님");
                    }
                    progressed = true;
                }
                if (progressed) noProgress = 0;
                else noProgress++;
            }
            if (!outputDone) throw new IllegalStateException("Opus 디코딩 종료 신호 시간초과");
            if (pcm.size() == 0) throw new IllegalStateException("디코딩 결과가 비어 있음");
            return new Result(pcm.toByteArray(), rate, channels, decoded);
        } finally {
            try { codec.stop(); } catch (Exception ignored) {}
            codec.release();
        }
    }

    /**
     * Playback gain for a 16-bit little-endian PCM buffer.
     * Uses automatic peak limiting so gain does not create hard digital clipping.
     * This cannot restore words already lost by a weak/noisy microphone.
     */
    static Result withPlaybackGain(Result decoded, float requestedGain) {
        if (requestedGain <= 1f) return decoded;
        byte[] input = decoded.pcm;
        if ((input.length & 1) != 0) throw new IllegalArgumentException("PCM bytes not aligned");
        int peak = 0;
        for (int i = 0; i < input.length; i += 2) {
            int sample = (short)((input[i] & 255) | (input[i + 1] << 8));
            peak = Math.max(peak, Math.abs(sample == Short.MIN_VALUE ? -32768 : sample));
        }
        // Prevent overflow even for speech already recorded at full scale.
        float safeGain = peak == 0 ? 1f :
                Math.min(requestedGain, 30000f / (float)peak);
        if (safeGain <= 1f) return decoded;
        byte[] amplified = new byte[input.length];
        for (int i = 0; i < input.length; i += 2) {
            int sample = (short)((input[i] & 255) | (input[i + 1] << 8));
            int adjusted = Math.round(sample * safeGain);
            adjusted = Math.max(-32768, Math.min(32767, adjusted));
            amplified[i] = (byte)(adjusted & 255);
            amplified[i + 1] = (byte)((adjusted >>> 8) & 255);
        }
        return new Result(amplified, decoded.sampleRate, decoded.channelCount,
                decoded.decodedBuffers);
    }

    static void play(Result decoded) throws Exception {
        int channelMask = decoded.channelCount == 1 ?
                AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
        if (decoded.channelCount != 1 && decoded.channelCount != 2) {
            throw new IllegalStateException("지원하지 않는 채널: " + decoded.channelCount);
        }
        int minBytes = AudioTrack.getMinBufferSize(decoded.sampleRate,
                channelMask, AudioFormat.ENCODING_PCM_16BIT);
        if (minBytes <= 0) throw new IllegalStateException("AudioTrack 버퍼 크기 오류: " + minBytes);
        AudioTrack track = new AudioTrack(
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(decoded.sampleRate)
                        .setChannelMask(channelMask)
                        .build(),
                Math.max(minBytes, decoded.sampleRate / 5 * decoded.channelCount * 2),
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE);
        try {
            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                throw new IllegalStateException("오디오 출력 장치 초기화 실패");
            }
            track.play();
            int offset = 0;
            while (offset < decoded.pcm.length) {
                int n = track.write(decoded.pcm, offset, decoded.pcm.length - offset,
                        AudioTrack.WRITE_BLOCKING);
                if (n <= 0) throw new IllegalStateException("AudioTrack 전송 실패: " + n);
                offset += n;
            }
            // Allow queued audio to finish; bounded by a short, fixed max clip length.
            int frames = decoded.pcm.length / (2 * decoded.channelCount);
            long durationMs = Math.min(12_000L, 1000L * frames / decoded.sampleRate + 150L);
            Thread.sleep(durationMs);
        } finally {
            try { track.stop(); } catch (Exception ignored) {}
            track.release();
        }
    }

    private OpusPcmDecoder() {}
}

