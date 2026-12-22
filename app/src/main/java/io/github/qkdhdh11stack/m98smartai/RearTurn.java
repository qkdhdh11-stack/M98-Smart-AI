package io.github.qkdhdh11stack.m98smartai;

/** Only original, positively identified Korean speech may enter the command parser. */
final class RearTurn {
    final String source, translation;
    final boolean local;
    final String recognition;
    RearTurn via(String path){
        return new RearTurn(source,translation,local,path);
    }

    private RearTurn(String source,String translation,boolean local) {
        this(source,translation,local,local?"휴대폰":"온라인");
    }
    private RearTurn(String source,String translation,boolean local,String path){
        this.recognition=path;
        this.source=source;
        this.translation=translation;
        this.local=local;
    }

    boolean translated(){ return !translation.isEmpty(); }
    static RearTurn quiet(){return new RearTurn("","",false);}
    static RearTurn question(String source) {
        return new RearTurn(TravelPolicy.clean(source),"",false);
    }
    static boolean korean(String text) {
        return text!=null && text.matches("(?s).*[가-힣].*");
    }
    static RearTurn identified(String code,String original,String output,boolean local) {
        String text=TravelPolicy.clean(original);
        String ko=TravelPolicy.clean(output);
        if(text.isEmpty())return quiet();
        if(code!=null)code=code.trim().toLowerCase(java.util.Locale.ROOT).split("[-_]",2)[0];
        if("ko".equals(code)) {
            if(!korean(text) || (!ko.isEmpty() && !ko.equals(text)))return quiet();
            return new RearTurn(text,"",local);
        }
        if(code==null || !code.matches("[a-z]{2,3}") || "und".equals(code)
                || !korean(ko) || ko.equals(text))return quiet();
        return new RearTurn(text,ko,local);
    }
}
