package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.wischbgr.headstart.model.DashboardItem;

/**
 * The dashboard: a cols×rows cell grid (48×18 by default) where every item covers a
 * rectangle of whole cells.
 *
 * <p>In normal mode, touches go to the item views (app icons, widgets). In edit mode this
 * view takes every touch itself:
 * <ul>
 *   <li>Tap an item to select it, then drag its body to move it.</li>
 *   <li>Drag an edge or a corner of the selected item to resize it.</li>
 *   <li>Tap the × badge of the selected item to remove it.</li>
 * </ul>
 * A snapped preview shows the target cells, and it turns red when they overlap another item
 * (unless overlapping is allowed). Placements that overlap are rejected (the item goes back to
 * where it was). The item list order is the stacking order (last = on top), also for touches.
 */
public class DashboardView extends ViewGroup {

    public interface Listener {
        /** Position or span of the item changed (already applied to the item). */
        void onItemChanged(DashboardItem item);

        void onItemDeleteRequested(DashboardItem item);

        /** The item's view got a new pixel size (e.g. to update widget size options). */
        void onItemSizeChanged(DashboardItem item, View view, int widthPx, int heightPx);

        /** Edit-mode selection changed; null = nothing selected. */
        void onSelectionChanged(DashboardItem selected);

        /** Outside edit mode: a tap on empty space (no item took it); screen coordinates. */
        default void onEmptyTap(int screenX, int screenY) {
        }
    }

    public interface ViewFactory {
        View create(DashboardItem item);
    }

    private static final long NONE = -1;
    private static final int MODE_NONE = 0;
    private static final int MODE_MOVE = 1;
    private static final int MODE_RESIZE = 2;
    private static final int MODE_DELETE = 3;
    private static final int EDGE_LEFT = 1;
    private static final int EDGE_TOP = 2;
    private static final int EDGE_RIGHT = 4;
    private static final int EDGE_BOTTOM = 8;
    private static final int ACCENT = 0xFF4FC3F7;

    private final float density;
    private final int touchSlop;
    private final Map<Long, View> views = new HashMap<>();
    private final Map<View, DashboardItem> itemOfView = new HashMap<>();
    private final Map<Long, Long> laidOutSizes = new HashMap<>();
    private List<DashboardItem> items = Collections.emptyList();
    private Listener listener;
    private int cols = 48;
    private int rows = 18;

    // Edit mode state
    private boolean editMode;
    private long selectedId = NONE;
    /** In edit mode: an item whose own contents are being edited (a stack); it gets the touches. */
    private long openId = NONE;
    private int mode = MODE_NONE;
    private int resizeEdges;
    private DashboardItem touchItem;
    private float downX;
    private float downY;
    private boolean dragging;
    private boolean ghostVisible;
    private boolean ghostValid;
    private boolean allowOverlap;
    private int ghostX, ghostY, ghostW, ghostH;

    // Drawing
    private final Rect tmpRect = new Rect();
    private final RectF tmpRectF = new RectF();
    private float[] minorLines = new float[0];
    private float[] majorLines = new float[0];
    private final Paint minorPaint = new Paint();
    private final Paint majorPaint = new Paint();
    private final Paint itemFill = new Paint();
    private final Paint itemStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint deleteFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghostOk = new Paint();
    private final Paint ghostBad = new Paint();
    private final Paint ghostText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float badgeRadius;
    private final float handleRadius;
    private final float edgeSlop;

    public DashboardView(Context context) {
        this(context, null);
    }

    public DashboardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setDefaultFocusHighlightEnabled(false); // full-screen container: no grey wash after key presses
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        badgeRadius = 11 * density;
        handleRadius = 5 * density;
        edgeSlop = 14 * density;

        minorPaint.setColor(0x26FFFFFF);
        minorPaint.setStrokeWidth(1);
        majorPaint.setColor(0x4DFFFFFF);
        majorPaint.setStrokeWidth(1);
        itemFill.setColor(0x1FFFFFFF);
        itemStroke.setStyle(Paint.Style.STROKE);
        itemStroke.setStrokeWidth(1.5f * density);
        itemStroke.setColor(0x99FFFFFF);
        selStroke.setStyle(Paint.Style.STROKE);
        selStroke.setStrokeWidth(2.5f * density);
        selStroke.setColor(ACCENT);
        handleFill.setColor(ACCENT);
        deleteFill.setColor(0xFFE53935);
        crossPaint.setColor(0xFFFFFFFF);
        crossPaint.setStrokeWidth(2 * density);
        crossPaint.setStrokeCap(Paint.Cap.ROUND);
        ghostOk.setColor(0x554FC3F7);
        ghostBad.setColor(0x66FF3B30);
        ghostText.setColor(0xFFFFFFFF);
        ghostText.setTextAlign(Paint.Align.CENTER);
        ghostText.setTextSize(14 * density);
        ghostText.setShadowLayer(3 * density, 0, density, 0xC0000000);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public int getCols() {
        return cols;
    }

