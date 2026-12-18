package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.location.Location;

import java.util.Arrays;
import java.util.List;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * GPS speed: a big number inside a 240° arc gauge with a tick every 20. Settings: gauge end
 * (120–260), gauge shown or not, km/h or mph.
 */
public class SpeedWidgetView extends DriveWidgetView implements ConfigurableWidget {

    private static final float START = 150f, SWEEP = 240f;
    private static final float KMH_PER_MPH = 1.609344f;
    private static final String K_MAX = "max", K_GAUGE = "gauge";
    private static final String[] MAXES = {"120", "160", "200", "260"};

    private int max = 200;
    private boolean gauge = true;
    private boolean mph;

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
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Arrays.asList(
                WidgetSetting.choice(K_MAX, c.getText(R.string.speed_max), MAXES, MAXES, "200"),
                WidgetSetting.onOff(K_GAUGE, c.getText(R.string.speed_gauge), true),
                unitSetting(c, "km/h", "mph"));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        max = Integer.parseInt(values.choice(K_MAX));
        gauge = values.isOn(K_GAUGE);
        mph = UNIT_IMPERIAL.equals(values.choice(K_UNIT));
        invalidate();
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
        float v = live ? kmh.value(now) / (mph ? KMH_PER_MPH : 1f) : 0f;
        String unit = mph ? "mph" : "km/h";
        String text = live ? String.valueOf(Math.round(v)) : "--";
        if (!gauge) {
            drawValue(c, body, text, "", "188", problem != null ? problem : unit, !live);
            return live && kmh.animating(now);
        }

        // The arc covers 1.5 r in height (top to the ends at 30° below the centre).
        float r = Math.min(body.width() / 2.1f, body.height() / 1.62f);
        float stroke = r * 0.11f;
        float cx = body.centerX();
        float cy = body.top + (body.height() - 1.5f * r - stroke) / 2f + stroke / 2f + r;
        arc.set(cx - r, cy - r, cx + r, cy + r);

        track.setStrokeWidth(stroke);
        track.setColor(fg3);
        c.drawArc(arc, START, SWEEP, false, track);
        // A tick every 20, inside the arc.
        ticks.setColor(fg3);
        ticks.setStrokeWidth(Math.max(1f, stroke * 0.22f));
        float t0 = r - stroke * 1.05f, t1 = r - stroke * 1.55f;
        int steps = max / 20;
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(START + SWEEP * i / steps);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            c.drawLine(cx + cos * t0, cy + sin * t0, cx + cos * t1, cy + sin * t1, ticks);
        }
        float sweep = SWEEP * Math.min(1f, v / max);
        if (sweep > 0f) {
            // The round end makes even a tiny sweep a whole dot: it fades in over the first stretch
            // as long as the end is wide, instead of popping up at the first km/h.
            float capDeg = (float) Math.toDegrees(stroke / r);
            fill.setStrokeWidth(stroke);
            fill.setAlpha(Math.round(255 * Math.min(1f, sweep / capDeg)));
            c.drawArc(arc, START, sweep, false, fill);
        }

        // Number in the middle; unit (or why there is none) in the gap at the bottom.
        inner.set(cx - r * 0.7f, cy - r * 0.5f, cx + r * 0.7f, cy + r * 0.66f);
        drawValue(c, inner, text, "", "188", problem != null ? problem : unit, !live);
        return live && kmh.animating(now);
    }
}
