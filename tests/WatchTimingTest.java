package io.github.qkdhdh11stack.m98smartai;

public final class WatchTimingTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(WatchTiming.summary()); }
    public static void main(String[] args) {
        WatchTiming.clear();
        String empty = WatchTiming.summary();
        WatchTiming.record(100,800,90,500,800,"ja",true,false);
        check(WatchTiming.summary().equals(empty));
        WatchTiming.record(1000,820,3120,3490,3610,"ja",true,false);
        String a=WatchTiming.summary();
        for (String expected : new String[]{"안경 음성 · 일본어 · 오프라인","0.82초","2.12초","0.37초","0.12초","2.61초"})
            check(a.contains(expected));
        WatchTiming.record(500,400,900,1700,3800,"en",true,false);
        check(WatchTiming.summary().equals(a));
        WatchTiming.record(-1,-1,4000,4270,4390,"ja",true,false);
        String both=WatchTiming.summary();
        check(both.contains("안경 음성") && both.contains("직접 입력") && both.contains("0.39초"));
        WatchTiming.record(-1,-1,5000,5050,5150,"es",false,true);
        check(WatchTiming.summary().contains("스페인어 · 여행 문장") && !WatchTiming.summary().contains("0.39초"));
        WatchTiming.record(5600,-1,6000,6300,6800,"en",false,false);
        check(WatchTiming.summary().contains("영어 · 온라인") && !WatchTiming.summary().contains("말끝 대기"));
        WatchTiming.clear();
        check(WatchTiming.summary().equals(empty));
        System.out.println("Watch timings: monotonic, stale callback, separate input paths, sums, mode, clear OK");
    }
}
