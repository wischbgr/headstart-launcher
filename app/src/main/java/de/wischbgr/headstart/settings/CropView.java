package de.wischbgr.headstart.settings;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/**
 * Shows an image under a fixed crop frame with the screen's aspect ratio. The user pans and
 * pinch-zooms the image; the image always covers the frame completely.
 */
public class CropView extends View {

    private final float density;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint dimPaint = new Paint();
    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thirdsPaint = new Paint();
    private final Matrix matrix = new Matrix();
    private final RectF frame = new RectF();
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector panDetector;

    private Bitmap bitmap;
    private float aspect = 16f / 6f;
    private float scale = 1f;
    private float minScale = 1f;
    private float tx;
    private float ty;

    public CropView(Context context) {
        this(context, null);
    }

    public CropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        dimPaint.setColor(0xB0000000);
        framePaint.setStyle(Paint.Style.STROKE);
        framePaint.setStrokeWidth(2 * density);
        framePaint.setColor(0xFFFFFFFF);
        thirdsPaint.setColor(0x55FFFFFF);
        thirdsPaint.setStrokeWidth(1);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float newScale = Math.max(minScale, Math.min(minScale * 8f, scale * d.getScaleFactor()));
                float f = newScale / scale;
                // Zoom around the gesture focus.
                tx = d.getFocusX() - (d.getFocusX() - tx) * f;
                ty = d.getFocusY() - (d.getFocusY() - ty) * f;
                scale = newScale;
                constrain();
                invalidate();
                return true;
            }
        });
        panDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                tx -= dx;
                ty -= dy;
                constrain();
                invalidate();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                reset();
                return true;
            }
        });
    }

    public void setImage(Bitmap bitmap, float aspect) {
        this.bitmap = bitmap;
        this.aspect = aspect;
        computeFrame();
        reset();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        computeFrame();
        reset();
    }

    private void computeFrame() {
        float margin = 24 * density;
        float aw = getWidth() - 2 * margin;
        float ah = getHeight() - 2 * margin;
        if (aw <= 0 || ah <= 0) return;
        float fw = aw;
        float fh = fw / aspect;
        if (fh > ah) {
            fh = ah;
            fw = fh * aspect;
        }
        float l = (getWidth() - fw) / 2f;
        float t = (getHeight() - fh) / 2f;
        frame.set(l, t, l + fw, t + fh);
    }

    private void reset() {
        if (bitmap == null || frame.isEmpty()) return;
        minScale = Math.max(frame.width() / bitmap.getWidth(), frame.height() / bitmap.getHeight());
        scale = minScale;
        tx = frame.centerX() - bitmap.getWidth() * scale / 2f;
        ty = frame.centerY() - bitmap.getHeight() * scale / 2f;
        constrain();
        invalidate();
    }

    private void constrain() {
        if (bitmap == null) return;
        float w = bitmap.getWidth() * scale;
        float h = bitmap.getHeight() * scale;
        tx = Math.min(frame.left, Math.max(frame.right - w, tx));
        ty = Math.min(frame.top, Math.max(frame.bottom - h, ty));
    }

    /** The selected region in bitmap pixel coordinates. */
    public RectF getCropRect() {
        RectF r = new RectF((frame.left - tx) / scale, (frame.top - ty) / scale,
                (frame.right - tx) / scale, (frame.bottom - ty) / scale);
        if (bitmap != null) {
            r.intersect(0, 0, bitmap.getWidth(), bitmap.getHeight());
        }
        return r;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        boolean a = scaleDetector.onTouchEvent(event);
        boolean b = scaleDetector.isInProgress() || panDetector.onTouchEvent(event);
        return a || b;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null) return;
        matrix.setScale(scale, scale);
        matrix.postTranslate(tx, ty);
        canvas.drawBitmap(bitmap, matrix, bitmapPaint);
        int w = getWidth();
        int h = getHeight();
        canvas.drawRect(0, 0, w, frame.top, dimPaint);
        canvas.drawRect(0, frame.bottom, w, h, dimPaint);
        canvas.drawRect(0, frame.top, frame.left, frame.bottom, dimPaint);
        canvas.drawRect(frame.right, frame.top, w, frame.bottom, dimPaint);
        for (int i = 1; i < 3; i++) {
            float x = frame.left + frame.width() * i / 3f;
            float y = frame.top + frame.height() * i / 3f;
            canvas.drawLine(x, frame.top, x, frame.bottom, thirdsPaint);
            canvas.drawLine(frame.left, y, frame.right, y, thirdsPaint);
        }
        canvas.drawRect(frame, framePaint);
    }
}
