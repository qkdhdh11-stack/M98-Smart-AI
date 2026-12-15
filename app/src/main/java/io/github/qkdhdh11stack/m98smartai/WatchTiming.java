package io.github.qkdhdh11stack.m98smartai;

import java.util.Locale;

/** Only the latest successful timings for each input. No audio, sentence, device ID or wall clock. */
final class WatchTiming {
    private static WatchTiming voice, typed;
    private final long start, recognition, translation, send;
    private final int quiet;
    private final String language, mode;

    private WatchTiming(long captureEnd, int trailingMs, long translating, long sending,
                        long finished, String code, boolean offline, boolean card) {
        start = captureEnd >= 0 ? captureEnd : translating;
        recognition = captureEnd >= 0 ? translating - captureEnd : -1;
        quiet = trailingMs;
        translation = sending - translating;
        send = finished - sending;
        language = WatchLanguages.label(code);
        mode = card ? "여행 문장" : offline ? "오프라인" : "온라인";
    }

    static synchronized void record(long captureEnd, int trailingMs, long translating, long sending,
                                    long finished, String code, boolean offline, boolean card) {
        if (captureEnd > translating || translating < 0 || sending < translating ||
                finished < sending || WatchLanguages.label(code) == null) return;
        WatchTiming result = new WatchTiming(captureEnd,trailingMs,translating,sending,finished,code,offline,card);
        if (captureEnd >= 0) {
            if (voice == null || voice.start <= result.start) voice = result;
        } else if (typed == null || typed.start <= result.start) typed = result;
    }

    private static String seconds(long ms) {
        return String.format(Locale.ROOT, "%.2f초", ms/1000.0);
    }
    private String detail() {
        boolean spoken = recognition >= 0;
        StringBuilder s = new StringBuilder(spoken ? "안경 음성" : "직접 입력");
        s.append(" · ").append(language).append(" · ").append(mode);
        if (spoken && quiet >= 0) s.append("\n말끝 대기 추정  ").append(seconds(quiet));
        if (spoken) s.append("\n음성 처리  ").append(seconds(recognition));
        s.append("\n번역  ").append(seconds(translation));
        s.append("\n전송 처리  ").append(seconds(send));
        s.append(spoken ? "\n녹음 종료 후 합계  " : "\n버튼을 누른 뒤 합계  ")
                .append(seconds(Math.max(0,recognition) + translation + send));
        return s.toString();
    }
    static synchronized String summary() {
        if (voice == null && typed == null)
            return "안경으로 보내거나 여기에 직접 입력해 보내면 각각 최근 한 건의 처리 시간을 볼 수 있어요.";
        StringBuilder s = new StringBuilder();
        if (voice != null) s.append(voice.detail()).append("\n\n");
        if (typed != null) s.append(typed.detail()).append("\n\n");
        if (voice != null && voice.quiet >= 0) s.append("말끝 대기 추정치는 합계에 포함되지 않아요. ");
        return s.append("휴대폰에서 전송 처리가 끝날 때까지 측정해요. 워치 화면 표시와 음성 재생 시점은 측정하지 않아요.").toString();
    }
    static synchronized void clear() { voice = typed = null; }
}
