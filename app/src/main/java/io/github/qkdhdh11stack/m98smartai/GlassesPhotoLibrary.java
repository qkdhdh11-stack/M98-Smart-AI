package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/** Private on-device gallery of completed JPEGs; no uploads and no storage permission. */
final class GlassesPhotoLibrary {
    private static final int MAX_IMAGE_BYTES = 12_000_000;
    private final File directory;

    GlassesPhotoLibrary(Context context) {
        directory = new File(context.getFilesDir(), "glasses_photos");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IllegalStateException("사진 보관함 폴더 생성 실패");
        }
    }

    synchronized String save(byte[] jpeg) throws Exception {
        return save(jpeg, false);
    }

    synchronized String save(byte[] jpeg, boolean requireNew) throws Exception {
        if (jpeg == null || jpeg.length < 20 || jpeg.length > MAX_IMAGE_BYTES ||
                (jpeg[0] & 255) != 0xff || (jpeg[1] & 255) != 0xd8)
            throw new IllegalArgumentException("JPEG 파일이 올바르지 않아");
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
        if (!OriginalPhoto.complete(jpeg) || !OriginalPhoto.fullSize(bounds.outWidth, bounds.outHeight))
            throw new IllegalStateException("3200×2400 원본만 저장할 수 있어.");
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(jpeg);
        StringBuilder id = new StringBuilder();
        for (int i = 0; i < 10; ++i)
            id.append(String.format(Locale.US, "%02x", hash[i] & 255));
        String filename = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
                .format(new Date()) + "_" + id + ".jpg";
        // Only duplicate detection needs to precede the write. Avoid sorting the gallery.
        File[] old = directory.listFiles(file -> file.getName().endsWith("_" + id + ".jpg"));
        if (old == null) throw new java.io.IOException("사진첩 확인 실패");
        for (File existing : old) {
            if (existing.getName().endsWith("_" + id + ".jpg")) {
                if (requireNew) throw new IllegalStateException("이미 받은 사진이야. 새 원본을 확인해 줘.");
                return existing.getName();
            }
        }
        File tmp = File.createTempFile("incoming_", ".tmp", directory);
        try {
            try (FileOutputStream stream = new FileOutputStream(tmp)) {
                stream.write(jpeg);
                stream.getFD().sync();
            }
            File output = new File(directory, filename);
            if (!tmp.renameTo(output)) throw new IllegalStateException("사진 파일 저장 실패");
            return filename;
        } finally {
            if (tmp.exists()) tmp.delete();
        }
    }

    synchronized File[] list() {
        File[] files = directory.listFiles(f -> f.isFile() &&
                f.getName().matches("\\d{8}_\\d{6}_\\d{3}_[a-f0-9]{20}\\.jpg"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return files;
    }

    /** Only the user's explicit confirmation may permanently delete a saved original. */
    synchronized boolean delete(String name) {
        if (name == null ||
                !name.matches("\\d{8}_\\d{6}_\\d{3}_[a-f0-9]{20}\\.jpg")) return false;
        File photo = new File(directory, name);
        return photo.isFile() && photo.delete();
    }

    synchronized byte[] read(String name) throws Exception {
        if (name == null || !name.matches("\\d{8}_\\d{6}_\\d{3}_[a-f0-9]{20}\\.jpg"))
            throw new IllegalArgumentException("사진 이름 오류");
        File f = new File(directory, name);
        if (!f.isFile() || f.length() > MAX_IMAGE_BYTES) throw new IllegalArgumentException("사진 없음");
        byte[] out = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int off = 0, count;
            while (off < out.length && (count = in.read(out, off, out.length - off)) != -1)
                off += count;
            if (off != out.length) throw new IllegalStateException("사진 읽기 오류");
        }
        return out;
    }
}
