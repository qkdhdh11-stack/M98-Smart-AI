package io.github.qkdhdh11stack.m98smartai;

import java.util.Locale;

/**
 * User-selected local speech phrase: "야! 안경".
 * This only inspects text returned from an explicitly started speech session.
 * It does NOT alter M98 firmware's built-in wake word or listen continuously.
 */
final class WakePhrase {
    static final String DISPLAY = "야! 안경";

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
        String normalized = raw.replaceFirst("^[\\s!！.,，。?？]+", "")
                .toLowerCase(Locale.KOREA);
        // Supported variants from Korean ASR include "야 안경", "야! 안경", "야안경".
        java.util.regex.Matcher match = java.util.regex.Pattern.compile(
                "^야\\s*[!！,.]?\\s*안경(?:[!！,.?？\\s]+|$)")
                .matcher(normalized);
        if (match.find()) {
            return new Result(true, normalized.substring(match.end()).trim());
        }
        if (normalized.matches("^야\\s*[!！,.]?\\s*안경$"))
            return new Result(true, "");
        return new Result(false, raw);
    }

    private WakePhrase() {}
}
