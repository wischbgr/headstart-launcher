package de.wischbgr.headstart.widget;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetCardView;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * GPS status: fix accuracy and satellites (used / in view), from Android's location service.
 * Speed and heading have their own widgets. Setting: which of the two is the big line. Needs the
 * location permission: without it the card asks for it on tap.
 */
public class GpsWidgetView extends WidgetCardView implements ConfigurableWidget, TapActionWidget {

    private static final String K_BIG = "big";
    private static final String BIG_ACCURACY = "accuracy", BIG_SATS = "sats";

    private static final String TAG = "GpsWidget";
    private static final int REQ_LOCATION = 0x6750;
    /** Header (icon + "GPS") by state: no satellites / off, no fix, poor fix, good fix. */
    private static final int RED = 0xFFEF5350;
    private static final int ORANGE = 0xFFFFA726;
    private static final int YELLOW = 0xFFFFEE58;
    private static final int GREEN = 0xFF66BB6A;
    private static final float GOOD_ACCURACY_M = 5f;

    private final LocationManager lm;
    private boolean listening;
    private Location last;
    private long lastFixAt;
    private int used, inView;
    private boolean satsBig;

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            last = location;
            lastFixAt = SystemClock.elapsedRealtime();
            refresh();
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
            refresh();
        }

        @Override
        public void onProviderDisabled(String provider) {
            refresh();
        }
    };

    private final GnssStatus.Callback gnssCallback = new GnssStatus.Callback() {
        @Override
        public void onSatelliteStatusChanged(GnssStatus status) {
            int u = 0;
            int n = status.getSatelliteCount();
            for (int i = 0; i < n; i++) if (status.usedInFix(i)) u++;
            used = u;
            inView = n;
            refresh();
        }

        @Override
        public void onStopped() {
            used = 0;
            inView = 0;
            refresh();
        }
    };

    private final Runnable staleCheck = new Runnable() {
        @Override
        public void run() {
            refresh();
            postDelayed(this, 5000);
        }
    };

    public GpsWidgetView(Context context) {
        super(context, R.drawable.ic_satellite, 0xFF26A69A);
        lm = context.getSystemService(LocationManager.class);
        setCaption(context.getString(R.string.builtin_gps));
    }

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Collections.singletonList(WidgetSetting.choice(K_BIG, c.getText(R.string.gps_big),
                new String[]{BIG_ACCURACY, BIG_SATS},
                new CharSequence[]{c.getText(R.string.gps_big_accuracy), c.getText(R.string.gps_big_sats)},
                BIG_ACCURACY));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        satsBig = BIG_SATS.equals(values.choice(K_BIG));
        refresh();
    }

    private boolean permitted() {
        return getContext().checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private java.util.function.BooleanSupplier tapAction;

    @Override
    public CharSequence defaultTapName() {
        return getContext().getText(R.string.action_gps_app);
    }

    @Override
    public void setTapAction(java.util.function.BooleanSupplier action) {
        tapAction = action;
    }

    @Override
    protected void openApp() {
        if (!permitted()) {
            Activity a = activity();
            if (a != null) a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
            return;
        }
        if (tapAction == null || !tapAction.getAsBoolean()) DriveWidgetView.openGpsApp(getContext());
    }

    private Activity activity() {
        Context c = getContext();
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    /** Coming back from the permission dialog: start if it was granted. */
    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && !listening) start();
    }

    private void start() {
        if (listening || lm == null) {
            refresh();
            return;
        }
        if (!permitted()) {
            refresh();
            return;
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, locationListener, Looper.getMainLooper());
            lm.registerGnssStatusCallback(gnssCallback, getHandler());
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l != null) last = l;
            listening = true;
            post(staleCheck);
        } catch (SecurityException | IllegalArgumentException e) {
            Log.w(TAG, "location updates failed", e);
        }
        refresh();
    }

    private void stop() {
        if (!listening) return;
        listening = false;
        removeCallbacks(staleCheck);
        lm.removeUpdates(locationListener);
        lm.unregisterGnssStatusCallback(gnssCallback);
    }

    private void refresh() {
        Context c = getContext();
        if (!permitted()) {
            setTitle(c.getString(R.string.car_gps_no_permission));
            setSubtitle(c.getString(R.string.car_gps_tap_to_allow));
            resetHeaderColor();
            return;
        }
        if (lm != null && !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            setTitle(c.getString(R.string.car_gps_off));
            setSubtitle(null);
            setHeaderColor(RED, true);
            return;
        }
        boolean fresh = last != null && SystemClock.elapsedRealtime() - lastFixAt < 5000;
        String sats = c.getString(R.string.car_gps_sats, used, inView);
        if (fresh) {
            String accuracy = last.hasAccuracy()
                    ? String.format(Locale.getDefault(), "±%.0f m", last.getAccuracy())
                    : c.getString(R.string.car_gps_fix);
            setTitle(satsBig ? sats : accuracy);
            setSubtitle(satsBig ? accuracy : sats);
            setCaption(c.getString(R.string.builtin_gps));
            boolean good = last.hasAccuracy() && last.getAccuracy() <= GOOD_ACCURACY_M;
            setHeaderColor(good ? GREEN : YELLOW, true);
        } else {
            setTitle(c.getString(R.string.car_gps_no_fix));
            setSubtitle(sats);
            setCaption(c.getString(R.string.builtin_gps));
            setHeaderColor(inView == 0 ? RED : ORANGE, true);
        }
    }
}
