package io.github.qkdhdh11stack.m98smartai.wear;

public final class WatchTileTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void bounds(float halfWidth, float y, float diameter) {
        check(Math.hypot(halfWidth, y - diameter * .5) <= diameter * .5, "round edge at " + diameter);
    }
    public static void main(String[] args) {
        long wall=100000L, elapsed=40000L;
        check(WatchTileCard.remaining(wall,elapsed,wall,elapsed)==20000,"twenty seconds");
        check(WatchTileCard.remaining(wall,elapsed,wall+10000,elapsed+10000)==10000,"still visible after ten seconds");
        check(WatchTileCard.remaining(wall,elapsed,wall+19999,elapsed+19999)==1,"last millisecond");
        check(WatchTileCard.remaining(wall,elapsed,wall+20000,elapsed+20000)==0,"reset");
        check(WatchTileCard.remaining(wall+8000,elapsed+8000,wall+20000,elapsed+20000)==8000,"new translation");
        check(WatchTileCard.remaining(wall+8000,elapsed+8000,wall+28000,elapsed+28000)==0,"new translation expires");
        check(WatchTileCard.remaining(wall,elapsed,wall+8000,elapsed+20001)==0,"sleep");
        check(WatchTileCard.remaining(wall,elapsed,wall+10,50)==0,"reboot");
        check(WatchTileCard.remaining(wall,elapsed,wall-1,elapsed+500)==0,"clock rollback");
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
        for (String other : new String[]{null, "", "play:", "v1", "read", "route"})
            check(!WatchTileCard.canPlay(other,"v1"), "only explicit speech");
        String start = first.buttonId(true,false,0);
        String stop = first.buttonId(true,true,1);
        check(first.tap(start,false,0) == WatchTileCard.Tap.PLAY, "inline speech");
        check(first.tap(start,true,1) == WatchTileCard.Tap.NONE, "replayed request");
        check(first.tap(start,false,1) == WatchTileCard.Tap.NONE, "completion refresh");
        check(first.tap(stop,true,1) == WatchTileCard.Tap.STOP, "same button stops speech");
        check(first.tap(stop,false,2) == WatchTileCard.Tap.NONE, "late stop");
        check(first.tap("",false,0) == WatchTileCard.Tap.NONE, "no speech on swipe");
        check(empty.tap(start,false,0) == WatchTileCard.Tap.NONE, "empty card");
        WatchTileCard second = new WatchTileCard("Bonjour","fr","v2",true,192,192);
        check(second.tap(start,false,0) == WatchTileCard.Tap.NONE, "stale translation");
        check(second.tap(second.buttonId(false,false,1),false,1) == WatchTileCard.Tap.DIRECTION,"route hint");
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
