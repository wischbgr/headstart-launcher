package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * While a stack is edited: dims everything but the stack, and keeps touches away from the rest of
 * the dashboard. Touches on the stack go through to it; a tap anywhere else ends the editing.
 */
public final class StackEditScrim extends View {

    private final Paint dim = new Paint();
    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF hole = new RectF();
    private final int[] loc = new int[2];
    private final int[] own = new int[2];
    private final int touchSlop;
    private View target;
    private Runnable onTapOutside;
    private float downX, downY;

    public StackEditScrim(Context context) {
        this(context, null);
    }

    public StackEditScrim(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        dim.setColor(0xB3000000);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(2 * density);
        frame.setColor(0xFF4FC3F7);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setVisibility(GONE);
    }

    /** Shows the scrim around this view; null hides it. */
    public void show(View target, Runnable onTapOutside) {
        this.target = target;
        this.onTapOutside = onTapOutside;
        setVisibility(target != null ? VISIBLE : GONE);
        invalidate();
    }

    private void updateHole() {
        hole.setEmpty();
        if (target == null) return;
        target.getLocationInWindow(loc);
        getLocationInWindow(own);
        float l = loc[0] - own[0];
        float t = loc[1] - own[1];
        hole.set(l, t, l + target.getWidth(), t + target.getHeight());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        updateHole();
        int w = getWidth();
        int h = getHeight();
        canvas.drawRect(0, 0, w, hole.top, dim);
        canvas.drawRect(0, hole.bottom, w, h, dim);
        canvas.drawRect(0, hole.top, hole.left, hole.bottom, dim);
        canvas.drawRect(hole.right, hole.top, w, hole.bottom, dim);
        if (!hole.isEmpty()) canvas.drawRect(hole, frame);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            updateHole();
            // On the stack: not ours, the dashboard below gets it.
            if (hole.contains(e.getX(), e.getY())) return false;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                return true;
            case MotionEvent.ACTION_UP:
                if (Math.hypot(e.getX() - downX, e.getY() - downY) < touchSlop && onTapOutside != null) {
                    onTapOutside.run();
                }
                return true;
            default:
                return true;
        }
    }
}
