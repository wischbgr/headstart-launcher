package de.wischbgr.headstart.widget;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;

import de.wischbgr.headstart.BuildConfig;

/**
 * Widget view that keeps slow or broken widgets from stalling or crashing the launcher.
 *
 * <p><b>Off the UI thread.</b> This view manages the widget content itself instead of leaving it
 * to {@link AppWidgetHostView}: every update is inflated ({@link RemoteViews#apply}) and then
 * measured and laid out on a background thread, at exactly the size and position the content
 * will have here. The finished tree is swapped in on the UI thread, where measure and layout are
 * then skipped (same specs, nothing dirty). Measuring was the expensive part: Spotify's widget
 * takes 150-600 ms on the head unit. Collection widgets (an AdapterView fed by a
 * RemoteViewsService) can't be touched off the UI thread; they are detected and updated on the
 * UI thread with {@link RemoteViews#reapply} as AppWidgetHostView would.
 *
 * <p><b>Rate limit.</b> Updates are applied at most every {@link #MIN_INTERVAL_MS}, more rarely
 * for expensive widgets: {@link #COST_FACTOR} times the UI-thread cost of the last update, or
 * twice its background cost, up to {@link #MAX_INTERVAL_MS}. Only one background build runs per
 * widget. In between only the newest RemoteViews is kept: the system always sends the widget's
 * full state (partial updates are merged on its side), so nothing is lost.
 *
 * <p><b>Hold.</b> While {@link #setUpdatesHeld held} (pages swiping, drawer shown) updates are
 * only stored.
 *
 * <p><b>Containment.</b> Exceptions while inflating, measuring, laying out, drawing or handling
 * touches (e.g. "Canvas: trying to draw too large bitmap") show the widget's error view instead
 * of crashing the launcher (which, as the home app, would crash again on every restart).
 */
public final class SafeWidgetView extends AppWidgetHostView {

    private static final String TAG = "SafeWidgetView";
    static final long MIN_INTERVAL_MS = 100;
    static final long MAX_INTERVAL_MS = 2000;
    static final int COST_FACTOR = 10;

    private static boolean held;
    /** Views with an update that arrived while held. */
    private static final Set<SafeWidgetView> waiting = new LinkedHashSet<>();

    private final Executor executor;

    /** The widget content we show (null: nothing yet). */
    private View content;
    private int contentLayoutId;
    /**
     * The previous content, detached (double buffering): the next update is reapplied onto it in
     * the background instead of inflating a new tree. Only touched by the background thread
     * while an update is in flight.
     */
    private View spare;
    private int spareLayoutId;
    /** The widget has a collection view: inflate and update it on the UI thread only. */
    private boolean uiThreadOnly;
    /** Bumped for every update and size change; background results of older ones are dropped. */
    private int generation;
    private boolean inFlight;

    private long lastApply;
    private RemoteViews pending;
    private boolean hasPending;
    private boolean pendingPosted;
    /** UI-thread time spent on this widget since the last apply. */
    private long costNs;
    /** Background time of the last update. */
    private long bgCostNs;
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

