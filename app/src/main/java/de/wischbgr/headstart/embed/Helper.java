package de.wischbgr.headstart.embed;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.util.SparseArray;
import android.view.SurfaceControl;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The App window root helper: a small process from Headstart's own APK, started with
 * {@code su 1000 -c "CLASSPATH=<apk> app_process / de.wischbgr.headstart.embed.Helper <uid> <authority>"}.
 * It runs as the system user and owns the cards' hidden screens: Android 10 lets an app open
 * further activities (a splash screen opening the main screen, say) only on virtual displays that
 * the app itself or the system owns. Displays owned by Headstart would push those apps out to the
 * main screen. The helper hands Headstart its binder through Headstart's private provider, accepts
 * calls from Headstart's uid only, and exits when Headstart closes its stdin (or dies).
 */
public final class Helper extends IEmbedHelper.Stub {

    private static final String TAG = "AppWindowHelper";
    /** PUBLIC | OWN_CONTENT_ONLY | DESTROY_CONTENT_ON_REMOVAL, as the platform's ActivityView. */
    private static final int DISPLAY_FLAGS = 1 | 8 | 256;

    private final int clientUid;
    private final DisplayManager displayManager;
    private final SparseArray<VirtualDisplay> displays = new SparseArray<>();

    private final Object session;
    private final Object windowManager;
    private final Method asIWindow, reparentDisplayContent, updateDisplayContentLocation;
    private final Method dontOverrideDisplayInfo, setDisplayState;

    public static void main(String[] args) {
        try {
            int uid = Integer.parseInt(args[0]);
            String authority = args[1];
            Looper.prepareMainLooper();
            Helper helper = new Helper(uid, systemContext());
            register(helper, authority);
            System.out.println("ready");
            System.out.flush();
            // Headstart keeps our stdin open; when it ends (Headstart stopped or died), so do we.
            Thread watch = new Thread(() -> {
                try {
                    while (System.in.read() >= 0) {
                        // nothing to read: the pipe only tells us Headstart is alive
                    }
                } catch (IOException ignored) {
                    // closed
                }
                helper.releaseAll();
                System.exit(0);
            });
            watch.setDaemon(true);
            watch.start();
            Looper.loop();
        } catch (Throwable t) {
            System.out.println("failed: " + t);
            t.printStackTrace(System.out);
            System.exit(1);
        }
    }

    /** The system context, as tools run with app_process (e.g. scrcpy) get it. */
    private static Context systemContext() throws ReflectiveOperationException {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Constructor<?> c = at.getDeclaredConstructor();
        c.setAccessible(true);
        Object thread = c.newInstance();
        Field current = at.getDeclaredField("sCurrentActivityThread");
        current.setAccessible(true);
        current.set(null, thread);
        Method getSystemContext = at.getDeclaredMethod("getSystemContext");
        getSystemContext.setAccessible(true);
        return (Context) getSystemContext.invoke(thread);
    }

    /** Hands our binder to Headstart: a call to its provider (not exported; the system may call it). */
    private static void register(Helper helper, String authority) throws ReflectiveOperationException {
        Object am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        Method getExternal = null;
        for (Method m : Class.forName("android.app.IActivityManager").getMethods()) {
            if (m.getName().equals("getContentProviderExternal") && m.getParameterTypes().length == 4) getExternal = m;
        }
        if (getExternal == null) throw new NoSuchMethodException("getContentProviderExternal");
        Object holder = getExternal.invoke(am, authority, 0, new Binder(), "headstart-helper");
        if (holder == null) throw new IllegalStateException("Headstart's provider not found");
        Object provider = holder.getClass().getField("provider").get(holder);
        Method call = Class.forName("android.content.IContentProvider").getMethod("call",
                String.class, String.class, String.class, String.class, Bundle.class);
        Bundle extras = new Bundle();
        extras.putBinder("helper", helper);
        call.invoke(provider, "android", authority, "register", null, extras);
    }

    private Helper(int clientUid, Context context) throws ReflectiveOperationException {
        this.clientUid = clientUid;
        displayManager = context.getSystemService(DisplayManager.class);
        Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
        session = wmg.getMethod("getWindowSession").invoke(null);
        windowManager = wmg.getMethod("getWindowManagerService").invoke(null);
        Class<?> iWindow = Class.forName("android.view.IWindow");
        asIWindow = Class.forName("android.view.IWindow$Stub").getMethod("asInterface", IBinder.class);
        Class<?> iSession = Class.forName("android.view.IWindowSession");
        reparentDisplayContent = iSession.getMethod("reparentDisplayContent", iWindow, SurfaceControl.class, int.class);
        updateDisplayContentLocation = iSession.getMethod("updateDisplayContentLocation", iWindow,
                int.class, int.class, int.class);
        dontOverrideDisplayInfo = Class.forName("android.view.IWindowManager")
                .getMethod("dontOverrideDisplayInfo", int.class);
        setDisplayState = VirtualDisplay.class.getMethod("setDisplayState", boolean.class);
    }

    /** Only Headstart may use us. */
    private void checkCaller() {
        if (Binder.getCallingUid() != clientUid) throw new SecurityException("not Headstart");
    }

    @Override
    public synchronized int createDisplay(String name, int width, int height, int densityDpi) {
        checkCaller();
        long token = Binder.clearCallingIdentity();
        try {
            VirtualDisplay vd = displayManager.createVirtualDisplay(name, width, height, densityDpi, null,
                    DISPLAY_FLAGS);
            if (vd == null) return -1;
            int id = vd.getDisplay().getDisplayId();
            displays.put(id, vd);
            setDisplayState.invoke(vd, true); // without a surface it would start switched off
            return id;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "createDisplay", e);
            return -1;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override
    public synchronized void resizeDisplay(int displayId, int width, int height, int densityDpi) {
        checkCaller();
        VirtualDisplay vd = displays.get(displayId);
        if (vd != null) vd.resize(width, height, densityDpi);
    }

    @Override
    public synchronized void releaseDisplay(int displayId) {
        checkCaller();
        VirtualDisplay vd = displays.get(displayId);
        if (vd == null) return;
        displays.remove(displayId);
        vd.release(); // the apps on it end with it
    }

    @Override
    public synchronized boolean attach(int displayId, Bundle args) {
        checkCaller();
        if (displays.get(displayId) == null) return false;
        long token = Binder.clearCallingIdentity();
        try {
            args.setClassLoader(SurfaceControl.class.getClassLoader());
            IBinder window = args.getBinder("window");
            SurfaceControl container = args.getParcelable("container");
            if (window == null || container == null) return false;
            reparentDisplayContent.invoke(session, asIWindow.invoke(null, window), container, displayId);
            dontOverrideDisplayInfo.invoke(windowManager, displayId);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "attach", e);
            return false;
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override
    public synchronized void setLocation(int displayId, IBinder window, int x, int y) {
        checkCaller();
        if (displays.get(displayId) == null || window == null) return;
        long token = Binder.clearCallingIdentity();
        try {
            updateDisplayContentLocation.invoke(session, asIWindow.invoke(null, window), x, y, displayId);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "setLocation", e);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    @Override
    public synchronized void setDisplayState(int displayId, boolean on) {
        checkCaller();
        VirtualDisplay vd = displays.get(displayId);
        if (vd == null) return;
        try {
            setDisplayState.invoke(vd, on);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "setDisplayState", e);
        }
    }

    private synchronized void releaseAll() {
        for (int i = 0; i < displays.size(); i++) displays.valueAt(i).release();
        displays.clear();
    }
}
