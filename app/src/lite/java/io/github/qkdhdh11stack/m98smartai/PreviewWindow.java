package io.github.qkdhdh11stack.m98smartai;

import java.util.Arrays;
import java.util.BitSet;

/** AA15 receive-only reassembly. Accept only fully covered, validated images. */
final class PreviewWindow {
    private final byte[] envelope=new byte[517];
    private final BitSet filled=new BitSet();
    private byte[] image;
    private int used,expected,bytes,errors;
    private boolean end;
    private long early=-1;
    int packets;
    boolean ack,done,waiting;
    void open(long now){
        boolean retain=early>=0 && now>=early && now-early<=350;
        if(!retain)close();
        early=-1;waiting=true;
    }
    void close(){
        image=null;filled.clear();used=expected=bytes=packets=errors=0;
        ack=done=end=waiting=false;early=-1;
    }
    // AA14 and AA15 are independent callbacks. Keep an early start briefly in RAM.
    void beforeKey(byte[] data,long now){
        if(waiting||data==null)return;
        if(early<0||now-early>350){
            close();
            if(data.length<1||data[0]!=82||data.length>=2&&data[1]!=88||
                    data.length>=5&&(data[4]&255)!=151)return;
            early=now;
        }
        consume(data);
        if(end&&!covered())close();
    }
    // Only framed RX notifications can share the control characteristic.
    static boolean photoEnvelope(byte[] p){
        if(p==null||p.length<5||p[0]!=82||p[1]!=88)return false;
        int tag=p[4]&255;
        return tag>=151&&tag<=153;
    }
    void expire(long now){if(!waiting&&early>=0&&now-early>=350)close();}
    byte[] packet(byte[] data){
        if(!waiting||data==null)return null;
        consume(data);
        return end?complete():null;
    }
    private void consume(byte[] data){
        packets++;
        for(byte b:data){
            if(used==0 && b!=82)continue;
            if(used==1 && b!=88){used=b==82?1:0;continue;}
            envelope[used++]=b;
            if(used==4){
                expected=6+((envelope[2]&255)<<8)+(envelope[3]&255);
                if(expected<9||expected>517){used=0;errors++;continue;}
            }
            if(used>=9 && used==expected){
                parse();used=0;
            }
        }
    }
    private void parse(){
        int n=used,sum=0,kind=envelope[4]&255;
        for(int i=4;i<n-3;i++)sum+=envelope[i]&255;
        if(envelope[n-2]!=88||envelope[n-1]!=82||(byte)sum!=envelope[n-3]){
            errors++;return;
        }
        if(kind==153 && n==9){if(image!=null)end=true;return;}
        if(n<13){errors++;return;}
        int offset=((envelope[5]&255)<<24)|((envelope[6]&255)<<16)|((envelope[7]&255)<<8)|(envelope[8]&255);
        if(kind==151){
            image=null;filled.clear();bytes=0;end=false;
            if(n!=13||offset<100||offset>2097152){errors++;return;}
            image=new byte[offset];return;
        }
        int count=n-12;
        if(kind!=152||image==null||offset<0||offset>image.length-count){errors++;return;}
        for(int j=0;j<count;j++){
            int at=offset+j;
            if(filled.get(at)){
                if(image[at]!=envelope[9+j]){image=null;errors++;return;}
            }else{image[at]=envelope[9+j];filled.set(at);bytes++;}
        }
    }
    boolean covered(){return image!=null && bytes==image.length;}
    byte[] complete(){
        if(!waiting||!covered()||!OriginalPhoto.complete(image))return null;
        int length=bytes;while(image[length-1]==0)length--;
        byte[] result=length==bytes?image:Arrays.copyOf(image,length);
        waiting=false;image=null;filled.clear();return result;
    }
    String summary(){
        return "수신 "+packets+"개 · "+bytes+(image==null?"":"/"+image.length)+" B · 오류 "+errors+
            "\n셔터 응답 "+(ack?"있음":"없음")+" · 촬영 완료 신호 "+(done?"있음":"없음");
    }
    String failure(){
        return (packets==0?"미리보기 데이터 없음":image==null?"사진 시작 또는 형식 오류":
            covered()?"사진 파일 손상":"사진 일부만 수신")+"\n"+summary();
    }
}
