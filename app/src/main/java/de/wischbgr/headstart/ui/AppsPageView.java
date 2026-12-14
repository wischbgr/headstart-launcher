package de.wischbgr.headstart.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import java.util.List;

import de.wischbgr.headstart.model.AppEntry;

/**
 * One page of the app drawer: a fixed cols×rows grid of {@link AppPanelView}s, optionally ending
 * with the "Hidden Apps" folder (last page only).
 */
public class AppsPageView extends ViewGroup {

    public interface IconBinder {
        void bind(AppPanelView view, AppEntry entry);

        void bindFolder(AppPanelView view);
    }

    private int cols = 1;
    private int rows = 1;

    public AppsPageView(Context context) {
        this(context, null);
    }

    public AppsPageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setDefaultFocusHighlightEnabled(false); // full-page container: no grey wash after key presses
    }

    public void bind(List<AppEntry> apps, boolean withFolder, int cols, int rows, IconBinder binder) {
        boolean gridChanged = this.cols != cols || this.rows != rows;
        this.cols = cols;
        this.rows = rows;
        int n = apps.size() + (withFolder ? 1 : 0);
        while (getChildCount() < n) addView(new AppPanelView(getContext()));
        while (getChildCount() > n) removeViewAt(getChildCount() - 1);
        for (int i = 0; i < apps.size(); i++) binder.bind((AppPanelView) getChildAt(i), apps.get(i));
        if (withFolder) binder.bindFolder((AppPanelView) getChildAt(apps.size()));
        if (gridChanged) requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
        int cw = (w - getPaddingLeft() - getPaddingRight()) / cols;
        int ch = (h - getPaddingTop() - getPaddingBottom()) / rows;
        int ws = MeasureSpec.makeMeasureSpec(Math.max(cw, 0), MeasureSpec.EXACTLY);
        int hs = MeasureSpec.makeMeasureSpec(Math.max(ch, 0), MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(ws, hs);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int cw = (getWidth() - getPaddingLeft() - getPaddingRight()) / cols;
        int ch = (getHeight() - getPaddingTop() - getPaddingBottom()) / rows;
        // Centre the grid horizontally if the division left some pixels over.
        int offX = getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight() - cw * cols) / 2;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int col = i % cols;
            int row = i / cols;
            int left = offX + col * cw;
            int top = getPaddingTop() + row * ch;
            v.layout(left, top, left + cw, top + ch);
        }
    }
}
