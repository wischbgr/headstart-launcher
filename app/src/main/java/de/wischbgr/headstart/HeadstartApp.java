package de.wischbgr.headstart;

import android.app.Application;

import de.wischbgr.headstart.model.AppRepository;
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
}
