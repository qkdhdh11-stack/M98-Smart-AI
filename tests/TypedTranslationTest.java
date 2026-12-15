package io.github.qkdhdh11stack.m98smartai;
import static io.github.qkdhdh11stack.m98smartai.TypedTranslation.Action.*;
public final class TypedTranslationTest {
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        for(String q:new String[]{"화장실이 어디야?","화장실이 어디에 있나요?","화장실 어디예요"})
            check("トイレはどこですか？".equals(TypedTranslation.travelPhrase(q,"ko","ja")));
        check(TypedTranslation.travelPhrase("화장실이 어디야?", "ko","en")==null);
        check(TypedTranslation.travelPhrase("화장실이 어디야? 라고 물었어", "ko","ja")==null);
        TypedTranslation t=new TypedTranslation();
        check(t.action()==MIC && !t.play());
        t.edit("화장실"); long first=t.ticket();
        t.edit(" 화장실이 어디야? ");long next=t.ticket();
        check(t.source().equals("화장실이 어디야?") && !t.complete(first,"old",false));
        check(!t.play() && t.action()==WAIT);
        check(t.complete(next,"トイレはどこですか？",true) && t.action()==PLAY && t.local());
        check(!t.complete(next,"old",false) && t.play() && !t.play() && t.action()==STOP);
        t.stop();check(t.action()==PLAY && t.play());
        t.edit("물 한 병");check(t.action()==WAIT && t.result().isEmpty());
        long online=t.ticket();t.invalidate();
        check(!t.complete(online,"late",false));
        check(t.complete(t.ticket(),"",true) && t.action()==RETRY && !t.play());
        t.edit(t.source());check(t.complete(t.ticket(),"One bottle of water",false) && !t.local());
        check(t.action()==PLAY);
        t.edit("   ");check(t.action()==MIC && t.result().isEmpty());
        for(int i=0;i<1000;i++){
            t.edit("같은 문장");long old=t.ticket();t.edit("같은 문장");
            check(!t.complete(old,"wrong language",false));
            check(t.complete(t.ticket(),"correct",true) && t.action()==PLAY);
        }
        System.out.println("Inline translation: edit, offline, explicit playback, stop, retry, clear and 1000 stale result checks passed.");
    }
}
