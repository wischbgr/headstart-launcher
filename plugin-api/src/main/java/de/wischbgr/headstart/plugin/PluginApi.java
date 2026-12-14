package de.wischbgr.headstart.plugin;

/**
 * How Headstart finds widget plugins. A plugin APK declares an activity with an intent filter for
 * {@link #ACTION} and a meta-data {@link #META_ENTRY} naming its {@link WidgetPlugin} class. It must
 * be signed with Headstart's key: Headstart loads its code into its own process.
 */
public final class PluginApi {

    /** Changes whenever this API changes incompatibly; plugins built for another version are ignored. */
    public static final int VERSION = 1;

    public static final String ACTION = "de.wischbgr.headstart.action.WIDGET_PLUGIN";
    public static final String META_ENTRY = "de.wischbgr.headstart.plugin.entry";

    private PluginApi() {
    }
}
