package io.github.qkdhdh11stack.m98smartai;

/**
 * One shutter, one voice decision, one verified original. No gallery lookup.
 * State lives only until cancellation, replacement, timeout, or first consumption.
 */
final class PocketShot {
    enum Result { WAIT, KEEP, DESCRIBE, MISSING }
    private boolean decided, wanted, received, closed;
    private byte[] original;

    static boolean asks(String raw) {
        String text = PocketControls.compact(DialogueTranscript.clean(raw));
        if (text.isEmpty()) return false;
        return text.matches("(?:(?:방금|지금|방금찍은|지금찍은)?(?:이|이거|이것|이게|이사진|이사진을|이거좀|이것좀|이걸|사진|사진을|사진좀|사진속|사진속에|눈앞에|앞에)?(?:좀|한번)?(?:뭐야|모야|머야|뭐예요|뭐에요|뭔데|뭘까|뭔지알려줘|무엇인지알려줘|뭐가보여|뭐가있어|뭔지설명해줘|설명해|설명해줘|설명좀해줘|설명해주세요|설명해줄래|설명해봐|읽어줘))");
    }
    static boolean singleNewFile(java.util.List<String> files, String previous, String newest) {
        if (previous == null || newest == null || previous.equalsIgnoreCase(newest)) return false;
        String base = previous.substring(previous.lastIndexOf('/') + 1);
        int greater = 0;
        boolean found = false;
        for (String f : files) {
            if (previous.equalsIgnoreCase(f)) { found = true; continue; }
            if (f.substring(f.lastIndexOf('/') + 1).compareToIgnoreCase(base) > 0) {
                if (!newest.equalsIgnoreCase(f)) return false;
                ++greater;
            }
        }
        return found && greater == 1;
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
