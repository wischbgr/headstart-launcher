package de.wischbgr.headstart.ziqi;

import android.content.Context;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

import de.wischbgr.headstart.plugin.WidgetCardView;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;


/** A card fed by the car service: listens to its keys while it is attached to the window. */
abstract class CarServiceCard extends WidgetCardView implements CarLink.Listener {

    private final Object[] keys;
    protected int currentSource;

    CarServiceCard(Context context, int iconRes, int tint, Object... keyTypePairs) {
        super(context, iconRes, tint);
        Object[] all = new Object[keyTypePairs.length + 2];
        System.arraycopy(keyTypePairs, 0, all, 0, keyTypePairs.length);
        all[all.length - 2] = CarKeys.CUR_SOURCE;
        all[all.length - 1] = CarLink.TYPE_INT;
        keys = all;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        CarLink link = CarLink.get();
        if (!link.isAvailable()) {
            onUnavailable();
            return;
        }
        link.addListener(this, keys);
    }

    @Override
    protected void onDetachedFromWindow() {
        CarLink.get().removeListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public final void onCarData(String key, Object value) {
        if (CarKeys.CUR_SOURCE.equals(key)) {
            currentSource = value instanceof Integer ? (Integer) value : 0;
        }
        onData(key, value);
        refresh();
    }

    /** One key changed (the source change is also passed on). */
    protected abstract void onData(String key, Object value);

    /** Rebuild the texts and buttons from the current state. */
    protected abstract void refresh();

    protected abstract void onUnavailable();

    /** Makes the app the audio source (the vendor's "enter app"; may bring its screen up). */
    protected static void enterApp(int appId) {
        Bundle b = new Bundle();
        b.putInt("app_id", appId);
        b.putString("reason", "Headstart");
        CarLink.get().requestSync(CarKeys.REQ_ENTER_APP, b);
    }

    protected static void exitApp(int appId) {
        Bundle b = new Bundle();
        b.putInt("app_id", appId);
        b.putString("reason", "Headstart");
        CarLink.get().requestSync(CarKeys.REQ_EXIT_APP, b);
    }

    // ------------------------------------------------------------------ settings of the media cards

    static final String K_ANIM = "track_anim", K_COVER = "cover", K_PROGRESS = "progress";
    /** Index = HostStyle.TRACK_* value. Saved: keep them. */
    static final String[] ANIM_VALUES = {"flip", "turn", "tumble", "zoom", "slide", "door", "none"};

    /** Animation, cover and progress bar: the settings of Music, Bluetooth music and Media apps. */
    static List<WidgetSetting> mediaSettings(Context c) {
        List<WidgetSetting> list = new ArrayList<>();
        list.add(WidgetSetting.choice(K_ANIM, c.getText(R.string.set_animation), ANIM_VALUES,
                c.getResources().getTextArray(R.array.set_animations), ANIM_VALUES[0]));
        list.add(WidgetSetting.onOff(K_COVER, c.getText(R.string.set_cover), true));
        list.add(WidgetSetting.onOff(K_PROGRESS, c.getText(R.string.set_progress), true));
        return list;
    }

    protected void applyMediaSettings(WidgetSettings values) {
        String anim = values.choice(K_ANIM);
        for (int i = 0; i < ANIM_VALUES.length; i++) if (ANIM_VALUES[i].equals(anim)) setTrackAnimation(i);
        setCoverShown(values.isOn(K_COVER));
        setProgressShown(values.isOn(K_PROGRESS));
    }

    static int asInt(Object v, int def) {
        return v instanceof Integer ? (Integer) v : def;
    }
}
