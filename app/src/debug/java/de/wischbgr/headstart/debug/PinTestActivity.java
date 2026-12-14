package de.wischbgr.headstart.debug;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;

/**
 * Debug only: sends pin requests the way other apps do, to test the launcher's handling.
 * {@code adb shell am start -n de.wischbgr.headstart/.debug.PinTestActivity --es what shortcut|widget}
 */
public class PinTestActivity extends Activity {

    private static final String TAG = "PinTest";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String what = getIntent().getStringExtra("what");
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        AppWidgetManager wm = AppWidgetManager.getInstance(this);
        Log.i(TAG, "shortcut pinning supported: " + sm.isRequestPinShortcutSupported()
                + ", widget pinning supported: " + wm.isRequestPinAppWidgetSupported());
        if ("widget".equals(what)) {
            boolean ok = wm.requestPinAppWidget(new ComponentName(this, StressWidget.class), null, null);
            Log.i(TAG, "requestPinAppWidget: " + ok);
        } else if ("shortcut".equals(what)) {
            ShortcutInfo si = new ShortcutInfo.Builder(this, "pin-test")
                    .setShortLabel("Pin test")
                    .setIcon(Icon.createWithResource(this, android.R.drawable.ic_menu_compass))
                    .setIntent(new Intent(Settings.ACTION_SETTINGS))
                    .build();
            boolean ok = sm.requestPinShortcut(si, null);
            Log.i(TAG, "requestPinShortcut: " + ok);
        }
        finish();
    }
}
