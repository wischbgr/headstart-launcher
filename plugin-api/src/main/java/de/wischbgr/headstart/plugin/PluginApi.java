package de.wischbgr.headstart.plugin;

/**
 * How Headstart finds widget plugins. A plugin APK declares an activity with an intent filter for
 * {@link #ACTION} and a meta-data {@link #META_ENTRY} naming its {@link WidgetPlugin} class. It must
 * be signed with Headstart's key: Headstart loads its code into its own process.
 */
public final class PluginApi {

    /**
     * This API's version. A plugin returns the one it was built with: Headstart loads it if it lies
     * between {@link #MIN_VERSION} and its own VERSION (an older Headstart ignores newer plugins).
     * 4: {@link ConfigurableWidget} (widget settings).
     * 5: {@link WidgetSetting#app} (app picker setting).
     * 6: {@link WidgetCardView} setArt takes the app's own cover bitmaps and skips repeats itself.
     * 7: {@link WidgetCardView} setTrackId(id, direction): the app's data can give the direction.
     * 8: {@link MediaSessionCardView} (the media session card) and {@link Covers}.
     */
    public static final int VERSION = 8;

    /** The oldest plugin API version this Headstart still loads (no incompatible change since). */
    public static final int MIN_VERSION = 3;

    public static final String ACTION = "de.wischbgr.headstart.action.WIDGET_PLUGIN";
    public static final String META_ENTRY = "de.wischbgr.headstart.plugin.entry";

    private PluginApi() {
    }
}
