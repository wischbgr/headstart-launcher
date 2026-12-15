package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.location.Location;

import de.wischbgr.headstart.R;

/** GPS speed: a big km/h number inside a 240° arc gauge (0–200 km/h). */
public class SpeedWidgetView extends DriveWidgetView {

    private static final float MAX_KMH = 200f;
    private static final float START = 150f, SWEEP = 240f;

    private final SmoothValue kmh = new SmoothValue(false);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ticks = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();
    private final RectF inner = new RectF();

    public SpeedWidgetView(Context context) {
        super(context, R.drawable.ic_speed, R.string.builtin_speed, 0xFF42A5F5);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeCap(Paint.Cap.ROUND);
        fill.setColor(tint);
        ticks.setStyle(Paint.Style.STROKE);
        ticks.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    protected void onNewFix(Location l, long animMs, long now) {
        float v = l.hasSpeed() ? l.getSpeed() * 3.6f : 0f;
        kmh.set(v < STANDING_KMH ? 0f : v, animMs, now);
    }

    @Override
    protected boolean drawBody(Canvas c, long now) {
        String problem = problem();
        boolean live = problem == null && kmh.hasValue();
        float v = live ? kmh.value(now) : 0f;

        // The arc covers 1.5 r in height (top to the ends at 30° below the centre).
        float r = Math.min(body.width() / 2.1f, body.height() / 1.62f);
        float stroke = r * 0.11f;
        float cx = body.centerX();
        float cy = body.top + (body.height() - 1.5f * r - stroke) / 2f + stroke / 2f + r;
        arc.set(cx - r, cy - r, cx + r, cy + r);

        track.setStrokeWidth(stroke);
        track.setColor(fg3);
        c.drawArc(arc, START, SWEEP, false, track);
        // A tick every 20 km/h, inside the arc.
        ticks.setColor(fg3);
        ticks.setStrokeWidth(Math.max(1f, stroke * 0.22f));
        float t0 = r - stroke * 1.05f, t1 = r - stroke * 1.55f;
        for (int i = 0; i <= 10; i++) {
            double a = Math.toRadians(START + SWEEP * i / 10f);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            c.drawLine(cx + cos * t0, cy + sin * t0, cx + cos * t1, cy + sin * t1, ticks);
        }
        float sweep = SWEEP * Math.min(1f, v / MAX_KMH);
        if (sweep > 0.3f) {
            fill.setStrokeWidth(stroke);
            c.drawArc(arc, START, sweep, false, fill);
        }

        // Number in the middle; unit (or why there is none) in the gap at the bottom.
        inner.set(cx - r * 0.7f, cy - r * 0.5f, cx + r * 0.7f, cy + r * 0.66f);
        String text = live ? String.valueOf(Math.round(v)) : "--";
        drawValue(c, inner, text, "", "188", problem != null ? problem : "km/h", !live);
        return live && kmh.animating(now);
    }
}
