package de.wischbgr.headstart;

import android.app.Application;
import android.graphics.Color;

import de.wischbgr.headstart.model.AppRepository;
import de.wischbgr.headstart.plugin.HostStyle;
import de.wischbgr.headstart.model.DashboardStore;

/** Holds the process-wide singletons (settings, app list, dashboard layout). */
public class HeadstartApp extends Application {

    private static HeadstartApp instance;

    private Prefs prefs;
    private AppRepository apps;
    private DashboardStore dashboard;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = new Prefs(this);
        HostStyle.setPanelColorProvider(this::panelColor);
        dashboard = new DashboardStore(this);
        dashboard.load(prefs.getGridCols(), prefs.getGridRows());
        moveTrackAnimation();
        apps = new AppRepository(this);
        apps.start();
    }

    /** ZiQi media widgets that have the "track_anim" setting (the Audio stack hands it to its cards). */
    private static final java.util.Set<String> TRACK_ANIM_WIDGETS =
            new java.util.HashSet<>(java.util.Arrays.asList("zq_music", "zq_bt_music", "zq_audio"));
    /** The setting's values, in the order of the old preference (HostStyle.TRACK_*). */
    private static final String[] TRACK_ANIM_VALUES = {"flip", "turn", "tumble", "zoom", "slide", "door", "none"};

    /**
     * Once: the track change animation used to be one setting for all widgets; it is now a widget
     * setting. The old choice goes to the placed media widgets that have none yet.
     */
    private void moveTrackAnimation() {
        int old = prefs.takeOldTrackAnim();
        if (old <= 0 || old >= TRACK_ANIM_VALUES.length) return; // never set, or the default (flip)
        boolean changed = false;
        for (de.wischbgr.headstart.model.DashboardItem item : dashboard.getItems()) {
            if (item.builtin == null || !TRACK_ANIM_WIDGETS.contains(item.builtin)) continue;
            if (item.settings.containsKey("track_anim")) continue;
            item.settings.put("track_anim", TRACK_ANIM_VALUES[old]);
            changed = true;
        }
        if (changed) dashboard.save();
    }

    public static HeadstartApp get() {
        return instance;
    }

    public Prefs prefs() {
        return prefs;
    }

    public AppRepository apps() {
        return apps;
    }

    public DashboardStore dashboard() {
        return dashboard;
    }

    /** Panel colour of widget cards: the same as the drawer panels (Settings → drawer style). */
    private int panelColor(int tint) {
        String style = prefs.getDrawerStyle();
        if (Prefs.STYLE_LIGHT.equals(style)) return 0x1FFFFFFF;
        if (Prefs.STYLE_TINTED.equals(style)) {
            float[] hsv = new float[3];
            Color.colorToHSV(tint, hsv);
            hsv[1] = Math.min(hsv[1], 0.7f);
            hsv[2] = 0.42f;
            return Color.HSVToColor(0xD9, hsv);
        }
        return 0x59000000;
    }
}
