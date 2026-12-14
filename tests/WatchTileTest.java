package io.github.qkdhdh11stack.m98smartai.wear;

public final class WatchTileTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void bounds(float halfWidth, float y, float diameter) {
        check(Math.hypot(halfWidth, y - diameter * .5) <= diameter * .5, "round edge at " + diameter);
    }
    public static void main(String[] args) {
        WatchTileCard empty = new WatchTileCard(null,null,null,false,0,0);
        check(empty.play == null && !empty.route && empty.diameter == 192, "empty tile");
        check(new WatchTileCard(null,null,null,true,192,192).route, "navigation before translation");
        check(new WatchTileCard("hola","xx","abc",false,192,192).play == null, "unsupported");
        check(new WatchTileCard("  ","ja","abc",false,192,192).play == null, "blank");
        String value = "この近くにコンビニはありますか？";
        WatchTileCard first = new WatchTileCard(value,"ja","v1",false,192,192);
        check(first.body.equals(value) && first.title.equals("일본어"), "Japanese shown directly");
        check(WatchTileCard.canPlay(first.play,"v1") && !first.play.contains(value), "read current");
        check(!WatchTileCard.canPlay(first.play,"v2"), "a newer message arrived");
        for (String other : new String[]{null, "", "play:", "v1", WatchTileCard.READ, WatchTileCard.ROUTE})
            check(!WatchTileCard.canPlay(other,"v1"), "only explicit speech");
        String longValue = "あ".repeat(1600);
        check(new WatchTileCard(longValue,"ja","v2",true,192,192).body.equals(longValue), "keep full text");
        for (int d=180;d<=640;d++) for(boolean walking:new boolean[]{false,true}) {
            WatchTileCard c = new WatchTileCard(value,"ja","v1",walking,d+4,d);
            check(c.diameter==d && c.route==walking && c.play!=null,"buttons");
            check(c.buttonWidth>=48 && c.buttonHeight>=48, "tap area");
            bounds(.29f*d, .115f*d, d);
            bounds(.395f*d, .225f*d, d);
            float x = walking ? c.buttonWidth + .015f*d : c.buttonWidth/2;
            bounds(x, .61f*d+c.buttonHeight,d);
        }
        System.out.println("Tile preview, empty state, 922 layout cases, route and stale speech checks passed.");
    }
}
