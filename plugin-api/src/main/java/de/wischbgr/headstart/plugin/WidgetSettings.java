package de.wischbgr.headstart.plugin;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The values of a placed widget's {@link WidgetSetting}s. A setting the user never changed (or
 * one whose saved value no longer fits, e.g. a removed option) reads as its default.
 */
public final class WidgetSettings {

    private final Map<String, WidgetSetting> declared = new HashMap<>();
    private final Map<String, Object> saved;

    /** @param saved key → Boolean, String or Integer, as saved by Headstart (may be null) */
    public WidgetSettings(List<WidgetSetting> settings, Map<String, Object> saved) {
        for (WidgetSetting s : settings) declared.put(s.key, s);
        this.saved = saved != null ? saved : Collections.emptyMap();
    }

    /**
     * The same saved values, read with another list of settings: for a widget that holds others
     * (like the Audio stack its cards) and hands each the values of its own settings.
     */
    public WidgetSettings with(List<WidgetSetting> settings) {
        return new WidgetSettings(settings, saved);
    }

    public boolean isOn(String key) {
        return (Boolean) get(key, WidgetSetting.TYPE_ON_OFF);
    }

    public String choice(String key) {
        return (String) get(key, WidgetSetting.TYPE_CHOICE);
    }

    /** A {@link WidgetSetting#app} setting: the flattened ComponentName, or "" for none. */
    public String app(String key) {
        return (String) get(key, WidgetSetting.TYPE_APP);
    }

    public int number(String key) {
        return ((Number) get(key, WidgetSetting.TYPE_SLIDER)).intValue();
    }

    private Object get(String key, int type) {
        WidgetSetting s = declared.get(key);
        if (s == null || s.type != type) throw new IllegalArgumentException("no setting " + key + " of that type");
        Object v = saved.get(key);
        return s.accepts(v) ? v : s.defaultObject();
    }
}
