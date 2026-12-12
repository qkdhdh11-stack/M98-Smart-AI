package io.github.qkdhdh11stack.m98smartai;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import java.io.ByteArrayOutputStream;

/**
 * Gentle document/object photo preprocessing for Gemini Vision, not generative upscaling.
 * The caller retains the original JPEG; this makes a separate transient copy only.
 */
final class PhotoEnhancer {
    private PhotoEnhancer() {}

    static byte[] prepareForAnalysis(byte[] source) throws Exception {
        if (source == null || source.length < 20)
            throw new IllegalArgumentException("사진 없음");
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(source, 0, source.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
                bounds.outWidth > 6000 || bounds.outHeight > 6000)
            throw new IllegalArgumentException("지원하지 않는 사진 해상도");
        int sample = 1;
        while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280)
            sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap input = BitmapFactory.decodeByteArray(source, 0, source.length, opts);
        if (input == null) throw new IllegalArgumentException("사진을 해석할 수 없음");
        Bitmap corrected = null;
        try {
            corrected = Bitmap.createBitmap(input.getWidth(), input.getHeight(),
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(corrected);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            // Small neutral tonal correction, no invented details or synthetic text.
            ColorMatrix matrix = new ColorMatrix(new float[]{
                1.05f, 0, 0, 0, -4,
                0, 1.05f, 0, 0, -4,
                0, 0, 1.05f, 0, -4,
                0, 0, 0, 1, 0
            });
            paint.setColorFilter(new ColorMatrixColorFilter(matrix));
            canvas.drawBitmap(input, 0, 0, paint);

            int w = corrected.getWidth(), h = corrected.getHeight();
            int[] pixels = new int[w * h];
            corrected.getPixels(pixels, 0, w, 0, 0, w, h);
            int[] sharpened = pixels.clone();
            // Very mild 4-neighbour unsharp mask; keep edges natural.
            for (int y = 1; y < h - 1; y++) {
                int start = y * w;
                for (int x = 1; x < w - 1; x++) {
                    int i = start + x, c = pixels[i];
                    int u = pixels[i - w], d = pixels[i + w],
                            l = pixels[i - 1], r = pixels[i + 1];
                    int rr = clip(Math.round(1.20f * ((c >> 16) & 255)
                            - .05f * (((u >> 16) & 255) + ((d >> 16) & 255)
                            + ((l >> 16) & 255) + ((r >> 16) & 255))));
                    int gg = clip(Math.round(1.20f * ((c >> 8) & 255)
                            - .05f * (((u >> 8) & 255) + ((d >> 8) & 255)
                            + ((l >> 8) & 255) + ((r >> 8) & 255))));
                    int bb = clip(Math.round(1.20f * (c & 255)
                            - .05f * ((u & 255) + (d & 255)
                            + (l & 255) + (r & 255))));
                    sharpened[i] = (c & 0xff000000) | (rr << 16) | (gg << 8) | bb;
                }
            }
            corrected.setPixels(sharpened, 0, w, 0, 0, w, h);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int quality : new int[]{88, 76, 65}) {
                out.reset();
                corrected.compress(Bitmap.CompressFormat.JPEG, quality, out);
                if (out.size() <= 1_500_000) return out.toByteArray();
            }
            throw new IllegalArgumentException("분석 사진이 최대 크기를 초과함");
        } finally {
            if (corrected != null) corrected.recycle();
            input.recycle();
        }
    }

    private static int clip(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
