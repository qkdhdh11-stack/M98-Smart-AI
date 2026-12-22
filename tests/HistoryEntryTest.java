package io.github.qkdhdh11stack.m98smartai;

import java.util.List;

public final class HistoryEntryTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(HistoryEntry.latestFirst("").isEmpty());
        String old="[21:14:01] 상대방\nhello how are you\n🇰🇷 안녕하세요?\n\n"+
                   "[09:59:23] 상대방\n지하철역은 어디인가요?\n중국어 · 地铁站在哪儿？\n\n";
        String original="Excuse me, where is the nearest subway station?";
        String translated="실례합니다. 가장 가까운 지하철역이 어디인가요?";
        String latest="[12.22 19:49:13] 안경 · 뒷버튼\n"+original+"\n한국어 · "+translated+"\n\n";
        List<HistoryEntry> rows=HistoryEntry.latestFirst(old+latest);
        check(rows.size()==3);
        HistoryEntry first=rows.get(0);
        check(first.time.equals("12.22 19:49:13") && first.language.equals("한국어"));
        check(first.translation.equals(translated) && first.original.equals(original));
        check(rows.get(1).language.equals("중국어") && rows.get(1).original.equals("지하철역은 어디인가요?"));
        check(rows.get(2).time.equals("21:14:01") && rows.get(2).original.equals("hello how are you"));
        check(rows.get(2).translation.equals("안녕하세요?"));
        String longText="첫 줄\n\n두 번째 줄 · [문장]\n"+"아주 긴 내용 ".repeat(800)+"마지막";
        for(String who:new String[]{"나","상대방","방송","안경 · 뒷버튼","안경 · 통역","안경 · 터치"}){
            for(String lang:WatchLanguages.NAMES){
                HistoryEntry row=HistoryEntry.latestFirst("[01.02 01:23:45] "+who+"\n"+longText+
                        "\n"+lang+" · "+longText+"\n\n").get(0);
                check(row.original.equals(longText) && row.translation.equals(longText));
                check(row.language.equals(lang) && row.time.equals("01.02 01:23:45"));
            }
        }
        String unknown="이전 형식의 원문\n알 수 없는 번역";
        check(HistoryEntry.latestFirst(unknown+"\n\n"+latest).get(1).translation.equals(unknown));
        String ambiguous="hello\n한국어 · 예시\n영어 · example";
        check(HistoryEntry.latestFirst("[11:00:00] 나\n"+ambiguous).get(0).translation.equals(ambiguous));
        check(HistoryEntry.latestFirst(latest.replace("\n","\r\n")).get(0).translation.equals(translated));
        check(HistoryEntry.latestFirst(latest+latest).size()==2);
        System.out.println("History: mixed formats, newest first, all languages and sources, long/ambiguous text, CRLF and duplicates passed");
    }
}
