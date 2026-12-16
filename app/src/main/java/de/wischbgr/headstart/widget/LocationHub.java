package de.wischbgr.headstart.widget;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.OnNmeaMessageListener;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * One GPS subscription shared by the driving widgets (speed, altitude, compass, trip). Runs while
 * at least one of them is attached. Besides the fixes it reads the NMEA GGA sentences for the
 * altitude above sea level (Location only has the WGS84 ellipsoid height on Android 10) and
 * measures the time between fixes, which the widgets use as their animation duration.
 * Main thread only.
 */
public final class LocationHub {

    private static final String TAG = "LocationHub";
    /** A fix older than this counts as lost. */
    static final long STALE_MS = 5000;
    private static final long MIN_ANIM_MS = 200, MAX_ANIM_MS = 2000, DEFAULT_ANIM_MS = 1000;

    /** Receives fixes and state changes (permission, provider, fix lost). */
    public interface Listener {
        /** A new fix; animate to its values over {@code animMs}. */
        void onFix(Location location, long animMs);

        /** Permission, provider or freshness changed; redraw the state. */
        void onStatus();
    }

    private static LocationHub instance;

    public static LocationHub get(Context context) {
        if (instance == null) instance = new LocationHub(context.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final LocationManager lm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private boolean running;
    private Location last;
    private long lastFixAt;
    private long animMs = DEFAULT_ANIM_MS;
    private boolean wasFresh;
    private double mslAltitude = Double.NaN;
    private long mslAt;
    /**
     * Permission and provider state, kept here because the widgets ask while drawing every frame
     * and each system query is a binder call that can block 20-50 ms when the system is busy.
     */
    private boolean granted;
    private boolean gpsOn;

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            long now = SystemClock.elapsedRealtime();
            if (last != null) {
                long gap = now - lastFixAt;
                if (gap <= MAX_ANIM_MS) {
                    // Smoothed, so one late fix doesn't stretch the next animation much.
                    animMs = clamp(Math.round(animMs * 0.7 + gap * 0.3), MIN_ANIM_MS, MAX_ANIM_MS);
                }
            }
            last = location;
            lastFixAt = now;
            TripCounter.get(app).onLocation(location);
            wasFresh = true;
            for (Listener l : new ArrayList<>(listeners)) l.onFix(location, animMs);
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
            gpsOn = true;
            notifyStatus();
        }

        @Override
        public void onProviderDisabled(String provider) {
            gpsOn = false;
            notifyStatus();
        }
    };

    /** $xxGGA,time,lat,N/S,lon,E/W,quality,sats,hdop,altitude,M,geoid,M,... */
    private final OnNmeaMessageListener nmeaListener = (message, timestamp) -> {
        if (message.length() < 7 || !message.startsWith("GGA", 3)) return;
        String[] f = message.split(",", -1);
        if (f.length < 10 || f[6].isEmpty() || f[6].equals("0") || f[9].isEmpty()) return;
        try {
            mslAltitude = Double.parseDouble(f[9]);
            mslAt = SystemClock.elapsedRealtime();
        } catch (NumberFormatException ignored) {
            // malformed sentence
        }
    };

    private final Runnable staleCheck = new Runnable() {
        @Override
        public void run() {
            boolean fresh = isFresh();
            if (fresh != wasFresh) {
                wasFresh = fresh;
                notifyStatus();
            }
            main.postDelayed(this, 1000);
        }
    };

    private LocationHub(Context app) {
        this.app = app;
        this.lm = app.getSystemService(LocationManager.class);
    }

    public void add(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
        start();
        if (isFresh()) l.onFix(last, 0);
    }

    public void remove(Listener l) {
        listeners.remove(l);
        if (listeners.isEmpty()) stop();
    }

    /** Try again to start, e.g. after the location permission was granted. */
    public void retry() {
        if (!running && !listeners.isEmpty()) {
            start();
            notifyStatus();
        }
    }

    /** Asks the system only until granted: revoking the permission restarts the app. */
    public boolean permitted() {
        if (!granted) {
            granted = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        }
        return granted;
    }

    /** While running, the location listener keeps this current. */
    public boolean providerEnabled() {
        if (!running) gpsOn = lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        return gpsOn;
    }

    public boolean isFresh() {
        return last != null && SystemClock.elapsedRealtime() - lastFixAt < STALE_MS;
    }

    /** Smoothed time between fixes (ms): how long the widgets take to glide to a new value. */
    public long animMs() {
        return animMs;
    }

    /** The latest fix (may be stale), or null. */
    public Location last() {
        return last;
    }

    /** Altitude above mean sea level from NMEA, or NaN if there is no recent GGA sentence. */
    public double mslAltitude() {
        return SystemClock.elapsedRealtime() - mslAt < STALE_MS ? mslAltitude : Double.NaN;
    }

    private void start() {
        if (running || lm == null || !permitted()) return;
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, locationListener, Looper.getMainLooper());
            lm.addNmeaListener(nmeaListener, main);
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l != null && last == null) last = l;
            gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
            running = true;
            main.post(staleCheck);
        } catch (SecurityException | IllegalArgumentException e) {
            Log.w(TAG, "location updates failed", e);
        }
    }

    private void stop() {
        if (!running) return;
        running = false;
        main.removeCallbacks(staleCheck);
        lm.removeUpdates(locationListener);
        lm.removeNmeaListener(nmeaListener);
    }

    private void notifyStatus() {
        for (Listener l : new ArrayList<>(listeners)) l.onStatus();
    }

    private static long clamp(long v, long min, long max) {
        return Math.max(min, Math.min(max, v));
    }
}
