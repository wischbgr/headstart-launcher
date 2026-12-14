package de.wischbgr.headstart.widget.car;

import android.content.Context;
import android.os.Bundle;

import de.wischbgr.headstart.car.CarKeys;
import de.wischbgr.headstart.car.CarLink;

/** A card fed by the car service: listens to its keys while it is attached to the window. */
abstract class CarServiceCard extends CarCardView implements CarLink.Listener {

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

    static int asInt(Object v, int def) {
        return v instanceof Integer ? (Integer) v : def;
    }
}
