package de.wischbgr.headstart.actions;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.model.DashboardItem;
import de.wischbgr.headstart.model.DashboardStore;
import de.wischbgr.headstart.ui.PickerDialog;

/**
 * "Add action" flow (pick an app, then one of its actions), launching action tiles, and keeping
 * the launcher shortcuts we use pinned (so they survive the app dropping them from its list).
 */
public final class ActionController {

    public interface Host {
        /** Span (cells) for a new tile: {w, h}. */
        int[] defaultTileSpan();

        /** Places the item at a free spot. False if there is no room (the host shows a message). */
        boolean place(DashboardItem item);
    }

    public static final int REQ_CREATE_SHORTCUT = 201;
    private static final String TAG = "ActionController";
    private static final String STATE_CREATE_PKG = "action_create_pkg";

    private final Activity activity;
    private final Host host;
    private final DashboardStore store;
    private final ActionCatalog catalog;
    private final LauncherApps launcherApps;
    private final PackageManager pm;
    private final int densityDpi;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Package whose "create shortcut" activity is currently open. */
    private String pendingCreatePkg;

    public ActionController(Activity activity, DashboardStore store, Host host) {
        this.activity = activity;
        this.store = store;
        this.host = host;
        this.catalog = new ActionCatalog(activity);
        this.launcherApps = activity.getSystemService(LauncherApps.class);
        this.pm = activity.getPackageManager();
        this.densityDpi = activity.getResources().getDisplayMetrics().densityDpi;
    }

    public void onSaveInstanceState(Bundle out) {
        out.putString(STATE_CREATE_PKG, pendingCreatePkg);
    }

