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
        PocketControls.Step none=PocketControls.Step.NONE, accept=PocketControls.Step.INTERRUPT;
        check(GlassesControls.parse(fc)==GlassesControls.Event.NONE);
        check(c.replyTouch(fc,1000,true)==none);
        c.playbackStarted();
        check(c.replyTouch(fc,1010,false)==none);
        check(c.replyTouch(null,1020,true)==none);
        check(c.replyTouch(new byte[1],1030,true)==none);
        byte[] corrupt=fc.clone(); corrupt[6]^=1;
        check(c.replyTouch(corrupt,1040,true)==none);
        check(c.replyTouch(rear,1050,true)==none);
        check(c.replyTouch(frame(0xf8,0),1060,true)==none);
        check(c.replyTouch(frame(0x53,50),1070,true)==none);
        check(c.replyTouch(fc,1100,true)==accept);
        check(c.replyTouch(fc,1200,true)==none);
        check(c.replyTouch(fc,1800,true)==none);
        check(c.replyTouch(fc,2800,true)==none);
        check(c.key(GlassesControls.parse(fc),3000,true,true,false)==none);
        c.playbackStarted();
        c.playbackEnded();
        check(c.replyTouch(fc,3200,true)==none);
        c.playbackStarted();
        check(c.replyTouch(fc,4000,true)==accept);
        check(c.touch(4010,true,false)==none);
        check(c.key(GlassesControls.parse(rear),4500,true,false,true)==PocketControls.Step.STOP);
        check(c.key(GlassesControls.parse(frame(0xf8,0)),5000,false,false,false)==PocketControls.Step.CAMERA_KEY);
        GlassesControls.ReplySignals log=new GlassesControls.ReplySignals();
        log.begin(true);
        log.control(fc);
        check(log.summary().contains("기타 신호 FC"));
        log.begin(true);
        log.touchAccepted();
        check(log.summary().contains("터치로 끼어들기 (FC)"));
        System.out.println(count+" touch checks passed");
    }
}
