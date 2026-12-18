package de.wischbgr.headstart.ui;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.util.Log;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewOutlineProvider;

import java.util.Collections;
import java.util.List;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.actions.WidgetAction;
import de.wischbgr.headstart.model.DashboardItem;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.plugin.WidgetStyle;

/**
 * Applies an item's {@link WidgetStyle} and widget settings to its view. Headstart's own widgets draw it themselves;
 * other apps' widgets get a panel behind them, and are clipped to its corners once a corner
 * radius is set (that also hides square corners of their own background).
 */
public final class WidgetStyler {

    private static final String TAG = "WidgetStyler";
    private static final float OTHER_CORNER_DP = 12;

    public static void apply(View v, DashboardItem item) {
        if (v == null) return;
        applySettings(v, item);
        if (hasActions(v)) applyActions(v, item);
        WidgetStyle st = item.style();
        if (v instanceof StyleableWidget) {
            ((StyleableWidget) v).setWidgetStyle(st);
            return;
        }
        float density = v.getResources().getDisplayMetrics().density;
        int bg = st.backgroundColor(Color.TRANSPARENT);
        float r = st.cornerPx(OTHER_CORNER_DP, density);
        if (Color.alpha(bg) == 0) {
            v.setBackground(null);
        } else {
            GradientDrawable panel = new GradientDrawable();
            panel.setColor(bg);
            panel.setCornerRadius(r);
            v.setBackground(panel);
        }
        if (st.cornerDp >= 0) {
            v.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                }
            });
            v.setClipToOutline(true);
        } else {
            v.setClipToOutline(false);
            v.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        }
    }

    /** Whether the view gets the Tap / Long press settings (see WidgetAction). */
    public static boolean hasActions(View v) {
        return Boolean.TRUE.equals(v.getTag(R.id.widget_actions));
    }

    /**
     * Only a widget with an action takes touches (else they reach the dashboard behind it, e.g. the
     * live wallpaper) and shows the touch ripple, in its corners.
     */
    private static void applyActions(View v, DashboardItem item) {
        boolean longPress = WidgetAction.of(item, WidgetAction.K_LONG) != null;
        if (WidgetAction.defaultTapName(v) != null) {
            // Its own tap and ripple stay; it knows when to take taps.
            ((de.wischbgr.headstart.widget.TapActionWidget) v).setHasTapAction(
                    WidgetAction.of(item, WidgetAction.K_TAP) != null);
            v.setLongClickable(longPress);
            return;
        }
        boolean tap = WidgetAction.of(item, WidgetAction.K_TAP) != null;
        v.setClickable(tap);
        v.setLongClickable(longPress);
        if (!tap && !longPress) {
            v.setForeground(null);
            return;
        }
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(item.style().cornerPx(defaultCornerDp(v), v.getResources().getDisplayMetrics().density));
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), null, mask));
    }

    /** The widget's own settings (none for views that have none, or if the widget fails). */
    public static List<WidgetSetting> settings(View v) {
        if (!(v instanceof ConfigurableWidget)) return Collections.emptyList();
        try {
            List<WidgetSetting> list = ((ConfigurableWidget) v).settings();
            return list != null ? list : Collections.emptyList();
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "settings() failed", e); // a broken plugin must not take the launcher down
            return Collections.emptyList();
        }
    }

    public static void applySettings(View v, DashboardItem item) {
        if (!(v instanceof ConfigurableWidget)) return;
        try {
            ((ConfigurableWidget) v).applySettings(new WidgetSettings(settings(v), item.settings));
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "applySettings() failed", e);
        }
    }

    /** The background a view shows when its style is left at default (ARGB). */
    public static int defaultBackground(View v) {
        return v instanceof StyleableWidget ? ((StyleableWidget) v).defaultBackgroundColor() : Color.TRANSPARENT;
    }

    public static float defaultCornerDp(View v) {
        return v instanceof StyleableWidget ? ((StyleableWidget) v).defaultCornerDp() : OTHER_CORNER_DP;
    }

    /** Text colour only means something for widgets that draw the style themselves. */
    public static boolean hasText(View v) {
        return v instanceof StyleableWidget;
    }

    /** Whether the widget has a header line that can be hidden. */
    public static boolean hasHeader(View v) {
        return v instanceof StyleableWidget && ((StyleableWidget) v).hasHeader();
    }

    private WidgetStyler() {
    }
}
