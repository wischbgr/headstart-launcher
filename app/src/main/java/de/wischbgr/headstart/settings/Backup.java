package de.wischbgr.headstart.settings;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import de.wischbgr.headstart.BuildConfig;
import de.wischbgr.headstart.HeadstartApp;
import de.wischbgr.headstart.LauncherActivity;
import de.wischbgr.headstart.Prefs;
import de.wischbgr.headstart.model.DashboardStore;

/**
 * Backup of the layout and settings as one JSON file: the dashboard (items with their widget
 * settings and styles), the launcher settings and the images they use (action icons, the own
 * background image), base64. Not included: running state (trip counter, last media app) and the
 * MediaTek blocker, which is the head unit's own state.
 * <pre>
 * { "format": "headstart-backup", "version": 1, "app": "0.1.0", "created": 1765900000000,
 *   "settings": { "grid_cols": {"type": "int", "value": 48}, "hidden_apps": {"type": "set", "value": [...]}, ... },
 *   "dashboard": { ...files/dashboard.json... },
 *   "files": { "actions/10.png": "base64...", "background.jpg": "base64..." } }
 * </pre>
 */
public final class Backup {

    static final String FORMAT = "headstart-backup";
    static final int VERSION = 1;

    /** The files a backup may carry, relative to the app's files directory. */
    private static final Pattern FILE_NAMES = Pattern.compile("actions/\\d+(_badge)?\\.png|background\\.jpg");
    /** Settings that are not the user's layout: the blocker's state, and the image stamp (set anew). */
    private static final String[] SKIPPED_PREFIXES = {"mtk_blocker", "bg_stamp", Prefs.K_RESTORED};

    private Backup() {
    }

    // ------------------------------------------------------------------ export

