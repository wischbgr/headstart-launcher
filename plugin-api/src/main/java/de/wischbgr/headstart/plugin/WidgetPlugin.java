package de.wischbgr.headstart.plugin;

import android.content.Context;

import java.util.List;

/** Entry point of a plugin APK; needs a public no-argument constructor. */
public interface WidgetPlugin {

    /** Return {@link PluginApi#VERSION}: the constant is compiled into the plugin. */
    int apiVersion();

    /** @param pluginContext a context with the plugin's resources and class loader */
    List<PluginWidget> widgets(Context pluginContext);
}
