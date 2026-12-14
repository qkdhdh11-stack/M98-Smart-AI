package io.github.qkdhdh11stack.m98smartai;
import java.io.*;
public final class WalkRouteTest {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        WalkRoute w=new WalkRoute(160);
        w.add(0,0);w.turn("depart","",0,"");w.add(.001,0);
        w.turn("turn","right",90,"가상로");w.add(.001,.001);w.finish();
        ok(w.intro().contains("북쪽")&&w.intro().contains("3분"));
        ok(w.update(0,0)==null);ok(w.update(.00070,0).contains("오른쪽"));
        ok(w.update(.00080,0)==null);
        ok(w.update(.0008,-.0007).contains("경로"));ok(w.offRoute());
        ok(w.update(.001,.0002).contains("다시"));
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(w.snapshot()))){
            ok(in.readByte()==1);ok(in.readUTF().equals(w.hint()));ok(in.readFloat()>80);ok(Math.abs(in.readFloat())<1);
            ok(in.available()>=16&&in.available()%8==0);
        }
        ok(!w.arrived);ok(w.update(.001,.00093).contains("도착"));ok(w.arrived);
        System.out.println("Walk preview, upcoming turn, duplicate suppression, off-route, return, watch packet and arrival OK.");
    }
}
