package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.R;

/**
 * List dialog with section headers and an optional filter field (for long lists such as the
 * hundreds of activities some apps export). Icons are loaded lazily, row by row.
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

    private PickerDialog() {
    }

    public static AlertDialog show(Context context, String title, List<Row> rows, boolean withFilter, OnPick onPick) {
        float d = context.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        // Take focus so the filter field (and the keyboard) only open when tapped.
        root.setFocusableInTouchMode(true);

        Adapter adapter = new Adapter(context, rows);
        ListView list = new ListView(context);
        list.setAdapter(adapter);
        list.setDivider(null);

        if (withFilter) {
            TextInputLayout til = new TextInputLayout(context, null,
                    com.google.android.material.R.attr.textInputOutlinedDenseStyle);
            til.setHint(R.string.filter);
            til.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);
            TextInputEditText field = new TextInputEditText(til.getContext());
            field.setSingleLine(true);
            field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            til.addView(field);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Math.round(24 * d), 0, Math.round(24 * d), Math.round(4 * d));
            root.addView(til, lp);
            field.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    adapter.filter(s.toString());
                }
            });
        }
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setView(root)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            Row row = adapter.getItem(position);
            if (row.header) return;
            dialog.dismiss();
            onPick.onPick(row);
        });
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.show();
        return dialog;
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
