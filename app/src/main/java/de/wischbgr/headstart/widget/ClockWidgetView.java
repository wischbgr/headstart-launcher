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

import java.util.Locale;

import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetStyle;

/** Built-in example widget: time and date. Text size follows the widget height. */
public class ClockWidgetView extends LinearLayout implements StyleableWidget {

    private final TextClock time;
    private final TextClock date;
    private final float density;
    private final GradientDrawable panel = new GradientDrawable();

    public ClockWidgetView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        float d = getResources().getDisplayMetrics().density;
        density = d;

        time = new TextClock(context);
        time.setFormat24Hour("HH:mm");
        time.setFormat12Hour("h:mm");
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
            // Height-driven sizing, limited by width so "HH:mm" (~2.6 em wide) always fits.
            float timePx = Math.min(h * 0.55f, w / 2.8f);
            float datePx = Math.max(timePx * 0.22f, 10f);
            if (time.getTextSize() != timePx) time.setTextSize(TypedValue.COMPLEX_UNIT_PX, timePx);
            if (date.getTextSize() != datePx) date.setTextSize(TypedValue.COMPLEX_UNIT_PX, datePx);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
