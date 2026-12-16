package de.wischbgr.headstart.widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.provider.Settings;
import android.telephony.CellSignalStrength;
import android.telephony.CellSignalStrengthCdma;
import android.telephony.CellSignalStrengthGsm;
import android.telephony.CellSignalStrengthLte;
import android.telephony.CellSignalStrengthNr;
import android.telephony.CellSignalStrengthTdscdma;
import android.telephony.CellSignalStrengthWcdma;
import android.telephony.PhoneStateListener;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.animation.DecelerateInterpolator;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import de.wischbgr.headstart.R;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;

/**
 * Mobile reception of the unit's own modem: signal bars, network generation (5G/4G/3G/2G),
 * operator and signal power (LTE: RSRP). Bars and dBm glide to new values. The generation is
 * dimmed while there is no mobile data connection (e.g. data off, or Wi-Fi in use).
 * Says "No SIM", "SIM locked", "Airplane mode" or "No service" instead. Needs no permission.
 * Tap opens the mobile network settings.
 */
public class MobileWidgetView extends PanelWidgetView implements ConfigurableWidget {

    private static final String K_VALUE = "value", K_OPERATOR = "operator";
    private static final String VALUE_DBM = "dbm", VALUE_PCT = "pct", VALUE_OFF = "off";

    private static final String TAG = "MobileWidget";
    private static final int UNAVAILABLE = Integer.MAX_VALUE;
    private static final int BARS = 4;
    private static final long BARS_MS = 500, DBM_MS = 900;
    private static final String SIM_STATE_CHANGED = "android.intent.action.SIM_STATE_CHANGED";

    private final TelephonyManager tm;
    private final SmoothValue level = new SmoothValue(false).interpolator(new DecelerateInterpolator());
    private final SmoothValue dbm = new SmoothValue(false).interpolator(new DecelerateInterpolator());
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bars = new RectF();
    private final RectF textArea = new RectF();
    private final RectF bar = new RectF();

    private int rawLevel;
    private int rawDbm = UNAVAILABLE;
    private String signalGen;
    private boolean inService;
    /** Why there is no signal, or null; worked out on each change, not while drawing (binder calls). */
    private String problem;
    private String operator;
    private int dataState = TelephonyManager.DATA_UNKNOWN;
    private int dataType = TelephonyManager.NETWORK_TYPE_UNKNOWN;
    private boolean listening;
    private String valueMode = VALUE_DBM;
    private boolean showOperator = true;
    /** Generation of the cell the signal power comes from: sets the dBm range for the percentage. */
    private boolean lteRange;

    private final PhoneStateListener phoneListener = new PhoneStateListener() {
        @Override
        public void onSignalStrengthsChanged(SignalStrength s) {
            rawLevel = s.getLevel();
            List<CellSignalStrength> cells = s.getCellSignalStrengths();
            rawDbm = UNAVAILABLE;
            signalGen = null;
            if (!cells.isEmpty()) {
                CellSignalStrength c = cells.get(0);
                if (c instanceof CellSignalStrengthLte) rawDbm = ((CellSignalStrengthLte) c).getRsrp();
                if (rawDbm == UNAVAILABLE) rawDbm = c.getDbm();
                signalGen = generation(c);
                lteRange = c instanceof CellSignalStrengthLte || c instanceof CellSignalStrengthNr;
            }
            update(true);
        }

        @Override
        public void onServiceStateChanged(ServiceState ss) {
            inService = ss.getState() == ServiceState.STATE_IN_SERVICE;
            update(false);
        }

        @Override
        public void onDataConnectionStateChanged(int state, int networkType) {
            dataState = state;
            dataType = networkType;
            update(false);
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            update(false);
        }
    };

