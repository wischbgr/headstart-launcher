package de.wischbgr.headstart.plugin;

import java.util.function.IntUnaryOperator;

/** Styling set by Headstart, so plugin cards match the launcher. */
public final class HostStyle {

    private static volatile IntUnaryOperator panelColor;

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
