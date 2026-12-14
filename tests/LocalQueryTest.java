package io.github.qkdhdh11stack.m98smartai;
import static io.github.qkdhdh11stack.m98smartai.LocalQuery.Kind.*;
public final class LocalQueryTest {
    static void check(String s,LocalQuery.Kind k,String word){
        LocalQuery q=LocalQuery.parse(s);
        if(q==null||q.kind!=k||!q.place.equals(word))throw new AssertionError(s+" / "+(q==null?"null":q.place));
    }
    public static void main(String[] args){
        for(String s:new String[]{"현재 날씨는?","지금 여기 날씨 어때?","여기 날씨 알려 줘","날씨","현재 기온은?","지금 몇 도야?"})check(s,CURRENT,"");
        check("오늘 날씨는?",TODAY,"");check("내일 날씨 알려줘",TOMORROW,"");
        check("여기 어디야?",PLACE,"");check("길 안내 종료",STOP,"");
        check("서울역까지 길 안내해 줘",WALK,"서울역");
        check("여기서 시청까지 어떻게 가?",WALK,"시청");
        check("내포 우체국 가는 길 알려줘",WALK,"내포 우체국");
        check("서울역으로 길 안내해 줘",WALK,"서울역");
        for(String s:new String[]{"서울 날씨는?","기온이 뭐야","오늘 날씨는 영어로 뭐야","길 안내에 대해 알려줘","여기 어디야? 이거 워치로 보내줘","길 안내하지 마","내일 일기 쓰기","안녕","<noise>","워치로 보내 줘","날씨가 좋은 날의 시를 써 줘"})
            if(LocalQuery.parse(s)!=null)throw new AssertionError(s);
        if(!LocalQuery.heading(-90).equals("서쪽")||!LocalQuery.sky(63).equals("비")||!LocalQuery.sky(0).equals("맑음"))throw new AssertionError();
        System.out.println("Local voice intents, explicit destinations, unrelated speech and weather codes OK.");
    }
}