    public MobileWidgetView(Context context) {
        super(context, R.drawable.ic_signal, R.string.builtin_mobile, 0xFF5C6BC0);
        tm = context.getSystemService(TelephonyManager.class);
        barPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Arrays.asList(
                WidgetSetting.choice(K_VALUE, c.getText(R.string.mobile_value),
                        new String[]{VALUE_DBM, VALUE_PCT, VALUE_OFF},
                        new CharSequence[]{"dBm", c.getText(R.string.mobile_value_pct), c.getText(R.string.set_hidden)},
                        VALUE_DBM),
                WidgetSetting.onOff(K_OPERATOR, c.getText(R.string.mobile_operator), true));
    }

    @Override
    public void applySettings(WidgetSettings values) {
        valueMode = values.choice(K_VALUE);
        showOperator = values.isOn(K_OPERATOR);
        invalidate();
    }

    /**
     * Signal power as a percentage of the usable range: LTE/5G RSRP -140..-44 dBm, other
     * networks -113..-51 dBm.
     */
    private int percent(float dBm) {
        float lo = lteRange ? -140f : -113f, hi = lteRange ? -44f : -51f;
        return Math.round(clamp((dBm - lo) / (hi - lo), 0f, 1f) * 100);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        problem = computeProblem();
        if (tm == null || listening) return;
        listening = true;
        tm.listen(phoneListener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS
                | PhoneStateListener.LISTEN_SERVICE_STATE
                | PhoneStateListener.LISTEN_DATA_CONNECTION_STATE);
        IntentFilter f = new IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        f.addAction(SIM_STATE_CHANGED);
        getContext().registerReceiver(receiver, f);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (listening) {
            listening = false;
            tm.listen(phoneListener, PhoneStateListener.LISTEN_NONE);
            try {
                getContext().unregisterReceiver(receiver);
            } catch (IllegalArgumentException ignored) {
                // not registered
            }
        }
        super.onDetachedFromWindow();
    }

    /** New state: bars and dBm glide to it (at once the first time). */
    private void update(boolean signal) {
        long now = now();
        problem = computeProblem();
        operator = tm.getNetworkOperatorName();
        boolean ok = problem == null;
        level.set(ok ? rawLevel : 0, level.hasValue() ? BARS_MS : 0, now);
        if (signal && rawDbm != UNAVAILABLE) dbm.set(rawDbm, dbm.hasValue() ? DBM_MS : 0, now);
        postInvalidateOnAnimation();
    }

