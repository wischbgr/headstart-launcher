package de.wischbgr.headstart.widget;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.location.Location;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.animation.AnimationUtils;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.HostStyle;
import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetStyle;

/**
 * Base of the driving widgets (speed, altitude, heading, trip): a panel in the drawer style with
 * a header line (icon + name) and a drawn body. Values come from {@link LocationHub} and glide to
 * each new fix with {@link SmoothValue}; the view redraws every frame only while a value moves.
 * Tapping asks for the location permission if it is missing, otherwise {@link #onTap()}.
 */
abstract class DriveWidgetView extends View implements StyleableWidget, LocationHub.Listener {

    private static final String TAG = "DriveWidget";
    private static final int REQ_LOCATION = 0x6750;
    /** Tap opens the first installed: GPS Test (Chartcross), then the head unit's GPS app. */
    static final String[] GPS_APPS = {"com.chartcross.gpstest", "android.car.app.gps"};
    /** Speed below this counts as standing (GPS speed jitters around 1 km/h when parked). */
    static final float STANDING_KMH = 2f;
    /** Glide a bit longer than the fix interval, so the value is still moving when the next fix comes. */
    private static final float OVERLAP = 1.15f;

    protected final float density;
    protected final int tint;
    protected final LocationHub hub;
    private final Drawable icon;
    private final String name;
    private WidgetStyle style = WidgetStyle.DEFAULT;

    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint captionPaint = text(Typeface.DEFAULT);
    /** Big numbers. */
    protected final Paint valuePaint = text(Typeface.create("sans-serif-light", Typeface.NORMAL));
    /** Units and secondary lines. */
    protected final TextPaint smallPaint = text(Typeface.DEFAULT);
    private final GradientDrawable panelMask = new GradientDrawable();
    private final RectF rect = new RectF();
    protected final RectF body = new RectF();
    /** Text colours: primary, secondary, faint (tracks, rings). */
    protected int fg, fg2, fg3;

    DriveWidgetView(Context context, int iconRes, int nameRes, int tint) {
        super(context);
        this.tint = tint;
        density = getResources().getDisplayMetrics().density;
        hub = LocationHub.get(context);
        icon = context.getDrawable(iconRes).mutate();
        name = context.getString(nameRes);
        panelMask.setColor(Color.WHITE);
        setForeground(new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), null, panelMask));
        setOnClickListener(v -> {
            if (!hub.permitted()) requestPermission();
            else onTap();
        });
        applyStyle();
    }

    private static TextPaint text(Typeface tf) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(tf);
        return p;
    }

    // ------------------------------------------------------------------ to implement

    /** A new fix: set the targets of the smooth values. */
    protected abstract void onNewFix(Location l, long animMs, long now);

    /** Draws the body; returns true while something still moves (then the next frame is drawn). */
    protected abstract boolean drawBody(Canvas c, long now);

    protected void onTap() {
        openGpsApp(getContext());
    }

    // ------------------------------------------------------------------ location

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        hub.add(this);
        applyStyle();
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
        invalidate();
    }

    static long glideMs(long animMs) {
        return animMs <= 0 ? 0 : Math.round(animMs * OVERLAP);
    }

    static long now() {
        return AnimationUtils.currentAnimationTimeMillis();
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

    // ------------------------------------------------------------------ style

    @Override
    public void setWidgetStyle(WidgetStyle style) {
        this.style = style != null ? style : WidgetStyle.DEFAULT;
        applyStyle();
    }

    @Override
    public boolean hasHeader() {
        return true;
    }

    @Override
    public int defaultBackgroundColor() {
        return HostStyle.defaultPanelColor(tint);
    }

    private void applyStyle() {
        panelPaint.setColor(style.backgroundColor(defaultBackgroundColor()));
        panelMask.setCornerRadius(style.cornerPx(defaultCornerDp(), density));
        fg = style.textColor(0xFF);
        fg2 = style.textColor(0xB3);
        fg3 = style.textColor(0x33);
        captionPaint.setColor(fg2);
        icon.setTint(tint);
        invalidate();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        rect.set(0, 0, w, h);
        float r = style.cornerPx(defaultCornerDp(), density);
        if (panelPaint.getAlpha() > 0) canvas.drawRoundRect(rect, r, r, panelPaint);

        float pad = clamp(h * 0.08f, 6 * density, 14 * density);
        float top = pad;
        // Header (icon + name) only when there is room for it and a useful body.
        if (h >= 90 * density && !style.hideHeader) {
            float px = clamp(h * 0.12f, 11 * density, 16 * density);
            int s = Math.round(px * 1.15f);
            icon.setBounds((int) pad, (int) top, (int) pad + s, (int) top + s);
            icon.draw(canvas);
            captionPaint.setTextSize(px);
            float baseline = top + s / 2f - (captionPaint.ascent() + captionPaint.descent()) / 2f;
            canvas.drawText(name, pad + s + 5 * density, baseline, captionPaint);
            top += s + 4 * density;
        }
        body.set(pad, top, w - pad, h - pad);
        if (body.width() > 0 && body.height() > 0 && drawBody(canvas, now())) postInvalidateOnAnimation();
    }

    /**
     * A big number with its unit (baseline aligned) and an optional line below, centred in
     * {@code area}. The size comes from {@code template} (the widest value expected), so it doesn't
     * change with the digits.
     */
    protected void drawValue(Canvas c, RectF area, String value, String unit, String template,
                             String line, boolean dim) {
        float unitScale = 0.38f;
        float lineScale = 0.3f;
        // Width per px of text size, for the template, the gap and the unit.
        valuePaint.setTextSize(100);
        float perPx = valuePaint.measureText(template) / 100f;
        smallPaint.setTextSize(100);
        float unitPerPx = unit.isEmpty() ? 0 : (smallPaint.measureText(unit) / 100f * unitScale + 0.12f);
        float byW = area.width() / (perPx + unitPerPx);
        // Digit height ~0.72 of the size; the line below takes ~1.2 of its size.
        float byH = area.height() / (0.74f + (line != null ? lineScale * 1.25f + 0.12f : 0));
        float px = Math.min(Math.min(byW, byH), 120 * density);
        float linePx = clamp(px * lineScale, 11 * density, 20 * density);

        valuePaint.setTextSize(px);
        valuePaint.setColor(dim ? fg2 : fg);
        smallPaint.setTextSize(px * unitScale);
        smallPaint.setColor(fg2);
        float vw = valuePaint.measureText(value);
        float uw = unit.isEmpty() ? 0 : smallPaint.measureText(unit) + px * 0.12f;
        float digitH = px * 0.72f;
        float blockH = digitH + (line != null ? px * 0.12f + linePx * 1.1f : 0);
        float baseline = area.centerY() - blockH / 2f + digitH;
        float x = area.centerX() - (vw + uw) / 2f;
        c.drawText(value, x, baseline, valuePaint);
        if (!unit.isEmpty()) c.drawText(unit, x + vw + px * 0.12f, baseline, smallPaint);
        if (line != null) {
            // The line may be wider than the number: it can use the whole body, then gets "…".
            smallPaint.setTextSize(linePx);
            CharSequence fit = TextUtils.ellipsize(line, smallPaint, body.width(), TextUtils.TruncateAt.END);
            float lw = smallPaint.measureText(fit, 0, fit.length());
            float lx = clamp(area.centerX() - lw / 2f, body.left, Math.max(body.left, body.right - lw));
            c.drawText(fit, 0, fit.length(), lx, baseline + px * 0.12f + linePx, smallPaint);
        }
    }

    static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
