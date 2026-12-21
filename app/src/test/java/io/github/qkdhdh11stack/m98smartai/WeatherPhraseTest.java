package io.github.qkdhdh11stack.m98smartai;

/** No GPS, network or account needed. Tests only routing of user requests. */
public final class WeatherPhraseTest {
    private static int checks;
    private static void expect(LocalQuery.Kind kind, String... phrases) {
        for (String text : phrases) {
            LocalQuery q = LocalQuery.parse(text);
            if ((q == null ? null : q.kind) != kind) throw new AssertionError(text);
            checks++;
        }
    }
    public static void main(String[] args) {
        expect(LocalQuery.Kind.CURRENT, "지금 내가 있는 곳의 날씨는 어때?", "현재 날씨는?",
                "지금 내가 있는 곳 날씨 알려줘", "제가 지금 있는 지역의 기온은 어때요?",
                "지금 여기 날씨 어때?", "내가 있는 곳은 몇 도야?", "우리가 있는 동네 날씨가 어때?",
                "지금, 제가 있는 곳의 날씨는 어떤가요?", "내 위치 날씨 알려줘", "여기 비 와?");
        expect(LocalQuery.Kind.TODAY, "오늘 내가 있는 곳의 날씨 알려줘", "오늘 날씨 어때?");
        expect(LocalQuery.Kind.TOMORROW, "지금 내가 있는 곳의 내일 날씨는 어때?", "내일 여기 비 올까?");
        expect(LocalQuery.Kind.PLACE, "내 위치 알려줘");
        expect(LocalQuery.Kind.WALK, "서울역까지 길 안내해 줘");
        expect(LocalQuery.Kind.STOP, "길 안내 중지");
        expect(null, "도쿄 날씨 알려줘", "내가 있는 곳의 날씨는 어때 영어로 번역해 줘",
                "지금 내가 있는 곳의 날씨는 어때? 워치로 보내줘", "친구가 있는 곳의 날씨는 어때?",
                "내가 있는 곳의 날씨를 조회하지 마", "내가 있는 곳", "지금 몇 시야?", "날씨라는 단어의 뜻",
                "저기 산 위에 있는 곳의 날씨는 어때?", " ", null);
        System.out.println(checks+" routing checks passed");
    }
}
