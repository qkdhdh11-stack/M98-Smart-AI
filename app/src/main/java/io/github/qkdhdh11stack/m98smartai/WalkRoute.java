package io.github.qkdhdh11stack.m98smartai;

import java.io.*;
import java.util.ArrayList;

/** Short pedestrian routes only. Project onto the nearby portion of the line, never a later crossing. */
final class WalkRoute {
    static final class Point {
        final double x,y,at;
        Point(double x,double y,double at){this.x=x;this.y=y;this.at=at;}
    }
    static final class Turn {
        double at;
        String words;
        Turn(double where,String text){at=where;words=text;}
    }
    private double lat0,lon0,scale,length,progress;
    private final double seconds;
    private final ArrayList<Point> line=new ArrayList<>();
    private final ArrayList<Turn> turns=new ArrayList<>();
    private String heading="";
    private int next,announced=-1;
    private boolean off;
    WalkRoute(double seconds){this.seconds=seconds;}
    void add(double lat,double lon) {
        if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>89.5||Math.abs(lon)>180)throw new IllegalArgumentException();
        if(line.isEmpty()){
            lat0=lat;lon0=lon;scale=111320*Math.cos(Math.toRadians(lat));
            line.add(new Point(0,0,0));return;
        }
        double x=(lon-lon0)*scale,y=(lat-lat0)*111195;
        Point last=line.get(line.size()-1);
        double d=Math.hypot(x-last.x,y-last.y);
        if(d<.1)return;
        length+=d;
        line.add(new Point(x,y,length));
    }
    void turn(String type,String modifier,int bearing,String street){
        if(type.equals("depart")){
            if(bearing>=0&&bearing<360)heading=LocalQuery.heading(bearing);
            return;
        }
        if(!type.equals("turn")&&!type.equals("end of road")&&!type.equals("fork"))return;
        String direction=modifier.endsWith("left")?"왼쪽":modifier.endsWith("right")?"오른쪽":"";
        if(direction.isEmpty())return;
        if(modifier.startsWith("slight"))direction="살짝 "+direction;
        if(type.equals("fork"))direction="갈림길에서 "+direction;
        if(!street.isEmpty()&&street.length()<22 && street.matches("[\\p{L}\\p{N} .-]+"))direction+=" "+street;
        turns.add(new Turn(length,direction));
    }
    void finish(){
        if(line.size()<2||length<5||length>25000||seconds<1||!Double.isFinite(seconds))throw new IllegalArgumentException();
    }
    String intro(){
        return "도보 약 "+LocalQuery.distance(length)+", 예상 "+Math.max(1,Math.round(seconds/60))+"분이야."+
                (heading.isEmpty()?"":" 출발 방향은 "+heading+"이야.");
    }
    double x,y;
    boolean arrived;
    boolean offRoute(){return off;}
    String update(double lat,double lon){
        x=(lon-lon0)*scale;y=(lat-lat0)*111195;
        double best=Double.MAX_VALUE,at=progress;
        for(int i=1;i<line.size();i++){
            Point a=line.get(i-1),b=line.get(i);
            if(b.at<progress-55)continue;
            if(a.at>progress+180)break;
            double dx=b.x-a.x,dy=b.y-a.y;
            double f=Math.max(0,Math.min(1,((x-a.x)*dx+(y-a.y)*dy)/(dx*dx+dy*dy)));
            double projected=a.at+(b.at-a.at)*f;
            if(projected<progress-55||projected>progress+180)continue;
            double d=Math.hypot(x-a.x-f*dx,y-a.y-f*dy);
            if(d<best){best=d;at=projected;}
        }
        boolean wasOff=off;
        off=best>32;
        if(off)return wasOff?null:"경로에서 벗어났거나 위치가 부정확해. 경로를 다시 확인해 줘.";
        if(best>23){off=true;return null;}
        progress=Math.max(progress,at);
        Point end=line.get(line.size()-1);
        if(length-progress<=18 && Math.hypot(end.x-x,end.y-y)<=20){
            arrived=true;
            return "목적지 근처에 도착했어. 주변 표지판을 확인해 줘.";
        }
        while(next<turns.size()&&turns.get(next).at<progress-6)next++;
        if(next<turns.size()&&next!=announced && turns.get(next).at-progress<=38){
            announced=next;
            Turn t=turns.get(next);
            return (t.at-progress<10?"잠시 후":"약 "+LocalQuery.distance(t.at-progress)+" 앞에서")+" "+t.words+" 방향이야.";
        }
        return wasOff?"도보 경로에 다시 들어왔어.":null;
    }
    String hint(){
        if(arrived)return "목적지 근처";
        if(off)return "경로 확인";
        if(next<turns.size()){
            Turn t=turns.get(next);
            if(t.at-progress<260)return (t.at-progress<10?"곧":Math.round(t.at-progress)+"m")+" · "+t.words;
        }
        return LocalQuery.distance(length-progress)+" 남음";
    }
    // Draw a north-up route around the wearer. No absolute GPS coordinates sent to the watch.
    byte[] snapshot() throws IOException {
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(buffer)){
            out.writeByte(1);
            out.writeUTF(hint());
            Point end=line.get(line.size()-1);
            out.writeFloat((float)(end.x-x));out.writeFloat((float)(end.y-y));
            double from=Math.max(0,progress-80),to=Math.min(length,progress+430);
            int count=0;
            for(int i=1;i<line.size()&&count<160;i++){
                Point a=line.get(i-1),b=line.get(i);
                if(a.at>to)break;
                if(b.at<from)continue;
                if(count==0){out.writeFloat((float)(a.x-x));out.writeFloat((float)(a.y-y));count++;}
                out.writeFloat((float)(b.x-x));out.writeFloat((float)(b.y-y));count++;
            }
        }
        return buffer.toByteArray();
    }
}
