package io.github.qkdhdh11stack.m98smartai;

import java.util.Set;

final class TravelPolicy {
    static final String[] TRIP={"ja","en","zh","vi","th","fil","id","es","fr","de","it","pt"};
    static String language(String code){ return "fil".equals(code)?"tl":"nb".equals(code)?"no":code; }
    static boolean ready(Set<String> models,String code) {
        return "en".equals(code) || models.contains(language(code));
    }
    static boolean pair(Set<String> models,String from,String to) {
        return ready(models,from) && ready(models,to);
    }
    enum Change { KEEP, RESTART_MIC, WAIT_FOR_RESULT, RETRY_TEXT }
    /** Retain a local turn through reconnection. Never run two recorders together. */
    static Change connectionChange(boolean online,boolean localTurn,boolean translating,
                                   boolean onlineMic,boolean heardSpeech) {
        if(online || localTurn)return Change.KEEP;
        if(translating)return Change.RETRY_TEXT;
        if(!onlineMic)return Change.KEEP;
        return heardSpeech?Change.WAIT_FOR_RESULT:Change.RESTART_MIC;
    }
    static String missing(Set<String> models,String from,String to) {
        if(models==null||from.equals(to))return null;
        if(!ready(models,from))return from;
        if(!ready(models,to))return to;
        return null;
    }
    static String clean(String raw){
        String t=DialogueTranscript.clean(raw);
        if(t.matches("(?i)^[\\[\\(【<][^\\]\\)】>]{1,45}[\\]\\)】>]$"))return "";
        if(t.replaceAll("[\\s.,!。]","").matches("(?:시청해주셔서감사합니다|자막제공.*|Amaraorg|Thankyouforwatching|Thanksforwatching)"))return "";
        return t;
    }
    static boolean listen(String s){
        return PocketControls.compact(s).matches("(?:오프라인)?(?:상대방|상대방말|외국어|대화)?통역(?:시작|시작해|시작해줘|해줘)");
    }
    static float[] mono(byte[] pcm,int hz,int ch) {
        if(pcm==null||hz<8000||hz>96000||ch<1||ch>2||pcm.length%(2*ch)!=0)return null;
        int n=pcm.length/(2*ch);
        if(n<hz/10||n>hz*26)return null;
        int count=(int)(n*16000L/hz);
        float[] out=new float[Math.max(19200,count+4000)];
        float peak=0;
        for(int i=0;i<count;i++){
            int a=(int)(i*(long)hz/16000);
            int b=Math.min(n,Math.max(a+1,(int)((i+1L)*hz/16000)));
            int sum=0;
            for(int j=a*ch;j<b*ch;j++)sum+=(short)((pcm[2*j]&255)|(pcm[2*j+1]<<8));
            float value=sum/(32768f*(b-a)*ch);
            peak=Math.max(peak,Math.abs(value));
            out[i]=value;
        }
        if(peak<.001f)return null;
        float gain=Math.max(1f,Math.min(6f,.70f/peak));
        for(int i=0;i<count;i++)out[i]*=gain;
        return out;
    }
    private TravelPolicy(){}
}
