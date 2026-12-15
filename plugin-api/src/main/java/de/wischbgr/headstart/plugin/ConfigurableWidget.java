package de.wischbgr.headstart.plugin;

import java.util.List;

/**
 * A widget view with settings of its own. Headstart shows them in the widget's menu (edit mode →
 * label button), saves the values per placed widget and calls {@link #applySettings} right after
 * creating the view and after every change in the menu.
 */
public interface ConfigurableWidget {

    /** The settings, in the order they are shown. Should not change while the view lives. */
    List<WidgetSetting> settings();

    void applySettings(WidgetSettings values);
}
