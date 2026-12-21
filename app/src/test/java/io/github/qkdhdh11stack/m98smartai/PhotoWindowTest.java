package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;

/** Dependency-free host test. Run with the app's speech and photo model sources. */
public final class PhotoWindowTest {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("photo check "+(checks+1));
        ++checks;
    }
    public static void main(String[] args) {
        long grace = VoiceEndpointDetector.FOLLOW_UP_MS;
        check(grace == 2500L);
        PocketShot a = new PocketShot();
        check(a.remaining(3500,1000,grace) > 0); // old deadline
        check(a.markWritten(4100));
        check(a.remaining(4100,1000,grace) == 2500);
        check(!a.markWritten(4500));
        check(a.remaining(6599,1000,grace) == 1);
        check(a.remaining(6600,1000,grace) == 0);
        check(a.decide("이거 뭐야?") == PocketShot.Result.WAIT);
        byte[] bytes = new byte[]{1};
        check(a.saved(bytes,true) == PocketShot.Result.DESCRIBE);
        check(a.take() == bytes && a.take() == null);
        PocketShot b = new PocketShot();
        check(b.decide("이거 모야") == PocketShot.Result.WAIT);
        check(!b.markWritten(1100));
        check(b.saved(bytes,false) == PocketShot.Result.MISSING);
        check(b.take() == null);
        PocketShot c = new PocketShot();
        check(c.markWritten(800));
        check(c.remaining(1000,1000,grace) == 2500);
        c.cancel();
        check(c.remaining(1200,1000,grace) == 0 && !c.markWritten(1201));
        PocketShot d = new PocketShot();
        check(d.remaining(1000+PocketShot.CAPTURE_LIMIT_MS,1000,grace) == 0);
        check(!PocketShot.asks("우뚝 뚝") && !PocketShot.asks("<noise>"));
        VoiceEndpointDetector v = new VoiceEndpointDetector();
        check(!v.shouldExpire(true,2499) && v.shouldExpire(true,2500));
        v.sample(true);
        check(!v.shouldExpire(true,2700));
        FastCapture f = new FastCapture(true,false,0);
        f.requireWritten();
        f.shutter(1);
        f.written();
        check(!f.confirmedCapture());
        f.acknowledge();
        check(f.confirmedCapture());
        f.stop();
        check(!f.confirmedCapture());
        String old = "DCIM/01.jpg", next = "DCIM/02.jpg";
        check(PocketShot.singleNewFile(Arrays.asList(next,old),old,next));
        check(PocketShot.singleNewFile(Arrays.asList(next,next,old),old,next));
        check(!PocketShot.singleNewFile(Arrays.asList(next,"other/02.jpg",old),old,next));
        check(!PocketShot.singleNewFile(Arrays.asList(next,old,"DCIM/03.jpg"),old,"DCIM/03.jpg"));
        check(!PocketShot.singleNewFile(Arrays.asList(next),old,next));
        check(!PocketShot.singleNewFile(Arrays.asList(next),null,next));
        System.out.println(checks+" photo checks passed");
    }
}
