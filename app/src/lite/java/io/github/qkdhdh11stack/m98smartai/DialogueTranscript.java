package io.github.qkdhdh11stack.m98smartai;

import java.util.regex.Pattern;

/** Filter recognizer annotations before touching the UI, prompt, history, actions or TTS. */
final class DialogueTranscript {
    private static final String LABEL = "(?:(?:background|ambient|keyboard|typing|mechanical|room|other|loud)[ _-]*)?" +
            "(?:noises?|no[_ -]?speech|non[_ -]?speech|silence|silent|inaudible|unintelligible|unknown|unk|" +
            "typing|clicks?|keyboard|music|cough|breath(?:ing)?|laughter|applause|sound|무음|침묵|인식\\s*실패|" +
            "말소리\\s*없음|음성\\s*없음|(?:배경|주변|키보드|타자|기계|기침)?\\s*(?:소음|잡음|노이즈|소리)|음악)";
    private static final Pattern MARKER = Pattern.compile(
            "(?i)[<\\[({【〈]\\s*[/|]?\\s*" + LABEL + "(?:\\s*[:：][^>\\])}】〉\\n]{0,60})?\\s*[/|]?\\s*[>\\])}】〉]");
    private static final Pattern CAPTION = Pattern.compile(
            "(?i)^(?:(?:배경|주변)?(?:잡음|소음|노이즈)|(?:키보드|타자|자판|마우스|클릭|기계|카드|타이핑)" +
            "(?:나기계|나카드)?(?:을|를|이|가)?(?:치는|누르는|두드리는|치는듯한|입력하는|클릭하는|타이핑하는)?소리)" +
            "(?:(?:가|이)?(?:납니다|나요|들립니다|들리네요|들려요|들림|들린다)|네요|예요|이에요|입니다|같아요|인것같아요)?[.!…]*$");
    private static final Pattern EMPTY = Pattern.compile(
            "(?i)^(?:noise|background[ _-]?noise|no[ _-]?speech|silence|inaudible|인식실패|말소리없음|음성없음|무음|침묵|(?:타닥|딸깍){2,})[.!…]*$");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]");
    // Ignore isolated transcribed laughter, never strip characters from a real sentence.
    private static final Pattern LAUGH_ONLY = Pattern.compile(
            "[\\p{P}~]*[ㅋㅎᄏᄒ][\\p{P}~]*[ㅋㅎᄏᄒ][ㅋㅎᄏᄒ\\p{P}~]*");

    // A glasses clip is at most 25 seconds long. Match only a standalone offset
    // or subtitle range, never a time embedded in a sentence or a clock like 09:30.
    private static final String OFFSET = "00[:：]00[:：](?:[01][0-9]|2[0-5])(?:[.,][0-9]{1,3})?";
    private static final Pattern TIME_ONLY = Pattern.compile(
            "[\\[（(【<]?" + OFFSET + "(?:(?:-->|→|[-–—~])" + OFFSET + ")?[\\]）)】>]?[.!。…]*");

    private static String compact(String text) {
        return text.replaceAll("[\\s\\p{Zs}\"'‘’“”*※\u200B\uFEFF]", "")
                .replace('［','[').replace('］',']');
    }

    static boolean timecodeOnly(String raw) {
        return raw != null && raw.length() <= 16000 && TIME_ONLY.matcher(compact(raw)).matches();
    }

    static String clean(String raw) {
        if (raw == null || raw.length() > 16000) return "";
        String decoded = raw.replace("&lt;", "<").replace("&gt;", ">")
                .replace('＜','<').replace('＞','>').replace('［','[').replace('］',']')
                .replace("\u200B", "").replace("\uFEFF", "");
        String text = MARKER.matcher(decoded).replaceAll(" ").replaceAll("\\s+", " ").trim();
        text = text.replaceFirst("^[,，.。…!！\\s]+", "").trim();
        if (!WORD.matcher(text).find()) return "";
        String compact = compact(text);
        if (TIME_ONLY.matcher(compact).matches() || LAUGH_ONLY.matcher(compact).matches() ||
                EMPTY.matcher(compact).matches() || CAPTION.matcher(compact).matches()) return "";
        return text;
    }

    private DialogueTranscript() {}
}

