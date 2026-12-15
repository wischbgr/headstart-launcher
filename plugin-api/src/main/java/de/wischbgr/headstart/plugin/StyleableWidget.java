package de.wischbgr.headstart.plugin;

/**
 * A widget view that draws the user's {@link WidgetStyle} itself. Headstart draws a plain panel
 * behind widgets that don't implement this (e.g. other apps' AppWidgets).
 */
public interface StyleableWidget {

    void setWidgetStyle(WidgetStyle style);

    /** The background used when the style leaves it at default (ARGB; transparent for none). */
    int defaultBackgroundColor();

    /** The corner radius (dp) used when the style leaves it at default. */
    default float defaultCornerDp() {
        return 12;
    }

    /** True if the widget has a header line (icon + name) that {@link WidgetStyle#hideHeader} can hide. */
    default boolean hasHeader() {
        return false;
    }
}
