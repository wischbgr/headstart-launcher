package de.wischbgr.headstart.model;

import android.content.ComponentName;

import org.json.JSONException;
import org.json.JSONObject;

/** One item placed on the dashboard grid, with its position and span in cells. */
public final class DashboardItem {

    public static final int TYPE_APP = 0;
    public static final int TYPE_WIDGET = 1;
    public static final int TYPE_BUILTIN = 2;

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
    /** TYPE_WIDGET: the AppWidget id bound to our host. */
    public final int widgetId;
    /** TYPE_BUILTIN: the built-in widget kind, see BuiltinWidgets. */
    public final String builtin;
    /** TYPE_APP: one of LABEL_DEFAULT / LABEL_SHOW / LABEL_HIDE. */
    public int labelMode = LABEL_DEFAULT;
    /** TYPE_APP: text shown instead of the app name for this shortcut only; null = app name. */
    public String customLabel;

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
    }

    /** Whether this app shortcut shows its label, given the global "show labels" setting. */
    public boolean showsLabel(boolean globalDefault) {
        return labelMode == LABEL_DEFAULT ? globalDefault : labelMode == LABEL_SHOW;
    }

    public boolean overlaps(int ox, int oy, int ow, int oh) {
        return x < ox + ow && ox < x + w && y < oy + oh && oy < y + h;
    }

    public String packageName() {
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
        return item;
    }
}
