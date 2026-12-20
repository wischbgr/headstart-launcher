package de.wischbgr.headstart.model;

import android.content.ComponentName;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.wischbgr.headstart.plugin.WidgetStyle;

/** One item placed on the dashboard grid, with its position and span in cells. */
public final class DashboardItem {

    public static final int TYPE_APP = 0;
    public static final int TYPE_WIDGET = 1;
    public static final int TYPE_BUILTIN = 2;
    /** An app action: a launcher shortcut, an exported activity or a legacy "create shortcut" intent. */
    public static final int TYPE_ACTION = 3;

    /** TYPE_ACTION kinds. */
    public static final String ACTION_SHORTCUT = "shortcut";
    public static final String ACTION_ACTIVITY = "activity";
    public static final String ACTION_INTENT = "intent";

    /** TYPE_BUILTIN kind of a stack: vertical pages, each a small grid of items of its own. */
    public static final String BUILTIN_STACK = "stack";

    /** Label visibility of an app shortcut: follow the global setting, or force show / hide. */
    public static final int LABEL_DEFAULT = 0;
    public static final int LABEL_SHOW = 1;
    public static final int LABEL_HIDE = 2;

    public final long id;
    public final int type;
    public int x;
    public int y;
    public int w;
    public int h;
    /** TYPE_APP: activity component. TYPE_WIDGET: provider component. */
    public final String component;
    /** TYPE_WIDGET: the AppWidget id bound to our host (a new one if the binding had to be made again). */
    public int widgetId;
    /** TYPE_BUILTIN: the built-in widget kind, see BuiltinWidgets. */
    public final String builtin;
    /** TYPE_ACTION: ACTION_SHORTCUT / ACTION_ACTIVITY / ACTION_INTENT. */
    public String actionKind;
    /** TYPE_ACTION: package the action belongs to. */
    public String actionPackage;
    /** TYPE_ACTION + ACTION_SHORTCUT: the launcher shortcut id. */
    public String shortcutId;
    /** TYPE_ACTION + ACTION_ACTIVITY / ACTION_INTENT: Intent.toUri(URI_INTENT_SCHEME). */
    public String intentUri;
    /** TYPE_ACTION: label captured when the action was added. */
    public String title;
    /** TYPE_APP / TYPE_ACTION: one of LABEL_DEFAULT / LABEL_SHOW / LABEL_HIDE. */
    public int labelMode = LABEL_DEFAULT;
    /** TYPE_APP: text shown instead of the app name for this shortcut only; null = app name. */
    public String customLabel;
    /** TYPE_ACTION: hide the small app icon (badge) on the action icon. */
    public boolean hideBadge;
    /** Widgets only: background RGB, or null for the widget's default. */
    public Integer bgColor;
    /** Widgets only: background alpha 0..255, or -1 for the default. */
    public int bgAlpha = -1;
    /** Widgets only: corner radius in dp, or -1 for the default. */
    public int cornerDp = -1;
    /** Widgets only: text colour (ARGB), or null for the default. */
    public Integer textColor;
    /** Widgets only: hide the header line (icon + name). */
    public boolean hideHeader;
    /**
     * Widgets only: values of the widget's own settings (ConfigurableWidget), key → Boolean,
     * String or Integer. Only the ones the user changed; the rest are at the widget's default.
     */
    public final Map<String, Object> settings = new LinkedHashMap<>();
    /**
     * Stacks only: the pages, each a list of items placed on a grid of the stack's own size (w × h
     * cells, positions relative to the page). Never empty. Null for every other item.
     */
    public List<List<DashboardItem>> pages;
    /** Stacks only: the page shown. */
    public int page;

    public DashboardItem(long id, int type, int x, int y, int w, int h,
                         String component, int widgetId, String builtin) {
        this.id = id;
        this.type = type;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.component = component;
        this.widgetId = widgetId;
        this.builtin = builtin;
        if (isStack()) {
            pages = new ArrayList<>();
            pages.add(new ArrayList<>());
        }
    }

    public boolean isStack() {
        return type == TYPE_BUILTIN && BUILTIN_STACK.equals(builtin);
    }

    /** Whether this app shortcut shows its label, given the global "show labels" setting. */
    public boolean showsLabel(boolean globalDefault) {
        return labelMode == LABEL_DEFAULT ? globalDefault : labelMode == LABEL_SHOW;
    }

    public boolean isWidget() {
        return type == TYPE_WIDGET || type == TYPE_BUILTIN;
    }

    public WidgetStyle style() {
        return new WidgetStyle(bgColor, bgAlpha, cornerDp, textColor, hideHeader);
    }

    public void resetStyle() {
        bgColor = null;
        bgAlpha = -1;
        cornerDp = -1;
        textColor = null;
        hideHeader = false;
    }

