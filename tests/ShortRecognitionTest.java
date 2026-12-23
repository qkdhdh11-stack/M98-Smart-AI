package io.github.qkdhdh11stack.m98smartai;

import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class ShortRecognitionTest {
    private static void check(boolean ok){ if(!ok)throw new AssertionError(); }
    private static String[] clock(){return new String[]{"ko","지금 몇 시야?"};}
    public static void main(String[] args)throws Exception{
        for(String s:new String[]{"지금 몇 시야?", "지금 시간", "오늘 며칠이야?", "1부터 10까지 세어 줘."})
            check(OfflineQuickAnswer.shortQuestion(s));
        for(String s:new String[]{"지금 몇 시야 영어로", "지금 몇 시야 워치로 보내줘",
                "10분 타이머 켜 줘","사진 찍어 줘","현재 위치","그만", "지금 몇 시야 그리고 날씨는?", ""})
            check(!OfflineQuickAnswer.shortQuestion(s));
        check(!new ShortRecognition.Result(null,new String[]{"zh","지금 몇 시야?"},false).quick());
        check(ShortRecognition.Preview.eligible(140,500,false));
        check(ShortRecognition.Preview.eligible(140,280,false));
        check(!ShortRecognition.Preview.eligible(140,100,false));
        check(!ShortRecognition.Preview.eligible(140,500,true));
        check(!ShortRecognition.Preview.eligible(300,500,false));
        ShortRecognition.Preview p=ShortRecognition.Preview.start(140,ShortRecognitionTest::clock);
        check(p!=null && p.matches(185,1420,false));
        check(!p.matches(210,1300,false)); // another syllable after preview
        check(!p.matches(185,1420,true));
        check(p.result()[0].equals("ko"));
        AtomicInteger api=new AtomicInteger(),device=new AtomicInteger();
        String[] shot={"ko","미리보기 찍어 줘."};
        check(ShortRecognition.verifyPreview(shot,()->shot,()->true)==shot);
        check(ShortRecognition.verifyPreview(shot,()->clock(),()->true)==null);
        check(ShortRecognition.verifyPreview(shot,()->shot,()->false)==null);
        check(!ShortRecognition.previewRequest(new String[]{"zh",shot[1]}));
        for(String text:new String[]{"미리보기 찍어 주지 마","미리보기 찍어줘 영어로","미리보기 찍어줘 그리고","사진 찍어 줘"})
            check(!ShortRecognition.previewRequest(new String[]{"ko",text}));
        ShortRecognition.Result photo=ShortRecognition.run(()->{
            Thread.sleep(2000);return RearTurn.quiet();
        },()->ShortRecognition.verifyPreview(shot,()->shot,()->true),()->true,0);
        check(photo.quick() && photo.online==null && photo.detected==shot);
        CountDownLatch held=new CountDownLatch(1),started=new CountDownLatch(1);
        ShortRecognition.Result fast=ShortRecognition.run(()->{
            api.incrementAndGet();started.countDown();held.await(4,TimeUnit.SECONDS);return RearTurn.question("늦은 응답");
        },()->{check(started.await(2,TimeUnit.SECONDS));device.incrementAndGet();return clock();},()->true,20);
        held.countDown();
        check(fast.quick() && fast.online==null && api.get()==1 && device.get()==1);
        RearTurn translated=RearTurn.identified("zh","现在几点","지금 몇 시야?",false);
        ShortRecognition.Result online=ShortRecognition.run(()->translated,()->{device.incrementAndGet();return clock();},()->true,500);
        check(online.online==translated && device.get()==1);
        for(String s:new String[]{"사진 찍어 줘","워치로 보내줘","현재 날씨","통역 시작"}){
            CountDownLatch local=new CountDownLatch(1);
            ShortRecognition.Result ordinary=ShortRecognition.run(()->{
                local.await(1,TimeUnit.SECONDS); return translated;
            },()->{local.countDown();return new String[]{"ko",s};},()->true,0);
            check(ordinary.online==translated);
        }
        ShortRecognition.Result stopped=ShortRecognition.run(()->{throw new AssertionError();},ShortRecognitionTest::clock,()->false,0);
        check(stopped.online==null && !stopped.quick());
        ShortRecognition.Result offline=ShortRecognition.run(()->{throw new Exception();},ShortRecognitionTest::clock,()->true,500);
        check(offline.failure);
        ReplyTiming timing=new ReplyTiming();
        timing.recognition("휴대폰 빠른 인식");timing.prepare(0,1000,150,165,true);timing.started(205);
        check(timing.summary().contains("휴대폰 빠른 인식"));
        timing.cancel();timing.prepare(20,1120,1020,1070,true);timing.started(1150);
        check(!timing.summary().contains("빠른 인식"));
        System.out.println("Quick question, continuation, slow/fast recognition, action isolation, cancellation and timing passed");
    }
}
