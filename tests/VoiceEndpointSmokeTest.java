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
    private static byte[] tone(int rate, int channels, int hz) {
        byte[] out = fixture(rate, channels, false, 0);
        for (int i=0; i<rate; i++) {
            int sample = (int)(1800*Math.sin(2*Math.PI*hz*i/rate));
            for (int c=0;c<channels;c++) {
                int j=2*(i*channels+c);
                out[j]=(byte)sample;
                out[j+1]=(byte)(sample>>8);
            }
        }
        return out;
    }
    private static void streaming(int rate, int channels) {
        VoiceEndpointDetector detector = new VoiceEndpointDetector();
        byte[] keys = fixture(rate,channels,true,0);
        check(!detector.sample(VoiceEndpointDetector.analyze(keys,rate,channels,0)), "keys at start");
        check(!detector.hasHeardSpeech(), "ignore typing");
        byte[] first = fixture(rate,channels,true,260);
        check(!detector.sample(VoiceEndpointDetector.analyze(first,rate,channels,0)), "640 ms pause");
        check(detector.hasHeardSpeech() && detector.nextPollMs()<VoiceEndpointDetector.POLL_MS, "check near end");
        check(!detector.sample(null), "decoder error");
        byte[] again = fixture(rate,channels,true,800);
        check(!detector.sample(VoiceEndpointDetector.analyze(again,rate,channels,0)), "continued speech");
        check(!detector.shouldExpire(true,2500), "continue across deadline");
        check(detector.sample(VoiceEndpointDetector.analyze(keys,rate,channels,0)), "typing after speech");
        for (int hz : new int[]{60,120,440,1000}) {
            check(!VoiceEndpointDetector.containsSpeech(tone(rate,channels,hz),rate,channels,0), "steady tone " + hz);
        }
    }
    private static void cueAndQuestion(int rate, int hz, int harmonic, int onsetMs) {
        VoiceEndpointDetector detector = new VoiceEndpointDetector();
        // Distorted 90 ms beep, optional speech, 820 ms pause, more speech.
        byte[] pcm=new byte[rate*12];
        Random noise=new Random(3456);
        for(int i=0;i<pcm.length/2;i++) {
            double t=i/(double)rate;
            int ms=i*1000/rate;
            double v=12*noise.nextGaussian();
            if(ms>=80 && ms<170) {
                double phase=2*Math.PI*hz*t;
                v+=3200*(Math.sin(phase)+.25*Math.sin(harmonic*phase));
            }
            int dt=ms-onsetMs;
            if(onsetMs>=0 && dt>=0 && (dt<520 || (dt>=1340 && dt<1990))) {
                double p=2*Math.PI*(173*t+7*t*t);
                v+=1500*(Math.sin(p)+.4*Math.sin(2*p)+.3*Math.sin(3*p));
            }
            pcm[2*i]=(byte)(int)v;
            pcm[2*i+1]=(byte)((int)v>>8);
        }
        byte[] original=pcm.clone();
        int stop=-1;
        for(int ms=480;ms<=5900;ms+=detector.nextPollMs()) {
            int received=ms/20;
            int from=Math.max(0,received-VoiceEndpointDetector.WINDOW_FRAMES);
            byte[] tail=java.util.Arrays.copyOfRange(pcm,from*rate/25,received*rate/25);
            VoiceEndpointDetector.Window w=VoiceEndpointDetector.analyze(tail,rate,1,0,from*20);
            if(detector.sampleClip(w,received,received)){stop=ms;break;}
        }
        String name="rate="+rate+" tone="+hz+" onset="+onsetMs+" end="+stop;
        if(onsetMs<0)check(!detector.hasHeardSpeech() && stop<0,"cue only "+name);
        else check(stop>=onsetMs+1990+900 && stop<onsetMs+1990+1600,"complete question "+name);
        check(VoiceEndpointDetector.containsSpeech(pcm,rate,1,0)==(onsetMs>=0),"final clip "+name);
        check(java.util.Arrays.equals(original,pcm),"keep initial samples");
    }
    private static void startRace() {
        VoiceEndpointDetector.Start s=new VoiceEndpointDetector.Start();
        s.reset(true);
        s.packet(1200);
        check(s.early(1500,1000,15) && s.defer(15) && !s.defer(15),"coalesce early END");
        check(s.continued(28),"packets after stale END");
        check(s.defer(28) && s.draining(29) && !s.continued(29),"trailing packet after early end");
        check(s.canResume(29,960) && !s.canResume(29,1100),"only one retry");
        s.reset(false);
        check(!s.canResume(6,400),"no native or automatic restart");
        s.reset(true);
        check(!s.early(4000,1000,5) && !s.early(1490,1000,70),"ordinary end");
        check(!s.canResume(40,1000) && !s.canResume(4,2600),"bounded retry");
        s.reset(true);
        check(!s.stalled(10,20,1350),"packets still arriving");
        check(s.stalled(20,20,1650) && !s.canResume(20,2000),"stall and END share a retry");
        s.reset(true);
        check(s.defer(9) && !s.stalled(9,9,1600),"END check already pending");
        s.reset(true);
        check(s.canResume(8,900) && !s.stalled(8,8,1650),"cannot reopen twice");
        s.reset(false);
        check(!s.stalled(0,0,1650),"native invocation is not a button");
        VoiceEndpointDetector rear=new VoiceEndpointDetector(true);
        check(!rear.sampleClip(new VoiceEndpointDetector.Window(true,1100,false),110,110),"pause in question");
        check(!rear.sampleClip(new VoiceEndpointDetector.Window(true,10,false),130,130),"question resumes");
        check(rear.sampleClip(new VoiceEndpointDetector.Window(false,1300,false),195,195),"sentence ended");
        VoiceEndpointDetector d=new VoiceEndpointDetector();
        check(!d.sampleClip(new VoiceEndpointDetector.Window(true,180,false),24,24),"early sound");
        check(!d.sampleClip(new VoiceEndpointDetector.Window(false,1300,false),80,80),"do not commit initial blip");
        check(!d.sampleClip(new VoiceEndpointDetector.Window(true,100,false),105,105),"late speech");
        check(!d.sampleClip(new VoiceEndpointDetector.Window(true,1020,false),155,164),"decoder backlog");
        check(!d.sampleClip(new VoiceEndpointDetector.Window(true,30,false),164,164),"resumed speech");
        check(d.sampleClip(new VoiceEndpointDetector.Window(true,1000,false),214,214),"end after real pause");
    }
    // Two bursts of synthetic voiced PCM separated by a speaking pause. Use
    // the same rolling tail size and scheduled checks as the pocket service.
    private static void touchPause(int rate,int gap,int lag){
        VoiceEndpointDetector d=VoiceEndpointDetector.touchInterpretation();
        int firstEnd=1820, secondStart=firstEnd+gap, lastEnd=secondStart+1360;
        byte[] pcm=new byte[(lastEnd+3000)*rate/500];
        Random noise=new Random(867);
        for(int i=0;i<pcm.length/2;i++){
            int ms=i*1000/rate;
            double t=i/(double)rate, v=noise.nextGaussian()*15;
            if((ms>=580 && ms<firstEnd) || (ms>=secondStart && ms<lastEnd)){
                double angle=2*Math.PI*(165*t+6*t*t);
                v+=(ms<firstEnd?1600:620)*(Math.sin(angle)+.4*Math.sin(2*angle)+.3*Math.sin(3*angle));
            }
            pcm[i*2]=(byte)(int)v;
            pcm[i*2+1]=(byte)((int)v>>8);
        }
        int stop=-1;
        for(int ms=480;ms<=lastEnd+2800;ms+=d.nextPollMs()+lag){
            int frames=ms/20;
            int from=Math.max(0,frames-d.windowFrames());
            byte[] tail=java.util.Arrays.copyOfRange(pcm,from*rate/25,frames*rate/25);
            VoiceEndpointDetector.Window w=VoiceEndpointDetector.analyze(tail,rate,1,d.windowFrames()*20,from*20,true);
            if(d.sampleClip(w,frames,frames+lag/20)){stop=ms;break;}
        }
        check(stop>=lastEnd+1700 && stop<=lastEnd+2450,
                "touch gap="+gap+" rate="+rate+" lag="+lag+" stop="+stop+" last="+lastEnd);
    }

    // A steady harmonic alone used to keep the microphone open to 25 s.
    // Continue across a 1.6 s pause, including a quieter final number.
    private static void motor(int rate,int hz,int level,int lag,boolean speak){
        VoiceEndpointDetector d=VoiceEndpointDetector.touchInterpretation();
        int stop=-1;
        byte[] pcm=new byte[rate*16];
        Random noise=new Random(711);
        for(int i=0;i<pcm.length/2;i++){
            double t=i/(double)rate, b=2*Math.PI*hz*t;
            double v=16*noise.nextGaussian()+level*(Math.sin(b)+.55*Math.sin(2*b)+.25*Math.sin(3*b));
            if(speak && ((t>=.7 && t<2.7) || (t>=4.3 && t<4.95))){
                double a=2*Math.PI*(180*t+7*t*t);
                v+=(t<3?1300:450)*(Math.sin(a)+.4*Math.sin(2*a)+.3*Math.sin(3*a));
            }
            pcm[2*i]=(byte)(int)v;
            pcm[2*i+1]=(byte)((int)v>>8);
        }
        for(int ms=480;ms<7990;ms+=d.nextPollMs()+lag){
            int frames=ms/20,from=Math.max(0,frames-d.windowFrames());
            byte[] tail=java.util.Arrays.copyOfRange(pcm,from*rate/25,frames*rate/25);
            byte[] original=tail.clone();
            VoiceEndpointDetector.Window w=VoiceEndpointDetector.analyze(
                    tail,rate,1,d.windowFrames()*20,from*20,true);
            check(java.util.Arrays.equals(original,tail),"touch must not alter samples");
            if(d.sampleClip(w,frames,frames+lag/20)){stop=ms;break;}
        }
        String test="motor "+hz+" level="+level+" rate="+rate+" lag="+lag+" stop="+stop;
        if(speak)check(stop>=6650 && stop<=7600,test);
        else check(!d.hasHeardSpeech() && stop<0,"motor alone "+test);
    }

    // One 950 ms pause and a quieter last phrase over mechanical hum + broadband noise.
    private static void noisyRoom(boolean touch,int level,int hiss){
        int rate=16000;
        byte[] pcm=new byte[rate*2*8];
        Random noise=new Random(77);
        for(int i=0;i<rate*8;i++){
            double t=i/(double)rate,a=2*Math.PI*(180*t+8*t*t),b=2*Math.PI*(120*t);
            double v=hiss*noise.nextGaussian()+level*(Math.sin(b)+.55*Math.sin(2*b)+.25*Math.sin(3*b));
            if(t>=.7 && t<2.7 || t>=3.65 && t<4.2)
                v+=(t<3?1400:650)*(Math.sin(a)+.35*Math.sin(2*a)+.31*Math.sin(3*a));
            pcm[i*2]=(byte)(int)v;
            pcm[i*2+1]=(byte)(((int)v)>>8);
        }
        VoiceEndpointDetector d=touch?VoiceEndpointDetector.touchInterpretation():new VoiceEndpointDetector(true);
        int stop=-1;
        for(int ms=480;ms<7950;ms+=d.nextPollMs()){
            int n=ms/20,from=Math.max(0,n-d.windowFrames());
            VoiceEndpointDetector.Window w=VoiceEndpointDetector.analyze(
                    java.util.Arrays.copyOfRange(pcm,from*rate/25,n*rate/25),rate,1,d.windowFrames()*20,from*20,true);
            if(d.sampleClip(w,n,n)){stop=ms;break;}
        }
        check(stop>=(touch?5900:5300) && stop<6500,"mixed noise end "+stop);
    }

    private static void touchTiming(){
        for(boolean touch:new boolean[]{false,true})
            for(int motor:new int[]{0,120,220,350})
                for(int hiss:new int[]{16,64,128,250,440})noisyRoom(touch,motor,hiss);
        System.out.println("40 mixed background checks with a quiet final phrase passed");
        for(int rate:new int[]{16000,48000})
            for(int hz:new int[]{100,120,147})
                for(int level:new int[]{120,220})
                    for(int lag:new int[]{0,140})
                        for(boolean speak:new boolean[]{false,true})motor(rate,hz,level,lag,speak);
        System.out.println("48 touch checks with steady motors and quieter second phrases passed");
        for(int rate:new int[]{16000,48000})
            for(int pause:new int[]{1000,1250,1450,1600})
                for(int lag:new int[]{0,80,140})touchPause(rate,pause,lag);
        VoiceEndpointDetector d=VoiceEndpointDetector.touchInterpretation();
        check(!d.sampleClip(new VoiceEndpointDetector.Window(true,50,false),100,100),"start");
        check(!d.sampleClip(new VoiceEndpointDetector.Window(false,1300,false),165,165),"breath");
        check(!d.sampleClip(new VoiceEndpointDetector.Window(false,1800,true),190,190),"new onset");
        check(!d.sampleClip(new VoiceEndpointDetector.Window(true,20,false),200,200),"second phrase");
        check(d.sampleClip(new VoiceEndpointDetector.Window(false,1900,false),295,295),"actual end");
        check(!d.sample(false) && !d.sample(false) && !d.sample(false),"packet gap");
        check(d.sample(false),"bounded stall");
        System.out.println("Touch interpretation: 24 pause scenarios, resumption and packet gaps passed");
    }
    public static void main(String[] args) {
        startRace();
        for(int channels:new int[]{1,2}){
            int stride=channels*2;
            byte[] full=new byte[2*16000*stride];
            full[2]=111;
            full[16000*stride-2]=125;
            byte[] trimmed=VoiceEndpointDetector.trimQuietTail(full,16000,channels);
            check(trimmed.length==21760*stride,"tail margin");
            check(java.util.Arrays.equals(trimmed,java.util.Arrays.copyOf(full,trimmed.length)),"no cut inside");
            full[full.length-2]=123;
            check(VoiceEndpointDetector.trimQuietTail(full,16000,channels)==full,"last sound");
        }
        touchTiming();
        for(int rate:new int[]{16000,48000})
            for(int hz:new int[]{400,440,880,1000})
                for(int onset:new int[]{-1,0,180,360,1500,2200})
                    cueAndQuestion(rate,hz,hz==400?3:2,onset);
        System.out.println("48 startup audio scenarios and early END checks passed");
        VoiceEndpointDetector quiet = new VoiceEndpointDetector();
        for (int i=0;i<30;i++) check(!quiet.sample(false), "silent start");
        check(!quiet.hasHeardSpeech(), "no voice");
        check(!quiet.shouldExpire(true,2499) && quiet.shouldExpire(true,2500), "2.5 s follow-up");
        check("2.5초".equals(VoiceEndpointDetector.FOLLOW_UP_LABEL), "follow-up label");
        check(!quiet.shouldExpire(false,20000), "manual call unaffected");
        VoiceEndpointDetector speaking = new VoiceEndpointDetector();
        check(!speaking.sample(true) && speaking.hasHeardSpeech(), "short reply");
        check(!speaking.shouldExpire(true,2510), "speaking through 2.5 s");
        check(!speaking.sample(false) && !speaking.sample(false), "short pause");
        check(!speaking.sample(true), "pause reset");
        check(!speaking.sample(false) && !speaking.sample(false) && speaking.sample(false), "3 quiet windows");
        for (int rate : new int[]{8000,16000,44100,48000}) for (int channels : new int[]{1,2}) {
            streaming(rate,channels);
            check(!VoiceEndpointDetector.containsSpeech(fixture(rate,channels,false,0),rate,channels,0), "quiet");
            check(!VoiceEndpointDetector.containsSpeech(fixture(rate,channels,true,0),rate,channels,0), "keys");
            check(VoiceEndpointDetector.containsSpeech(fixture(rate,channels,false,90),rate,channels,0), "brief voice");
            check(VoiceEndpointDetector.containsSpeech(fixture(rate,channels,true,740),rate,channels,620), "voice with keys");
            check(!VoiceEndpointDetector.containsSpeech(fixture(rate,channels,true,110),rate,channels,620), "old speech");
        }
        check(!VoiceEndpointDetector.containsSpeech(new byte[23],48000,1,0), "bad length");
        check(!VoiceEndpointDetector.containsSpeech(null,48000,1,0), "no samples");
        System.out.println("Voice, typing, steady tones, short replies, 2.5 s follow-up and pause tests passed");
    }
}
