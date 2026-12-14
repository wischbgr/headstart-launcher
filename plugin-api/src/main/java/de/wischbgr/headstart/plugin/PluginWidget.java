package de.wischbgr.headstart.plugin;

import android.view.View;

import android.content.Context;

/** One widget of a plugin. */
public interface PluginWidget {

    /** Stable id, saved in Headstart's dashboard. Never change it after release. */
    String kind();

    /** Name in the widget picker. */
    CharSequence label();

    int defaultWidthDp();

    int defaultHeightDp();

    /**
     * @param context the launcher activity, but with the plugin's resources, theme and class
     *                loader (so plugin R ids work)
     */
    View createView(Context context);

    /** Offered in the widget picker only if true (e.g. the hardware service it needs exists). */
    default boolean isAvailable() {
        return true;
    }
}
