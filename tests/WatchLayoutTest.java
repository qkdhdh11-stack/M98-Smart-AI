package io.github.qkdhdh11stack.m98smartai.wear;

/** Verify safe rectangular bounds inside a round display, including the 40 mm 432 px face. */
public final class WatchLayoutTest {
    public static void main(String[] args) {
        for(int d=180;d<=640;d++){
            int bottom=0;
            for(int section=0;section<3;section++) {
                WatchLayout.Box b=WatchLayout.band(d,section);
                if(b.top<=bottom||b.height<=0)throw new AssertionError("overlap "+d);
                bottom=b.top+b.height;
                double dy=Math.max(Math.abs(d*.5-b.top),Math.abs(bottom-d*.5));
                if(Math.hypot(Math.ceil(.5*b.width),dy)>d*.5)throw new AssertionError("clipped "+d);
                if(d==432)System.out.printf("Band %d at y=%d, %d x %d%n",section,b.top,b.width,b.height);
            }
        }
        for(String code:new String[]{"ja","en","zh","vi","th","es","fr","de","it","pt","ru","ar","hi","id","ms","fil","tr","nl","pl","uk","sv","nb","da","fi","el","cs","hu","ro","he","bn"}){
            if(!code.equals(WatchLayout.locale(code).getLanguage())||
                    WatchLayout.label(code).equals("워치 전송"))throw new AssertionError(code);
        }
        if(WatchLayout.locale("xx")!=null||WatchLayout.locale(null)!=null)throw new AssertionError("unknown locale");
        System.out.println("Round screen: 461 sizes, 30 language routes and unsupported input checks passed.");
    }
}
