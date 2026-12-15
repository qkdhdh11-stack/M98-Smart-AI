package io.github.qkdhdh11stack.m98smartai;

/** Per-tap timing shared by camera notifications and the local-only Wi-Fi worker. */
final class FastCapture {
    static final long KEEP_LINK_MS = 12_000;
    final boolean fast, reuse;
    final long tappedAt;
    private volatile long shutterAt = -1L;
    private volatile boolean acknowledged, completed;
    private volatile long networkAt = -1L;
    private volatile boolean valid = true;
    private boolean waitForWrite;
    void requireWritten() { waitForWrite = true; }
    boolean confirmedCapture() { return valid && acknowledged && completed; }

    FastCapture(boolean fast, boolean reuse, long now) {
        this.fast = fast;
        this.reuse = fast && reuse;
        tappedAt = now;
    }
    void shutter(long when) { shutterAt = when; }
    boolean acknowledge() {
        if (!valid || shutterAt < 0 || acknowledged) return false;
        acknowledged = true;
        return fast && !reuse;
    }
    void written() { if (shutterAt >= 0) completed = true; }
    void connected(long time) { networkAt = time; }
    void stop() { valid = false; }
    boolean valid() { return valid; }
    boolean eligibleForParallel() { return fast && acknowledged; }
    long waitForFile(long now, boolean havePrevious) {
        if (!valid || shutterAt < 0 || completed) return 0;
        // The caller bounds this wait with a capture deadline.
        if (waitForWrite) return 80;
        if (!fast) return 0;
        // On the first capture there is no known camera filename to compare against.
        // Wait for the completion signal. On repeat shots reject the previous name.
        long threshold = havePrevious && acknowledged ? 1250L : 3300L;
        return Math.max(0L, shutterAt + threshold - now);
    }
    String timing(long savedAt) {
        long total = Math.max(0L, savedAt - tappedAt);
        long ready = networkAt < 0 ? 0 : Math.max(0L, Math.min(total, networkAt-tappedAt));
        String phase = reuse ? "연결 재사용" :
                String.format(java.util.Locale.KOREA, "연결까지 %.2f초", ready/1000d);
        return phase + String.format(java.util.Locale.KOREA, " · 수신·저장 %.2f초", (total-ready)/1000d);
    }
}
