package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.drawable.BitmapDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.model.AppEntry;

/** Simple icon + label list, used by the "add app" dialog. */
public final class AppPickerAdapter extends BaseAdapter {

    private final Context context;
    private final List<AppEntry> apps;

    public AppPickerAdapter(Context context, List<AppEntry> apps) {
        this.context = context;
        this.apps = apps;
    }

    @Override
    public int getCount() {
        return apps.size();
    }

    @Override
    public AppEntry getItem(int position) {
        return apps.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View v = convertView != null ? convertView
                : LayoutInflater.from(context).inflate(R.layout.item_pick, parent, false);
        AppEntry e = apps.get(position);
        ((ImageView) v.findViewById(R.id.icon)).setImageDrawable(new BitmapDrawable(context.getResources(), e.icon));
        ((TextView) v.findViewById(R.id.title)).setText(e.label);
        v.findViewById(R.id.subtitle).setVisibility(View.GONE);
        return v;
    }
}
