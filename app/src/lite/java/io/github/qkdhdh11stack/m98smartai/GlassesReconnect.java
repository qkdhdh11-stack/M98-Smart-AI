package io.github.qkdhdh11stack.m98smartai;

/** Policy for one saved pair. No discovery, polling loop, or stored audio. */
final class GlassesReconnect {
    static final String WAITING = "안경 재연결 대기";
    static final String AUDIO_WAIT = "버튼 연결 · 오디오 대기";
    static final String RADIO_OFF = "블루투스 꺼짐";
    static final long RETURN_GRACE_MS = 4500L;
    static final int QUICK_TRIES = 4;

    // Only for failures to create or configure a client. Out of range is
    // handled by the platform's autoConnect registration, without a timer.
    static long retryMs(int failures) {
        return Math.min(60_000L, 1500L << Math.min(6, Math.max(0, failures-1)));
    }

    static boolean sameOutput(String selected, String actual, String selectedName, String product) {
        if (selected==null || selected.isEmpty()) return false;
        if (selected.equalsIgnoreCase(actual)) return true;
        // Older phones and some audio stacks redact the hardware address.
        if (actual!=null && !actual.isEmpty() && !"02:00:00:00:00:00".equals(actual) &&
                !"00:00:00:00:00:00".equals(actual) && !actual.contains("XX:")) return false;
        return selectedName!=null && !selectedName.isEmpty() &&
                selectedName.equalsIgnoreCase(product) &&
                (selectedName.regionMatches(true,0,"M98",0,3) ||
                 selectedName.regionMatches(true,0,"EyeVue",0,6));
    }

    private GlassesReconnect() {}
}

