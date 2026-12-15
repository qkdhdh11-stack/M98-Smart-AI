package io.github.qkdhdh11stack.m98smartai;

/** Preserve the aspect ratio, including portraits and panoramas. Never enlarge. */
final class PhotoSizing {
    final int width, height;
    private PhotoSizing(int w, int h) { width = w; height = h; }
    static PhotoSizing forAnalysis(int w, int h) {
        return fit(w,h,4096,4096L*3072);
    }
    static PhotoSizing forPreview(int w, int h) {
        return fit(w,h,1600,1600L*1600);
    }
    private static PhotoSizing fit(int w, int h, int edge, long pixels) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("사진 크기 확인 실패");
        double scale = Math.min(1d, Math.min((double) edge / Math.max(w,h),
                Math.sqrt((double)pixels / ((long)w*h))));
        return new PhotoSizing(Math.max(1,(int)Math.round(w*scale)),Math.max(1,(int)Math.round(h*scale)));
    }
}
