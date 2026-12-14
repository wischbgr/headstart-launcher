package de.wischbgr.headstart.widget;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.Locale;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.WidgetCardView;

/**
 * GPS: speed, satellites (used / in view), heading and accuracy, from Android's location
 * service. Needs the location permission: without it the card asks for it on tap.
 */
public class GpsWidgetView extends WidgetCardView {

    private static final String TAG = "GpsWidget";
    private static final int REQ_LOCATION = 0x6750;
    /** Tap opens the first installed: GPS Test (Chartcross), then the head unit's GPS app. */
    private static final String[] OPEN_APPS = {"com.chartcross.gpstest", "android.car.app.gps"};
    /** Header (icon + "GPS") by state: no satellites / off, no fix, poor fix, good fix. */
    private static final int RED = 0xFFEF5350;
    private static final int ORANGE = 0xFFFFA726;
    private static final int YELLOW = 0xFFFFEE58;
    private static final int GREEN = 0xFF66BB6A;
    private static final float GOOD_ACCURACY_M = 10f;
    private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private final LocationManager lm;
    private boolean listening;
    private Location last;
    private long lastFixAt;
    private int used, inView;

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

    private boolean permitted() {
        return getContext().checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void openApp() {
        if (!permitted()) {
            Activity a = activity();
            if (a != null) a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
            return;
        }
        Context c = getContext();
        for (String pkg : OPEN_APPS) {
            Intent launch = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch == null) continue;
            try {
                c.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "open " + pkg + " failed", e);
            }
        }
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
            float kmh = last.hasSpeed() ? last.getSpeed() * 3.6f : 0f;
            setTitle(String.format(Locale.getDefault(), "%.0f km/h", kmh));
            String sub = sats;
            if (last.hasBearing() && kmh >= 3) {
                int deg = Math.round(last.getBearing()) % 360;
                sub += " · " + DIRS[Math.round(deg / 45f) % 8] + " " + deg + "°";
            }
            setSubtitle(sub);
            setCaption(c.getString(R.string.builtin_gps)
                    + (last.hasAccuracy() ? String.format(Locale.ROOT, " · ±%.0f m", last.getAccuracy()) : ""));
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
