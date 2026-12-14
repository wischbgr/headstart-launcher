package de.wischbgr.headstart.widget;

import android.content.Context;
import android.view.View;

import de.wischbgr.headstart.R;

/**
 * A widget implemented inside the launcher or in a widget plugin APK (no AppWidget binding).
 * Built-in ones are registered in {@link BuiltinWidgets}; plugins are found at runtime.
 */
public interface BuiltinWidget {

    /** Stable id, saved in the dashboard JSON. Never change it after release. */
    String kind();

    /** Name shown in the widget picker. */
    CharSequence label(Context context);

    /** Default size when added; converted to grid cells (rounded up). */
    int defaultWidthDp();

    int defaultHeightDp();

    /** @param context the launcher activity */
    View createView(Context context);

    /** Offered in the widget picker only if this is true (e.g. needs the head unit's car service). */
    default boolean isAvailable(Context context) {
        return true;
    }

    /** Subtitle in the widget picker: where the widget comes from. */
    default CharSequence source(Context context) {
        return context.getString(R.string.builtin_subtitle);
    }
}
