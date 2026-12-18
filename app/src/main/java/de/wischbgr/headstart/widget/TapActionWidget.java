package de.wischbgr.headstart.widget;

import java.util.function.BooleanSupplier;

/**
 * A widget with a tap action of its own that can be replaced by the user's Tap setting (see
 * WidgetAction), e.g. the GPS widgets open a GPS app. The widget still decides first (e.g. it asks
 * for the location permission while that is missing), then runs the user's action, else its own.
 */
public interface TapActionWidget {

    /** What a tap does while the user picked nothing (e.g. "GPS app"); null: not replaceable. */
    CharSequence defaultTapName();

    /** The user's Tap action: returns false if there is none (then the widget's own runs). */
    void setTapAction(BooleanSupplier action);
}
