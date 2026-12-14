package de.wischbgr.headstart.ziqi;

import android.content.Context;

import de.wischbgr.headstart.ziqi.R;

/** Bluetooth phone: connected device and call state. Tap opens the phone app. */
public class BtPhoneWidgetView extends CarServiceCard {

    private int hfp;
    private String device;

    public BtPhoneWidgetView(Context context) {
        super(context, R.drawable.ic_car_phone, 0xFF42A5F5,
                CarKeys.BT_HFP_STATE, CarLink.TYPE_INT,
                CarKeys.BT_REMOTE_NAME, CarLink.TYPE_STRING);
        setOpenTarget("android.car.app.bt", "android.car.app.bt.BtMain");
        setCaption(context.getString(R.string.builtin_bt_phone));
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
    }
}
