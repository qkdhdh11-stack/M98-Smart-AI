package io.github.qkdhdh11stack.m98smartai;

/** JVM-only checks for the same transform used by the touch handler. */
public final class PhotoViewportTest {
    private static int checks;
    private static void close(float actual,float expected) {
        if(!Float.isFinite(actual) || Math.abs(actual-expected)>0.01f)
            throw new AssertionError(actual+" != "+expected);
        checks++;
    }
    public static void main(String[] args) {
        PhotoViewport v=new PhotoViewport();
        v.fit(1080,2100,4000,3000);
        close(v.width(),1080);close(v.height(),810);close(v.left,0);close(v.top,645);
        v.move(320,1050,320,1050,3);
        close(v.left,-640);close(v.top,-165);
        close(v.width()/v.height(),4f/3);
        float x=(320-v.left)/v.width(), y=(1050-v.top)/v.height();
        v.move(320,1050,350,1000,1.3f);
        close(v.left+v.width()*x,350);close(v.top+v.height()*y,1000);
        v.move(0,0,9000,-9000,1);
        close(v.left,0);close(v.top+v.height(),2100);
        v.move(0,0,-9000,9000,1);close(v.left+v.width(),1080);close(v.top,0);
        v.move(30,20,100,500,100);close(v.zoom,6);
        v.move(30,20,100,500,.01f);close(v.zoom,1);close(v.left,0);close(v.top,645);
        v.toggle(500,1050);close(v.zoom,2.5f);close(v.left,-750);close(v.top,37.5f);
        v.toggle(500,1050);close(v.zoom,1);close(v.top,645);
        v.fit(2100,1080,3000,4000);
        close(v.width(),810);close(v.left,645);close(v.top,0);
        v.move(1050,540,1050,400,2);close(v.top,-680);close(v.left,240);
        v.move(0,0,0,0,Float.NaN);close(v.zoom,2);
        v.fit(1080,2100,3200,2400);close(v.zoom,1);close(v.height(),810);
        v.fit(1080,2100,320,180);close(v.width()/v.height(),16f/9);
        System.out.println(checks+" photo viewport checks passed");
    }
}
