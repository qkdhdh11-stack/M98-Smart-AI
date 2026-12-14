package io.github.qkdhdh11stack.m98smartai;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** The same 24-unit line icons as the Mint Night design, drawn at the phone's density. */
final class MintIcon extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();
    private final int size;

    MintIcon(String name,int color,int size) {
        this.size=size;
        setBounds(0,0,size,size);
        paint.setColor(color);
        paint.setStrokeWidth(1.9f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(name.equals("stop") ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        switch(name) {
            case "logo":
                p.moveTo(2f,9f);
                p.lineTo(22f,9f);
                p.moveTo(2.5f,10f);
                p.lineTo(3.6f,15f);
                p.quadTo(4.1f,17f,7.1f,17f);
                p.lineTo(8.1f,17f);
                p.quadTo(10.1f,17f,10.7f,15f);
                p.lineTo(11.4f,13f);
                p.quadTo(12f,12f,12.6f,13f);
                p.lineTo(13.3f,15f);
                p.quadTo(13.9f,17f,15.9f,17f);
                p.lineTo(16.9f,17f);
                p.quadTo(19.9f,17f,20.4f,15f);
                p.lineTo(21.5f,10f);
                p.moveTo(3f,9f);
                p.lineTo(5f,6f);
                p.moveTo(21f,9f);
                p.lineTo(19f,6f);
                p.moveTo(10f,4f);
                p.lineTo(14f,4f);
                break;
            case "watch":
                p.moveTo(7f,6f);
                p.lineTo(8f,2f);
                p.lineTo(16f,2f);
                p.lineTo(17f,6f);
                p.moveTo(17f,18f);
                p.lineTo(16f,22f);
                p.lineTo(8f,22f);
                p.lineTo(7f,18f);
                p.moveTo(8f,6f);
                p.lineTo(16f,6f);
                p.quadTo(19f,6f,19f,9f);
                p.lineTo(19f,15f);
                p.quadTo(19f,18f,16f,18f);
                p.lineTo(8f,18f);
                p.quadTo(5f,18f,5f,15f);
                p.lineTo(5f,9f);
                p.quadTo(5f,6f,8f,6f);
                p.moveTo(12f,9f);
                p.lineTo(12f,12f);
                p.lineTo(14f,13.5f);
                break;
            case "mic":
                p.moveTo(9f,5f);
                p.cubicTo(9f,3.343f,10.343f,2f,12f,2f);
                p.cubicTo(13.657f,2f,15f,3.343f,15f,5f);
                p.lineTo(15f,11f);
                p.cubicTo(15f,12.657f,13.657f,14f,12f,14f);
                p.cubicTo(10.343f,14f,9f,12.657f,9f,11f);
                p.lineTo(9f,5f);
                p.close();
                p.moveTo(5f,10f);
                p.lineTo(5f,11f);
                p.cubicTo(5f,14.866f,8.134f,18f,12f,18f);
                p.cubicTo(15.866f,18f,19f,14.866f,19f,11f);
                p.lineTo(19f,10f);
                p.moveTo(12f,18f);
                p.lineTo(12f,22f);
                p.moveTo(9f,22f);
                p.lineTo(15f,22f);
                break;
            case "wave":
                p.moveTo(2f,10f);
                p.lineTo(2f,14f);
                p.moveTo(6f,7f);
                p.lineTo(6f,17f);
                p.moveTo(10f,3f);
                p.lineTo(10f,21f);
                p.moveTo(14f,6f);
                p.lineTo(14f,18f);
                p.moveTo(18f,8f);
                p.lineTo(18f,16f);
                p.moveTo(22f,10f);
                p.lineTo(22f,14f);
                break;
            case "camera":
                p.moveTo(9f,4f);
                p.lineTo(15f,4f);
                p.lineTo(17f,7f);
                p.lineTo(20f,7f);
                p.cubicTo(21.105f,7f,22f,7.895f,22f,9f);
                p.lineTo(22f,18f);
                p.cubicTo(22f,19.105f,21.105f,20f,20f,20f);
                p.lineTo(4f,20f);
                p.cubicTo(2.895f,20f,2f,19.105f,2f,18f);
                p.lineTo(2f,9f);
                p.cubicTo(2f,7.895f,2.895f,7f,4f,7f);
                p.lineTo(7f,7f);
                p.lineTo(9f,4f);
                p.close();
                p.moveTo(16f,13f);
                p.cubicTo(16f,15.209f,14.209f,17f,12f,17f);
                p.cubicTo(9.791f,17f,8f,15.209f,8f,13f);
                p.cubicTo(8f,10.791f,9.791f,9f,12f,9f);
                p.cubicTo(14.209f,9f,16f,10.791f,16f,13f);
                break;
            case "picture":
                p.moveTo(5f,3f);
                p.lineTo(19f,3f);
                p.cubicTo(20.105f,3f,21f,3.895f,21f,5f);
                p.lineTo(21f,19f);
                p.cubicTo(21f,20.105f,20.105f,21f,19f,21f);
                p.lineTo(5f,21f);
                p.cubicTo(3.895f,21f,3f,20.105f,3f,19f);
                p.lineTo(3f,5f);
                p.cubicTo(3f,3.895f,3.895f,3f,5f,3f);
                p.close();
                p.moveTo(3f,17f);
                p.lineTo(8f,12f);
                p.lineTo(12f,16f);
                p.lineTo(16f,10f);
                p.lineTo(21f,16f);
                p.moveTo(10.5f,8f);
                p.cubicTo(10.5f,8.828f,9.828f,9.5f,9f,9.5f);
                p.cubicTo(8.172f,9.5f,7.5f,8.828f,7.5f,8f);
                p.cubicTo(7.5f,7.172f,8.172f,6.5f,9f,6.5f);
                p.cubicTo(9.828f,6.5f,10.5f,7.172f,10.5f,8f);
                break;
            case "lang":
                p.moveTo(2f,5f);
                p.lineTo(14f,5f);
                p.moveTo(8f,2f);
                p.lineTo(8f,5f);
                p.moveTo(12f,5f);
                p.quadTo(10f,13f,3f,16f);
                p.moveTo(5f,9f);
                p.quadTo(7f,13f,11f,14f);
                p.moveTo(12f,21f);
                p.lineTo(17f,9f);
                p.lineTo(22f,21f);
                p.moveTo(14f,17f);
                p.lineTo(20f,17f);
                break;
            case "home":
                p.moveTo(3f,11f);
                p.lineTo(12f,3f);
                p.lineTo(21f,11f);
                p.lineTo(21f,20f);
                p.cubicTo(21f,20.552f,20.552f,21f,20f,21f);
                p.lineTo(15f,21f);
                p.lineTo(15f,14f);
                p.lineTo(9f,14f);
                p.lineTo(9f,21f);
                p.lineTo(4f,21f);
                p.cubicTo(3.448f,21f,3f,20.552f,3f,20f);
                p.lineTo(3f,11f);
                p.close();
                break;
            case "settings":
                p.moveTo(9.5f,3f);
                p.lineTo(10f,2f);
                p.lineTo(14f,2f);
                p.lineTo(15f,5f);
                p.lineTo(17f,5.8f);
                p.lineTo(20f,4.9f);
                p.lineTo(22f,8.4f);
                p.lineTo(20f,10.4f);
                p.lineTo(20f,13.6f);
                p.lineTo(22f,15.6f);
                p.lineTo(20f,19.1f);
                p.lineTo(17f,18.2f);
                p.lineTo(15f,19f);
                p.lineTo(14f,22f);
                p.lineTo(10f,22f);
                p.lineTo(9f,19f);
                p.lineTo(7f,18.2f);
                p.lineTo(4f,19.1f);
                p.lineTo(2f,15.6f);
                p.lineTo(4f,13.6f);
                p.lineTo(4f,10.4f);
                p.lineTo(2f,8.4f);
                p.lineTo(4f,4.9f);
                p.lineTo(7f,5.8f);
                p.lineTo(9f,5f);
                p.lineTo(9.5f,3f);
                p.close();
                p.moveTo(15.5f,12f);
                p.cubicTo(15.5f,13.933f,13.933f,15.5f,12f,15.5f);
                p.cubicTo(10.067f,15.5f,8.5f,13.933f,8.5f,12f);
                p.cubicTo(8.5f,10.067f,10.067f,8.5f,12f,8.5f);
                p.cubicTo(13.933f,8.5f,15.5f,10.067f,15.5f,12f);
                break;
            case "back":
                p.moveTo(20f,12f);
                p.lineTo(4f,12f);
                p.moveTo(10f,5f);
                p.lineTo(3f,12f);
                p.lineTo(10f,19f);
                break;
            case "arrow":
                p.moveTo(6f,18f);
                p.lineTo(18f,6f);
                p.moveTo(6f,6f);
                p.lineTo(18f,6f);
                p.lineTo(18f,18f);
                break;
            case "right":
                p.moveTo(9f,5f);
                p.lineTo(16f,12f);
                p.lineTo(9f,19f);
                break;
            case "pocket":
                p.moveTo(4f,4f);
                p.lineTo(20f,4f);
                p.lineTo(20f,16f);
                p.lineTo(12f,21f);
                p.lineTo(4f,16f);
                p.lineTo(4f,4f);
                p.close();
                p.moveTo(8f,8f);
                p.lineTo(16f,8f);
                p.moveTo(8f,12f);
                p.lineTo(11f,12f);
                break;
            case "spark":
                p.moveTo(10f,3f);
                p.quadTo(11f,11f,18f,12f);
                p.quadTo(11f,13f,10f,21f);
                p.quadTo(9f,13f,2f,12f);
                p.quadTo(9f,11f,10f,3f);
                p.close();
                p.moveTo(19f,1f);
                p.lineTo(19f,7f);
                p.moveTo(16f,4f);
                p.lineTo(22f,4f);
                p.moveTo(20f,17f);
                p.lineTo(20f,21f);
                p.moveTo(18f,19f);
                p.lineTo(22f,19f);
                break;
            case "user":
                p.moveTo(16f,8f);
                p.cubicTo(16f,10.209f,14.209f,12f,12f,12f);
                p.cubicTo(9.791f,12f,8f,10.209f,8f,8f);
                p.cubicTo(8f,5.791f,9.791f,4f,12f,4f);
                p.cubicTo(14.209f,4f,16f,5.791f,16f,8f);
                p.moveTo(4f,21f);
                p.cubicTo(4f,13f,20f,13f,20f,21f);
                break;
            case "check":
                p.moveTo(4f,12f);
                p.lineTo(9f,17f);
                p.lineTo(20f,6f);
                break;
            case "stop":
                p.moveTo(6f,6f);
                p.lineTo(18f,6f);
                p.lineTo(18f,18f);
                p.lineTo(6f,18f);
                p.lineTo(6f,6f);
                p.close();
                break;
            case "sound":
                p.moveTo(3f,9f);
                p.lineTo(7f,9f);
                p.lineTo(12f,5f);
                p.lineTo(12f,19f);
                p.lineTo(7f,15f);
                p.lineTo(3f,15f);
                p.lineTo(3f,9f);
                p.close();
                p.moveTo(16f,8f);
                p.quadTo(20f,12f,16f,16f);
                p.moveTo(19f,5f);
                p.quadTo(26f,12f,19f,19f);
                break;
            case "help":
                p.moveTo(22f,12f);
                p.cubicTo(22f,17.523f,17.523f,22f,12f,22f);
                p.cubicTo(6.477f,22f,2f,17.523f,2f,12f);
                p.cubicTo(2f,6.477f,6.477f,2f,12f,2f);
                p.cubicTo(17.523f,2f,22f,6.477f,22f,12f);
                p.moveTo(9f,9f);
                p.cubicTo(9f,7.343f,10.343f,6f,12f,6f);
                p.cubicTo(13.657f,6f,15f,7.343f,15f,9f);
                p.cubicTo(15f,12f,12f,11f,12f,14f);
                p.moveTo(12f,17f);
                p.lineTo(12f,17.1f);
                break;
            case "swap":
                p.moveTo(3f,8f);
                p.lineTo(20f,8f);
                p.lineTo(16f,4f);
                p.moveTo(21f,16f);
                p.lineTo(4f,16f);
                p.lineTo(8f,20f);
                break;
            case "bluetooth":
                p.moveTo(6f,6f);
                p.lineTo(18f,17f);
                p.lineTo(12f,22f);
                p.lineTo(12f,2f);
                p.lineTo(18f,7f);
                p.lineTo(6f,18f);
                break;
            case "send":
                p.moveTo(3f,4f);
                p.lineTo(22f,12f);
                p.lineTo(3f,20f);
                p.lineTo(7f,12f);
                p.lineTo(3f,4f);
                p.close();
                p.moveTo(7f,12f);
                p.lineTo(21f,12f);
                break;
            case "download":
                p.moveTo(12f,3f);
                p.lineTo(12f,16f);
                p.moveTo(7f,11f);
                p.lineTo(12f,16f);
                p.lineTo(17f,11f);
                p.moveTo(4f,17f);
                p.lineTo(4f,21f);
                p.lineTo(20f,21f);
                p.lineTo(20f,17f);
                break;
            case "wifi":
                p.moveTo(2f,8f);
                p.quadTo(12f,-1f,22f,8f);
                p.moveTo(5f,12f);
                p.quadTo(12f,5f,19f,12f);
                p.moveTo(8.5f,15.5f);
                p.quadTo(12f,12f,15.5f,15.5f);
                p.moveTo(12f,19f);
                p.lineTo(12f,19.1f);
                break;
            case "refresh":
                p.moveTo(19f,5f);
                p.lineTo(19f,10f);
                p.lineTo(14f,10f);
                p.moveTo(5f,19f);
                p.lineTo(5f,14f);
                p.lineTo(10f,14f);
                p.moveTo(19f,10f);
                p.cubicTo(18.462f,7.028f,16.195f,4.669f,13.247f,4.014f);
                p.cubicTo(10.299f,3.359f,7.246f,4.536f,5.5f,7f);
                p.moveTo(5f,14f);
                p.cubicTo(5.538f,16.972f,7.805f,19.331f,10.753f,19.986f);
                p.cubicTo(13.701f,20.641f,16.754f,19.464f,18.5f,17f);
                break;
            case "trash":
                p.moveTo(3f,6f);
                p.lineTo(21f,6f);
                p.moveTo(6f,6f);
                p.lineTo(7f,21f);
                p.lineTo(17f,21f);
                p.lineTo(18f,6f);
                p.moveTo(9f,6f);
                p.lineTo(9f,3f);
                p.lineTo(15f,3f);
                p.lineTo(15f,6f);
                p.moveTo(10f,10f);
                p.lineTo(10f,17f);
                p.moveTo(14f,10f);
                p.lineTo(14f,17f);
                break;
            case "key":
                p.moveTo(13f,8f);
                p.cubicTo(13.008f,5.791f,14.465f,3.848f,16.584f,3.222f);
                p.cubicTo(18.703f,2.596f,20.981f,3.435f,22.188f,5.286f);
                p.cubicTo(23.395f,7.137f,23.244f,9.56f,21.817f,11.247f);
                p.cubicTo(20.39f,12.934f,18.025f,13.484f,16f,12.6f);
                p.lineTo(8f,21f);
                p.lineTo(3f,21f);
                p.lineTo(3f,16f);
                p.lineTo(6f,13f);
                p.lineTo(9f,13f);
                p.lineTo(9f,10f);
                p.lineTo(11f,10f);
                p.lineTo(13f,8f);
                break;
            case "down":
                p.moveTo(5f,9f);
                p.lineTo(12f,16f);
                p.lineTo(19f,9f);
                break;
            default: throw new IllegalArgumentException("Unknown icon " + name);
        }
    }

    @Override public void draw(Canvas c) {
        Rect r = getBounds();
        int save=c.save();
        c.translate(r.left,r.top);
        c.scale(r.width()/24f,r.height()/24f);
        c.drawPath(p,paint);
        c.restoreToCount(save);
    }
    @Override public int getIntrinsicWidth(){ return size; }
    @Override public int getIntrinsicHeight(){ return size; }
    @Override public void setAlpha(int value){ paint.setAlpha(value); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter value){ paint.setColorFilter(value); invalidateSelf(); }
    @Override public int getOpacity(){ return PixelFormat.TRANSLUCENT; }
}
