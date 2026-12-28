package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;
import java.util.concurrent.CancellationException;

/** Offline comparison only. Learn stationary power from the requested quiet lead-in. */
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
