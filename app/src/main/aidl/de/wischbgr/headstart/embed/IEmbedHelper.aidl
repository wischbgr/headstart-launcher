package de.wischbgr.headstart.embed;

/**
 * The root helper (see Helper), running as the system user: it owns the hidden screens of the
 * App window cards, because Android 10 lets an app open further activities only on virtual
 * displays that it or the system owns. Only Headstart may call it.
 */
interface IEmbedHelper {
    /** A new hidden screen; returns its display id, or -1. */
    int createDisplay(String name, int width, int height, int densityDpi);

    void resizeDisplay(int displayId, int width, int height, int densityDpi);

    void releaseDisplay(int displayId);

    /**
     * Draws the screen's content into the SurfaceControl "container" (under Headstart's window,
     * binder "window") and routes its touches there.
     */
    boolean attach(int displayId, in Bundle args);

    /** Where the content sits in Headstart's window, so touches land on the right spot. */
    void setLocation(int displayId, IBinder window, int x, int y);

    /** On: content drawn, apps resumed. Off: apps stopped (card not visible). */
    void setDisplayState(int displayId, boolean on);
}
