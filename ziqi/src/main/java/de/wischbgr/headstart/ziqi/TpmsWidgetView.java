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

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.HostStyle;
import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.plugin.WidgetStyle;
import de.wischbgr.headstart.ziqi.R;

import org.json.JSONObject;

/**
 * Tyre pressure and temperature of the four wheels, from the ZiQi TPMS broadcast (only sent
 * while a TPMS receiver is fitted and its app runs). Warnings are shown in red over the wheels.
 * Settings: pressure unit (as sent, bar, psi, kPa), temperature shown or not and its unit, and
 * own low / high pressure warnings (in bar; off by default) on top of the receiver's.
 */
public class TpmsWidgetView extends View implements StyleableWidget, ConfigurableWidget {

    private static final String K_PRESSURE = "pressure_unit", K_TEMP = "temperature", K_TEMP_UNIT = "temp_unit";
    private static final String K_LOW = "low", K_HIGH = "high";
    private static final String AS_SENT = "sent", BAR = "bar", PSI = "psi", KPA = "kpa", C = "c", F = "f";
    /** Warning sliders in tenths of a bar; the ends mean off. */
    private static final int LOW_OFF = 14, LOW_MAX = 30, HIGH_MIN = 25, HIGH_OFF = 41;
    private static final int WARN_RED = 0xFFFF5252;

    private String pressureUnit = AS_SENT;
    private boolean showTemp = true;
    private boolean fahrenheit;
    private int lowTenths = LOW_OFF, highTenths = HIGH_OFF;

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

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        CharSequence off = c.getText(R.string.set_off);
        return Arrays.asList(
                WidgetSetting.choice(K_PRESSURE, c.getText(R.string.set_unit_pressure),
                        new String[]{AS_SENT, BAR, PSI, KPA},
                        new CharSequence[]{c.getText(R.string.set_as_sent), "bar", "psi", "kPa"}, AS_SENT),
                WidgetSetting.onOff(K_TEMP, c.getText(R.string.set_temperature), true),
                WidgetSetting.choice(K_TEMP_UNIT, c.getText(R.string.set_temp_unit),
                        new String[]{C, F}, new CharSequence[]{"°C", "°F"}, C),
                WidgetSetting.slider(K_LOW, c.getText(R.string.set_low), LOW_OFF, LOW_MAX, 1, LOW_OFF, " bar")
                        .decimals(1).offAt(LOW_OFF, off),
                WidgetSetting.slider(K_HIGH, c.getText(R.string.set_high), HIGH_MIN, HIGH_OFF, 1, HIGH_OFF, " bar")
                        .decimals(1).offAt(HIGH_OFF, off));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        pressureUnit = values.choice(K_PRESSURE);
        showTemp = values.isOn(K_TEMP);
        fahrenheit = F.equals(values.choice(K_TEMP_UNIT));
        lowTenths = values.number(K_LOW);
        highTenths = values.number(K_HIGH);
        invalidate();
    }

    /** A pressure in bar, from the value and unit the receiver sent (unknown unit: guessed from the size). */
    static float toBar(float v, String unit) {
        String u = unit.toLowerCase(Locale.ROOT);
        if (u.contains("psi")) return v * 0.0689476f;
        if (u.contains("kpa")) return v / 100f;
        if (u.contains("bar")) return v;
        return v > 60 ? v / 100f : v > 8 ? v * 0.0689476f : v;
    }

    /** Own warning for a pressure in bar: R.string.tpms_low / tpms_high, or 0. */
    private int ownWarning(float bar) {
        if (bar <= 0) return 0; // no reading
        if (lowTenths != LOW_OFF && bar < lowTenths / 10f) return R.string.tpms_low;
        if (highTenths != HIGH_OFF && bar > highTenths / 10f) return R.string.tpms_high;
        return 0;
    }

    private static final String[] WHEELS = {"leftFront", "rightFront", "leftBack", "rightBack"};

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
        boolean vendorWarning = report != null && report.optBoolean("warningShow");
        int own = 0;
        if (report != null) {
            String pu = report.optString("tpmsUnit", "");
            for (String wheel : WHEELS) {
                own = ownWarning(toBar((float) report.optDouble(wheel + "Tpms", 0), pu));
                if (own != 0) break;
            }
        }
        boolean warning = vendorWarning || own != 0;
        boolean header = warning || !style.hideHeader;
        String caption = vendorWarning && !report.optString("warningValue").isEmpty()
                ? report.optString("warningValue")
                : own != 0 ? getContext().getString(own) : getContext().getString(R.string.builtin_tpms);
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
        float block = showTemp || !status.isEmpty() ? big + small * 1.3f : big;
        float base = y + (ch - block) / 2f + big * 0.85f;
        text.setTextSize(big);
        text.setFakeBoldText(true);
        float bar = toBar(pressure, pUnit);
        text.setColor(ownWarning(bar) != 0 ? WARN_RED : vendorColor(pColor, 0xFF));
        String shown;
        switch (pressureUnit) {
            case BAR:
                shown = String.format(Locale.getDefault(), "%.1f bar", bar);
                break;
            case PSI:
                shown = String.format(Locale.getDefault(), "%.0f psi", bar / 0.0689476f);
                break;
            case KPA:
                shown = String.format(Locale.getDefault(), "%.0f kPa", bar * 100f);
                break;
            default:
                shown = String.format(Locale.getDefault(), "%.1f%s", pressure, pUnit.isEmpty() ? "" : " " + pUnit);
                break;
        }
        canvas.drawText(shown, cx, base, text);
        text.setFakeBoldText(false);
        text.setTextSize(small);
        text.setColor(vendorColor(tColor, 0xB3));
        boolean sentF = tUnit.toUpperCase(Locale.ROOT).contains("F");
        float celsius = sentF ? (temp - 32f) * 5f / 9f : temp;
        String sub = !showTemp ? ""
                : fahrenheit ? String.format(Locale.getDefault(), "%.0f°F", celsius * 9f / 5f + 32f)
                : String.format(Locale.getDefault(), "%.0f°C", celsius);
        if (!status.isEmpty()) sub += sub.isEmpty() ? status : " · " + status;
        canvas.drawText(TextUtils.ellipsize(sub, text, cw - 4 * density, TextUtils.TruncateAt.END).toString(),
                cx, base + small * 1.3f, text);
    }
}
