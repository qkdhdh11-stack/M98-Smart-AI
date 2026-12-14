package io.github.qkdhdh11stack.m98smartai;

/** A single language index determines recognition, translation and spoken output. */
final class InterpretationDirection {
    static final String[] NAMES = {
        "영어", "일본어", "중국어", "베트남어", "태국어", "한국어",
        "스페인어", "프랑스어", "독일어", "이탈리아어", "포르투갈어",
        "러시아어", "아랍어", "힌디어", "인도네시아어", "말레이어",
        "필리핀어", "터키어", "네덜란드어", "폴란드어", "우크라이나어",
        "스웨덴어", "노르웨이어", "덴마크어", "핀란드어", "그리스어",
        "체코어", "헝가리어", "루마니아어", "히브리어", "벵골어"
    };
    static final String[] LOCALES = {
        "en-US", "ja-JP", "zh-CN", "vi-VN", "th-TH", "ko-KR",
        "es-ES", "fr-FR", "de-DE", "it-IT", "pt-PT",
        "ru-RU", "ar-SA", "hi-IN", "id-ID", "ms-MY",
        "fil-PH", "tr-TR", "nl-NL", "pl-PL", "uk-UA",
        "sv-SE", "nb-NO", "da-DK", "fi-FI", "el-GR",
        "cs-CZ", "hu-HU", "ro-RO", "he-IL", "bn-BD"
    };

    static final int KOREAN = 5;
    final int from, to;

    InterpretationDirection(int from, int to) {
        if (from < 0 || from >= NAMES.length || to < 0 || to >= NAMES.length)
            throw new IllegalArgumentException("Invalid language index");
        this.from = from;
        this.to = to;
    }

    InterpretationDirection reversed() { return new InterpretationDirection(to, from); }
    String sourceName() { return NAMES[from]; }
    String targetName() { return NAMES[to]; }
    String sourceTag() { return LOCALES[from]; }
    String targetTag() { return LOCALES[to]; }

    // Retain the four ordinary choices. A reversed pair can have a fifth, e.g. Thai.
    int[] targetChoices() {
        if (to == KOREAN || to <= 2) return new int[]{KOREAN, 0, 1, 2};
        return new int[]{KOREAN, 0, 1, 2, to};
    }
    int targetPosition() {
        int[] choices = targetChoices();
        for (int i = 0; i < choices.length; i++) if (choices[i] == to) return i;
        throw new IllegalStateException("Missing target");
    }
}
