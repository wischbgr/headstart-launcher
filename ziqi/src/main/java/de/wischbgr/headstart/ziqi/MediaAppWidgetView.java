package de.wischbgr.headstart.ziqi;

import android.content.Context;
import android.media.session.MediaController;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import de.wischbgr.headstart.plugin.MediaSessionCardView;

/**
 * "Media apps" card of the Audio stack: Headstart's media session card (plugin API 8) plus the
 * head unit: ▶ first ends the unit's Radio, Music or Bluetooth music source, so the two don't play
 * at the same time, and the unit's own players are left to their own cards.
 */
public class MediaAppWidgetView extends MediaSessionCardView implements CarLink.Listener {

    static final String K_APP = MediaSessionCardView.K_APP;
    private static final int TINT = 0xFFEC407A;
    /** Saved state of this card (the last app played): keep the name. */
    private static final String PREFS = "ziqi_media";
    /** Time for the radio / player to let go of the audio before the app starts. */
    private static final long AFTER_EXIT_MS = 400;

    /** Told when a media app starts playing, so the stack can move to this card. */
    interface PlayingListener {
        void onStartedPlaying();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private PlayingListener playingListener;
    private int currentSource;

    public MediaAppWidgetView(Context context) {
        super(context, res(), TINT, PREFS);
    }

    private static Res res() {
        Res r = new Res();
        r.icon = R.drawable.ic_car_music;
        r.prev = R.drawable.ic_car_prev;
        r.play = R.drawable.ic_car_play;
        r.pause = R.drawable.ic_car_pause;
        r.next = R.drawable.ic_car_next;
        r.prevDesc = R.string.car_prev;
        r.playPauseDesc = R.string.car_play_pause;
        r.nextDesc = R.string.car_next;
        r.caption = R.string.media_apps;
        r.nothingPlaying = R.string.car_nothing_playing;
        r.accessNeeded = R.string.media_access_needed;
        r.accessHint = R.string.media_access_hint;
        r.animation = R.string.set_animation;
        r.animations = R.array.set_animations;
        r.cover = R.string.set_cover;
        r.progress = R.string.set_progress;
        r.app = R.string.set_media_app;
        r.anyApp = R.string.set_media_app_any;
        return r;
    }

    void setPlayingListener(PlayingListener l) {
        playingListener = l;
    }

    @Override
    protected void onStartedPlaying() {
        if (playingListener != null) playingListener.onStartedPlaying();
    }

    /** The head unit's own players (radio, USB, Bluetooth) have their own cards. */
    @Override
    protected boolean ignoresApp(String pkg) {
        return super.ignoresApp(pkg) || pkg.startsWith("android.car.") || pkg.equals("com.android.bluetooth");
    }

    @Override
    protected void play(MediaController c) {
        if (currentSource == CarKeys.APP_RADIO || currentSource == CarKeys.APP_MUSIC
                || currentSource == CarKeys.APP_BT_MUSIC) {
            Bundle b = new Bundle();
            b.putInt("app_id", currentSource);
            b.putString("reason", "Headstart");
            CarLink.get().requestSync(CarKeys.REQ_EXIT_APP, b);
            main.postDelayed(() -> c.getTransportControls().play(), AFTER_EXIT_MS);
        } else {
            super.play(c);
        }
    }

    // ------------------------------------------------------------------ the unit's audio source

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        CarLink link = CarLink.get();
        if (link.isAvailable()) link.addListener(this, CarKeys.CUR_SOURCE, CarLink.TYPE_INT);
    }

    @Override
    protected void onDetachedFromWindow() {
        CarLink.get().removeListener(this);
        main.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    @Override
    public void onCarData(String key, Object value) {
        if (CarKeys.CUR_SOURCE.equals(key)) currentSource = value instanceof Integer ? (Integer) value : 0;
    }
}
