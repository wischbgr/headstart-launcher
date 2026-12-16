package de.wischbgr.headstart.embed;

import android.graphics.Region;
import android.os.Build;
import android.util.Log;
import android.view.SurfaceControl;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewParent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The hidden Android 10 calls Headstart makes itself for an App window card (the helper does the
 * display side): the window binder, a container layer, and the touchable cut-out in Headstart's
 * window. They are only hidden from the SDK; every call fails softly (logged).
 */
final class Hidden {

    private static final String TAG = "AppWindow";

    private static Boolean ready;
    private static Method getWindowSession, updateTapExcludeRegion;
    private static Method setContainerLayer, setCornerRadius, subtractObscuredTouchableRegion;
    private static Field attachInfo, attachInfoWindow;

    /** Android 10 only: the helper relies on its window manager calls, and 11 changed them. */
    static boolean supported() {
        return Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && init();
    }

    private static synchronized boolean init() {
        if (ready != null) return ready;
        ready = false;
        try {
            exemptHiddenApis();
            getWindowSession = Class.forName("android.view.WindowManagerGlobal").getMethod("getWindowSession");
            Class<?> iWindow = Class.forName("android.view.IWindow");
            updateTapExcludeRegion = Class.forName("android.view.IWindowSession")
                    .getMethod("updateTapExcludeRegion", iWindow, int.class, Region.class);
            setContainerLayer = SurfaceControl.Builder.class.getMethod("setContainerLayer");
            attachInfo = View.class.getDeclaredField("mAttachInfo");
            attachInfo.setAccessible(true);
            attachInfoWindow = Class.forName("android.view.View$AttachInfo").getDeclaredField("mWindow");
            attachInfoWindow.setAccessible(true);
            // Nice to have: without them the corners are square and views above the card pass touches on.
            setCornerRadius = optional(SurfaceView.class, "setCornerRadius", float.class);
            subtractObscuredTouchableRegion = optional(ViewParent.class, "subtractObscuredTouchableRegion",
                    Region.class, View.class);
            ready = true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "embedding not available", e);
        }
        return ready;
    }

    private static Method optional(Class<?> c, String name, Class<?>... args) {
        try {
            return c.getMethod(name, args);
        } catch (NoSuchMethodException e) {
            Log.w(TAG, "missing " + c.getSimpleName() + "." + name);
            return null;
        }
    }

    /**
     * Lets this process call the hidden methods above. Works on Android 10 ("double reflection":
     * the call comes from the platform's own reflection code); Android 11 blocks it.
     */
    private static void exemptHiddenApis() throws ReflectiveOperationException {
        Method forName = Class.class.getDeclaredMethod("forName", String.class);
        Method getDeclaredMethod = Class.class.getDeclaredMethod("getDeclaredMethod", String.class, Class[].class);
        Class<?> vmRuntime = (Class<?>) forName.invoke(null, "dalvik.system.VMRuntime");
        Method getRuntime = (Method) getDeclaredMethod.invoke(vmRuntime, "getRuntime", null);
        Method setExemptions = (Method) getDeclaredMethod.invoke(vmRuntime, "setHiddenApiExemptions",
                new Class<?>[]{String[].class});
        setExemptions.invoke(getRuntime.invoke(null), new Object[]{new String[]{"Landroid/view/"}});
    }

    /** The window (an IWindow binder) the view is attached to, or null. */
    static Object window(View v) {
        try {
            Object info = attachInfo.get(v);
            return info != null ? attachInfoWindow.get(info) : null;
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    /** A layer without content, to hold the hidden screen's content under the view's surface. */
    static SurfaceControl containerLayer(String name, SurfaceControl parent) {
        try {
            SurfaceControl.Builder b = new SurfaceControl.Builder().setName(name).setParent(parent);
            setContainerLayer.invoke(b);
            return b.build();
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "containerLayer", e);
            return null;
        }
    }

    /** The part of our window whose touches go to the content below; null clears it. */
    static void updateTapExcludeRegion(Object window, int regionId, Region region) {
        try {
            updateTapExcludeRegion.invoke(getWindowSession.invoke(null), window, regionId, region);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "updateTapExcludeRegion", e);
        }
    }

    /** Removes the parts of region that views drawn above v cover. */
    static void subtractObscured(View v, Region region) {
        ViewParent p = v.getParent();
        if (subtractObscuredTouchableRegion == null || p == null) return;
        try {
            subtractObscuredTouchableRegion.invoke(p, region, v);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "subtractObscuredTouchableRegion", e);
        }
    }

    static void setCornerRadius(SurfaceView sv, float radius) {
        if (setCornerRadius == null) return;
        try {
            setCornerRadius.invoke(sv, radius);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "setCornerRadius", e);
        }
    }

    private Hidden() {
    }
}
