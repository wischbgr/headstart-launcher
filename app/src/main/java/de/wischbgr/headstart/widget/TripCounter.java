package de.wischbgr.headstart.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;
import java.util.List;

/**
 * Trip distance from the GPS fixes that reach Headstart (fed by {@link LocationHub}). A new trip
 * starts on {@link #reset()} or by itself after {@link #AUTO_RESET_MS} without movement (parked,
 * unit asleep). Distance only counts while moving, with a good fix and fixes close together, so
 * GPS jitter while standing and gaps (Headstart in the background) don't add up.
 * Kept in its own preferences file. Main thread only.
 */
public final class TripCounter {

    /** Default for {@link #setAutoResetMs}: two hours. */
    static final long AUTO_RESET_MS = 120 * 60 * 1000L;
    private static final float MAX_ACCURACY_M = 25f;
    private static final float MOVING_MPS = 1.0f; // 3.6 km/h
    private static final double MAX_GAP_S = 10;
    private static final long SAVE_EVERY_MS = 10_000;

    private static final String K_DISTANCE = "distance_m";
    private static final String K_START = "start";
    private static final String K_LAST_MOVE = "last_move";

    /** Told about every change (new distance, reset). */
    public interface Listener {
        void onTripChanged();
    }

    private static TripCounter instance;

    public static TripCounter get(Context context) {
        if (instance == null) instance = new TripCounter(context.getApplicationContext());
        return instance;
    }

    private final SharedPreferences sp;
    private final List<Listener> listeners = new ArrayList<>();
    private double distanceM;
    private long start;
    private long lastMove;
    private long savedAt;
    private Location prev;
    private long autoResetMs = AUTO_RESET_MS;

    private TripCounter(Context app) {
        sp = app.getSharedPreferences("trip", Context.MODE_PRIVATE);
        distanceM = Double.longBitsToDouble(sp.getLong(K_DISTANCE, Double.doubleToLongBits(0)));
        start = sp.getLong(K_START, System.currentTimeMillis());
        lastMove = sp.getLong(K_LAST_MOVE, 0);
        if (!sp.contains(K_START)) save();
    }

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public double distanceM() {
        return distanceM;
    }

    /** Wall-clock start of the trip (ms). */
    public long start() {
        return start;
    }

    /**
     * After how long without moving a new trip starts by itself; 0: never. The Trip widget's
     * setting (there is one counter: with several Trip widgets, the last one set wins).
     */
    public void setAutoResetMs(long ms) {
        autoResetMs = ms;
        checkAutoReset();
    }

    /** Starts a new trip if the car hasn't moved for the auto-reset time. */
    public void checkAutoReset() {
        long now = System.currentTimeMillis();
        if (autoResetMs > 0 && lastMove > 0 && now - lastMove >= autoResetMs) reset();
    }

    public void reset() {
        distanceM = 0;
        start = System.currentTimeMillis();
        lastMove = 0;
        prev = null;
        save();
        notifyChanged();
    }

    void onLocation(Location l) {
        checkAutoReset();
        if (!l.hasAccuracy() || l.getAccuracy() > MAX_ACCURACY_M) return;
        boolean moving = l.hasSpeed() && l.getSpeed() >= MOVING_MPS;
        if (moving) {
            if (prev != null) {
                double dt = (l.getElapsedRealtimeNanos() - prev.getElapsedRealtimeNanos()) / 1e9;
                double d = prev.distanceTo(l);
                // Skip gaps and jumps that the speed can't explain.
                double plausible = Math.max(l.getSpeed(), prev.hasSpeed() ? prev.getSpeed() : 0) * dt * 1.5 + 20;
                if (dt > 0 && dt <= MAX_GAP_S && d <= plausible) distanceM += d;
            }
            lastMove = System.currentTimeMillis();
            prev = l;
        } else {
            prev = null; // standing: don't sum up the jitter
        }
        long now = System.currentTimeMillis();
        if (now - savedAt >= SAVE_EVERY_MS) save();
        notifyChanged();
    }

    private void save() {
        savedAt = System.currentTimeMillis();
        sp.edit().putLong(K_DISTANCE, Double.doubleToLongBits(distanceM))
                .putLong(K_START, start).putLong(K_LAST_MOVE, lastMove).apply();
    }

    private void notifyChanged() {
        for (Listener l : new ArrayList<>(listeners)) l.onTripChanged();
    }
}
