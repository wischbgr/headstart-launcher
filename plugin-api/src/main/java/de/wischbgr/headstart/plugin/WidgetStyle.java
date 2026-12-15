package de.wischbgr.headstart.plugin;

/**
 * The user's look for one dashboard widget (edit mode → label button): background colour,
 * transparency, corner radius and text colour. Every part can be left at the widget's default.
 */
public final class WidgetStyle {

    public static final WidgetStyle DEFAULT = new WidgetStyle(null, -1, -1, null, false);

    /** Background RGB (alpha ignored), or null for the widget's own default colour. */
    public final Integer background;
    /** Background alpha 0..255, or -1: that of the default colour (opaque for a custom colour). */
    public final int alpha;
    /** Corner radius in dp, or -1 for the widget's default. */
    public final float cornerDp;
    /** Text and icon colour (ARGB), or null for the default (white). */
    public final Integer text;
    /** Hide the header line (icon + name) of widgets that have one, see {@link StyleableWidget#hasHeader()}. */
    public final boolean hideHeader;

    public WidgetStyle(Integer background, int alpha, float cornerDp, Integer text) {
        this(background, alpha, cornerDp, text, false);
    }

    public WidgetStyle(Integer background, int alpha, float cornerDp, Integer text, boolean hideHeader) {
        this.background = background;
        this.alpha = alpha;
        this.cornerDp = cornerDp;
        this.text = text;
        this.hideHeader = hideHeader;
    }

    /** The background to draw, given the widget's default background (ARGB, may be transparent). */
    public int backgroundColor(int defaultColor) {
        int rgb = (background != null ? background : defaultColor) & 0xFFFFFF;
        int a = alpha >= 0 ? alpha : background != null ? 0xFF : defaultColor >>> 24;
        return (Math.min(255, a) << 24) | rgb;
    }

    public float cornerPx(float defaultDp, float density) {
        return (cornerDp >= 0 ? cornerDp : defaultDp) * density;
    }

    /** Text colour with the given alpha (0..255) applied, for secondary text. */
    public int textColor(int alpha255) {
        int c = text != null ? text : 0xFFFFFFFF;
        int a = (c >>> 24) * alpha255 / 255;
        return (a << 24) | (c & 0xFFFFFF);
    }

    public boolean isDefault() {
        return background == null && alpha < 0 && cornerDp < 0 && text == null && !hideHeader;
    }
}
