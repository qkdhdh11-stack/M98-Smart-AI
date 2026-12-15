package io.github.qkdhdh11stack.m98smartai;

public final class FastCaptureTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    public static void main(String[] args) {
        FastCapture early = new FastCapture(true,false,0);
        early.shutter(0);
        early.requireWritten();
        check(early.acknowledge() && early.waitForFile(5000,true)>0 && !early.confirmedCapture());
        early.written();
        check(early.confirmedCapture() && early.waitForFile(5001,true)==0);
        early.stop();
        check(!early.confirmedCapture());
        PhotoTransferSession gate = new PhotoTransferSession();
        gate.start(1);
        gate.shutter(1, 0);
        FastCapture first = new FastCapture(true, false, 0);
        check(!first.acknowledge());
        first.shutter(0);
        check(first.acknowledge() && !first.acknowledge());
        gate.accelerate(1);
        gate.mediaOpened(1, 149);
        gate.announced(1, "DH-Tw-sample");
        check(!gate.claim(1, 298));
        check(gate.claim(1, 299) && !gate.claim(1, 300));
        first.connected(1100);
        check(first.waitForFile(2800, false) > 0);
        first.written();
        check(first.waitForFile(2925, false) == 0);
        check(first.timing(3100).contains("1.10") && first.timing(3100).contains("2.00"));
        first.stop();
        check(!first.valid());
        gate.finish(1, 3100, true);

        FastCapture second = new FastCapture(true, true, 4100);
        second.shutter(4100);
        check(!second.acknowledge());
        check(second.waitForFile(5349, true) == 1 && second.waitForFile(5350, true) == 0);
        check(second.timing(6100).contains("재사용"));
        check(FastCapture.KEEP_LINK_MS == 12000L);
        gate.released(8000);
        check(gate.waitForRelease(8100) == 1400 && gate.waitForRelease(9500) == 0);
        gate.start(2);
        gate.shutter(2, 9500);
        gate.accelerate(2);
        gate.mediaOpened(2, 9680);
        check(!gate.claim(2, 10129) && gate.claim(2, 10130));
        check("DH-Tw-sample".equals(gate.networkName()));
        gate.finish(2, 12000, false);
        gate.start(3);
        gate.shutter(3, 15000);
        gate.accelerate(3);
        gate.mediaOpened(3, 15150);
        check(!gate.claim(3, 16349) && gate.claim(3, 16350));
        check(gate.networkName() == null);
        FastCapture safe = new FastCapture(false, true, 0);
        safe.shutter(500);
        check(!safe.acknowledge() && !safe.reuse && safe.waitForFile(600, false) == 0);
        System.out.println("Fast handoff, fallback, cold vs held connection, wait for file and timer OK");
    }
}
