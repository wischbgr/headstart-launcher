package de.wischbgr.headstart.embed;

import android.content.ComponentName;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.util.Log;
import android.view.SurfaceControl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Shared state of the App window cards (main thread): one hidden screen per placed card (owned
 * by the root helper, see Helper), kept while the card's view is recreated, and the tasks on all
 * screens, refreshed whenever Android logs a task change (a root logcat stream, so nothing polls).
 */
public final class AppWindows {

    private static final String TAG = "AppWindow";
    /** Task events that can change which app is where. */
    private static final String EVENTS = "wm_task_moved wm_task_removed wm_task_created wm_stack_removed"
            + " am_create_activity am_destroy_activity am_focused_stack";
    private static final Pattern SAFE_COMPONENT = Pattern.compile("[A-Za-z0-9_.$]+/[A-Za-z0-9_.$]+");

    public interface Listener {
        /** The root state, the helper or the task list changed. */
        void onTasksChanged();
    }

    /** One card's hidden screen. */
    static final class Slot {
        final long itemId;
        String component;
        /** The hidden screen (made by the helper), or -1. */
        int displayId = -1;
        int width, height, densityDpi;
        /** Holds the screen's content under the card's surface; kept across views. */
        SurfaceControl container;
        /** The app was started once on this screen; after it closes, the card waits for a tap. */
        boolean started;

        Slot(long itemId) {
            this.itemId = itemId;
        }

        int displayId() {
            return displayId;
        }

        void release() {
            IEmbedHelper h = HelperClient.get();
            if (displayId >= 0 && h != null) {
                try {
                    h.releaseDisplay(displayId); // the app's activities on it end with it
                } catch (RemoteException e) {
                    // helper gone: so is the screen
                }
            }
            displayId = -1;
            if (container != null) container.release();
            container = null;
            started = false;
        }
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService rootThread = Executors.newSingleThreadExecutor();
    private static final RootShell shell = new RootShell();
    private static final Map<Long, Slot> slots = new HashMap<>();
    private static final Set<Listener> listeners = new LinkedHashSet<>();

    private static TaskList tasks = TaskList.EMPTY;
    /** null until the first answer of su. */
    private static Boolean hasRoot;
    private static Thread watcher;
    private static Process watcherProcess;
    private static boolean refreshQueued;

    static {
        HelperClient.setOnChange(AppWindows::onHelperChanged);
    }

    /** The helper connected or went away (its screens and the apps on them went with it). */
    private static void onHelperChanged() {
        if (HelperClient.get() == null) {
            for (Slot s : slots.values()) {
                s.displayId = -1;
                s.started = false;
            }
        }
        for (Listener l : new ArrayList<>(listeners)) l.onTasksChanged();
    }

    public static boolean isSupported() {
        return Hidden.supported();
    }

    static Slot slot(long itemId) {
        Slot s = slots.get(itemId);
        if (s == null) slots.put(itemId, s = new Slot(itemId));
        return s;
    }

    /** Releases the screens of cards that are no longer on the dashboard. */
    public static void retainOnly(Set<Long> itemIds) {
        Iterator<Map.Entry<Long, Slot>> it = slots.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Slot> e = it.next();
            if (itemIds.contains(e.getKey())) continue;
            e.getValue().release();
            it.remove();
        }
    }

    static Boolean hasRoot() {
        return hasRoot;
    }

    static TaskList tasks() {
        return tasks;
    }

    // ------------------------------------------------------------------ watching

    static void addListener(Listener l) {
        listeners.add(l);
        main.removeCallbacks(stopIfIdle);
        startWatching();
        refresh();
    }

    static void removeListener(Listener l) {
        listeners.remove(l);
        if (listeners.isEmpty()) main.postDelayed(stopIfIdle, 10_000);
    }

    private static final Runnable stopIfIdle = () -> {
        if (listeners.isEmpty()) stopWatching();
    };

    /** Lists the tasks again soon (several events in a row lead to one listing). */
    static void refresh() {
        if (refreshQueued) return;
        refreshQueued = true;
        main.postDelayed(() -> rootThread.execute(() -> {
            main.post(() -> refreshQueued = false);
            RootShell.Result r = shell.run("cmd activity stack list");
            TaskList list = r.output != null ? TaskList.parse(r.output) : TaskList.EMPTY;
            main.post(() -> {
                hasRoot = r.output != null;
                tasks = list;
                for (Listener l : new ArrayList<>(listeners)) l.onTasksChanged();
            });
        }), 150);
    }

    private static void startWatching() {
        if (watcher != null) return;
        watcher = new Thread(AppWindows::watch, "AppWindowWatcher");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void stopWatching() {
        Thread t = watcher;
        watcher = null;
        if (t != null) t.interrupt();
        synchronized (AppWindows.class) {
            if (watcherProcess != null) watcherProcess.destroy();
            watcherProcess = null;
        }
        rootThread.execute(shell::close);
    }

    /** Reads task events from the event log until stopped; restarts it if it ends. */
    private static void watch() {
        Thread self = Thread.currentThread();
        while (watcher == self) {
            Process p;
            try {
                // exec: su's shell becomes logcat, so destroy() ends it (no root process left behind).
                p = new ProcessBuilder("su", "-c", "exec logcat -b events -T 1 -s " + EVENTS)
                        .redirectErrorStream(true).start();
            } catch (IOException e) {
                return; // no su: the cards say so (refresh finds no root)
            }
            synchronized (AppWindows.class) {
                watcherProcess = p;
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(),
                    StandardCharsets.UTF_8))) {
                while (r.readLine() != null) main.post(AppWindows::refresh);
            } catch (IOException e) {
                // stopped
            }
            p.destroy();
            if (watcher != self) return;
            try {
                Thread.sleep(15_000); // su denied or logcat died: try again later
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    // ------------------------------------------------------------------ actions

    /** Starts the app on the screen (or moves its task there if it runs elsewhere). */
    static void bringIn(Slot slot, String component) {
        int displayId = slot.displayId();
        ComponentName cn = ComponentName.unflattenFromString(component);
        if (displayId < 0 || cn == null || !SAFE_COMPONENT.matcher(component).matches()) return;
        slot.started = true;
        TaskList.Task t = tasks.elsewhere(displayId, cn.getPackageName());
        String cmd = t != null
                ? "cmd activity display move-stack " + t.stackId + " " + displayId
                : "cmd activity start-activity --user current --display " + displayId
                + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n "
                + component;
        rootThread.execute(() -> {
            RootShell.Result r = shell.run(cmd);
            if (!r.ok() || (r.output != null && r.output.contains("Error"))) {
                Log.w(TAG, cmd + " → " + r.exit + ": " + r.output);
            }
            main.post(AppWindows::refresh);
        });
    }

    /**
     * Opens an app full screen. If it sits in a card, its task is moved to the main screen first:
     * starting it normally would only bring it to the front inside the card.
     */
    public static void openFullScreen(String pkg, Runnable launch) {
        TaskList.Task embedded = null;
        for (Slot s : slots.values()) {
            if (s.displayId < 0) continue;
            TaskList.Task t = tasks.on(s.displayId(), pkg);
            if (t != null) embedded = t;
        }
        if (embedded == null) {
            launch.run();
            return;
        }
        String cmd = "cmd activity display move-stack " + embedded.stackId + " 0";
        rootThread.execute(() -> {
            shell.run(cmd);
            main.post(() -> {
                launch.run();
                refresh();
            });
        });
    }

    private AppWindows() {
    }
}
