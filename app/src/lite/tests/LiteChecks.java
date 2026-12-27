package io.github.qkdhdh11stack.m98smartai;

import java.util.*;
public class LiteChecks {
    static int count;
    static void check(boolean ok){if(!ok)throw new AssertionError(count+1);count++;}
    static byte[] button(int b){return new byte[]{(byte)172,85,0,3,(byte)248,(byte)b,(byte)(248+b)};}
    static byte[] wrap(int code,byte[] payload){
        int n=8+payload.length;
        byte[] p=new byte[n];p[0]=82;p[1]=88;p[3]=(byte)(n-6);p[4]=(byte)code;
        System.arraycopy(payload,0,p,5,payload.length);
        for(int i=4;i<n-3;i++)p[n-3]+=p[i];
        p[n-2]=88;p[n-1]=82;return p;
    }
    public static void main(String[] args){
        Controls c=new Controls();
        check(GlassesControls.parse(button(0))==GlassesControls.Event.SHUTTER_KEY);
        check(GlassesControls.parse(button(1))==GlassesControls.Event.REAR_KEY);
        byte[] bad=button(1);bad[6]=0;
        check(GlassesControls.parse(bad)==GlassesControls.Event.NONE);
        check(c.rear(10)&&c.on);int t=c.session;
        check(!c.rear(11)&&c.accept(t));
        check(c.front(12)&&c.accept(t));
        check(!c.front(90));int id=c.photo;
        check(c.takePreview(id)&&!c.takePreview(id));
        check(c.rear(480)&&!c.on&&!c.accept(t));
        check(c.rear(1000)&&!c.accept(t));
        check(c.front(1200)&&!c.takePreview(id));
        c.reset();check(!c.waiting&&!c.on);
        check(!Controls.foreign("ko","안녕하세요"));
        check(!Controls.foreign("en","한국어입니다"));
        check(Controls.foreign("en","Hello there"));
        check(Controls.foreign("th","สวัสดีครับ"));
        check(!Controls.foreign("en","<noise>"));
        check(PowerReadings.m98(new byte[]{-84,85,0,4,83,0,65,-108})==65);
        check(PowerReadings.standard(new byte[]{101})<0);
        M98PhotoFrames f=new M98PhotoFrames();
        byte[] header=wrap(151,new byte[]{0,0,0,100,0});
        byte[] data=new byte[104];data[4]=-1;data[5]=-40;data[102]=-1;data[103]=-39;
        byte[] end=wrap(153,new byte[1]);
        check(f.receive(header)==null);check(f.receive(wrap(152,data))==null);
        check(f.receive(end).length==100);
        f.receive(header);data[3]=25;f.receive(wrap(152,data));check(f.receive(end)==null);
        check(!VoiceEndpointDetector.containsSpeech(new byte[16000],16000,1,500));
        AudioFlow flow=new AudioFlow();
        List<Integer> order=new ArrayList<>();
        flow.hold(new byte[]{1});flow.hold(new byte[]{2});
        check(flow.send(new byte[]{3}, b->order.add((int)b[0])));
        check(order.equals(Arrays.asList(1,2,3)));
        check(!flow.send(new byte[]{4}, b->false));
        check(flow.send(new byte[]{5}, b->order.add((int)b[0])));
        check(order.equals(Arrays.asList(1,2,3,4,5)));
        byte[] quiet=new byte[3200];
        flow.level(quiet);check(flow.peak==0);
        byte[] small={100,0};flow.level(small);check((small[0]&255)>100);
        byte[] loud={0,-128,-1,127};flow.level(loud);check(Arrays.equals(loud,new byte[]{0,-128,-1,127}));
        int[] forwarded={0};
        for(int k=0;k<600;k++)flow.send(quiet,b->{forwarded[0]+=b.length;return true;});
        check(forwarded[0]==60*32000);
        PreviewWindow v=new PreviewWindow();
        v.open(100);check(v.failure().contains("데이터 없음"));
        data[3]=0;byte[] full=wrap(152,data);
        v.packet(header);check(v.failure().contains("일부만"));
        v.packet(full);check(v.packet(end).length==100);check(v.packet(end)==null);
        for(int cut=1;cut<full.length;cut++){
            v.open(120);v.packet(header);v.packet(Arrays.copyOf(full,cut));
            v.packet(Arrays.copyOfRange(full,cut,full.length));
            check(v.packet(end).length==100);
        }
        byte[] one=wrap(152,Arrays.copyOf(data,54));
        byte[] twoBytes=new byte[54];twoBytes[3]=50;twoBytes[52]=-1;twoBytes[53]=-39;
        byte[] two=wrap(152,twoBytes);
        v.open(140);v.packet(header);v.packet(two);v.packet(two);check(v.packet(end)==null);
        check(v.packet(one).length==100);
        v.open(150);v.packet(header);v.packet(one);check(v.complete()==null);
        v.packet(two);check(v.complete().length==100);
        v.beforeKey(header,300);v.open(400);v.packet(full);check(v.packet(end).length==100);
        v.beforeKey(header,500);v.open(900);v.packet(full);check(v.packet(end)==null);
        v.open(1100);v.packet(header);full[18]++;v.packet(full);check(v.packet(end)==null);full[18]--;
        v.open(1200);v.packet(header);v.packet(one);byte[] other=Arrays.copyOf(data,54);other[20]=3;
        v.packet(wrap(152,other));v.packet(two);check(v.packet(end)==null);
        byte[] joined=new byte[header.length+full.length+end.length];
        System.arraycopy(header,0,joined,0,header.length);
        System.arraycopy(full,0,joined,header.length,full.length);
        System.arraycopy(end,0,joined,header.length+full.length,end.length);
        v.open(1300);check(v.packet(joined).length==100);
        check(AudioFlow.pace(0,1f)==1f);
        check(AudioFlow.pace(33600,1f)==1.08f);
        check(AudioFlow.pace(72000,1.08f)==1.15f);
        check(AudioFlow.pace(51000,1.15f)==1.15f);
        check(AudioFlow.pace(23000,1.15f)==1.08f);
        check(AudioFlow.pace(13000,1.08f)==1f);
        AudioFlow levels=new AudioFlow();
        levels.level(loud);for(int i=0;i<19;i++)levels.level(quiet);
        check(levels.recentPeak==32768);levels.level(quiet);check(levels.recentPeak==0);
        check(levels.applied==1f);
        Transcript tx=new Transcript();
        check(!tx.keep());
        tx.add("Can I have a ","",11);tx.add("glass of water?","물 한 잔 ",12);tx.add("","주시겠어요?",14);
        check(tx.source().equals("Can I have a glass of water?"));
        check(tx.result().equals("물 한 잔 주시겠어요?"));
        check(!tx.reverse() && tx.keep() && tx.time()==11);
        tx.next();check(tx.index()==1 && !tx.hasText());
        tx.add("물 한 잔 주세요.","",15);check(tx.reverse() && tx.keep());
        check(!Transcript.korean("สวัสดีครับ"));check(Transcript.korean("2개 주세요"));
        check(!Transcript.korean("Can I have water?"));
        tx.next();tx.add("A".repeat(900),"가".repeat(720),20);check(tx.full());
        System.out.println("Passed "+count+" checks");
    }
}




