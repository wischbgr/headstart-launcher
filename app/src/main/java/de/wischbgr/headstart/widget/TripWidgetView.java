package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.location.Location;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.widget.Toast;

import java.util.Date;
import java.util.Locale;

import de.wischbgr.headstart.R;

/**
 * Trip distance from {@link TripCounter}. A tap starts a new trip; one also starts by itself
 * after two hours without moving. Counts only while Headstart gets GPS fixes (in front).
 */
public class TripWidgetView extends DriveWidgetView implements TripCounter.Listener {

    private static final long RESET_ANIM_MS = 600;

    private final TripCounter trip;
    private final SmoothValue km = new SmoothValue(false);

    public TripWidgetView(Context context) {
        super(context, R.drawable.ic_trip, R.string.builtin_trip, 0xFFFFA726);
        trip = TripCounter.get(context);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        trip.addListener(this);
        trip.checkAutoReset();
        km.set((float) (trip.distanceM() / 1000), 0, now());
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
        float target = (float) (trip.distanceM() / 1000);
        long now = now();
        km.set(target, target < km.value(now) ? RESET_ANIM_MS : glideMs(hub.animMs()), now);
        postInvalidateOnAnimation();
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
        String line = hub.permitted() ? since() : getContext().getString(R.string.drive_tap_to_allow);
        drawValue(c, body, text, "km", "888.8", line, false);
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
