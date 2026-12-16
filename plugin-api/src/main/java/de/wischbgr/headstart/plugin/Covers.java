package de.wischbgr.headstart.plugin;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.View;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads cover art in the background, from a plain file path or a
 * content: / file: / android.resource: URI (no web URLs: Headstart has no internet permission).
 * Shared by Headstart's media cards and plugins (plugin API 8).
 */
public final class Covers {

    public interface Result {
        /** On the main thread; null if it couldn't be read. */
        void onCover(Bitmap bitmap);
    }

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "covers");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /**
     * Decoded at a power-of-two fraction (cheap, while decoding) that still covers the card's larger
     * side, so a huge image file doesn't fill the memory.
     */
    public static void load(View view, String source, Result result) {
        Context app = view.getContext().getApplicationContext();
        android.util.DisplayMetrics dm = view.getResources().getDisplayMetrics();
        int side = Math.max(view.getWidth(), view.getHeight());
        int maxPx = side > 0 ? side : Math.max(dm.widthPixels, dm.heightPixels);
        EXEC.execute(() -> {
            Bitmap bm = decode(app, source, maxPx);
            view.post(() -> result.onCover(bm));
        });
    }

    public static boolean supported(String source) {
        if (source == null || source.isEmpty()) return false;
        if (source.startsWith("/")) return true;
        String scheme = Uri.parse(source).getScheme();
        return "content".equals(scheme) || "file".equals(scheme) || "android.resource".equals(scheme);
    }

    private static InputStream open(Context c, String source) throws IOException {
        if (source.startsWith("/")) return new FileInputStream(source);
        return c.getContentResolver().openInputStream(Uri.parse(source));
    }

    private static Bitmap decode(Context c, String source, int max) {
        if (!supported(source)) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = open(c, source)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (o.outWidth / (sample * 2) >= max && o.outHeight / (sample * 2) >= max) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap bm;
            try (InputStream in = open(c, source)) {
                bm = in == null ? null : BitmapFactory.decodeStream(in, null, o);
            }
            return bm;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    private Covers() {
    }
}
