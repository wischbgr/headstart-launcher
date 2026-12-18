package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.location.Location;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.widget.Toast;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * Trip distance from {@link TripCounter}. A tap starts a new trip; one also starts by itself
 * after a while without moving (setting: off, 1, 2 or 8 hours). Counts only while Headstart gets
 * GPS fixes (in front). Settings also: km or miles, start time shown or not.
 */
public class TripWidgetView extends DriveWidgetView implements TripCounter.Listener, ConfigurableWidget {

    private static final long RESET_ANIM_MS = 600;
    private static final double M_PER_MILE = 1609.344;
    private static final String K_AUTO = "auto_reset", K_START = "start_time";
    private static final String[] AUTO_HOURS = {"0", "1", "2", "8"};

    private boolean miles;
    private boolean showStart = true;

    private final TripCounter trip;
    private final SmoothValue km = new SmoothValue(false);

    public TripWidgetView(Context context) {
        super(context, R.drawable.ic_trip, R.string.builtin_trip, 0xFFFFA726);
        trip = TripCounter.get(context);
    }

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        CharSequence[] names = new CharSequence[AUTO_HOURS.length];
        names[0] = c.getText(R.string.trip_auto_off);
        for (int i = 1; i < names.length; i++) {
            names[i] = c.getString(R.string.trip_auto_hint, Integer.parseInt(AUTO_HOURS[i]));
        }
        return Arrays.asList(
                WidgetSetting.choice(K_AUTO, c.getText(R.string.trip_auto), AUTO_HOURS, names, "2"),
                WidgetSetting.onOff(K_START, c.getText(R.string.trip_start_time), true),
                unitSetting(c, "km", "mi"));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        trip.setAutoResetMs(Integer.parseInt(values.choice(K_AUTO)) * 3_600_000L);
        showStart = values.isOn(K_START);
        boolean was = miles;
        miles = UNIT_IMPERIAL.equals(values.choice(K_UNIT));
        if (was != miles) km.set(distance(), 0, now()); // no glide from the other unit
        invalidate();
    }

    /** Trip distance in the chosen unit (km or miles); "km" holds it. */
    private float distance() {
        return (float) (trip.distanceM() / (miles ? M_PER_MILE : 1000));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        trip.addListener(this);
        trip.checkAutoReset();
        km.set(distance(), 0, now());
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        trip.removeListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) trip.checkAutoReset();
    }

    @Override
    protected void onNewFix(Location l, long animMs, long now) {
        // TripCounter has the fix already and tells us via onTripChanged.
    }

    @Override
    public void onTripChanged() {
        float target = distance();
        long now = now();
        km.set(target, target < km.value(now) ? RESET_ANIM_MS : glideMs(hub.animMs()), now);
        postInvalidateOnAnimation();
    }

    /** A tap resets the trip: that stays. */
    @Override
    public CharSequence defaultTapName() {
        return null;
    }

    @Override
    protected void onDriveTap() {
        trip.reset();
        Toast.makeText(getContext(), R.string.trip_reset_done, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected boolean drawBody(Canvas c, long now) {
        float v = Math.max(0f, km.value(now));
        String text = String.format(Locale.getDefault(), v < 100 ? "%.1f" : "%.0f", v);
        String line = !hub.permitted() ? getContext().getString(R.string.drive_tap_to_allow)
                : showStart ? since() : null;
        drawValue(c, body, text, miles ? "mi" : "km", "888.8", line, false);
        return km.animating(now);
    }

    private String since() {
        long start = trip.start();
        Context ctx = getContext();
        String when = DateUtils.isToday(start)
                ? DateFormat.getTimeFormat(ctx).format(new Date(start))
                : DateUtils.formatDateTime(ctx, start, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
        return ctx.getString(R.string.trip_since, when);
    }
}
