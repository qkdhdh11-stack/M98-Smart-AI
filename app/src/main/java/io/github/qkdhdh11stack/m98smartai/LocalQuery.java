package io.github.qkdhdh11stack.m98smartai;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only an explicit request about the user's surroundings may activate a location lookup. */
final class LocalQuery {
    enum Kind { CURRENT, TODAY, TOMORROW, PLACE, WALK, STOP }
    final Kind kind;
    final String place;
    LocalQuery(Kind k,String p) { kind=k;place=p; }
    private static final Pattern WALK=Pattern.compile(
        "^(?:여기서|여기에서|현재 위치에서|지금 위치에서)?\\s*(.{1,80}?)(?:까지|으로|로|에)?\\s*" +
        "(?:가는\\s*길(?:을|은)?|길\\s*안내(?:를)?|가는\\s*방법|어떻게\\s*가|얼마나\\s*멀어|거리(?:가)?\\s*얼마야)" +
        "(?:\\s*(?:좀|해|해줘|해 줘|해주세요|해 주세요|줘|알려 줘|알려줘|주세요|야|요|할래|줄래))*$");
    // Keep the whole utterance anchored. Mentions, translation requests and
    // named destinations must not turn into a request for the device location.
    private static final String MY_AREA = "(?:내가|제가|우리가|저희가)(?:지금|현재)?있는(?:곳|지역|위치|동네)";
    private static final String WHERE = "어디(?:야|예요|에요|인가요|죠|지|니|입니까|에?있(?:어|어요|나요))";
    private static final Pattern PLACE = Pattern.compile(
        "(?:지금|현재)?(?:" +
        "(?:내위치|현재위치)(?:는)?|" +
        "(?:내위치|현재위치|여기|이곳|" + MY_AREA + ")(?:은|는|이|가)?(?:지금)?" + WHERE + "|" +
        "(?:내위치|현재위치|여기위치|" + MY_AREA + ")(?:을|를)?(?:좀)?알려(?:줘|주세요|줄래)|" +
        "(?:나|내가|제가|우리|우리가|저희가)(?:지금|현재)?" + WHERE + ")");
    private static final Pattern WEATHER = Pattern.compile(
        "(?:현재|지금|오늘|내일|우리동네|여기|이곳|내위치|현재위치|동네|이근처|근처|바깥|밖|의|은|는|에|지금여기|" +
        MY_AREA + "){0,5}" +
        "(?:날씨|기온|온도|몇도|비(?:가)?와|비(?:가)?올까|눈(?:이)?와)" +
        "(?:은|는|가|이|를|좀|가어때|어때|어때요|어떤가요|어떻게돼|어떻게되니|어떤지|야|니|" +
        "알려줘|알려주세요|알려줄래|말해줘|몇도야|어떻지|어때지|어떨까){0,4}");
    static LocalQuery parse(String raw) {
        if(raw==null || raw.length()>140)return null;
        String q=raw.trim().replaceFirst("[?!.,？。！…]+$","").trim();
        String s=q.replaceAll("\\s+","");
        if(s.matches("(?:길안내|도보안내|안내)(?:종료|중지|그만|멈춰|끝내줘)"))return new LocalQuery(Kind.STOP,"");
        String spoken=s.replace(",","").replace("，","");
        if(PLACE.matcher(spoken).matches())return new LocalQuery(Kind.PLACE,"");
        if(WEATHER.matcher(spoken).matches())
            return new LocalQuery(s.contains("내일")?Kind.TOMORROW:s.contains("오늘")?Kind.TODAY:Kind.CURRENT,"");
        Matcher m=WALK.matcher(q);
        if(m.matches()){
            String name=m.group(1).trim();
            if(name.length()>1 && !name.matches(".*(?:자동차|운전|차량|자전거|버스 타고|차로 가는|지하철 타고|번역|예시|방법을|내비게이션).*"))
                return new LocalQuery(Kind.WALK,name);
        }
        return null;
    }
    static String heading(double degrees) {
        int n=(int)Math.floor(((degrees%360+360)%360+22.5)/45);
        return new String[]{"북","북동","동","남동","남","남서","서","북서"}[n%8]+"쪽";
    }
    static String distance(double meters) {
        return meters>=1000?String.format(Locale.KOREA,"%.1f킬로미터",meters/1000):
                Math.max(1,Math.round(meters/5))*5+"미터";
    }
    static String sky(int code) {
        switch(code) {
            case 0:return "맑음";
            case 1:return "대체로 맑음";
            case 2:return "구름 조금";
            case 3:return "흐림";
            case 45:case 48:return "안개";
            case 51:case 53:case 55:return "이슬비";
            case 56:case 57:case 66:case 67:return "어는 비";
            case 61:case 63:case 65:return "비";
            case 71:case 73:case 75:case 77:case 85:case 86:return "눈";
            case 80:case 81:case 82:return "소나기";
            case 95:case 96:case 99:return "뇌우";
            default:return "하늘 상태 미확인";
        }
    }
}
