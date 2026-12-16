package de.wischbgr.headstart.plugin;

/**
 * One setting of a widget, shown by Headstart in the widget's menu (edit mode → label button)
 * above the look settings. Create with {@link #onOff}, {@link #choice}, {@link #slider} or {@link #app};
 * the values are saved per placed widget and handed to {@link ConfigurableWidget#applySettings}.
 * Keys are saved in Headstart's dashboard: never change them after release.
 */
public final class WidgetSetting {

    public static final int TYPE_ON_OFF = 0;
    public static final int TYPE_CHOICE = 1;
    public static final int TYPE_SLIDER = 2;
    /** Since plugin API 5. */
    public static final int TYPE_APP = 3;

    public final int type;
    public final String key;
    public final CharSequence label;

    /** {@link #TYPE_ON_OFF}: the default. */
    public final boolean defaultOn;

    /**
     * {@link #TYPE_CHOICE}: the saved values, their names (same order) and the default value.
     * {@link #TYPE_APP}: values and names are null, the default value is "" (no app).
     */
    public final String[] values;
    public final CharSequence[] names;
    public final String defaultValue;

    /** {@link #TYPE_SLIDER}: range, step and default, and the unit shown after the number (may be empty). */
    public final int min, max, step, defaultNumber;
    public final String unit;
    /** {@link #TYPE_SLIDER}: the value is shown divided by 10^decimals, see {@link #decimals(int)}. */
    public final int decimals;
    /** {@link #TYPE_SLIDER}: a value shown as a word instead of a number, see {@link #offAt}; else null. */
    public final Integer offValue;
    public final CharSequence offName;

    private WidgetSetting(int type, String key, CharSequence label, boolean defaultOn,
                          String[] values, CharSequence[] names, String defaultValue,
                          int min, int max, int step, int defaultNumber, String unit) {
        this(type, key, label, defaultOn, values, names, defaultValue, min, max, step, defaultNumber, unit,
                0, null, null);
    }

    private WidgetSetting(int type, String key, CharSequence label, boolean defaultOn,
                          String[] values, CharSequence[] names, String defaultValue,
                          int min, int max, int step, int defaultNumber, String unit,
                          int decimals, Integer offValue, CharSequence offName) {
        if (key == null || key.isEmpty()) throw new IllegalArgumentException("setting without key");
        this.type = type;
        this.key = key;
        this.label = label;
        this.defaultOn = defaultOn;
        this.values = values;
        this.names = names;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
        this.step = step;
        this.defaultNumber = defaultNumber;
        this.unit = unit;
        this.decimals = decimals;
        this.offValue = offValue;
        this.offName = offName;
    }

    /** A switch. */
    public static WidgetSetting onOff(String key, CharSequence label, boolean defaultOn) {
        return new WidgetSetting(TYPE_ON_OFF, key, label, defaultOn, null, null, null, 0, 0, 0, 0, null);
    }

    /**
     * One of a few options, shown as chips side by side (keep the names short).
     *
     * @param values       what is saved and handed to the widget
     * @param names        what the user sees, same order as values
     * @param defaultValue one of values
     */
    public static WidgetSetting choice(String key, CharSequence label, String[] values, CharSequence[] names,
                                       String defaultValue) {
        if (values.length == 0 || values.length != names.length) {
            throw new IllegalArgumentException(key + ": values and names must match");
        }
        return new WidgetSetting(TYPE_CHOICE, key, label, false, values.clone(), names.clone(), defaultValue,
                0, 0, 0, 0, null);
    }

    /**
     * An app from the app drawer, picked from a list. The value is the app's launch activity as a
     * flattened ComponentName ({@code ComponentName.unflattenFromString}), or "" while none is
     * picked. Since plugin API 5.
     */
    public static WidgetSetting app(String key, CharSequence label) {
        return new WidgetSetting(TYPE_APP, key, label, false, null, null, "", 0, 0, 0, 0, null);
    }

    /** A whole number from min to max in steps of step, shown with unit after it (e.g. "%", " s"). */
    public static WidgetSetting slider(String key, CharSequence label, int min, int max, int step,
                                       int defaultNumber, String unit) {
        if (max <= min || step <= 0) throw new IllegalArgumentException(key + ": bad range");
        return new WidgetSetting(TYPE_SLIDER, key, label, false, null, null, null, min, max, step, defaultNumber,
                unit != null ? unit : "");
    }

    /**
     * Slider: show the value with this many decimals, e.g. 1 shows 22 as "2.2" (the value saved and
     * handed to the widget stays the whole number 22).
     */
    public WidgetSetting decimals(int decimals) {
        requireSlider();
        return new WidgetSetting(type, key, label, defaultOn, values, names, defaultValue, min, max, step,
                defaultNumber, unit, decimals, offValue, offName);
    }

    /** Slider: this value (usually min or max) is shown as {@code name}, e.g. "Off", instead of a number. */
    public WidgetSetting offAt(int value, CharSequence name) {
        requireSlider();
        return new WidgetSetting(type, key, label, defaultOn, values, names, defaultValue, min, max, step,
                defaultNumber, unit, decimals, value, name);
    }

    private void requireSlider() {
        if (type != TYPE_SLIDER) throw new IllegalStateException(key + " is not a slider");
    }

    /** How a slider shows a value: the off name, or the number with its decimals and unit. */
    public String format(int value) {
        if (offValue != null && offValue == value) return String.valueOf(offName);
        if (decimals <= 0) return value + unit;
        return String.format(java.util.Locale.getDefault(), "%." + decimals + "f", value / Math.pow(10, decimals))
                + unit;
    }

    /** Whether a saved value is valid for this setting (wrong type, unknown option or out of range: no). */
    public boolean accepts(Object value) {
        switch (type) {
            case TYPE_ON_OFF:
                return value instanceof Boolean;
            case TYPE_CHOICE:
                if (!(value instanceof String)) return false;
                for (String v : values) if (v.equals(value)) return true;
                return false;
            case TYPE_APP:
                return value instanceof String;
            case TYPE_SLIDER:
                if (!(value instanceof Number)) return false;
                int n = ((Number) value).intValue();
                return n >= min && n <= max;
            default:
                return false;
        }
    }

    /** The default as a value of this setting's type (Boolean, String or Integer). */
    public Object defaultObject() {
        switch (type) {
            case TYPE_ON_OFF:
                return defaultOn;
            case TYPE_CHOICE:
            case TYPE_APP:
                return defaultValue;
            default:
                return defaultNumber;
        }
    }
}
