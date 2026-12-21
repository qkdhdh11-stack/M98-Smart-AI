package io.github.qkdhdh11stack.m98smartai;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;

/** Local, read-only photo viewer shared by the picker and saved glasses photos. */
final class PhotoViewer extends View {
    private final PhotoViewport viewport=new PhotoViewport();
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF rect=new RectF();
    private final GestureDetector taps;
    private final Button minus,plus,fit;
    private final TextView loading;
    private Bitmap image;
    private float previousX,previousY,previousSpan;
    private boolean moving;

    static Dialog open(Activity owner,byte[] data){
        Dialog dialog=new Dialog(owner,android.R.style.Theme_Material_NoActionBar);
        dialog.setOwnerActivity(owner);
        LinearLayout page=Mint.box(owner,true);
        page.setFitsSystemWindows(true);
        page.setBackgroundColor(Color.BLACK);
        LinearLayout bar=Mint.box(owner,false);
        int pad=Mint.dp(owner,8),button=Mint.dp(owner,48);
        bar.setPadding(pad,pad,pad,pad);
        bar.setBackgroundColor(Mint.BG);
        Button minus=Mint.action(owner,"−",null,false);
        Button fit=Mint.action(owner,"화면 맞춤",null,false);
        Button plus=Mint.action(owner,"+",null,false);
        Button close=Mint.action(owner,"닫기",null,true);
        minus.setContentDescription("사진 축소");
        plus.setContentDescription("사진 확대");
        close.setOnClickListener(v->dialog.dismiss());
        bar.addView(minus,button,button);
        bar.addView(fit,Mint.gap(owner,0,button,1,0));
        bar.addView(plus,button,button);
        bar.addView(new View(owner),pad,1);
        bar.addView(close,Mint.dp(owner,72),button);

        FrameLayout frame=new FrameLayout(owner);
        TextView loading=Mint.text(owner,"사진을 여는 중…",15,Mint.HINT,false);
        loading.setGravity(Gravity.CENTER);
        PhotoViewer view=new PhotoViewer(owner,minus,fit,plus,loading);
        frame.addView(view,-1,-1);
        frame.addView(loading,-1,-1);
        page.addView(frame,Mint.lp(-1,0,1));
        page.addView(bar,-1,-2);
        dialog.setContentView(page);
        dialog.setOnDismissListener(d->{view.image=null;});
        dialog.show();
        dialog.getWindow().setLayout(-1,-1);
        new Thread(()->{
            Bitmap bitmap=decode(data);
            owner.runOnUiThread(()->{
                if(!dialog.isShowing() || owner.isFinishing() || owner.isDestroyed()){
                    if(bitmap!=null)bitmap.recycle();
                    return;
                }
                if(bitmap==null){loading.setText("사진을 열 수 없어요.");return;}
                view.image=bitmap;
                view.loading.setVisibility(GONE);
                view.resize();
            });
        },"photo-viewer").start();
        return dialog;
    }

    // Decode the selected JPEG, not the thumbnail. Keep 4000x3000 on capable phones.
    private static Bitmap decode(byte[] data){
        try{
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(data,0,data.length,opts);
            if(opts.outWidth<=0 || opts.outHeight<=0)return null;
            opts.inJustDecodeBounds=false;
            int sample=1;
            long budget=Math.min(13000000L,Runtime.getRuntime().maxMemory()/16);
            while(Math.max(opts.outWidth,opts.outHeight)/sample>4096 ||
                    (long)opts.outWidth*opts.outHeight/sample/sample>budget)sample*=2;
            opts.inSampleSize=sample;
            try{return BitmapFactory.decodeByteArray(data,0,data.length,opts);}
            catch(OutOfMemoryError low){
                opts.inSampleSize=sample*2;
                return BitmapFactory.decodeByteArray(data,0,data.length,opts);
            }
        }catch(RuntimeException | OutOfMemoryError failure){return null;}
    }

    private PhotoViewer(Activity owner,Button minus,Button fit,Button plus,TextView loading){
        super(owner);
        this.minus=minus; this.fit=fit; this.plus=plus; this.loading=loading;
        setContentDescription("사진을 두 손가락으로 확대하거나 축소하고 한 손가락으로 옮길 수 있어요.");
        minus.setOnClickListener(v->zoomBy(1/1.5f));
        plus.setOnClickListener(v->zoomBy(1.5f));
        fit.setOnClickListener(v->{viewport.reset();update();});
        taps=new GestureDetector(owner,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onDoubleTap(MotionEvent e){
                viewport.toggle(e.getX(),e.getY()); update();return true;
            }
        });
        taps.setIsLongpressEnabled(false);
        update();
    }
    private void resize(){
        if(image==null)return;
        viewport.fit(getWidth(),getHeight(),image.getWidth(),image.getHeight());
        update();
    }
    private void zoomBy(float factor){
        float x=getWidth()/2f, y=getHeight()/2f;
        viewport.move(x,y,x,y,factor);update();
    }
    private void update(){
        minus.setEnabled(image!=null && viewport.zoom>1f);
        plus.setEnabled(image!=null && viewport.zoom<PhotoViewport.MAX);
        fit.setEnabled(image!=null && viewport.zoom>1f);
        invalidate();
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){resize();}
    @Override protected void onDraw(Canvas canvas){
        if(image==null)return;
        rect.set(viewport.left,viewport.top,viewport.left+viewport.width(),viewport.top+viewport.height());
        canvas.drawBitmap(image,null,rect,paint);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(image==null)return true;
        taps.onTouchEvent(e);
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_UP){
            moving=false;
            return true;
        }
        // When a finger lifts, start the next drag at the remaining finger.
        int skip=action==MotionEvent.ACTION_POINTER_UP?e.getActionIndex():-1;
        int a=skip==0?1:0, b=a+1;
        if(b==skip)b++;
        if(a>=e.getPointerCount()){moving=false;return true;}
        float x=e.getX(a),y=e.getY(a),span=0;
        if(b<e.getPointerCount()){
            float dx=e.getX(b)-x,dy=e.getY(b)-y;
            x+=dx/2; y+=dy/2;
            span=(float)Math.hypot(dx,dy);
        }
        if(moving && action==MotionEvent.ACTION_MOVE){
            float factor=span>1 && previousSpan>1?span/previousSpan:1;
            viewport.move(previousX,previousY,x,y,factor);update();
        }
        previousX=x;previousY=y;previousSpan=span;moving=true;
        return true;
    }
}
