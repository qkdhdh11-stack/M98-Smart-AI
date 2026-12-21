package io.github.qkdhdh11stack.m98smartai;

/**
 * One shutter, one voice decision, one verified original. No gallery lookup.
 * State lives only until cancellation, replacement, timeout, or first consumption.
 */
final class PocketShot {
    // Deadlines, never sleeps. The Wi-Fi request starts after BLE preparation
    // (320 + optional 650 + 1900 ms). A voice decision may precede CAPTURE_DONE.
    static final long CAPTURE_LIMIT_MS = 9_500L;
    static final int WIFI_SEARCH_MS = 25_000;
    static final long COPY_LIMIT_MS = 3_000L + WIFI_SEARCH_MS + 6_000L;
    static final long DECISION_LIMIT_MS = CAPTURE_LIMIT_MS + COPY_LIMIT_MS + 1_500L;

    // A physical shutter starts listening immediately. Only the first completion
    // starts the post-capture grace period. No clock is shared between shots.
    private long writtenAt = -1L;
    boolean markWritten(long now) {
        if (closed || decided || writtenAt >= 0) return false;
        writtenAt = now;
        return true;
    }
    long remaining(long now, long armedAt, long graceMs) {
        if (closed || decided) return 0;
        long end = writtenAt < 0 ? armedAt + CAPTURE_LIMIT_MS
                : Math.max(armedAt, writtenAt) + graceMs;
        return Math.max(0L, end - now);
    }

    enum Result { WAIT, KEEP, DESCRIBE, MISSING }
    private boolean decided, wanted, received, closed;
    private byte[] original;

    static boolean asks(String raw) {
        String text = PocketControls.compact(DialogueTranscript.clean(raw));
        if (text.isEmpty()) return false;
        return text.matches("(?:방금|지금|방금찍은|지금찍은)?"
                + "(?:이|이거|이것|이것이|이게|이거좀|이것좀|이걸|(?:이)?사진(?:을|이|좀|속에?)?|눈앞에|앞에)?"
                + "(?:좀|한번)?(?:뭐야|모야|머야|뭐예요|뭐에요|뭔데|뭘까|무엇이야|뭐가보여|뭐가있어|"
                + "(?:뭔지|무엇인지)(?:좀)?(?:알려줘|설명해줘|설명해주세요)|"
                + "설명해|설명해줘|설명좀해줘|설명해주세요|설명해줄래|설명해봐|읽어줘)");
    }
    static boolean singleNewFile(java.util.List<String> files, String previous, String newest) {
        if (previous == null || newest == null || previous.equalsIgnoreCase(newest)) return false;
        String base = previous.substring(previous.lastIndexOf('/') + 1);
        boolean foundNewest = false;
        boolean found = false;
        for (String f : files) {
            if (previous.equalsIgnoreCase(f)) { found = true; continue; }
            if (f.substring(f.lastIndexOf('/') + 1).compareToIgnoreCase(base) > 0) {
                // An identical path can appear in more than one listing group.
                // Distinct paths (including case variants) are still ambiguous.
                if (!newest.equals(f)) return false;
                foundNewest = true;
            }
        }
        return found && foundNewest;
    }
    Result requestDescription() {
        if (closed || decided) return Result.KEEP;
        decided = wanted = true;
        return result();
    }
    Result decide(String text) {
        if (closed || decided) return Result.KEEP;
        decided = true;
        wanted = asks(text);
        return result();
    }
    Result saved(byte[] jpeg, boolean matched) {
        if (closed || received) return Result.KEEP;
        received = true;
        if (matched && jpeg != null && jpeg.length > 0) original = jpeg;
        return result();
    }
    private Result result() {
        if (!decided) return Result.WAIT;
        if (!wanted) { cancel(); return Result.KEEP; }
        if (!received) return Result.WAIT;
        return original == null ? Result.MISSING : Result.DESCRIBE;
    }
    byte[] take() {
        if (closed || !decided || !wanted || original == null) return null;
        byte[] result = original;
        cancel();
        return result;
    }
    void cancel() { original = null; closed = true; }
}
