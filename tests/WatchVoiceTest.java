package io.github.qkdhdh11stack.m98smartai;

public final class WatchVoiceTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("watch voice");
    }
    public static void main(String[] args) {
        for (String command : new String[]{"와치로 보내줘.", "워치로 보내 줘", "와 치 로 보내주세요",
                "스마트워치로 보내줘", "watch로 보내줘", "시계로 보내 줘요."}) {
            WatchCommand w=new WatchCommand();
            String text=w.take("왜 이 하이 공항으로 가주세요. "+command,10);
            check("왜 이 하이 공항으로 가주세요.".equals(text));
            check("웨이하이 공항으로 가주세요.".equals(WatchCommand.spokenSource(text,"zh")));
            check(text.equals(WatchCommand.spokenSource(text,"ja")));
            check(text.equals(w.take(command,100)));
            check(w.take(command,130000).isEmpty());
        }
        check("왜 이 하이킹을 해요?".equals(WatchCommand.spokenSource("왜 이 하이킹을 해요?","zh")));
        check(WatchCommand.unclear("위치로 보내줘"));
        for (String input : new String[]{"위치로 보내줘","어찌로 보내줘","와치로 보내지 마","워치로 보내줘 취소",
                "와치로 보내줘라고 말하면 돼?", "웨이하이 공항으로 가 주세요.", "와치로 보냈어?"}) {
            check(new WatchCommand().take(input,10)==null);
        }
        check(WatchCommand.unverifiedReply("왜 이 하이 공항으로 가주세요. 와치로 보내줘.",
                "와이하이 공항으로 가는 경로를 워치로 보냈습니다."));
        check(WatchCommand.unverifiedReply("워치로 보냈니?", "전송 완료했습니다."));
        check(!WatchCommand.unverifiedReply("워치로 보냈니?", "전송 여부를 알 수 없어."));
        check(!WatchCommand.unverifiedReply("워치 사용법", "워치에서 말하기를 눌러 줘."));
        check(!WatchCommand.unverifiedReply("지난 주말", "즐거운 시간을 보냈습니다."));
        System.out.println("Watch variants, previous sentence, expiry, ambiguous sends, names and false claims passed");
    }
}
