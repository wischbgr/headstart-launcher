package de.wischbgr.headstart.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/**
 * MediaTek's "heavy loading" background-app blocker (AmsExtImpl in mediatek-services.jar): with
 * {@code persist.vendor.heavy.loading.support=1} it force-stops a non-system app whose process
 * ended in the background and refuses to start its services until one of its activities is
 * opened again. That keeps e.g. sideloaded live wallpapers from ever starting. The firmware reads
 * the property once at boot, so changes take effect after a reboot.
 */
final class MtkBlocker {

    static final String PROP = "persist.vendor.heavy.loading.support";
    static final String TERMUX = "com.termux";

    private static final String K_BOOT = "mtk_blocker_boot";
    private static final String K_BOOT_VALUE = "mtk_blocker_boot_value";

    private final Context ctx;
    private final SharedPreferences sp;

    MtkBlocker(Context ctx, SharedPreferences sp) {
        this.ctx = ctx.getApplicationContext();
        this.sp = sp;
    }

    /**
     * Current property value: "1", "0", or "" if it can't be read. No root needed on the ZQ9109:
     * its label (mtk_heavy_loading_prop) is off-limits to apps, but SELinux runs permissive there,
     * so the read is only logged. With enforcing SELinux this returns "" and the section is hidden.
     */
    static String read() {
        try {
            Process p = new ProcessBuilder("getprop", PROP).redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = r.readLine();
                return line == null ? "" : line.trim();
            } finally {
                p.destroy();
            }
        } catch (IOException e) {
            return "";
        }
    }

    /** Root shell command that turns the blocker on or off (effective after a reboot). */
    static String command(boolean on) {
        return "su -c 'setprop " + PROP + " " + (on ? "1" : "0") + "'";
    }

    /**
     * Sets the property with Headstart's own root (e.g. allowed in APatch → Superuser). Blocking:
     * call off the main thread. Returns false if su is missing, denied or the value didn't change.
     */
    static boolean setWithRoot(boolean on) {
        String target = on ? "1" : "0";
        return runRoot("setprop " + PROP + " " + target) && target.equals(read());
    }

    /** Runs {@code command} via su; true if it exited with 0 within 10 s. Blocking. */
    static boolean runRoot(String command) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            p.getOutputStream().close();
            if (!p.waitFor(10, TimeUnit.SECONDS)) return false;
            return p.exitValue() == 0;
        } catch (IOException e) {
            return false; // no su, or not allowed (APatch denies exec)
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            if (p != null) p.destroy();
        }
    }

    static boolean isPresent(String value) {
        return !value.isEmpty();
    }

    static boolean isOn(String value) {
        return "1".equals(value);
    }

    /** Remember the value the running firmware started with, before the first change in this boot. */
    void beforeChange(String currentValue) {
        int boot = bootCount();
        if (sp.getInt(K_BOOT, Integer.MIN_VALUE) != boot) {
            sp.edit().putInt(K_BOOT, boot).putString(K_BOOT_VALUE, currentValue).apply();
        }
    }

    /** True if the property was changed during this boot and differs from what the firmware runs with. */
    boolean needsReboot(String currentValue) {
        if (sp.getInt(K_BOOT, Integer.MIN_VALUE) != bootCount()) return false;
        return !currentValue.equals(sp.getString(K_BOOT_VALUE, currentValue));
    }

    private int bootCount() {
        return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
    }
}
