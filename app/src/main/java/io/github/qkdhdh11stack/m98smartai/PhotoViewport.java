package io.github.qkdhdh11stack.m98smartai;

/** Screen-space transform relative to the aspect-fit rectangle. */
final class PhotoViewport {
    static final float MAX = 6f;
    private float width, height, fitW, fitH;
    float zoom=1, left, top;
    float width(){return fitW*zoom;}
    float height(){return fitH*zoom;}

    void fit(int w,int h,int imageW,int imageH){
        if(w<=0 || h<=0 || imageW<=0 || imageH<=0)return;
        width=w; height=h;
        float scale=Math.min(width/imageW,height/imageH);
        fitW=imageW*scale; fitH=imageH*scale;
        reset();
    }
    void reset(){
        zoom=1; left=(width-fitW)/2; top=(height-fitH)/2;
    }
    private static float bound(float offset,float screen,float image){
        return image<=screen ? (screen-image)/2 : Math.max(screen-image,Math.min(0,offset));
    }
    // Keep the same point under the fingers while they move and change span.
    void move(float fromX,float fromY,float toX,float toY,float factor){
        if(!Float.isFinite(factor) || factor<=0)return;
        float next=Math.max(1f,Math.min(MAX,zoom*factor));
        float ratio=next/zoom;
        zoom=next;
        left=bound(toX+(left-fromX)*ratio,width,width());
        top=bound(toY+(top-fromY)*ratio,height,height());
    }
    void toggle(float x,float y){
        if(zoom>1.01f)reset();
        else move(x,y,x,y,2.5f);
    }
}
