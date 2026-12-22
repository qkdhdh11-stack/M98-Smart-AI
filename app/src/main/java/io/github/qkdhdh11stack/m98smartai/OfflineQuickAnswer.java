package io.github.qkdhdh11stack.m98smartai;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A tiny offline fallback only for clearly recognized local facts.
 * Avoid making up weather, navigation, medical or other live facts.
 */
final class OfflineQuickAnswer {
    // A conversational reply cannot start a device timer. Only match a direct
    // request, not a question about timers or text intended for the watch.
    private static final String DURATION =
            "(?:[0-9]{1,4}|[영일이삼사오육칠팔구십백천]{1,6}|한|두|세|네|다섯|여섯|일곱|여덟|아홉|열|스무)(?:초|분|시간)";
    private static final Pattern TIMER = Pattern.compile(
            "(?:(?:" + DURATION + "(?:짜리)?)?타이머(?:를)?|타이머(?:를)?" +
            DURATION + "(?:로|동안)?)(?:좀)?(?:실행해?|시작해?|설정해?|맞춰|켜|돌려|해|틀어|작동시켜)" +
            "(?:줘요?|주세요|줄래요?)?");
    // Match only a complete clock request. Never extract one from a translation,
    // countdown or watch command, even if the recognizer inserted punctuation.
    private static final String NOW = "(?:지금은?|현재는?)?";
    private static final String ASK = "(?:좀)?(?:알려|말해)(?:줘|주세요|줄래요?)";
    private static final Pattern CLOCK = Pattern.compile(
            NOW + "(?:몇시(?:야아?|여|지|죠|예요|에요|인가요|입니까|니|냐|인데|인지"+ASK+")?"+
            "|시간(?:이)?몇시(?:야|지|죠|예요|에요|인가요|니)?|시간(?:을)?"+ASK+")"+
            "|(?:지금|현재)시간");
    private static final Pattern CLOCK_AND_DAY = Pattern.compile(
            NOW+"몇시(?:고|이고|야(?:그리고)?|지(?:그리고)?)(?:오늘(?:은|이)?)?무슨요일(?:이야|이지|인가요|이에요|이니|이죠)?");
    private static final Pattern DATE = Pattern.compile(
            "오늘(?:은|이)?(?:(?:몇월)?(?:며칠|몇일|무슨요일)(?:이야|이지|인가요|이에요|이니|인지알려줘)?"+
            "|날짜(?:(?:를)?알려줘|(?:가|는)?뭐야|가어떻게돼)?)");

    private static String compact(String text) {
        return text==null ? "" : text.replaceAll("[?!！？。.,…\\s]","");
    }

    static boolean timerRequest(String text) {
        return text!=null && text.length()<=100 && TIMER.matcher(compact(text)).matches();
    }

    static boolean clockQuestion(String text) {
        return text!=null && text.length()<=100 && CLOCK.matcher(compact(text)).matches();
    }

    // Explicit Korean counting requests only. Keep ranges bounded for spoken output.
    private static final String NUMBER = "([0-9]{1,3}|[가-힣]{1,4})";
    private static final Pattern COUNT = Pattern.compile(
            "^(?:숫자(?:를)?)?(?:천천히)?" + NUMBER + "부터" + NUMBER +
            "까지(?:숫자(?:를)?)?(?:좀)?(?:천천히)?(?:하나씩)?(?:세어?|헤아려)" +
            "(?:줘요?|주세요|줄래요?)?[.?!？！。…]*$");
    private static final String[] UNITS = {"","일","이","삼","사","오","육","칠","팔","구"};
    private static final String[] NATIVE_UNITS = {"","하나","둘","셋","넷","다섯","여섯","일곱","여덟","아홉"};
    private static final String[] NATIVE_TENS = {"","열","스물","서른","마흔","쉰","예순","일흔","여든","아흔"};

    private static int number(String token) {
        if (token.matches("[0-9]{1,3}")) return Integer.parseInt(token);
        if ("영".equals(token) || "공".equals(token)) return 0;
        if ("백".equals(token)) return 100;
        for (int i=1; i<100; i++) {
            int tens=i/10, units=i%10;
            String prefix=tens==0 ? "" : tens==1 ? "십" : UNITS[tens]+"십";
            if ((prefix+UNITS[units]).equals(token) ||
                    (NATIVE_TENS[tens]+NATIVE_UNITS[units]).equals(token)) return i;
        }
        return -1;
    }

    private static String count(String spoken) {
        if (spoken.length()>100 || !spoken.contains("부터")) return null;
        String clean=spoken.trim().replaceAll("\\s+","");
        Matcher match=COUNT.matcher(clean);
        if (!match.matches()) return null;
        int from=number(match.group(1)), to=number(match.group(2));
        if (from<0 || to<0 || from>100 || to>100) return null;
        StringBuilder out=new StringBuilder();
        String pause=clean.contains("천천히") ? ". " : ", ";
        int step=from<=to ? 1 : -1;
        for (int i=from;;i+=step) {
            if (i!=from) out.append(pause);
            out.append(i);
            if (i==to) return out.append('.').toString();
        }
    }

    static boolean shortQuestion(String spoken){
        if(spoken==null || spoken.length()>100)return false;
        String clean=compact(spoken);
        return clockQuestion(spoken) || DATE.matcher(clean).matches() ||
                CLOCK_AND_DAY.matcher(clean).matches() || count(spoken)!=null;
    }

    static String answer(String spoken, int glassesBattery) {
        if (spoken == null) return null;
        String sequence=count(spoken);
        if (sequence!=null) return sequence;
        String text = compact(spoken);
        if (text.isEmpty()) return null;
        if (timerRequest(spoken)) return "타이머 요청으로 들렸어. 이 앱에서는 타이머를 시작할 수 없어.";
        if (text.contains("안경배터리") || text.contains("안경충전") ||
                text.equals("배터리몇퍼센트") || text.equals("안경몇퍼센트")) {
            if (glassesBattery >= 0 && glassesBattery <= 100)
                return "안경 배터리는 " + glassesBattery + "퍼센트야.";
            return "아직 안경 배터리 정보를 받지 못했어. 안경 연결 상태를 확인해 줘.";
        }
        if (text.length()<=100 && CLOCK_AND_DAY.matcher(text).matches()) {
            return new SimpleDateFormat("지금은 a h시 m분이고 오늘은 EEEE이야.",Locale.KOREA).format(new Date());
        }
        if (clockQuestion(spoken)) {
            return "지금은 " +
                new SimpleDateFormat("a h시 m분", Locale.KOREA).format(new Date()) + "이야.";
        }
        if (DATE.matcher(text).matches()) {
            return "오늘은 " +
                new SimpleDateFormat("yyyy년 M월 d일 EEEE", Locale.KOREA).format(new Date()) + "이야.";
        }
        return null;
    }

    private OfflineQuickAnswer() {}
}
