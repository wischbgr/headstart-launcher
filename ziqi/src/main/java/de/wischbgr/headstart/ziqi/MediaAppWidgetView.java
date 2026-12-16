package de.wischbgr.headstart.ziqi;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.widget.ImageButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.HostMedia;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * "Media apps" card of the Audio stack: the media session of whichever app plays (Spotify,
 * YouTube Music, podcasts, …): app name, title, artist · album, cover, progress and
 * prev / play-pause / next. Needs notification access for Headstart's listener (Android settings;
 * a tap on the card opens that page while it is missing). ▶ first ends the head unit's Radio,
 * Music or Bluetooth music source, so the two don't play at the same time. The cover comes as a
 * bitmap in the session metadata, or else as a content/file URI that is loaded in the background.
 */
public class MediaAppWidgetView extends CarServiceCard implements ConfigurableWidget {

    static final String K_APP = "media_app";
    private static final String ANY = "any";

    private static final String TAG = "MediaAppCard";
    private static final int TINT = 0xFFEC407A;
    private static final Map<String, Integer> APP_COLORS = new HashMap<>();
    private static final String PREFS = "ziqi_media";
    private static final String KEY_LAST = "last_package";
    /** Time for the radio / player to let go of the audio before the app starts. */
    private static final long AFTER_EXIT_MS = 400;

    static {
        APP_COLORS.put("com.spotify.music", 0xFF1ED760);
        APP_COLORS.put("com.google.android.apps.youtube.music", 0xFFFF0033);
    }

    /** Told when a media app starts playing, so the stack can move to this card. */
    interface PlayingListener {
        void onStartedPlaying();
    }

    private final MediaSessionManager msm;
    private final NotificationManager nm;
    private final ComponentName listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ImageButton play;
    private final Map<String, String> labels = new HashMap<>();
    private PlayingListener playingListener;
    private MediaController controller;
    private boolean sessionsListening;
    private boolean wasPlaying;
    private Bitmap artSource;
    private String lastTrackId;
    /** Cover URI being shown or loaded. */
    private String artUri;
    /** The cover loaded from artUri (null while loading). */
    private Bitmap uriArt;
    /** Apps whose cover URIs couldn't be read (e.g. no permission): their bitmaps are used. */
    private final java.util.Set<String> unreadableArtUris = new java.util.HashSet<>();
    /** Setting: the only app this card follows, or null for any. */
    private String onlyPackage;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = this::pick;

