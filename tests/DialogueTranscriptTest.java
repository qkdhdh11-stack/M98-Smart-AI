package io.github.qkdhdh11stack.m98smartai;

public final class DialogueTranscriptTest {
    private static void expect(String raw, String expected) {
        String actual = DialogueTranscript.clean(raw);
        if (!expected.equals(actual)) throw new AssertionError(raw + " -> " + actual);
    }
    public static void main(String[] args) {
        for (String s : new String[]{null,"","<noise>","< Noise >","<|noise|>", "[NOISE]", "〈noise〉",
                "&lt;noise&gt;","[인식 실패]", "무음", "<no_speech>", "＜noise＞", "(typing)",
                "[키보드 소리]", "<noise> <noise> ...", "[잡음] [기침 소리]", "[background noise]",
                "기계를 치는 소리네요.", "카드나 기계를 치는 소리네요", "키보드 소리가 들립니다.",
                "ㅋㅋㅋㅋ","ㅋ ㅋ ㅋ!","[ㅎㅎㅎ]","ㅋㅎㅋ…","<noise> ㅋㅋㅋㅋ","타닥타닥","...","[noise: typing]","<noise>."}) expect(s,"");
        for (String s : new String[]{"ㅋ","ㅋㅋ가 무슨 뜻이야?","수건 두 장 더 주세요. 워치로 보내줘.","응","네","그럼 일본은?", "그럼 중국은?", "그만", "이게 무슨 소리야?",
                "키보드 소리 줄여 줘", "키보드 소리가 왜 이래?", "노이즈 캔슬링이 뭐야?", "기계가 고장 났어",
                "키보드 소리 녹음하는 방법 알려 줘", "음악 틀어 줘", "소음이 뭐야?", "7"}) expect(s,s);
        expect("<noise> 그럼 일본은? [소음]", "그럼 일본은?");
        expect("지금 <noise> 몇 시야?", "지금 몇 시야?");
        System.out.println("Noise markers, keyboard captions, mixed text and real questions passed");
    }
}
