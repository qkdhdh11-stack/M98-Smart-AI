package io.github.qkdhdh11stack.m98smartai;

import static io.github.qkdhdh11stack.m98smartai.GlassesControls.Action.*;
import static io.github.qkdhdh11stack.m98smartai.GlassesControls.Event.*;

public final class ControlsTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void packet(int id, int flag, GlassesControls.Event expected) {
        byte[] p = {(byte)0xAC,0x55,0,3,(byte)id,(byte)flag,(byte)(id+flag)};
        check(GlassesControls.parse(p) == expected);
        for (int i=0; i<p.length; i++) {
            p[i] ^= 1;
            check(GlassesControls.parse(p) == NONE);
            p[i] ^= 1;
        }
    }

    public static void main(String[] args) {
        packet(0x97,1,INVOKE);
        packet(0xF8,1,REAR_KEY);
        packet(0x51,0,CANCEL);
        packet(0xF8,0,SHUTTER_KEY);
        packet(0x22,1,CAPTURE_ACK);
        packet(0x56,0,MIC_END);
        packet(0x46,1,NONE);
        check(GlassesControls.parse(null) == NONE);
        byte[] end = {(byte)0xac,0x55,0,11,0x45,0,1,0,0,0,0,0,0,0,0x46};
        check(GlassesControls.parse(end) == CAPTURE_DONE);
        GlassesControls quick = new GlassesControls();
        check(quick.button(0,true,false,false,false,false) == START);
        check(quick.button(160,false,true,false,true,false) == STOP);
        check(quick.button(191,false,true,false,false,false) == IGNORE);
        GlassesControls c = new GlassesControls();
        check(c.button(0,true,false,false,false,false) == START);
        check(c.button(35,false,false,false,true,false) == IGNORE);
        check(c.button(950,true,false,false,true,false) == IGNORE);
        check(c.button(1300,false,true,false,true,false) == STOP);
        check(c.button(1314,false,true,false,false,false) == IGNORE);
        check(c.button(1900,false,true,false,false,false) == IGNORE);
        check(c.button(2500,false,false,false,false,false) == START);
        check(c.button(4000,false,false,true,false,false) == INTERRUPT);
        check(c.button(4600,false,false,false,true,false) == STOP);
        check(c.button(5100,false,true,true,false,false) == STOP);
        check(c.button(6000,true,false,true,false,false) == INTERRUPT);
        check(c.button(7000,false,true,false,false,true) == STOP);
        check(c.button(7600,true,false,false,false,true) == IGNORE);
        check(WakePhrase.parse("헤이엘리스").invoked);
        check(!WakePhrase.parse("지금 헤이 엘리스이라고 했어").invoked);
        check(WakePhrase.parse("헤이 엘리스 오늘 날씨").command.equals("오늘 날씨"));
        System.out.println("M98, invalid checksums, wake, cancellation, interrupt, duplicate events OK");
    }
}
