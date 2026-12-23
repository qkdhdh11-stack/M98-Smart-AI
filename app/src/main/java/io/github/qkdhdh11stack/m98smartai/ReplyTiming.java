package io.github.qkdhdh11stack.m98smartai;

import java.util.Locale;

/** Main-thread, one-session timing of answered dialogue. No text, audio or wall clock. */
final class ReplyTiming {
    private long capture, recognized, ready;
    private int quiet;
    private boolean pending, local;
    private String last="", recognition="";
    void recognition(String path){recognition=path;}

    void prepare(long end, int silence, long heard, long answer, boolean onPhone) {
        pending=end>=0 && silence>=0 && end<=heard && heard<=answer;
        if (!pending) return;
        capture=end;
        quiet=silence;
        recognized=heard;
        ready=answer;
        local=onPhone;
    }

    void cancel() { pending=false; recognition=""; }

    void started(long at) {
        if (!pending || at<ready) return;
        pending=false;
        last=String.format(Locale.ROOT,
                "말끝부터 재생 시작까지 약 %.2f초\n말끝 대기 %.2f초 · 음성 인식 %.2f초\n답변 준비 %.2f초 (%s) · 음성 준비 %.2f초",
                (at-capture+quiet)/1000.0, quiet/1000.0, (recognized-capture)/1000.0,
                (ready-recognized)/1000.0, local?"휴대폰":"온라인", (at-ready)/1000.0);
        if(!recognition.isEmpty())last+="\n음성 인식 방식 · "+recognition;
        recognition="";
    }

    static String translation(long end,int quiet,long translated,long started,boolean local){
        if(end<0 || quiet<0 || translated<end || started<translated)return "";
        return String.format(Locale.ROOT,
                "말끝부터 재생까지 약 %.2f초 · %s\n말끝 대기 %.2f초 · 인식과 통역 %.2f초 · 음성 준비 %.2f초",
                (started-end+quiet)/1000.0,local?"휴대폰":"온라인",quiet/1000.0,
                (translated-end)/1000.0,(started-translated)/1000.0);
    }
    String summary() { return last; }
}
