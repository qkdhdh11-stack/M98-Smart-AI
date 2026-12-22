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
        check(PocketShot.failureSpeech(PocketShot.NO_RESPONSE+"\n촬영 응답 없음 · 사진 조각 0개",false).contains("앞버튼"));
        check(PocketShot.failureSpeech(PocketShot.NO_COMPLETION,false).contains("완료 신호"));
        check(PocketShot.failureSpeech(PocketShot.PARTIAL,false).contains("일부"));
        check(PocketShot.failureSpeech(PocketShot.UNCONFIRMED,false).contains("확인할 수 없어"));
        check(PocketShot.failureSpeech("등록한 안경 Wi-Fi 연결 실패",false).contains("와이파이"));
        check(PocketShot.failureSpeech("원본 수신 시간 초과",false).contains("원본"));
        check(PocketShot.failureSpeech("새 사진 한 장을 구분하지 못했어.",true).contains("확인할 수 없어"));
        byte[] preview = new byte[128];
        preview[0] = preview[126] = (byte)0xff;
        preview[1] = (byte)0xd8;
        preview[127] = (byte)0xd9;
        check(PocketShot.validPreview(preview,320,180));
        check(!PocketShot.validPreview(preview,0,180));
        check(!PocketShot.validPreview(preview,320,4097));
        check(!PocketShot.validPreview(null,320,180));
        check(!PocketShot.validPreview(Arrays.copyOf(preview,127),320,180));
        preview[0] = 0;
        check(!PocketShot.validPreview(preview,320,180));
        String missing = PocketShot.failureSpeech(PocketShot.NO_PREVIEW+"\n촬영 응답 있음",false);
        check(missing.contains("블루투스") && !missing.contains("와이파이"));
        System.out.println(checks+" photo checks passed");
    }
}
