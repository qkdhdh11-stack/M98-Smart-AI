package io.github.qkdhdh11stack.m98smartai;

import java.util.Locale;

/** Shared by both APKs. Keep the first five sender codes compatible with existing watches. */
public final class WatchLanguages {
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

    static final String[] CODES = new String[NAMES.length-1];
    static final String[] LABELS = new String[CODES.length];
    static {
        int n=0;
        for(int i=0;i<NAMES.length;i++) {
            if(i==KOREAN)continue;
            int id=i==0?1:i==1?0:i;
            CODES[n]=code(id);
            LABELS[n++]=NAMES[id];
        }
    }
    public static final String EXTENDED_PATH="/m98/translate/speak/v2";
    static String code(int index) {
        String tag=LOCALES[index];
        return tag.substring(0,tag.indexOf('-'));
    }
    static int index(String key) {
        if(key!=null)for(int i=0;i<LOCALES.length;i++)
            if(i!=KOREAN && code(i).equals(key))return i;
        return -1;
    }
    static boolean legacy(String code) { int i=index(code); return i>=0 && i<5; }
    public static Locale locale(String code) {
        int i=index(code);
        return i<0?null:Locale.forLanguageTag(LOCALES[i]);
    }
    public static String label(String code) {
        int i=index(code);
        return i<0?null:NAMES[i];
    }
    private WatchLanguages() {}
}
