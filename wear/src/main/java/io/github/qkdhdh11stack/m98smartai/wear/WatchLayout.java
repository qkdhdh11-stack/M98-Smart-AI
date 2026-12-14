package io.github.qkdhdh11stack.m98smartai.wear;

import java.util.Locale;
import io.github.qkdhdh11stack.m98smartai.WatchLanguages;

/** Diameter-relative bands leave room for the round edge and a full-size touch target. */
final class WatchLayout {
    static final int LANGUAGE=0, TEXT=1, PLAY=2;
    static final class Box {
        final int width,height,top;
        Box(int d,double w,double start,double end) {
            width=(int)Math.round(w*d);
            top=(int)Math.round(start*d);
            height=(int)Math.round(end*d)-top;
        }
    }

    static Box band(int d,int section) {
        if(section==LANGUAGE) return new Box(d,.46,.081,.203);
        if(section==TEXT) return new Box(d,.766,.219,.634);
        if(section==PLAY) return new Box(d,.538,.655,.897);
        throw new IllegalArgumentException();
    }

    static Locale locale(String code) {
        return WatchLanguages.locale(code);
    }
    static String label(String code) {
        String label=WatchLanguages.label(code);
        return label==null?"워치 전송":label;
    }
    private WatchLayout() {}
}
