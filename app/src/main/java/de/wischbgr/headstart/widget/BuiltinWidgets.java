package de.wischbgr.headstart.widget;

import android.content.Context;
import android.content.pm.PackageManager;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.embed.AppWindowView;
import de.wischbgr.headstart.embed.AppWindows;

/** Registry of the widgets Headstart draws itself: built-in ones plus those of widget plugins. */
public final class BuiltinWidgets {

    /** Kind of the App window card (another app running inside the card). */
    public static final String APP_WINDOW = "app_window";
    /** Kind of a stack (pages of other items); its view is made by the launcher, not here. */
    public static final String STACK = de.wischbgr.headstart.model.DashboardItem.BUILTIN_STACK;
    /** Kind of the ZiQi plugin's Audio stack: not offered inside a stack (two vertical pagers). */
    public static final String AUDIO_STACK = "zq_audio";

    private static final List<BuiltinWidget> BUILT_IN = Collections.unmodifiableList(Arrays.asList(
            new Simple("clock", R.string.builtin_clock, 300, 130, ClockWidgetView::new),
            new Simple("media", R.string.builtin_media, 340, 150, MediaWidgetView::new),
            // "zq_" for history: it started out as one of the ZiQi cards.
            new Simple("zq_gps", R.string.builtin_gps, 240, 110, GpsWidgetView::new),
            new Simple("speed", R.string.builtin_speed, 180, 160, SpeedWidgetView::new),
            new Simple("altitude", R.string.builtin_altitude, 180, 110, AltitudeWidgetView::new),
            new Simple("compass", R.string.builtin_compass, 240, 130, CompassWidgetView::new),
            new Simple("trip", R.string.builtin_trip, 180, 110, TripWidgetView::new),
            new Simple("mobile", R.string.builtin_mobile, 200, 110, MobileWidgetView::new,
                    c -> c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)),
            new Simple(APP_WINDOW, R.string.builtin_app_window, 400, 240, AppWindowView::new,
                    c -> AppWindows.isSupported()),
            new Simple(STACK, R.string.builtin_stack, 400, 240, View::new)
    ));

    /** Widgets of the installed plugins; null until loaded (main thread only). */
    private static List<BuiltinWidget> plugins;
    private static final Set<String> pluginPackages = new HashSet<>();

    public static List<BuiltinWidget> all(Context context) {
        List<BuiltinWidget> list = new ArrayList<>(BUILT_IN);
        list.addAll(plugins(context));
        return list;
    }

    public static BuiltinWidget find(Context context, String kind) {
        for (BuiltinWidget w : BUILT_IN) if (w.kind().equals(kind)) return w;
        for (BuiltinWidget w : plugins(context)) if (w.kind().equals(kind)) return w;
        return null;
    }

    /** True for widgets that live in Headstart itself (not in a plugin). */
    public static boolean isBuiltIn(String kind) {
        for (BuiltinWidget w : BUILT_IN) if (w.kind().equals(kind)) return true;
        return false;
    }

    /**
     * A package was installed, updated or removed. Returns true if it is (or was) a widget
     * plugin; the plugins are then loaded again on next use, and plugin views must be recreated.
     */
    public static boolean onPackageChanged(Context context, String pkg) {
        boolean was = pluginPackages.contains(pkg);
        if (!was && !WidgetPlugins.isPlugin(context, pkg)) return false;
        plugins = null;
        return true;
    }

    private static List<BuiltinWidget> plugins(Context context) {
        if (plugins == null) {
            pluginPackages.clear();
            plugins = WidgetPlugins.load(context.getApplicationContext(), pluginPackages);
        }
        return plugins;
    }

    private static final class Simple implements BuiltinWidget {
        private final String kind;
        private final int label;
        private final int w, h;
        private final Function<Context, View> factory;
        private final Predicate<Context> available;

        Simple(String kind, int label, int w, int h, Function<Context, View> factory) {
            this(kind, label, w, h, factory, c -> true);
        }

        Simple(String kind, int label, int w, int h, Function<Context, View> factory, Predicate<Context> available) {
            this.kind = kind;
            this.label = label;
            this.w = w;
            this.h = h;
            this.factory = factory;
            this.available = available;
        }

        @Override
        public boolean isAvailable(Context context) {
            return available.test(context);
        }

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public CharSequence label(Context context) {
            return context.getString(label);
        }

        @Override
        public int defaultWidthDp() {
            return w;
        }

        @Override
        public int defaultHeightDp() {
            return h;
        }

        @Override
        public View createView(Context context) {
            return factory.apply(context);
        }
    }

    private BuiltinWidgets() {
    }
}
