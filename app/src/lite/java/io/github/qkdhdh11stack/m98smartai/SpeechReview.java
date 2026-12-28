package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;

/** The last ten seconds of this session's 16 kHz feed, only in RAM.
 * Never gate the live feed. Use a local second pass only for conflicting or unusually short captions. */
final class SpeechReview {
    private static final int BLOCK=3200, CAP=100;
    private final byte[] ring=new byte[CAP*BLOCK];
    private int count,quiet=10,start,last=-1,span;
    private int first,active;
    private boolean closed;
    synchronized void add(byte[] pcm){
        if(closed||pcm.length!=BLOCK)return;
        long power=0;
        for(int i=0;i<BLOCK;i+=2){
            int s=(short)((pcm[i]&255)|(pcm[i+1]<<8));power+=s*s;
        }
        add(pcm,power>1600L*18*18);
    }
    synchronized void add(byte[] pcm,boolean signal){
        if(closed||pcm.length!=BLOCK)return;
        System.arraycopy(pcm,0,ring,(count%CAP)*BLOCK,BLOCK);
        // Allow short dips below the noise floor within a phrase. Use 900 ms
        // only to prevent coalescing distinct speakers/requests.
        if(signal){
            if(quiet>=9){
                start=Math.max(last+1,count-5);span++;
                first=count;active=0;
            }
            active++;
            last=count;quiet=0;
        }else if(quiet<100)quiet++;
        count++;
    }
    synchronized int group(){return span;}
    synchronized byte[] clip(int group){
        if(closed||group==0||group!=span||quiet>35)return null;
        int end=Math.min(count,last+4);
        int from=Math.max(start,count-CAP);
        if(end-from<8||end-from>95)return null;
        byte[] result=new byte[(end-from)*BLOCK];
        for(int i=from;i<end;i++)
            System.arraycopy(ring,(i%CAP)*BLOCK,result,(i-from)*BLOCK,BLOCK);
        return result;
    }
    // Short, unambiguous Korean tails only. Duration excludes both padding
    // and trailing silence. Do not infer missing words from earlier captions.
    synchronized byte[] prefixClip(int group,String text){
        int syllables=letters(text).length();
        if(syllables<4||syllables>12||!text.matches("[가-힣 ]+[.!?。！？]?"))return null;
        int blocks=last-first+1;
        if(blocks<Math.max(13,syllables*2+3)||blocks>55||active<syllables+3)return null;
        return clip(group);
    }
    static boolean hasPrefix(String local,String live){
        if(local==null||!local.trim().matches("[가-힣 ]+[.!?。！？]?"))return false;
        String all=letters(local),tail=letters(live);
        int extra=all.length()-tail.length();
        return tail.length()>=4&&extra>=2&&extra<=12&&all.endsWith(tail);
    }
    synchronized void reset(){
        Arrays.fill(ring,(byte)0);count=start=first=active=0;quiet=10;last=-1;span++;
    }
    synchronized void close(){closed=true;reset();}
    static String letters(String s){return s.replaceAll("[^가-힣0-9]","");}
    static boolean overlaps(String full,String tail){
        String a=letters(full),b=letters(tail);
        return b.length()>=5&&a.length()>=b.length()+2&&a.endsWith(b);
    }
    // A forced Korean decode is not evidence of language. Use auto-detection
    // and corroborate a substantial part of the original Korean input.
    static boolean agrees(String heard,String tail){
        String a=letters(heard),b=letters(tail);
        if(!Transcript.korean(heard)||b.length()<4||a.length()<b.length()+2||
                a.length()>b.length()+32||a.length()>100)return false;
        int[] matches=new int[b.length()+1];
        for(int i=0;i<a.length();i++){
            int prior=0;
            for(int j=1;j<=b.length();j++){
                int old=matches[j];
                matches[j]=a.charAt(i)==b.charAt(j-1)?prior+1:Math.max(old,matches[j-1]);
                prior=old;
            }
        }
        return matches[b.length()]*5>=b.length()*4;
    }
}
