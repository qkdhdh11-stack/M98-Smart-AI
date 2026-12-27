package io.github.qkdhdh11stack.m98smartai;

/** Offline check on the already decoded glasses stream. No new microphone or file access. */
final class VoiceEndpointDetector {
    // A bare wake phrase allows a short wait for the start of a question.
    static final long FOLLOW_UP_MS = 2_500L;
    static final String FOLLOW_UP_LABEL = (FOLLOW_UP_MS / 1000.0) + "초";
    static final int WINDOW_FRAMES = 65;
    static final int WINDOW_MS = WINDOW_FRAMES * 20;
    static final int POLL_MS=480;
    private final int endMs;
    VoiceEndpointDetector(){this(false);}
    VoiceEndpointDetector(boolean conversational){this(conversational?1250:980);}
    private VoiceEndpointDetector(int endMs){this.endMs=endMs;}
    // Touch translation needs room for a pause before a quantity or a name.
    // The decoded tail must span the entire silence threshold plus codec padding.
    static VoiceEndpointDetector touchInterpretation(){return new VoiceEndpointDetector(1800);}
    int windowFrames(){return endMs>WINDOW_MS?(endMs+200)/20:WINDOW_FRAMES;}
    private static final int CUE_MS=500;
    private boolean pastCue, rechecking;
    // Stream-relative timestamps. A first short sound is provisional. Keep
    // recording a real question without throwing away its initial syllables.
    boolean sampleClip(Window w, int totalFrames, int receivedNow) {
        int audioMs=totalFrames*20;
        if(w!=null && w.speech && audioMs-w.quietMs>CUE_MS) pastCue=true;
        boolean end=sample(w);
        // If decoding was slow, inspect the newer tail once before committing.
        // Bound the extra pass even on a perpetually slow codec.
        if(end && !rechecking && receivedNow-totalFrames>4) {
            rechecking=true;
            nextPoll=1;
            return false;
        }
        rechecking=false;
        return end && (pastCue || audioMs>=FOLLOW_UP_MS);
    }

    // An END racing a start can belong to the preceding session. A continuing
    // stream wins. Recover a genuinely truncated manual start at most once.
    static final class Start {
        static final int SETTLE_MS=280;
        private boolean manual, retried, pending;
        private int atEnd;
        private long first;
        void reset(boolean manual) {
            this.manual=manual;
            first=-1;
            pending=retried=false;
        }
        void packet(long now) { if(first<0)first=now; }
        boolean early(long now,long started,int frames) {
            return now-started<2200 && frames<65 && (first<0 || now-first<1300);
        }
        boolean defer(int frames) {
            if(pending)return false;
            pending=true;
            atEnd=frames;
            return true;
        }
        // One or two packets already queued at END do not establish that the
        // stream is alive. Give those packets one bounded extra check.
        boolean draining(int frames) {
            if(frames<=atEnd || frames-atEnd>=4)return false;
            atEnd=frames;
            return true;
        }
        boolean continued(int frames) {
            pending=false;
            return frames>atEnd;
        }
        // Some firmware sends a partial burst with no END. Two unchanged snapshots
        // share the same one-retry budget as an explicit early END.
        boolean stalled(int previous,int frames,long elapsed) {
            return !pending && previous==frames && canResume(frames,elapsed);
        }
        boolean canResume(int frames,long elapsed) {
            if(!manual || retried || frames>=35 || elapsed>=2500)return false;
            retried=true;
            return true;
        }
    }

    private int nextPoll=POLL_MS;
    private boolean onsetGrace;
    private boolean heardSpeech;
    private int silentWindows;

    // Allow at least three polls and the full end threshold for a stalled stream. Missing packets are
    // not the same as measured silence. The normal streaming path uses sample(Window).
    boolean sample(boolean voiced) {
        nextPoll=POLL_MS;
        if (voiced) {
            onsetGrace = false;
            heardSpeech = true;
            silentWindows = 0;
        } else if (heardSpeech) {
            ++silentWindows;
        }
        return heardSpeech && silentWindows >= 3 && silentWindows*POLL_MS>=endMs;
    }