    public SafeWidgetView(Context context, Executor executor) {
        super(context);
        this.executor = executor;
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

    // ------------------------------------------------------------------ update scheduling

    @Override
    public void updateAppWidget(RemoteViews remoteViews) {
        pending = remoteViews;
        hasPending = true;
        if (lastApply == 0 && !inFlight) {
            // First content (called from AppWidgetHost.createView): start right away.
            applyPendingNow();
            return;
        }
        if (held) {
            waiting.add(this);
            return;
        }
        schedule();
    }

    private void schedule() {
        if (!hasPending || pendingPosted || inFlight) return;
        long wait = lastApply + intervalMs - SystemClock.uptimeMillis();
        if (wait <= 0) {
            applyPendingNow();
        } else {
            pendingPosted = true;
            postDelayed(applyPending, wait);
        }
    }

    private void applyPendingNow() {
        if (!hasPending || inFlight) return;
        if (held && lastApply != 0) {
            waiting.add(this);
            return;
        }
        RemoteViews v = pending;
        pending = null;
        hasPending = false;
        apply(v);
    }

    private void apply(RemoteViews rv) {
        if (lastApply != 0) updateInterval();
        lastApply = SystemClock.uptimeMillis();
        int gen = ++generation;
        long t0 = System.nanoTime();
        try {
            if (rv == null) {
                // Provider changed or no content yet: the provider's initial layout.
                setContent(getDefaultView(), 0);
            } else if (uiThreadOnly) {
                applyOnUiThread(rv);
            } else {
                applyInBackground(rv, gen);
            }
        } catch (RuntimeException e) {
            fail("update", e);
        }
        costNs += System.nanoTime() - t0;
    }

    /** Like AppWidgetHostView: reapply on the same layout, else inflate. */
    private void applyOnUiThread(RemoteViews rv) {
        if (content != null && !broken && rv.getLayoutId() == contentLayoutId) {
            rv.reapply(getContext(), content);
            broken = false;
        } else {
            setContent(rv.apply(getContext(), this), rv.getLayoutId());
        }
    }

    private void applyInBackground(RemoteViews rv, int gen) {
        inFlight = true;
        Context ctx = getContext();
        // Reuse the detached previous tree if it has the same layout (like AppWidgetHostView's
        // reapply, which is much cheaper than inflating: no XML, no class lookups).
        View reuse = spare != null && spareLayoutId == rv.getLayoutId() ? spare : null;
        spare = null;
        executor.execute(() -> {
            long t0 = System.nanoTime();
            View v = null;
            try {
                if (reuse != null) {
                    try {
                        rv.reapply(ctx, reuse);
                        v = reuse;
                    } catch (RuntimeException e) {
                        Log.d(TAG, "Widget " + getAppWidgetId() + ": reapply failed, inflating: " + e);
                    }
                }
                if (v == null) v = rv.apply(ctx, this);
            } catch (RuntimeException e) {
                // Some actions want the UI thread (e.g. collection adapters): do it there from now on.
                long bg = System.nanoTime() - t0;
                post(() -> {
                    bgCostNs = bg;
                    finishInFlight();
                    if (gen != generation) return;
                    Log.i(TAG, "Widget " + getAppWidgetId() + " (" + providerName()
                            + ") can't be inflated off the UI thread, using the UI thread: " + e);
                    uiThreadOnly = true;
                    try {
                        applyOnUiThread(rv);
                    } catch (RuntimeException e2) {
                        fail("update", e2);
                    }
                });
                return;
            }
            long inflated = System.nanoTime();
            View result = v;
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Widget " + getAppWidgetId() + ": " + (v == reuse ? "reapplied" : "inflated")
                        + " layout 0x" + Integer.toHexString(rv.getLayoutId()));
            }
            post(() -> premeasure(result, rv.getLayoutId(), gen, inflated - t0));
        });
    }

    /** UI thread: reads our size, then measures + lays out the new content in the background. */
    private void premeasure(View v, int layoutId, int gen, long inflateNs) {
        // Order matters below: show the result (which makes the old tree the spare) before
        // finishInFlight() may start the next update, so that one can reuse the spare.
        if (gen != generation) {
            keepAsSpare(v, layoutId);
            bgCostNs = inflateNs;
            finishInFlight();
            return;
        }
        if (findAdapterView(v)) {
            // Collection adapters run on the UI thread; don't touch this tree in the background.
            uiThreadOnly = true;
            bgCostNs = inflateNs;
            setContent(v, layoutId);
            finishInFlight();
            return;
        }
        int pw = getWidth(), ph = getHeight();
        if (pw <= 0 || ph <= 0) {
            // Not laid out yet: attach it, it gets measured here like any view.
            bgCostNs = inflateNs;
            setContent(v, layoutId);
            finishInFlight();
            return;
        }
        LayoutParams lp = contentParams(v);
        int pl = getPaddingLeft(), pt = getPaddingTop(), pr = getPaddingRight(), pb = getPaddingBottom();
        // The specs and position FrameLayout will use (single child, gravity CENTER, see prepareView).
        int wSpec = ViewGroup.getChildMeasureSpec(MeasureSpec.makeMeasureSpec(pw, MeasureSpec.EXACTLY),
                pl + pr + lp.leftMargin + lp.rightMargin, lp.width);
        int hSpec = ViewGroup.getChildMeasureSpec(MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY),
                pt + pb + lp.topMargin + lp.bottomMargin, lp.height);
        executor.execute(() -> {
            long t0 = System.nanoTime();
            RuntimeException error = null;
            try {
                v.measure(wSpec, hSpec);
                int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
                int left = pl + (pw - pl - pr - cw) / 2 + lp.leftMargin - lp.rightMargin;
                int top = pt + (ph - pt - pb - ch) / 2 + lp.topMargin - lp.bottomMargin;
                v.layout(left, top, left + cw, top + ch);
            } catch (RuntimeException e) {
                error = e;
            }
            long measureNs = System.nanoTime() - t0;
            long bg = inflateNs + measureNs;
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Widget " + getAppWidgetId() + " background: apply " + inflateNs / 1_000_000
                        + " ms, measure+layout " + measureNs / 1_000_000 + " ms");
            }
            RuntimeException err = error;
            post(() -> {
                bgCostNs = bg;
                if (gen != generation) {
                    keepAsSpare(v, layoutId);
                } else if (err != null) {
                    fail("measure", err);
                } else {
                    // If our size changed meanwhile the content is simply measured again here.
                    setContent(v, layoutId);
                }
                finishInFlight();
            });
        });
    }

    /** A result that won't be shown can still serve as the tree for the next reapply. */
    private void keepAsSpare(View v, int layoutId) {
        if (v != null && v != content && v.getParent() == null && layoutId != 0 && !uiThreadOnly) {
            spare = v;
            spareLayoutId = layoutId;
        }
    }

    private void finishInFlight() {
        inFlight = false;
        if (hasPending) {
            if (held) waiting.add(this);
            else schedule();
        }
    }

    private static LayoutParams contentParams(View v) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        LayoutParams lp = p instanceof LayoutParams ? (LayoutParams) p
                : p != null ? new LayoutParams(p) : new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.CENTER;
        v.setLayoutParams(lp);
        return lp;
    }

    private static boolean findAdapterView(View v) {
        if (v instanceof AdapterView) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (findAdapterView(g.getChildAt(i))) return true;
            }
        }
        return false;
    }

    private void setContent(View v, int layoutId) {
        broken = false;
        if (v == content && v.getParent() == this) return;
        View old = content;
        int oldLayoutId = contentLayoutId;
        removeAllViews();
        content = v;
        contentLayoutId = layoutId;
        if (v != null) addView(v, contentParams(v));
        // Keep the old tree for the next update (not for collection widgets: their adapters
        // belong to the UI thread; not the default/error view: layout id 0).
        if (old != v) keepAsSpare(old, oldLayoutId);
    }

    /** Folds the cost of the previous update into the interval. */
    private void updateInterval() {
        double cost = costNs / 1e6;
        costNs = 0;
        avgCostMs = avgCostMs < 0 ? cost : avgCostMs * 0.7 + cost * 0.3;
        double bgMs = bgCostNs / 1e6;
        long interval = Math.max(MIN_INTERVAL_MS, Math.min(MAX_INTERVAL_MS,
                Math.round(Math.max(avgCostMs * COST_FACTOR, bgMs * 2))));
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Widget " + getAppWidgetId() + " update: "
                    + String.format(Locale.ROOT, "%.1f ms UI thread, %.0f ms background", cost, bgMs));
        }
        if (interval >= intervalMs * 2 || interval * 2 <= intervalMs) {
            Log.i(TAG, "Widget " + getAppWidgetId() + " (" + providerName() + ") costs "
                    + String.format(Locale.ROOT, "%.1f ms UI thread, %.0f ms background", avgCostMs, bgMs)
                    + " per update: interval " + intervalMs + " -> " + interval + " ms");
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
        long ns = System.nanoTime() - t0;
        costNs += ns;
        if (BuildConfig.DEBUG && ns > 16_000_000) {
            Log.d(TAG, "Widget " + getAppWidgetId() + " (" + providerName() + ") measure took " + ns / 1_000_000 + " ms");
        }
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
            if (!broken) return; // a newer update replaced it meanwhile
            removeAllViews();
            content = null;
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
