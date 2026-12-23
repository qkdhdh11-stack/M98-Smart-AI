package io.github.qkdhdh11stack.m98smartai;

/** Pure input arbitration. No key event may simulate a second camera shutter. */
final class PocketControls {
    enum Step { NONE, CAMERA_KEY, LISTEN, NATIVE_LISTEN, STOP, INTERPRET, END }
    private long lastRear = -1, lastNative = -1, lastTouch = -1, lastPhoto = -1;
    private static boolean within(long now, long prior, long interval) {
        return prior >= 0 && now >= prior && now - prior < interval;
    }

    Step key(GlassesControls.Event e, long now, boolean busy, boolean mic, boolean speaking) {
        switch (e) {
            case SHUTTER_KEY:
                if (within(now, lastPhoto, 420)) return Step.NONE;
                lastPhoto = now;
                return Step.CAMERA_KEY;
            case REAR_KEY:
                if (within(now, lastRear, 350) || within(now, lastNative, 175)) return Step.NONE;
                lastRear = now;
                return busy ? Step.STOP : Step.LISTEN;
            case CANCEL:
                // Some devices send 51 immediately after F8 01. This is never a new request.
                return !busy || within(now, lastRear, 420) ? Step.NONE : Step.STOP;
            case INVOKE:
                // A repeated invocation on an open microphone is not a stop key.
                // Do not reset the capture deadline or debounce the next rear press.
                if (mic) return Step.NONE;
                if (within(now, lastNative, 600) || within(now, lastRear, 450) ||
                        within(now, lastTouch, 450)) return Step.NONE;
                lastNative = now;
                return busy ? Step.STOP : Step.NATIVE_LISTEN;
            case MIC_END: return mic ? Step.END : Step.NONE;
            default: return Step.NONE;
        }
    }

    // FC has only been observed on this device family. Opt in per device and
    // ignore repeats, control bursts and every non-idle phase.
    Step interpretationTap(byte[] packet,long now,boolean enabled,boolean idle) {
        if(!enabled || !idle || !GlassesControls.fcCandidate(packet)
                || within(now,lastTouch,1400) || within(now,lastRear,600)
                || within(now,lastNative,600) || within(now,lastPhoto,900))return Step.NONE;
        lastTouch=now;
        return Step.INTERPRET;
    }

    boolean finishTap(byte[] packet,long now,boolean enabled) {
        if(!enabled || lastTouch<0 || within(now,lastTouch,1600) ||
                !GlassesControls.fcCandidate(packet))return false;
        lastTouch=now;
        return true;
    }
    Step touch(long now, boolean speaking, boolean stopOnly) {
        if (!stopOnly || !speaking || within(now, lastTouch, 420) || within(now, lastRear, 350)) return Step.NONE;
        lastTouch = now;
        return Step.STOP;
    }

    static String compact(String text) {
        return text == null ? "" : text.replaceAll("[\\s?!？！.,]", "");
    }
    static boolean stopWords(String text) {
        return compact(text).matches("(?:그만|그만해|멈춰|대화종료|대화중지|답변중지|종료해줘)");
    }
    // Only explicit requests for a NEW preview may issue a shutter command.
    static boolean previewWords(String text) {
        return compact(text).matches("(?:미리보기|미리보기로|메뉴판|간판)(?:사진)?(?:을|좀)?(?:찍어줘|찍어주세요|촬영해줘)");
    }
    static boolean shutterWords(String text) {
        return compact(text).matches("(?:사진|사진을|사진한장|사진좀|사진한장만)(?:찍어|찍어줘|촬영해줘)");
    }
    static boolean visualWords(String text) {
        String q = compact(text);
        return q.matches("(?:이거|이게)(?:모야|머야|뭐야|뭐예요|뭐에요|뭔지알려줘|뭔지설명해줘|설명해줘)"
                + "|(?:지금|내가)보고있는게뭐야|지금뭐보고있어|눈앞에뭐가있어|앞에뭐가보여|보이는거설명해줘");
    }

}