    static final class Window {
        final boolean speech, possibleOnset;
        final int quietMs;
        final boolean steadyTail;
        Window(boolean speech,int quietMs,boolean possibleOnset) {
            this(speech,quietMs,possibleOnset,false);
        }
        Window(boolean speech,int quietMs,boolean possibleOnset,boolean steadyTail) {
            this.steadyTail=steadyTail;
            this.speech=speech;this.quietMs=quietMs;this.possibleOnset=possibleOnset;
        }
    }

    int nextPollMs(){return nextPoll;}

    // Count actual trailing audio once, even though consecutive decoded windows overlap.
    // Decode errors cannot stop a sentence. A possible new syllable earns one recheck.
    boolean sample(Window w) {
        nextPoll=POLL_MS;
        if(w==null)return false;
        silentWindows=0;
        if(w.speech)heardSpeech=true;
        if(!heardSpeech)return false;
        if(w.quietMs<endMs){
            onsetGrace=false;
            nextPoll=Math.max(90,Math.min(POLL_MS,endMs-w.quietMs));
            return false;
        }
        if(w.possibleOnset && !onsetGrace) {
            onsetGrace=true;
            nextPoll=150;
            return false;
        }
        return true;
    }

    // Trim only contiguous near-silence on the upload copy. Keep the initial
    // syllable, all pauses and 360 ms after the last detectable sound on any channel.
    static byte[] trimQuietTail(byte[] pcm,int rate,int channels) {
        int stride=channels*2;
        if(rate<8000 || channels<1 || channels>2 || pcm.length%stride!=0)return pcm;
        int end=pcm.length;
        while(end>0){
            int v=(short)((pcm[end-2]&255)|(pcm[end-1]<<8));
            if(Math.abs(v)>90)break;
            end-=2;
        }
        if(end==0)return pcm;
        int keep=((end+stride-1)/stride+rate*360/1000)*stride;
        return pcm.length-keep>=stride*rate/5?java.util.Arrays.copyOf(pcm,keep):pcm;
    }

    boolean hasHeardSpeech() { return heardSpeech; }

    // True only for an unanswered follow-up, never for an initial question or an active utterance.
    boolean shouldExpire(boolean followUp, long elapsedMs) {
        return followUp && !heardSpeech && elapsedMs >= FOLLOW_UP_MS;
    }

    /**
     * Look for several adjacent voiced frames, not two loud 450 ms windows.
     * Analyze 32 ms frames every 10 ms. A short run is enough for a one-syllable reply.
     * Limit analysis to a recent tail during capture, or pass zero to check the whole utterance.
     */
    static boolean containsSpeech(byte[] pcm,int rate,int channels,int tailMs) {
        Window w=analyze(pcm,rate,channels,tailMs);
        return w!=null && w.speech;
    }

    static Window analyze(byte[] pcm, int rate, int channels, int tailMs) {
        return analyze(pcm,rate,channels,tailMs,0);
    }

    // Offset is relative to this question, not to the current rolling window.
    static Window analyze(byte[] pcm, int rate, int channels, int tailMs, int offsetMs) {
        return analyze(pcm,rate,channels,tailMs,offsetMs,false);
    }

