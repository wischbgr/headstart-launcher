package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.R;

/**
 * List dialog for the very low head unit screen: no title and no buttons, just a filter field
 * on top and the list below, using the full screen height (so it stays usable with the
 * keyboard open). The content can be swapped while the dialog stays open (e.g. app list →
 * the app's actions), with a Back handler per level, and a loading state.
 */
public final class PickerDialog {

    public interface IconLoader {
        Drawable load();
    }

    public interface OnPick {
        void onPick(Row row);
    }

    public static final class Row {
        public final String title;
        public final String subtitle;
        public final boolean header;
        public final Object payload;
        final IconLoader iconLoader;
        Drawable icon;

        private Row(String title, String subtitle, boolean header, IconLoader icon, Object payload) {
            this.title = title == null ? "" : title;
            this.subtitle = subtitle;
            this.header = header;
            this.iconLoader = icon;
            this.payload = payload;
        }

        public static Row header(String title) {
            return new Row(title, null, true, null, null);
        }

        public static Row item(String title, String subtitle, IconLoader icon, Object payload) {
            return new Row(title, subtitle, false, icon, payload);
        }
    }

    private final Context context;
    private final AlertDialog dialog;
    private final TextInputLayout filterLayout;
    private final TextInputEditText filter;
    private final ListView list;
    private final ProgressBar progress;
    private Adapter adapter = null;
    private OnPick onPick;
    /** Back handler of the current level; null = Back closes the dialog. */
    private Runnable onBack;

    public PickerDialog(Context context) {
        this.context = context;
        float d = context.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, Math.round(12 * d), 0, 0);
        // Take focus so the filter field (and the keyboard) only open when tapped.
        root.setFocusableInTouchMode(true);

