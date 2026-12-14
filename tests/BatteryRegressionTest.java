package io.github.qkdhdh11stack.m98smartai;

public final class BatteryRegressionTest {
    private static void check(boolean test) {
        if (!test) throw new AssertionError();
    }

    public static void main(String[] args) {
        for (int i = 0; i < 256; i++) {
            int expected = i <= 100 ? i : -1;
            byte[] p = {(byte)0xac, 0x55, 0, 4, 0x53, 0, (byte)i, (byte)(0x53+i)};
            check(PowerReadings.m98(p) == expected);
            p[7] ^= 1;
            check(PowerReadings.m98(p) == -1);
            check(PowerReadings.standard(new byte[]{(byte)i}) == expected);
            check(PowerReadings.watch(new byte[]{(byte)i, 0}) == expected);
            check(PowerReadings.watch(new byte[]{(byte)i, 1}) == expected);
        }
        check(PowerReadings.standard(null) == -1);
        check(PowerReadings.standard(new byte[0]) == -1);
        check(PowerReadings.standard(new byte[]{0,0}) == -1);
        check(PowerReadings.watch(null) == -1);
        check(PowerReadings.watch(new byte[]{25, 2}) == -1);
        check(PowerReadings.m98(new byte[]{(byte)0xac,0x55,0,4,0x42,0,2,0x44}) == -1);
        check(!PowerReadings.usable(100, 120, 119));
        check(!PowerReadings.usable(80, 0, 100));
        check(!PowerReadings.usable(-1, 120, 120));
        check(PowerReadings.usable(0, 120, 121));
        check(PowerReadings.timeLabel(120, 121).startsWith("마지막 "));
        System.out.println("Battery validation OK (256 byte values, empty and corrupt frames, charging and cache)");
    }
}
