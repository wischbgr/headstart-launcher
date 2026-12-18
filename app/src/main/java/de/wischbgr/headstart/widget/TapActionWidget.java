package de.wischbgr.headstart.widget;

import java.util.function.BooleanSupplier;

/**
 * A widget whose tap the user's Tap setting (see WidgetAction) can set, e.g. the GPS card opens a
 * GPS app, Speed does nothing by default. The widget still decides first (e.g. it asks for the
 * location permission while that is missing), then runs the user's action, else its own.
 */
public interface TapActionWidget {

    /** What a tap does while the user picked nothing (e.g. "GPS app", "None"); null: not replaceable. */
    CharSequence defaultTapName();

    /** The user's Tap action: returns false if there is none (then the widget's own runs). */
    void setTapAction(BooleanSupplier action);

    /** Whether the user picked a Tap action (a widget that does nothing itself then takes taps). */
    default void setHasTapAction(boolean has) {
    }
}
