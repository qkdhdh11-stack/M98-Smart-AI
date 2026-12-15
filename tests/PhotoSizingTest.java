package io.github.qkdhdh11stack.m98smartai;

public final class PhotoSizingTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        for (int[] p : new int[][]{{4032,3024,4032,3024},{3024,4032,3024,4032},
                {4000,3000,4000,3000},{3200,2400,3200,2400},{8064,6048,4096,3072},
                {16320,12240,4096,3072},{10000,1000,4096,410},{640,480,640,480}}) {
            PhotoSizing a = PhotoSizing.forAnalysis(p[0],p[1]);
            check(a.width==p[2] && a.height==p[3]);
            PhotoSizing preview=PhotoSizing.forPreview(a.width,a.height);
            check(preview.width<=a.width && preview.height<=a.height && Math.max(preview.width,preview.height)<=1600);
        }
        for (int i=1;i<=20000;i++) {
            int h=1+((i*7919)%20000);
            PhotoSizing a=PhotoSizing.forAnalysis(i,h);
            check(a.width>0 && a.height>0 && a.width<=i && a.height<=h);
            check(Math.max(a.width,a.height)<=4096 && (long)a.width*a.height<=4096L*3072+4096);
            check(Math.abs((long)a.width*h-(long)a.height*i)<=Math.max(i,h));
        }
        try { PhotoSizing.forAnalysis(0,20); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { }
        System.out.println("12/50/200 MP, portrait, landscape, panorama, small image, invalid bounds and 20000 aspect ratios passed");
    }
}
