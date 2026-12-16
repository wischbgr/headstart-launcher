package de.wischbgr.headstart.embed;

import android.content.Context;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Starts the App window root helper ({@code su 1000}, see Helper) and holds its binder (main
 * thread). The helper lives as long as its stdin, which only this process holds open.
 */
final class HelperClient {

    private static final String TAG = "AppWindow";
    /** Don't start it again sooner than this after a failed start. */
    private static final long RETRY_MS = 20_000;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static IEmbedHelper helper;
    private static java.lang.Process process;
    private static boolean starting;
    private static long lastFailure = -RETRY_MS;
    private static boolean failed;
    private static Runnable onChange;

    /** Called (main thread) when the helper connects or goes away. */
    static void setOnChange(Runnable r) {
        onChange = r;
    }

    static IEmbedHelper get() {
        return helper;
    }

    /** The last start failed (no root, su denied, or the helper broke). */
    static boolean failed() {
        return failed && helper == null && !starting;
    }

    /** Starts the helper unless it runs, is starting, or failed a moment ago. */
    static void ensure(Context context) {
        if (helper != null || starting) return;
        if (SystemClock.elapsedRealtime() - lastFailure < RETRY_MS) return;
        starting = true;
        String apk = context.getApplicationInfo().sourceDir;
        String authority = context.getPackageName() + ".embed";
        String cmd = "CLASSPATH=" + apk + " exec app_process /system/bin " + Helper.class.getName()
                + " " + Process.myUid() + " " + authority;
        new Thread(() -> run(cmd), "AppWindowHelper").start();
    }

    private static void run(String cmd) {
        java.lang.Process p;
        try {
            p = new ProcessBuilder("su", "1000", "-c", cmd).redirectErrorStream(true).start();
        } catch (IOException e) {
            main.post(() -> gone(null));
            return;
        }
        main.post(() -> process = p);
        // stdin stays open (never written): the helper ends when it closes, i.e. with us.
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) Log.i(TAG, "helper: " + line);
        } catch (IOException e) {
            // ended
        }
        main.post(() -> gone(p));
    }

    /** From EmbedProvider (binder thread). */
    static void onRegistered(IBinder binder) {
        main.post(() -> {
            try {
                binder.linkToDeath(() -> main.post(() -> {
                    if (helper != null && helper.asBinder() == binder) gone(process);
                }), 0);
            } catch (RemoteException e) {
                gone(process);
                return;
            }
            helper = IEmbedHelper.Stub.asInterface(binder);
            starting = false;
            failed = false;
            if (onChange != null) onChange.run();
        });
    }

    /** The helper process ended (or never started). */
    private static void gone(java.lang.Process p) {
        if (p != null && p != process) return; // an older one
        boolean was = helper != null;
        if (!was) {
            failed = true;
            lastFailure = SystemClock.elapsedRealtime();
        }
        helper = null;
        starting = false;
        if (process != null) process.destroy();
        process = null;
        if (onChange != null) onChange.run();
    }

    private HelperClient() {
    }
}
