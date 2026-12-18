package de.wischbgr.headstart.widget;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.location.Location;
import android.util.Log;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.WidgetSetting;

/**
 * Base of the driving widgets (speed, altitude, heading, trip): a {@link PanelWidgetView} fed by
 * {@link LocationHub}; values glide to each new fix. Tapping asks for the location permission if
 * it is missing, otherwise runs the user's Tap action, else {@link #onDriveTap()} (by default:
 * nothing; Trip resets). A widget that does nothing on a tap doesn't take it (no ripple; the tap
 * reaches the dashboard behind it).
 */
abstract class DriveWidgetView extends PanelWidgetView implements LocationHub.Listener, TapActionWidget {

    private static final String TAG = "DriveWidget";
    private static final int REQ_LOCATION = 0x6750;
    /** The GPS card's tap opens the first installed: GPS Test (Chartcross), then the head unit's GPS app. */
    static final String[] GPS_APPS = {"com.chartcross.gpstest", "android.car.app.gps"};
    /** Speed below this counts as standing (GPS speed jitters around 1 km/h when parked). */
    static final float STANDING_KMH = 2f;
    /** Glide a bit longer than the fix interval, so the value is still moving when the next fix comes. */
    private static final float OVERLAP = 1.15f;

    protected final LocationHub hub;

    DriveWidgetView(Context context, int iconRes, int nameRes, int tint) {
        super(context, iconRes, nameRes, tint);
        hub = LocationHub.get(context);
    }

    /** A new fix: set the targets of the smooth values. */
    protected abstract void onNewFix(Location l, long animMs, long now);

    private java.util.function.BooleanSupplier tapAction;
    private boolean hasTapAction;

    @Override
    protected final void onTap() {
        if (!hub.permitted()) requestPermission();
        else if (tapAction == null || !tapAction.getAsBoolean()) onDriveTap();
    }

    /** Nothing by default; the user's Tap action can set one (a widget with its own tap, like Trip, returns null). */
    @Override
    public CharSequence defaultTapName() {
        return getContext().getText(R.string.action_none);
    }

    @Override
    public void setTapAction(java.util.function.BooleanSupplier action) {
        tapAction = action;
    }

    @Override
    public void setHasTapAction(boolean has) {
        hasTapAction = has;
        updateClickable();
    }

    /** The widget's own tap, after the permission and the user's action. */
    protected void onDriveTap() {
    }

    /** Taps are taken while there is something to do: ask for the permission, the user's action, an own tap. */
    private void updateClickable() {
        setClickable(!hub.permitted() || hasTapAction || defaultTapName() == null);
    }

    // ------------------------------------------------------------------ location

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        hub.add(this);
        updateClickable();
    }

    @Override
    protected void onDetachedFromWindow() {
        hub.remove(this);
        super.onDetachedFromWindow();
    }

    /** Coming back from the permission dialog: start if it was granted. */
    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) {
            hub.retry();
            invalidate();
        }
    }

    @Override
    public final void onFix(Location location, long animMs) {
        onNewFix(location, glideMs(animMs), now());
        postInvalidateOnAnimation();
    }

    @Override
    public void onStatus() {
        updateClickable(); // e.g. the permission was granted
        invalidate();
    }

    static final String K_UNIT = "unit";
    static final String UNIT_METRIC = "metric", UNIT_IMPERIAL = "imperial";

    /** The unit setting of a widget: metric or imperial, shown with the widget's unit names. */
    static WidgetSetting unitSetting(Context c, String metric, String imperial) {
        return WidgetSetting.choice(K_UNIT, c.getText(R.string.set_unit),
                new String[]{UNIT_METRIC, UNIT_IMPERIAL}, new CharSequence[]{metric, imperial}, UNIT_METRIC);
    }

    static long glideMs(long animMs) {
        return animMs <= 0 ? 0 : Math.round(animMs * OVERLAP);
    }

    /** Why there is no live value (no permission, GPS off, no fix), or null when there is one. */
    protected String problem() {
        Context c = getContext();
        if (!hub.permitted()) return c.getString(R.string.drive_tap_to_allow);
        if (!hub.providerEnabled()) return c.getString(R.string.car_gps_off);
        if (!hub.isFresh()) return c.getString(R.string.car_gps_no_fix);
        return null;
    }

    private void requestPermission() {
        Context c = getContext();
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                ((Activity) c).requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
                return;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
    }

    static void openGpsApp(Context c) {
        for (String pkg : GPS_APPS) {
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
}
