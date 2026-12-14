package de.wischbgr.headstart;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.os.Bundle;

/**
 * Receives "add to home screen" requests (CONFIRM_PIN_SHORTCUT / CONFIRM_PIN_APPWIDGET) and hands
 * them to the running {@link LauncherActivity}, then closes. Invisible.
 *
 * <p>Android starts the confirm activity with NEW_TASK | CLEAR_TASK. Pointed at the launcher
 * itself, that destroys and recreates the whole home screen (all widgets inflated again) for every
 * request. This trampoline lives in its own task instead (like Launcher3's AddItemActivity).
 */
public final class PinRequestActivity extends Activity {

    /** Action of the forwarded intent; the request travels in {@link LauncherApps#EXTRA_PIN_ITEM_REQUEST}. */
    public static final String ACTION_PIN_REQUEST = "de.wischbgr.headstart.action.PIN_REQUEST";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LauncherApps.PinItemRequest req = getSystemService(LauncherApps.class).getPinItemRequest(getIntent());
        if (req != null && req.isValid()) {
            startActivity(new Intent(this, LauncherActivity.class)
                    .setAction(ACTION_PIN_REQUEST)
                    .putExtra(LauncherApps.EXTRA_PIN_ITEM_REQUEST, req)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
