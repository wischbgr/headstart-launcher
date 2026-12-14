package de.wischbgr.headstart.ui;

import android.annotation.SuppressLint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Collections;
import java.util.List;

import de.wischbgr.headstart.model.AppEntry;

/**
 * Pages for the ViewPager2: page 0 is the dashboard, followed by as many app drawer pages as
 * the (alphabetically sorted) app list needs.
 *
 * <p>The dashboard page is a single long-lived view, created by the activity. Its holder just
 * hosts it, so widget views are never recreated while paging.
 */
public final class PagesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_DASHBOARD = 0;
    private static final int TYPE_APPS = 1;

    private final View dashboardPage;
    private final AppsPageView.IconBinder binder;
    private final int[] pagePadding;
    private List<AppEntry> apps = Collections.emptyList();
    private int cols = 1;
    private int rows = 1;

    /** @param pagePadding left, top, right, bottom padding (px) for drawer pages */
    public PagesAdapter(View dashboardPage, AppsPageView.IconBinder binder, int[] pagePadding) {
        this.dashboardPage = dashboardPage;
        this.binder = binder;
        this.pagePadding = pagePadding;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setData(List<AppEntry> apps, int cols, int rows) {
        this.apps = apps;
        this.cols = Math.max(1, cols);
        this.rows = Math.max(1, rows);
        notifyDataSetChanged();
    }

    private int perPage() {
        return cols * rows;
    }

    public int appPageCount() {
        return Math.max(1, (apps.size() + perPage() - 1) / perPage());
    }

    @Override
    public int getItemCount() {
        return 1 + appPageCount();
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? TYPE_DASHBOARD : TYPE_APPS;
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v;
        if (viewType == TYPE_DASHBOARD) {
            v = new FrameLayout(parent.getContext());
        } else {
            AppsPageView page = new AppsPageView(parent.getContext());
            page.setPadding(pagePadding[0], pagePadding[1], pagePadding[2], pagePadding[3]);
            v = page;
        }
        v.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return new RecyclerView.ViewHolder(v) {
        };
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (position == 0) {
            FrameLayout container = (FrameLayout) holder.itemView;
            if (dashboardPage.getParent() != container) {
                if (dashboardPage.getParent() instanceof ViewGroup) {
                    ((ViewGroup) dashboardPage.getParent()).removeView(dashboardPage);
                }
                container.addView(dashboardPage, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } else {
            int start = (position - 1) * perPage();
            int end = Math.min(apps.size(), start + perPage());
            List<AppEntry> slice = start < end ? apps.subList(start, end) : Collections.emptyList();
            ((AppsPageView) holder.itemView).bind(slice, cols, rows, binder);
        }
    }
}
