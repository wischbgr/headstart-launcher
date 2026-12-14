package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import de.wischbgr.headstart.model.AppEntry;

/**
 * App shortcut: icon plus optional label, drawn straight onto the canvas (no child views,
 * no layout passes), so that scrolling only re-composites cached display lists.
 */
public class AppIconView extends View {

    private final float density;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint placeholderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF iconRect = new RectF();
    private final RectF badgeRect = new RectF();

    private AppEntry entry;
    /** Icon actually drawn: the app icon, or an action's own icon. */
    private Bitmap icon;
    /** Optional small app icon in the bottom-right corner (action tiles). */
    private Bitmap badge;
    private String fallbackLabel = "";
    private String customLabel;
    private boolean showLabel = true;
    /** 0 = icon fills the available space. */
    private int fixedIconSize = 0;
    private CharSequence labelText = "";
    private float labelBaseline;

    public AppIconView(Context context) {
        this(context, null);
    }

    public AppIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13,
                getResources().getDisplayMetrics()));
        textPaint.setShadowLayer(3 * density, 0, density, 0xB0000000);
        placeholderPaint.setColor(0x40FFFFFF);
        setClickable(true);
        setFocusable(true);
    }

    public void bind(AppEntry entry, String fallbackLabel) {
        this.entry = entry;
        this.icon = entry != null ? entry.icon : null;
        this.badge = null;
        this.fallbackLabel = fallbackLabel == null ? "" : fallbackLabel;
        setContentDescription(getLabel());
        layoutContent();
        invalidate();
    }

    /** Shows any icon (e.g. an app action) with an optional app badge; no AppEntry. */
    public void bindIcon(Bitmap icon, Bitmap badge, String label) {
        this.entry = null;
        this.icon = icon;
        this.badge = badge;
        this.fallbackLabel = label == null ? "" : label;
        setContentDescription(getLabel());
        layoutContent();
        invalidate();
    }

    public AppEntry getEntry() {
        return entry;
    }

    public String getLabel() {
        if (customLabel != null && !customLabel.isEmpty()) return customLabel;
        return entry != null ? entry.label : fallbackLabel;
    }

    /** Text shown instead of the app name; null or empty = app name. */
    public void setCustomLabel(String label) {
        customLabel = label;
        setContentDescription(getLabel());
        layoutContent();
        invalidate();
    }

    public void setShowLabel(boolean show) {
        if (show == showLabel) return;
        showLabel = show;
        layoutContent();
        invalidate();
    }

    public void setFixedIconSize(int px) {
        fixedIconSize = px;
        layoutContent();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        layoutContent();
    }

    private void layoutContent() {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        float pad = 3 * density;
        float textH = textPaint.getFontSpacing();
        boolean label = showLabel && (h - 2 * pad - textH) >= 20 * density;
        float labelSpace = label ? textH + 2 * density : 0;
        float avail = Math.min(w - 2 * pad, h - 2 * pad - labelSpace);
        float size = fixedIconSize > 0 ? Math.min(fixedIconSize, avail) : avail;
        size = Math.max(size, 0);
        float top = (h - size - labelSpace) / 2f;
        iconRect.set((w - size) / 2f, top, (w + size) / 2f, top + size);
        float b = size * 0.42f;
        // Inside the icon bounds, so it is never clipped by the view edge.
        badgeRect.set(iconRect.right - b, iconRect.bottom - b, iconRect.right, iconRect.bottom);
        labelBaseline = top + size + 2 * density - textPaint.ascent();
        labelText = label
                ? TextUtils.ellipsize(getLabel(), textPaint, w - 2 * pad, TextUtils.TruncateAt.END)
                : "";
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (icon != null) {
            canvas.drawBitmap(icon, null, iconRect, bitmapPaint);
            if (badge != null) canvas.drawBitmap(badge, null, badgeRect, bitmapPaint);
        } else {
            float r = iconRect.width() * 0.2f;
            canvas.drawRoundRect(iconRect, r, r, placeholderPaint);
        }
        if (labelText.length() > 0) {
            canvas.drawText(labelText, 0, labelText.length(), getWidth() / 2f, labelBaseline, textPaint);
        }
    }

    @Override
    public void setPressed(boolean pressed) {
        if (pressed != isPressed()) {
            animate().scaleX(pressed ? 0.9f : 1f).scaleY(pressed ? 0.9f : 1f)
                    .setDuration(pressed ? 80 : 140).start();
        }
        super.setPressed(pressed);
    }
}
