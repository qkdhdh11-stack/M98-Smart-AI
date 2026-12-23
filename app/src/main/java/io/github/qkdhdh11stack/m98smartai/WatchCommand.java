package io.github.qkdhdh11stack.m98smartai;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** An explicit final send command can refer to this sentence or the previous user turn.
 * Never accepts the assistant's reply, audio from idle time, or a stored chat log. */
final class WatchCommand {
    // A dictation engine can insert a sentence boundary after 이거, or a comma
    // after 워치로. Apply these allowances only inside the final command.
    private static final String PAUSE = "[\\s\\p{Zs}.,，、。…]*";
    private static final String WATCH = "(?:(?:스마트\\s*)?[워와]\\s*치|(?<![a-zA-Z])(?i:watch))";
    private static final String SEND =
        "(?:좀\\s*)?보\\s*내(?:\\s*(?:줘(?:요)?|줄래(?:요)?|주세요))?[\\s.!?,。！？…~]*$";
    private static final Pattern END = Pattern.compile(
        "(?:(?:이\\s*거(?:를)?|이걸|이것(?:을)?|방금\\s*(?:한\\s*)?말(?:을)?)" + PAUSE + ")?" +
        "(?:" + WATCH + "|시\\s*계)\\s*(?:로|에)" + PAUSE + SEND);
    // A misheard destination must never authorize a send or become its payload.
    private static final Pattern UNCLEAR = Pattern.compile("(?:어\\s*찌|위\\s*치)\\s*로" + PAUSE + SEND);
    private static final Pattern FILLER = Pattern.compile("[\\s.!?,。！？…~]*(?:아+|어+|음+|으+)[\\s.!?,。！？…~]*");
    static boolean unclear(String text) { return UNCLEAR.matcher(text).find(); }
    static boolean filler(String text) { return FILLER.matcher(text).matches(); }
    static final String RETRY = "워치 전송 명령을 확인하지 못했어. 문장 끝에 ‘워치로 보내줘’라고 다시 말해 줘.";
    // Normalize only the spoken airport name in a confirmed Chinese send.
    private static final Pattern WEIHAI_AIRPORT = Pattern.compile(
            "(?<![가-힣])(?:왜|웨|와)\\s*이\\s*하\\s*이\\s*공\\s*항");
    static String spokenSource(String text,String lang) {
        return "zh".equals(lang) ? WEIHAI_AIRPORT.matcher(text).replaceAll("웨이하이 공항") : text;
    }

    // Ordinary QA has no watch delivery capability. Never treat generated
    // first-person status text as a receipt or feed it back into the history.
    private static final Pattern DEVICE = Pattern.compile("[워와]치|시계|(?i:watch)");
    private static final Pattern CLAIM = Pattern.compile(
            "보냈|보내드렸|보내놨|보내놓았|보내뒀|보내두었|(?:전송|송신|전달|발송|보내기)(?:을|이|이요)?(?:완료|성공|했|하였|됐|되었|해드렸|드렸|됨)");
    static boolean unverifiedReply(String question,String response) {
        String reply=response.replaceAll("[\\s\\p{Zs}*]","");
        return CLAIM.matcher(reply).find() && (DEVICE.matcher(reply).find()
                || DEVICE.matcher(question.replaceAll("[\\s\\p{Zs}]","")).find());
    }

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