    public boolean overlaps(int ox, int oy, int ow, int oh) {
        return x < ox + ow && ox < x + w && y < oy + oh && oy < y + h;
    }

    public String packageName() {
        if (type == TYPE_ACTION) return actionPackage;
        if (component == null) return null;
        ComponentName cn = ComponentName.unflattenFromString(component);
        return cn == null ? null : cn.getPackageName();
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("type", type);
        o.put("x", x);
        o.put("y", y);
        o.put("w", w);
        o.put("h", h);
        if (component != null) o.put("component", component);
        if (widgetId != -1) o.put("widgetId", widgetId);
        if (builtin != null) o.put("builtin", builtin);
        if (labelMode != LABEL_DEFAULT) o.put("labelMode", labelMode);
        if (customLabel != null) o.put("customLabel", customLabel);
        if (hideBadge) o.put("hideBadge", true);
        if (bgColor != null) o.put("bgColor", (long) (bgColor & 0xFFFFFF));
        if (bgAlpha >= 0) o.put("bgAlpha", bgAlpha);
        if (cornerDp >= 0) o.put("cornerDp", cornerDp);
        if (textColor != null) o.put("textColor", textColor & 0xFFFFFFFFL);
        if (hideHeader) o.put("hideHeader", true);
        if (!settings.isEmpty()) {
            JSONObject so = new JSONObject();
            for (Map.Entry<String, Object> e : settings.entrySet()) so.put(e.getKey(), e.getValue());
            o.put("settings", so);
        }
        if (actionKind != null) o.put("actionKind", actionKind);
        if (actionPackage != null) o.put("actionPackage", actionPackage);
        if (shortcutId != null) o.put("shortcutId", shortcutId);
        if (intentUri != null) o.put("intentUri", intentUri);
        if (title != null) o.put("title", title);
        if (pages != null) {
            JSONArray pa = new JSONArray();
            for (List<DashboardItem> p : pages) {
                JSONArray ia = new JSONArray();
                for (DashboardItem it : p) ia.put(it.toJson());
                pa.put(ia);
            }
            o.put("pages", pa);
            if (page != 0) o.put("page", page);
        }
        return o;
    }

    static DashboardItem fromJson(JSONObject o) {
        DashboardItem item = new DashboardItem(
                o.optLong("id"),
                o.optInt("type"),
                o.optInt("x"), o.optInt("y"),
                Math.max(1, o.optInt("w", 1)), Math.max(1, o.optInt("h", 1)),
                o.has("component") ? o.optString("component") : null,
                o.optInt("widgetId", -1),
                o.has("builtin") ? o.optString("builtin") : null);
        item.labelMode = o.optInt("labelMode", LABEL_DEFAULT);
        item.customLabel = o.has("customLabel") ? o.optString("customLabel") : null;
        item.hideBadge = o.optBoolean("hideBadge", false);
        item.bgColor = o.has("bgColor") ? (int) o.optLong("bgColor") : null;
        item.bgAlpha = o.optInt("bgAlpha", -1);
        item.cornerDp = o.optInt("cornerDp", -1);
        item.textColor = o.has("textColor") ? (int) o.optLong("textColor") : null;
        item.hideHeader = o.optBoolean("hideHeader", false);
        JSONObject so = o.optJSONObject("settings");
        if (so != null) {
            for (Iterator<String> it = so.keys(); it.hasNext(); ) {
                String k = it.next();
                Object v = so.opt(k);
                if (v instanceof Boolean || v instanceof String) item.settings.put(k, v);
                else if (v instanceof Number) item.settings.put(k, ((Number) v).intValue());
            }
        }
        item.actionKind = o.has("actionKind") ? o.optString("actionKind") : null;
        item.actionPackage = o.has("actionPackage") ? o.optString("actionPackage") : null;
        item.shortcutId = o.has("shortcutId") ? o.optString("shortcutId") : null;
        item.intentUri = o.has("intentUri") ? o.optString("intentUri") : null;
        item.title = o.has("title") ? o.optString("title") : null;
        JSONArray pa = o.optJSONArray("pages");
        if (item.isStack() && pa != null && pa.length() > 0) {
            item.pages.clear();
            for (int i = 0; i < pa.length(); i++) {
                List<DashboardItem> p = new ArrayList<>();
                JSONArray ia = pa.optJSONArray(i);
                for (int k = 0; ia != null && k < ia.length(); k++) {
                    JSONObject io = ia.optJSONObject(k);
                    if (io == null) continue;
                    DashboardItem child = fromJson(io);
                    if (!child.isStack()) p.add(child); // no stacks in stacks
                }
                item.pages.add(p);
            }
            item.page = Math.max(0, Math.min(item.pages.size() - 1, o.optInt("page", 0)));
        }
        return item;
    }
}
