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
        byte[] bytes = new byte[]{1};
        PocketShot a = PocketShot.forCapture();
        check(a.saved(bytes,true) == PocketShot.Result.DESCRIBE);
        check(a.saved(bytes,true) == PocketShot.Result.KEEP);
        check(a.take() == bytes && a.take() == null);
        PocketShot b = PocketShot.forCapture();
        check(b.saved(bytes,false) == PocketShot.Result.MISSING);
        check(b.take() == null);
        PocketShot c = PocketShot.forCapture();
        c.cancel();
        check(c.saved(bytes,true) == PocketShot.Result.KEEP);
        check(c.take() == null);
        PocketShot d = PocketShot.forCapture();
        check(d.saved(null,false) == PocketShot.Result.MISSING);
        check(d.take()==null);
        check(PocketShot.forCapture().saved(new byte[0],true) == PocketShot.Result.MISSING);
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