    public static void write(Context c, OutputStream out) throws IOException, JSONException {
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("version", VERSION);
        root.put("app", BuildConfig.VERSION_NAME);
        root.put("created", System.currentTimeMillis());

        JSONObject settings = new JSONObject();
        for (Map.Entry<String, ?> e : HeadstartApp.get().prefs().sp().getAll().entrySet()) {
            if (skipped(e.getKey())) continue;
            JSONObject v = typed(e.getValue());
            if (v != null) settings.put(e.getKey(), v);
        }
        root.put("settings", settings);

        File dash = new File(c.getFilesDir(), "dashboard.json");
        root.put("dashboard", dash.exists() ? new JSONObject(read(dash)) : new JSONObject());

        JSONObject files = new JSONObject();
        File[] icons = new File(c.getFilesDir(), "actions").listFiles();
        if (icons != null) {
            for (File f : icons) putFile(files, "actions/" + f.getName(), f);
        }
        File bg = Prefs.backgroundFile(c);
        if (bg.exists()) putFile(files, bg.getName(), bg);
        root.put("files", files);

        out.write(root.toString(1).getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static boolean skipped(String key) {
        for (String p : SKIPPED_PREFIXES) if (key.startsWith(p)) return true;
        return false;
    }

    private static JSONObject typed(Object value) throws JSONException {
        JSONObject o = new JSONObject();
        if (value instanceof Integer) o.put("type", "int");
        else if (value instanceof Long) o.put("type", "long");
        else if (value instanceof Boolean) o.put("type", "boolean");
        else if (value instanceof Float) o.put("type", "float");
        else if (value instanceof String) o.put("type", "string");
        else if (value instanceof Set) {
            JSONArray a = new JSONArray();
            for (Object s : (Set<?>) value) a.put(String.valueOf(s));
            return o.put("type", "set").put("value", a);
        } else {
            return null;
        }
        return o.put("value", value);
    }

    private static void putFile(JSONObject files, String name, File f) throws IOException, JSONException {
        if (!FILE_NAMES.matcher(name).matches()) return;
        files.put(name, Base64.encodeToString(Files.readAllBytes(f.toPath()), Base64.NO_WRAP));
    }

    // ------------------------------------------------------------------ restore

    /** A backup read and checked, not applied yet. */
    public static final class Contents {
        final JSONObject root;
        /** When it was made (ms), and how many dashboard items it has, for the confirmation. */
        public final long created;
        public final int items;
        public final String app;

        Contents(JSONObject root) {
            this.root = root;
            created = root.optLong("created");
            app = root.optString("app", "?");
            JSONArray a = root.optJSONObject("dashboard") == null ? null
                    : root.optJSONObject("dashboard").optJSONArray("items");
            items = a == null ? 0 : a.length();
        }
    }

    /** Reads and checks a backup; nothing is changed yet. */
    public static Contents read(InputStream in) throws IOException, JSONException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[64 * 1024];
        for (int n; (n = in.read(b)) > 0; ) buf.write(b, 0, n);
        JSONObject root = new JSONObject(new String(buf.toByteArray(), StandardCharsets.UTF_8));
        if (!FORMAT.equals(root.optString("format"))) throw new JSONException("not a Headstart backup");
        if (root.optInt("version") > VERSION) throw new JSONException("backup from a newer Headstart");
        JSONObject settings = root.getJSONObject("settings");
        for (Iterator<String> it = settings.keys(); it.hasNext(); ) settings.getJSONObject(it.next());
        root.getJSONObject("dashboard");
        JSONObject files = root.optJSONObject("files");
        if (files != null) {
            for (Iterator<String> it = files.keys(); it.hasNext(); ) {
                String name = it.next();
                if (!FILE_NAMES.matcher(name).matches()) throw new JSONException("unexpected file " + name);
                Base64.decode(files.getString(name), Base64.DEFAULT); // throws if broken
            }
        }
        return new Contents(root);
    }

    /**
     * Replaces layout, settings and images with the backup's. Main thread: the launcher follows
     * the settings as they change and is rebuilt at the end ({@link Prefs#K_RESTORED}).
     */
    public static void apply(Context c, Contents contents) throws IOException, JSONException {
        JSONObject root = contents.root;
        JSONObject dashboard = new JSONObject(root.getJSONObject("dashboard").toString());
        DashboardStore store = HeadstartApp.get().dashboard();
        fixWidgetIds(c, store, dashboard);

        // Images first: the settings and the layout refer to them.
        File dir = c.getFilesDir();
        File actions = new File(dir, "actions");
        File[] old = actions.listFiles();
        if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
            f.delete();
        //noinspection ResultOfMethodCallIgnored
        Prefs.backgroundFile(c).delete();
        JSONObject files = root.optJSONObject("files");
        if (files != null) {
            //noinspection ResultOfMethodCallIgnored
            actions.mkdirs();
            for (Iterator<String> it = files.keys(); it.hasNext(); ) {
                String name = it.next();
                if (!FILE_NAMES.matcher(name).matches()) continue;
                try (OutputStream out = new FileOutputStream(new File(dir, name))) {
                    out.write(Base64.decode(files.getString(name), Base64.DEFAULT));
                }
            }
        }

        SharedPreferences sp = HeadstartApp.get().prefs().sp();
        SharedPreferences.Editor e = sp.edit();
        for (String key : sp.getAll().keySet()) if (!skipped(key)) e.remove(key);
        JSONObject settings = root.getJSONObject("settings");
        for (Iterator<String> it = settings.keys(); it.hasNext(); ) {
            String key = it.next();
            if (skipped(key)) continue;
            JSONObject v = settings.getJSONObject(key);
            switch (v.getString("type")) {
                case "int": e.putInt(key, v.getInt("value")); break;
                case "long": e.putLong(key, v.getLong("value")); break;
                case "boolean": e.putBoolean(key, v.getBoolean("value")); break;
                case "float": e.putFloat(key, (float) v.getDouble("value")); break;
                case "string": e.putString(key, v.getString("value")); break;
                case "set": {
                    Set<String> set = new HashSet<>();
                    JSONArray a = v.getJSONArray("value");
                    for (int i = 0; i < a.length(); i++) set.add(a.getString(i));
                    e.putStringSet(key, set);
                    break;
                }
                default: break;
            }
        }
        e.commit();

        // The layout last (the grid settings above may have saved the old one), then the launcher
        // is rebuilt from it.
        store.replace(dashboard, HeadstartApp.get().prefs().getGridCols(), HeadstartApp.get().prefs().getGridRows());
        HeadstartApp.get().prefs().markRestored();
    }

    /**
     * App widgets are bound to ids the system hands out. A backup's id is kept only if it still
     * shows the same widget here; otherwise the launcher binds the widget anew when it shows it.
     * Ids of the current layout that the backup doesn't use are given back.
     */
    private static void fixWidgetIds(Context c, DashboardStore store, JSONObject dashboard) throws JSONException {
        AppWidgetManager wm = AppWidgetManager.getInstance(c);
        Set<Integer> kept = new HashSet<>();
        List<JSONObject> items = new ArrayList<>();
        collectItems(dashboard.optJSONArray("items"), items);
        for (JSONObject it : items) {
            if (!it.has("widgetId")) continue;
            int id = it.getInt("widgetId");
            AppWidgetProviderInfo info = wm.getAppWidgetInfo(id);
            ComponentName want = ComponentName.unflattenFromString(it.optString("component", ""));
            if (info != null && info.provider.equals(want) && kept.add(id)) continue;
            it.remove("widgetId");
        }
        AppWidgetHost host = new AppWidgetHost(c.getApplicationContext(), LauncherActivity.WIDGET_HOST_ID);
        for (de.wischbgr.headstart.model.DashboardItem item : store.allItems()) {
            if (item.widgetId != -1 && !kept.contains(item.widgetId)) host.deleteAppWidgetId(item.widgetId);
        }
    }

    /** The items of a layout, and those on the pages of its stacks. */
    private static void collectItems(JSONArray items, List<JSONObject> out) throws JSONException {
        if (items == null) return;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            out.add(it);
            JSONArray pages = it.optJSONArray("pages");
            for (int p = 0; pages != null && p < pages.length(); p++) collectItems(pages.optJSONArray(p), out);
        }
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
