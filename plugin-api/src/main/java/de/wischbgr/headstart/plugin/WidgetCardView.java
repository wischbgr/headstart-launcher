package de.wischbgr.headstart.plugin;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Base of the head unit widgets: a rounded panel in the drawer panel style with a header line
 * (icon + caption), a title, a subtitle, an optional progress bar, optional cover art and a row
 * of control buttons. Everything is laid out by hand from the widget size: controls below the
 * text, or to the right of it on wide, low widgets; lines that don't fit are dropped
 * (header, then subtitle, then progress). Tapping the panel outside the buttons opens the app.
 */
public class WidgetCardView extends ViewGroup implements StyleableWidget {

    private static final String TAG = "WidgetCardView";

    protected final float density;
    private final int tint;
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressFg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF progressRect = new RectF();

    private final ImageView headerIcon;
    private final TextView caption;
    private final TextView title;
    private final TextView subtitle;
    private final ImageView art;
    private final List<ImageButton> buttons = new ArrayList<>();
    private ImageButton primaryButton;

    private final GradientDrawable panelMask = new GradientDrawable();
    private final List<GradientDrawable> buttonCircles = new ArrayList<>();
    private WidgetStyle style = WidgetStyle.DEFAULT;
    /** Colour of the header icon (the card's colour unless set), and whether the caption takes it too. */
    private int headerColor;
    private boolean captionColored;

    private float progress = -1f;
    private boolean showProgress;
    private ComponentName openTarget;
    private String openPackage;

    public WidgetCardView(Context context, int iconRes, int tint) {
        super(context);
        this.tint = tint;
        this.headerColor = tint;
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);

        headerIcon = new ImageView(context);
        headerIcon.setImageResource(iconRes);
        addView(headerIcon);

        caption = line(context, false);
        title = line(context, true);
        // The title may wrap to two lines (between words) when it doesn't fit on one.
        title.setSingleLine(false);
        title.setMaxLines(1);
        title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        title.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        subtitle = line(context, false);

