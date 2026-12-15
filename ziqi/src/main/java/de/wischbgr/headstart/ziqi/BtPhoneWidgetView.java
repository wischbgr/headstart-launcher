package de.wischbgr.headstart.ziqi;

import android.content.Context;

import java.util.Collections;
import java.util.List;

import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.ziqi.R;

/**
 * Bluetooth phone: connected device and call state. Tap opens the phone app. Setting: without a
 * phone, the full text or just the header ("Bluetooth phone · No phone").
 */
public class BtPhoneWidgetView extends CarServiceCard implements ConfigurableWidget {

    private static final String K_NO_PHONE = "no_phone";
    private static final String FULL = "full", SHORT = "short";

    private int hfp;
    private String device;
    private boolean shortWhenNone;

    public BtPhoneWidgetView(Context context) {
        super(context, R.drawable.ic_car_phone, 0xFF42A5F5,
                CarKeys.BT_HFP_STATE, CarLink.TYPE_INT,
                CarKeys.BT_REMOTE_NAME, CarLink.TYPE_STRING);
        setOpenTarget("android.car.app.bt", "android.car.app.bt.BtMain");
        setCaption(context.getString(R.string.builtin_bt_phone));
    }

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Collections.singletonList(WidgetSetting.choice(K_NO_PHONE, c.getText(R.string.set_bt_short),
                new String[]{FULL, SHORT},
                new CharSequence[]{c.getText(R.string.set_bt_short_full), c.getText(R.string.set_bt_short_short)},
                FULL));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        shortWhenNone = SHORT.equals(values.choice(K_NO_PHONE));
        if (CarLink.get().isAvailable()) refresh();
    }

    @Override
    protected void onData(String key, Object value) {
        if (CarKeys.BT_HFP_STATE.equals(key)) hfp = asInt(value, 0);
        else if (CarKeys.BT_REMOTE_NAME.equals(key)) device = value instanceof String ? (String) value : null;
    }

    @Override
    protected void refresh() {
        Context c = getContext();
        boolean connected = hfp >= CarKeys.HFP_CONNECTED;
        if (!connected && hfp != CarKeys.HFP_CONNECTING && shortWhenNone) {
            // Just the header, "Bluetooth phone · No phone" (an empty title takes no room).
            setCaption(c.getString(R.string.builtin_bt_phone) + " · " + c.getString(R.string.bt_no_phone));
            setTitle(null);
            setSubtitle(null);
            resetHeaderColor();
            return;
        }
        setCaption(c.getString(R.string.builtin_bt_phone));
        setTitle(connected && device != null && !device.isEmpty() ? device
                : c.getString(hfp == CarKeys.HFP_CONNECTING ? R.string.car_bt_connecting : R.string.car_bt_not_connected));
        int state;
        switch (hfp) {
            case CarKeys.HFP_CONNECTED:
                state = R.string.car_bt_connected;
                break;
            case CarKeys.HFP_CALL_OUT:
                state = R.string.car_bt_calling;
                break;
            case CarKeys.HFP_CALL_IN:
                state = R.string.car_bt_incoming;
                break;
            case CarKeys.HFP_TALKING:
                state = R.string.car_bt_in_call;
                break;
            default:
                state = 0;
                break;
        }
        setSubtitle(state != 0 ? c.getString(state) : null);
        // Bluetooth blue; green while a call is going on.
        boolean call = hfp == CarKeys.HFP_CALL_OUT || hfp == CarKeys.HFP_CALL_IN || hfp == CarKeys.HFP_TALKING;
        if (call) setHeaderColor(0xFF66BB6A, true);
        else resetHeaderColor();
    }

    @Override
    protected void onUnavailable() {
        setTitle(getContext().getString(R.string.car_unavailable));
        setSubtitle(null);
    }
}
