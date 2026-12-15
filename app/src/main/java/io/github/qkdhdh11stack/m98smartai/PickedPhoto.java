package io.github.qkdhdh11stack.m98smartai;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Only for images explicitly picked from the phone. No file writes or network calls. */
final class PickedPhoto {
    final byte[] jpeg;
    final Bitmap preview;
    final int width, height;

    private PickedPhoto(byte[] data, Bitmap display, int w, int h) {
        jpeg = data;
        preview = display;
        width = w;
        height = h;
    }

    static PickedPhoto read(ContentResolver resolver, Uri uri) throws IOException {
        Bitmap image = Build.VERSION.SDK_INT >= 28 ? modern(resolver,uri) : legacy(resolver,uri);
        if (image == null) throw new IOException("사진을 열 수 없어.");
        Bitmap display = null;
        try {
            int w=image.getWidth(), h=image.getHeight();
            // Every attempt uses the same decoded pixels, never a recompressed preview.
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int quality : new int[]{96,92,88}) {
                out.reset();
                if (!image.compress(Bitmap.CompressFormat.JPEG,quality,out)) throw new IOException();
                if (out.size() <= 12_000_000) break;
            }
            if (out.size() > 12_000_000) throw new IOException("사진이 너무 커.");
            byte[] data = out.toByteArray();
            if (!OriginalPhoto.complete(data)) throw new IOException("사진 변환 실패");
            PhotoSizing size = PhotoSizing.forPreview(w,h);
            display = Bitmap.createScaledBitmap(image,size.width,size.height,true);
            return new PickedPhoto(data,display,w,h);
        } finally {
            if (display != image) image.recycle();
        }
    }

    @android.annotation.TargetApi(28)
    private static Bitmap modern(ContentResolver resolver, Uri uri) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri),(decoder,info,source)-> {
            int w=info.getSize().getWidth(), h=info.getSize().getHeight();
            PhotoSizing size=PhotoSizing.forAnalysis(w,h);
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB));
            if (w!=size.width || h!=size.height) decoder.setTargetSize(size.width,size.height);
        });
    }

    private static Bitmap legacy(ContentResolver resolver, Uri uri) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds=true;
        try (InputStream in=resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(in,null,o);
        }
        PhotoSizing size=PhotoSizing.forAnalysis(o.outWidth,o.outHeight);
        int orientation=1;
        if ("image/jpeg".equals(o.outMimeType)) {
            try (InputStream in=resolver.openInputStream(uri)) {
                if (in!=null) orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
            }
        }
        o.inJustDecodeBounds=false;
        o.inSampleSize=1;
        while (o.outWidth/o.inSampleSize>size.width || o.outHeight/o.inSampleSize>size.height)
            o.inSampleSize*=2;
        Bitmap image;
        try (InputStream in=resolver.openInputStream(uri)) {
            image=BitmapFactory.decodeStream(in,null,o);
        }
        if (image==null || orientation<=1 || orientation>8) return image;
        Matrix m=new Matrix();
        switch (orientation) {
            case 2: m.setScale(-1,1); break;
            case 3: m.setRotate(180); break;
            case 4: m.setScale(1,-1); break;
            case 5: m.setRotate(90); m.postScale(-1,1); break;
            case 6: m.setRotate(90); break;
            case 7: m.setRotate(-90); m.postScale(-1,1); break;
            case 8: m.setRotate(-90); break;
        }
        Bitmap upright=Bitmap.createBitmap(image,0,0,image.getWidth(),image.getHeight(),m,true);
        if (image!=upright) image.recycle();
        return upright;
    }
}
