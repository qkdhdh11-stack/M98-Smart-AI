package io.github.qkdhdh11stack.m98smartai;

/** Local checks for the saved media output, bounded retries and latency display. */
public final class GlassesReconnectTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        String saved = "AA:BB:CC:DD:11:22", name = "M98-1122";
        check(GlassesReconnect.sameOutput(saved,saved.toLowerCase(java.util.Locale.ROOT),null,null));
        check(!GlassesReconnect.sameOutput(saved,"AA:BB:CC:DD:11:23",name,name));
        check(!GlassesReconnect.sameOutput(saved,"",name,"M98-1234"));
        check(!GlassesReconnect.sameOutput(saved,"",name,"Bluetooth headset"));
        check(!GlassesReconnect.sameOutput(null,null,null,null));
        check(GlassesReconnect.sameOutput(saved,"",name,name));
        check(GlassesReconnect.sameOutput(saved,"02:00:00:00:00:00",name,name));
        check(GlassesReconnect.retryMs(1)==1500 && GlassesReconnect.retryMs(4)==12000);
        check(GlassesReconnect.retryMs(30)==60000);
        ReplyTiming timing = new ReplyTiming();
        timing.prepare(1000,800,3000,3400,true);
        timing.cancel();
        timing.started(3500);
        check(timing.summary().isEmpty());
        timing.prepare(1000,800,4400,4450,true);
        timing.started(5200);
        String line=timing.summary();
        check(line.contains("5.00초") && line.contains("0.80초") && line.contains("3.40초"));
        check(line.contains("0.05초") && line.contains("0.75초") && line.contains("휴대폰"));
        timing.started(6100);
        timing.prepare(-1,0,5000,5200,false);
        timing.started(6000);
        check(timing.summary().equals(line));
        System.out.println("Saved pair, masked output, retry cap and reply timing OK");
    }
}
