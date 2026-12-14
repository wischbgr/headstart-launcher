package de.wischbgr.headstart.widget;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.LayoutInflater;

/**
 * Context for AppWidgetHostViews. RemoteViews inflate the widget layout with the host view's
 * LayoutInflater. The activity's inflater carries AppCompat's factory, which turns ImageView,
 * TextView etc. into AppCompat* subclasses; RemoteViews then refuses calls like setImageBitmap
 * on them ("can't use method with RemoteViews") and the widget shows "Couldn't add widget".
 * This wrapper hands out a plain platform inflater instead. Everything else (starting activities
 * from widget clicks, theme, resources) still goes to the activity.
 */
public final class WidgetContext extends ContextWrapper {

    private LayoutInflater inflater;

    public WidgetContext(Activity activity) {
        super(activity);
    }

    @Override
    public Object getSystemService(String name) {
        // Also called from the background widget inflater threads.
        if (LAYOUT_INFLATER_SERVICE.equals(name)) {
            synchronized (this) {
                if (inflater == null) {
                    // The application context's inflater has no factory; clone it for this context.
                    Context app = getApplicationContext();
                    inflater = LayoutInflater.from(app).cloneInContext(this);
                }
                return inflater;
            }
        }
        return super.getSystemService(name);
    }
}
