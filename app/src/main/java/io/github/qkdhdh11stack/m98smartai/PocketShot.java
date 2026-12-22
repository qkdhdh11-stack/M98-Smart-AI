package io.github.qkdhdh11stack.m98smartai;

/**
 * One shutter, one description, one verified image. No gallery lookup.
 * State lives only until cancellation, replacement, timeout, or first consumption.
 */
final class PocketShot {
    // Deadlines, never sleeps. The Wi-Fi request starts after BLE preparation
    // (320 + optional 650 + 1900 ms). The shutter can precede CAPTURE_DONE.
    static final long CAPTURE_LIMIT_MS = 9_500L;
    static final int WIFI_SEARCH_MS = 25_000;
    static final long COPY_LIMIT_MS = 3_000L + WIFI_SEARCH_MS + 6_000L;
    static final long DECISION_LIMIT_MS = CAPTURE_LIMIT_MS + COPY_LIMIT_MS + 1_500L;

    static final String NO_PREVIEW="미리보기 수신 실패";
    static boolean validPreview(byte[] jpeg,int width,int height){
        return OriginalPhoto.complete(jpeg) && jpeg.length<=2_097_152 &&
                width>0 && height>0 && width<=4096 && height<=4096;
    }

    static final String NO_RESPONSE="촬영 응답 없음";
    static final String NO_COMPLETION="촬영 완료 신호 없음";
    static final String PARTIAL="사진 수신 미완료";
    static final String UNCONFIRMED="촬영 확인 신호 부족";

    static String failureSpeech(String status,boolean mismatch){
        if(mismatch)return "방금 찍은 사진인지 확인할 수 없어.";
        if(status.startsWith(NO_PREVIEW))return "블루투스 미리보기를 받지 못했어. 휴대폰 사진 설명에서 원본을 가져올 수 있어.";
        if(status.startsWith(NO_RESPONSE))return "앞버튼 신호는 받았지만 안경에서 촬영 응답이 오지 않았어.";
        if(status.startsWith(NO_COMPLETION))return "안경에서 촬영 완료 신호가 오지 않았어.";
        if(status.startsWith(PARTIAL))return "사진 데이터가 일부만 도착해서 촬영을 확인할 수 없어.";
        if(status.startsWith(UNCONFIRMED))return "방금 찍은 사진인지 확인할 수 없어.";
        if(status.contains("Wi-Fi"))return "안경 와이파이로 사진을 가져오지 못했어.";
        return "사진 원본을 받지 못했어.";
    }

    static final String PROMPT = "방금 찍은 사진에서 가장 중요한 대상이 무엇인지 한 문장으로 설명해 줘. 확실하지 않으면 추측하지 마.";
    static PocketShot forCapture() {
        PocketShot shot = new PocketShot();
        shot.requestDescription();
        return shot;
    }

    enum Result { WAIT, KEEP, DESCRIBE, MISSING }
    private boolean decided, wanted, received, closed;
    private byte[] original;

    static boolean asks(String raw) {
        String text = PocketControls.compact(DialogueTranscript.clean(raw));
        if (text.isEmpty()) return false;
        return text.matches("(?:방금|지금|방금찍은|지금찍은)?"
                + "(?:이|이거|이것|이것이|이게|이거좀|이것좀|이걸|(?:이)?사진(?:을|이|좀|속에?)?|눈앞에|앞에)?"
                + "(?:좀|한번)?(?:뭐야|모야|머야|뭐예요|뭐에요|뭔데|뭘까|무엇이야|뭐가보여|뭐가있어|"
                + "(?:뭔지|무엇인지)(?:좀)?(?:알려줘|설명해줘|설명해주세요)|"
                + "설명해|설명해줘|설명좀해줘|설명해주세요|설명해줄래|설명해봐|읽어줘)");
    }
    static boolean singleNewFile(java.util.List<String> files, String previous, String newest) {
        if (previous == null || newest == null || previous.equalsIgnoreCase(newest)) return false;
        String base = previous.substring(previous.lastIndexOf('/') + 1);
        boolean foundNewest = false;
        boolean found = false;
        for (String f : files) {
            if (previous.equalsIgnoreCase(f)) { found = true; continue; }
            if (f.substring(f.lastIndexOf('/') + 1).compareToIgnoreCase(base) > 0) {
                // An identical path can appear in more than one listing group.
                // Distinct paths (including case variants) are still ambiguous.
                if (!newest.equals(f)) return false;
                foundNewest = true;
            }
        }
        return found && foundNewest;
    }
    Result requestDescription() {
        if (closed || decided) return Result.KEEP;
        decided = wanted = true;
        return result();
    }
    Result decide(String text) {
        if (closed || decided) return Result.KEEP;
        decided = true;
        wanted = asks(text);
        return result();
    }
    Result saved(byte[] jpeg, boolean matched) {
        if (closed || received) return Result.KEEP;
        received = true;
        if (matched && jpeg != null && jpeg.length > 0) original = jpeg;
        return result();
    }
    private Result result() {
        if (!decided) return Result.WAIT;
        if (!wanted) { cancel(); return Result.KEEP; }
        if (!received) return Result.WAIT;
        return original == null ? Result.MISSING : Result.DESCRIBE;
    }
    byte[] take() {
        if (closed || !decided || !wanted || original == null) return null;
        byte[] result = original;
        cancel();
        return result;
    }
    void cancel() { original = null; closed = true; }
}
