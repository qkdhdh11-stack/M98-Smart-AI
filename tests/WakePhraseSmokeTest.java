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

        yes(WakePhrase.parse("Hey Alice, 지금 몇 시야?").command.equals("지금 몇 시야?"),"mixed wake");
        yes(!WakePhrase.parse("Hey Alice라는 뜻이 뭐야?").invoked,"embedded name");
        WakePhrase.Result r4 = WakePhrase.parse("헤이엘리스! 지금 몇시야?");
        yes(r4.invoked, "combined form");
        yes(r4.command.equals("지금 몇시야?"), "combined form command");
        WakePhrase.Result repeated = WakePhrase.parse("헤이 엘리스, 헤이 앨리스. 헤이엘리스! 헤이 엘리스 지금 몇 시야?");
        yes(repeated.invoked && repeated.command.equals("지금 몇 시야?"), "repeated wake prefix");
        yes(WakePhrase.parse("헤이 엘리스… 헤이 엘리스!").command.isEmpty(), "only repeated calls");
        yes(WakePhrase.parse("헤이 엘리스, 헤이 엘리스라는 말이 무슨 뜻이야?").command
                .equals("헤이 엘리스라는 말이 무슨 뜻이야?"), "preserve a name within a question");
        yes(!WakePhrase.parse("내가 헤이 엘리스라고 하면 돼?").invoked, "do not strip non-leading words");

        yes(OfflineQuickAnswer.answer("지금 몇시야", -1) != null, "offline clock");
        for (String time : new String[]{"지금 몇 시야?", "지금 몇 시지?", "지금 몇 시예요?",
                "지금 시간 알려 줘.", "현재 몇 시인지 알려 줘", "몇 시야?"}) {
            yes(OfflineQuickAnswer.clockQuestion(time), time);
            yes(!OfflineQuickAnswer.timerRequest(time), time);
            yes(OfflineQuickAnswer.answer(time,-1).startsWith("지금은 "), time);
        }
        for (String time : new String[]{"지금은 몇 시야?", "지금 시간 좀 알려 주세요.",
                "지금 몇 시여?", "현재 시간이 몇 시죠?", "지금 몇 시인지 말해줘", "지금 몇 시야아?"})
            yes(OfflineQuickAnswer.clockQuestion(time),time);
        for (String both : new String[]{"지금 몇 시고 오늘은 무슨 요일이야?", "지금 몇 시야? 그리고 오늘 무슨 요일이지?"}) {
            String reply=OfflineQuickAnswer.answer(both,-1);
            yes(reply!=null && reply.contains("시 ") && reply.contains("분이고 오늘은 ") && reply.endsWith("요일이야."),both);
        }
        for (String other : new String[]{"지금 몇 시고 오늘은 무슨 요일이야? 워치로 보내줘",
                "지금 몇 시야? 영어로 번역해 줘", "지금은 몇 시야? 내일 날씨도 알려 줘", "지금 몇 시간 남았어?"})
            yes(OfflineQuickAnswer.answer(other,-1)==null,other);
        for (String timer : new String[]{"3초 타이머 실행해줘", "3초 타이머 실행해 줘.",
                "삼 초 타이머 시작해 줘", "타이머를 3초로 설정해 줘", "5분짜리 타이머 맞춰줘"}) {
            yes(OfflineQuickAnswer.timerRequest(timer), timer);
            yes(!OfflineQuickAnswer.clockQuestion(timer), timer);
            yes(OfflineQuickAnswer.answer(timer,-1).contains("시작할 수 없어"), timer);
        }
        for (String other : new String[]{"3초 타이머 실행해 줘 워치로 보내줘", "타이머를 설정하는 방법",
                "타이머가 뭐야?", "지금 몇 시야 영어로 말해 줘", "3초 타이머 실행하지 마",
                "사진 찍어 줘", "오후 3시까지 몇 시간 남았어?"}) {
            yes(!OfflineQuickAnswer.timerRequest(other) && !OfflineQuickAnswer.clockQuestion(other), other);
        }
        yes(OfflineQuickAnswer.answer("안경 배터리", 84).contains("84퍼센트"), "battery response");
        yes(OfflineQuickAnswer.answer("안경 배터리", -1).contains("받지 못했어"), "unknown battery");
        yes(OfflineQuickAnswer.answer("오늘 날씨", -1) == null, "never invent current weather");
        for (String q : new String[]{"오늘 며칠이야?", "오늘이 며칠이지", "오늘은 몇 월 며칠이야?",
                "오늘 몇 일이야", "오늘 날짜가 뭐야?", "오늘 날짜를 알려줘", "오늘 무슨 요일이야?"}) {
            yes(OfflineQuickAnswer.answer(q,-1).startsWith("오늘은 "), q);
        }
        for (String q : new String[]{"오늘 며칠이야 영어로 번역해 줘", "오늘 날씨는?", "오늘 날짜를 워치로 보내줘"})
            yes(OfflineQuickAnswer.answer(q,-1)==null,q);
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
