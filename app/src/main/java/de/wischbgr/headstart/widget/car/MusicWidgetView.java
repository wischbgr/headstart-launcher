package de.wischbgr.headstart.widget.car;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ImageButton;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.car.CarKeys;
import de.wischbgr.headstart.car.CarLink;

/** Local music player (USB/SD): title, artist, cover, track, progress; prev / play-pause / next. */
public class MusicWidgetView extends CarServiceCard {

    private static final ExecutorService COVERS = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "music-cover");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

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
    }

    /** Controls act on the music source; otherwise the first press switches to it. */
    private void command(String cmd) {
        if (currentSource != CarKeys.APP_MUSIC) {
            enterApp(CarKeys.APP_MUSIC);
            return;
        }
        getContext().sendBroadcast(new Intent(CarKeys.ACTION_MEDIA_CMD).putExtra("cmd", cmd));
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
        Context app = getContext().getApplicationContext();
        int max = Math.round(160 * density);
        COVERS.execute(() -> {
            Bitmap bm = null;
            try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(CarKeys.MEDIA_COVER_URI + f))) {
                if (in != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    bm = BitmapFactory.decodeStream(in, null, o);
                    if (bm != null && (bm.getWidth() > max || bm.getHeight() > max)) {
                        float s = max / (float) Math.max(bm.getWidth(), bm.getHeight());
                        Bitmap scaled = Bitmap.createScaledBitmap(bm, Math.round(bm.getWidth() * s),
                                Math.round(bm.getHeight() * s), true);
                        if (scaled != bm) bm.recycle();
                        bm = scaled;
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                bm = null;
            }
            Bitmap result = bm;
            post(() -> {
                if (f.equals(coverFile)) setArt(result);
            });
        });
    }

    @Override
    protected void onUnavailable() {
        setTitle(getContext().getString(R.string.car_unavailable));
    }
}
