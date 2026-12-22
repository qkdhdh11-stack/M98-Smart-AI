package io.github.qkdhdh11stack.m98smartai;
import java.util.List;
import static io.github.qkdhdh11stack.m98smartai.GlassesControls.Event.*;
import static io.github.qkdhdh11stack.m98smartai.PocketControls.Step.*;
import static io.github.qkdhdh11stack.m98smartai.PocketShot.Result.*;

public final class PocketTest {
    static void ok(boolean test) { if (!test) throw new AssertionError(); }
    public static void main(String[] args) {
        // Regress the 25.35 s connection + 0.64 s save observed on the S24.
        ok(PocketShot.COPY_LIMIT_MS > 25_987L);
        ok(PocketShot.COPY_LIMIT_MS > 320L + 650L + 1900L + PocketShot.WIFI_SEARCH_MS + 640L);
        ok(PocketShot.DECISION_LIMIT_MS > PocketShot.CAPTURE_LIMIT_MS + PocketShot.COPY_LIMIT_MS);
        PocketControls keys = new PocketControls();
        ok(keys.key(SHUTTER_KEY,0,false,false,false) == CAMERA_KEY);
        ok(keys.key(SHUTTER_KEY,18,true,true,false) == PocketControls.Step.NONE);
        ok(keys.key(REAR_KEY,700,false,false,false) == LISTEN);
        ok(keys.key(CANCEL,714,true,true,false) == PocketControls.Step.NONE);
        ok(keys.key(INVOKE,790,true,true,false) == PocketControls.Step.NONE);
        ok(keys.key(REAR_KEY,1200,true,true,false) == STOP);
        ok(keys.key(CANCEL,1231,false,false,false) == PocketControls.Step.NONE);
        ok(keys.key(INVOKE,2300,false,false,false) == NATIVE_LISTEN);
        ok(keys.key(MIC_END,3800,true,true,false) == END);
        ok(keys.key(REAR_KEY,4100,true,false,false) == STOP);
        ok(keys.key(REAR_KEY,4800,false,false,false) == LISTEN);
        ok(keys.key(REAR_KEY,6900,true,false,true) == STOP);
        ok(keys.touch(7500,false,false) == PocketControls.Step.NONE);
        ok(keys.touch(8000,true,false) == PocketControls.Step.NONE);
        ok(keys.touch(8010,true,false) == PocketControls.Step.NONE);
        ok(keys.touch(9010,true,true) == STOP);
        ok(keys.key(INVOKE,10500,true,false,true) == STOP);
        PocketControls repeat = new PocketControls();
        ok(repeat.key(INVOKE,1000,false,false,false) == NATIVE_LISTEN);
        for (long t : new long[]{1150, 1950, 3600, 6200})
            ok(repeat.key(INVOKE,t,true,true,false) == PocketControls.Step.NONE);
        ok(repeat.key(REAR_KEY,6250,true,true,false) == STOP);
        ok(repeat.key(REAR_KEY,8000,false,false,false) == LISTEN);
        ok(repeat.key(INVOKE,9200,true,true,false) == PocketControls.Step.NONE);
        ok(repeat.key(MIC_END,9400,true,true,false) == END);
        ok(repeat.key(CANCEL,9500,true,true,false) == STOP);
        byte[] original = {1,2,3};
        for (String s : new String[]{"이게 뭐야?","이거 모야","이거 머야","설명해 줘","방금 찍은 사진 설명해 줘",
                "이거 뭔지 알려줘", "이 사진 좀 설명해 줘", "<noise> 이거 뭐야?", "이 사진 읽어 줘",
                "이게 무엇인지 설명해 줘", "사진이 뭔지 알려줘", "이 사진이 뭐야?", "이것이 무엇이야?"}) {
            PocketShot first = new PocketShot();
            ok(first.decide(s)==WAIT && first.take()==null);
            ok(first.saved(original,true)==DESCRIBE && first.take()==original && first.take()==null);
            PocketShot second = new PocketShot();
            ok(second.saved(original,true)==WAIT && second.take()==null);
            ok(second.decide(s)==DESCRIBE && second.take()==original && second.take()==null);
        }
        for (String s : new String[]{null,"","<noise>","[잡음]","그만","설명하지 마","사진만 찍어",
                "이거 뭐야라고 말하지 마", "아무 말", "설명해 줘 말고 저장", "오늘 날씨 어때?",
                "무엇인지 설명하지 마", "이 사진이 뭐야 말고 그냥 저장해 줘", "그냥 저장해 줘"}) {
            PocketShot p = new PocketShot();
            ok(p.saved(original,true)==WAIT && p.decide(s)==KEEP && p.take()==null);
            PocketShot q = new PocketShot();
            ok(q.decide(s)==KEEP && q.saved(original,true)==KEEP && q.take()==null);
        }
        PocketShot spoken = new PocketShot();
        ok(spoken.requestDescription()==WAIT && spoken.take()==null);
        ok(spoken.saved(original,true)==DESCRIBE && spoken.take()==original && spoken.take()==null);
        ok(!PocketControls.visualWords("이거 뭐야라고 말하지 마"));
        ok(PocketControls.visualWords("이거 모야?"));
        PocketShot failed = new PocketShot();
        ok(failed.decide("이거 뭐야")==WAIT && failed.saved(original,false)==MISSING && failed.take()==null);
        PocketShot old = new PocketShot();
        old.decide("설명해 줘");
        old.cancel();
        ok(old.saved(original,true)==KEEP && old.take()==null);
        ok(PocketShot.singleNewFile(List.of("b","a"),"a","b"));
        ok(!PocketShot.singleNewFile(List.of("b","a","c"),"a","c"));
        ok(!PocketShot.singleNewFile(List.of("b"),"a","b"));
        ok(!PocketShot.singleNewFile(List.of("a","b"),null,"b"));
        ok(!PocketShot.singleNewFile(List.of("a","b"),"b","b"));
        System.out.println("Physical buttons, native invocation, touch, debounce, two arrival orders, cancellation, no-speech and stale photo tests passed");
    }
}
