package de.wischbgr.headstart.ziqi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;

import org.json.JSONObject;

import de.wischbgr.headstart.plugin.HostStyle;
import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetStyle;

import java.util.Locale;

import de.wischbgr.headstart.ziqi.R;

/**
 * Tyre pressure and temperature of the four wheels, from the ZiQi TPMS broadcast (only sent
 * while a TPMS receiver is fitted and its app runs). Warnings are shown in red over the wheels.
 */
public class TpmsWidgetView extends View implements StyleableWidget {

    private static final String TAG = "TpmsWidget";
    /** Last report, so a newly added widget shows data right away. */
    private static JSONObject lastReport;

    private final float density;
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Drawable icon;
    private JSONObject report;
    private WidgetStyle style = WidgetStyle.DEFAULT;
    private final GradientDrawable mask = new GradientDrawable();

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String json = intent.getStringExtra(CarKeys.EXTRA_TPMS);
            if (json == null) return;
            try {
                lastReport = new JSONObject(json);
                report = lastReport;
                invalidate();
            } catch (Exception e) {
                Log.w(TAG, "bad TPMS report", e);
            }
        }
    };

    public TpmsWidgetView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        icon = context.getDrawable(R.drawable.ic_car_tpms).mutate();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(12 * density);
        setForeground(new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), null, mask));
        setOnClickListener(v -> open());
    }

    private void open() {
        Context c = getContext();
        Intent i = c.getPackageManager().getLaunchIntentForPackage("android.car.app.tpms");
        if (i == null) return;
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w(TAG, "open TPMS failed", e);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyStyle();
        report = lastReport;
        IntentFilter f = new IntentFilter(CarKeys.ACTION_TPMS);
        if (Build.VERSION.SDK_INT >= 33) {
            getContext().registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
        } else {
            getContext().registerReceiver(receiver, f);
        }
    }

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
        return HostStyle.defaultPanelColor(0xFF26C6DA);
    }

    private void applyStyle() {
        panelPaint.setColor(style.backgroundColor(defaultBackgroundColor()));
        mask.setCornerRadius(style.cornerPx(defaultCornerDp(), density));
        invalidate();
    }

    /** Vendor colours are kept unless they are just plain white. */
    private int vendorColor(int c, int alpha) {
        return c == 0 || (c | 0xFF000000) == Color.WHITE ? style.textColor(alpha) : c | 0xFF000000;
    }

    @Override
    protected void onDetachedFromWindow() {
        try {
            getContext().unregisterReceiver(receiver);
        } catch (IllegalArgumentException ignored) {
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        rect.set(0, 0, w, h);
        float radius = style.cornerPx(defaultCornerDp(), density);
        if (panelPaint.getAlpha() > 0) canvas.drawRoundRect(rect, radius, radius, panelPaint);
        float pad = Math.max(6 * density, Math.min(h * 0.08f, 14 * density));

        // Header: icon + "Tyre pressure" (or the warning). A hidden title still shows a warning.
        float headerPx = Math.max(10 * density, Math.min(h * 0.09f, 15 * density));
        boolean warning = report != null && report.optBoolean("warningShow");
        boolean header = warning || !style.hideHeader;
        String caption = warning && !report.optString("warningValue").isEmpty()
                ? report.optString("warningValue") : getContext().getString(R.string.builtin_tpms);
        int is = Math.round(headerPx * 1.15f);
        if (header) {
            icon.setBounds((int) pad, (int) pad, (int) pad + is, (int) pad + is);
            icon.draw(canvas);
            text.setTextSize(headerPx);
            text.setTextAlign(Paint.Align.LEFT);
            icon.setTint(warning ? 0xFFFF5252 : 0xFF26C6DA);
            text.setColor(warning ? 0xFFFF5252 : style.textColor(0xB3));
            text.setFakeBoldText(false);
            float capX = pad + is + 5 * density;
            canvas.drawText(TextUtils.ellipsize(caption, text, w - capX - pad, TextUtils.TruncateAt.END).toString(),
                    capX, pad + is / 2f - (text.ascent() + text.descent()) / 2f, text);
        }

        float top = header ? pad + is + 6 * density : pad;
        float areaH = h - top - pad;
        float areaW = w - 2 * pad;
        if (report == null) {
            text.setColor(style.textColor(0xFF));
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(Math.max(11 * density, Math.min(areaH * 0.22f, 22 * density)));
            canvas.drawText(getContext().getString(R.string.car_tpms_no_data), w / 2f,
                    top + areaH / 2f - (text.ascent() + text.descent()) / 2f, text);
            return;
        }
        // 2 × 2 wheels: front left/right on top, rear below.
        String pu = report.optString("tpmsUnit", "");
        String tu = report.optString("tempUnit", "");
        drawWheel(canvas, "leftFront", pu, tu, pad, top, areaW / 2f, areaH / 2f);
        drawWheel(canvas, "rightFront", pu, tu, pad + areaW / 2f, top, areaW / 2f, areaH / 2f);
        drawWheel(canvas, "leftBack", pu, tu, pad, top + areaH / 2f, areaW / 2f, areaH / 2f);
        drawWheel(canvas, "rightBack", pu, tu, pad + areaW / 2f, top + areaH / 2f, areaW / 2f, areaH / 2f);
    }

    private void drawWheel(Canvas canvas, String wheel, String pUnit, String tUnit,
                           float x, float y, float cw, float ch) {
        float pressure = (float) report.optDouble(wheel + "Tpms", 0);
        float temp = (float) report.optDouble(wheel + "Temp", 0);
        int pColor = report.optInt(wheel + "TpmsColor", 0);
        int tColor = report.optInt(wheel + "TempColor", 0);
        String status = report.optString(wheel + "TpmsStatus", "");

        float big = Math.max(11 * density, Math.min(ch * 0.42f, cw / 5f));
        float small = Math.max(9 * density, big * 0.5f);
        text.setTextAlign(Paint.Align.CENTER);
        float cx = x + cw / 2f;
        float block = big + small * 1.3f;
        float base = y + (ch - block) / 2f + big * 0.85f;
        text.setTextSize(big);
        text.setFakeBoldText(true);
        text.setColor(vendorColor(pColor, 0xFF));
        canvas.drawText(String.format(Locale.getDefault(), "%.1f%s", pressure, pUnit.isEmpty() ? "" : " " + pUnit),
                cx, base, text);
        text.setFakeBoldText(false);
        text.setTextSize(small);
        text.setColor(vendorColor(tColor, 0xB3));
        String sub = String.format(Locale.getDefault(), "%.0f%s", temp, tUnit.isEmpty() ? "°C" : tUnit);
        if (!status.isEmpty()) sub += " · " + status;
        canvas.drawText(TextUtils.ellipsize(sub, text, cw - 4 * density, TextUtils.TruncateAt.END).toString(),
                cx, base + small * 1.3f, text);
    }
}
