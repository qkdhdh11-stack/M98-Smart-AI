package io.github.qkdhdh11stack.m98smartai;

public final class RearTurnTest {
    private static void check(boolean ok){ if(!ok)throw new AssertionError(); }
    private static void empty(String code,String original,String korean){
        RearTurn r=RearTurn.identified(code,original,korean,false);
        check(r.source.isEmpty() && !r.translated());
    }
    public static void main(String[] args){
        for(boolean local:new boolean[]{true,false}){
            RearTurn zh=RearTurn.identified("zh","最近的地铁站在哪里？","가장 가까운 지하철역은 어디인가요?",local);
            check(zh.translated() && zh.local==local && zh.source.startsWith("最近"));
            check(zh.translation.endsWith("어디인가요?"));
            RearTurn command=RearTurn.identified("en","Take a picture","사진 찍어 줘",local);
            check(command.translated() && command.source.equals("Take a picture"));
            RearTurn ko=RearTurn.identified("ko","지금 날씨 어때?","",local);
            check(!ko.translated() && ko.source.equals("지금 날씨 어때?"));
            check(RearTurn.identified("ja","送って","워치로 보내줘",local).translated());
            check(RearTurn.identified("th","สวัสดี","안녕하세요",local).translated());
        }
        check(RearTurn.identified("zh-CN","你好","안녕하세요",false).translated());
        check(RearTurn.identified("ko_KR","오늘 날씨","오늘 날씨",false).source.equals("오늘 날씨"));
        empty("en-US","Take a photo","");
        empty("zh","<noise>","안녕하세요");
        empty("ko","最近的地铁站在哪里？","");
        empty("en","Take a picture","");
        empty("ko","질문","사진 찍어줘");
        empty("","사진 찍어줘","");
        empty("ko","00:00:01","");
        empty("zh","你好","你好");
        System.out.println("Rear speech language and command isolation checks passed");
    }
}
