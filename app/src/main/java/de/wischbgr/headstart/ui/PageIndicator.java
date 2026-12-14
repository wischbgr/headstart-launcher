package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** Row of page dots. Page 0 (the dashboard) is drawn as a small rounded square. */
public class PageIndicator extends View {

    private final float density;
    private final Paint inactive = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint active = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int pageCount = 1;
    private float position;

    public PageIndicator(Context context) {
        this(context, null);
    }

    public PageIndicator(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        inactive.setColor(0x66FFFFFF);
        active.setColor(0xFFFFFFFF);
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
            float dist = Math.min(1f, Math.abs(position - i));
            Paint p = dist < 0.5f ? active : inactive;
            float rr = r * (1.35f - 0.35f * dist);
            if (i == 0) {
                canvas.drawRoundRect(cx - rr, cy - rr, cx + rr, cy + rr, rr * 0.4f, rr * 0.4f, p);
            } else {
                canvas.drawCircle(cx, cy, rr, p);
            }
        }
    }
}
