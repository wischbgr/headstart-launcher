package de.wischbgr.headstart.ziqi;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

/** Only says what this APK is; Headstart finds the plugin through this activity's intent filter. */
public class InfoActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView t = new TextView(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        t.setPadding(pad, pad, pad, pad);
        t.setTextSize(18);
        t.setText(R.string.plugin_info);
        setContentView(t);
    }
}
