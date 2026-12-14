package de.wischbgr.headstart.model;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.util.DisplayMetrics;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads the launchable apps in the background, sorted alphabetically, and keeps the list
 * current through {@link LauncherApps.Callback}. Listeners are called on the main thread.
 */
public final class AppRepository {

    public interface Listener {
        void onAppsChanged(List<AppEntry> apps);
    }

    public interface RemovalListener {
        void onPackageRemoved(String packageName);
    }

    /** Icons are rendered at this size (dp); big enough for large dashboard tiles. */
    private static final int ICON_SIZE_DP = 128;

    private final Context context;
    private final LauncherApps launcherApps;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<Listener> listeners = new ArrayList<>();
    private final List<RemovalListener> removalListeners = new ArrayList<>();
    /** Only touched on the executor thread. */
    private final Map<String, Bitmap> iconCache = new HashMap<>();
    private final int iconSizePx;
    private final Runnable reloadTask = this::reloadNow;

    private List<AppEntry> apps = Collections.emptyList();
    private Map<String, AppEntry> byKey = Collections.emptyMap();
    private boolean loaded;

    public AppRepository(Context context) {
        this.context = context.getApplicationContext();
        this.launcherApps = context.getSystemService(LauncherApps.class);
        this.iconSizePx = Math.round(ICON_SIZE_DP * context.getResources().getDisplayMetrics().density);
    }

    public void start() {
        launcherApps.registerCallback(callback, main);
        reloadNow();
    }

    public boolean isLoaded() {
        return loaded;
    }

    /** All launchable apps, sorted by label (hidden apps included). */
    public List<AppEntry> getApps() {
        return apps;
    }

    public AppEntry find(String key) {
        return key == null ? null : byKey.get(key);
    }

    public void addListener(Listener l) {
        listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void addRemovalListener(RemovalListener l) {
        removalListeners.add(l);
    }

    public void removeRemovalListener(RemovalListener l) {
        removalListeners.remove(l);
    }

    /** Debounced reload: package broadcasts often come in bursts. */
    public void reload() {
        main.removeCallbacks(reloadTask);
        main.postDelayed(reloadTask, 250);
    }

    private void reloadNow() {
        executor.execute(() -> {
            List<AppEntry> list = query();
            main.post(() -> publish(list));
        });
    }

    private void publish(List<AppEntry> list) {
        Map<String, AppEntry> map = new HashMap<>(list.size() * 2);
        for (AppEntry e : list) map.put(e.key, e);
        apps = Collections.unmodifiableList(list);
        byKey = map;
        loaded = true;
        for (Listener l : new ArrayList<>(listeners)) l.onAppsChanged(apps);
    }

    private void invalidateIcons(String pkg) {
        final String prefix = pkg + "/";
        executor.execute(() -> iconCache.keySet().removeIf(k -> k.startsWith(prefix)));
    }

    /** Runs on the executor thread. */
    private List<AppEntry> query() {
        UserHandle user = Process.myUserHandle();
        List<LauncherActivityInfo> infos = launcherApps.getActivityList(null, user);
        List<AppEntry> out = new ArrayList<>(infos.size());
        String ownPackage = context.getPackageName();
        for (LauncherActivityInfo info : infos) {
            ComponentName cn = info.getComponentName();
            if (cn.getPackageName().equals(ownPackage)) continue;
            String key = cn.flattenToString();
            Bitmap icon = iconCache.get(key);
            if (icon == null) {
                icon = rasterize(info.getIcon(DisplayMetrics.DENSITY_XXHIGH));
                iconCache.put(key, icon);
            }
            CharSequence label = info.getLabel();
            String text = label == null ? cn.getPackageName() : label.toString().trim();
            out.add(new AppEntry(cn, info.getUser(), text, icon, info.getApplicationInfo().flags));
        }
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.SECONDARY);
        out.sort((a, b) -> collator.compare(a.label, b.label));
        return out;
    }

    /**
     * Draws the icon once into a bitmap and converts it to a HARDWARE bitmap, which is uploaded
     * to the GPU right away. Scrolling to a page for the first time then doesn't stall on
     * texture uploads.
     */
    private Bitmap rasterize(Drawable d) {
        Bitmap sw = Bitmap.createBitmap(iconSizePx, iconSizePx, Bitmap.Config.ARGB_8888);
        if (d != null) {
            Canvas c = new Canvas(sw);
            d.setBounds(0, 0, iconSizePx, iconSizePx);
            d.draw(c);
        }
        Bitmap hw = sw.copy(Bitmap.Config.HARDWARE, false);
        if (hw != null) {
            sw.recycle();
            return hw;
        }
        sw.prepareToDraw();
        return sw;
    }

    private final LauncherApps.Callback callback = new LauncherApps.Callback() {
        @Override
        public void onPackageRemoved(String packageName, UserHandle user) {
            invalidateIcons(packageName);
            for (RemovalListener l : new ArrayList<>(removalListeners)) l.onPackageRemoved(packageName);
            reload();
        }

        @Override
        public void onPackageAdded(String packageName, UserHandle user) {
            invalidateIcons(packageName);
            reload();
        }

        @Override
        public void onPackageChanged(String packageName, UserHandle user) {
            invalidateIcons(packageName);
            reload();
        }

        @Override
        public void onPackagesAvailable(String[] packageNames, UserHandle user, boolean replacing) {
            for (String p : packageNames) invalidateIcons(p);
            reload();
        }

        @Override
        public void onPackagesUnavailable(String[] packageNames, UserHandle user, boolean replacing) {
            reload();
        }
    };
}
