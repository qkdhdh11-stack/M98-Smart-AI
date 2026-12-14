package io.github.qkdhdh11stack.m98smartai;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

/** Decode only a complete checked M98 JPEG. The preview is distinct from the file. */
final class BleJpegAssembler {
    static final class Result {
        final byte[] jpeg;
        final Bitmap bitmap;
        final int width, height;
        Result(byte[] jpeg, Bitmap bitmap, int width, int height) {
            this.jpeg = jpeg;
            this.bitmap = bitmap;
            this.width = width;
            this.height = height;
        }
    }
    private final M98PhotoFrames frames = new M98PhotoFrames();

    synchronized void reset() { frames.reset(); }

    synchronized Result accept(byte[] packet) {
        byte[] jpeg = frames.receive(packet);
        if (jpeg == null) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
        int width = options.outWidth, height = options.outHeight;
        if (width < 1 || height < 1 || width > 4096 || height > 4096) return null;
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(width, height) / options.inSampleSize > 1280) options.inSampleSize *= 2;
        Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
        return bitmap == null ? null : new Result(jpeg, bitmap, width, height);
    }
}
