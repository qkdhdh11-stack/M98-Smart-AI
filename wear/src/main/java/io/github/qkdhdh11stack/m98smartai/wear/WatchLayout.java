package io.github.qkdhdh11stack.m98smartai.wear;

import java.util.Locale;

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
        switch(code==null?"":code) {
            case "ja":return Locale.JAPAN;
            case "en":return Locale.US;
            case "zh":return Locale.SIMPLIFIED_CHINESE;
            case "vi":return Locale.forLanguageTag("vi-VN");
            case "th":return Locale.forLanguageTag("th-TH");
            default:return null;
        }
    }

    static String label(String code) {
        switch(code==null?"":code) {
            case "ja":return "일본어";
            case "en":return "영어";
            case "zh":return "중국어";
            case "vi":return "베트남어";
            case "th":return "태국어";
            default:return "워치 전송";
        }
    }
    private WatchLayout() {}
}
