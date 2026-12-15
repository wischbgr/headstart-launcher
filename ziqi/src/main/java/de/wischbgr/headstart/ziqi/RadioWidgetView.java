package de.wischbgr.headstart.ziqi;

import android.content.Context;
import android.os.Bundle;
import android.widget.ImageButton;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.ziqi.R;

/** Radio: frequency, band, tuner position (setting: shown or not); band / prev / on-off / next. */
public class RadioWidgetView extends CarServiceCard implements ConfigurableWidget {

    static final String K_TUNER = "tuner";

    private int band, bandIndex, freq;
    private int freqMin, freqMax;
    private int prevNextFunc;
    private final ImageButton power;

    public RadioWidgetView(Context context) {
        super(context, R.drawable.ic_car_radio, 0xFFFF8A65,
                CarKeys.RADIO_MAIN_FREQ, CarLink.TYPE_INT,
                CarKeys.RADIO_FREQ_RANGE, CarLink.TYPE_BUNDLE,
                CarKeys.RADIO_PREV_NEXT_FUNC, CarLink.TYPE_INT);
        setOpenTarget("android.car.app.radio", "android.car.app.radio.RadioMain");
        addButton(R.drawable.ic_car_prev, R.string.car_prev, false, () -> tune(false));
        power = addButton(R.drawable.ic_car_play, R.string.car_play_pause, true, this::togglePower);
        addButton(R.drawable.ic_car_next, R.string.car_next, false, () -> tune(true));
        setCaption(context.getString(R.string.builtin_radio));
        setTitle("–");
        setHeroArt(true); // same positions as the other Audio cards on tall cards (no cover here)
    }

    @Override
    public List<WidgetSetting> settings() {
        return Collections.singletonList(radioSetting(getContext()));
    }

    static WidgetSetting radioSetting(Context c) {
        return WidgetSetting.onOff(K_TUNER, c.getText(R.string.set_tuner), true);
    }

    @Override
    public void applySettings(WidgetSettings values) {
        setProgressShown(values.isOn(K_TUNER));
    }

    private boolean active() {
        return currentSource == CarKeys.APP_RADIO;
    }

    private void togglePower() {
        if (active()) exitApp(CarKeys.APP_RADIO);
        else enterApp(CarKeys.APP_RADIO);
    }

    /** Like the stock card: the factory setting decides between step, seek and presets. */
    private void tune(boolean up) {
        if (!active()) {
            enterApp(CarKeys.APP_RADIO);
            return;
        }
        int func = prevNextFunc == 0 ? 3 : prevNextFunc;
        String req = func == 1 ? (up ? CarKeys.RADIO_STEP_NEXT : CarKeys.RADIO_STEP_PREV)
                : func == 2 ? (up ? CarKeys.RADIO_SEEK_NEXT : CarKeys.RADIO_SEEK_PREV)
                : (up ? CarKeys.RADIO_CHANNEL_NEXT : CarKeys.RADIO_CHANNEL_PREV);
        CarLink.get().requestSync(req, null);
    }

    @Override
    protected void onData(String key, Object value) {
        if (CarKeys.RADIO_MAIN_FREQ.equals(key)) {
            int v = asInt(value, 0);
            band = (v >>> 24) & 0xFF;
            bandIndex = (v >>> 16) & 0xFF;
            freq = v & 0xFFFF;
        } else if (CarKeys.RADIO_FREQ_RANGE.equals(key) && value instanceof Bundle) {
            Bundle b = (Bundle) value;
            freqMin = b.getInt("freqMin");
            freqMax = b.getInt("freqMax");
        } else if (CarKeys.RADIO_PREV_NEXT_FUNC.equals(key)) {
            prevNextFunc = asInt(value, 0);
        }
    }

    @Override
    protected void refresh() {
        boolean fm = band == CarKeys.BAND_FM || band == CarKeys.BAND_OIRT;
        String bandName = band == CarKeys.BAND_AM ? "AM" : band == CarKeys.BAND_OIRT ? "OIRT" : "FM";
        setCaption(getContext().getString(R.string.builtin_radio) + " · " + bandName + (bandIndex + 1));
        if (freq > 0) {
            setTitle(fm ? String.format(Locale.ROOT, "%d.%02d MHz", freq / 100, freq % 100)
                    : String.format(Locale.ROOT, "%d kHz", freq));
        }
        setSubtitle(getContext().getString(active() ? R.string.car_radio_on : R.string.car_radio_off));
        setProgress(freqMax > freqMin && freq >= freqMin ? (freq - freqMin) / (float) (freqMax - freqMin) : -1);
        setButtonIcon(power, active() ? R.drawable.ic_car_stop : R.drawable.ic_car_play);
    }

    @Override
    protected void onUnavailable() {
        setTitle(getContext().getString(R.string.car_unavailable));
    }
}
