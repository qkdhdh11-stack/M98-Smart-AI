package io.github.qkdhdh11stack.m98smartai;

/**
 * Conservative speech endpoint estimator. Each input is an RMS value from a
 * short sample of decoded BLE Opus; no Android mic access or cloud calls.
 * The caller must still enforce a hard microphone timeout.
 */
final class VoiceEndpointDetector {
    private float noiseFloor = 220f;
    private boolean heardSpeech;
    private int consecutiveVoice;
    private int consecutiveSilence;

    boolean sample(float rms) {
        if (!Float.isFinite(rms) || rms < 0f) return false;
        float threshold = Math.max(340f, noiseFloor * 2.2f);
        boolean speech = rms > threshold;
        if (!heardSpeech && !speech) {
            noiseFloor = 0.85f * noiseFloor + 0.15f * Math.min(1000f, rms);
        }
        if (speech) {
            consecutiveVoice++;
            consecutiveSilence = 0;
            if (consecutiveVoice >= 2) heardSpeech = true;
        } else if (!heardSpeech) {
            consecutiveVoice = 0;
        } else {
            consecutiveSilence++;
        }
        return heardSpeech && consecutiveSilence >= 3;
    }

    boolean hasHeardSpeech() { return heardSpeech; }
}
