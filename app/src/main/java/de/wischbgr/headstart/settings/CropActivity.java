package de.wischbgr.headstart.settings;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.wischbgr.headstart.HeadstartApp;
import de.wischbgr.headstart.Prefs;
import de.wischbgr.headstart.R;

/**
 * Crops the chosen image to the screen's aspect ratio and saves it at the exact screen
 * resolution, so the launcher can draw it without scaling.
 */
public class CropActivity extends AppCompatActivity {

    private static final String TAG = "CropActivity";
    /** Limit for the decoded source image (longest side), to bound memory. */
    private static final int MAX_DECODE_SIDE = 4096;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private CropView cropView;
    private View progress;
    private Bitmap source;
    private int targetW;
    private int targetH;

    @Override
    @SuppressWarnings("deprecation") // getRealSize: API 29 has no WindowMetrics
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_crop);
        cropView = findViewById(R.id.crop);
        progress = findViewById(R.id.progress);
        findViewById(R.id.btn_cancel).setOnClickListener(v -> finish());
        findViewById(R.id.btn_apply).setOnClickListener(v -> save());

        Point size = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(size);
        // The head unit is landscape; use the long side as width.
        targetW = Math.max(size.x, size.y);
        targetH = Math.min(size.x, size.y);

        Uri uri = getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        progress.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            Bitmap bm = decode(uri);
            main.post(() -> {
                progress.setVisibility(View.GONE);
                if (bm == null) {
                    Toast.makeText(this, R.string.image_load_failed, Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                source = bm;
                cropView.setImage(bm, targetW / (float) targetH);
            });
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    private Bitmap decode(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / sample > MAX_DECODE_SIDE) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bm;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bm = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bm == null) return null;
            int rotation = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    int o = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL);
                    if (o == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
                    else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
                    else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
                }
            } catch (IOException ignored) {
                // no EXIF
            }
            if (rotation != 0) {
                Matrix m = new Matrix();
                m.postRotate(rotation);
                Bitmap rotated = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
                if (rotated != bm) bm.recycle();
                bm = rotated;
            }
            return bm;
        } catch (IOException | SecurityException | OutOfMemoryError e) {
            Log.w(TAG, "Decoding " + uri + " failed", e);
            return null;
        }
    }

    private void save() {
        if (source == null) return;
        RectF crop = cropView.getCropRect();
        progress.setVisibility(View.VISIBLE);
        findViewById(R.id.btn_apply).setEnabled(false);
        executor.execute(() -> {
            boolean ok = writeBackground(crop);
            main.post(() -> {
                if (ok) {
                    HeadstartApp.get().prefs().setBgImageUpdated();
                    finish();
                } else {
                    progress.setVisibility(View.GONE);
                    findViewById(R.id.btn_apply).setEnabled(true);
                    Toast.makeText(this, R.string.image_save_failed, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private boolean writeBackground(RectF crop) {
        Rect src = new Rect(Math.round(crop.left), Math.round(crop.top),
                Math.round(crop.right), Math.round(crop.bottom));
        if (src.width() <= 0 || src.height() <= 0) return false;
        Bitmap region = Bitmap.createBitmap(source, src.left, src.top, src.width(), src.height());
        // Halve in steps first: a single big bilinear downscale would alias.
        while (region.getWidth() > targetW * 2 && region.getHeight() > targetH * 2) {
            Bitmap half = Bitmap.createScaledBitmap(region, region.getWidth() / 2, region.getHeight() / 2, true);
            if (region != source) region.recycle();
            region = half;
        }
        Bitmap out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(region, null, new Rect(0, 0, targetW, targetH),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        File file = Prefs.backgroundFile(this);
        File tmp = new File(file.getPath() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            out.compress(Bitmap.CompressFormat.JPEG, 92, fos);
        } catch (IOException e) {
            Log.e(TAG, "Writing background failed", e);
            return false;
        } finally {
            out.recycle();
        }
        return tmp.renameTo(file);
    }
}
