package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.location.Location;

import java.util.Arrays;
import java.util.List;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * Heading of travel (GPS bearing, so only while moving): a compass rose that turns so the marker
 * at the top shows the heading. Wide widgets show the direction as text next to the rose,
 * otherwise the degrees sit in the middle of it. Standing still keeps the last heading.
 * Settings: text (direction, degrees or both) and rose (turns with the heading, or north up
 * with the marker moving round the ring).
 */
public class CompassWidgetView extends DriveWidgetView implements ConfigurableWidget {

    private static final String K_TEXT = "text", K_ROSE = "rose";
    private static final String TEXT_DIR = "dir", TEXT_DEG = "deg", TEXT_BOTH = "both";
    private static final String ROSE_TURNS = "turns", ROSE_NORTH = "north";

    private static final float MIN_KMH = 3f;
    private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] CARDINAL = {"N", "E", "S", "W"};
    private static final int NORTH_RED = 0xFFEF5350;

    private final SmoothValue heading = new SmoothValue(true);
    private boolean moving;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path markerPath = new Path();
    private final RectF textArea = new RectF();
    private String textMode = TEXT_BOTH;
    private boolean northUp;

    public CompassWidgetView(Context context) {
        super(context, R.drawable.ic_compass, R.string.builtin_compass, 0xFFAB47BC);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        letters.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        letters.setTextAlign(Paint.Align.CENTER);
        marker.setColor(tint);
    }

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Arrays.asList(
                WidgetSetting.choice(K_TEXT, c.getText(R.string.compass_text),
                        new String[]{TEXT_DIR, TEXT_DEG, TEXT_BOTH},
                        new CharSequence[]{c.getText(R.string.compass_text_dir), c.getText(R.string.compass_text_deg),
                                c.getText(R.string.compass_text_both)}, TEXT_BOTH),
                WidgetSetting.choice(K_ROSE, c.getText(R.string.compass_rose),
                        new String[]{ROSE_TURNS, ROSE_NORTH},
                        new CharSequence[]{c.getText(R.string.compass_rose_turns),
                                c.getText(R.string.compass_rose_north)}, ROSE_TURNS));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        textMode = values.choice(K_TEXT);
        northUp = ROSE_NORTH.equals(values.choice(K_ROSE));
        invalidate();
    }

    @Override
    protected void onNewFix(Location l, long animMs, long now) {
        moving = l.hasBearing() && l.hasSpeed() && l.getSpeed() * 3.6f >= MIN_KMH;
        if (moving) heading.set(l.getBearing(), animMs, now);
    }

    @Override
    protected boolean drawBody(Canvas c, long now) {
        String problem = problem();
        boolean known = heading.hasValue();
        boolean live = problem == null && moving && known;
        float deg = known ? heading.value(now) : 0f;

        boolean wide = body.width() >= body.height() * 1.7f;
        float rad = (wide ? body.height() : Math.min(body.width(), body.height())) / 2f;
        float cx = wide ? body.left + rad : body.centerX();
        float cy = body.centerY();
        drawRose(c, cx, cy, rad, deg);

        int d = Math.round(deg) % 360;
        String degrees = known ? d + "°" : "--";
        String dir = known ? DIRS[Math.round(deg / 45f) % 8] : "--";
        boolean showDir = !TEXT_DEG.equals(textMode);
        if (wide) {
            textArea.set(cx + rad + 10 * density, body.top, body.right, body.bottom);
            String line = problem != null ? problem
                    : !moving ? getContext().getString(R.string.drive_standing)
                    : TEXT_BOTH.equals(textMode) ? degrees : null;
            drawValue(c, textArea, showDir ? dir : degrees, "", showDir ? "NW" : "888°", line, !live);
        } else {
            float in = rad * 0.36f;
            textArea.set(cx - in, cy - in * 0.6f, cx + in, cy + in * 0.6f);
            boolean dirOnly = TEXT_DIR.equals(textMode);
            drawValue(c, textArea, dirOnly ? dir : degrees, "", dirOnly ? "NW" : "888°", null, !live);
        }
        return known && heading.animating(now);
    }

    /** North up: the rose stands still and the marker moves round to the heading. */
    private void drawRose(Canvas c, float cx, float cy, float rad, float heading) {
        float deg = northUp ? 0f : heading;
        float stroke = Math.max(1.5f, rad * 0.035f);
        ring.setColor(fg3);
        ring.setStrokeWidth(stroke);
        c.drawCircle(cx, cy, rad - stroke, ring);

        // Ticks every 10°, longer at 45° and 90°; the rose turns against the heading.
        c.save();
        c.rotate(-deg, cx, cy);
        float outer = rad - stroke * 2.5f;
        for (int a = 0; a < 360; a += 10) {
            boolean major = a % 90 == 0, mid = a % 45 == 0;
            ring.setColor(major || mid ? fg2 : fg3);
            ring.setStrokeWidth(major ? stroke * 1.6f : stroke);
            float len = rad * (major ? 0.12f : mid ? 0.09f : 0.05f);
            c.drawLine(cx, cy - outer, cx, cy - outer + len, ring);
            c.rotate(10, cx, cy);
        }
        c.restore();

        // N E S W stay upright while they move round.
        letters.setTextSize(rad * 0.2f);
        float lr = rad * 0.55f;
        float half = (letters.ascent() + letters.descent()) / 2f;
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90 - deg);
            float x = cx + (float) Math.sin(a) * lr;
            float y = cy - (float) Math.cos(a) * lr - half;
            letters.setColor(i == 0 ? NORTH_RED : fg);
            c.drawText(CARDINAL[i], x, y, letters);
        }

        // Marker: at the top (the rose turns), or round the ring at the heading (north up).
        if (northUp) {
            c.save();
            c.rotate(heading, cx, cy);
        }
        float mw = rad * 0.13f, mh = rad * 0.16f, top = cy - rad - stroke * 0.5f;
        markerPath.rewind();
        markerPath.moveTo(cx - mw, top);
        markerPath.lineTo(cx + mw, top);
        markerPath.lineTo(cx, top + mh);
        markerPath.close();
        c.drawPath(markerPath, marker);
        if (northUp) c.restore();
    }
}