    public int getRows() {
        return rows;
    }

    public float getCellWidth() {
        return (getMeasuredWidth() - getPaddingLeft() - getPaddingRight()) / (float) cols;
    }

    public float getCellHeight() {
        return (getMeasuredHeight() - getPaddingTop() - getPaddingBottom()) / (float) rows;
    }

    public void setGrid(int cols, int rows) {
        if (cols == this.cols && rows == this.rows) return;
        this.cols = cols;
        this.rows = rows;
        rebuildGridLines();
        requestLayout();
        invalidate();
    }

    /**
     * Syncs the child views with the item list. Views of items that are still present are
     * kept (widget host views are not recreated); missing ones are created by the factory.
     */
    public void setItems(List<DashboardItem> list, ViewFactory factory) {
        items = list;
        Set<Long> ids = new HashSet<>();
        for (DashboardItem it : list) ids.add(it.id);
        Iterator<Map.Entry<Long, View>> iter = views.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<Long, View> e = iter.next();
            if (!ids.contains(e.getKey())) {
                removeView(e.getValue());
                itemOfView.remove(e.getValue());
                laidOutSizes.remove(e.getKey());
                iter.remove();
            }
        }
        for (DashboardItem it : list) {
            View v = views.get(it.id);
            if (v == null) {
                v = factory.create(it);
                views.put(it.id, v);
                addView(v);
            }
            itemOfView.put(v, it);
        }
        applyStackingOrder();
        if (selectedId != NONE && !ids.contains(selectedId)) select(NONE);
        requestLayout();
        invalidate();
    }

    /** Removes the views of matching items; the next {@link #setItems} creates them again. */
    public void dropViews(java.util.function.Predicate<DashboardItem> which) {
        if (items == null) return;
        for (DashboardItem it : items) {
            if (!which.test(it)) continue;
            View v = views.remove(it.id);
            if (v == null) continue;
            removeView(v);
            itemOfView.remove(v);
            laidOutSizes.remove(it.id);
        }
    }

    public View viewFor(long id) {
        return views.get(id);
    }

    public void setSelected(long id) {
        select(id);
        invalidate();
    }

    public DashboardItem getSelectedItem() {
        return findItem(selectedId);
    }

    private void select(long id) {
        if (id == selectedId) return;
        selectedId = id;
        if (listener != null) listener.onSelectionChanged(findItem(id));
    }

    public boolean isEditMode() {
        return editMode;
    }

    /**
     * In edit mode: opens an item for editing its contents (a stack's pages), or closes it again
     * (-1). While one is open, nothing is selected and touches go to the item views, not to us.
     */
    public void setOpenItem(long id) {
        openId = id;
        select(NONE);
        resetGesture();
        invalidate();
    }

    public void setEditMode(boolean on) {
        if (editMode == on) return;
        editMode = on;
        select(NONE);
        resetGesture();
        invalidate();
    }

    // ---------------------------------------------------------------- layout

    private void cellRect(int x, int y, int w, int h, Rect out) {
        float cw = getCellWidth();
        float ch = getCellHeight();
        out.set(getPaddingLeft() + Math.round(x * cw),
                getPaddingTop() + Math.round(y * ch),
                getPaddingLeft() + Math.round((x + w) * cw),
                getPaddingTop() + Math.round((y + h) * ch));
    }

    private void cellRect(DashboardItem it, Rect out) {
        cellRect(it.x, it.y, it.w, it.h, out);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
        for (DashboardItem it : items) {
            View v = views.get(it.id);
            if (v == null) continue;
            cellRect(it, tmpRect);
            v.measure(MeasureSpec.makeMeasureSpec(tmpRect.width(), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(tmpRect.height(), MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (DashboardItem it : items) {
            View v = views.get(it.id);
            if (v == null) continue;
            cellRect(it, tmpRect);
            v.layout(tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom);
            long packed = ((long) tmpRect.width() << 32) | (tmpRect.height() & 0xFFFFFFFFL);
            Long old = laidOutSizes.put(it.id, packed);
            if ((old == null || old != packed) && listener != null) {
                listener.onItemSizeChanged(it, v, tmpRect.width(), tmpRect.height());
            }
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        rebuildGridLines();
    }

    private void rebuildGridLines() {
        int w = getMeasuredWidth();
        int h = getMeasuredHeight();
        if (w == 0 || h == 0) return;
        float cw = getCellWidth();
        float ch = getCellHeight();
        float left = getPaddingLeft();
        float top = getPaddingTop();
        float right = w - getPaddingRight();
        float bottom = h - getPaddingBottom();
        int majorCount = cols / 6 + rows / 6 + 4;
        int minorCount = cols + rows + 2;
        float[] major = new float[majorCount * 4];
        float[] minor = new float[minorCount * 4];
        int mi = 0;
        int ni = 0;
        for (int i = 0; i <= cols; i++) {
            float x = left + i * cw;
            if (i % 6 == 0 || i == cols) {
                if (mi + 4 > major.length) continue;
                major[mi++] = x; major[mi++] = top; major[mi++] = x; major[mi++] = bottom;
            } else {
                minor[ni++] = x; minor[ni++] = top; minor[ni++] = x; minor[ni++] = bottom;
            }
        }
        for (int j = 0; j <= rows; j++) {
            float y = top + j * ch;
            if (j % 6 == 0 || j == rows) {
                if (mi + 4 > major.length) continue;
                major[mi++] = left; major[mi++] = y; major[mi++] = right; major[mi++] = y;
            } else {
                minor[ni++] = left; minor[ni++] = y; minor[ni++] = right; minor[ni++] = y;
            }
        }
        majorLines = java.util.Arrays.copyOf(major, mi);
        minorLines = java.util.Arrays.copyOf(minor, ni);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (editMode) {
            canvas.drawLines(minorLines, minorPaint);
            canvas.drawLines(majorLines, majorPaint);
            for (DashboardItem it : items) {
                cellRect(it, tmpRect);
                canvas.drawRect(tmpRect, itemFill);
            }
        }
        super.dispatchDraw(canvas);
        if (!editMode) return;

        DashboardItem selected = null;
        for (DashboardItem it : items) {
            // An open item (a stack being edited) covers what lies behind it: no outlines on it.
            if (openId != NONE) break;
            if (it.id == selectedId) {
                selected = it;
                continue;
            }
            cellRect(it, tmpRect);
            tmpRectF.set(tmpRect);
            tmpRectF.inset(density, density);
            canvas.drawRoundRect(tmpRectF, 4 * density, 4 * density, itemStroke);
        }

        if (ghostVisible) {
            cellRect(ghostX, ghostY, ghostW, ghostH, tmpRect);
            canvas.drawRect(tmpRect, ghostValid ? ghostOk : ghostBad);
            String label = ghostW + " × " + ghostH;
            canvas.drawText(label, tmpRect.exactCenterX(),
                    tmpRect.exactCenterY() - (ghostText.ascent() + ghostText.descent()) / 2f, ghostText);
        }

        if (selected != null) {
            cellRect(selected, tmpRect);
            View v = views.get(selected.id);
            if (v != null && mode == MODE_MOVE) {
                tmpRect.offset(Math.round(v.getTranslationX()), Math.round(v.getTranslationY()));
            }
            tmpRectF.set(tmpRect);
            canvas.drawRoundRect(tmpRectF, 4 * density, 4 * density, selStroke);
            // Resize handles: 4 corners + 4 edge midpoints.
            float cx = tmpRectF.centerX();
            float cy = tmpRectF.centerY();
            float[] hx = {tmpRectF.left, cx, tmpRectF.right, tmpRectF.right, tmpRectF.right, cx, tmpRectF.left, tmpRectF.left};
            float[] hy = {tmpRectF.top, tmpRectF.top, tmpRectF.top, cy, tmpRectF.bottom, tmpRectF.bottom, tmpRectF.bottom, cy};
            for (int i = 0; i < hx.length; i++) canvas.drawCircle(hx[i], hy[i], handleRadius, handleFill);
            // Delete badge.
            float[] badge = badgeCenter(tmpRect);
            canvas.drawCircle(badge[0], badge[1], badgeRadius, deleteFill);
            float c = badgeRadius * 0.4f;
            canvas.drawLine(badge[0] - c, badge[1] - c, badge[0] + c, badge[1] + c, crossPaint);
            canvas.drawLine(badge[0] - c, badge[1] + c, badge[0] + c, badge[1] - c, crossPaint);
        }
    }

    /** Badge sits just outside the top-right corner, kept inside this view. */
    private float[] badgeCenter(Rect r) {
        float off = 6 * density;
        float x = Math.min(r.right + off, getWidth() - badgeRadius);
        float y = Math.max(r.top - off, badgeRadius);
        return new float[]{x, y};
    }

    // ---------------------------------------------------------------- touch (edit mode)

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return editMode && openId == NONE;
    }

    /** Outside edit mode only taps on empty space reach us; they are reported, e.g. for the wallpaper. */
    private float emptyDownX, emptyDownY;

    private boolean emptyTouch(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                emptyDownX = ev.getRawX();
                emptyDownY = ev.getRawY();
                return true;
            case MotionEvent.ACTION_UP:
                if (Math.hypot(ev.getRawX() - emptyDownX, ev.getRawY() - emptyDownY) < touchSlop) {
                    listener.onEmptyTap(Math.round(ev.getRawX()), Math.round(ev.getRawY()));
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!editMode) return listener != null && emptyTouch(ev);
        if (openId != NONE) return false;
        float x = ev.getX();
        float y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                handleDown(x, y);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                handleMove(x, y);
                return true;
            case MotionEvent.ACTION_UP:
                handleUp(x, y);
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (touchItem != null) settle(views.get(touchItem.id));
                resetGesture();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void handleDown(float x, float y) {
        downX = x;
        downY = y;
        dragging = false;
        mode = MODE_NONE;
        touchItem = null;
        resizeEdges = 0;

        DashboardItem sel = findItem(selectedId);
        if (sel != null) {
            cellRect(sel, tmpRect);
            float[] badge = badgeCenter(tmpRect);
            if (Math.hypot(x - badge[0], y - badge[1]) <= badgeRadius + 8 * density) {
                mode = MODE_DELETE;
                touchItem = sel;
                return;
            }
            int edges = hitEdges(tmpRect, x, y);
            if (edges != 0) {
                mode = MODE_RESIZE;
                resizeEdges = edges;
                touchItem = sel;
                return;
            }
        }
        DashboardItem hit = itemAt(x, y);
        if (hit != null) {
            select(hit.id);
            touchItem = hit;
            mode = MODE_MOVE;
        } else {
            select(NONE);
        }
    }

    private int hitEdges(Rect r, float x, float y) {
        float s = edgeSlop;
        boolean inY = y >= r.top - s && y <= r.bottom + s;
        boolean inX = x >= r.left - s && x <= r.right + s;
        int edges = 0;
        float dl = Math.abs(x - r.left);
        float dr = Math.abs(x - r.right);
        float dt = Math.abs(y - r.top);
        float db = Math.abs(y - r.bottom);
        if (inY && dl <= s && dl <= dr) edges |= EDGE_LEFT;
        else if (inY && dr <= s) edges |= EDGE_RIGHT;
        if (inX && dt <= s && dt <= db) edges |= EDGE_TOP;
        else if (inX && db <= s) edges |= EDGE_BOTTOM;
        return edges;
    }

    private void handleMove(float x, float y) {
        DashboardItem it = touchItem;
        if (it == null || (mode != MODE_MOVE && mode != MODE_RESIZE)) return;
        float dx = x - downX;
        float dy = y - downY;
        if (!dragging) {
            if (Math.hypot(dx, dy) < touchSlop) return;
            dragging = true;
        }
        float cw = getCellWidth();
        float ch = getCellHeight();
        if (mode == MODE_MOVE) {
            View v = views.get(it.id);
            if (v != null) {
                v.setTranslationX(dx);
                v.setTranslationY(dy);
            }
            ghostW = it.w;
            ghostH = it.h;
            ghostX = clamp(it.x + Math.round(dx / cw), 0, cols - it.w);
            ghostY = clamp(it.y + Math.round(dy / ch), 0, rows - it.h);
        } else {
            int l = it.x, t = it.y, r = it.x + it.w, b = it.y + it.h;
            int dcx = Math.round(dx / cw);
            int dcy = Math.round(dy / ch);
            if ((resizeEdges & EDGE_LEFT) != 0) l = clamp(l + dcx, 0, r - 1);
            if ((resizeEdges & EDGE_RIGHT) != 0) r = clamp(r + dcx, l + 1, cols);
            if ((resizeEdges & EDGE_TOP) != 0) t = clamp(t + dcy, 0, b - 1);
            if ((resizeEdges & EDGE_BOTTOM) != 0) b = clamp(b + dcy, t + 1, rows);
            ghostX = l;
            ghostY = t;
            ghostW = r - l;
            ghostH = b - t;
        }
        ghostVisible = true;
        ghostValid = isFree(ghostX, ghostY, ghostW, ghostH, it);
        invalidate();
    }

    private void handleUp(float x, float y) {
        DashboardItem it = touchItem;
        if (mode == MODE_DELETE && it != null) {
            cellRect(it, tmpRect);
            float[] badge = badgeCenter(tmpRect);
            if (Math.hypot(x - badge[0], y - badge[1]) <= badgeRadius + 12 * density && listener != null) {
                listener.onItemDeleteRequested(it);
            }
        } else if ((mode == MODE_MOVE || mode == MODE_RESIZE) && dragging && it != null) {
            commit(it);
        }
        resetGesture();
        invalidate();
    }

    private void commit(DashboardItem it) {
        View v = views.get(it.id);
        boolean changed = ghostX != it.x || ghostY != it.y || ghostW != it.w || ghostH != it.h;
        if (ghostValid && changed) {
            cellRect(it, tmpRect);
            float visLeft = tmpRect.left + (v != null ? v.getTranslationX() : 0);
            float visTop = tmpRect.top + (v != null ? v.getTranslationY() : 0);
            it.x = ghostX;
            it.y = ghostY;
            it.w = ghostW;
            it.h = ghostH;
            cellRect(it, tmpRect);
            if (v != null) {
                // Keep the view where the finger left it, then let it glide into its cell.
                v.setTranslationX(visLeft - tmpRect.left);
                v.setTranslationY(visTop - tmpRect.top);
                settle(v);
            }
            requestLayout();
            if (listener != null) listener.onItemChanged(it);
        } else {
            settle(v);
        }
    }

    private void settle(View v) {
        if (v == null) return;
        v.animate().translationX(0).translationY(0).setDuration(180)
                .setInterpolator(new DecelerateInterpolator())
                .setUpdateListener(a -> invalidate())
                .withEndAction(() -> v.animate().setUpdateListener(null))
                .start();
    }

    private void resetGesture() {
        mode = MODE_NONE;
        touchItem = null;
        dragging = false;
        ghostVisible = false;
        resizeEdges = 0;
    }

    /** Allows items to overlap when moved or resized. */
    public void setAllowOverlap(boolean allow) {
        allowOverlap = allow;
    }

    /** Reorders the child views to the item list order (no detach, widgets stay as they are). */
    public void applyStackingOrder() {
        boolean inOrder = true;
        int i = 0;
        for (DashboardItem it : items) {
            View v = views.get(it.id);
            if (v == null) continue;
            if (i >= getChildCount() || getChildAt(i) != v) {
                inOrder = false;
                break;
            }
            i++;
        }
        if (inOrder) return;
        for (DashboardItem it : items) {
            View v = views.get(it.id);
            if (v != null) v.bringToFront();
        }
        invalidate();
    }

    private boolean isFree(int x, int y, int w, int h, DashboardItem exclude) {
        if (allowOverlap) return true;
        for (DashboardItem it : items) {
            if (it != exclude && it.overlaps(x, y, w, h)) return false;
        }
        return true;
    }

    private DashboardItem findItem(long id) {
        if (id == NONE) return null;
        for (DashboardItem it : items) if (it.id == id) return it;
        return null;
    }

    /** Topmost item under the point (children are walked in reverse drawing order). */
    private DashboardItem itemAt(float x, float y) {
        for (int i = getChildCount() - 1; i >= 0; i--) {
            DashboardItem it = itemOfView.get(getChildAt(i));
            if (it == null) continue;
            cellRect(it, tmpRect);
            if (tmpRect.contains((int) x, (int) y)) return it;
        }
        return null;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
