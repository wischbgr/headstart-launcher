package de.wischbgr.headstart.plugin;

import android.content.ComponentName;
import android.content.Context;

/**
 * Headstart's notification listener: once the user grants it notification access, code running
 * in Headstart (also plugin widgets) may read other apps' media sessions with
 * {@code MediaSessionManager.getActiveSessions(HostMedia.listener(context))}.
 */
public final class HostMedia {

    public static final String LISTENER_CLASS = "de.wischbgr.headstart.media.MediaListenerService";

    /** @param context any context of the Headstart process (a plugin context reports Headstart's package) */
    public static ComponentName listener(Context context) {
        return new ComponentName(context.getPackageName(), LISTENER_CLASS);
    }

    private HostMedia() {
    }
}
