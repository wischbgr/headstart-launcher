package de.wischbgr.headstart.plugin;

import java.util.function.IntUnaryOperator;

/** Styling set by Headstart, so plugin cards match the launcher. */
public final class HostStyle {

    private static volatile IntUnaryOperator panelColor;

    /** Cover animation of media cards on a track change, see {@link WidgetCardView#setTrackAnimation}. */
    public static final int TRACK_FLIP_OVER = 0, TRACK_FLIP_SIDEWAYS = 1, TRACK_TUMBLE = 2, TRACK_ZOOM = 3,
            TRACK_SLIDE = 4, TRACK_SWING = 5, TRACK_NONE = 6;

    /** Headstart: icon/tint colour → panel colour of the current drawer style. */
    public static void setPanelColorProvider(IntUnaryOperator provider) {
        panelColor = provider;
    }

    /** The default panel colour for a card with this tint colour. */
    public static int defaultPanelColor(int tint) {
        IntUnaryOperator p = panelColor;
        return p != null ? p.applyAsInt(tint) : 0x59000000;
    }

    private HostStyle() {
    }
}
