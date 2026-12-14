package io.github.qkdhdh11stack.m98smartai;

/** Optional leading native invocation in an already active M98 speech stream. */
final class WakePhrase {
    static final String DISPLAY = "헤이 엘리스";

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
        java.util.regex.Matcher match = java.util.regex.Pattern.compile(
                "^헤이\\s*[!！,.]?\\s*[엘앨]리스(?:[!！,.?？\\s]+|$)")
                .matcher(normalized);
        if (match.find()) return new Result(true, normalized.substring(match.end()).trim());
        return new Result(false, raw);
    }

    private WakePhrase() {}
}
