package de.wischbgr.headstart;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Launcher settings, stored in SharedPreferences. */
public final class Prefs {

    public static final String K_GRID_COLS = "grid_cols";
    public static final String K_GRID_ROWS = "grid_rows";
    public static final String K_SHOW_LABELS = "show_labels";
    public static final String K_ALLOW_OVERLAP = "allow_overlap";
    public static final String K_DRAWER_COLS = "drawer_cols";
    public static final String K_DRAWER_ROWS = "drawer_rows";
    public static final String K_BG_MODE = "bg_mode";
    public static final String K_BG_COLOR = "bg_color";
    public static final String K_BG_STAMP = "bg_stamp";
    public static final String K_HIDDEN = "hidden_apps";
    public static final String K_SHOW_FPS = "show_fps";
    public static final String K_DRAWER_STYLE = "drawer_style";
    /** Set when a backup was restored: the launcher rebuilds itself from the new layout. */
    public static final String K_RESTORED = "restored_at";
    /** HostStyle.TRACK_* animation of media card covers on a track change. */
    /** Removed setting (now per widget), read once by HeadstartApp to move it. */
    private static final String K_TRACK_ANIM = "track_anim";

    /** App drawer panel styles. */
    public static final String STYLE_DARK = "dark";
    public static final String STYLE_LIGHT = "light";
    public static final String STYLE_TINTED = "tinted";

    public static final String BG_COLOR = "color";
    public static final String BG_IMAGE = "image";
    /** Android's wallpaper (static or live) behind a see-through launcher window. */
    public static final String BG_SYSTEM = "system";

    public static final int DEFAULT_GRID_COLS = 48;
    public static final int DEFAULT_GRID_ROWS = 18;
    public static final int DEFAULT_BG_COLOR = 0xFF101820;

    private final SharedPreferences sp;

    Prefs(Context context) {
        sp = context.getSharedPreferences("headstart", Context.MODE_PRIVATE);
    }

    public SharedPreferences sp() {
        return sp;
    }

    public int getGridCols() {
        return sp.getInt(K_GRID_COLS, DEFAULT_GRID_COLS);
    }

    public void setGridCols(int v) {
        sp.edit().putInt(K_GRID_COLS, v).apply();
    }

    public int getGridRows() {
        return sp.getInt(K_GRID_ROWS, DEFAULT_GRID_ROWS);
    }

    public void setGridRows(int v) {
        sp.edit().putInt(K_GRID_ROWS, v).apply();
    }

    public boolean isShowLabels() {
        return sp.getBoolean(K_SHOW_LABELS, true);
    }

    public void setShowLabels(boolean v) {
        sp.edit().putBoolean(K_SHOW_LABELS, v).apply();
    }

    /** Edit mode: items may overlap when moved or resized. */
    public boolean isAllowOverlap() {
        return sp.getBoolean(K_ALLOW_OVERLAP, false);
    }

    public void setAllowOverlap(boolean v) {
        sp.edit().putBoolean(K_ALLOW_OVERLAP, v).apply();
    }

    /** 0 = automatic (derived from screen size). */
    public int getDrawerCols() {
        return sp.getInt(K_DRAWER_COLS, 0);
    }

    public void setDrawerCols(int v) {
        sp.edit().putInt(K_DRAWER_COLS, v).apply();
    }

    /** 0 = automatic (derived from screen size). */
    public int getDrawerRows() {
        return sp.getInt(K_DRAWER_ROWS, 0);
    }

    public void setDrawerRows(int v) {
        sp.edit().putInt(K_DRAWER_ROWS, v).apply();
    }

    public String getDrawerStyle() {
        return sp.getString(K_DRAWER_STYLE, STYLE_DARK);
    }

    public void setDrawerStyle(String style) {
        sp.edit().putString(K_DRAWER_STYLE, style).apply();
    }

    public String getBgMode() {
        return sp.getString(K_BG_MODE, BG_COLOR);
    }

    public int getBgColor() {
        return sp.getInt(K_BG_COLOR, DEFAULT_BG_COLOR);
    }

    public void setBgColor(int color) {
        sp.edit().putInt(K_BG_COLOR, color).putString(K_BG_MODE, BG_COLOR).apply();
    }

    public void setBgSystem() {
        sp.edit().putString(K_BG_MODE, BG_SYSTEM).apply();
    }

    public boolean isBgSystem() {
        return BG_SYSTEM.equals(getBgMode());
    }

    /** Call after a new background image has been written to {@link #backgroundFile}. */
    public void setBgImageUpdated() {
        sp.edit().putString(K_BG_MODE, BG_IMAGE).putLong(K_BG_STAMP, System.currentTimeMillis()).apply();
    }

    public Set<String> getHiddenApps() {
        return new HashSet<>(sp.getStringSet(K_HIDDEN, Collections.emptySet()));
    }

    public void setHidden(String key, boolean hidden) {
        Set<String> set = getHiddenApps();
        if (hidden) set.add(key); else set.remove(key);
        sp.edit().putStringSet(K_HIDDEN, set).apply();
    }

    public boolean isShowFps() {
        return sp.getBoolean(K_SHOW_FPS, false);
    }

    public void setShowFps(boolean v) {
        sp.edit().putBoolean(K_SHOW_FPS, v).apply();
    }

    /** A backup was restored (layout, settings and images replaced): see {@link #K_RESTORED}. */
    public void markRestored() {
        sp.edit().putLong(K_RESTORED, System.currentTimeMillis()).putLong(K_BG_STAMP, System.currentTimeMillis()).apply();
    }

    public static File backgroundFile(Context context) {
        return new File(context.getFilesDir(), "background.jpg");
    }

    /**
     * The old global track change animation (now a widget setting), removed from the preferences:
     * a HostStyle.TRACK_* value, or -1 if it was never set (or has been moved already).
     */
    public int takeOldTrackAnim() {
        if (!sp.contains(K_TRACK_ANIM)) return -1;
        int v = sp.getInt(K_TRACK_ANIM, -1);
        sp.edit().remove(K_TRACK_ANIM).apply();
        return v;
    }
}
