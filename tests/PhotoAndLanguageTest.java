package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;
import java.nio.ByteBuffer;

/** Run with javac alongside M98PhotoFrames, OriginalPhoto and InterpretationDirection. */
public final class PhotoAndLanguageTest {
    static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    static byte[] frame(int type, int word, byte[] data) {
        byte[] result = new byte[(type == 0x99 ? 9 : 12) + data.length];
        ByteBuffer b = ByteBuffer.wrap(result);
        b.putShort((short) 0x5258).putShort((short) (result.length - 6)).put((byte) type);
        if (type != 0x99) b.putInt(word); else b.put((byte) 0);
        b.put(data);
        byte sum = 0;
        for (int i = 4; i < b.position(); i++) sum += result[i];
        b.put(sum).putShort((short) 0x5852);
        return result;
    }

    public static void main(String[] args) {
        M98PhotoFrames receiver = new M98PhotoFrames();
        byte[] empty = new byte[0];
        byte[] jpeg = new byte[668];
        Arrays.fill(jpeg, (byte) 42);
        jpeg[0] = jpeg[665] = (byte) 0xff;
        jpeg[1] = (byte) 0xd8;
        jpeg[666] = (byte) 0xd9;
        jpeg[667] = 0;
        byte[] start = frame(0x97, jpeg.length, new byte[1]);
        byte[] first = frame(0x98, 0, Arrays.copyOf(jpeg, 496));
        byte[] last = frame(0x98, 496, Arrays.copyOfRange(jpeg, 496, jpeg.length));
        byte[] end = frame(0x99, 0, empty);
        for (int i = 0; i < 3; i++) {
            check(receiver.receive(start) == null);
            check(receiver.receive(first) == null);
            check(receiver.receive(last) == null);
            check(Arrays.equals(receiver.receive(end), Arrays.copyOf(jpeg, jpeg.length - 1)));
        }
        byte[] damaged = first.clone();
        damaged[12] ^= 1;
        for (byte[][] broken : new byte[][][]{
                {start, last}, {start, first, first, last}, {start, damaged, last},
                {start, first}, {start, last, first}, {start, Arrays.copyOf(first, 10), last}}) {
            for (byte[] p : broken) check(receiver.receive(p) == null);
            check(receiver.receive(end) == null);
        }
        check(OriginalPhoto.fullSize(3200, 2400));
        for (int[] pair : new int[][]{{320,180},{800,600},{1600,1200},{2400,3200},{3199,2400},
                {3200,2399},{4000,3000},{1920,1080},{0,0}}) check(!OriginalPhoto.fullSize(pair[0], pair[1]));
        check("DCIM/IMG_1.JPG".equals(OriginalPhoto.path("/DCIM/IMG_1.JPG")));
        for (String bad : new String[]{"../private.jpg","//host/p.jpg","p.wav","p.jpg?q","x/../p.jpg"})
            check(OriginalPhoto.path(bad) == null);
        int count = 0;
        for (int i = 0; i < 31; i++) {
            for (int target : new int[]{5, 0, 1, 2}) {
                InterpretationDirection d = new InterpretationDirection(i, target);
                InterpretationDirection r = d.reversed();
                check(d.sourceTag().equals(r.targetTag()) && d.targetTag().equals(r.sourceTag()));
                check(r.sourceName().equals(d.targetName()) && r.targetName().equals(d.sourceName()));
                check(r.targetChoices()[r.targetPosition()] == i);
                check(r.reversed().from == i && r.reversed().to == target);
                count++;
            }
        }
        InterpretationDirection thai = new InterpretationDirection(4, 5).reversed();
        check(thai.sourceTag().equals("ko-KR") && thai.targetTag().equals("th-TH"));
        System.out.println("Photo framing/validation and " + count + " direction pairs passed");
    }
}
