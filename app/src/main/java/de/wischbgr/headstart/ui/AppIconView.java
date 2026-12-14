package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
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
    /** Fitted label (wrapped and/or shrunk); null = no label. Built on bind/resize only. */
    private StaticLayout labelLayout;
    private float labelTop;
    private final float labelSizeMax;
    private final float labelSizeOneLineMin;
    private final float labelSizeMin;

    public AppIconView(Context context) {
        this(context, null);
    }

    public AppIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        textPaint.setColor(0xFFFFFFFF);
        textPaint.setTextAlign(Paint.Align.CENTER);
        labelSizeMax = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics());
        labelSizeOneLineMin = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11, getResources().getDisplayMetrics());
        labelSizeMin = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9, getResources().getDisplayMetrics());
        textPaint.setTextSize(labelSizeMax);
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
        float gap = 2 * density;
        int textW = Math.max(1, Math.round(w - 2 * pad));
        float minIcon = 20 * density;

        // The icon size depends only on the tile size and whether labels are shown, never on the
        // label text: tile width, capped so that one full-size label line fits below it.
        float oneLine = lineHeight(labelSizeMax);
        boolean label = showLabel && h - 2 * pad - oneLine - gap >= minIcon;
        float reserve = label ? oneLine + gap : 0;
        float avail = Math.min(w - 2 * pad, h - 2 * pad - reserve);
        float size = fixedIconSize > 0 ? Math.min(fixedIconSize, avail) : avail;
        size = Math.max(size, 0);
        // Centred as icon + one line, so icons line up whatever the labels say; a longer
        // label uses the free space below.
        float top = (h - size - reserve) / 2f;
        iconRect.set((w - size) / 2f, top, (w + size) / 2f, top + size);
        float b = size * 0.42f;
        // Inside the icon bounds, so it is never clipped by the view edge.
        badgeRect.set(iconRect.right - b, iconRect.bottom - b, iconRect.right, iconRect.bottom);
        labelTop = top + size + gap;

        labelLayout = null;
        String text = getLabel();
        if (label && !text.isEmpty()) {
            labelLayout = fitLabel(text, textW, h - pad - labelTop);
        }
    }

    /**
     * Fits the label into textW × maxH (the space below the icon), in this order: one line,
     * shrinking 13 → 11 sp; then two (and three) lines, shrinking 13 → 9 sp, as far as the height
     * allows; then one line down to 9 sp. Words are never split. Only if nothing fits: the
     * smallest size, as many lines as fit, ellipsized.
     */
    private StaticLayout fitLabel(String text, int textW, float maxH) {
        float step = 0.5f * getResources().getDisplayMetrics().scaledDensity;
        for (float sz = labelSizeMax; sz >= labelSizeOneLineMin - 0.01f; sz -= step) {
            TextPaint p = paintFor(sz);
            if (p.measureText(text) <= textW && lineHeight(sz) <= maxH) return build(text, p, textW, 1, false);
        }
        for (int lines = 2; lines <= 3; lines++) {
            for (float sz = labelSizeMax; sz >= labelSizeMin - 0.01f; sz -= step) {
                if (lineHeight(sz) * lines > maxH) continue;
                TextPaint p = paintFor(sz);
                if (longestWord(text, p) > textW) continue;
                StaticLayout l = build(text, p, textW, Integer.MAX_VALUE, false);
                if (l.getLineCount() <= lines) return l;
            }
        }
        // No room for more lines: one line, shrinking further down to 9 sp.
        for (float sz = labelSizeOneLineMin - step; sz >= labelSizeMin - 0.01f; sz -= step) {
            TextPaint p = paintFor(sz);
            if (p.measureText(text) <= textW) return build(text, p, textW, 1, false);
        }
        TextPaint p = paintFor(labelSizeMin);
        int lines = Math.max(1, Math.min(3, (int) (maxH / lineHeight(labelSizeMin))));
        return build(text, p, textW, lines, true);
    }

    private TextPaint paintFor(float size) {
        TextPaint p = new TextPaint(textPaint);
        p.setTextAlign(Paint.Align.LEFT); // StaticLayout centres the lines itself
        p.setTextSize(size);
        return p;
    }

    private float lineHeight(float size) {
        TextPaint p = paintFor(size);
        return p.getFontMetrics(null);
    }

    private static float longestWord(String text, TextPaint p) {
        float max = 0;
        for (String word : text.split("\\s+")) max = Math.max(max, p.measureText(word));
        return max;
    }

    private static StaticLayout build(String text, TextPaint p, int width, int maxLines, boolean ellipsize) {
        StaticLayout.Builder b = StaticLayout.Builder.obtain(text, 0, text.length(), p, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setLineSpacing(0, 1f)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                .setMaxLines(maxLines);
        if (ellipsize) b.setEllipsize(TextUtils.TruncateAt.END).setEllipsizedWidth(width);
        return b.build();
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
        if (labelLayout != null) {
            canvas.save();
            canvas.translate((getWidth() - labelLayout.getWidth()) / 2f, labelTop);
            labelLayout.draw(canvas);
            canvas.restore();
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
