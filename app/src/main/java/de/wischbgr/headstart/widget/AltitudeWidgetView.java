package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.location.Location;

import java.util.Locale;

import de.wischbgr.headstart.R;

/**
 * Altitude above sea level, from the GPS NMEA GGA sentence; falls back to the GPS height above
 * the WGS84 ellipsoid (tens of metres off in places) when the receiver sends no NMEA.
 */
public class AltitudeWidgetView extends DriveWidgetView {

    private final SmoothValue metres = new SmoothValue(false);
    private String accuracy;

    public AltitudeWidgetView(Context context) {
        super(context, R.drawable.ic_altitude, R.string.builtin_altitude, 0xFF8D9E5A);
    }

    @Override
    protected void onNewFix(Location l, long animMs, long now) {
        double msl = hub.mslAltitude();
        if (Double.isNaN(msl)) {
            if (!l.hasAltitude()) return;
            msl = l.getAltitude();
        }
        metres.set((float) msl, animMs, now);
        accuracy = l.hasVerticalAccuracy()
                ? String.format(Locale.ROOT, "±%.0f m", l.getVerticalAccuracyMeters()) : null;
    }

    @Override
    protected boolean drawBody(Canvas c, long now) {
        String problem = problem();
        boolean live = problem == null && metres.hasValue();
        String text = live ? String.valueOf(Math.round(metres.value(now))) : "--";
        drawValue(c, body, text, "m", "8888", problem != null ? problem : accuracy, !live);
        return live && metres.animating(now);
    }
}
