package io.github.qkdhdh11stack.m98smartai;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/** Keep speech order during startup. Only drop expired audio on prolonged outages. */
final class AudioFlow {
    private final ArrayDeque<byte[]> preRoll=new ArrayDeque<>();
    private final HissFilter.Live hiss=new HissFilter.Live();
    private float gain=1,voiceEnvelope;
    private float previous,filtered;
    // Continuous 75 Hz high-pass. Keep every sample and avoid pumping ambient
    // rumble up to the level of a weak syllable.
    private void filter(byte[] block){
        for(int i=0;i<block.length;i+=2){
            int x=(short)((block[i]&255)|(block[i+1]<<8));
            filtered=0.9855f*(x-previous)+0.971f*filtered;
            previous=x;
            int y=Math.max(-32768,Math.min(32767,Math.round(filtered)));
            block[i]=(byte)y;block[i+1]=(byte)(y>>8);
        }
    }
    int peak;
    private final int[] peaks=new int[20];
    private final int[] leveled=new int[20];
    volatile int sentPeak;
    private int head,hang;
    private final byte[] probe=new byte[16000];
    private int used;
    volatile int recentPeak;
    volatile float applied=1;
    // Playback backlog in 24 kHz mono PCM16 bytes, with hysteresis.
    static float pace(long bytes,float old){
        if(bytes>=72000 || old>=1.15f && bytes>=48000)return 1.15f;
        if(bytes>=33600 || old>1f && bytes>=14400)return 1.08f;
        return 1f;
    }
    private boolean recentVoice;
    private boolean speech(byte[] raw,int max){
        recentVoice=false;
        if(raw.length!=3200)return false;
        if(used==probe.length){
            System.arraycopy(probe,3200,probe,0,used-3200);used-=3200;
        }
        int scale=Math.min(96,Math.max(1,15000/Math.max(1,max)));
        for(int i=0;i<raw.length;i+=2){
            int x=(short)((raw[i]&255)|(raw[i+1]<<8))*scale;
            probe[used++]=(byte)x;probe[used++]=(byte)(x>>8);
        }
        if(max<12 || max>6000){hang=0;return false;}
        byte[] samples=used==probe.length?probe:java.util.Arrays.copyOf(probe,used);
        VoiceEndpointDetector.Window window=VoiceEndpointDetector.analyze(samples,16000,1,500,1000,true);
        recentVoice=window!=null&&!window.steadyTail&&(window.possibleOnset||window.speech&&window.quietMs<35);
        if(window!=null&&!window.steadyTail&&(window.possibleOnset||window.speech&&window.quietMs<150))hang=4;
        else if(hang>0)hang--;
        return hang>0;
    }
    // Inspect the current 100 ms before sending it. A rising syllable may
    // precede the pitch detector. Reject single clicks and stationary hiss.
    private static boolean onset(byte[] block,int peak){
        if(block.length!=3200||peak<12||peak>2200)return false;
        long min=Long.MAX_VALUE,max=0,total=0;
        for(int i=0;i<3200;i+=320){
            long energy=0;
            for(int j=i;j<i+320;j+=2){
                int x=(short)((block[j]&255)|(block[j+1]<<8));
                energy+=x*x;
            }
            min=Math.min(min,energy);max=Math.max(max,energy);total+=energy;
        }
        return max>=160L*4*4&&max>min*4&&total>max*1.35&&total>25L*peak*peak;
    }
    // Compare the current block with the quieter part of recent input *before*
    // gain and noise reduction. Require energy in several 10 ms slices so a
    // single click cannot turn on the boost. No audio is queued for this test.
    private final double[] levels=new double[20],ordered=new double[20];
    private int filled,index;
    // A quiet gap shorter than half a second can separate a loud wearer
    // and a faint reply. Keep the quieter 10 ms slices across that transition.
    private final double[] lowSlices=new double[6];
    private int lowSlot,lowCount;
    private boolean nearBed;
    private double bedRms;
    boolean speechEnergy;
    private float firstGain(byte[] raw,int max,boolean voiced,boolean start){
        speechEnergy=false;nearBed=false;bedRms=0;
        if(raw.length!=3200)return 1;
        double total=0,top=0,second=0,third=0;
        double low=Double.MAX_VALUE,low2=Double.MAX_VALUE;
        for(int i=0;i<3200;i+=320){
            long sum=0;
            for(int j=i;j<i+320;j+=2){
                int x=(short)((raw[j]&255)|(raw[j+1]<<8));
                sum+=x*x;
            }
            double v=sum/160.0;
            total+=v;
            if(v<low){low2=low;low=v;}else low2=Math.min(low2,v);
            if(v>top){third=second;second=top;top=v;}
            else if(v>second){third=second;second=v;}
            else third=Math.max(third,v);
        }
        double mean=total/10;
        System.arraycopy(levels,0,ordered,0,filled);
        java.util.Arrays.sort(ordered,0,filled);
        double floor=filled<3?mean:Math.max(1,ordered[filled/5]);
        // Short quiet gaps should be able to lower a stale noise estimate,
        // but never base the gain on a single dip or on digital zeros.
        lowSlices[lowSlot]=low2;
        lowSlot=(lowSlot+1)%lowSlices.length;
        lowCount=Math.min(lowCount+1,lowSlices.length);
        double quiet=Double.MAX_VALUE;
        for(int i=0;i<lowCount;i++)if(lowSlices[i]>=9)quiet=Math.min(quiet,lowSlices[i]);
        if(filled>=1)floor=Math.min(floor,1.35*quiet);
        // A new noise bed after digital silence must not get the maximum
        // gain. Disregard stale estimates when steady broadband sound returns.
        boolean steady=!recentVoice&&low2>.58*mean&&second<mean*1.55&&top<mean*1.92&&(double)max*max>mean*11;
        if(steady&&mean>floor*1.8&&mean>9)floor=mean;
        if(floor<4&&quiet<Double.MAX_VALUE)floor=Math.min(mean,1.35*quiet);
        bedRms=Math.sqrt(floor);
        levels[index]=mean;index=(index+1)%levels.length;
        filled=Math.min(filled+1,levels.length);
        boolean rising=filled>=4&&third>=9&&total*160>25.0*max*max
                &&(third>floor*2.15||second>floor*3.4&&third>floor*1.45);
        boolean distinct=mean>floor*1.45||second>floor*2;
        speechEnergy=max>=12&&(rising||start||voiced&&(filled<=3||distinct)||max>2200&&distinct);
        // A detector can stay voiced briefly after speech. Do not turn
        // those steady frames of background into loud bursts of hiss.
        nearBed=filled>=4&&!recentVoice&&!speechEnergy&&mean<floor*1.55&&top<mean*1.8;
        if(!speechEnergy||max>2200||!distinct&&filled>3||total*160<=25.0*max*max)return 1;
        // Keep weak syllables audible throughout a reply. Bound gain by both
        // the local room level and actual peak, even on a fast speaker change.
        double noiseLimit=filled<=3?26:Math.min(48,520/Math.max(1,bedRms));
        return (float)Math.max(1,Math.min(noiseLimit,9300.0/max));
    }
    void hold(byte[] block){
        if(preRoll.size()==20)preRoll.removeFirst();
        preRoll.addLast(block);
    }
    void clear(){preRoll.clear();}
    boolean send(byte[] block,Predicate<byte[]> sender){
        hold(block);
        while(!preRoll.isEmpty()){
            if(!sender.test(preRoll.getFirst()))return false;
            preRoll.removeFirst();
        }
        return true;
    }
    void level(byte[] block){
        if(block.length==3200)filter(block);
        int max=0;
        for(int i=0;i<block.length;i+=2)
            max=Math.max(max,Math.abs((int)(short)((block[i]&255)|(block[i+1]<<8))));
        peak=max;
        int slot=head;head=(head+1)%peaks.length;peaks[slot]=max;
        int recent=0;for(int v:peaks)recent=Math.max(recent,v);recentPeak=recent;
        boolean voiced=speech(block,max);
        boolean start=!voiced&&onset(block,max);
        // Estimate the level and onset on unattenuated PCM. Do not let automatic
        // gain compensate for the noise we removed. Preserve the peak limiter.
        float first=firstGain(block,max,voiced,start);
        hiss.process(block,speechEnergy||start||voiced&&!nearBed);
        int ceiling=max;
        for(int i=0;i<block.length;i+=2)
            ceiling=Math.max(ceiling,Math.abs((int)(short)((block[i]&255)|(block[i+1]<<8))));
        float limit=23500f/Math.max(1,ceiling);
        // Keep the last vowel from pulling room noise up during the next pause.
        voiceEnvelope=Math.max(max,voiceEnvelope*.68f);
        float target=voiced?Math.min(24f,Math.max(2f,8000f/voiceEnvelope)):
            start?Math.min(12f,Math.max(2f,5000f/voiceEnvelope)):(max<90?1f:Math.min(3f,1f+max/450f));
        // Let the quieter sound immediately after a voiced block decay
        // over a few slices. A weak consonant in room noise can look steady.
        if(nearBed)target=1f;
        else if(peak<2200&&bedRms>0)target=Math.min(target,(float)Math.max(2,(recentVoice?1600:1100)/bedRms));
        if(recentVoice&&peak<2200&&bedRms>0){
            // Preserve pitched speech against strong hiss without lifting
            // every noisy frame. Still cap the amplified noise estimate.
            float roomCap=(float)Math.min(28,1950/bedRms);
            target=Math.max(target,Math.min(roomCap,9600f/Math.max(1,voiceEnvelope)));
        }
        float before=Math.min(gain,Math.max(1f,limit));
        target=Math.max(1f,Math.min(Math.max(first,target),limit));
        float attack=first>1?.95f:(voiced||start?.85f:.32f);
        float release=nearBed?(voiced?.30f:.88f):(voiced&&speechEnergy?.42f:.78f);
        gain=max<12?1f:before+(target<before?release:attack)*(target-before);
        applied=gain;
        int out=0;
        for(int i=0;i<block.length;i+=2){
            int x=(short)((block[i]&255)|(block[i+1]<<8));
            int y=Math.min(32767,Math.max(-32768,Math.round(x*(before+(gain-before)*Math.min(1f,(i+2f)/Math.min(nearBed?640:320,block.length))))));
            out=Math.max(out,Math.abs(y));
            block[i]=(byte)y;block[i+1]=(byte)(y>>8);
        }
        leveled[slot]=out;int high=0;for(int value:leveled)high=Math.max(value,high);sentPeak=high;
    }
}
