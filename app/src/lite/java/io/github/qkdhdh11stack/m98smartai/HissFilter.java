package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;
import java.util.concurrent.CancellationException;

/** Stationary noise suppression for the local A/B check and live interpreter. */
final class HissFilter {
    private HissFilter() {}

    static byte[] reduce(byte[] pcm,int rate,int channels) {
        if(rate<8000||rate>48000||channels<1||channels>2||pcm.length%(2*channels)!=0)
            throw new IllegalArgumentException();
        int frames=pcm.length/(2*channels);
        if(frames<rate)return pcm.clone();
        int n=256;
        while(n*50<rate)n*=2;
        int hop=n/2;
        double[] window=new double[n];
        for(int i=0;i<n;i++)window[i]=Math.sin(Math.PI*(i+.5)/n);
        byte[] output=new byte[pcm.length];
        for(int c=0;c<channels;c++){
            double[] x=new double[frames], y=new double[frames];
            for(int i=0;i<frames;i++){
                int j=2*(i*channels+c);
                x[i]=(short)((pcm[j]&255)|(pcm[j+1]<<8));
            }
            double[] re=new double[n], im=new double[n], power=new double[hop+1];
            double[] noise=new double[hop+1], history=new double[hop+1], gain=new double[hop+1];
            // Skip start-up transients and leave a margin before the speech prompt.
            double[][] profile=new double[hop+1][rate/hop+1];
            int count=0;
            for(int p=rate/10;p+n<=rate*85/100;p+=hop){
                analyze(x,p,window,re,im,power);
                for(int k=0;k<=hop;k++)profile[k][count]=power[k];
                count++;
            }
            for(int k=0;k<=hop;k++){
                Arrays.sort(profile[k],0,count);
                noise[k]=profile[k][count/2]/Math.log(2);
            }
            // Sine analysis/synthesis windows overlap to unity, including clip edges.
            for(int p=-hop;p<frames;p+=hop){
                analyze(x,p,window,re,im,power);
                for(int k=0;k<=hop;k++){
                    double signal=0,floor=0;
                    for(int j=Math.max(0,k-2);j<=Math.min(hop,k+2);j++){
                        signal+=power[j];floor+=noise[j];
                    }
                    // Never gate quiet consonants to zero. Open quickly on speech.
                    double target=floor<1e-8?1:1-.8*Math.min(1,1.18*floor/Math.max(signal,1e-10));
                    if(p<0)history[k]=target;
                    else history[k]+=(target-history[k])*(target>history[k]?.95:.45);
                }
                for(int k=0;k<=hop;k++)
                    gain[k]=(history[Math.max(0,k-1)]+2*history[k]+history[Math.min(hop,k+1)])*.25;
                for(int i=0;i<n;i++){
                    double g=gain[Math.min(i,n-i)];
                    re[i]*=g;im[i]*=g;
                }
                fft(re,im,true);
                for(int i=Math.max(0,-p);i<n&&p+i<frames;i++)y[p+i]+=re[i]*window[i]/n;
            }
            for(int i=0;i<frames;i++){
                int j=2*(i*channels+c);
                int v=(int)Math.max(-32768,Math.min(32767,Math.round(y[i])));
                output[j]=(byte)v;output[j+1]=(byte)(v>>8);
            }
            Arrays.fill(x,0);Arrays.fill(y,0);
        }
        return output;
    }

    private static void analyze(double[] x,int start,double[] w,double[] re,double[] im,double[] power){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
        Arrays.fill(im,0);
        for(int i=0;i<w.length;i++){
            int j=start+i;
            re[i]=j>=0&&j<x.length?x[j]*w[i]:0;
        }
        fft(re,im,false);
        for(int k=0;k<power.length;k++)power[k]=re[k]*re[k]+im[k]*im[k];
    }

    /** Per-interpreter, 16 kHz mono. Never wait for calibration or buffer a second block. */
    static final class Live {
        private static final int SIZE=1600,HOP=160,N=512,BINS=N/2+1;
        private final double[] x=new double[SIZE],y=new double[SIZE],window=new double[2*HOP];
        private final double[] re=new double[N],im=new double[N],power=new double[BINS];
        private final double[] noise=new double[BINS],sum=new double[BINS],gain=new double[BINS];
        private double energy,noiseEnergy;
        private int stable;
        private boolean ready;

        Live(){
            for(int i=0;i<window.length;i++)window[i]=Math.sin(Math.PI*(i+.5)/window.length);
            Arrays.fill(gain,1);
        }

