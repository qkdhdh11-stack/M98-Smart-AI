package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Outline symbols in a shared 24-unit coordinate space. */
final class DashboardIcon extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int kind;
    private int value=-1;
    DashboardIcon(Context c,int kind,int color){
        super(c);this.kind=kind;p.setColor(color);
        p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void charge(int n){value=n;invalidate();}
    protected void onDraw(Canvas c){
        float unit=Math.min(getWidth(),getHeight())/24f;
        c.translate((getWidth()-unit*24)/2,(getHeight()-unit*24)/2);c.scale(unit,unit);
        p.setStyle(Paint.Style.STROKE);
        switch(kind){
            case 0 -> {
                int[] h={3,6,10,7,4,2};
                for(int i=0;i<h.length;i++)c.drawLine(2+4*i,12-h[i],2+4*i,12+h[i],p);
            }
            case 1 -> {
                Path a=new Path();a.moveTo(3,4);a.lineTo(16,4);a.lineTo(16,11);a.lineTo(8,11);
                a.lineTo(4,14);a.lineTo(4,11);a.lineTo(3,11);a.close();c.drawPath(a,p);
                c.drawLines(new float[]{20,9,21,9,21,9,21,18,21,18,19,18,19,18,19,21,19,21,15,18,15,18,9,18,9,18,9,15},p);
            }
            case 2 -> {
                c.drawLines(new float[]{2,5,14,5,8,2,8,5,5,8,11,14,11,21,16.5f,9,16.5f,9,22,21,13,17,20,17},p);
                Path a=new Path();a.moveTo(12,5);a.quadTo(11,12,3,16);c.drawPath(a,p);
            }
            case 3 -> {
                Path a=new Path();a.moveTo(2,8);a.lineTo(3,7);a.lineTo(7,7);a.lineTo(9,4);
                a.lineTo(15,4);a.lineTo(17,7);a.lineTo(21,7);a.lineTo(22,8);a.lineTo(22,19);
                a.lineTo(21,20);a.lineTo(3,20);a.lineTo(2,19);a.close();c.drawPath(a,p);
                c.drawCircle(12,13,4,p);
            }
            case 4 -> {
                c.drawRoundRect(5,2,19,22,3,3,p);c.drawLine(10,18,14,18,p);
                c.drawLines(new float[]{8,8,16,8,8,12,13,12},p);
            }
            case 5 -> {
                c.drawRoundRect(1,7,20,17,2,2,p);c.drawLine(23,11,23,13,p);
                if(value>0){p.setStyle(Paint.Style.FILL);c.drawRoundRect(3,9,3+15*value/100f,15,1,1,p);}
            }
            case 6 -> c.drawLines(new float[]{5,19,19,5,7,5,19,5,19,5,19,17},p);
            case 7 -> {
                for(int i=0;i<3;i++){
                    int x=i==1?15:9,y=5+7*i;
                    c.drawLine(2,y,x-2,y,p);c.drawLine(x+2,y,22,y,p);c.drawCircle(x,y,2,p);
                }
            }
            case 8 -> {c.drawCircle(12,12,10,p);c.drawOval(7,2,17,22,p);c.drawLine(2,12,22,12,p);}
        }
    }
}
