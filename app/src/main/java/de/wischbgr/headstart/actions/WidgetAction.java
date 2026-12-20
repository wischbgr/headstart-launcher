package de.wischbgr.headstart.actions;

import org.json.JSONException;
import org.json.JSONObject;

import de.wischbgr.headstart.model.DashboardItem;
import de.wischbgr.headstart.widget.BuiltinWidgets;
import de.wischbgr.headstart.widget.TapActionWidget;

/**
 * What a tap or long press on one of Headstart's widgets starts, for widgets that have no tap
 * action of their own (e.g. the Clock) or whose tap may be replaced (the GPS widgets): an app, or
 * one of its actions as picked in the "Add action" list. Saved as a JSON string in the item's widget settings ({@link #K_TAP},
 * {@link #K_LONG}).
 */
public final class WidgetAction {

    /** Widget setting keys. Saved in dashboards: keep them. */
    public static final String K_TAP = "tap_action", K_LONG = "long_action";

    /** Kinds: an app's launch activity, or the kinds of action tiles. */
    public static final String KIND_APP = "app";

    public final String kind;
    public final String pkg;
    /**
     * {@link #KIND_APP}: the app's flattened launch component (the drawer's key).
     * {@link DashboardItem#ACTION_SHORTCUT}: the shortcut id.
     * {@link DashboardItem#ACTION_ACTIVITY} / {@link DashboardItem#ACTION_INTENT}: the intent URI.
     */
    public final String target;
    /** Name shown in the settings. */
    public final String label;

    public WidgetAction(String kind, String pkg, String target, String label) {
        this.kind = kind;
        this.pkg = pkg;
        this.target = target;
        this.label = label;
    }

    public boolean isShortcut() {
        return DashboardItem.ACTION_SHORTCUT.equals(kind);
    }

    /** The value saved in the item's settings. */
    public String toValue() {
        try {
            return new JSONObject().put("kind", kind).put("pkg", pkg).put("target", target)
                    .put("label", label).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The saved action of an item ({@link #K_TAP} or {@link #K_LONG}), or null for none. */
    public static WidgetAction of(DashboardItem item, String key) {
        Object v = item.settings.get(key);
        if (!(v instanceof String) || ((String) v).isEmpty()) return null;
        try {
            JSONObject o = new JSONObject((String) v);
            String kind = o.getString("kind");
            if (!KIND_APP.equals(kind) && !DashboardItem.ACTION_SHORTCUT.equals(kind)
                    && !DashboardItem.ACTION_ACTIVITY.equals(kind) && !DashboardItem.ACTION_INTENT.equals(kind)) {
                return null;
            }
            return new WidgetAction(kind, o.getString("pkg"), o.getString("target"), o.optString("label", ""));
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * Whether an item's view gets the Tap and Long press settings: Headstart's own widgets that
     * don't react to a tap themselves (call before the launcher sets listeners on the view), and
     * those whose tap may be replaced ({@link TapActionWidget}, e.g. the GPS widgets). The App
     * window card takes its touches itself.
     */
    public static boolean applies(DashboardItem item, android.view.View view) {
        if (item.type != DashboardItem.TYPE_BUILTIN || !BuiltinWidgets.isBuiltIn(item.builtin)
                || BuiltinWidgets.APP_WINDOW.equals(item.builtin) || item.isStack()) {
            return false;
        }
        if (view instanceof TapActionWidget) return ((TapActionWidget) view).defaultTapName() != null;
        return !view.hasOnClickListeners();
    }

    /** What the Tap setting shows while nothing is picked: the widget's own tap, else null ("None"). */
    public static CharSequence defaultTapName(android.view.View view) {
        return view instanceof TapActionWidget ? ((TapActionWidget) view).defaultTapName() : null;
    }
}
