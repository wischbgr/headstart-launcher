package de.wischbgr.headstart.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.model.DashboardItem;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * A stack: vertical pages, swiped up and down like the Audio stack. Every page is a small
 * {@link DashboardView} of the stack's own size in cells, holding apps, widgets and actions placed
 * freely, exactly like on the dashboard (same cell size, so they look the same).
 *
 * <p>Only the page shown (and, while swiping, its neighbour) is visible; the others are
 * INVISIBLE. While the stack is edited ({@link #setEditing}), the page shown is in edit mode and
 * the stack doesn't swipe: pages are switched with {@link #showPage}.
 */
public final class StackWidgetView extends FrameLayout implements ConfigurableWidget {

    private static final String K_DOTS = "dots";
    private static final String DOTS_RIGHT = "right", DOTS_LEFT = "left", DOTS_HIDDEN = "hidden";
    private static final int EDIT_BACKDROP = 0xF2161616;

    private final DashboardItem stack;
    private final DashboardView.ViewFactory factory;
    private final DashboardView.Listener listener;
    /** Called when another page has been settled on (the item's page changed, to be saved). */
    private final Runnable onPageChanged;
    /** Page views in the order of the stack's pages; each belongs to one page list. */
    private List<DashboardView> pageViews = new ArrayList<>();
    private final Map<List<DashboardItem>, DashboardView> viewOfPage = new IdentityHashMap<>();

    private final float density;
    private final int touchSlop, minFling;
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Where the page dots are: DOTS_RIGHT / DOTS_LEFT / DOTS_HIDDEN. */
    private String dots = DOTS_RIGHT;
    private boolean editing;
    private boolean allowOverlap;

    /** Current position in the pages; fractional while dragging or animating. */
    private float pos;
    private ValueAnimator anim;
    private float downX, downY, dragStartPos;
    private boolean dragging;
    private VelocityTracker velocity;

    public StackWidgetView(Context context, DashboardItem stack, DashboardView.ViewFactory factory,
                           DashboardView.Listener listener, Runnable onPageChanged) {
        super(context);
        this.stack = stack;
        this.factory = factory;
        this.listener = listener;
        this.onPageChanged = onPageChanged;
        density = getResources().getDisplayMetrics().density;
        ViewConfiguration vc = ViewConfiguration.get(context);
        touchSlop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 4;
        setWillNotDraw(false);
        pos = stack.page;
        sync();
    }

    public DashboardItem getStack() {
        return stack;
    }

    /**
     * Brings the page views in line with the stack's pages and their items: views of pages and
     * items that are still there are kept (widgets are not created again).
     */
    public void sync() {
        List<DashboardView> next = new ArrayList<>();
        Map<List<DashboardItem>, DashboardView> keep = new IdentityHashMap<>();
        for (List<DashboardItem> page : stack.pages) {
            DashboardView pv = viewOfPage.get(page);
            if (pv == null) {
                pv = new DashboardView(getContext());
                pv.setListener(listener);
                addView(pv, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            }
            keep.put(page, pv);
            next.add(pv);
        }
        for (Map.Entry<List<DashboardItem>, DashboardView> e : viewOfPage.entrySet()) {
            if (!keep.containsKey(e.getKey())) {
                DashboardView gone = e.getValue();
                gone.setItems(Collections.emptyList(), factory); // its items' views go with it
                removeView(gone);
            }
        }
        viewOfPage.clear();
        viewOfPage.putAll(keep);
        pageViews = next;
        for (int i = 0; i < pageViews.size(); i++) {
            DashboardView pv = pageViews.get(i);
            pv.setGrid(stack.w, stack.h);
            pv.setItems(stack.pages.get(i), factory);
            pv.setAllowOverlap(allowOverlap);
        }
        stack.page = Math.max(0, Math.min(pageViews.size() - 1, stack.page));
        if (anim != null) anim.cancel();
        dragging = false;
        setPos(stack.page);
        updateEditPage();
    }

    /** The view of an item on one of the pages, or null. */
    public View viewFor(long id) {
        for (DashboardView pv : pageViews) {
            View v = pv.viewFor(id);
            if (v != null) return v;
        }
        return null;
    }

    /** Removes the views of matching items; the next {@link #sync} creates them again. */
    public void dropViews(Predicate<DashboardItem> which) {
        for (DashboardView pv : pageViews) pv.dropViews(which);
    }

    /** The page shown. */
    public DashboardView currentPage() {
        return pageViews.get(stack.page);
    }

    public int pageCount() {
        return pageViews.size();
    }

    public void setAllowOverlap(boolean allow) {
        allowOverlap = allow;
        for (DashboardView pv : pageViews) pv.setAllowOverlap(allow);
    }

    /** Edit mode for the page shown: its items can be moved, resized and removed; no swiping. */
    public void setEditing(boolean on) {
        if (editing == on) return;
        editing = on;
        invalidate();
        if (anim != null) anim.cancel();
        dragging = false;
        setPos(stack.page);
        updateEditPage();
    }

    public boolean isEditing() {
        return editing;
    }

    private void updateEditPage() {
        for (int i = 0; i < pageViews.size(); i++) pageViews.get(i).setEditMode(editing && i == stack.page);
    }

    /** Shows page i (animated, the short way round). */
    public void showPage(int i) {
        int n = pageViews.size();
        if (n == 0) return;
        i = ((i % n) + n) % n;
        if (anim != null) anim.cancel();
        dragging = false;
        animateTo(nearest(i));
    }

    // ------------------------------------------------------------------ settings

    @Override
    public List<WidgetSetting> settings() {
        List<WidgetSetting> list = new ArrayList<>();
        Context c = getContext();
        list.add(WidgetSetting.choice(K_DOTS, c.getText(R.string.stack_dots),
                new String[]{DOTS_RIGHT, DOTS_LEFT, DOTS_HIDDEN},
                new CharSequence[]{c.getText(R.string.stack_dots_right), c.getText(R.string.stack_dots_left),
                        c.getText(R.string.stack_dots_hidden)},
                DOTS_RIGHT));
        return list;
    }

    @Override
    public void applySettings(WidgetSettings values) {
        dots = values.choice(K_DOTS);
        invalidate();
    }

    // ------------------------------------------------------------------ positions

    private float nearest(int i) {
        int n = pageViews.size();
        float best = i;
        for (int k = -1; k <= 1; k++) if (Math.abs(i + k * n - pos) < Math.abs(best - pos)) best = i + k * n;
        return best;
    }

    private void setPos(float p) {
        int n = Math.max(1, pageViews.size());
        pos = ((p % n) + n) % n;
        applyPositions();
    }

    private void applyPositions() {
        int n = pageViews.size();
        float h = getHeight();
        for (int i = 0; i < n; i++) {
            float d = i - pos;
            // Wrap into (-n/2, n/2] so the neighbour across the end comes in from the right side.
            while (d > n / 2f) d -= n;
            while (d <= -n / 2f) d += n;
            View pv = pageViews.get(i);
            pv.setVisibility(Math.abs(d) < 1f ? VISIBLE : INVISIBLE);
            pv.setTranslationY(d * h);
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
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (anim == animation) settle();
            }
        });
        anim.start();
    }

    /** Settles on the nearest page and remembers it. */
    private void settle() {
        setPos(Math.round(pos));
        int n = pageViews.size();
        int page = n == 0 ? 0 : Math.round(pos) % n;
        if (page != stack.page) {
            stack.page = page;
            updateEditPage();
            if (onPageChanged != null) onPageChanged.run();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ swipe

    private boolean canSwipe() {
        return !editing && pageViews.size() > 1;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (!canSwipe()) return false;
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
        if (!canSwipe()) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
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
                // Finger up = next page (it comes in from below).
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
                    float target = Math.abs(vy) > minFling ? dragStartPos + (vy < 0 ? 1 : -1) : Math.round(pos);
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
        // While edited: a dark backdrop, so what lies behind the stack on the dashboard doesn't show.
        if (editing) canvas.drawColor(EDIT_BACKDROP);
        super.dispatchDraw(canvas);
        int n = pageViews.size();
        boolean hidden = DOTS_HIDDEN.equals(dots);
        if (n < 2 || (hidden && !editing)) return; // while edited they show (on the right if hidden)
        float r = 2.5f * density;
        float gap = 9 * density;
        float x = DOTS_LEFT.equals(dots) ? 7 * density : getWidth() - 7 * density;
        float y0 = getHeight() / 2f - gap * (n - 1) / 2f;
        float p = ((pos % n) + n) % n;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(i - p);
            d = Math.min(d, n - d);
            float on = Math.max(0, 1 - d);
            dotPaint.setColor((Math.round(0x50 + (0xE6 - 0x50) * on) << 24) | 0xFFFFFF);
            canvas.drawCircle(x, y0 + i * gap, r * (1 + 0.3f * on), dotPaint);
        }
    }
}
