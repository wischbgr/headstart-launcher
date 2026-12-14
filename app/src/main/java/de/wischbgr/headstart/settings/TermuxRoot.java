package de.wischbgr.headstart.settings;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs a shell command as root through Termux's RUN_COMMAND service
 * (https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent).
 *
 * Termux needs {@code allow-external-apps = true} in {@code ~/.termux/termux.properties} and root
 * access (e.g. APatch → Superuser); Headstart needs the runtime permission {@link #PERMISSION}.
 */
final class TermuxRoot {

    static final String PACKAGE = "com.termux";
    static final String PERMISSION = "com.termux.permission.RUN_COMMAND";

    private static final String SERVICE = "com.termux.app.RunCommandService";
    private static final String ACTION_RUN = "com.termux.RUN_COMMAND";
    private static final String EXTRA_PATH = "com.termux.RUN_COMMAND_PATH";
    private static final String EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS";
    private static final String EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND";
    private static final String EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT";
    private static final String EXTRA_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL";
    private static final String RESULT_BUNDLE = "result";
    /** Termux reports {@code err == Activity.RESULT_OK} (-1) when it could run the command. */
    private static final int ERR_NONE = -1;
    /** Exit code of our wrapper when no su is usable for Termux. */
    static final int EXIT_NO_SU = 127;

    private static final String ACTION_RESULT = "de.wischbgr.headstart.TERMUX_RESULT";
    private static final AtomicInteger requestCodes = new AtomicInteger();

    /** Outcome of a command. {@code error} is Termux's own error (command not run), else null. */
    interface Callback {
        void onResult(int exitCode, String stdout, String stderr, @Nullable String error);
    }

    private TermuxRoot() {
    }

    static boolean isInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    static boolean hasPermission(Context ctx) {
        return ContextCompat.checkSelfPermission(ctx, PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Sends {@code command} (no single quotes) to Termux, which runs it via su in the background.
     * The callback comes on the main thread, at most once; Termux versions before 0.109 never call it.
     *
     * @return a handle to stop waiting for the result
     * @throws RuntimeException if Termux refuses the request (missing permission, not installed, …)
     */
    static Runnable run(Context ctx, String command, @Nullable Callback callback) {
        if (command.indexOf('\'') >= 0) throw new IllegalArgumentException("no single quotes: " + command);
        Context app = ctx.getApplicationContext();
        // Termux's own PATH has no su; take the first one that is usable for Termux's uid
        // (APatch/KernelSU/Magisk all answer at one of these paths).
        String script = "for s in /system/bin/su /system/xbin/su /sbin/su /debug_ramdisk/su; do"
                + " if [ -x \"$s\" ]; then exec \"$s\" -c '" + command + "'; fi; done;"
                + " echo 'no su usable for Termux' >&2; exit " + EXIT_NO_SU;
        Intent intent = new Intent(ACTION_RUN)
                .setClassName(PACKAGE, SERVICE)
                .putExtra(EXTRA_PATH, "/system/bin/sh")
                .putExtra(EXTRA_ARGUMENTS, new String[]{"-c", script})
                .putExtra(EXTRA_BACKGROUND, true)
                .putExtra(EXTRA_LABEL, "Headstart: " + command);

        BroadcastReceiver receiver = null;
        if (callback != null) {
            int code = requestCodes.incrementAndGet();
            String action = ACTION_RESULT + "." + code;
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent data) {
                    unregister(app, this);
                    Bundle b = data.getBundleExtra(RESULT_BUNDLE);
                    if (b == null) {
                        callback.onResult(-1, "", "", "Termux sent no result");
                        return;
                    }
                    int err = b.getInt("err", ERR_NONE);
                    callback.onResult(b.getInt("exitCode", -1), b.getString("stdout", ""),
                            b.getString("stderr", ""), err == ERR_NONE ? null : plain(b.getString("errmsg", "error " + err)));
                }
            };
            ContextCompat.registerReceiver(app, r, new IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED);
            int flags = PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE; // Termux adds the result
            intent.putExtra(EXTRA_PENDING_INTENT, PendingIntent.getBroadcast(app, code,
                    new Intent(action).setPackage(app.getPackageName()), flags));
            receiver = r;
        }
        try {
            // Termux may be in the background, where a plain startService is refused (Android 8+).
            ContextCompat.startForegroundService(app, intent);
        } catch (RuntimeException e) {
            if (receiver != null) unregister(app, receiver);
            throw e;
        }
        BroadcastReceiver started = receiver;
        return () -> {
            if (started != null) unregister(app, started);
        };
    }

    /** Termux formats errmsg as Markdown; drop the code fences and blank lines. */
    private static String plain(String markdown) {
        StringBuilder sb = new StringBuilder();
        for (String line : markdown.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("```")) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(t);
        }
        return sb.toString();
    }

    private static void unregister(Context app, BroadcastReceiver r) {
        try {
            app.unregisterReceiver(r);
        } catch (IllegalArgumentException ignored) {
            // already unregistered
        }
    }
}
