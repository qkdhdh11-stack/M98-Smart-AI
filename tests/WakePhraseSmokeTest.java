package io.github.qkdhdh11stack.m98smartai;

/**
 * Zero-dependency Java 17 smoke test run by GitHub Actions.
 * Tests only local phrase parsing and offline quick answers, not actual microphone.
 */
public final class WakePhraseSmokeTest {
    private static void yes(boolean check, String message) {
        if (!check) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        WakePhrase.Result r1 = WakePhrase.parse("헤이 엘리스 오늘 며칠이야");
        yes(r1.invoked, "헤이 엘리스 phrase should invoke");
        yes(r1.command.equals("오늘 며칠이야"), "command separation");

        WakePhrase.Result r2 = WakePhrase.parse("헤이 앨리스");
        yes(r2.invoked && r2.command.isEmpty(), "standalone call");

        yes(!WakePhrase.parse("야 안경").invoked, "retired trigger");
        WakePhrase.Result r3 = WakePhrase.parse("안녕하세요");
        yes(!r3.invoked && "안녕하세요".equals(r3.command), "no false wake");

        WakePhrase.Result r4 = WakePhrase.parse("헤이엘리스! 지금 몇시야?");
        yes(r4.invoked, "combined form");
        yes(r4.command.equals("지금 몇시야?"), "combined form command");

        yes(OfflineQuickAnswer.answer("지금 몇시야", -1) != null, "offline clock");
        yes(OfflineQuickAnswer.answer("안경 배터리", 84).contains("84퍼센트"), "battery response");
        yes(OfflineQuickAnswer.answer("안경 배터리", -1).contains("받지 못했어"), "unknown battery");
        yes(OfflineQuickAnswer.answer("오늘 날씨", -1) == null, "never invent current weather");
        StringBuilder all = new StringBuilder();
        for (int i=1; i<=30; i++) all.append(i).append(i==30 ? "." : ". ");
        for (String request : new String[]{"1부터 30까지 천천히 세어 줘.", "일 부터 삼십 까지 천천히 세 줘!",
                "하나부터 서른까지 천천히 세어주세요", "숫자를 1부터 30까지 천천히 하나씩 세어줘"}) {
            yes(all.toString().equals(OfflineQuickAnswer.answer(request, -1)), request);
        }
        yes("3, 2, 1, 0.".equals(OfflineQuickAnswer.answer("3부터 0까지 세어 줘", -1)), "countdown");
        yes("20.".equals(OfflineQuickAnswer.answer("스물부터 20까지 세어 줘", -1)), "equal bounds");
        for (String other : new String[]{"1부터 30까지 세지 마", "1부터 30까지 세어 줘 워치로 보내줘",
                "1부터 2까지 세어 줘라고 했어", "1부터 10000까지 세어줘", "1부터 30까지 영어로 세어줘",
                "1.5부터 3까지 세어 줘", "1부터 30까지 홀수만 세어 줘"}) {
            yes(OfflineQuickAnswer.answer(other, -1)==null, other);
        }
        System.out.println("Wake phrase and offline quick-answer smoke tests passed");
    }
}
