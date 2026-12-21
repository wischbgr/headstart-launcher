package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * Row of page dots. Page 0 (the dashboard) is drawn as a small rounded square. Like the dots of
 * the stacks, the current one fades in and grows as the pages move (no jump half way).
 */
public class PageIndicator extends View {

    private final float density;
    private static final int ALPHA_OFF = 0x66;
    private static final int ALPHA_ON = 0xFF;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int pageCount = 1;
    private float position;

    public PageIndicator(Context context) {
        this(context, null);
    }

    public PageIndicator(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
    }

    public void setPageCount(int count) {
        if (count == pageCount) return;
        pageCount = count;
        requestLayout();
        invalidate();
    }

    public void setPosition(float position) {
        this.position = position;
        invalidate();
    }

    private float spacing() {
        return 14 * density;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = (int) (pageCount * spacing() + getPaddingLeft() + getPaddingRight());
        int h = (int) (16 * density) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = spacing();
        float r = 3 * density;
        float cy = getHeight() / 2f;
        float start = (getWidth() - pageCount * s) / 2f + s / 2f;
        for (int i = 0; i < pageCount; i++) {
            float cx = start + i * s;
            float on = Math.max(0f, 1f - Math.abs(position - i));
            paint.setColor((Math.round(ALPHA_OFF + (ALPHA_ON - ALPHA_OFF) * on) << 24) | 0xFFFFFF);
            float rr = r * (1 + 0.3f * on);
            if (i == 0) {
                canvas.drawRoundRect(cx - rr, cy - rr, cx + rr, cy + rr, rr * 0.4f, rr * 0.4f, paint);
            } else {
                canvas.drawCircle(cx, cy, rr, paint);
            }
        }
    }
}
