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
    private String announced, requestedName, confirmedName, savedName;
    private String lateName, nextManualName, failedName;

    void start(int id) {
        start(id, null, false);
    }

    // The caller supplies a saved name only for the currently connected glasses.
    void start(int id, String saved, boolean manual) {
        token = id;
        accelerated = false;
        active = true;
        shutter = previewComplete = opening = requested = false;
        announced = requestedName = lateName = null;
        savedName = manual && nextManualName != null ? nextManualName : saved;
        if (savedName != null && (savedName.isEmpty() || savedName.equals(failedName))) savedName = null;
        nextManualName = null;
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
        if (!current(id) || !opening || name == null || name.isEmpty()) return;
        if (!requested) announced = name;
        else if (requestedName == null && (name.startsWith(OriginalPhoto.M98_PREFIX)
                || name.startsWith("DH-WIFI"))) lateName = name;
    }

    // Do not re-open Android's dialog. A late BLE name is only a hint for a
    // user-initiated retry on this live BLE connection, never an approval.
    void searchFailed(int id) {
        if (!current(id) || !requested) return;
        if (requestedName == null) nextManualName = lateName;
        else failedName = requestedName;
    }

    private String confirmed(long now) {
        return confirmedName != null && now >= confirmedAt && now - confirmedAt < NAME_TTL
                ? confirmedName : savedName;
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
            failedName = null;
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
        savedName = failedName = lateName = nextManualName = null;
    }
}
