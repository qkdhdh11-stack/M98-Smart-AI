package io.github.qkdhdh11stack.m98smartai;

/** One physical press permits at most one additional capture. Main thread only. */
final class PreviewWindow {
    static final long WAIT_MS=1100;
    final M98PhotoFrames frames=new M98PhotoFrames();
    int id=-1,packets;
    long started;
    boolean attempted,queued,ack,done,waiting;
    void open(int token,long time){
        id=token;started=time;packets=0;
        attempted=queued=ack=done=false;waiting=true;frames.reset();
    }
    boolean claim(int token,long time){
        if(token!=id||!waiting||attempted||packets!=0||time-started<WAIT_MS||time-started>2000)return false;
        attempted=true;return true;
    }
    byte[] packet(byte[] p){
        if(!waiting||p==null||p.length==0)return null;
        packets++;
        byte[] result=frames.receive(p);
        if(result!=null)waiting=false;
        return result;
    }
    void close(){waiting=false;frames.reset();}
    String summary(){
        String action=!attempted?"앞버튼":queued?"추가 촬영 요청":"추가 촬영 전송 실패";
        return action+" · 조각 "+packets+"개\n셔터 응답 "+(ack?"있음":"없음")+" · 촬영 완료 신호 "+(done?"있음":"없음");
    }
    String failure(){
        String s=packets==0?"미리보기 데이터 없음":frames.status();
        if("촬영 대기".equals(s))s="사진 시작 신호 없음";
        if("사진 수신 중".equals(s))s="사진 일부만 수신";
        return s+"\n"+summary();
    }
}
