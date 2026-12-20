package de.wischbgr.headstart.embed;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.SurfaceControl;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.List;

import de.wischbgr.headstart.HeadstartApp;
import de.wischbgr.headstart.R;
import de.wischbgr.headstart.model.AppEntry;
import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.HostStyle;
import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.plugin.WidgetStyle;
import de.wischbgr.headstart.ui.DashboardView;

/**
 * "App window": another app running inside a dashboard card, fully usable by touch. The app runs
 * on a hidden screen (a virtual display) owned by the root helper (system user, see Helper), whose
 * content Android draws into the card's surface and whose touches it routes there itself. Starting
 * apps there and the helper need root (su). An app can only be in one place: opened full screen,
 * the card offers to bring it back.
 */
public class AppWindowView extends FrameLayout implements ConfigurableWidget, StyleableWidget,
        AppWindows.Listener {

    private static final String K_APP = "app";
    private static final String K_DPI = "dpi";
    /** How long a start may take before the card says the app was closed. */
    private static final long START_GRACE_MS = 8000;

    private enum State {UNSUPPORTED, NO_APP, CHECKING, NO_ROOT, EMBEDDED, STARTING, ELSEWHERE, CLOSED}

    private final SurfaceView surface;
    private final LinearLayout message;
    private final ImageView messageIcon;
    private final TextView messageText;
    private final float density;
    private final int regionId = System.identityHashCode(this);
    private final Region region = new Region();
    private final Region sentRegion = new Region();
    private final Rect tmp = new Rect();
    private final int[] location = new int[2];
    private final int[] sentLocation = {Integer.MIN_VALUE, Integer.MIN_VALUE};

    private AppWindows.Slot slot;
    private String component = "";
    /** Screen density the app sees: lower shows more of it, smaller. */
    private int dpi = screenDpi();
    private boolean surfaceReady;
    /** What the screen was last attached to: attaching again only when one of them changes. */
    private int attachedDisplay = -1;
    private Object attachedWindow, attachedParent;
    /** applySettings ran: until then the app is unknown (and must not replace the slot's app). */
    private boolean configured;
    private State state;
    private long startedAt;

    public AppWindowView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        surface = new SurfaceView(context);
        surface.getHolder().addCallback(surfaceCallback);
        // Not opaque: an opaque SurfaceView gets a colour layer behind it, which this unit's
        // hardware composer can't show, so the GPU would have to compose the screen.
        surface.getHolder().setFormat(android.graphics.PixelFormat.TRANSLUCENT);
        addView(surface, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        message = new LinearLayout(context);
        message.setOrientation(LinearLayout.VERTICAL);
        message.setGravity(Gravity.CENTER);
        int pad = Math.round(12 * density);
        message.setPadding(pad, pad, pad, pad);
        messageIcon = new ImageView(context);
        int icon = Math.round(48 * density);
        message.addView(messageIcon, new LinearLayout.LayoutParams(icon, icon));
        messageText = new TextView(context);
        messageText.setGravity(Gravity.CENTER);
        messageText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Math.round(8 * density);
        message.addView(messageText, tlp);
        message.setOnClickListener(v -> onMessageTap());
        addView(message, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setWidgetStyle(WidgetStyle.DEFAULT);
    }

    /**
     * The dashboard item this card shows: its hidden screen outlives this view. Call after the
     * settings were applied.
     */
    public void setItemId(long itemId) {
        slot = AppWindows.slot(itemId);
        ensureDisplay();
        update();
    }

    // ------------------------------------------------------------------ settings and look

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        return Arrays.asList(
                WidgetSetting.app(K_APP, c.getText(R.string.app_window_app)),
                WidgetSetting.slider(K_DPI, c.getText(R.string.app_window_dpi), DPI_MIN,
                        Math.max(240, screenDpi()), DPI_STEP, screenDpi(), ""));
    }

    private static final int DPI_MIN = 120, DPI_STEP = 8;

    /**
     * The screen's own density, on the slider's steps: the default, so apps look as they do full screen.
     * A lower DPI fits more of the app into the card, but it also has more to draw (fewer frames for heavy apps).
     */
    private static int screenDpi() {
        int screen = Resources.getSystem().getDisplayMetrics().densityDpi;
        return DPI_MIN + Math.max(0, Math.round((screen - DPI_MIN) / (float) DPI_STEP)) * DPI_STEP;
    }

    @Override
    public void applySettings(WidgetSettings values) {
        component = values.app(K_APP);
        dpi = values.number(K_DPI);
        configured = true;
        ensureDisplay();
        update();
    }

    @Override
    public void setWidgetStyle(WidgetStyle style) {
        float r = style.cornerPx(defaultCornerDp(), density);
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(style.backgroundColor(defaultBackgroundColor()));
        panel.setCornerRadius(r);
        setBackground(panel);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        setClipToOutline(true);
        // The app itself stays square: rounded corners on its layers (SurfaceView.setCornerRadius)
        // make the hardware composer hand the whole screen to the GPU, and frames took 3× as long.
        messageText.setTextColor(style.textColor(0xDD));
    }

    @Override
    public int defaultBackgroundColor() {
        return HostStyle.defaultPanelColor(0xFF5C6BC0);
    }

    // ------------------------------------------------------------------ hidden screen

    private int densityDpi() {
        return dpi;
    }

    /** Creates or resizes the card's hidden screen (via the helper); a new app gets a new screen. */
    private void ensureDisplay() {
        if (slot == null || !configured || !Hidden.supported()) return;
        if (!component.equals(slot.component)) {
            slot.release();
            slot.component = component;
            startedAt = 0;
        }
        int w = getWidth(), h = getHeight();
        if (component.isEmpty() || w <= 0 || h <= 0) return;
        IEmbedHelper helper = HelperClient.get();
        if (helper == null) {
            HelperClient.ensure(getContext()); // calls back via AppWindows when connected
            return;
        }
        int dpi = densityDpi();
        try {
            if (slot.displayId < 0) {
                slot.displayId = helper.createDisplay("Headstart app window " + slot.itemId, w, h, dpi);
                if (slot.displayId < 0) return;
                slot.width = w;
                slot.height = h;
                slot.densityDpi = dpi;
                AppWindows.refresh();
            } else if (slot.width != w || slot.height != h || slot.densityDpi != dpi) {
                helper.resizeDisplay(slot.displayId, w, h, dpi);
                slot.width = w;
                slot.height = h;
                slot.densityDpi = dpi;
            }
        } catch (RemoteException e) {
            return; // helper gone: AppWindows hears of it
        }
        attachContent();
    }

    /** Puts the screen's content under this view's surface (again after a new surface or view). */
    private void attachContent() {
        IEmbedHelper helper = HelperClient.get();
        if (!surfaceReady || slot == null || slot.displayId < 0 || helper == null) return;
        Object window = Hidden.window(this);
        SurfaceControl parent = surface.getSurfaceControl();
        if (!(window instanceof IBinder) || parent == null) return;
        if (slot.displayId == attachedDisplay && window == attachedWindow && parent == attachedParent
                && slot.container != null) {
            return; // unchanged
        }
        if (slot.container == null) {
            slot.container = Hidden.containerLayer("Headstart app window", parent);
            if (slot.container == null) return;
        } else {
            try (SurfaceControl.Transaction t = new SurfaceControl.Transaction()) {
                t.reparent(slot.container, parent).apply();
            }
        }
        try (SurfaceControl.Transaction t = new SurfaceControl.Transaction()) {
            t.setVisibility(slot.container, true).apply();
        }
        Bundle args = new Bundle();
        args.putBinder("window", (IBinder) window);
        args.putParcelable("container", slot.container);
        try {
            if (!helper.attach(slot.displayId, args)) return;
            helper.setDisplayState(slot.displayId, true);
        } catch (RemoteException e) {
            return;
        }
        attachedDisplay = slot.displayId;
        attachedWindow = window;
        attachedParent = parent;
        sentLocation[0] = Integer.MIN_VALUE; // send the location again
        updateTouch();
    }

    private final SurfaceHolder.Callback surfaceCallback = new SurfaceHolder.Callback() {
        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            surfaceReady = true;
            ensureDisplay();
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            updateTouch();
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            surfaceReady = false;
            attachedParent = null;
            IEmbedHelper helper = HelperClient.get();
            if (slot != null && slot.displayId >= 0 && helper != null) {
                try {
                    helper.setDisplayState(slot.displayId, false);
                } catch (RemoteException e) {
                    // gone
                }
            }
            clearTouch();
        }
    };

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        ensureDisplay();
    }

    // ------------------------------------------------------------------ touches

    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        updateTouch();
        return true;
    };

    /**
     * Touches on the card go to the app: the card's area is cut out of Headstart's window (minus
     * views above it), except in edit mode, where Headstart needs them to move and resize the card.
     */
    private void updateTouch() {
        Object window = Hidden.supported() ? Hidden.window(this) : null;
        IEmbedHelper helper = HelperClient.get();
        boolean active = window instanceof IBinder && helper != null && surfaceReady && state == State.EMBEDDED
                && isShown() && slot != null && slot.displayId >= 0 && !inEditMode() && getGlobalVisibleRect(tmp);
        if (!active) {
            clearTouch();
            return;
        }
        int displayId = slot.displayId();
        getLocationInWindow(location);
        if (location[0] != sentLocation[0] || location[1] != sentLocation[1]) {
            sentLocation[0] = location[0];
            sentLocation[1] = location[1];
            try {
                helper.setLocation(displayId, (IBinder) window, location[0], location[1]);
            } catch (RemoteException e) {
                // gone
            }
        }
        region.set(tmp);
        Hidden.subtractObscured(this, region);
        if (!region.equals(sentRegion)) {
            sentRegion.set(region);
            Hidden.updateTapExcludeRegion(window, regionId, region);
        }
    }

    private void clearTouch() {
        if (sentRegion.isEmpty()) return;
        sentRegion.setEmpty();
        Object window = Hidden.supported() ? Hidden.window(this) : null;
        if (window != null) Hidden.updateTapExcludeRegion(window, regionId, null);
    }

    /** In edit mode: the dashboard's, or that of the stack page it is on (touches stay with Headstart). */
    private boolean inEditMode() {
        for (ViewParent p = getParent(); p != null; p = p.getParent()) {
            if (p instanceof DashboardView && ((DashboardView) p).isEditMode()) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ state

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(preDraw);
        if (Hidden.supported()) AppWindows.addListener(this);
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        clearTouch();
        getViewTreeObserver().removeOnPreDrawListener(preDraw);
        AppWindows.removeListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && Hidden.supported()) AppWindows.refresh();
    }

    @Override
    public void onTasksChanged() {
        ensureDisplay(); // the helper may have (re)connected
        update();
    }

    private String packageName() {
        ComponentName cn = ComponentName.unflattenFromString(component);
        return cn != null ? cn.getPackageName() : null;
    }

    private void update() {
        State s;
        String pkg = packageName();
        if (!Hidden.supported()) s = State.UNSUPPORTED;
        else if (pkg == null) s = State.NO_APP;
        else if (AppWindows.hasRoot() == null) s = State.CHECKING;
        else if (!AppWindows.hasRoot() || HelperClient.failed()) s = State.NO_ROOT;
        else if (slot == null || slot.displayId < 0) s = State.CHECKING; // helper starting, or no size yet
        else {
            TaskList tasks = AppWindows.tasks();
            if (tasks.on(slot.displayId(), pkg) != null) {
                s = State.EMBEDDED;
            } else if (SystemClock.uptimeMillis() - startedAt < START_GRACE_MS) {
                s = State.STARTING;
            } else if (tasks.elsewhere(slot.displayId(), pkg) != null) {
                s = State.ELSEWHERE; // the user opened it full screen: wait for a tap
            } else if (!slot.started) {
                start(); // first time on this screen: start it right away
                s = State.STARTING;
            } else {
                s = State.CLOSED;
            }
        }
        if (s == state) return;
        state = s;
        boolean showApp = s == State.EMBEDDED || s == State.STARTING;
        surface.setVisibility(showApp ? VISIBLE : GONE);
        message.setVisibility(s == State.EMBEDDED ? GONE : VISIBLE);
        message.setClickable(s == State.ELSEWHERE || s == State.CLOSED);
        showMessage(s);
        updateTouch();
    }

    private void start() {
        startedAt = SystemClock.uptimeMillis();
        AppWindows.bringIn(slot, component);
        // If nothing changes (start failed), show "closed" after the grace time.
        postDelayed(this::update, START_GRACE_MS + 100);
    }

    private void onMessageTap() {
        if (state == State.ELSEWHERE || state == State.CLOSED) {
            start();
            update();
        }
    }

    private void showMessage(State s) {
        Context c = getContext();
        AppEntry e = component.isEmpty() ? null : HeadstartApp.get().apps().find(component);
        String label = e != null ? e.label : appLabel(c);
        Drawable icon = e != null ? new BitmapDrawable(getResources(), e.icon) : null;
        String text;
        switch (s) {
            case UNSUPPORTED:
                text = c.getString(R.string.app_window_unsupported);
                icon = null;
                break;
            case NO_APP:
                text = c.getString(R.string.app_window_pick);
                icon = null;
                break;
            case NO_ROOT:
                text = c.getString(R.string.app_window_no_root);
                break;
            case STARTING:
            case CHECKING:
                text = c.getString(R.string.app_window_starting, label);
                break;
            case ELSEWHERE:
                text = c.getString(R.string.app_window_elsewhere, label);
                break;
            case CLOSED:
                text = c.getString(R.string.app_window_closed, label);
                break;
            default:
                text = "";
        }
        messageText.setText(text);
        messageIcon.setImageDrawable(icon);
        messageIcon.setVisibility(icon != null ? VISIBLE : GONE);
    }

    private String appLabel(Context c) {
        String pkg = packageName();
        if (pkg == null) return "";
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }
}
