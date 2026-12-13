package io.github.qkdhdh11stack.m98smartai;

public final class VoiceEndpointSmokeTest {
    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }

    public static void main(String[] args) {
        VoiceEndpointDetector quiet = new VoiceEndpointDetector();
        for (int i = 0; i < 30; i++)
            check(!quiet.sample(80f + (i % 5) * 10f), "Silence must not send a question");
        check(!quiet.hasHeardSpeech(), "Ambient noise is not speech");

        VoiceEndpointDetector speaking = new VoiceEndpointDetector();
        check(!speaking.sample(1500f), "One burst does not count as speech");
        check(!speaking.sample(1800f), "Two bursts start speech but do not end");
        check(speaking.hasHeardSpeech(), "Speech detection should latch");
        check(!speaking.sample(1450f), "Ongoing speech never triggers endpoint");
        check(!speaking.sample(120f), "Do not cut at first quiet sample");
        check(!speaking.sample(110f), "Do not cut at second quiet sample");
        check(speaking.sample(100f), "End after three silent windows");

        VoiceEndpointDetector interrupted = new VoiceEndpointDetector();
        interrupted.sample(1700f);
        interrupted.sample(1800f);
        interrupted.sample(100f);
        interrupted.sample(1700f);
        check(!interrupted.sample(100f), "A brief pause must reset silence counter");
        check(!interrupted.sample(100f), "The next quiet window is not end yet");
        check(interrupted.sample(100f), "Three quiet windows end the utterance");

        VoiceEndpointDetector spike = new VoiceEndpointDetector();
        spike.sample(2000f);
        for (int i = 0; i < 10; i++) check(!spike.sample(50f), "Noise spike shouldn't start AI");
        check(!spike.hasHeardSpeech(), "A single spike is noise");

        System.out.println("Voice endpoint tests passed");
    }
}
