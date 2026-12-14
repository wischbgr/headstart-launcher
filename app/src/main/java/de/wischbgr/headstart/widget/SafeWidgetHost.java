package de.wischbgr.headstart.widget;

import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.os.Process;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AppWidgetHost that hands out {@link SafeWidgetView}s: widget content is inflated and measured on
 * background threads, updates are rate limited, and a widget that throws can't take the launcher down.
 */
public final class SafeWidgetHost extends AppWidgetHost {

    /** Inflates and measures widget content; two threads, so one slow widget doesn't hold up the others. */
    private static final ExecutorService INFLATER = Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            return new Thread(() -> {
                // Normal priority: below the UI and render threads (-10), but not in the background
                // cpu group, which leaves widgets seconds late on the head unit.
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT);
                r.run();
            }, "widget-inflater-" + n.incrementAndGet());
        }
    });

    public SafeWidgetHost(Context context, int hostId) {
        super(context, hostId);
    }

    @Override
    protected AppWidgetHostView onCreateView(Context context, int appWidgetId, AppWidgetProviderInfo appWidget) {
        return new SafeWidgetView(context, INFLATER);
    }
}
