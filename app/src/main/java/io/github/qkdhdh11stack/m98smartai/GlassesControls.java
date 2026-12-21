package io.github.qkdhdh11stack.m98smartai;

/** Decode only validated M98 control notifications. Does not write to firmware. */
final class GlassesControls {
    enum Event { NONE, INVOKE, REAR_KEY, CANCEL, MIC_END, SHUTTER_KEY, CAPTURE_ACK, CAPTURE_DONE }
    enum Action { IGNORE, START, INTERRUPT, STOP }
    private long lastKey = -1, lastWake = -1;
    private boolean lastStopOnly;

    private static boolean valid(byte[] p) {
        if (p == null || p.length < 7 || p.length > 15 || (p[0] & 255) != 0xac ||
                p[1] != 0x55 || p[2] != 0 || (p[3] & 255) != p.length - 4) return false;
        int sum = 0;
        for (int i=4; i<p.length-1; i++) sum += p[i] & 255;
        return (byte) sum == p[p.length-1];
    }

    // Observed on the M98 during taps. Never make this a general wake or stop key.
    static boolean fcCandidate(byte[] p) {
        return valid(p) && p.length == 7 && (p[4] & 255) == 0xfc;
    }

    static Event parse(byte[] p) {
        if (!valid(p)) return Event.NONE;
        int kind = p[4] & 255, value = p[5] & 255;
        if (kind == 0x45 && p.length == 15 && value == 0) return Event.CAPTURE_DONE;
        if (p.length != 7) return Event.NONE;
        if (kind == 0x22 && value == 1) return Event.CAPTURE_ACK;
        if (kind == 0xf8 && value == 0) return Event.SHUTTER_KEY;
        if (kind == 0x97 && value == 1) return Event.INVOKE;
        if (kind == 0xf8 && value == 1) return Event.REAR_KEY;
        if (kind == 0x51 && value == 0) return Event.CANCEL;
        if (kind == 0x56 && value == 0) return Event.MIC_END;
        return Event.NONE;
    }

    // Main thread only. Two replies in RAM so that a new reply after an
    // interruption does not hide the signal. Never retain payloads or speech.
    static final class ReplySignals {
        private String previous, current;
        private int count;

        void begin(boolean mediaReady) {
            previous=current;
            current=mediaReady ? "버튼 신호 없음" : "미디어 제어 준비 실패";
            count=0;
        }

        private void add(String label) {
            if (current==null || count>=4) return;
            current=count==0 ? label : current+" · "+label;
            count++;
        }

        void control(byte[] packet) {
            if (current==null || count>=4 || !valid(packet) || packet.length!=7) return;
            switch (parse(packet)) {
                case REAR_KEY: add("뒷버튼"); break;
                case SHUTTER_KEY: add("앞버튼"); break;
                case INVOKE: add("안경 호출"); break;
                case CANCEL: add("안경 중지"); break;
                case MIC_END: add("녹음 종료"); break;
                case NONE:
                    int kind=packet[4]&255;
                    if (kind!=0x46 && kind!=0x53 && kind!=0x25)
                        add(String.format(java.util.Locale.ROOT,"기타 신호 %02X",kind));
                    break;
                default: break;
            }
        }

        void touchAccepted() { add("터치로 끼어들기 (FC)"); }

        void media(boolean stop, boolean ignored) {
            add(ignored ? "미디어 신호 중복" : stop ? "미디어 중지" : "미디어 끼어들기");
        }

        String summary() {
            if (current==null) return "";
            return "최근 답변 중  "+current+(previous==null ? "" : "\n직전 답변 중  "+previous);
        }
    }

    Action button(long now, boolean wake, boolean stopOnly, boolean speaking,
                  boolean listening, boolean pending) {
        // A single hardware key can send F8 then 51 within a few milliseconds.
        if (lastKey >= 0 && now - lastKey < 420L && (!stopOnly || lastStopOnly))
            return Action.IGNORE;
        if (wake && lastWake >= 0 && now - lastWake < 1000L) return Action.IGNORE;
        lastKey = now;
        lastStopOnly = stopOnly;
        if (wake) lastWake = now;
        if (speaking) return stopOnly ? Action.STOP : Action.INTERRUPT;
        if (listening || pending) return wake && !stopOnly ? Action.IGNORE : Action.STOP;
        return stopOnly ? Action.IGNORE : Action.START;
    }
}
