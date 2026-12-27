package io.github.qkdhdh11stack.m98smartai;

/** Independent physical controls. Invalidating a session invalidates all its callbacks. */
final class Controls {
    long rearAt=-1000,frontAt=-1000;
    volatile int session,photo;
    volatile boolean on;
    boolean waiting;
    boolean rear(long time){
        if(time-rearAt<400)return false;
        rearAt=time;session++;on=!on;return true;
    }
    boolean front(long time){
        if(time-frontAt<450)return false;
        frontAt=time;photo++;waiting=true;return true;
    }
    boolean accept(int token){return on && session==token;}
    boolean takePreview(int id){
        if(photo!=id||!waiting)return false;
        waiting=false;return true;
    }
    void reset(){session++;photo++;on=false;waiting=false;}
    static boolean foreign(String lang,String text){
        return lang!=null && lang.matches("[a-z]{2,3}") && !lang.equals("ko") &&
          !"und".equals(lang) && text!=null && !DialogueTranscript.clean(text).isEmpty()
          && !text.matches("(?s).*[가-힣].*");
    }
}