    public void onRestoreInstanceState(Bundle in) {
        if (in != null) pendingCreatePkg = in.getString(STATE_CREATE_PKG);
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    // ------------------------------------------------------------------ picking

    /** The open picker (one dialog for app list and action list), or null. */
    private PickerDialog picker;
    /** Bumped for every level change, so late background results for an old level are dropped. */
    private int pickerGeneration;
    private List<PickerDialog.Row> appRows;
    private String appHint;
    /** App list filter and scroll position, restored when going back from an app's actions. */
    private String appFilter = "";
    private int appPosition;

    public boolean isPickerShowing() {
        return picker != null && picker.isShowing();
    }

    public void showPicker() {
        PickerDialog dialog = new PickerDialog(activity);
        picker = dialog;
        appRows = null;
        appFilter = "";
        appPosition = 0;
        int gen = ++pickerGeneration;
        dialog.showLoading(activity.getString(R.string.loading_actions), null);
        dialog.show();
        executor.execute(() -> {
            List<ActionCatalog.App> apps = catalog.loadApps();
            boolean shortcutsReadable = catalog.canReadShortcuts();
            main.post(() -> {
                if (gen != pickerGeneration || !dialog.isShowing()) return; // closed meanwhile
                appRows = appRows(apps);
                appHint = activity.getString(R.string.filter_apps);
                if (!shortcutsReadable) appHint += " · " + activity.getString(R.string.shortcuts_need_home);
                showAppList();
            });
        });
    }

    private void showAppList() {
        pickerGeneration++;
        picker.showRows(appRows, appHint, appFilter, appPosition, row -> {
            appFilter = picker.getFilterText();
            appPosition = picker.getFirstVisiblePosition();
            showActions((ActionCatalog.App) row.payload);
        }, null);
    }

    private List<PickerDialog.Row> appRows(List<ActionCatalog.App> apps) {
        List<PickerDialog.Row> rows = new ArrayList<>();
        // Apps with a launcher icon first, then packages without one (system services, hidden screens).
        for (int pass = 0; pass < 2; pass++) {
            boolean launcher = pass == 0;
            boolean headerAdded = false;
            for (ActionCatalog.App app : apps) {
                if (app.hasLauncherIcon != launcher) continue;
                if (!headerAdded) {
                    rows.add(PickerDialog.Row.header(activity.getString(
                            launcher ? R.string.section_apps : R.string.section_other_packages)));
                    headerAdded = true;
                }
                rows.add(PickerDialog.Row.item(app.label, summary(app),
                        () -> appIcon(app.packageName), app));
            }
        }
        return rows;
    }

    private String summary(ActionCatalog.App app) {
        List<String> parts = new ArrayList<>();
        if (app.shortcutCount() > 0) parts.add(activity.getResources().getQuantityString(
                R.plurals.count_shortcuts, app.shortcutCount(), app.shortcutCount()));
        if (app.creatorCount() > 0) parts.add(activity.getResources().getQuantityString(
                R.plurals.count_creators, app.creatorCount(), app.creatorCount()));
        if (app.activityCount() > 0) parts.add(activity.getResources().getQuantityString(
                R.plurals.count_activities, app.activityCount(), app.activityCount()));
        return String.join(" · ", parts) + " · " + app.packageName;
    }

    /** Back from an app's actions (or its loading state) returns to the app list. */
    private void showActions(ActionCatalog.App app) {
        PickerDialog dialog = picker;
        int gen = ++pickerGeneration;
        dialog.showLoading(activity.getString(R.string.loading_actions), this::showAppList);
        executor.execute(() -> {
            List<ActionCatalog.Entry> entries = catalog.entriesFor(app);
            main.post(() -> {
                if (gen != pickerGeneration || !dialog.isShowing()) return; // went back or closed
                List<PickerDialog.Row> rows = new ArrayList<>();
                int lastKind = -1;
                for (ActionCatalog.Entry e : entries) {
                    if (e.kind != lastKind) {
                        rows.add(PickerDialog.Row.header(activity.getString(
                                e.kind == ActionCatalog.Entry.KIND_SHORTCUT ? R.string.section_shortcuts
                                        : e.kind == ActionCatalog.Entry.KIND_CREATOR ? R.string.section_creators
                                        : R.string.section_activities)));
                        lastKind = e.kind;
                    }
                    rows.add(PickerDialog.Row.item(e.label, e.detail, () -> entryIcon(e), e));
                }
                dialog.showRows(rows, activity.getString(R.string.filter_actions_of, app.label), "", 0,
                        row -> {
                            dialog.dismiss();
                            onEntryPicked((ActionCatalog.Entry) row.payload);
                        }, this::showAppList);
            });
        });
    }

    private void onEntryPicked(ActionCatalog.Entry e) {
        switch (e.kind) {
            case ActionCatalog.Entry.KIND_SHORTCUT:
                addShortcut(e.shortcut);
                break;
            case ActionCatalog.Entry.KIND_CREATOR:
                startCreator(e.activity);
                break;
            default:
                addActivity(e.activity, e.label);
                break;
        }
    }

    // ------------------------------------------------------------------ adding

    private DashboardItem newItem(String kind, String pkg, String title) {
        int[] span = host.defaultTileSpan();
        DashboardItem item = new DashboardItem(store.newId(), DashboardItem.TYPE_ACTION,
                0, 0, span[0], span[1], null, -1, null);
        item.actionKind = kind;
        item.actionPackage = pkg;
        item.title = title;
        return item;
    }

    /**
     * An app asked to pin a shortcut on the home screen (e.g. Chrome "Add to Home screen").
     * Accepts it and places the tile. Returns true if a tile was placed.
     */
    public boolean acceptPinnedShortcut(LauncherApps.PinItemRequest req) {
        if (req.getRequestType() != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || !req.isValid()) return false;
        ShortcutInfo si = req.getShortcutInfo();
        if (si == null || !req.accept()) return false;
        int before = store.getItems().size();
        addShortcut(si);
        return store.getItems().size() > before;
    }

    private void placeOrDiscard(DashboardItem item) {
        if (!host.place(item)) ActionIcons.delete(activity, item.id);
    }

    private void addShortcut(ShortcutInfo si) {
        CharSequence l = si.getShortLabel() != null ? si.getShortLabel() : si.getLongLabel();
        DashboardItem item = newItem(DashboardItem.ACTION_SHORTCUT, si.getPackage(),
                l == null ? si.getId() : l.toString());
        item.shortcutId = si.getId();
        Drawable icon = null;
        try {
            icon = launcherApps.getShortcutIconDrawable(si, densityDpi);
        } catch (RuntimeException ex) {
            Log.w(TAG, "Shortcut icon failed", ex);
        }
        saveIcons(item, icon, si.getPackage());
        placeOrDiscard(item);
        updatePins(si.getPackage());
    }

    private void addActivity(ActivityInfo ai, String label) {
        DashboardItem item = newItem(DashboardItem.ACTION_ACTIVITY, ai.packageName, label);
        Intent intent = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(ai.packageName, ai.name));
        item.intentUri = intent.toUri(Intent.URI_INTENT_SCHEME);
        saveIcons(item, ai.icon != 0 ? ai.loadIcon(pm) : null, ai.packageName);
        placeOrDiscard(item);
    }

