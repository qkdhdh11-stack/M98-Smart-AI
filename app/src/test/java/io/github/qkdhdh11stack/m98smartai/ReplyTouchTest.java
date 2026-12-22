package io.github.qkdhdh11stack.m98smartai;

/** Synthetic control frames. No paired device or recording is needed. */
public final class ReplyTouchTest {
    private static byte[] frame(int op, int value) {
        return new byte[]{(byte)0xac,0x55,0,3,(byte)op,(byte)value,(byte)(op+value)};
    }
    private static int count;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("touch check "+(count+1));
        count++;
    }
    public static void main(String[] args) {
        byte[] fc = frame(0xfc,1), rear=frame(0xf8,1);
        PocketControls c = new PocketControls();
        PocketControls.Step none=PocketControls.Step.NONE, accept=PocketControls.Step.INTERPRET;
        check(GlassesControls.parse(fc)==GlassesControls.Event.NONE);
        check(c.interpretationTap(fc,1000,false,true)==none);
        check(c.interpretationTap(fc,1050,true,false)==none);
        check(c.interpretationTap(null,1060,true,true)==none);
        check(c.interpretationTap(new byte[1],1070,true,true)==none);
        byte[] corrupt=fc.clone(); corrupt[6]^=1;
        check(c.interpretationTap(corrupt,1080,true,true)==none);
        check(c.interpretationTap(rear,1100,true,true)==none);
        check(c.interpretationTap(frame(0x53,50),1150,true,true)==none);
        check(c.interpretationTap(fc,1200,true,true)==accept);
        check(c.interpretationTap(fc,1400,true,true)==none);
        check(c.interpretationTap(fc,2150,true,true)==none);
        check(c.interpretationTap(fc,2800,true,true)==accept);
        check(c.touch(3700,true,false)==none);
        check(c.key(GlassesControls.parse(rear),4400,false,false,false)==PocketControls.Step.LISTEN);
        check(c.interpretationTap(fc,4700,true,true)==none);
        check(c.key(GlassesControls.parse(frame(0xf8,0)),5000,false,false,false)==PocketControls.Step.CAMERA_KEY);
        check(c.interpretationTap(fc,5600,true,true)==none);
        check(c.interpretationTap(fc,6000,true,true)==accept);
        System.out.println(count+" touch checks passed");
    }
}