        filterLayout = new TextInputLayout(context, null,
                com.google.android.material.R.attr.textInputOutlinedDenseStyle);
        filterLayout.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);
        filter = new TextInputEditText(filterLayout.getContext());
        filter.setSingleLine(true);
        filter.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        filterLayout.addView(filter);

        // Back arrow left of the filter: same as the Back key (up one level, or close).
        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = new ImageButton(context);
        back.setImageResource(R.drawable.ic_back);
        back.setContentDescription(context.getString(R.string.back));
        android.util.TypedValue tv = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        back.setBackgroundResource(tv.resourceId);
        int bp = Math.round(12 * d);
        back.setPadding(bp, bp, bp, bp);
        back.setOnClickListener(v -> goBack());
        top.addView(back, new LinearLayout.LayoutParams(Math.round(48 * d), Math.round(48 * d)));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        flp.setMarginStart(Math.round(4 * d));
        top.addView(filterLayout, flp);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(Math.round(12 * d), 0, Math.round(24 * d), Math.round(4 * d));
        root.addView(top, tlp);
        filter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (adapter != null) adapter.filter(s.toString());
            }
        });

        FrameLayout body = new FrameLayout(context);
        list = new ListView(context);
        list.setDivider(null);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Row row = adapter.getItem(position);
            // isShowing: ignore the second tap of a double tap after the first one closed us.
            if (!row.header && onPick != null && isShowing()) onPick.onPick(row);
        });
        body.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        progress = new ProgressBar(context);
        body.addView(progress, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int inset = Math.round(8 * d);
        dialog = new MaterialAlertDialogBuilder(context)
                .setView(root)
                .setBackgroundInsetTop(inset)
                .setBackgroundInsetBottom(inset)
                .create();
        dialog.setOnKeyListener((di, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK || onBack == null) return false;
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) goBack();
            return true;
        });
    }

    /** Back key and back arrow: up one level, or close on the top level. */
    private void goBack() {
        if (onBack != null) onBack.run();
        else dialog.cancel();
    }

    public void show() {
        dialog.show();
        if (dialog.getWindow() != null) {
            // Full height: the list gets every pixel, and the dialog doesn't jump while filtering.
            dialog.getWindow().setLayout(dialog.getWindow().getAttributes().width,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void dismiss() {
        dialog.dismiss();
    }

    /** Spinner instead of the list. Back runs onBack (null = close). */
    public void showLoading(String hint, Runnable onBack) {
        this.onBack = onBack;
        this.onPick = null;
        filterLayout.setHint(hint);
        setFilterText("");
        filter.setEnabled(false);
        adapter = new Adapter(context, Collections.emptyList());
        list.setAdapter(adapter);
        list.setVisibility(View.INVISIBLE);
        progress.setVisibility(View.VISIBLE);
    }

    /**
     * Shows a list level.
     *
     * @param filterText initial filter (e.g. restored when coming back to this level)
     * @param position   initial first visible row
     * @param onBack     Back handler of this level; null = Back closes the dialog
     */
    public void showRows(List<Row> rows, String hint, String filterText, int position,
                         OnPick onPick, Runnable onBack) {
        this.onPick = onPick;
        this.onBack = onBack;
        filterLayout.setHint(hint);
        filter.setEnabled(true);
        adapter = new Adapter(context, rows);
        list.setAdapter(adapter);
        setFilterText(filterText);
        adapter.filter(filterText);
        list.setSelection(position);
        progress.setVisibility(View.GONE);
        list.setVisibility(View.VISIBLE);
    }

    public String getFilterText() {
        return filter.getText() == null ? "" : filter.getText().toString();
    }

    public int getFirstVisiblePosition() {
        return list.getFirstVisiblePosition();
    }

    private void setFilterText(String text) {
        Adapter a = adapter;
        adapter = null; // don't filter twice while the text is set
        filter.setText(text);
        adapter = a;
    }

    private static final class Adapter extends BaseAdapter {
        private final Context context;
        private final List<Row> all;
        private final List<Row> visible = new ArrayList<>();

        Adapter(Context context, List<Row> rows) {
            this.context = context;
            this.all = rows;
            visible.addAll(rows);
        }

        /** Keeps rows whose title or subtitle contains the text, plus the headers of their sections. */
        void filter(String text) {
            String q = text.trim().toLowerCase(Locale.ROOT);
            visible.clear();
            Row pendingHeader = null;
            for (Row r : all) {
                if (r.header) {
                    pendingHeader = r;
                    continue;
                }
                boolean match = q.isEmpty()
                        || r.title.toLowerCase(Locale.ROOT).contains(q)
                        || (r.subtitle != null && r.subtitle.toLowerCase(Locale.ROOT).contains(q));
                if (!match) continue;
                if (pendingHeader != null) {
                    visible.add(pendingHeader);
                    pendingHeader = null;
                }
                visible.add(r);
            }
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return visible.size();
        }

        @Override
        public Row getItem(int position) {
            return visible.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return visible.get(position).header ? 0 : 1;
        }

        @Override
        public boolean isEnabled(int position) {
            return !visible.get(position).header;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Row r = visible.get(position);
            if (r.header) {
                TextView tv = convertView != null ? (TextView) convertView
                        : (TextView) LayoutInflater.from(context).inflate(R.layout.item_setting_section, parent, false);
                tv.setText(r.title);
                tv.setPadding(Math.round(24 * context.getResources().getDisplayMetrics().density),
                        tv.getPaddingTop(), tv.getPaddingRight(), tv.getPaddingBottom());
                return tv;
            }
            View v = convertView != null ? convertView
                    : LayoutInflater.from(context).inflate(R.layout.item_pick, parent, false);
            if (r.icon == null && r.iconLoader != null) r.icon = r.iconLoader.load();
            ((ImageView) v.findViewById(R.id.icon)).setImageDrawable(r.icon);
            ((TextView) v.findViewById(R.id.title)).setText(r.title);
            TextView sub = v.findViewById(R.id.subtitle);
            sub.setText(r.subtitle);
            sub.setVisibility(r.subtitle == null || r.subtitle.isEmpty() ? View.GONE : View.VISIBLE);
            return v;
        }
    }
}
