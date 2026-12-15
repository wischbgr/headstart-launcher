package de.wischbgr.headstart.media;

import android.service.notification.NotificationListenerService;

/**
 * Does nothing itself: with notification access granted to it (Android settings → Notification
 * access → Headstart), Headstart may read the media sessions of other apps (MediaSessionManager),
 * which the "Media apps" card of the Audio stack shows. See plugin-api HostMedia.
 */
public class MediaListenerService extends NotificationListenerService {
}
