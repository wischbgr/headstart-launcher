package de.wischbgr.headstart.ziqi;

/** Keys, requests and ids of the ZiQi car service (as used by the stock launcher). */
public final class CarKeys {

    // Sources (state.app.cur_source) and app ids for enter/exit.
    public static final String CUR_SOURCE = "state.app.cur_source";
    public static final int APP_RADIO = 65536;
    public static final int APP_BT_MUSIC = 65537;
    public static final int APP_MUSIC = 65555;
    public static final String REQ_ENTER_APP = "request.app.enter_app";
    public static final String REQ_EXIT_APP = "request.app.exit_app";

    // Radio
    /** int: band << 24 | bandIndex << 16 | freq (FM in 10 kHz, AM in kHz). */
    public static final String RADIO_MAIN_FREQ = "data.radio.composite_main_freq";
    /** Bundle: band, step, freqMin, freqMax. */
    public static final String RADIO_FREQ_RANGE = "state.radio.curr_freq_range";
    /** Factory setting for the prev/next buttons: 0 = default (3), 1 = step, 2 = seek, 3 = preset. */
    public static final String RADIO_PREV_NEXT_FUNC = "data.factory.radio_ui_prev_next_func";
    public static final String RADIO_STEP_PREV = "request.radio.step_prev";
    public static final String RADIO_STEP_NEXT = "request.radio.step_next";
    public static final String RADIO_SEEK_PREV = "request.radio.seek_prev";
    public static final String RADIO_SEEK_NEXT = "request.radio.seek_next";
    public static final String RADIO_CHANNEL_PREV = "request.radio.channel_prev";
    public static final String RADIO_CHANNEL_NEXT = "request.radio.channel_next";
    public static final String RADIO_SWITCH_BAND = "request.radio.switch_band";
    public static final int BAND_FM = 0;
    public static final int BAND_OIRT = 1;
    public static final int BAND_AM = 2;

    // Bluetooth
    /** int: Init, Idle, Connecting, Connected, CallOut, CallIn, Talking. */
    public static final String BT_HFP_STATE = "state.bt.hfp_state";
    public static final String BT_REMOTE_NAME = "state.bt.remote_name";
    /** String[]: title, artist, ... */
    public static final String BT_AVRCP_INFO = "state.bt.avrcp_info";
    /** Path of the cover image the BT service saved from the phone (AVRCP cover art), or null. */
    public static final String BT_ALBUM_ART = "state.bt.album_art";
    /** int: Idle, Playing, Pause, Stop. */
    public static final String BT_A2DP_STATE = "state.bt.a2dp_state";
    public static final String BT_A2DP_PREV = "request.bt.a2dp_prev";
    public static final String BT_A2DP_PLAY_PAUSE = "request.bt.a2dp_play_pause";
    public static final String BT_A2DP_NEXT = "request.bt.a2dp_next";
    public static final int HFP_CONNECTING = 2;
    public static final int HFP_CONNECTED = 3;
    public static final int HFP_CALL_OUT = 4;
    public static final int HFP_CALL_IN = 5;
    public static final int HFP_TALKING = 6;
    public static final int A2DP_PLAYING = 1;

    // Local music player (android.car.app.media)
    /** Bundle: file, title, artist, album. */
    public static final String MEDIA_ID3 = "media.id3";
    /** Bundle: curr, total (track number). */
    public static final String MEDIA_INDEX = "media.index";
    /** Bundle: curr, total (time). */
    public static final String MEDIA_TIME = "media.time";
    /** int: 1 = playing. */
    public static final String MEDIA_IS_PLAYING = "media.is_playing";
    /** Broadcast to the player with extra "cmd": prev, play_pause, next. */
    public static final String ACTION_MEDIA_CMD = "android.car.action.MEDIA_CMD";
    public static final String MEDIA_COVER_URI = "content://android.car.app.media.imageprovider/";

    // TPMS: broadcast with the JSON of the vendor's ZQTpmsDefine in extra "ZQTpmsDefine".
    public static final String ACTION_TPMS = "android.car.action.broadcast_zq_tpms";
    public static final String EXTRA_TPMS = "ZQTpmsDefine";

    private CarKeys() {
    }
}