        art = new ImageView(context);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setVisibility(GONE);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 8 * density);
            }
        });
        art.setClipToOutline(true);
        addView(art);

        // Ripple over the whole panel; the panel itself is drawn in onDraw.
        panelMask.setColor(Color.WHITE);
        setForeground(new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), null, panelMask));
        setOnClickListener(v -> openApp());
        applyStyle();
    }

    private TextView line(Context context, boolean bold) {
        TextView t = new TextView(context);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        addView(t);
        return t;
    }

    // ------------------------------------------------------------------ content

    protected void setCaption(CharSequence s) {
        setText(caption, s);
    }

    protected void setTitle(CharSequence s) {
        setText(title, s);
    }

    protected void setSubtitle(CharSequence s) {
        setText(subtitle, s);
    }

    private void setText(TextView t, CharSequence s) {
        if (s == null) s = "";
        if (!TextUtils.equals(t.getText(), s)) {
            t.setText(s);
            requestLayout(); // text sizes follow the text
        }
    }

    /**
     * Colour of the header icon, e.g. for a state (GPS fix, call); by default the card's colour.
     * With {@code caption} the header text takes it too.
     */
    protected void setHeaderColor(int color, boolean caption) {
        if (color == headerColor && caption == captionColored) return;
        headerColor = color;
        captionColored = caption;
        applyStyle();
    }

    /** Back to the card's own colour. */
    protected void resetHeaderColor() {
        setHeaderColor(tint, false);
    }

    /** 0..1, or negative to hide the bar. */
    protected void setProgress(float p) {
        boolean show = p >= 0;
        if (show != showProgress) {
            showProgress = show;
            requestLayout();
        }
        if (progress != p) {
            progress = p;
            invalidate();
        }
    }

    protected void setArt(Bitmap bm) {
        boolean show = bm != null;
        art.setImageBitmap(bm);
        if (show != (art.getVisibility() == VISIBLE)) {
            art.setVisibility(show ? VISIBLE : GONE);
            requestLayout();
        }
    }

    /** Adds a control button; the primary one (play/pause) gets a round background. */
    protected ImageButton addButton(int iconRes, int descRes, boolean primary, Runnable action) {
        ImageButton b = new ImageButton(getContext());
        b.setImageResource(iconRes);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setContentDescription(getContext().getString(descRes));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        if (primary) buttonCircles.add(circle);
        else circle.setColor(Color.TRANSPARENT);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), circle, mask));
        b.setOnClickListener(v -> {
            try {
                action.run();
            } catch (RuntimeException e) {
                Log.w(TAG, "control failed", e);
            }
        });
        addView(b);
        buttons.add(b);
        if (primary) primaryButton = b;
        applyStyle();
        return b;
    }

    protected void setButtonIcon(ImageButton b, int iconRes) {
        Object tag = b.getTag();
        if (tag instanceof Integer && (Integer) tag == iconRes) return;
        b.setTag(iconRes);
        b.setImageResource(iconRes);
    }

    /** What a tap on the panel opens: a component, falling back to the package's launch intent. */
    protected void setOpenTarget(String pkg, String cls) {
        openPackage = pkg;
        openTarget = cls != null ? new ComponentName(pkg, cls) : null;
    }

    protected void openApp() {
        Context c = getContext();
        try {
            if (openTarget != null) {
                c.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(openTarget)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "open " + openTarget + " failed", e);
        }
        if (openPackage == null) return;
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(openPackage);
        if (launch != null) {
            try {
                c.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) {
                Log.w(TAG, "open " + openPackage + " failed", e);
            }
        }
    }

    // ------------------------------------------------------------------ panel

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyStyle(); // the drawer style may have changed
    }

    @Override
    public void setWidgetStyle(WidgetStyle style) {
        boolean headerChanged = style != null && style.hideHeader != this.style.hideHeader;
        this.style = style != null ? style : WidgetStyle.DEFAULT;
        applyStyle();
        if (headerChanged) requestLayout();
    }

    @Override
    public boolean hasHeader() {
        return true;
    }

    @Override
    public int defaultBackgroundColor() {
        return HostStyle.defaultPanelColor(tint);
    }

    private float cornerPx() {
        return style.cornerPx(defaultCornerDp(), density);
    }

    private void applyStyle() {
        panelPaint.setColor(style.backgroundColor(defaultBackgroundColor()));
        panelMask.setCornerRadius(cornerPx());
        int fg = style.textColor(0xFF);
        int fg2 = style.textColor(0xB3);
        headerIcon.setImageTintList(ColorStateList.valueOf(headerColor));
        caption.setTextColor(captionColored ? headerColor : fg2);
        title.setTextColor(fg);
        subtitle.setTextColor(fg2);
        progressBg.setColor(style.textColor(0x33));
        progressFg.setColor(style.textColor(0xE6));
        for (ImageButton b : buttons) b.setImageTintList(ColorStateList.valueOf(fg));
        for (GradientDrawable c : buttonCircles) c.setColor(style.textColor(0x33));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        rect.set(0, 0, getWidth(), getHeight());
        float r = cornerPx();
        if (panelPaint.getAlpha() > 0) canvas.drawRoundRect(rect, r, r, panelPaint);
        if (showProgress && progress >= 0 && progressRect.width() > 0) {
            float pr = progressRect.height() / 2f;
            canvas.drawRoundRect(progressRect, pr, pr, progressBg);
            float right = progressRect.left + progressRect.width() * Math.min(1f, progress);
            if (right > progressRect.left) {
                canvas.drawRoundRect(progressRect.left, progressRect.top, right, progressRect.bottom, pr, pr, progressFg);
            }
        }
    }

    // ------------------------------------------------------------------ layout

    private int artL, artT, artS;
    private int textL, textR;
    private int headerTop, titleTop, subTop;
    private boolean headerShown, subShown;
    private int btnSize, btnTop, btnLeft, btnGap;

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
        if (w == 0 || h == 0) return;

        float pad = clamp(h * 0.08f, 6 * density, 14 * density);
        float innerW = w - 2 * pad;
        float innerH = h - 2 * pad;
        int n = 0;
        for (ImageButton b : buttons) if (b.getVisibility() != GONE) n++;

        // Controls: right of the text on wide, low widgets, else in a row at the bottom.
        boolean wide = n > 0 && innerW > 2.6f * innerH;
        float textBottom = pad + innerH;
        float textRight = pad + innerW;
        if (n > 0) {
            if (wide) {
                btnSize = (int) clamp(innerH * 0.62f, 28 * density, 64 * density);
                // The text keeps at least half of the width.
                btnSize = (int) Math.min(btnSize, innerW * 0.5f / (n * 1.15f));
                btnGap = (int) (btnSize * 0.15f);
                int rowW = n * btnSize + (n - 1) * btnGap;
                btnLeft = (int) (pad + innerW - rowW);
                btnTop = (int) (pad + (innerH - btnSize) / 2f);
                textRight = btnLeft - 8 * density;
            } else {
                btnSize = (int) clamp(innerH * 0.32f, 26 * density, 64 * density);
                btnSize = (int) Math.min(btnSize, innerW / (n * 1.25f));
                btnGap = (int) (btnSize * 0.25f);
                int rowW = n * btnSize + (n - 1) * btnGap;
                btnLeft = (int) (pad + (innerW - rowW) / 2f);
                btnTop = (int) (pad + innerH - btnSize);
                textBottom = btnTop - 4 * density;
            }
        }
        float textTop = pad;
        float textH = Math.max(0, textBottom - textTop);
        float textLeft = pad;

        // Cover art: a square on the left of the text, as tall as the text area but at most 40 % of
        // its width (tall cards), centred vertically; left out below 40 dp.
        float artMax = Math.min(textH, (textRight - textLeft) * 0.4f);
        if (art.getVisibility() != GONE && artMax >= 40 * density) {
            artS = (int) artMax;
            artL = (int) textLeft;
            artT = (int) (textTop + (textH - artS) / 2f);
            textLeft += artS + 10 * density;
            art.measure(exactly(artS), exactly(artS));
        } else {
            artS = 0;
            art.measure(exactly(0), exactly(0));
        }
        textL = (int) textLeft;
        textR = (int) Math.max(textLeft, textRight);
        int tw = textR - textL;

        // Text lines: title always; header, subtitle and progress only when there is room.
        headerShown = textH >= 44 * density && !style.hideHeader;
        subShown = textH >= 60 * density && subtitle.length() > 0;
        boolean prog = showProgress && textH >= 76 * density;
        float progH = prog ? 4 * density : 0;
        float wHeader = headerShown ? 0.2f : 0;
        float wSub = subShown ? 0.26f : 0;
        float sum = wHeader + 0.42f + wSub;
        float avail = textH - (prog ? progH + 8 * density : 0);
        float titlePx = Math.min(avail * 0.42f / sum * 0.82f, 40 * density);
        titlePx = Math.max(titlePx, 10 * density);
        float headerPx = Math.max(Math.min(titlePx * 0.48f, 15 * density), 10 * density);
        float subPx = Math.max(Math.min(titlePx * 0.62f, 22 * density), 10 * density);
        // Long texts shrink before they are cut: header to 75 %, subtitle to 60 %.
        int capW0 = Math.max(0, tw - (int) (headerPx * 1.15f) - (int) (5 * density));
        headerPx = fit(caption, headerPx, capW0, 0.75f, 9 * density);
        subPx = fit(subtitle, subPx, tw, 0.6f, 10 * density);
        setPx(caption, headerPx);
        setPx(subtitle, subPx);

        int iconS = (int) (headerPx * 1.15f);
        int capW = Math.max(0, tw - iconS - (int) (5 * density));
        headerIcon.measure(exactly(headerShown ? iconS : 0), exactly(headerShown ? iconS : 0));
        caption.measure(exactly(headerShown ? capW : 0), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        subtitle.measure(exactly(subShown ? tw : 0), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

        // The title gets what the other lines leave: one line, or two if it is too long.
        float gap = 4 * density;
        float others = (headerShown ? Math.max(iconS, caption.getMeasuredHeight()) + gap : 0)
                + (subShown ? subtitle.getMeasuredHeight() + gap : 0)
                + (prog ? progH + 2 * gap : 0);
        titlePx = fitTitle(titlePx, tw, textH - others);
        setPx(title, titlePx);
        if (title.getMaxLines() != titleLines) title.setMaxLines(titleLines);
        title.measure(exactly(tw), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

        // Vertical block: header, title, subtitle, progress; centred in the text area.
        float block = title.getMeasuredHeight();
        if (headerShown) block += Math.max(iconS, caption.getMeasuredHeight()) + gap;
        if (subShown) block += subtitle.getMeasuredHeight() + gap;
        if (prog) block += progH + 2 * gap;
        float y = textTop + Math.max(0, (textH - block) / 2f);
        headerTop = (int) y;
        if (headerShown) y += Math.max(iconS, caption.getMeasuredHeight()) + gap;
        titleTop = (int) y;
        y += title.getMeasuredHeight();
        if (subShown) {
            y += gap;
            subTop = (int) y;
            y += subtitle.getMeasuredHeight();
        }
        if (prog) {
            y += 2 * gap;
            progressRect.set(textL, y, textR, y + progH);
        } else {
            progressRect.setEmpty();
        }

        for (ImageButton b : buttons) {
            int s = b.getVisibility() == GONE ? 0 : btnSize;
            b.setPadding(s / 5, s / 5, s / 5, s / 5);
            b.measure(exactly(s), exactly(s));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (artS > 0) art.layout(artL, artT, artL + artS, artT + artS);
        else art.layout(0, 0, 0, 0);
        if (headerShown) {
            int iconS = headerIcon.getMeasuredWidth();
            int capH = caption.getMeasuredHeight();
            int rowH = Math.max(iconS, capH);
            int iy = headerTop + (rowH - iconS) / 2;
            headerIcon.layout(textL, iy, textL + iconS, iy + iconS);
            int cx = textL + iconS + (int) (5 * density);
            int cy = headerTop + (rowH - capH) / 2;
            caption.layout(cx, cy, cx + caption.getMeasuredWidth(), cy + capH);
        } else {
            headerIcon.layout(0, 0, 0, 0);
            caption.layout(0, 0, 0, 0);
        }
        title.layout(textL, titleTop, textL + title.getMeasuredWidth(), titleTop + title.getMeasuredHeight());
        if (subShown) {
            subtitle.layout(textL, subTop, textL + subtitle.getMeasuredWidth(), subTop + subtitle.getMeasuredHeight());
        } else {
            subtitle.layout(0, 0, 0, 0);
        }
        int x = btnLeft;
        for (ImageButton btn : buttons) {
            if (btn.getVisibility() == GONE) {
                btn.layout(0, 0, 0, 0);
                continue;
            }
            btn.layout(x, btnTop, x + btnSize, btnTop + btnSize);
            x += btnSize + btnGap;
        }
    }

    private final Paint measurePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float fit(TextView t, float px, int width, float minScale, float minPx) {
        if (width <= 0 || t.length() == 0) return px;
        measurePaint.set(t.getPaint());
        measurePaint.setTextSize(px);
        float need = measurePaint.measureText(t.getText(), 0, t.length());
        if (need <= width) return px;
        return Math.max(Math.max(px * width / need * 0.98f, px * minScale), minPx);
    }

    private final android.text.TextPaint titlePaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private int titleLines = 1;

    /**
     * Title size for the given width and height: as is if it fits; a little smaller on one line;
     * else on two lines (between words, never splitting one) at the largest size that fits the
     * height; else as small as needed on one line (down to 10 dp, then it is cut).
     */
    private float fitTitle(float px, int width, float room) {
        titleLines = 1;
        CharSequence text = title.getText();
        if (width <= 0 || text.length() == 0) return px;
        titlePaint.set(title.getPaint());
        titlePaint.setTextSize(px);
        float need = titlePaint.measureText(text, 0, text.length());
        if (need <= width) return px;
        float one = px * width / need * 0.98f; // a little margin against rounding
        if (one >= px * 0.8f) return one;
        float minPx = 10 * density;
        for (float sz = px; sz > one && sz >= minPx; sz -= px * 0.05f) {
            titlePaint.setTextSize(sz);
            Paint.FontMetrics fm = titlePaint.getFontMetrics();
            if (2 * (fm.descent - fm.ascent) > room) continue;
            if (widestWord(text) > width) continue;
            android.text.StaticLayout l = android.text.StaticLayout.Builder
                    .obtain(text, 0, text.length(), titlePaint, width)
                    .setIncludePad(false)
                    .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE)
                    .setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
                    .build();
            if (l.getLineCount() <= 2) {
                titleLines = 2;
                return sz;
            }
        }
        return Math.max(one, minPx);
    }

    private float widestWord(CharSequence text) {
        float max = 0;
        int start = 0;
        int n = text.length();
        for (int i = 0; i <= n; i++) {
            if (i == n || Character.isWhitespace(text.charAt(i))) {
                if (i > start) max = Math.max(max, titlePaint.measureText(text, start, i));
                start = i + 1;
            }
        }
        return max;
    }

    private static void setPx(TextView t, float px) {
        if (Math.abs(t.getTextSize() - px) > 0.05f) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
    }

    private static int exactly(int px) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, px), MeasureSpec.EXACTLY);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
