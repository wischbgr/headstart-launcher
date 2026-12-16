package de.wischbgr.headstart.widget;

import android.content.Context;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.MediaSessionCardView;

/**
 * "Media": the media session of whichever app plays (Spotify, YouTube Music, podcasts, …) on any
 * device, no head unit service needed. The card itself is the shared {@link MediaSessionCardView}
 * (the ZiQi plugin's "Media apps" card is the same); this only gives it Headstart's texts and icons.
 */
public class MediaWidgetView extends MediaSessionCardView {

    private static final int TINT = 0xFFEC407A;
    /** Saved state of this card (the last app played). */
    private static final String PREFS = "media";

    public MediaWidgetView(Context context) {
        super(context, res(), TINT, PREFS);
    }

    private static Res res() {
        Res r = new Res();
        r.icon = R.drawable.ic_media_music;
        r.prev = R.drawable.ic_media_prev;
        r.play = R.drawable.ic_media_play;
        r.pause = R.drawable.ic_media_pause;
        r.next = R.drawable.ic_media_next;
        r.prevDesc = R.string.media_prev;
        r.playPauseDesc = R.string.media_play_pause;
        r.nextDesc = R.string.media_next;
        r.caption = R.string.builtin_media;
        r.nothingPlaying = R.string.media_nothing_playing;
        r.accessNeeded = R.string.media_access_needed;
        r.accessHint = R.string.media_access_hint;
        r.animation = R.string.set_media_animation;
        r.animations = R.array.set_media_animations;
        r.cover = R.string.set_media_cover;
        r.progress = R.string.set_media_progress;
        r.app = R.string.set_media_app;
        r.anyApp = R.string.set_media_app_any;
        return r;
    }
}
