package de.wischbgr.headstart.widget;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Widget view that protects the launcher from slow or broken widgets.
 * <ul>
 * <li>Layouts are inflated on a background executor (set by {@link SafeWidgetHost}); only the
 * finished view tree is attached on the UI thread.</li>
 * <li>Updates are rate limited per widget, by cost: the UI-thread time the widget's last update
 * took (measure + layout + draw) times {@link #COST_FACTOR}, at least {@link #MIN_INTERVAL_MS} and
 * at most {@link #MAX_INTERVAL_MS}. So a widget can use about 10 % of the UI thread at most; cheap
 * widgets stay at 10 updates/s. In between only the newest RemoteViews is kept: the system always
 * sends the widget's full state (partial updates are merged on its side), so nothing is lost.</li>
 * <li>While updates are held ({@link #setUpdatesHeld}, e.g. while pages are swiped or the app
 * drawer is shown) updates are only stored and applied once released.</li>
 * <li>Exceptions while measuring, laying out, drawing or handling touches (e.g. "Canvas: trying
 * to draw too large bitmap") are caught and the widget shows its error view instead of crashing
 * the launcher (which, as the home app, would crash again on every restart).</li>
 * </ul>
 * All of this runs on the UI thread.
 */
public final class SafeWidgetView extends AppWidgetHostView {

    private static final String TAG = "SafeWidgetView";
    static final long MIN_INTERVAL_MS = 100;
    static final long MAX_INTERVAL_MS = 2000;
    static final int COST_FACTOR = 10;

    private static boolean held;
    /** Views with an update that arrived while held. */
    private static final Set<SafeWidgetView> waiting = new LinkedHashSet<>();

    private long lastApply;
    private RemoteViews pending;
    private boolean hasPending;
    private boolean pendingPosted;
    /** UI-thread time spent on this widget since the last apply. */
    private long costNs;
    /** Smoothed cost per update. */
    private double avgCostMs = -1;
    private long intervalMs = MIN_INTERVAL_MS;
    /** Set when the widget threw; its content is replaced by the error view. */
    private boolean broken;
    /** Only the first failure of a widget is logged with its stack trace. */
    private int failures;

    private final Runnable applyPending = () -> {
        pendingPosted = false;
        applyPendingNow();
    };

    public SafeWidgetView(Context context) {
        super(context);
    }

    /**
     * Holds back widget updates (true) or applies what arrived meanwhile (false). Use it while the
     * widgets aren't visible or the UI is animating.
     */
    public static void setUpdatesHeld(boolean hold) {
        if (held == hold) return;
        held = hold;
        if (!hold) {
            List<SafeWidgetView> views = new ArrayList<>(waiting);
            waiting.clear();
            for (SafeWidgetView v : views) v.schedule();
        }
    }

    @Override
    public void updateAppWidget(RemoteViews remoteViews) {
        if (lastApply == 0) {
            // First content (called from AppWidgetHost.createView): show it right away.
            apply(remoteViews);
            return;
        }
        pending = remoteViews;
        hasPending = true;
        if (held) {
            waiting.add(this);
            return;
        }
        schedule();
    }

    private void schedule() {
        if (!hasPending || pendingPosted) return;
        long wait = lastApply + intervalMs - SystemClock.uptimeMillis();
        if (wait <= 0) {
            applyPendingNow();
        } else {
            pendingPosted = true;
            postDelayed(applyPending, wait);
        }
    }

    private void applyPendingNow() {
        if (!hasPending) return;
        if (held) {
            waiting.add(this);
            return;
        }
        RemoteViews v = pending;
        pending = null;
        hasPending = false;
        apply(v);
    }

    private void apply(RemoteViews remoteViews) {
        if (lastApply != 0) updateInterval();
        lastApply = SystemClock.uptimeMillis();
        broken = false;
        long t0 = System.nanoTime();
        try {
            super.updateAppWidget(remoteViews);
        } catch (RuntimeException e) {
            fail("update", e);
        }
        costNs += System.nanoTime() - t0;
    }

    /** Folds the UI-thread cost of the previous update into the interval. */
    private void updateInterval() {
        double cost = costNs / 1e6;
        costNs = 0;
        avgCostMs = avgCostMs < 0 ? cost : avgCostMs * 0.7 + cost * 0.3;
        long interval = Math.max(MIN_INTERVAL_MS, Math.min(MAX_INTERVAL_MS, Math.round(avgCostMs * COST_FACTOR)));
        if (interval >= intervalMs * 2 || interval * 2 <= intervalMs) {
            Log.i(TAG, "Widget " + getAppWidgetId() + " (" + providerName() + ") costs "
                    + String.format(java.util.Locale.ROOT, "%.1f", avgCostMs) + " ms per update: interval "
                    + intervalMs + " -> " + interval + " ms");
        }
        intervalMs = interval;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (hasPending && !held) schedule();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // Keep the newest state; it is applied when attached again.
        removeCallbacks(applyPending);
        pendingPosted = false;
        waiting.remove(this);
    }

    /** Current minimum time between two updates of this widget. */
    public long getUpdateIntervalMs() {
        return intervalMs;
    }

    // ------------------------------------------------------------------ cost + containment

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        long t0 = System.nanoTime();
        try {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        } catch (RuntimeException e) {
            setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), getDefaultSize(0, heightMeasureSpec));
            fail("measure", e);
        }
        costNs += System.nanoTime() - t0;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        long t0 = System.nanoTime();
        try {
            super.onLayout(changed, left, top, right, bottom);
        } catch (RuntimeException e) {
            fail("layout", e);
        }
        costNs += System.nanoTime() - t0;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        long t0 = System.nanoTime();
        int save = canvas.getSaveCount();
        try {
            super.dispatchDraw(canvas);
        } catch (RuntimeException e) {
            canvas.restoreToCount(save);
            fail("draw", e);
        }
        costNs += System.nanoTime() - t0;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        try {
            return super.dispatchTouchEvent(ev);
        } catch (RuntimeException e) {
            fail("touch", e);
            return true;
        }
    }

    /** Replaces the widget's content with the error view (posted: we may be inside a traversal). */
    private void fail(String phase, RuntimeException e) {
        if (broken) return;
        broken = true;
        String msg = "Widget " + getAppWidgetId() + " (" + providerName() + ") failed in " + phase;
        if (failures++ == 0) Log.w(TAG, msg, e);
        else Log.w(TAG, msg + " again (" + failures + "x): " + e);
        post(() -> {
            removeAllViews();
            View error = getErrorView();
            addView(error, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        });
    }

    private String providerName() {
        return getAppWidgetInfo() != null ? getAppWidgetInfo().provider.flattenToShortString() : "?";
    }

    /** True while the widget shows the error view because it threw. */
    public boolean isBroken() {
        return broken;
    }
}
