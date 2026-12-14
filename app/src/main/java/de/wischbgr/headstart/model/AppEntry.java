package de.wischbgr.headstart.model;

import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.os.UserHandle;

/** One launchable activity, with its label and a pre-rendered icon. */
public final class AppEntry {

    public final ComponentName component;
    public final UserHandle user;
    public final String label;
    /** Pre-rasterized icon (a HARDWARE bitmap when possible), so drawing it costs almost nothing. */
    public final Bitmap icon;
    public final int appFlags;
    /** Dominant colour of the icon (opaque), used for tinted drawer panels. */
    public final int color;
    /** Stable key: the flattened component name. */
    public final String key;

    public AppEntry(ComponentName component, UserHandle user, String label, Bitmap icon, int color, int appFlags) {
        this.component = component;
        this.user = user;
        this.label = label;
        this.icon = icon;
        this.appFlags = appFlags;
        this.color = color;
        this.key = component.flattenToString();
    }

    public String packageName() {
        return component.getPackageName();
    }

    /** System apps can only be uninstalled if they have an update installed (that removes the update). */
    public boolean canUninstall() {
        boolean system = (appFlags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean updated = (appFlags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        return !system || updated;
    }
}
