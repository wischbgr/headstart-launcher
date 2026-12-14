package de.wischbgr.headstart.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Draws a bitmap scaled to cover its bounds (center crop). The background image is cropped to
 * the exact screen size already; this only matters if the window size differs.
 */
public final class CenterCropDrawable extends Drawable {

    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();

    public CenterCropDrawable(Bitmap bitmap) {
        this.bitmap = bitmap;
    }

    @Override
    protected void onBoundsChange(Rect b) {
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        if (b.width() == 0 || b.height() == 0) return;
        float scale = Math.max(b.width() / (float) bw, b.height() / (float) bh);
        int sw = Math.round(b.width() / scale);
        int sh = Math.round(b.height() / scale);
        int sx = (bw - sw) / 2;
        int sy = (bh - sh) / 2;
        src.set(sx, sy, sx + sw, sy + sh);
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.drawBitmap(bitmap, src, getBounds(), paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
