package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.location.Location;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * Altitude above sea level, from the GPS NMEA GGA sentence; falls back to the GPS height above
 * the WGS84 ellipsoid (tens of metres off in places) when the receiver sends no NMEA.
 * Settings: accuracy line shown or not, metres or feet.
 */
public class AltitudeWidgetView extends DriveWidgetView implements ConfigurableWidget {

    private static final float FT_PER_M = 3.28084f;
    private static final String K_ACCURACY = "accuracy";

    private final SmoothValue metres = new SmoothValue(false);
    /** Vertical accuracy (m), NaN if the fix has none. */
    private float accuracyM = Float.NaN;
    private boolean showAccuracy = true;
    private boolean feet;

    public AltitudeWidgetView(Context context) {
        super(context, R.drawable.ic_altitude, R.string.builtin_altitude, 0xFF8D9E5A);
    }

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Arrays.asList(
                WidgetSetting.onOff(K_ACCURACY, c.getText(R.string.altitude_accuracy), true),
                unitSetting(c, "m", "ft"));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        showAccuracy = values.isOn(K_ACCURACY);
        feet = UNIT_IMPERIAL.equals(values.choice(K_UNIT));
        invalidate();
    }

    @Override
    protected void onNewFix(Location l, long animMs, long now) {
        double msl = hub.mslAltitude();
        if (Double.isNaN(msl)) {
            if (!l.hasAltitude()) return;
            msl = l.getAltitude();
        }
        metres.set((float) msl, animMs, now);
        accuracyM = l.hasVerticalAccuracy() ? l.getVerticalAccuracyMeters() : Float.NaN;
    }

    @Override
    protected boolean drawBody(Canvas c, long now) {
        String problem = problem();
        boolean live = problem == null && metres.hasValue();
        float f = feet ? FT_PER_M : 1f;
        String unit = feet ? "ft" : "m";
        String text = live ? String.valueOf(Math.round(metres.value(now) * f)) : "--";
        String accuracy = showAccuracy && !Float.isNaN(accuracyM)
                ? String.format(Locale.ROOT, "±%.0f %s", accuracyM * f, unit) : null;
        drawValue(c, body, text, unit, feet ? "88888" : "8888", problem != null ? problem : accuracy, !live);
        return live && metres.animating(now);
    }
}