    static Window analyze(byte[] pcm,int rate,int channels,int tailMs,int offsetMs,boolean filterHum) {
        if (pcm == null || rate < 8000 || rate > 96000 || channels < 1 || channels > 2 ||
                pcm.length % (2 * channels) != 0) return null;
        int stride = 2 * channels;
        int count = pcm.length / stride;
        int start = tailMs <= 0 ? 0 : Math.max(0, count - rate * tailMs / 1000);
        if (count - start < rate * 60 / 1000) return null;
        // Bin-average to 8 kHz. Remove slowly varying offset and sub-bass rumble.
        int samples = (int)((long)(count - start) * 8000 / rate);
        double[] x = new double[samples];
        // 120 Hz, 2nd-order Butterworth high-pass for pitch decisions only. Keep the microphone PCM unchanged.
        double x1=0,x2=0,y1=0,y2=0;
        int at = start;
        for (int i=0; i<samples; i++) {
            int end = start + (int)((long)(i+1)*rate / 8000);
            int sum = 0, n = (end - at) * channels;
            while (at < end) {
                int p = at++ * stride;
                for (int c=0; c<channels; c++,p+=2)
                    sum += (short)((pcm[p]&255) | (pcm[p+1]<<8));
            }
            double value = (double)sum / n;
            double filtered=0.9355267070*(value-2*x1+x2)+1.8668922797*y1-0.8752145483*y2;
            x2=x1;x1=value;y2=y1;y1=filtered;
            x[i]=filtered;
        }
        // A fan or motor can pass the short pitch test on every poll. Exclude
        // only a repeating tail from endpoint decisions, keeping the
        // complete unmodified recording for recognition and translation.
        int stableStart=filterHum ? backgroundTail(x) : samples;
        int cueEnd=(CUE_MS-offsetMs)*8-(int)((long)start*8000/rate);
        int mask=0;
        boolean onset=false;
        Spectrum shape=new Spectrum();
        // Walk backwards to find the last confirmed speech, keeping the same 4-of-6
        // decision as the original forward scan. One 8 kHz hop is 10 ms.
        int last=(samples-256)/80*80;
        for(int i=Math.min(last,stableStart-80);i>=0;i-=80){
            mask=((mask<<1)|(voiced(x,i,shape,i<cueEnd)?1:0))&63;
            if(i>=last-4*80 && Integer.bitCount(mask)>=2)onset=true;
            if(Integer.bitCount(mask)>=4){
                int newest=i+(31-Integer.numberOfLeadingZeros(mask))*80;
                int end=newest+256;
                if(samples-end>=500*8)end=protectConsonants(x,end);
                return new Window(true,(samples-end)/8,onset,stableStart<samples);
            }
        }
        return new Window(false,samples/8,onset,stableStart<samples);
    }

    // A motor plus crowd hiss can still pass the pitch test. Look for the
    // same repeating pattern below the hiss on a separate low-pass copy.
    // Require stable full-band energy too, so a new syllable wins immediately.
    private static int backgroundTail(double[] x){
        int n=x.length;
        int exact=steadyTailStart(x,.09);
        if(exact<n || n<4000)return exact;
        double[] bass=new double[n];
        double sum=0;
        for(int i=0;i<n;i++){
            sum+=x[i];
            if(i>=10)sum-=x[i-10];
            bass[i]=sum*.1;
        }
        int tail=steadyTailStart(bass,.23);
        if(tail>=n)return n;
        double ref=0;
        for(int i=n-640;i<n;i++)ref+=x[i]*x[i];
        for(int end=n;end>=tail+320;end-=320){
            double power=0;
            for(int j=end-320;j<end;j++)power+=x[j]*x[j];
            if(power*2>ref*1.65 || power*2<ref*.58)return n-end>=3200?end:n;
        }
        return tail;
    }

    // At 8 kHz, compare repeated waveforms 60–75 ms apart, well
    // beyond a single pitch period. Require one lag to fit every 40 ms
    // slice of a 400 ms tail. Any change of pitch or level (including
    // a quiet second phrase) stops the exclusion. Inspect recent audio first.
    private static int steadyTailStart(double[] x,double tolerance) {
        int n=x.length;
        if(n<3200)return n;
        int best=0;
        double min=Double.MAX_VALUE;
        for(int lag=480;lag<=600;lag++){
            double diff=0;
            for(int i=n-640;i<n;i+=2){
                double d=x[i]-x[i-lag];
                diff+=d*d;
            }
            if(diff<min){min=diff;best=lag;}
        }
        int start=n;
        while(start>best){
            int first=start-best<480?best:start-320;
            double power=0,error=0;
            for(int i=first;i<start;i++){
                double a=x[i],b=x[i-best],d=a-b;
                power+=a*a+b*b;
                error+=d*d;
            }
            if(power<2.0*(start-first)*55*55 || error>power*tolerance)break;
            start=first;
        }
        // A uniform window must not create an initial syllable from the
        // reference samples. Keep a margin when speech precedes the hum.
        if(start==best)return 0;
        return n-start>=3200 ? start : n;
    }

    // A final unvoiced sound (e.g. s or f) has energy but little pitch. Extend the
    // last syllable over sustained energy relative to the subsequent noise floor.
    // Ignore isolated transients and never keep extending into steady background.
    private static int protectConsonants(double[] pcm,int end){
        double floor=0;
        for(int i=end+340*8;i<end+500*8;i++)floor+=pcm[i]*pcm[i];
        double threshold=Math.max(55.0*55.0,3*floor/(160*8));
        int through=end,run=0;
        for(int i=end;i+80<=end+320*8;i+=80){
            double energy=0;
            for(int n=i;n<i+80;n++)energy+=pcm[n]*pcm[n];
            if(energy>=80*threshold){
                if(++run>=4)through=i+80;
            }else run=0;
        }
        return through;
    }

