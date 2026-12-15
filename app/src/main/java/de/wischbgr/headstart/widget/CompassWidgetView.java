package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.location.Location;

import de.wischbgr.headstart.R;

/**
 * Heading of travel (GPS bearing, so only while moving): a compass rose that turns so the marker
 * at the top shows the heading. Wide widgets show the direction as text next to the rose,
 * otherwise the degrees sit in the middle of it. Standing still keeps the last heading.
 */
public class CompassWidgetView extends DriveWidgetView {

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

    public CompassWidgetView(Context context) {
        super(context, R.drawable.ic_compass, R.string.builtin_compass, 0xFFAB47BC);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        letters.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        letters.setTextAlign(Paint.Align.CENTER);
        marker.setColor(tint);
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
        if (wide) {
            textArea.set(cx + rad + 10 * density, body.top, body.right, body.bottom);
            String dir = known ? DIRS[Math.round(deg / 45f) % 8] : "--";
            String line = problem != null ? problem
                    : !moving ? getContext().getString(R.string.drive_standing) : degrees;
            drawValue(c, textArea, dir, "", "NW", line, !live);
        } else {
            float in = rad * 0.36f;
            textArea.set(cx - in, cy - in * 0.6f, cx + in, cy + in * 0.6f);
            drawValue(c, textArea, degrees, "", "888°", null, !live);
        }
        return known && heading.animating(now);
    }

    private void drawRose(Canvas c, float cx, float cy, float rad, float deg) {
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

        // Fixed marker at the top: the heading.
        float mw = rad * 0.13f, mh = rad * 0.16f, top = cy - rad - stroke * 0.5f;
        markerPath.rewind();
        markerPath.moveTo(cx - mw, top);
        markerPath.lineTo(cx + mw, top);
        markerPath.lineTo(cx, top + mh);
        markerPath.close();
        c.drawPath(markerPath, marker);
    }
}
