package io.github.qkdhdh11stack.m98smartai;

/**
 * Main-thread gate for the M98 shutter -> preview -> Wi-Fi handoff.
 * A capture and a retry both have one network request. A retry never fires the shutter.
 * All times use elapsedRealtime and all network names are in memory only.
 */
final class PhotoTransferSession {
    private static final long BETWEEN_SESSIONS = 1500L;
    private static final long NO_PREVIEW = 3700L, PREVIEW_LIMIT = 6500L;
    private static final long MEDIA_WARMUP = 1000L, NAME_LIMIT = 4000L;
    private static final long NAME_TTL = 5 * 60_000L;
    private long nextStart, shotAt, lastChunkAt, openedAt, confirmedAt;
    private int token;
    private boolean accelerated;
    private boolean active, shutter, previewComplete, opening, requested;
    private String announced, requestedName, confirmedName;

    void start(int id) {
        token = id;
        accelerated = false;
        active = true;
        shutter = previewComplete = opening = requested = false;
        announced = requestedName = null;
        lastChunkAt = -1L;
    }

    boolean current(int id) { return active && token == id; }
    long waitForRelease(long now) { return Math.max(0L, nextStart - now); }

    void shutter(int id, long now) {
        if (!current(id) || shutter) return;
        shutter = true;
        shotAt = now;
    }

    void chunk(int id, long now, boolean complete) {
        if (!current(id) || !shutter || opening || previewComplete) return;
        lastChunkAt = now;
        previewComplete = complete;
    }

    long waitForPreview(int id, long now) {
        if (!current(id) || !shutter || opening) return -1L;
        long until = shotAt + NO_PREVIEW;
        if (previewComplete) until = lastChunkAt + 350L;
        else if (lastChunkAt >= 0L) until = Math.max(until, lastChunkAt + 1100L);
        return Math.max(0L, Math.min(shotAt + PREVIEW_LIMIT, until) - now);
    }

    void accelerate(int id) {
        if (current(id) && shutter && !opening) accelerated = true;
    }
    void released(long now) { nextStart = now + BETWEEN_SESSIONS; }

    void mediaOpened(int id, long now) {
        if (!current(id) || opening) return;
        opening = true;
        openedAt = now;
    }

    void announced(int id, String name) {
        if (current(id) && opening && !requested && name != null && !name.isEmpty())
            announced = name;
    }

    private String confirmed(long now) {
        return now >= confirmedAt && now - confirmedAt < NAME_TTL ? confirmedName : null;
    }

    long waitForNetwork(int id, long now) {
        if (!current(id) || !opening || requested) return -1L;
        long delay = announced != null ? MEDIA_WARMUP : confirmed(now) != null ? 2400L : NAME_LIMIT;
        if (accelerated) delay = announced != null ? 150L : confirmed(now) != null ? 450L : 1200L;
        return Math.max(0L, openedAt + delay - now);
    }

    boolean claim(int id, long now) {
        if (waitForNetwork(id, now) != 0L) return false;
        requestedName = announced != null ? announced : confirmed(now);
        requested = true;
        return true;
    }

    String networkName() { return requestedName; }

    void finish(int id, long now, boolean received) {
        if (!current(id)) return;
        if (opening) nextStart = now + BETWEEN_SESSIONS;
        if (received && requestedName != null) {
            confirmedName = requestedName;
            confirmedAt = now;
        } else if (requested && !received) {
            confirmedName = null;
        }
        active = false;
        announced = requestedName = null;
    }

    void disconnect() {
        active = false;
        announced = requestedName = confirmedName = null;
    }
}
