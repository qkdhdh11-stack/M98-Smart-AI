package io.github.qkdhdh11stack.m98smartai;
public final class QuickChineseTest {
    public static void main(String[] args){
        String[][] cases={
                {"고수는 빼고 맵지 않게 해주세요.","请不要放香菜，麻烦做成不辣的。"},
                {"고수 빼고, 안 맵게 해 주세요","请不要放香菜，麻烦做成不辣的。"},
                {"맵지 않게 해 주시고 고수는 빼 주세요","请不要放香菜，麻烦做成不辣的。"},
                {"고수를 넣지 말아 주세요","请不要放香菜。"},{"안 맵게 해 주세요","麻烦做成不辣的。"},
                {"물 두 병 주세요.","请给我两瓶水。"},{"물 2병 주세요","请给我两瓶水。"},
                {"물 한 잔 주세요.","请给我一杯水。"},{"웨이하이 공항으로 가 주세요.","请送我去威海机场。"},
                {"물 세 병 주세요","请给我三瓶水。"},{"공항까지 택시 요금이 얼마인가요?","打车到机场要多少钱？"}};
        for(String[] pair:cases)
            if(!pair[1].equals(TravelPhrases.quickChinese(pair[0])))throw new AssertionError(pair[0]);
        for(String s:new String[]{"고수는 빼지 말고 맵지 않게 해 주세요","고수는 빼고 맵게 해주세요",
                "고수는 빼고 덜 맵게 해 주세요","고수는 빼고 맵지 않게 해주세요. 물도 주세요.",
                "물 두 병 말고 세 병 주세요","물 12병 주세요","물 두 병 주세요. 얼음도요.",
                "공항으로 가 주세요","웨이하이 공항으로 가지 마세요","물 한 병 주세요, 워치로 보내줘"})
            if(TravelPhrases.quickChinese(s)!=null)throw new AssertionError(s);
        System.out.println("21 Chinese travel phrase checks passed");
    }
}