    private String computeProblem() {
        Context c = getContext();
        if (Settings.Global.getInt(c.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0) {
            return c.getString(R.string.mobile_airplane);
        }
        if (tm == null) return c.getString(R.string.mobile_no_service);
        int sim = tm.getSimState();
        if (sim == TelephonyManager.SIM_STATE_ABSENT || sim == TelephonyManager.SIM_STATE_UNKNOWN
                || sim == TelephonyManager.SIM_STATE_NOT_READY) {
            return c.getString(R.string.mobile_no_sim);
        }
        if (sim != TelephonyManager.SIM_STATE_READY) return c.getString(R.string.mobile_sim_locked);
        if (!inService) return c.getString(R.string.mobile_no_service);
        return null;
    }

    @Override
    protected boolean drawBody(Canvas c, long now) {
        boolean wide = body.width() >= body.height() * 1.2f;
        if (wide) {
            float s = Math.min(body.height() * 0.85f, body.width() * 0.4f);
            bars.set(body.left, body.centerY() - s / 2f, body.left + s, body.centerY() + s / 2f);
            textArea.set(bars.right + 10 * density, body.top, body.right, body.bottom);
        } else {
            float s = Math.min(body.height() * 0.42f, body.width());
            bars.set(body.centerX() - s / 2f, body.top, body.centerX() + s / 2f, body.top + s);
            textArea.set(body.left, bars.bottom + 6 * density, body.right, body.bottom);
        }
        drawBars(c, level.value(now));

        String gen;
        String line;
        boolean dim;
        if (problem != null) {
            gen = "--";
            line = problem;
            dim = true;
        } else {
            gen = dataState == TelephonyManager.DATA_CONNECTED && generation(dataType) != null
                    ? generation(dataType) : signalGen != null ? signalGen : "--";
            String op = showOperator ? operator : null;
            String power = !dbm.hasValue() || VALUE_OFF.equals(valueMode) ? null
                    : VALUE_PCT.equals(valueMode) ? percent(dbm.value(now)) + " %"
                    : String.format(Locale.getDefault(), "%d dBm", Math.round(dbm.value(now)));
            line = op == null || op.isEmpty() ? power : power == null ? op : op + " · " + power;
            dim = dataState != TelephonyManager.DATA_CONNECTED;
        }
        if (textArea.width() > 0 && textArea.height() > 0) drawValue(c, textArea, gen, "", "4G+", line, dim);
        return level.animating(now) || dbm.animating(now);
    }

    /** Four rising bars; {@code lvl} 0..4 fills them from the left, fractions fill a bar partly. */
    private void drawBars(Canvas c, float lvl) {
        float gap = bars.width() / (BARS * 3.2f);
        float bw = (bars.width() - gap * (BARS - 1)) / BARS;
        float r = bw * 0.22f;
        for (int i = 0; i < BARS; i++) {
            float left = bars.left + i * (bw + gap);
            float top = bars.bottom - bars.height() * (i + 1) / BARS;
            bar.set(left, top, left + bw, bars.bottom);
            barPaint.setColor(fg3);
            c.drawRoundRect(bar, r, r, barPaint);
            float f = DriveWidgetView.clamp(lvl - i, 0f, 1f);
            if (f > 0.01f) {
                bar.top = bars.bottom - (bars.bottom - top) * f;
                barPaint.setColor(fg);
                c.drawRoundRect(bar, r, r, barPaint);
            }
        }
    }

    @Override
    protected void onTap() {
        Context c = getContext();
        for (String action : new String[]{Settings.ACTION_DATA_ROAMING_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS}) {
            try {
                c.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "open " + action + " failed", e);
            }
        }
    }

    private static String generation(CellSignalStrength c) {
        if (c instanceof CellSignalStrengthNr) return "5G";
        if (c instanceof CellSignalStrengthLte) return "4G";
        if (c instanceof CellSignalStrengthWcdma || c instanceof CellSignalStrengthTdscdma) return "3G";
        if (c instanceof CellSignalStrengthGsm || c instanceof CellSignalStrengthCdma) return "2G";
        return null;
    }

    private static String generation(int networkType) {
        switch (networkType) {
            case TelephonyManager.NETWORK_TYPE_NR:
                return "5G";
            case 19: // NETWORK_TYPE_LTE_CA (hidden): carrier aggregation
                return "4G+";
            case TelephonyManager.NETWORK_TYPE_LTE:
                return "4G";
            case TelephonyManager.NETWORK_TYPE_UMTS:
            case TelephonyManager.NETWORK_TYPE_HSDPA:
            case TelephonyManager.NETWORK_TYPE_HSUPA:
            case TelephonyManager.NETWORK_TYPE_HSPA:
            case TelephonyManager.NETWORK_TYPE_HSPAP:
            case TelephonyManager.NETWORK_TYPE_EVDO_0:
            case TelephonyManager.NETWORK_TYPE_EVDO_A:
            case TelephonyManager.NETWORK_TYPE_EVDO_B:
            case TelephonyManager.NETWORK_TYPE_EHRPD:
            case TelephonyManager.NETWORK_TYPE_TD_SCDMA:
                return "3G";
            case TelephonyManager.NETWORK_TYPE_GPRS:
            case TelephonyManager.NETWORK_TYPE_EDGE:
            case TelephonyManager.NETWORK_TYPE_CDMA:
            case TelephonyManager.NETWORK_TYPE_1xRTT:
            case TelephonyManager.NETWORK_TYPE_IDEN:
            case TelephonyManager.NETWORK_TYPE_GSM:
                return "2G";
            default:
                return null;
        }
    }
}
