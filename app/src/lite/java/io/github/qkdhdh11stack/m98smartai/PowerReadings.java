package io.github.qkdhdh11stack.m98smartai;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** No connection or unreadable value must never be interpreted as zero charge. */
final class PowerReadings {
    private PowerReadings() {}
    static final String WATCH_PATH = "/m98/battery/v1";
    static boolean valid(int percent) { return percent >= 0 && percent <= 100; }

    static int standard(byte[] value) {
        if (value == null || value.length != 1) return -1;
        int percent = value[0] & 255;
        return valid(percent) ? percent : -1;
    }

    static int m98(byte[] p) {
        if (p == null || p.length != 8 || (p[0] & 255) != 0xac || p[1] != 0x55 ||
                p[2] != 0 || p[3] != 4 || p[4] != 0x53 || p[5] != 0) return -1;
        int percent = p[6] & 255;
        return valid(percent) && (byte)(0x53 + percent) == p[7] ? percent : -1;
    }

    static int watch(byte[] reply) {
        if (reply == null || reply.length != 2 || (reply[1] != 0 && reply[1] != 1))
            return -1;
        int percent = reply[0] & 255;
        return valid(percent) ? percent : -1;
    }

    static boolean usable(int percent, long time, long now) {
        return valid(percent) && time > 0 && time <= now;
    }

    static String timeLabel(long time, long now) {
        Date then = new Date(time);
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.KOREA);
        boolean today = day.format(then).equals(day.format(new Date(now)));
        return "마지막 " + new SimpleDateFormat(today ? "HH:mm" : "M/d HH:mm",
                Locale.KOREA).format(then);
    }
}

