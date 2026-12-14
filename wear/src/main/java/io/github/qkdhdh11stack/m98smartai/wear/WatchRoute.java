package io.github.qkdhdh11stack.m98smartai.wear;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.io.*;

/** North-up local route line. Relative metres only, in memory until the walk ends. */
final class WatchRoute extends View {
    static final long LIFETIME_MS = 42_000L;
    static final String PATH="/m98/walk/v1";
    static final String UPDATED="io.github.qkdhdh11stack.m98smartai.wear.ROUTE_UPDATED";
    private static volatile WatchRoute.Frame latest;
    static final class Frame {
        long received=SystemClock.elapsedRealtime();
        String hint;
        float endX,endY;
        float[] line;
    }
    static Frame current(){
        Frame f=latest;
        if(f!=null && SystemClock.elapsedRealtime()-f.received<LIFETIME_MS)return f;
        return null;
    }
    static boolean accept(byte[] message) {
        if(message==null||message.length>2000||message.length==0)return false;
        if(message.length==1 && message[0]==0){latest=null;return true;}
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(message))){
            if(in.readByte()!=1)return false;
            Frame next=new Frame();next.hint=in.readUTF();
            next.endX=in.readFloat();next.endY=in.readFloat();
            if(next.hint.length()>80 || !Float.isFinite(next.endX)||!Float.isFinite(next.endY)||
                    in.available()<16||in.available()%8!=0)return false;
            next.line=new float[in.available()/4];
            for(int i=0;i<next.line.length;i++){
                next.line[i]=in.readFloat();
                if(!Float.isFinite(next.line[i])||Math.abs(next.line[i])>35000)return false;
            }
            latest=next;return true;
        }catch(IOException bad){return false;}
    }
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private boolean wide;
    WatchRoute(Context c) {
        super(c);setBackgroundColor(0xff0d171d);
        ink.setTextAlign(Paint.Align.CENTER);ink.setStrokeJoin(Paint.Join.ROUND);ink.setStrokeCap(Paint.Cap.ROUND);
        setOnClickListener(v->{wide=!wide;invalidate();});
    }
    private void label(Canvas c,String s,float y,float d,float size,int color,float max){
        ink.setStyle(Paint.Style.FILL);ink.setColor(color);
        ink.setTypeface(Typeface.DEFAULT_BOLD);ink.setTextSize(d*size);
        if(ink.measureText(s)>d*max)ink.setTextSize(ink.getTextSize()*(d*max/ink.measureText(s)));
        c.drawText(s,getWidth()/2f,y,ink);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);Frame f=current();if(f==null)return;
        float d=Math.min(getWidth(),getHeight()),cx=getWidth()/2f,cy=getHeight()/2f;
        float z=d/(wide?680:280);
        c.save();c.clipRect(0,cy-.31f*d,getWidth(),cy+.29f*d);
        ink.setStrokeWidth(1.5f);ink.setColor(0xff21353b);
        for(int i=-4;i<=4;i++){
            float k=i*(wide?100:50)*z;
            c.drawLine(cx+k,0,cx+k,getHeight(),ink);c.drawLine(0,cy+k,getWidth(),cy+k,ink);
        }
        path.reset();
        for(int i=0;i<f.line.length;i+=2){
            float x=cx+f.line[i]*z,y=cy-f.line[i+1]*z;
            if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
        }
        ink.setStyle(Paint.Style.STROKE);ink.setColor(0xff64e8c5);ink.setStrokeWidth(d*.026f);c.drawPath(path,ink);
        ink.setStyle(Paint.Style.FILL);ink.setColor(0xffffbd83);
        c.drawCircle(cx+f.endX*z,cy-f.endY*z,d*.03f,ink);
        ink.setColor(Color.WHITE);c.drawCircle(cx,cy,d*.039f,ink);
        ink.setColor(0xff4088ff);c.drawCircle(cx,cy,d*.027f,ink);c.restore();
        label(c,"↑ 북쪽  ·  "+(wide?"100":"50")+"m 격자",cy-.36f*d,d,.042f,0xffb7cdd5,.58f);
        String hint=f.hint.length()>13?f.hint.substring(0,12)+"…":f.hint;
        label(c,hint,cy+.365f*d,d,.065f,0xff64e8c5,.625f);
        label(c,"© OpenStreetMap",cy+.42f*d,d,.032f,0xffb7cdd5,.46f);
    }
}
