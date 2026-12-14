package de.wischbgr.headstart.debug;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Handler;
import android.os.HandlerThread;
import android.widget.RemoteViews;

import de.wischbgr.headstart.R;

/**
 * Debug only: a deliberately expensive widget. Every 50 ms it sends a full update with a
 * 241-view layout (alternating between two identical layouts, so the host must re-inflate each
 * time) and a new 300x300 bitmap. Runs in the ":stress" process.
 */
public class StressWidget extends AppWidgetProvider {

    private static final long INTERVAL_MS = 50;
    private static HandlerThread thread;
    private static int tick;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        start(context.getApplicationContext());
    }

    @Override
    public void onDisabled(Context context) {
        if (thread != null) {
            thread.quit();
            thread = null;
        }
    }

    private static synchronized void start(Context app) {
        if (thread != null) return;
        thread = new HandlerThread("stress-widget");
        thread.start();
        Handler h = new Handler(thread.getLooper());
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        ComponentName cn = new ComponentName(app, StressWidget.class);
        Bitmap bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        h.post(new Runnable() {
            @Override
            public void run() {
                int[] ids = manager.getAppWidgetIds(cn);
                if (ids.length == 0) {
                    onDisabledStatic();
                    return;
                }
                tick++;
                canvas.drawColor(Color.HSVToColor(new float[]{(tick * 7) % 360, 0.8f, 0.8f}));
                RemoteViews v = new RemoteViews(app.getPackageName(),
                        tick % 2 == 0 ? R.layout.debug_stress_a : R.layout.debug_stress_b);
                v.setTextViewText(R.id.stress_counter, "update " + tick);
                v.setImageViewBitmap(R.id.stress_image, bitmap);
                manager.updateAppWidget(ids, v);
                h.postDelayed(this, INTERVAL_MS);
            }
        });
    }

    private static synchronized void onDisabledStatic() {
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }
}