    /**
     * The current controller's state and metadata as its callbacks deliver them. Asking the
     * controller instead is a blocking call into the system each time (the metadata with its
     * cover bitmap): during a track change Spotify sends dozens of updates, and those calls kept
     * the main thread from drawing frames.
     */
    private PlaybackState state;
    private MediaMetadata metadata;
    /** The app's queue (Spotify: the current track, then what comes next), for the change's direction. */
    private List<MediaSession.QueueItem> queue;
    private String lastTitle;
    private boolean updatePosted;
    private final Runnable postedUpdate = () -> {
        updatePosted = false;
        update();
    };

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState s) {
            state = s;
            postUpdate();
        }

        @Override
        public void onMetadataChanged(MediaMetadata md) {
            metadata = md;
            postUpdate();
        }

        @Override
        public void onQueueChanged(List<MediaSession.QueueItem> q) {
            queue = q;
        }

        @Override
        public void onSessionDestroyed() {
            setController(null);
            if (sessionsListening) pick(sessions());
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            if (isPlaying()) main.postDelayed(this, 1000);
        }
    };

    public MediaAppWidgetView(Context context) {
        super(context, R.drawable.ic_car_music, TINT);
        msm = context.getSystemService(MediaSessionManager.class);
        nm = context.getSystemService(NotificationManager.class);
        listener = HostMedia.listener(context);
        addButton(R.drawable.ic_car_prev, R.string.car_prev, false, () -> {
            if (controller == null) return;
            noteSkip(true);
            controller.getTransportControls().skipToPrevious();
        });
        play = addButton(R.drawable.ic_car_play, R.string.car_play_pause, true, this::playPause);
        addButton(R.drawable.ic_car_next, R.string.car_next, false, () -> {
            if (controller == null) return;
            noteSkip(false);
            controller.getTransportControls().skipToNext();
        });
        setCaption(context.getString(R.string.media_apps));
        setHeroArt(true);
    }

    @Override
    public List<WidgetSetting> settings() {
        List<WidgetSetting> list = mediaSettings(getContext());
        list.add(appSetting(getContext()));
        return list;
    }

    /**
     * Any app, or one of the installed apps with a media browser service (Spotify, YouTube Music,
     * podcast apps, …), by name.
     */
    static WidgetSetting appSetting(Context c) {
        PackageManager pm = c.getPackageManager();
        java.util.TreeMap<String, String> apps = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ResolveInfo ri : pm.queryIntentServices(new Intent("android.media.browse.MediaBrowserService"), 0)) {
            String pkg = ri.serviceInfo.packageName;
            if (isOwnPlayer(pkg, c)) continue;
            apps.put(String.valueOf(ri.serviceInfo.applicationInfo.loadLabel(pm)), pkg);
        }
        List<String> values = new ArrayList<>();
        List<CharSequence> names = new ArrayList<>();
        values.add(ANY);
        names.add(c.getText(R.string.set_media_app_any));
        for (Map.Entry<String, String> e : apps.entrySet()) {
            if (values.contains(e.getValue())) continue;
            values.add(e.getValue());
            names.add(e.getKey());
        }
        return WidgetSetting.choice(K_APP, c.getText(R.string.set_media_app), values.toArray(new String[0]),
                names.toArray(new CharSequence[0]), ANY);
    }

    @Override
    public void applySettings(WidgetSettings values) {
        applyMediaSettings(values);
        String app = values.choice(K_APP);
        String only = ANY.equals(app) ? null : app;
        if (java.util.Objects.equals(only, onlyPackage)) return;
        onlyPackage = only;
        if (sessionsListening) {
            setController(null);
            pick(sessions());
        } else {
            refresh();
        }
    }

    void setPlayingListener(PlayingListener l) {
        playingListener = l;
    }

    // ------------------------------------------------------------------ sessions

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startSessions();
        refresh();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopSessions();
        main.removeCallbacks(tick);
        main.removeCallbacks(postedUpdate);
        updatePosted = false;
        super.onDetachedFromWindow();
    }

    /** Back from the notification access page: start if it was granted. */
    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && !sessionsListening) {
            startSessions();
            refresh();
        }
    }

    private boolean granted() {
        try {
            return nm != null && nm.isNotificationListenerAccessGranted(listener);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void startSessions() {
        if (sessionsListening || msm == null || !granted()) return;
        try {
            msm.addOnActiveSessionsChangedListener(sessionsChanged, listener, main);
            sessionsListening = true;
            pick(sessions());
        } catch (SecurityException e) {
            Log.w(TAG, "no access to media sessions", e);
        }
    }

    private void stopSessions() {
        if (sessionsListening) {
            sessionsListening = false;
            msm.removeOnActiveSessionsChangedListener(sessionsChanged);
        }
        setController(null);
    }

    private List<MediaController> sessions() {
        try {
            return msm.getActiveSessions(listener);
        } catch (SecurityException e) {
            return java.util.Collections.emptyList();
        }
    }

    /** The head unit's own players (radio, USB, Bluetooth) and calls have their own cards. */
    private static boolean isOwnPlayer(String pkg, Context c) {
        return pkg.startsWith("android.car.") || pkg.equals("com.android.bluetooth")
                || pkg.equals("com.android.server.telecom") || pkg.equals(c.getPackageName());
    }

    /** Own players, and with the App setting every app but that one. */
    private boolean ignored(String pkg) {
        return isOwnPlayer(pkg, getContext()) || (onlyPackage != null && !onlyPackage.equals(pkg));
    }

    /** A playing app wins; else keep the current one while it exists; else the most recent. */
    private void pick(List<MediaController> list) {
        if (list == null) return;
        MediaController playing = null, current = null, first = null;
        for (MediaController c : list) {
            if (ignored(c.getPackageName())) continue;
            if (first == null) first = c;
            if (playing == null && isPlaying(c)) playing = c;
            if (controller != null && c.getSessionToken().equals(controller.getSessionToken())) current = c;
        }
        setController(playing != null ? playing : current != null ? current : first);
    }

    private void setController(MediaController c) {
        if (c == controller || (c != null && controller != null && c.getSessionToken().equals(controller.getSessionToken()))) {
            return;
        }
        if (controller != null) controller.unregisterCallback(callback);
        controller = c;
        state = c == null ? null : c.getPlaybackState();
        metadata = c == null ? null : c.getMetadata();
        queue = c == null ? null : c.getQueue();
        if (c != null) {
            c.registerCallback(callback, main);
            prefs().edit().putString(KEY_LAST, c.getPackageName()).apply();
        }
        update();
    }

    /** Updates that arrive together (state and metadata, bursts) make one refresh. */
    private void postUpdate() {
        if (updatePosted) return;
        updatePosted = true;
        main.post(postedUpdate);
    }

    private void update() {
        main.removeCallbacks(postedUpdate);
        updatePosted = false;
        boolean playing = isPlaying();
        if (playing && !wasPlaying && playingListener != null) playingListener.onStartedPlaying();
        wasPlaying = playing;
        main.removeCallbacks(tick);
        refresh();
        if (playing) main.postDelayed(tick, 1000);
    }

    private boolean isPlaying() {
        return controller != null && isPlaying(state);
    }

    private static boolean isPlaying(MediaController c) {
        return isPlaying(c.getPlaybackState());
    }

    private static boolean isPlaying(PlaybackState s) {
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING
                || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    // ------------------------------------------------------------------ controls

    private void playPause() {
        if (controller == null) {
            openLastApp();
            return;
        }
        if (isPlaying()) {
            controller.getTransportControls().pause();
            return;
        }
        MediaController c = controller;
        if (currentSource == CarKeys.APP_RADIO || currentSource == CarKeys.APP_MUSIC
                || currentSource == CarKeys.APP_BT_MUSIC) {
            exitApp(currentSource);
            main.postDelayed(() -> c.getTransportControls().play(), AFTER_EXIT_MS);
        } else {
            c.getTransportControls().play();
        }
    }

    @Override
    protected void openApp() {
        Context ctx = getContext();
        if (!granted()) {
            start(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            return;
        }
        if (controller != null) {
            PendingIntent pi = controller.getSessionActivity();
            if (pi != null) {
                try {
                    pi.send();
                    return;
                } catch (PendingIntent.CanceledException e) {
                    Log.w(TAG, "session activity gone", e);
                }
            }
            start(ctx.getPackageManager().getLaunchIntentForPackage(controller.getPackageName()));
            return;
        }
        openLastApp();
    }

    private void openLastApp() {
        String pkg = onlyPackage != null ? onlyPackage : prefs().getString(KEY_LAST, null);
        if (pkg != null) start(getContext().getPackageManager().getLaunchIntentForPackage(pkg));
    }

    private void start(Intent i) {
        if (i == null) return;
        try {
            getContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w(TAG, "start " + i + " failed", e);
        }
    }

    private android.content.SharedPreferences prefs() {
        return getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ display

    @Override
    protected void onData(String key, Object value) {
        // Only the source matters here (CarServiceCard keeps currentSource).
    }

    @Override
    protected void onUnavailable() {
        // Works without the car service too.
    }

    @Override
    protected void refresh() {
        Context c = getContext();
        if (!sessionsListening && !granted()) { // following sessions means access was granted
            setCaption(c.getString(R.string.media_apps));
            resetHeaderColor();
            setTitle(c.getString(R.string.media_access_needed));
            setSubtitle(c.getString(R.string.media_access_hint));
            setProgress(-1);
            showArt(null);
            setButtonIcon(play, R.drawable.ic_car_play);
            return;
        }
        if (controller == null) {
            setCaption(c.getString(R.string.media_apps));
            resetHeaderColor();
            setTitle(c.getString(R.string.car_nothing_playing));
            String last = onlyPackage != null ? onlyPackage : prefs().getString(KEY_LAST, null);
            setSubtitle(last != null ? label(last) : null);
            setProgress(-1);
            showArt(null);
            setButtonIcon(play, R.drawable.ic_car_play);
            return;
        }
        String pkg = controller.getPackageName();
        setCaption(label(pkg));
        Integer color = APP_COLORS.get(pkg);
        if (color != null) setHeaderColor(color, false);
        else resetHeaderColor();

        MediaMetadata md = metadata;
        String title = text(md, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String artist = text(md, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String album = text(md, MediaMetadata.METADATA_KEY_ALBUM, null);
        String id = title == null ? null : pkg + "\n" + title + "\n" + artist;
        // A new track's cover is always handed on, also when it is the same picture (same album):
        // the track change animation waits for it.
        boolean newTrack = id != null && !id.equals(lastTrackId);
        if (newTrack) artSource = null;
        lastTrackId = id;
        setTrackId(id, newTrack ? queueDirection(lastTitle, title) : 0);
        lastTitle = title;
        if (title == null) {
            setTitle(c.getString(R.string.car_nothing_playing));
            setSubtitle(null);
        } else {
            setTitle(title);
            setSubtitle(artist != null && album != null ? artist + " · " + album : artist != null ? artist : album);
        }
        // A cover URI names the track's cover from the first update on. The bitmaps come in steps
        // (Spotify: none, its grey placeholder, then a 300 px version, up to 2 s after the title),
        // so the URI wins when the app lets Headstart read it.
        String uri = md == null ? null : firstUri(md);
        if (uri != null && !unreadableArtUris.contains(pkg)) {
            showArtUri(uri, pkg, newTrack);
        } else {
            clearUriArt();
            showArt(md == null ? null : firstBitmap(md));
        }

        long duration = md != null ? md.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0;
        PlaybackState st = state;
        if (duration > 0 && st != null && st.getPosition() >= 0) {
            long pos = st.getPosition();
            if (st.getState() == PlaybackState.STATE_PLAYING) {
                pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
            }
            setProgress(Math.min(1f, Math.max(0f, pos / (float) duration)));
        } else {
            setProgress(-1);
        }
        setButtonIcon(play, isPlaying() ? R.drawable.ic_car_pause : R.drawable.ic_car_play);
    }

    /**
     * Where the new track lies in the app's queue from the old one: 1 after it, -1 before it,
     * 0 unknown. Spotify's queue holds the current track and what comes next, so a track that is
     * not in it while the old one heads it came from before (⏮, also from the steering wheel).
     * The queue changes a little after the title, so this still sees the old one.
     */
    private int queueDirection(String oldTitle, String newTitle) {
        List<MediaSession.QueueItem> q = queue;
        if (q == null || q.isEmpty() || oldTitle == null || newTitle == null || oldTitle.equals(newTitle)) return 0;
        long active = state == null ? MediaSession.QueueItem.UNKNOWN_ID : state.getActiveQueueItemId();
        int old = -1;
        for (int i = 0; i < q.size(); i++) {
            if (oldTitle.equals(queueTitle(q.get(i))) && (old < 0 || q.get(i).getQueueId() == active)) old = i;
        }
        if (old < 0) return 0;
        for (int i = old + 1; i < q.size(); i++) if (newTitle.equals(queueTitle(q.get(i)))) return 1;
        for (int i = old - 1; i >= 0; i--) if (newTitle.equals(queueTitle(q.get(i)))) return -1;
        return old == 0 ? -1 : 0;
    }

    private static String queueTitle(MediaSession.QueueItem item) {
        CharSequence t = item.getDescription().getTitle();
        return t == null ? null : t.toString();
    }

    private static String text(MediaMetadata md, String key, String fallbackKey) {
        if (md == null) return null;
        CharSequence s = md.getText(key);
        if ((s == null || s.length() == 0) && fallbackKey != null) s = md.getText(fallbackKey);
        return s == null || s.length() == 0 ? null : s.toString();
    }

    private static Bitmap firstBitmap(MediaMetadata md) {
        Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        return b;
    }

    private static String firstUri(MediaMetadata md) {
        for (String key : new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI}) {
            String u = md.getString(key);
            if (Covers.supported(u)) return u;
        }
        return null;
    }

    /**
     * Cover art as the app hands it over: the card skips the same picture again in the background
     * (each metadata read is a new Bitmap object, also for the same cover).
     */
    private void showArt(Bitmap b) {
        if (b == artSource) return;
        artSource = b;
        setArt(b);
    }

    /** Drops a cover that came from a URI (showArt only knows bitmaps). */
    private void clearUriArt() {
        if (artUri == null) return;
        artUri = null;
        uriArt = null;
        artSource = null;
        setArt(null);
    }

    /**
     * Cover from a URI, loaded once per URI; the old cover stays until the new one is there. A new
     * track with the same cover (same album) gets it again: the track change animation waits for it.
     * If the app's URI can't be read, its bitmaps are used from then on.
     */
    private void showArtUri(String uri, String pkg, boolean newTrack) {
        if (uri.equals(artUri)) {
            if (newTrack && uriArt != null) setArt(uriArt);
            return;
        }
        artUri = uri;
        uriArt = null;
        Covers.load(this, uri, loaded -> {
            if (!uri.equals(artUri)) return;
            if (loaded == null) {
                Log.w(TAG, "cover URI not readable, using " + pkg + "'s bitmaps: " + uri);
                unreadableArtUris.add(pkg);
                artUri = null;
                refresh();
                return;
            }
            uriArt = loaded;
            artSource = null;
            setArt(loaded);
        });
    }

    private String label(String pkg) {
        String l = labels.get(pkg);
        if (l != null) return l;
        PackageManager pm = getContext().getPackageManager();
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            l = pm.getApplicationLabel(ai).toString();
        } catch (PackageManager.NameNotFoundException e) {
            l = pkg;
        }
        labels.put(pkg, l);
        return l;
    }
}
