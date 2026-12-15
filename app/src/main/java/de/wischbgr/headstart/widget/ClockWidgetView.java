package de.wischbgr.headstart.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextClock;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.plugin.WidgetStyle;

/**
 * Built-in example widget: time and date. Text size follows the widget height. Settings: time
 * format (system, 24 h, 12 h), seconds, date shown or not.
 */
public class ClockWidgetView extends LinearLayout implements StyleableWidget, ConfigurableWidget {

    private static final String K_FORMAT = "format";
    private static final String K_SECONDS = "seconds";
    private static final String K_DATE = "date";
    private static final String F_SYSTEM = "system", F_24 = "24", F_12 = "12";

    private final TextClock time;
    private final TextClock date;
    private final float density;
    private final GradientDrawable panel = new GradientDrawable();
    private boolean seconds;
    private boolean dateShown = true;

    public ClockWidgetView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        float d = getResources().getDisplayMetrics().density;
        density = d;

        time = new TextClock(context);
        setTimeFormat(F_SYSTEM, false);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setIncludeFontPadding(false);
        time.setGravity(Gravity.CENTER);

        date = new TextClock(context);
        String pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM");
        date.setFormat24Hour(pattern);
        date.setFormat12Hour(pattern);
        date.setGravity(Gravity.CENTER);
        date.setSingleLine(true);

        addView(time, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(date, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        setWidgetStyle(WidgetStyle.DEFAULT);
    }

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Arrays.asList(
                WidgetSetting.choice(K_FORMAT, c.getText(R.string.clock_format),
                        new String[]{F_SYSTEM, F_24, F_12},
                        new CharSequence[]{c.getText(R.string.clock_format_system),
                                c.getText(R.string.clock_format_24), c.getText(R.string.clock_format_12)},
                        F_SYSTEM),
                WidgetSetting.onOff(K_SECONDS, c.getText(R.string.clock_seconds), false),
                WidgetSetting.onOff(K_DATE, c.getText(R.string.clock_date), true));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        seconds = values.isOn(K_SECONDS);
        dateShown = values.isOn(K_DATE);
        setTimeFormat(values.choice(K_FORMAT), seconds);
        date.setVisibility(dateShown ? VISIBLE : GONE);
        requestLayout(); // text sizes depend on both
    }

    /** TextClock picks the 24 h or the 12 h pattern by the system setting; a fixed choice sets both alike. */
    private void setTimeFormat(String format, boolean withSeconds) {
        String h24 = withSeconds ? "HH:mm:ss" : "HH:mm";
        String h12 = withSeconds ? "h:mm:ss" : "h:mm";
        time.setFormat24Hour(F_12.equals(format) ? h12 : h24);
        time.setFormat12Hour(F_24.equals(format) ? h24 : h12);
    }

    /** No panel by default: the clock sits right on the wallpaper. */
    @Override
    public int defaultBackgroundColor() {
        return Color.TRANSPARENT;
    }

    @Override
    public void setWidgetStyle(WidgetStyle style) {
        int bg = style.backgroundColor(defaultBackgroundColor());
        if (Color.alpha(bg) == 0) {
            setBackground(null);
        } else {
            panel.setColor(bg);
            panel.setCornerRadius(style.cornerPx(defaultCornerDp(), density));
            setBackground(panel);
        }
        int fg = style.textColor(0xFF);
        time.setTextColor(fg);
        date.setTextColor(style.textColor(0xDD));
        // A soft shadow keeps light text readable on any wallpaper; dark text goes without.
        boolean light = Color.luminance(fg) > 0.5f;
        time.setShadowLayer(light ? 4 * density : 0, 0, light ? density : 0, light ? 0x99000000 : 0);
        date.setShadowLayer(light ? 3 * density : 0, 0, light ? density : 0, light ? 0x99000000 : 0);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Text size has to be set before the children are measured (not in onSizeChanged,
        // which runs during layout, after measuring). The dashboard always measures EXACTLY.
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        if (w > 0 && h > 0) {
            // Height-driven sizing, limited by width so "HH:mm" (~2.6 em wide) or "HH:mm:ss"
            // (~4.2 em) always fits; without the date the time takes more of the height.
            float timePx = Math.min(h * (dateShown ? 0.55f : 0.75f), w / (seconds ? 4.4f : 2.8f));
            float datePx = Math.max(timePx * 0.22f, 10f);
            if (time.getTextSize() != timePx) time.setTextSize(TypedValue.COMPLEX_UNIT_PX, timePx);
            if (date.getTextSize() != datePx) date.setTextSize(TypedValue.COMPLEX_UNIT_PX, datePx);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
