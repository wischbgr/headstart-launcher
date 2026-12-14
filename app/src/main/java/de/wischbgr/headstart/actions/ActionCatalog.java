package de.wischbgr.headstart.actions;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.os.Process;
import android.util.Log;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the actions apps offer. Three kinds:
 * <ul>
 *   <li>launcher shortcuts (manifest + dynamic, via LauncherApps; needs us to be the home app),</li>
 *   <li>"create shortcut" activities (ACTION_CREATE_SHORTCUT, the app builds the shortcut),</li>
 *   <li>exported activities we are allowed to start (also of packages without a launcher icon).</li>
 * </ul>
 * All methods block: call them off the main thread.
 */
public final class ActionCatalog {

    private static final String TAG = "ActionCatalog";

    /** One package with at least one action. Activity labels are only loaded in {@link #entriesFor}. */
    public static final class App {
        public final String packageName;
        public final String label;
        public final boolean hasLauncherIcon;
        final List<ShortcutInfo> shortcuts;
        final List<ActivityInfo> creators;
        final List<ActivityInfo> activities;

        App(String packageName, String label, boolean hasLauncherIcon,
            List<ShortcutInfo> shortcuts, List<ActivityInfo> creators, List<ActivityInfo> activities) {
            this.packageName = packageName;
            this.label = label;
            this.hasLauncherIcon = hasLauncherIcon;
            this.shortcuts = shortcuts;
            this.creators = creators;
            this.activities = activities;
        }

        public int shortcutCount() {
            return shortcuts.size();
        }

        public int creatorCount() {
            return creators.size();
        }

        public int activityCount() {
            return activities.size();
        }
    }

    public static final class Entry {
        public static final int KIND_SHORTCUT = 0;
        public static final int KIND_CREATOR = 1;
        public static final int KIND_ACTIVITY = 2;

        public final int kind;
        public final String label;
        /** Shortened class name for activities, null otherwise. */
        public final String detail;
        public final ShortcutInfo shortcut;
        public final ActivityInfo activity;

        Entry(int kind, String label, String detail, ShortcutInfo shortcut, ActivityInfo activity) {
            this.kind = kind;
            this.label = label;
            this.detail = detail;
            this.shortcut = shortcut;
            this.activity = activity;
        }
    }

    private final Context context;
    private final PackageManager pm;
    private final LauncherApps launcherApps;

    public ActionCatalog(Context context) {
        this.context = context.getApplicationContext();
        this.pm = context.getPackageManager();
        this.launcherApps = context.getSystemService(LauncherApps.class);
    }

    /** False if we are not the default home app: then launcher shortcuts can't be read. */
    public boolean canReadShortcuts() {
        try {
            return launcherApps.hasShortcutHostPermission();
        } catch (RuntimeException e) {
            return false;
        }
    }

    public List<App> loadApps() {
        String own = context.getPackageName();
        Map<String, List<ActivityInfo>> creators = new HashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_CREATE_SHORTCUT), 0)) {
            ActivityInfo ai = ri.activityInfo;
            if (ai == null || !ai.exported || !isAllowed(ai, own)) continue;
            List<ActivityInfo> list = creators.get(ai.packageName);
            if (list == null) creators.put(ai.packageName, list = new ArrayList<>());
            list.add(ai);
        }
        Set<String> launcherPkgs = new HashSet<>();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(main, 0)) launcherPkgs.add(ri.activityInfo.packageName);
        boolean shortcutsAllowed = canReadShortcuts();

        List<App> out = new ArrayList<>();
        for (ApplicationInfo app : pm.getInstalledApplications(0)) {
            if (!app.enabled || own.equals(app.packageName)) continue;
            List<ActivityInfo> crs = creators.containsKey(app.packageName)
                    ? creators.get(app.packageName) : Collections.emptyList();
            Set<String> creatorNames = new HashSet<>();
            for (ActivityInfo c : crs) creatorNames.add(c.name);
            List<ActivityInfo> activities = new ArrayList<>();
            try {
                PackageInfo pi = pm.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES);
                if (pi.activities != null) {
                    for (ActivityInfo ai : pi.activities) {
                        // Creators are listed separately; started directly they would make no sense.
                        if (ai.exported && ai.enabled && isAllowed(ai, own) && !creatorNames.contains(ai.name)) {
                            activities.add(ai);
                        }
                    }
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                // Package vanished or too big for one binder call: skip its activities.
                Log.w(TAG, "No activities for " + app.packageName + ": " + e);
            }
            List<ShortcutInfo> shortcuts = shortcutsAllowed ? queryShortcuts(app.packageName) : Collections.emptyList();
            if (activities.isEmpty() && shortcuts.isEmpty() && crs.isEmpty()) continue;
            out.add(new App(app.packageName, app.loadLabel(pm).toString(),
                    launcherPkgs.contains(app.packageName), shortcuts, crs, activities));
        }
        Collator collator = Collator.getInstance();
        out.sort((a, b) -> collator.compare(a.label, b.label));
        return out;
    }

    /** Builds the labelled action list of one app: shortcuts, creators, then activities. */
    public List<Entry> entriesFor(App app) {
        Collator collator = Collator.getInstance();
        List<Entry> out = new ArrayList<>();
        for (ShortcutInfo si : app.shortcuts) {
            CharSequence l = si.getShortLabel() != null ? si.getShortLabel() : si.getLongLabel();
            out.add(new Entry(Entry.KIND_SHORTCUT, l == null ? si.getId() : l.toString(), null, si, null));
        }
        List<Entry> creators = new ArrayList<>();
        for (ActivityInfo ai : app.creators) {
            creators.add(new Entry(Entry.KIND_CREATOR, ai.loadLabel(pm).toString(), null, null, ai));
        }
        creators.sort((a, b) -> collator.compare(a.label, b.label));
        out.addAll(creators);
        List<Entry> activities = new ArrayList<>();
        for (ActivityInfo ai : app.activities) {
            activities.add(new Entry(Entry.KIND_ACTIVITY, ai.loadLabel(pm).toString(),
                    shortName(ai.name, app.packageName), null, ai));
        }
        activities.sort((a, b) -> {
            int c = collator.compare(a.label, b.label);
            return c != 0 ? c : a.detail.compareTo(b.detail);
        });
        out.addAll(activities);
        return out;
    }

    private List<ShortcutInfo> queryShortcuts(String pkg) {
        try {
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery()
                    .setPackage(pkg)
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                            | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC);
            List<ShortcutInfo> list = launcherApps.getShortcuts(q, Process.myUserHandle());
            if (list == null) return Collections.emptyList();
            List<ShortcutInfo> enabled = new ArrayList<>();
            for (ShortcutInfo si : list) if (si.isEnabled()) enabled.add(si);
            enabled.sort((a, b) -> Integer.compare(a.getRank(), b.getRank()));
            return enabled;
        } catch (RuntimeException e) {
            return Collections.emptyList();
        }
    }

    /** Activities protected by a permission we don't hold would only fail to start. */
    private boolean isAllowed(ActivityInfo ai, String own) {
        return ai.permission == null
                || pm.checkPermission(ai.permission, own) == PackageManager.PERMISSION_GRANTED;
    }

    static String shortName(String className, String pkg) {
        return className.startsWith(pkg + ".") ? className.substring(pkg.length()) : className;
    }
}