    private static boolean voiced(double[] x, int offset, Spectrum shape, boolean startup) {
        double total = 0, weakest = Double.MAX_VALUE, peak = 0;
        int crossings = 0;
        for (int block=0; block<4; block++) {
            double energy = 0;
            for (int j=0; j<64; j++) {
                int i = offset + 64*block + j;
                double v = x[i];
                energy += v*v;
                peak = Math.max(peak, v*v);
                if (i > offset && (v >= 0) != (x[i-1] >= 0)) ++crossings;
            }
            weakest = Math.min(weakest, energy);
            total += energy;
        }
        // Isolated clicks concentrate their energy into a few samples.
        if (total < 256*72*72 || weakest < total*.024 || peak > total*.17 ||
                crossings < 3 || crossings > 96) return false;
        // Normalized autocorrelation at plausible voice periods (roughly 75–420 Hz).
        double left = total, right = total;
        for (int lag=1; lag<=107; lag++) {
            double a = x[offset + 256-lag], b = x[offset + lag-1];
            left -= a*a;
            right -= b*b;
            if (lag < 19) continue;
            double product = 0;
            for (int j=lag; j<256; j++)
                product += x[offset+j]*x[offset+j-lag];
            if (product > 0 && product*product > .56*.56*left*right) return !shape.tonal(x,offset,startup);
        }
        return false;
    }

    // A periodic waveform can also be a single beep or low-frequency motor noise.
    // Check spectral concentration only after the cheaper energy and pitch tests.
    // Scratch arrays belong to this analysis, never to the retained recording.
    private static final class Spectrum {
        private static final int N=256;
        private static final double[] HANN=new double[N], COS=new double[N/2], SIN=new double[N/2];
        static {
            for(int i=0;i<N;i++)HANN[i]=.5-.5*Math.cos(2*Math.PI*i/N);
            for(int k=0;k<N/2;k++){
                COS[k]=Math.cos(2*Math.PI*k/N);SIN[k]=-Math.sin(2*Math.PI*k/N);
            }
        }
        private final double[] re=new double[N], im=new double[N];
        boolean tonal(double[] x,int at,boolean startup){
            for(int k=0;k<N;k++){
                int j=Integer.reverse(k)>>>24;
                re[j]=x[at+k]*HANN[k];im[j]=0;
            }
            for(int len=2;len<=N;len*=2){
                int half=len/2;
                for(int base=0;base<N;base+=len){
                    for(int j=0;j<half;j++){
                        int a=base+j,b=a+half,k=j*(N/len);
                        double r=re[b]*COS[k]-im[b]*SIN[k];
                        double i=re[b]*SIN[k]+im[b]*COS[k];
                        re[b]=re[a]-r;im[b]=im[a]-i;re[a]+=r;im[a]+=i;
                    }
                }
            }
            double total=0,low=0,peak=0,last=0,prev=0,voiceBand=0;
            int center=0;
            for(int k=1;k<=N/2;k++){
                double band=re[k]*re[k]+im[k]*im[k];
                total+=band;
                if(k<=5)low+=band;
                if(k<=10)voiceBand+=band;
                if(startup)re[k]=band;
                if(prev+last+band>peak){peak=prev+last+band;center=k-1;}
                prev=last;last=band;
            }
            // 31.25 Hz bins. Keep low voices with harmonics above the rumble band.
            if(low>=.95*total || peak>=.97*total)return true;
            // A speaker can add a harmonic to a short chime. Reject only
            // two narrow peaks with almost no lower voice energy, at startup.
            if(!startup || center<12 || voiceBand>.015*total || peak<.5*total)return false;
            double second=0;
            for(int k=12;k<N/2;k++) {
                if(Math.abs(k-center)>=3)
                    second=Math.max(second,re[k-1]+re[k]+re[k+1]);
            }
            return peak+second>=.97*total;
        }
    }
}

