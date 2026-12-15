package de.wischbgr.headstart.ziqi;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetStyle;

/**
 * "Audio" super widget: the Radio, Music, Bluetooth music and Media apps cards stacked vertically.
 * Swipe up / down to switch (wraps around). It follows the audio source: when the head unit's
 * source changes, or a media app (Spotify, …) starts playing, it moves to that card; a swipe shows
 * another card until the source changes again.
 */
public class AudioStackView extends FrameLayout implements StyleableWidget, CarLink.Listener {

    /** Head unit source of each card; the media apps card has none (it follows media sessions). */
    private static final int[] SOURCES = {CarKeys.APP_RADIO, CarKeys.APP_MUSIC, CarKeys.APP_BT_MUSIC, -1};
    private static final int MEDIA_APPS = 3;

    private final View[] cards;
    private final float density;
    private final int touchSlop, minFling;
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private WidgetStyle style = WidgetStyle.DEFAULT;

    /** Current position in cards; fractional while dragging or animating. */
    private float pos;
    private ValueAnimator anim;
    private int lastSource = -1;

    private float downX, downY, dragStartPos;
    private boolean dragging;
    private VelocityTracker velocity;

    public AudioStackView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        ViewConfiguration vc = ViewConfiguration.get(context);
        touchSlop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 4;
        MediaAppWidgetView media = new MediaAppWidgetView(context);
        media.setPlayingListener(() -> moveTo(MEDIA_APPS));
        cards = new View[]{new RadioWidgetView(context), new MusicWidgetView(context), new BtMusicWidgetView(context), media};
        for (View c : cards) addView(c, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setWillNotDraw(false);
        applyPositions();
    }

    // ------------------------------------------------------------------ source

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastSource = -1;
        if (CarLink.get().isAvailable()) CarLink.get().addListener(this, CarKeys.CUR_SOURCE, CarLink.TYPE_INT);
    }

    @Override
    protected void onDetachedFromWindow() {
        CarLink.get().removeListener(this);
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    public void onCarData(String key, Object value) {
        int source = value instanceof Integer ? (Integer) value : 0;
        boolean first = lastSource == -1;
        if (source == lastSource) return;
        lastSource = source;
        for (int i = 0; i < SOURCES.length; i++) {
            if (SOURCES[i] != source) continue;
            if (first) setPos(i);
            else moveTo(i);
            return;
        }
    }

    /** Shows card i: at once while hidden, else animated (not while the user drags). */
    private void moveTo(int i) {
        if (!isShown()) setPos(i);
        else if (!dragging) animateTo(nearest(i));
    }

    /** Index i or i ± n, whichever is closest to the current position (short way round). */
    private float nearest(int i) {
        int n = cards.length;
        float best = i;
        for (int k = -1; k <= 1; k++) if (Math.abs(i + k * n - pos) < Math.abs(best - pos)) best = i + k * n;
        return best;
    }

    // ------------------------------------------------------------------ positions

    private void setPos(float p) {
        int n = cards.length;
        pos = ((p % n) + n) % n;
        applyPositions();
    }

    private void applyPositions() {
        int n = cards.length;
        float h = getHeight();
        for (int i = 0; i < n; i++) {
            float d = i - pos;
            // Wrap into (-n/2, n/2] so the neighbour across the end slides in from the right side.
            while (d > n / 2f) d -= n;
            while (d <= -n / 2f) d += n;
            View c = cards[i];
            boolean visible = Math.abs(d) < 1f;
            c.setVisibility(visible ? VISIBLE : INVISIBLE);
            c.setTranslationY(d * h);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        applyPositions();
    }

    private void animateTo(float target) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, target);
        anim.setDuration(Math.min(320, (long) (220 * Math.max(0.5f, Math.abs(target - pos)))));
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            pos = (float) a.getAnimatedValue();
            applyPositions();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (anim == animation) setPos(Math.round(pos));
            }
        });
        anim.start();
    }

    // ------------------------------------------------------------------ swipe

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragging = false;
                trackVelocity(e, true);
                break;
            case MotionEvent.ACTION_MOVE:
                trackVelocity(e, false);
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.2f) {
                    startDrag(e);
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                recycleVelocity();
                break;
            default:
                break;
        }
        return false;
    }

    private void startDrag(MotionEvent e) {
        dragging = true;
        downY = e.getY();
        if (anim != null) anim.cancel();
        dragStartPos = Math.round(pos);
        pos = dragStartPos + (pos - Math.round(pos));
        ViewParent p = getParent();
        if (p != null) p.requestDisallowInterceptTouchEvent(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Nothing under the finger took the touch (e.g. the panel's edge): we may still drag.
                downX = e.getX();
                downY = e.getY();
                trackVelocity(e, true);
                return true;
            case MotionEvent.ACTION_MOVE:
                trackVelocity(e, false);
                if (!dragging) {
                    float dx = e.getX() - downX;
                    float dy = e.getY() - downY;
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.2f) startDrag(e);
                    else return true;
                }
                float h = Math.max(1, getHeight());
                // Finger up = next card (it comes in from below).
                pos = dragStartPos - (e.getY() - downY) / h;
                pos = Math.max(dragStartPos - 1, Math.min(dragStartPos + 1, pos));
                applyPositions();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    trackVelocity(e, false);
                    float vy = 0;
                    if (velocity != null) {
                        velocity.computeCurrentVelocity(1000);
                        vy = velocity.getYVelocity();
                    }
                    float target;
                    if (Math.abs(vy) > minFling) target = dragStartPos + (vy < 0 ? 1 : -1);
                    else target = Math.round(pos);
                    dragging = false;
                    animateTo(target);
                }
                recycleVelocity();
                return true;
            default:
                return true;
        }
    }

    private void trackVelocity(MotionEvent e, boolean reset) {
        if (velocity == null) velocity = VelocityTracker.obtain();
        else if (reset) velocity.clear();
        velocity.addMovement(e);
    }

    private void recycleVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    // ------------------------------------------------------------------ dots

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        int n = cards.length;
        float r = 2.5f * density;
        float gap = 9 * density;
        float x = getWidth() - 7 * density;
        float y0 = getHeight() / 2f - gap * (n - 1) / 2f;
        float p = ((pos % n) + n) % n;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(i - p);
            d = Math.min(d, n - d);
            float on = Math.max(0, 1 - d);
            dotPaint.setColor(style.textColor(Math.round(0x50 + (0xE6 - 0x50) * on)));
            canvas.drawCircle(x, y0 + i * gap, r * (1 + 0.3f * on), dotPaint);
        }
    }

    // ------------------------------------------------------------------ style

    @Override
    public void setWidgetStyle(WidgetStyle style) {
        this.style = style != null ? style : WidgetStyle.DEFAULT;
        for (View c : cards) ((StyleableWidget) c).setWidgetStyle(this.style);
        invalidate();
    }

    @Override
    public boolean hasHeader() {
        return true;
    }

    @Override
    public int defaultBackgroundColor() {
        return ((StyleableWidget) cards[0]).defaultBackgroundColor();
    }
}
