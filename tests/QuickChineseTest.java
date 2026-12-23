package io.github.qkdhdh11stack.m98smartai;
public final class QuickChineseTest {
    public static void main(String[] args){
        String[][] cases={{"물 두 병 주세요.","请给我两瓶水。"},{"물 2병 주세요","请给我两瓶水。"},
                {"물 한 잔 주세요.","请给我一杯水。"},{"웨이하이 공항으로 가 주세요.","请送我去威海机场。"},
                {"물 세 병 주세요","请给我三瓶水。"},{"공항까지 택시 요금이 얼마인가요?","打车到机场要多少钱？"}};
        for(String[] pair:cases)
            if(!pair[1].equals(TravelPhrases.quickChinese(pair[0])))throw new AssertionError(pair[0]);
        for(String s:new String[]{"물 두 병 말고 세 병 주세요","물 12병 주세요","물 두 병 주세요. 얼음도요.",
                "공항으로 가 주세요","웨이하이 공항으로 가지 마세요","물 한 병 주세요, 워치로 보내줘"})
            if(TravelPhrases.quickChinese(s)!=null)throw new AssertionError(s);
        System.out.println("12 Chinese watch phrase checks passed");
    }
}
