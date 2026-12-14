package de.wischbgr.headstart.settings;

import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.List;
import java.util.Set;

import de.wischbgr.headstart.HeadstartApp;
import de.wischbgr.headstart.Prefs;
import de.wischbgr.headstart.R;
import de.wischbgr.headstart.model.AppEntry;

/** Choose which apps are hidden from the app drawer. */
public class HiddenAppsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_hidden_apps);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        Prefs prefs = HeadstartApp.get().prefs();
        List<AppEntry> apps = HeadstartApp.get().apps().getApps();
        Set<String> hidden = prefs.getHiddenApps();

        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new RecyclerView.Adapter<Holder>() {
            @NonNull
            @Override
            public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                return new Holder(LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_app_check, parent, false));
            }

            @Override
            public void onBindViewHolder(@NonNull Holder h, int position) {
                AppEntry e = apps.get(position);
                h.icon.setImageDrawable(new BitmapDrawable(getResources(), e.icon));
                h.label.setText(e.label);
                h.check.setOnCheckedChangeListener(null);
                h.check.setChecked(hidden.contains(e.key));
                h.check.setOnCheckedChangeListener((b, checked) -> {
                    if (checked) hidden.add(e.key); else hidden.remove(e.key);
                    prefs.setHidden(e.key, checked);
                });
                h.itemView.setOnClickListener(v -> h.check.toggle());
            }

            @Override
            public int getItemCount() {
                return apps.size();
            }
        });
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView label;
        final CheckBox check;

        Holder(View v) {
            super(v);
            icon = v.findViewById(R.id.icon);
            label = v.findViewById(R.id.title);
            check = v.findViewById(R.id.check);
        }
    }
}
