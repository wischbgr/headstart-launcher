package de.wischbgr.headstart.widget;

import android.content.Context;
import android.view.View;

/**
 * A widget implemented inside the launcher (no AppWidget binding). To add one: implement
 * this interface and register it in {@link BuiltinWidgets#ALL}.
 */
public interface BuiltinWidget {

    /** Stable id, saved in the dashboard JSON. Never change it after release. */
    String kind();

    /** Name shown in the widget picker. */
    int labelRes();

    /** Default size when added; converted to grid cells (rounded up). */
    int defaultWidthDp();

    int defaultHeightDp();

    View createView(Context context);

    /** Offered in the widget picker only if this is true (e.g. needs the head unit's car service). */
    default boolean isAvailable(Context context) {
        return true;
    }
}