    @SuppressWarnings("deprecation")
    private void startCreator(ActivityInfo ai) {
        pendingCreatePkg = ai.packageName;
        Intent intent = new Intent(Intent.ACTION_CREATE_SHORTCUT)
                .setComponent(new ComponentName(ai.packageName, ai.name));
        try {
            activity.startActivityForResult(intent, REQ_CREATE_SHORTCUT);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, R.string.action_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** Result of a "create shortcut" activity. Returns true if it was ours. */
    @SuppressWarnings("deprecation")
    public boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_CREATE_SHORTCUT) return false;
        String pkg = pendingCreatePkg;
        pendingCreatePkg = null;
        if (resultCode != Activity.RESULT_OK || data == null) return true;

        // Android 8+: apps answer with a pin request for a real launcher shortcut.
        LauncherApps.PinItemRequest req = launcherApps.getPinItemRequest(data);
        if (req != null) {
            if (req.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT && req.isValid()) {
                ShortcutInfo si = req.getShortcutInfo();
                if (si != null && req.accept()) addShortcut(si);
            }
            return true;
        }

        // Legacy: an intent plus name and icon.
        Intent target = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT);
        if (target == null) return true;
        if (pkg == null) pkg = target.getComponent() != null ? target.getComponent().getPackageName() : target.getPackage();
        String name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME);
        DashboardItem item = newItem(DashboardItem.ACTION_INTENT, pkg, name != null ? name : "?");
        item.intentUri = target.toUri(Intent.URI_INTENT_SCHEME);

        Bitmap bitmap = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);
        Drawable icon = null;
        if (bitmap == null) {
            Intent.ShortcutIconResource res = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE);
            if (res != null) icon = loadIconResource(res);
        }
        if (bitmap != null) {
            ActionIcons.save(activity, item.id, bitmap, pkg != null ? appIcon(pkg) : null);
        } else {
            saveIcons(item, icon, pkg);
        }
        placeOrDiscard(item);
        return true;
    }

    private Drawable loadIconResource(Intent.ShortcutIconResource res) {
        try {
            Resources r = pm.getResourcesForApplication(res.packageName);
            int id = r.getIdentifier(res.resourceName, null, null);
            return id != 0 ? r.getDrawableForDensity(id, densityDpi, null) : null;
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException e) {
            return null;
        }
    }

    /**
     * Own icon with an app badge, or the app icon alone when there is no own icon or it looks
     * the same as the app icon (many activities reuse it under another resource id).
     */
    private void saveIcons(DashboardItem item, Drawable own, String pkg) {
        Drawable app = pkg != null ? appIcon(pkg) : null;
        if (own != null && app != null && looksSame(own, app)) own = null;
        if (own != null) {
            ActionIcons.save(activity, item.id, own, app);
        } else if (app != null) {
            ActionIcons.save(activity, item.id, app, (Drawable) null);
        }
    }

    private static boolean looksSame(Drawable a, Drawable b) {
        Bitmap ba = thumbnail(a);
        Bitmap bb = thumbnail(b);
        boolean same = ba.sameAs(bb);
        ba.recycle();
        bb.recycle();
        return same;
    }

    private static Bitmap thumbnail(Drawable d) {
        Bitmap b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 48, 48);
        d.draw(new Canvas(b));
        return b;
    }

    private Drawable appIcon(String pkg) {
        try {
            return pm.getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return pm.getDefaultActivityIcon();
        }
    }

    private Drawable entryIcon(ActionCatalog.Entry e) {
        try {
            if (e.shortcut != null) {
                Drawable d = launcherApps.getShortcutIconDrawable(e.shortcut, densityDpi);
                return d != null ? d : appIcon(e.shortcut.getPackage());
            }
            return e.activity.loadIcon(pm);
        } catch (RuntimeException ex) {
            return pm.getDefaultActivityIcon();
        }
    }

    // ------------------------------------------------------------------ launching & housekeeping

    public void launch(DashboardItem item, View source) {
        Rect bounds = new Rect();
        source.getGlobalVisibleRect(bounds);
        Bundle opts = ActivityOptions.makeClipRevealAnimation(source, 0, 0,
                source.getWidth(), source.getHeight()).toBundle();
        try {
            if (DashboardItem.ACTION_SHORTCUT.equals(item.actionKind)) {
                launcherApps.startShortcut(item.actionPackage, item.shortcutId, bounds, opts,
                        Process.myUserHandle());
            } else {
                Intent intent = Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                intent.setSourceBounds(bounds);
                activity.startActivity(intent, opts);
            }
        } catch (ActivityNotFoundException | SecurityException | IllegalStateException
                 | URISyntaxException | NullPointerException e) {
            Log.w(TAG, "Action failed: " + item.title, e);
            Toast.makeText(activity, R.string.action_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** Call after an action item was removed. */
    public void onItemRemoved(DashboardItem item) {
        ActionIcons.delete(activity, item.id);
        if (DashboardItem.ACTION_SHORTCUT.equals(item.actionKind)) updatePins(item.actionPackage);
    }

    /** Pins exactly the shortcuts of this package that are on the dashboard. */
    private void updatePins(String pkg) {
        if (pkg == null) return;
        List<String> ids = new ArrayList<>();
        for (DashboardItem it : store.getItems()) {
            if (it.type == DashboardItem.TYPE_ACTION && DashboardItem.ACTION_SHORTCUT.equals(it.actionKind)
                    && pkg.equals(it.actionPackage) && it.shortcutId != null) {
                ids.add(it.shortcutId);
            }
        }
        try {
            launcherApps.pinShortcuts(pkg, ids, Process.myUserHandle());
        } catch (RuntimeException e) {
            Log.w(TAG, "Pinning shortcuts of " + pkg + " failed", e);
        }
    }
}
