package de.wischbgr.headstart.ziqi;

import android.content.Context;
import android.widget.ImageButton;

import java.util.List;

import de.wischbgr.headstart.plugin.Covers;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.ziqi.R;

/** Bluetooth audio (A2DP/AVRCP): title, artist, phone, cover (if the phone sends one); prev / play-pause / next. */
public class BtMusicWidgetView extends CarServiceCard implements ConfigurableWidget {

    private String title, artist, device;
    private boolean playing, connected;
    private String cover;
    private final ImageButton play;

    public BtMusicWidgetView(Context context) {
        super(context, R.drawable.ic_car_bluetooth, 0xFF42A5F5,
                CarKeys.BT_AVRCP_INFO, CarLink.TYPE_STRING_ARRAY,
                CarKeys.BT_A2DP_STATE, CarLink.TYPE_INT,
                CarKeys.BT_HFP_STATE, CarLink.TYPE_INT,
                CarKeys.BT_REMOTE_NAME, CarLink.TYPE_STRING,
                CarKeys.BT_ALBUM_ART, CarLink.TYPE_STRING);
        setOpenTarget("android.car.app.bt", "android.car.app.bt.BtMainMusic");
        addButton(R.drawable.ic_car_prev, R.string.car_prev, false, () -> command(CarKeys.BT_A2DP_PREV));
        play = addButton(R.drawable.ic_car_play, R.string.car_play_pause, true, () -> command(CarKeys.BT_A2DP_PLAY_PAUSE));
        addButton(R.drawable.ic_car_next, R.string.car_next, false, () -> command(CarKeys.BT_A2DP_NEXT));
        setCaption(context.getString(R.string.builtin_bt_music));
        setHeroArt(true); // cover across the top on tall cards, like Media apps
    }

    /** Controls act on the BT source; otherwise the first press switches to it (like the stock card). */
    private void command(String req) {
        if (currentSource != CarKeys.APP_BT_MUSIC) {
            enterApp(CarKeys.APP_BT_MUSIC);
            return;
        }
        if (CarKeys.BT_A2DP_PREV.equals(req) || CarKeys.BT_A2DP_NEXT.equals(req)) {
            noteSkip(CarKeys.BT_A2DP_PREV.equals(req));
        }
        CarLink.get().requestOneway(req, null);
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
        switch (key) {
            case CarKeys.BT_AVRCP_INFO:
                String[] a = value instanceof String[] ? (String[]) value : null;
                title = a != null && a.length > 0 ? a[0] : null;
                artist = a != null && a.length > 1 ? a[1] : null;
                if (title != null && !title.isEmpty()) setTrackId(title + "\n" + artist);
                break;
            case CarKeys.BT_A2DP_STATE:
                playing = asInt(value, 0) == CarKeys.A2DP_PLAYING;
                break;
            case CarKeys.BT_HFP_STATE:
                int s = asInt(value, 0);
                connected = s >= CarKeys.HFP_CONNECTED;
                break;
            case CarKeys.BT_ALBUM_ART:
                loadCover(value instanceof String ? (String) value : null);
                break;
            case CarKeys.BT_REMOTE_NAME:
                device = value instanceof String ? (String) value : null;
                break;
            default:
                break;
        }
    }

    @Override
    protected void refresh() {
        Context c = getContext();
        boolean hasDevice = device != null && !device.isEmpty();
        setCaption(hasDevice ? device : c.getString(R.string.builtin_bt_music));
        if (!connected) {
            setTitle(c.getString(R.string.car_bt_music_not_connected));
            setSubtitle(null);
            if (cover != null) loadCover(null);
        } else if (title != null && !title.isEmpty()) {
            setTitle(title);
            setSubtitle(artist);
        } else {
            setTitle(c.getString(R.string.builtin_bt_music));
            setSubtitle(c.getString(R.string.car_nothing_playing));
        }
        boolean showPause = playing && currentSource == CarKeys.APP_BT_MUSIC;
        setButtonIcon(play, showPause ? R.drawable.ic_car_pause : R.drawable.ic_car_play);
    }

    /** The BT service saves each cover to a file and reports its path; the same path may get a new picture. */
    private void loadCover(String path) {
        cover = path;
        if (path == null || path.isEmpty() || "null".equals(path)) {
            setArt(null);
            return;
        }
        Covers.load(this, path, bm -> {
            if (path.equals(cover)) setArt(bm);
        });
    }

    @Override
    protected void onUnavailable() {
        setTitle(getContext().getString(R.string.car_unavailable));
    }
}
