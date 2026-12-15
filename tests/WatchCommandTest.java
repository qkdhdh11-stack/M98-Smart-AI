package io.github.qkdhdh11stack.m98smartai;
public final class WatchCommandTest {
    static void ok(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args){
        WatchCommand c=new WatchCommand();
        ok("".equals(c.take("이거 워치로 보내 줘",12)));
        c.remember("첫 번째 말",100);
        ok("첫 번째 말".equals(c.take("이거 워치로 보내 줘!",1000)));
        for(String cmd:new String[]{"이거 워치로 보내줘","이걸 워치로 보내 줘.","이거워치로보내줘","시계로 보내","워치로 보내줘!","워치로 보내줘","워치로보내줘","워치로 보내 줘","이거, 워치에 보내 주세요"}){
            ok("얼마예요?".equals(c.take("얼마예요? "+cmd,2000)));
            ok("얼마예요?".equals(c.take(cmd,2300)));
        }
        ok("물 한 잔 주세요.".equals(c.take("물 한 잔 주세요. 이거 워치로 보내줘",3000)));
        ok("이거 뭐야?".equals(c.take("이거 뭐야? 이거 워치로 보내 줘",3400)));
        for(String no:new String[]{"워치로 보내지 마","워치로 보내 줘라고 했어","워치로 보낼까","날씨는?","워치로 보내는 법 알려줘","시계를 보내줘"})
            ok(c.take(no,4000)==null);
        ok(c.take("이거 워치로 보내",150000).isEmpty());
        c.remember("이전 문장",160000);c.clear();ok(c.take("워치로 보내줘",160010).isEmpty());
        c.remember("직전에 보낸 문장",161000);
        ok(c.take("ㅋㅋㅋㅋ 워치로 보내줘",162000).isEmpty());
        ok("수건 두 장 더 주세요.".equals(c.take("수건 두 장 더 주세요. 워치로 보내줘.",163000)));
        String towel = "수건 두 장 더 주세요.";
        for(String end : new String[]{"워치로 보내줘", "이거 워치로 보내줘", "워치로, 보내 줘.",
                "이거. 워치로 보내줘.", "이거… 워치로 보내줘", "이 거, 워 치 로 보 내 줘!",
                "이거。Watch로 보내줘", "이거워치로보내줘", "워치로보내줘"}) {
            c.clear();
            ok(c.take(end,163001).isEmpty());
            c.remember(towel,163010);
            ok(towel.equals(c.take(end,163011)));
            c.remember("이전 말",163012);
            ok(towel.equals(c.take(towel+" "+end,163013)));
            ok(c.take(end,283014).isEmpty());
        }
        for (String no : new String[]{"이거 워치로 보내지 마.", "어찌로, 보내줘", "이거 워치로",
                "워치로 보내줘 라고 했어", "이거 워치로 보내줘. 아니 취소", "stopwatch로 보내줘"}) {
            c.remember(towel,163020);
            ok(c.take(no,163021)==null);
        }
        for (String fragment : new String[]{"아","아아…","어.","음!","으"}) ok(WatchCommand.filler(fragment));
        for (String real : new String[]{"아이스커피","아, 맞아","네","응","수건 두 장 더 주세요."})
            ok(!WatchCommand.filler(real));
        c.remember("이전 문장",164000);
        ok(WatchCommand.unclear("안녕하세요 어찌로 보내줘."));
        ok(c.take("안녕하세요 어찌로 보내줘.",165000)==null);
        ok(c.take("시계로 보내줘",165050).isEmpty());
        ok(c.take("아 워치로 보내줘",165100).isEmpty());
        ok("아이스커피 주세요.".equals(c.take("아이스커피 주세요. 시계로 보내 줘.",165200)));
        ok(WatchLanguages.CODES.length==30);
        for(int j=0;j<30;j++){
            String key=WatchLanguages.CODES[j];
            int i=WatchLanguages.index(key);
            ok(i>=0 && i!=5 && WatchLanguages.label(key).equals(WatchLanguages.LABELS[j]));
            ok(WatchLanguages.legacy(key)==(j<5));
            InterpretationDirection dir=new InterpretationDirection(i,5);
            ok(dir.foreignCode().equals(key) && dir.reversed().foreignCode().equals(key));
            ok(InterpretationDirection.restore(key,0,5).foreignCode().equals(key));
        }
        ok("ja".equals(new InterpretationDirection(0,1).foreignCode()));
        ok(WatchLanguages.locale("ko")==null);
        System.out.println("Watch voice suffix, prior utterance, expiry, false positives, 30 languages and 60 pairs passed.");
    }
}
