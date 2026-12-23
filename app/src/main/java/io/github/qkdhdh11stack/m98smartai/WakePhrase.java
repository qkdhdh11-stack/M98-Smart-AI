package io.github.qkdhdh11stack.m98smartai;

/** Optional leading native invocation in an already active M98 speech stream. */
final class WakePhrase {
    static final String DISPLAY = "헤이 엘리스";
    private static final java.util.regex.Pattern PREFIX = java.util.regex.Pattern.compile(
            "(?:헤이|(?i:hey))\\s*[!！,.，。]?\\s*(?:[엘앨]리스|(?i:alice))(?:[!！,.，。?？…\\s]+|$)");

    static final class Result {
        final boolean invoked;
        final String command;
        Result(boolean invoked, String command) {
            this.invoked = invoked;
            this.command = command;
        }
    }

    static Result parse(String recognized) {
        if (recognized == null) return new Result(false, "");
        String raw = recognized.trim();
        String normalized = raw.replaceFirst("^[\\s!！.,，。?？]+", "");
        // The firmware can omit the invocation or include it in the decoded utterance.
        // Repeated calls can be transcribed together. Only remove whole leading
        // invocations. A name mentioned within the question is still user speech.
        java.util.regex.Matcher match = PREFIX.matcher(normalized);
        int pos = 0;
        while (pos < normalized.length() && match.region(pos, normalized.length()).lookingAt())
            pos = match.end();
        return pos == 0 ? new Result(false, raw) : new Result(true, normalized.substring(pos).trim());
    }

    private WakePhrase() {}
}
