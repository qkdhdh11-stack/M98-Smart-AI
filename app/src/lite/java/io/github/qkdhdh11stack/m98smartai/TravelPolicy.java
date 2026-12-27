package io.github.qkdhdh11stack.m98smartai;

final class TravelPolicy {
    static String language(String code){return "fil".equals(code)?"tl":code;}
    static String clean(String s){return DialogueTranscript.clean(s);}
    static float[] mono(byte[] b,int rate,int channels){
        if(rate!=16000||channels!=1||b.length<3200)return null;
        float[] out=new float[Math.max(19200,b.length/2+3200)];
        float max=0;
        for(int i=0;i<b.length/2;i++){
            out[i]=(short)((b[2*i]&255)|(b[2*i+1]<<8))/32768f;
            max=Math.max(max,Math.abs(out[i]));
        }
        if(max<.002)return null;
        float gain=Math.min(5f,.8f/max);
        for(int i=0;i<out.length;i++)out[i]*=gain;
        return out;
    }
}
