package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;

/** The last ten seconds of this session's 16 kHz feed, only in RAM.
 * Never gate the live feed. Use a local second pass only for conflicting or unusually short captions. */
final class SpeechReview {
    private static final int BLOCK=3200, CAP=100;
    private final byte[] ring=new byte[CAP*BLOCK];
    private final byte[] rawRing=new byte[CAP*BLOCK];
    private int count,quiet=10,start,last=-1,span;
    private int first,active,rawStart;
    private boolean closed;
    synchronized void add(byte[] pcm){
        if(closed||pcm.length!=BLOCK)return;
        long power=0;
        for(int i=0;i<BLOCK;i+=2){
            int s=(short)((pcm[i]&255)|(pcm[i+1]<<8));power+=s*s;
        }
        add(pcm,power>1600L*18*18);
    }
    synchronized void add(byte[] pcm,boolean signal){add(pcm,signal,pcm);}
    synchronized void add(byte[] pcm,boolean signal,byte[] original){
        if(closed||pcm.length!=BLOCK)return;
        System.arraycopy(pcm,0,ring,(count%CAP)*BLOCK,BLOCK);
        System.arraycopy(original,0,rawRing,(count%CAP)*BLOCK,BLOCK);
        // Allow short dips below the noise floor within a phrase. Use 900 ms
        // only to prevent coalescing distinct speakers/requests.
        if(signal){
            if(quiet>=9){
                start=Math.max(last+1,count-5);rawStart=Math.max(last+1,count-8);span++;
                first=count;active=0;
            }
            active++;
            last=count;quiet=0;
        }else if(quiet<100)quiet++;
        count++;
    }
    synchronized int group(){return span;}
    synchronized byte[] clip(int group){
        return copy(group,ring,start);
    }
    private byte[] copy(int group,byte[] data,int begin){
        if(closed||group==0||group!=span||quiet>35)return null;
        int end=Math.min(count,last+4);
        int from=Math.max(begin,count-CAP);
        if(end-from<8||end-from>95)return null;
        byte[] result=new byte[(end-from)*BLOCK];
        for(int i=from;i<end;i++)
            System.arraycopy(data,(i%CAP)*BLOCK,result,(i-from)*BLOCK,BLOCK);
        return result;
    }
    // Use independent PCM, including up to 800 ms before the first detected
    // speech. Never borrow samples from the preceding speech group.
    synchronized byte[] prefixClip(int group,String text){
        int n=letters(text).length();
        if(n<4||n>24||!text.matches("[가-힣 ]+[.!?。！？]?"))return null;
        int blocks=last-first+1;
        if(blocks<Math.max(9,n)||blocks>60||active<Math.max(4,n/2))return null;
        return copy(group,rawRing,rawStart);
    }
    static boolean hasPrefix(String local,String live,boolean strong){
        return hasPrefix(local,live,strong,false);
    }
    static boolean hasPrefix(String local,String live,boolean strong,boolean high){
        if(local==null||!local.trim().matches("[가-힣 ]+[.!?。！？]?")
                ||!live.matches("[가-힣 ]+[.!?。！？]?"))return false;
        String a=letters(local),b=letters(live);
        if(b.length()<4||b.length()>24||a.equals(b))return false;
        int same=0;
        while(same<Math.min(a.length(),b.length())
                &&a.charAt(a.length()-1-same)==b.charAt(b.length()-1-same))same++;
        int add=a.length()-same,drop=b.length()-same;
        if(add<1||add>8)return false;
        String next=a.substring(0,add),old=b.substring(0,drop);
        // Do not introduce negation or overwrite explicit timing, quantities
        // or polarity. Two disagreeing decoders are not a vote for the new one.
        if(next.matches(".*(아니|못|말고|하지마|없|싫|안$).*"))return false;
        if(drop==0)return add>=2&&add<=Math.min(8,same+2);
        if(!strong||Math.abs(add-drop)>3)return false;
        if((old+" "+next).matches(".*(오늘|어제|내일|모레|오전|오후|새벽|저녁|지난|다음|안|못|없|아니|싫|취소|만원|시|분|명|개|월|년).*"))return false;
        if(same>=7&&drop<=4&&add<=6&&same*2>=Math.max(a.length(),b.length())
                &&boundary(local,add)&&boundary(live,drop))return true;
        // For a disagreement inside a word require stronger acoustic evidence,
        // two identical trailing words and a matching Korean onset and rhyme.
        return high&&same>=6&&drop<=6&&add<=8&&same*2+1>=Math.max(a.length(),b.length())
                &&similarWord(local,live);
    }
    private static boolean similarWord(String local,String live){
        String[] x=local.trim().replaceAll("[.!?。！？]$","").split(" +");
        String[] y=live.trim().replaceAll("[.!?。！？]$","").split(" +");
        int i=x.length-1,j=y.length-1;
        while(i>=0&&j>=0&&x[i].equals(y[j])){i--;j--;}
        if(i<0||j<0||x.length-i-1<2)return false;
        String a=x[i],b=y[j];
        int n=a.length();
        if(n<3||b.length()!=n||a.charAt(n-1)!=b.charAt(n-1))return false;
        // Compare Hangul initial and vowel, ignoring the final consonant.
        return (a.charAt(0)-'가')/28==(b.charAt(0)-'가')/28;
    }
    private static boolean boundary(String text,int n){
        String t=text.trim();
        for(int i=0;i<t.length();i++){
            if(t.charAt(i)==' ')continue;
            if(--n==0)return i+1<t.length()&&t.charAt(i+1)==' ';
        }
        return false;
    }
    synchronized void reset(){
        Arrays.fill(ring,(byte)0);Arrays.fill(rawRing,(byte)0);count=start=first=active=rawStart=0;quiet=10;last=-1;span++;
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
