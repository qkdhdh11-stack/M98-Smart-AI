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
        WakePhrase.Result r1 = WakePhrase.parse("야! 안경 오늘 며칠이야");
        yes(r1.invoked, "야! 안경 phrase should invoke");
        yes(r1.command.equals("오늘 며칠이야"), "command separation");

        WakePhrase.Result r2 = WakePhrase.parse("야 안경");
        yes(r2.invoked && r2.command.isEmpty(), "standalone call");

        WakePhrase.Result r3 = WakePhrase.parse("안녕하세요");
        yes(!r3.invoked && "안녕하세요".equals(r3.command), "no false wake");

        WakePhrase.Result r4 = WakePhrase.parse("야안경! 지금 몇시야?");
        yes(r4.invoked, "combined form");
        yes(r4.command.equals("지금 몇시야?"), "combined form command");

        yes(OfflineQuickAnswer.answer("지금 몇시야", -1) != null, "offline clock");
        yes(OfflineQuickAnswer.answer("안경 배터리", 84).contains("84퍼센트"), "battery response");
        yes(OfflineQuickAnswer.answer("안경 배터리", -1).contains("받지 못했어"), "unknown battery");
        yes(OfflineQuickAnswer.answer("오늘 날씨", -1) == null, "never invent current weather");
        System.out.println("Wake phrase and offline quick-answer smoke tests passed");
    }
}
