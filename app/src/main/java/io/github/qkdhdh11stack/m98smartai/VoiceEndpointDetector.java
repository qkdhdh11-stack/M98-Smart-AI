package io.github.qkdhdh11stack.m98smartai;

/** Offline check on the already decoded glasses stream. No new microphone or file access. */
final class VoiceEndpointDetector {
    static final long FOLLOW_UP_MS = 5_000L;
    private boolean heardSpeech;
    private int silentWindows;

    boolean sample(boolean voiced) {
        if (voiced) {
            heardSpeech = true;
            silentWindows = 0;
        } else if (heardSpeech) {
            ++silentWindows;
        }
        return heardSpeech && silentWindows >= 3;
    }

    boolean hasHeardSpeech() { return heardSpeech; }

    // True only for an unanswered follow-up, never for an initial question or an active utterance.
    boolean shouldExpire(boolean followUp, long elapsedMs) {
        return followUp && !heardSpeech && elapsedMs >= FOLLOW_UP_MS;
    }

    /**
     * Look for several adjacent voiced frames, not two loud 450 ms windows.
     * Analyze 32 ms frames every 10 ms. A short run is enough for a one-syllable reply.
     * Limit analysis to a recent tail during capture, or pass zero to check the whole utterance.
     */
    static boolean containsSpeech(byte[] pcm, int rate, int channels, int tailMs) {
        if (pcm == null || rate < 8000 || rate > 96000 || channels < 1 || channels > 2 ||
                pcm.length % (2 * channels) != 0) return false;
        int stride = 2 * channels;
        int count = pcm.length / stride;
        int start = tailMs <= 0 ? 0 : Math.max(0, count - rate * tailMs / 1000);
        if (count - start < rate * 60 / 1000) return false;
        // Bin-average to 8 kHz. Remove slowly varying offset and sub-bass rumble.
        int samples = (int)((long)(count - start) * 8000 / rate);
        double[] x = new double[samples];
        double mean = 0;
        int at = start;
        for (int i=0; i<samples; i++) {
            int end = start + (int)((long)(i+1)*rate / 8000);
            int sum = 0, n = (end - at) * channels;
            while (at < end) {
                int p = at++ * stride;
                for (int c=0; c<channels; c++,p+=2)
                    sum += (short)((pcm[p]&255) | (pcm[p+1]<<8));
            }
            double value = (double)sum / n;
            mean += .05 * (value - mean);
            x[i] = value - mean;
        }
        int mask = 0;
        for (int i=0; i+256<=samples; i+=80) {
            mask = ((mask << 1) | (voiced(x, i) ? 1 : 0)) & 63;
            if (Integer.bitCount(mask) >= 4) return true;
        }
        return false;
    }

    private static boolean voiced(double[] x, int offset) {
        double total = 0, weakest = Double.MAX_VALUE, peak = 0;
        int crossings = 0;
        for (int block=0; block<4; block++) {
            double energy = 0;
            for (int j=0; j<64; j++) {
                int i = offset + 64*block + j;
                double v = x[i];
                energy += v*v;
                peak = Math.max(peak, v*v);
                if (i > offset && (v >= 0) != (x[i-1] >= 0)) ++crossings;
            }
            weakest = Math.min(weakest, energy);
            total += energy;
        }
        // Isolated clicks concentrate their energy into a few samples.
        if (total < 256*72*72 || weakest < total*.024 || peak > total*.17 ||
                crossings < 3 || crossings > 96) return false;
        // Normalized autocorrelation at plausible voice periods (roughly 75–420 Hz).
        double left = total, right = total;
        for (int lag=1; lag<=107; lag++) {
            double a = x[offset + 256-lag], b = x[offset + lag-1];
            left -= a*a;
            right -= b*b;
            if (lag < 19) continue;
            double product = 0;
            for (int j=lag; j<256; j++)
                product += x[offset+j]*x[offset+j-lag];
            if (product > 0 && product*product > .56*.56*left*right) return true;
        }
        return false;
    }
}
