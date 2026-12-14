package de.wischbgr.headstart.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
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
 * <p>The same panel also shows the "Hidden Apps" folder ({@link #bindFolder}): a folder symbol
 * with the number of hidden apps as a badge.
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
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint badgeTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    /** The app shown, or null for the folder. */
    private AppEntry entry;
    private String label = "";
    private Bitmap iconBitmap;
    /** Folder symbol (instead of an app icon bitmap). */
    private Drawable iconDrawable;
    /** Base colour for the tinted style. */
    private int color = Color.GRAY;
    /** Badge number on the icon; 0 = no badge. */
    private int badgeCount;
    private String badgeText = "";
    private float badgeRadius;
    private float badgeCx;
    private float badgeCy;
    private boolean bound;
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
        badgePaint.setColor(0xFFE53935);
        badgeTextPaint.setColor(Color.WHITE);
        badgeTextPaint.setFakeBoldText(true);
        badgeTextPaint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
    }

    public void bind(AppEntry entry, String style) {
        this.entry = entry;
        bindContent(entry.label, entry.icon, null, entry.color, 0, style);
    }

    /** Shows the hidden apps folder: a folder symbol with {@code count} as badge. */
    public void bindFolder(String label, Drawable folderIcon, int count, String style) {
        this.entry = null;
        bindContent(label, null, folderIcon, 0xFF607D8B, count, style);
    }

    private void bindContent(String label, Bitmap bitmap, Drawable drawable, int color, int badge, String style) {
        this.label = label == null ? "" : label;
        this.iconBitmap = bitmap;
        this.iconDrawable = drawable;
        this.color = color;
        this.badgeCount = badge;
        this.badgeText = badge > 99 ? "99+" : String.valueOf(badge);
        this.style = style;
        this.bound = true;
        setContentDescription(badge > 0 ? this.label + ", " + badge : this.label);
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
                Color.colorToHSV(color, hsv);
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
        if (w == 0 || h == 0 || !bound) return;
        float gap = 6 * density;
        panel.set(gap, gap, w - gap, h - gap);
        float pad = 12 * density;
        float icon = Math.min(ICON_MAX_DP * density, panel.height() - 2 * 10 * density);
        icon = Math.max(icon, 0);
        float iconLeft = panel.left + pad;
        float iconTop = panel.centerY() - icon / 2f;
        iconRect.set(iconLeft, iconTop, iconLeft + icon, iconTop + icon);
        if (iconDrawable != null) {
            iconDrawable.setBounds(Math.round(iconRect.left), Math.round(iconRect.top),
                    Math.round(iconRect.right), Math.round(iconRect.bottom));
        }
        // Badge: circle on the icon's top-right corner.
        badgeRadius = Math.max(11 * density, icon * 0.2f);
        badgeCx = iconRect.right - badgeRadius * 0.35f;
        badgeCy = iconRect.top + badgeRadius * 0.35f;
        badgeTextPaint.setTextSize(badgeRadius * (badgeText.length() > 2 ? 0.8f : 1.05f));

        textX = iconRect.right + 14 * density;
        float avail = Math.max(0, panel.right - pad - textX);
        textPaint.setTextSize(textMaxPx);
        float width = textPaint.measureText(label);
        if (width > avail && width > 0) {
            textPaint.setTextSize(Math.max(textMinPx, textMaxPx * avail / width));
        }
        labelText = TextUtils.ellipsize(label, textPaint, avail, TextUtils.TruncateAt.END);
        textBaseline = panel.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!bound) return;
        float r = 12 * density;
        canvas.drawRoundRect(panel, r, r, panelPaint);
        if (isPressed()) canvas.drawRoundRect(panel, r, r, pressedPaint);
        if (iconBitmap != null) canvas.drawBitmap(iconBitmap, null, iconRect, bitmapPaint);
        else if (iconDrawable != null) iconDrawable.draw(canvas);
        if (badgeCount > 0) {
            canvas.drawCircle(badgeCx, badgeCy, badgeRadius, badgePaint);
            float y = badgeCy - (badgeTextPaint.ascent() + badgeTextPaint.descent()) / 2f;
            canvas.drawText(badgeText, badgeCx, y, badgeTextPaint);
        }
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
