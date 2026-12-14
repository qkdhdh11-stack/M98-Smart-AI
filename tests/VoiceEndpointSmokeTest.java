package io.github.qkdhdh11stack.m98smartai;
import java.util.Random;

public final class VoiceEndpointSmokeTest {
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
    }
    private static byte[] fixture(int rate, int channels, boolean keys, int voiceMs) {
        Random random = new Random(997);
        byte[] out = new byte[rate*channels*2];
        for (int i=0; i<rate; i++) {
            double t = (double)i / rate;
            double sample = 18*random.nextGaussian();
            if (keys) {
                double offset = t % .078;
                sample += (3600*random.nextGaussian()+6000*Math.sin(2*Math.PI*1650*offset))
                        * Math.exp(-offset*310);
            }
            if (i>=rate/10 && i<rate/10+rate*voiceMs/1000) {
                double phase = 2*Math.PI*(173*t+14*t*t);
                sample += 1600*(Math.sin(phase)+.4*Math.sin(2*phase)+.3*Math.sin(3*phase));
            }
            for (int c=0;c<channels;c++) {
                int j=2*(i*channels+c);
                out[j]=(byte)(int)sample;
                out[j+1]=(byte)((int)sample>>8);
            }
        }
        return out;
    }
    public static void main(String[] args) {
        VoiceEndpointDetector quiet = new VoiceEndpointDetector();
        for (int i=0;i<30;i++) check(!quiet.sample(false), "silent start");
        check(!quiet.hasHeardSpeech(), "no voice");
        check(!quiet.shouldExpire(true,4999) && quiet.shouldExpire(true,5000), "5 s follow-up");
        check(!quiet.shouldExpire(false,20000), "manual call unaffected");
        VoiceEndpointDetector speaking = new VoiceEndpointDetector();
        check(!speaking.sample(true) && speaking.hasHeardSpeech(), "short reply");
        check(!speaking.shouldExpire(true,5010), "speaking through 5 s");
        check(!speaking.sample(false) && !speaking.sample(false), "short pause");
        check(!speaking.sample(true), "pause reset");
        check(!speaking.sample(false) && !speaking.sample(false) && speaking.sample(false), "3 quiet windows");
        for (int rate : new int[]{8000,16000,44100,48000}) for (int channels : new int[]{1,2}) {
            check(!VoiceEndpointDetector.containsSpeech(fixture(rate,channels,false,0),rate,channels,0), "quiet");
            check(!VoiceEndpointDetector.containsSpeech(fixture(rate,channels,true,0),rate,channels,0), "keys");
            check(VoiceEndpointDetector.containsSpeech(fixture(rate,channels,false,90),rate,channels,0), "brief voice");
            check(VoiceEndpointDetector.containsSpeech(fixture(rate,channels,true,740),rate,channels,620), "voice with keys");
            check(!VoiceEndpointDetector.containsSpeech(fixture(rate,channels,true,110),rate,channels,620), "old speech");
        }
        check(!VoiceEndpointDetector.containsSpeech(new byte[23],48000,1,0), "bad length");
        check(!VoiceEndpointDetector.containsSpeech(null,48000,1,0), "no samples");
        System.out.println("Voice, noise, short replies, mixed speech, 5 s follow-up and pause tests passed");
    }
}
