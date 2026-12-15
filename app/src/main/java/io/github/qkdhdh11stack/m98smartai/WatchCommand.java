package io.github.qkdhdh11stack.m98smartai;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** An explicit final send command can refer to this sentence or the previous user turn.
 * Never accepts the assistant's reply, audio from idle time, or a stored chat log. */
final class WatchCommand {
    private static final String SEND =
        "\\s*(?:좀\\s*)?보\\s*내(?:\\s*(?:줘(?:요)?|줄래(?:요)?|주세요))?[\\s.!?,。！？…~]*$";
    private static final Pattern END = Pattern.compile(
        "(?:(?:이거(?:를)?|이걸|이것(?:을)?|방금\\s*(?:한\\s*)?말(?:을)?)\\s*[,，]?\\s*)?" +
        "(?:워\\s*치|시\\s*계)\\s*(?:로|에)" + SEND);
    // A misheard destination must never authorize a send or become its payload.
    private static final Pattern UNCLEAR = Pattern.compile("어\\s*찌\\s*로" + SEND);
    private static final Pattern FILLER = Pattern.compile("[\\s.!?,。！？…~]*(?:아+|어+|음+|으+)[\\s.!?,。！？…~]*");
    static boolean unclear(String text) { return UNCLEAR.matcher(text).find(); }
    static boolean filler(String text) { return FILLER.matcher(text).matches(); }
    private String last = "";
    private long saved;
    void clear() { last = ""; saved = 0; }
    void remember(String userSpeech, long now) {
        if (unclear(userSpeech) || filler(userSpeech)) { clear(); return; }
        last = userSpeech.trim();
        saved = now;
    }
    /** null = regular speech, empty = no recent source, otherwise translate only this string. */
    String take(String speech, long now) {
        if (unclear(speech)) { clear(); return null; }
        Matcher command = END.matcher(speech);
        if (!command.find()) return null;
        String before = speech.substring(0,command.start()).replaceFirst("[\\s,，、…]+$", "").trim();
        if (!before.isEmpty()) {
            before = DialogueTranscript.clean(before);
            if (before.isEmpty()) { clear(); return ""; }
            remember(before,now);
        }
        if (now < saved || now-saved > 120000L) clear();
        return last;
    }
}
