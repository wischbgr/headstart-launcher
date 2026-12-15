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
        HostStyle.setTrackAnimationProvider(prefs::getTrackAnim);
        dashboard = new DashboardStore(this);
        dashboard.load(prefs.getGridCols(), prefs.getGridRows());
        apps = new AppRepository(this);
        apps.start();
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
