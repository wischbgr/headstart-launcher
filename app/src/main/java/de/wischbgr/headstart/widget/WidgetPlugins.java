package de.wischbgr.headstart.widget;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import dalvik.system.PathClassLoader;
import de.wischbgr.headstart.plugin.PluginApi;
import de.wischbgr.headstart.plugin.PluginWidget;
import de.wischbgr.headstart.plugin.WidgetPlugin;

/**
 * Finds widget plugin APKs ({@link PluginApi}) and loads their code into this process. Only
 * plugins signed with Headstart's own key are loaded: their code runs with Headstart's rights.
 */
final class WidgetPlugins {

    private static final String TAG = "WidgetPlugins";

    static boolean isPlugin(Context context, String pkg) {
        Intent i = new Intent(PluginApi.ACTION).setPackage(pkg);
        return !context.getPackageManager().queryIntentActivities(i, 0).isEmpty();
    }

    static List<BuiltinWidget> load(Context app, Set<String> packagesOut) {
        List<BuiltinWidget> out = new ArrayList<>();
        PackageManager pm = app.getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(PluginApi.ACTION), PackageManager.GET_META_DATA);
        for (ResolveInfo ri : found) {
            ActivityInfo ai = ri.activityInfo;
            String pkg = ai.packageName;
            packagesOut.add(pkg);
            if (pm.checkSignatures(app.getPackageName(), pkg) != PackageManager.SIGNATURE_MATCH) {
                Log.w(TAG, pkg + ": not signed with Headstart's key, ignored");
                continue;
            }
            String entry = ai.metaData != null ? ai.metaData.getString(PluginApi.META_ENTRY) : null;
            if (entry == null) {
                Log.w(TAG, pkg + ": no " + PluginApi.META_ENTRY);
                continue;
            }
            try {
                ApplicationInfo appInfo = ai.applicationInfo;
                // Parent first: the plugin API classes come from Headstart, the rest from the APK.
                ClassLoader cl = new PathClassLoader(appInfo.sourceDir, appInfo.nativeLibraryDir,
                        WidgetPlugins.class.getClassLoader());
                Resources res = pm.getResourcesForApplication(appInfo);
                WidgetPlugin plugin = (WidgetPlugin) cl.loadClass(entry).getDeclaredConstructor().newInstance();
                int v = plugin.apiVersion();
                if (v < PluginApi.MIN_VERSION || v > PluginApi.VERSION) {
                    Log.w(TAG, pkg + ": plugin API " + v + ", Headstart loads " + PluginApi.MIN_VERSION
                            + ".." + PluginApi.VERSION);
                    continue;
                }
                CharSequence source = appInfo.loadLabel(pm);
                for (PluginWidget w : plugin.widgets(new PluginContext(app, res, cl))) {
                    out.add(new FromPlugin(w, res, cl, source));
                }
                Log.i(TAG, pkg + ": loaded " + entry);
            } catch (Throwable t) {
                Log.w(TAG, pkg + ": loading " + entry + " failed", t);
            }
        }
        return out;
    }

    /** A plugin widget as seen by the launcher. */
    private static final class FromPlugin implements BuiltinWidget {
        private final PluginWidget w;
        private final Resources res;
        private final ClassLoader cl;
        private final CharSequence source;

        FromPlugin(PluginWidget w, Resources res, ClassLoader cl, CharSequence source) {
            this.w = w;
            this.res = res;
            this.cl = cl;
            this.source = source;
        }

        @Override
        public String kind() {
            return w.kind();
        }

        @Override
        public CharSequence label(Context context) {
            return w.label();
        }

        @Override
        public int defaultWidthDp() {
            return w.defaultWidthDp();
        }

        @Override
        public int defaultHeightDp() {
            return w.defaultHeightDp();
        }

        @Override
        public View createView(Context context) {
            return w.createView(new PluginContext(context, res, cl));
        }

        @Override
        public boolean isAvailable(Context context) {
            try {
                return w.isAvailable();
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public CharSequence source(Context context) {
            return source;
        }
    }

    /** The launcher's context with the plugin's resources, theme and class loader. */
    private static final class PluginContext extends ContextWrapper {
        private final Resources res;
        private final ClassLoader cl;
        private Resources.Theme theme;
        private LayoutInflater inflater;

        PluginContext(Context base, Resources res, ClassLoader cl) {
            super(base);
            this.res = res;
            this.cl = cl;
        }

        @Override
        public Resources getResources() {
            return res;
        }

        @Override
        public AssetManager getAssets() {
            return res.getAssets();
        }

        @Override
        public ClassLoader getClassLoader() {
            return cl;
        }

        @Override
        public Resources.Theme getTheme() {
            if (theme == null) {
                theme = res.newTheme();
                theme.applyStyle(android.R.style.Theme_DeviceDefault, true);
            }
            return theme;
        }

        @Override
        public Object getSystemService(String name) {
            if (LAYOUT_INFLATER_SERVICE.equals(name)) {
                if (inflater == null) inflater = LayoutInflater.from(getBaseContext()).cloneInContext(this);
                return inflater;
            }
            return super.getSystemService(name);
        }
    }

    private WidgetPlugins() {
    }
}
