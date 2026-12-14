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
 * AppWidgetHost that hands out {@link SafeWidgetView}s: widget layouts are inflated on background
 * threads, updates are rate limited, and a widget that throws can't take the launcher down.
 */
public final class SafeWidgetHost extends AppWidgetHost {

    /** Shared by all widget views; two threads, so one slow widget doesn't hold up the others. */
    private static final ExecutorService INFLATER = Executors.newFixedThreadPool(2, new java.util.concurrent.ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            return new Thread(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                r.run();
            }, "widget-inflater-" + n.incrementAndGet());
        }
    });

    public SafeWidgetHost(Context context, int hostId) {
        super(context, hostId);
    }

    @Override
    protected AppWidgetHostView onCreateView(Context context, int appWidgetId, AppWidgetProviderInfo appWidget) {
        SafeWidgetView v = new SafeWidgetView(context);
        // Must be set before the host applies the first RemoteViews (right after onCreateView).
        v.setExecutor(INFLATER);
        return v;
    }
}
