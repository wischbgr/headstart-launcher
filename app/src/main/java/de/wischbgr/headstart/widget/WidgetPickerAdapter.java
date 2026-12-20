package de.wischbgr.headstart.widget;

import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;

import de.wischbgr.headstart.R;

/** List for the "add widget" dialog: built-in widgets first, then all AppWidget providers. */
public final class WidgetPickerAdapter extends BaseAdapter {

    public static final class Entry {
        public final BuiltinWidget builtin;
        public final AppWidgetProviderInfo provider;
        final String title;
        final String subtitle;
        Drawable icon;

        Entry(BuiltinWidget builtin, AppWidgetProviderInfo provider, String title, String subtitle) {
            this.builtin = builtin;
            this.provider = provider;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private final Context context;
    private final List<Entry> entries = new ArrayList<>();
    private final int density;

    public WidgetPickerAdapter(Context context, List<AppWidgetProviderInfo> providers) {
        this(context, providers, kind -> true);
    }

    /** @param offer which of Headstart's own and the plugins' widgets (by kind) are offered */
    public WidgetPickerAdapter(Context context, List<AppWidgetProviderInfo> providers,
                               java.util.function.Predicate<String> offer) {
        this.context = context;
        this.density = context.getResources().getDisplayMetrics().densityDpi;
        float d = context.getResources().getDisplayMetrics().density;
        for (BuiltinWidget w : BuiltinWidgets.all(context)) {
            if (!w.isAvailable(context) || !offer.test(w.kind())) continue;
            entries.add(new Entry(w, null, w.label(context).toString(), w.source(context).toString()));
        }
        PackageManager pm = context.getPackageManager();
        List<Entry> appEntries = new ArrayList<>();
        for (AppWidgetProviderInfo info : providers) {
            String title = info.loadLabel(pm);
            String app;
            try {
                app = pm.getApplicationLabel(pm.getApplicationInfo(info.provider.getPackageName(), 0)).toString();
            } catch (PackageManager.NameNotFoundException e) {
                app = info.provider.getPackageName();
            }
            String size = Math.round(info.minWidth / d) + " × " + Math.round(info.minHeight / d) + " dp";
            appEntries.add(new Entry(null, info, title == null ? app : title, app + " · " + size));
        }
        Collator collator = Collator.getInstance();
        appEntries.sort((a, b) -> {
            int c = collator.compare(a.subtitle, b.subtitle);
            return c != 0 ? c : collator.compare(a.title, b.title);
        });
        entries.addAll(appEntries);
    }

    @Override
    public int getCount() {
        return entries.size();
    }

    @Override
    public Entry getItem(int position) {
        return entries.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View v = convertView != null ? convertView
                : LayoutInflater.from(context).inflate(R.layout.item_pick, parent, false);
        Entry e = entries.get(position);
        if (e.icon == null) {
            e.icon = e.provider != null
                    ? e.provider.loadIcon(context, density)
                    : context.getDrawable(R.drawable.ic_widgets);
        }
        ((ImageView) v.findViewById(R.id.icon)).setImageDrawable(e.icon);
        ((TextView) v.findViewById(R.id.title)).setText(e.title);
        TextView sub = v.findViewById(R.id.subtitle);
        sub.setText(e.subtitle);
        sub.setVisibility(View.VISIBLE);
        return v;
    }
}
