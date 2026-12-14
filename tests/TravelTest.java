package io.github.qkdhdh11stack.m98smartai;

import java.util.*;

public final class TravelTest {
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    public static void main(String[] args){
        Set<String> unique=new HashSet<>();
        int cards=0;
        for(String code:TravelPolicy.TRIP){
            check(WatchLanguages.index(code)>=0);
            check(unique.add(TravelPolicy.language(code)));
            check(!TravelPolicy.pair(Collections.emptySet(),"ko",code));
            HashSet<String> have=new HashSet<>();
            have.add("ko");have.add(TravelPolicy.language(code));
            check(TravelPolicy.pair(have,"ko",code));
            check(TravelPolicy.pair(have,code,"ko"));
            String[] translated=TravelPhrases.forCode(code);
            check(translated.length==TravelPhrases.KO.length);
            for(int i=0;i<translated.length;i++){
                String korean=TravelPhrases.KO[i];
                String t=TravelPhrases.find(korean,"ko",code);
                check(!t.isEmpty() && t.equals(translated[i]));
                check(korean.equals(TravelPhrases.find(t,code,"ko")));
                cards++;
            }
            check(TravelPhrases.find("이 문장은 별도 언어팩이 필요해요.","ko",code)==null);
        }
        check(unique.size()==12 && cards==96 && unique.contains("tl"));
        for(String s:new String[]{"통역 시작","통역 시작해 줘!","오프라인 통역 시작","상대방 말 통역해 줘"})check(TravelPolicy.listen(s));
        for(String s:new String[]{"통역 시작하지 마","통역 시작이 뭐야","워치로 보내줘","통역 중지"})check(!TravelPolicy.listen(s));
        for(String s:new String[]{"<noise>","[Music]","시청해 주셔서 감사합니다."})check(TravelPolicy.clean(s).isEmpty());
        check(TravelPolicy.clean("감사합니다.").equals("감사합니다."));
        for(int hz:new int[]{8000,16000,24000,44100,48000})for(int ch:new int[]{1,2}){
            byte[] pcm=new byte[hz*ch*2];
            check(TravelPolicy.mono(pcm,hz,ch)==null);
            for(int i=0;i<hz;i++){
                short s=(short)(Math.sin(Math.PI*2*500*i/hz)*20000);
                for(int j=0;j<ch;j++){
                    int off=2*(i*ch+j);pcm[off]=(byte)s;pcm[off+1]=(byte)(s>>8);
                }
            }
            float[] mono=TravelPolicy.mono(pcm,hz,ch);check(mono.length==20000);
            for(int i=0;i<mono.length;i++)check(Float.isFinite(mono[i])&&Math.abs(mono[i])<=1 && (i<16000||mono[i]==0));
        }
        check(TravelPolicy.mono(new byte[3],48000,1)==null);
        System.out.println("12 packs, 96 travel cards in both directions, 10 PCM formats, non-speech and control isolation passed.");
    }
}
