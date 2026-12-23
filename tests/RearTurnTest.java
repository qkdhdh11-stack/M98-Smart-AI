package io.github.qkdhdh11stack.m98smartai;

public final class RearTurnTest {
    private static void check(boolean ok){ if(!ok)throw new AssertionError(); }
    private static void empty(String code,String original,String korean){
        RearTurn r=RearTurn.identified(code,original,korean,false);
        check(r.source.isEmpty() && !r.translated());
    }
    public static void main(String[] args)throws Exception{
        PocketControls keys=new PocketControls();
        byte[] tap={(byte)0xac,0x55,0,3,(byte)0xfc,1,(byte)0xfd};
        check(!keys.finishTap(tap,1000,true));
        check(keys.interpretationTap(tap,2000,true,true)==PocketControls.Step.INTERPRET);
        check(!keys.finishTap(tap,2200,true) && !keys.finishTap(tap,4100,false));
        check(keys.finishTap(tap,4200,true) && !keys.finishTap(tap,4310,true));
        check(PocketControls.previewWords("미리보기 찍어 줘.") && PocketControls.previewWords("메뉴판 찍어 줘"));
        check(!PocketControls.previewWords("미리보기 찍지 마") && !PocketControls.previewWords("이전 사진 보여 줘"));
        RearTurn ai=RearTurn.identified("ko","무슨 뜻이야?","",false).withAnswer("워치로 보내줘");
        check(ai.source.equals("무슨 뜻이야?") && !ai.translated() && ai.draft.equals("워치로 보내줘"));
        check(RearTurn.quiet().withAnswer("응").draft.isEmpty());
        check(RearTurn.identified("zh","你好","안녕하세요",false).withAnswer("응").draft.isEmpty());
        RearTurn cloud=RearTurn.identified("zh","你好","안녕하세요",false);
        RearTurn phone=RearTurn.identified("zh","您好","안녕하십니까",true);
        java.util.concurrent.atomic.AtomicInteger attempts=new java.util.concurrent.atomic.AtomicInteger();
        check(ShortRecognition.interpret(()->cloud,()->{attempts.incrementAndGet();return phone;},()->true,500)==cloud);
        check(attempts.get()==0);
        check(ShortRecognition.interpret(()->{Thread.sleep(2000);return cloud;},()->phone,()->true,10)==phone);
        check(ShortRecognition.interpret(()->{Thread.sleep(60);return cloud;},()->ai,()->true,0)==cloud);
        check(ShortRecognition.interpret(()->{throw new java.io.IOException();},()->phone,()->true,5)==phone);
        check(ShortRecognition.interpret(()->cloud,()->phone,()->false,0).source.isEmpty());
        java.util.concurrent.CountDownLatch localStarted=new java.util.concurrent.CountDownLatch(1);
        check(ShortRecognition.interpret(()->{
            check(localStarted.await(1,java.util.concurrent.TimeUnit.SECONDS));
            return cloud;
        },()->{localStarted.countDown();return phone;},()->true,1400)==cloud);
        check(ShortRecognition.interpret(()->{Thread.sleep(390);return RearTurn.quiet();},
                ()->phone,()->true,900)==phone);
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
