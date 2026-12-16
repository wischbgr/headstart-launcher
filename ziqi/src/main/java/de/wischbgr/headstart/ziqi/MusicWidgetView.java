package de.wischbgr.headstart.ziqi;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageButton;

import java.util.List;

import de.wischbgr.headstart.plugin.Covers;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.ziqi.R;

/** Local music player (USB/SD): title, artist, cover, track, progress; prev / play-pause / next. */
public class MusicWidgetView extends CarServiceCard implements ConfigurableWidget {

    private String file, title, artist, album;
    private int track, tracks;
    private int time, total;
    private boolean playing;
    private String coverFile;
    private final ImageButton play;

    public MusicWidgetView(Context context) {
        super(context, R.drawable.ic_car_music, 0xFFAB47BC,
                CarKeys.MEDIA_ID3, CarLink.TYPE_BUNDLE,
                CarKeys.MEDIA_INDEX, CarLink.TYPE_BUNDLE,
                CarKeys.MEDIA_TIME, CarLink.TYPE_BUNDLE,
                CarKeys.MEDIA_IS_PLAYING, CarLink.TYPE_INT);
        setOpenTarget("android.car.app.media", "android.car.app.media.MediaMain");
        addButton(R.drawable.ic_car_prev, R.string.car_prev, false, () -> command("prev"));
        play = addButton(R.drawable.ic_car_play, R.string.car_play_pause, true, () -> command("play_pause"));
        addButton(R.drawable.ic_car_next, R.string.car_next, false, () -> command("next"));
        setCaption(context.getString(R.string.builtin_music));
        setHeroArt(true); // cover across the top on tall cards, like Media apps
    }

    /** Controls act on the music source; otherwise the first press switches to it. */
    private void command(String cmd) {
        if (currentSource != CarKeys.APP_MUSIC) {
            enterApp(CarKeys.APP_MUSIC);
            return;
        }
        if ("prev".equals(cmd) || "next".equals(cmd)) noteSkip("prev".equals(cmd));
        getContext().sendBroadcast(new Intent(CarKeys.ACTION_MEDIA_CMD).putExtra("cmd", cmd));
    }

    /** Animation, cover and progress bar, see {@link CarServiceCard#mediaSettings}. */
    @Override
    public List<WidgetSetting> settings() {
        return mediaSettings(getContext());
    }

    @Override
    public void applySettings(WidgetSettings values) {
        applyMediaSettings(values);
    }

    @Override
    protected void onData(String key, Object value) {
        Bundle b = value instanceof Bundle ? (Bundle) value : null;
        switch (key) {
            case CarKeys.MEDIA_ID3:
                file = b != null ? b.getString("file") : null;
                title = b != null ? b.getString("title") : null;
                artist = b != null ? b.getString("artist") : null;
                album = b != null ? b.getString("album") : null;
                setTrackId(file);
                loadCover();
                break;
            case CarKeys.MEDIA_INDEX:
                track = b != null ? b.getInt("curr") : 0;
                tracks = b != null ? b.getInt("total") : 0;
                break;
            case CarKeys.MEDIA_TIME:
                time = b != null ? b.getInt("curr") : 0;
                total = b != null ? b.getInt("total") : 0;
                break;
            case CarKeys.MEDIA_IS_PLAYING:
                playing = asInt(value, 0) == 1;
                break;
            default:
                break;
        }
    }

    @Override
    protected void refresh() {
        Context c = getContext();
        String cap = c.getString(R.string.builtin_music);
        if (tracks > 0) cap += " · " + track + "/" + tracks;
        setCaption(cap);
        String name = title;
        if ((name == null || name.isEmpty()) && file != null) {
            name = file.substring(file.lastIndexOf('/') + 1);
            int dot = name.lastIndexOf('.');
            if (dot > 0) name = name.substring(0, dot);
        }
        if (name == null || name.isEmpty()) {
            setTitle(c.getString(R.string.builtin_music));
            setSubtitle(c.getString(R.string.car_nothing_playing));
        } else {
            setTitle(name);
            boolean hasArtist = artist != null && !artist.isEmpty();
            boolean hasAlbum = album != null && !album.isEmpty();
            setSubtitle(hasArtist && hasAlbum ? artist + " · " + album : hasArtist ? artist : hasAlbum ? album : null);
        }
        setProgress(total > 0 && file != null ? time / (float) total : -1);
        boolean showPause = playing && currentSource == CarKeys.APP_MUSIC;
        setButtonIcon(play, showPause ? R.drawable.ic_car_pause : R.drawable.ic_car_play);
    }

    /** Cover from the player's image provider, decoded in the background, once per file. */
    private void loadCover() {
        String f = file;
        if (f == null || f.isEmpty()) {
            coverFile = null;
            setArt(null);
            return;
        }
        if (f.equals(coverFile)) return;
        coverFile = f;
        Covers.load(this, CarKeys.MEDIA_COVER_URI + f, bm -> {
            if (f.equals(coverFile)) setArt(bm);
        });
    }

    @Override
    protected void onUnavailable() {
        setTitle(getContext().getString(R.string.car_unavailable));
    }
}
