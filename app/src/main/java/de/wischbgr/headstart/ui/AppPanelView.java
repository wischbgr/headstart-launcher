package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import de.wischbgr.headstart.Prefs;
import de.wischbgr.headstart.model.AppEntry;

/**
 * App drawer entry for use in the car: a rounded rectangular panel with the icon on the left
 * and the name right next to it. The name is one line: it shrinks from 18 sp down to 13 sp to
 * fit, and only then gets cut off with "…".
 *
 * <p>Everything is drawn directly (no child views), like {@link AppIconView}.
 */
public class AppPanelView extends View {

    private static final float TEXT_MAX_SP = 18f;
    private static final float TEXT_MIN_SP = 13f;
    private static final float ICON_MAX_DP = 64f;

    private final float density;
    private final float textMaxPx;
    private final float textMinPx;
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panel = new RectF();
    private final RectF iconRect = new RectF();

    private AppEntry entry;
    private String style = Prefs.STYLE_DARK;
    private CharSequence labelText = "";
    private float textX;
    private float textBaseline;

    public AppPanelView(Context context) {
        this(context, null);
    }

    public AppPanelView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        textMaxPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_MAX_SP, getResources().getDisplayMetrics());
        textMinPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_MIN_SP, getResources().getDisplayMetrics());
        textPaint.setColor(Color.WHITE);
        textPaint.setShadowLayer(2 * density, 0, density, 0x80000000);
        pressedPaint.setColor(0x26FFFFFF);
        setClickable(true);
        setFocusable(true);
    }

    public void bind(AppEntry entry, String style) {
        this.entry = entry;
        this.style = style;
        setContentDescription(entry.label);
        updatePanelColor();
        layoutContent();
        invalidate();
    }

    public AppEntry getEntry() {
        return entry;
    }

    private void updatePanelColor() {
        switch (style) {
            case Prefs.STYLE_LIGHT:
                panelPaint.setColor(0x1FFFFFFF);
                break;
            case Prefs.STYLE_TINTED: {
                // Icon colour, darkened and slightly desaturated so white text stays readable.
                float[] hsv = new float[3];
                Color.colorToHSV(entry != null ? entry.color : Color.GRAY, hsv);
                hsv[1] = Math.min(hsv[1], 0.7f);
                hsv[2] = 0.42f;
                panelPaint.setColor(Color.HSVToColor(0xD9, hsv));
                break;
            }
            case Prefs.STYLE_DARK:
            default:
                panelPaint.setColor(0x59000000);
                break;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        layoutContent();
    }

    private void layoutContent() {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0 || entry == null) return;
        float gap = 6 * density;
        panel.set(gap, gap, w - gap, h - gap);
        float pad = 12 * density;
        float icon = Math.min(ICON_MAX_DP * density, panel.height() - 2 * 10 * density);
        icon = Math.max(icon, 0);
        float iconLeft = panel.left + pad;
        float iconTop = panel.centerY() - icon / 2f;
        iconRect.set(iconLeft, iconTop, iconLeft + icon, iconTop + icon);

        textX = iconRect.right + 14 * density;
        float avail = Math.max(0, panel.right - pad - textX);
        textPaint.setTextSize(textMaxPx);
        float width = textPaint.measureText(entry.label);
        if (width > avail && width > 0) {
            textPaint.setTextSize(Math.max(textMinPx, textMaxPx * avail / width));
        }
        labelText = TextUtils.ellipsize(entry.label, textPaint, avail, TextUtils.TruncateAt.END);
        textBaseline = panel.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (entry == null) return;
        float r = 12 * density;
        canvas.drawRoundRect(panel, r, r, panelPaint);
        if (isPressed()) canvas.drawRoundRect(panel, r, r, pressedPaint);
        canvas.drawBitmap(entry.icon, null, iconRect, bitmapPaint);
        canvas.drawText(labelText, 0, labelText.length(), textX, textBaseline, textPaint);
    }

    @Override
    public void setPressed(boolean pressed) {
        if (pressed != isPressed()) {
            animate().scaleX(pressed ? 0.96f : 1f).scaleY(pressed ? 0.96f : 1f)
                    .setDuration(pressed ? 80 : 140).start();
            invalidate();
        }
        super.setPressed(pressed);
    }
}