        void process(byte[] pcm,boolean speech){
            if(pcm.length!=2*SIZE)return;
            double low=Double.MAX_VALUE,high=0,total=0;
            for(int start=0;start<SIZE;start+=HOP){
                double e=0;
                for(int i=start;i<start+HOP;i++){
                    x[i]=(short)((pcm[2*i]&255)|(pcm[2*i+1]<<8));
                    e+=x[i]*x[i];
                }
                low=Math.min(low,e);high=Math.max(high,e);total+=e;
            }
            // A sudden drop in background level makes the old profile unsafe
            // for faint speech. Relearn it without holding back any audio.
            if(ready&&total<noiseEnergy*.20){
                ready=false;stable=0;
                Arrays.fill(gain,1);
            }
            // Require three stable blocks, excluding onsets, voiced sound and digital silence.
            boolean candidate=!speech&&low>=HOP&&high<low*3.5&&total<SIZE*700.0*700;
            if(!candidate||total>energy*2||total<energy*.5)stable=0;
            energy=total;
            if(!candidate&&!ready)return;
            Arrays.fill(sum,0);
            Arrays.fill(y,0);
            for(int start=-HOP;start<SIZE;start+=HOP){
                if(!ready&&(start<0||start+2*HOP>SIZE))continue;
                // Reflect only the block edges. No samples from the next packet are needed.
                for(int i=0;i<window.length;i++){
                    int j=start+i;
                    re[i]=window[i]*x[j<0?-1-j:j>=SIZE?2*SIZE-1-j:j];
                }
                Arrays.fill(re,window.length,N,0);
                Arrays.fill(im,0);
                fft(re,im,false);
                for(int k=0;k<BINS;k++){
                    power[k]=re[k]*re[k]+im[k]*im[k];
                    if(candidate&&start>=0&&start+window.length<=SIZE)sum[k]+=power[k];
                }
                if(!ready)continue;
                attenuate(speech);
                fft(re,im,true);
                for(int i=Math.max(0,-start);i<window.length&&start+i<SIZE;i++)
                    y[start+i]+=re[i]*window[i]/N;
            }
            if(ready){
                for(int i=0;i<SIZE;i++){
                    int v=(int)Math.max(-32768,Math.min(32767,Math.round(y[i])));
                    pcm[2*i]=(byte)v;pcm[2*i+1]=(byte)(v>>8);
                }
            }
            if(candidate)learn();
        }

        private void learn(){
            // Reject narrow pitched sounds, including a sustained vowel.
            double peak=0,all=0;
            for(double p:sum){all+=p;peak=Math.max(peak,p);}
            if(peak>=.1*all){stable=0;return;}
            stable=Math.min(3,stable+1);
            if(stable<3)return;
            for(int k=0;k<BINS;k++){
                double observed=sum[k]/(SIZE/HOP-1);
                if(!ready)noise[k]=observed;
                else noise[k]+=(observed-noise[k])*(observed<noise[k]?.35:.075);
            }
            noiseEnergy=ready?noiseEnergy+(energy-noiseEnergy)*(energy<noiseEnergy?.35:.075):energy;
            ready=true;
        }

        private void attenuate(boolean speech){
            // Reduce low-contrast hiss even while speaking. Retain bins
            // that stand out above the learned spectrum, including consonants.
            double depth=speech?.65:.82;
            for(int k=0;k<BINS;k++){
                double signal=0,floor=0;
                for(int j=Math.max(0,k-2);j<=Math.min(BINS-1,k+2);j++){
                    signal+=power[j];floor+=noise[j];
                }
                // Leave more of low-SNR consonants intact than in the manual A/B check.
                double ratio=signal/Math.max(floor,1e-10);
                double target=1-depth*Math.min(1,1.16/Math.max(ratio,1e-10));
                if(speech&&ratio>2)target=Math.max(target,1-.7/ratio);
                gain[k]+=(target-gain[k])*(target>gain[k]?.96:.45);
            }
            for(int i=0;i<N;i++){
                int k=Math.min(i,N-i);
                double g=(gain[Math.max(0,k-1)]+2*gain[k]+gain[Math.min(BINS-1,k+1)])*.25;
                re[i]*=g;im[i]*=g;
            }
        }
    }

    private static void fft(double[] re,double[] im,boolean inverse){
        int n=re.length;
        for(int i=1,j=0;i<n;i++){
            int bit=n>>1;
            while((j&bit)!=0){j^=bit;bit>>=1;}
            j^=bit;
            if(i<j){
                double t=re[i];re[i]=re[j];re[j]=t;
                t=im[i];im[i]=im[j];im[j]=t;
            }
        }
        for(int size=2;size<=n;size*=2){
            double angle=(inverse?2:-2)*Math.PI/size;
            double c=Math.cos(angle),s=Math.sin(angle);
            for(int start=0;start<n;start+=size){
                double a=1,b=0;
                for(int i=start;i<start+size/2;i++){
                    int j=i+size/2;
                    double r=a*re[j]-b*im[j],v=a*im[j]+b*re[j];
                    re[j]=re[i]-r;im[j]=im[i]-v;re[i]+=r;im[i]+=v;
                    double next=a*c-b*s;
                    b=b*c+a*s;a=next;
                }
            }
        }
    }
}
