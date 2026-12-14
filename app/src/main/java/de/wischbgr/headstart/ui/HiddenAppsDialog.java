package de.wischbgr.headstart.ui;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import de.wischbgr.headstart.model.AppEntry;

/**
 * The "Hidden Apps" folder: a nearly full screen dialog with a vertically scrolling grid of the
 * hidden apps, in the same panels (style, columns, row height) as the app drawer. No buttons, to
 * leave the low screen to the grid: Back or a tap outside closes it.
 */
public final class HiddenAppsDialog {

    public interface Callbacks {
        void onLaunch(AppEntry entry, View source);

        void onLongPress(AppEntry entry, View source);
    }

    private final AlertDialog dialog;
    private final Adapter adapter;
    private final GridLayoutManager layoutManager;

    /**
     * @param cols        grid columns (as in the drawer)
     * @param cellHeight  row height in px (as in the drawer)
     * @param panelStyle  {@link de.wischbgr.headstart.Prefs} drawer style
     */
    public HiddenAppsDialog(Context context, String title, int cols, int cellHeight, String panelStyle,
                            Callbacks callbacks) {
        float d = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        titleView.setPadding(Math.round(24 * d), Math.round(14 * d), Math.round(24 * d), Math.round(4 * d));
        root.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        RecyclerView grid = new RecyclerView(context);
        grid.setDefaultFocusHighlightEnabled(false);
        int pad = Math.round(10 * d);
        grid.setPadding(pad, 0, pad, pad);
        grid.setClipToPadding(false);
        layoutManager = new GridLayoutManager(context, Math.max(1, cols));
        grid.setLayoutManager(layoutManager);
        adapter = new Adapter(cellHeight, panelStyle, callbacks);
        grid.setAdapter(adapter);
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int inset = Math.round(12 * d);
        dialog = new MaterialAlertDialogBuilder(context)
                .setView(root)
                .setBackgroundInsetTop(inset)
                .setBackgroundInsetBottom(inset)
                .create();
    }

    public void setApps(List<AppEntry> apps) {
        adapter.setApps(apps);
    }

    public void setPanelStyle(String style) {
        adapter.setStyle(style);
    }

    public void show() {
        dialog.show();
        if (dialog.getWindow() != null) {
            int screenW = dialog.getContext().getResources().getDisplayMetrics().widthPixels;
            dialog.getWindow().setLayout(Math.round(screenW * 0.92f), ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void dismiss() {
        dialog.dismiss();
    }

    public void setOnDismissListener(Runnable r) {
        dialog.setOnDismissListener(di -> r.run());
    }

    private static final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final int cellHeight;
        private final Callbacks callbacks;
        private String style;
        private List<AppEntry> apps = new ArrayList<>();

        Adapter(int cellHeight, String style, Callbacks callbacks) {
            this.cellHeight = cellHeight;
            this.style = style;
            this.callbacks = callbacks;
        }

        @android.annotation.SuppressLint("NotifyDataSetChanged")
        void setApps(List<AppEntry> apps) {
            this.apps = new ArrayList<>(apps);
            notifyDataSetChanged();
        }

        @android.annotation.SuppressLint("NotifyDataSetChanged")
        void setStyle(String style) {
            this.style = style;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            AppPanelView v = new AppPanelView(parent.getContext());
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cellHeight));
            return new RecyclerView.ViewHolder(v) {
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            AppPanelView v = (AppPanelView) holder.itemView;
            AppEntry e = apps.get(position);
            v.bind(e, style);
            v.setOnClickListener(x -> callbacks.onLaunch(e, v));
            v.setOnLongClickListener(x -> {
                callbacks.onLongPress(e, v);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return apps.size();
        }
    }
}
