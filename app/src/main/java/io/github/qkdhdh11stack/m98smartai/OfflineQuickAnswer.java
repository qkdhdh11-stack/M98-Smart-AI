package io.github.qkdhdh11stack.m98smartai;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * A tiny offline fallback only for clearly recognized local facts.
 * Avoid making up weather, navigation, medical or other live facts.
 */
final class OfflineQuickAnswer {
    static String answer(String spoken, int glassesBattery) {
        if (spoken == null) return null;
        String text = spoken.trim().replaceAll("[?!！?。.,\\s]", "");
        if (text.isEmpty()) return null;
        if (text.contains("안경배터리") || text.contains("안경충전") ||
                text.equals("배터리몇퍼센트") || text.equals("안경몇퍼센트")) {
            if (glassesBattery >= 0 && glassesBattery <= 100)
                return "안경 배터리는 " + glassesBattery + "퍼센트야.";
            return "아직 안경 배터리 정보를 받지 못했어. 안경 연결 상태를 확인해 줘.";
        }
        if (text.equals("몇시야") || text.equals("지금몇시야") ||
                text.equals("시간알려줘") || text.equals("현재시간") ||
                text.equals("몇시지")) {
            return "지금은 " +
                new SimpleDateFormat("a h시 m분", Locale.KOREA).format(new Date()) + "이야.";
        }
        if (text.equals("오늘며칠이야") || text.equals("오늘날짜") ||
                text.equals("오늘날짜알려줘") || text.equals("오늘무슨요일이야")) {
            return "오늘은 " +
                new SimpleDateFormat("yyyy년 M월 d일 EEEE", Locale.KOREA).format(new Date()) + "이야.";
        }
        return null;
    }

    private OfflineQuickAnswer() {}
}
