package io.github.qkdhdh11stack.m98smartai;

import java.nio.charset.StandardCharsets;
import java.util.Random;

/** Photo handoff checks. Uses only synthetic names and monotonic millisecond timestamps. */
public final class TransferRegressionTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        String example = "DH-TwX-ABCDEF";
        byte[] name = example.getBytes(StandardCharsets.UTF_8);
        byte[] packet = new byte[5 + 2 + name.length + 2 + 1];
        packet[0] = (byte) 0xac;
        packet[1] = 0x55;
        packet[3] = (byte) (packet.length - 4);
        packet[4] = 0x25;
        packet[5] = 1;
        packet[6] = (byte) name.length;
        System.arraycopy(name, 0, packet, 7, name.length);
        check(example.equals(OriginalPhoto.mediaSsid(packet)));
        check(example.startsWith(OriginalPhoto.M98_PREFIX));
        check(OriginalPhoto.mediaSsid(new byte[8]) == null);

        PhotoTransferSession f = new PhotoTransferSession();
        f.start(1);
        f.shutter(1, 0);
        f.chunk(1, 2240, false);
        f.chunk(1, 2990, false);
        check(f.waitForPreview(1, 3000) > 0);
        f.chunk(1, 3070, true);
        check(f.waitForPreview(1, 3070) == 350);
        check(f.waitForPreview(1, 3420) == 0);
        f.mediaOpened(1, 3420);
        check(!f.claim(1, 5220)); // Late name must not be discarded at 1.8 seconds.
        f.announced(1, example);
        check(f.claim(1, 5800) && example.equals(f.networkName()));
        check(!f.claim(1, 9000));
        f.finish(1, 9300, true);

        f.start(2);
        check(f.waitForRelease(9301) > 0 && f.waitForRelease(10800) == 0);
        check(f.waitForPreview(2, 10800) == -1); // Retry without shutter.
        f.mediaOpened(2, 10800);
        f.announced(1, "DH-TwX-STALE");
        check(!f.claim(2, 11000));
        check(f.claim(2, 13200) && example.equals(f.networkName()));
        f.finish(2, 13600, false); // failed cached name should not stick

        f.start(3);
        f.mediaOpened(3, 15200);
        check(!f.claim(3, 18100) && f.claim(3, 19200) && f.networkName() == null);
        f.disconnect();
        check(!f.current(3) && !f.claim(3, 21500));
        f.start(4);
        f.shutter(4, 25000);
        check(f.waitForPreview(4, 28700) == 0);
        f.chunk(4, 31000, false);
        check(f.waitForPreview(4, 31500) == 0);
        f.mediaOpened(4, 31500);
        f.announced(4, example);
        check(!f.claim(4, 32499) && f.claim(4, 32500));
        f.finish(4, 33000, true);
        f.start(5);
        f.mediaOpened(5, 500000);
        check(f.claim(5, 504000) && f.networkName() == null);

        // Reproduce a 185 foreground W1-P, a late announcement and a manual
        // retry. No second request until another user action.
        PhotoTransferSession retry = new PhotoTransferSession();
        retry.start(20, "", true);
        retry.mediaOpened(20,0);
        check(retry.claim(20,4000) && retry.networkName() == null);
        retry.announced(20,example);
        check(retry.networkName() == null && !retry.claim(20,9000));
        retry.searchFailed(20);
        retry.finish(20,29000,false);
        retry.start(21, "", true);
        retry.mediaOpened(21,31000);
        check(retry.claim(21,33400) && example.equals(retry.networkName()));
        retry.searchFailed(21);
        retry.finish(21,59000,false);
        retry.start(22,example,true);
        retry.mediaOpened(22,61000);
        check(retry.claim(22,65000) && retry.networkName() == null);
        retry.disconnect();
        retry.start(23,example,true);
        retry.mediaOpened(23,71000);
        check(retry.claim(23,73400) && example.equals(retry.networkName()));
        retry.finish(23,75000,true);
        retry.start(24,example,true);
        retry.mediaOpened(24,77000);
        retry.announced(24,"DH-TwX-NEW");
        check(retry.claim(24,78000) && "DH-TwX-NEW".equals(retry.networkName()));
        retry.disconnect();
        retry.start(25, "", true);
        retry.mediaOpened(25,81000);
        check(retry.claim(25,85000) && retry.networkName() == null);

        Random random = new Random(17);
        for (int i = 6; i < 1006; i++) {
            f.disconnect();
            f.start(i);
            long now = 600000L + i * 20000L;
            f.shutter(i, now);
            int last = 1000 + random.nextInt(4400);
            for (int t = 0; t <= last; t += 50) {
                f.chunk(i, now + t, false);
                check(f.waitForPreview(i, now + t) > 0);
            }
            f.chunk(i, now + last, true);
            now += last + 350;
            check(f.waitForPreview(i, now) == 0);
            f.mediaOpened(i, now);
            long announce = random.nextInt(6000);
            int requests = 0;
            for (int t = 0; t < 7000; t += 50) {
                if (t >= announce) f.announced(i, example);
                if (f.claim(i, now + t)) requests++;
            }
            check(requests == 1);
            f.finish(i, now + 7300, true);
        }
        System.out.println("Handoff, retry, cancellation, stale callback, SSID tests passed; 1000 timing simulations passed");
    }
}
