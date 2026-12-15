package io.github.qkdhdh11stack.m98smartai;

/** Only the current edit may update the text. A result never requests speech. */
final class TypedTranslation {
    static final long DELAY_MS = 450L;
    enum Action { MIC, WAIT, PLAY, STOP, RETRY }
    private volatile long revision;
    private String source="", translated="";
    private boolean failed, speaking, local;
    static String travelPhrase(String text,String from,String to) {
        if ("ko".equals(from) && "ja".equals(to) && text.replaceAll("[\\s?？.!]+","")
                .matches("화장실(이|은)?어디(야|예요|에요|인가요|에있어|에있나요|에있어요)"))
            return "トイレはどこですか？";
        return null;
    }
    void edit(String value) {
        ++revision;
        source=value.trim();
        translated="";
        speaking=failed=local=false;
    }
    String source(){return source;}
    String result(){return translated;}
    boolean local(){return local;}
    long ticket(){return revision;}
    boolean current(long ticket){return ticket==revision;}
    void invalidate(){++revision; speaking=false;}
    boolean complete(long ticket,String output,boolean offline) {
        if(!current(ticket)||action()!=Action.WAIT)return false;
        translated=output==null?"":output.trim();
        local=offline;
        failed=translated.isEmpty();
        return true;
    }
    Action action() {
        if(source.isEmpty())return Action.MIC;
        if(failed)return Action.RETRY;
        if(translated.isEmpty())return Action.WAIT;
        return speaking?Action.STOP:Action.PLAY;
    }
    boolean play() {
        if(action()!=Action.PLAY)return false;
        speaking=true;
        return true;
    }
    void stop(){speaking=false;}
}
