package de.wischbgr.headstart;

import android.app.ActivityOptions;
import android.app.WallpaperManager;
import android.app.Dialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.wischbgr.headstart.actions.ActionController;
import de.wischbgr.headstart.actions.ActionIcons;
import de.wischbgr.headstart.actions.WidgetAction;
import de.wischbgr.headstart.widget.TapActionWidget;
import de.wischbgr.headstart.model.AppEntry;
import de.wischbgr.headstart.model.AppRepository;
import de.wischbgr.headstart.model.DashboardItem;
import de.wischbgr.headstart.model.DashboardStore;
import de.wischbgr.headstart.settings.SettingsActivity;
import de.wischbgr.headstart.ui.WidgetStyleDialog;
import de.wischbgr.headstart.ui.WidgetStyler;
import de.wischbgr.headstart.ui.AppIconView;
import de.wischbgr.headstart.ui.AppPanelView;
import de.wischbgr.headstart.ui.AppsPageView;
import de.wischbgr.headstart.ui.HiddenAppsDialog;
import de.wischbgr.headstart.ui.AppPickerAdapter;
import de.wischbgr.headstart.ui.CenterCropDrawable;
import de.wischbgr.headstart.ui.DashboardView;
import de.wischbgr.headstart.ui.FpsMeter;
import de.wischbgr.headstart.ui.PageIndicator;
import de.wischbgr.headstart.ui.PagesAdapter;
import de.wischbgr.headstart.ui.StackEditScrim;
import de.wischbgr.headstart.ui.StackWidgetView;
import de.wischbgr.headstart.widget.SafeWidgetHost;
import de.wischbgr.headstart.widget.SafeWidgetView;
import de.wischbgr.headstart.widget.WidgetContext;
import de.wischbgr.headstart.embed.AppWindowView;
import de.wischbgr.headstart.embed.AppWindows;
import de.wischbgr.headstart.widget.BuiltinWidget;
import de.wischbgr.headstart.widget.BuiltinWidgets;
import de.wischbgr.headstart.widget.WidgetPickerAdapter;

/**
 * The home screen. Page 0 is the dashboard (free grid of apps and widgets); swiping left shows
 * the alphabetical app drawer pages.
 */
public class LauncherActivity extends AppCompatActivity
        implements DashboardView.Listener, SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String TAG = "Headstart";
    public static final int WIDGET_HOST_ID = 0x4853;
    private static final int REQ_BIND_WIDGET = 101;
    private static final int REQ_CONFIGURE_WIDGET = 102;
    private static final String STATE_PENDING_WIDGET = "pending_widget";
    /** Default size of an app shortcut on the dashboard. */
    private static final int APP_TILE_DP = 96;
    /** Target panel size used to derive the automatic drawer grid (4 × 3 on the head unit). */
    private static final int DRAWER_CELL_W_DP = 250;
    private static final int DRAWER_CELL_H_DP = 105;
    /** Drawer page padding (dp); panels keep their own gap inside the cells. */
    private static final int DRAWER_PAD_SIDE_DP = 10;
    private static final int DRAWER_PAD_TOP_DP = 4;
    private static final int DRAWER_PAD_BOTTOM_DP = 20;

    private Prefs prefs;
    private DashboardStore store;
    private AppRepository repo;
    private LauncherApps launcherApps;
    private AppWidgetManager widgetManager;
    private AppWidgetHost widgetHost;
    /** Inflates widget layouts without AppCompat's view substitution (see WidgetContext). */
    private WidgetContext widgetContext;

    private ViewPager2 pager;
    private PagesAdapter adapter;
    private DashboardView dashboard;
    private PageIndicator indicator;
    private TextView emptyHint;
    private ImageButton btnEdit, btnSettings, btnAddApp, btnAddAction, btnAddWidget, btnItemOptions, btnDone;
    private ImageButton btnOverlap, btnToFront, btnToBack;
    private ImageButton btnEditStack, btnPagePrev, btnPageNext, btnPageMoveUp, btnPageMoveDown, btnPageAdd, btnPageDelete;
    private StackEditScrim stackScrim;
    /** The stack whose pages are being edited (in place), and its view; null otherwise. */
    private DashboardItem stackEdit;
    private StackWidgetView stackEditView;
    private ActionController actions;
    private TextView fpsView;
    private FpsMeter fpsMeter;

    private boolean editMode;
    private int pendingWidgetId = -1;
    /** Settings start requested; blocks a second start until we are visible again. */
    private boolean settingsStarting;
    /** Widget pin request from an app ("add widget to home screen"), accepted once bound. */
    private LauncherApps.PinItemRequest pendingWidgetPin;
    private AlertDialog openDialog;
    /** The "Hidden Apps" folder, while open. */
    private HiddenAppsDialog hiddenDialog;
    private int pagerW, pagerH;
    /** Current drawer grid, also used by the Hidden Apps dialog. */
    private int drawerCols = 1, drawerCellH;
    private float density;

    private final AppRepository.Listener appsListener = apps -> onAppsChanged();
    private final AppRepository.RemovalListener removalListener = this::onPackageRemoved;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        HeadstartApp app = HeadstartApp.get();
        prefs = app.prefs();
        store = app.dashboard();
        repo = app.apps();
        density = getResources().getDisplayMetrics().density;
        launcherApps = getSystemService(LauncherApps.class);
        widgetManager = AppWidgetManager.getInstance(this);
        widgetHost = new SafeWidgetHost(getApplicationContext(), WIDGET_HOST_ID);
        widgetContext = new WidgetContext(this);
        if (savedInstanceState != null) pendingWidgetId = savedInstanceState.getInt(STATE_PENDING_WIDGET, -1);

        // Draw the background behind the system bars; content stays inside them.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_launcher);
        View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        View dashboardPage = getLayoutInflater().inflate(R.layout.page_dashboard, null, false);
        dashboard = dashboardPage.findViewById(R.id.dashboard);
        emptyHint = dashboardPage.findViewById(R.id.empty_hint);
        btnEdit = dashboardPage.findViewById(R.id.btn_edit);
        btnSettings = dashboardPage.findViewById(R.id.btn_settings);
        btnAddApp = dashboardPage.findViewById(R.id.btn_add_app);
        btnAddWidget = dashboardPage.findViewById(R.id.btn_add_widget);
        btnAddAction = dashboardPage.findViewById(R.id.btn_add_action);
        btnItemOptions = dashboardPage.findViewById(R.id.btn_item_options);
        btnDone = dashboardPage.findViewById(R.id.btn_done);
        btnOverlap = dashboardPage.findViewById(R.id.btn_overlap);
        btnToFront = dashboardPage.findViewById(R.id.btn_to_front);
        btnToBack = dashboardPage.findViewById(R.id.btn_to_back);
        btnEditStack = dashboardPage.findViewById(R.id.btn_edit_stack);
        btnPagePrev = dashboardPage.findViewById(R.id.btn_page_prev);
        btnPageNext = dashboardPage.findViewById(R.id.btn_page_next);
        btnPageMoveUp = dashboardPage.findViewById(R.id.btn_page_move_up);
        btnPageMoveDown = dashboardPage.findViewById(R.id.btn_page_move_down);
        btnPageAdd = dashboardPage.findViewById(R.id.btn_page_add);
        btnPageDelete = dashboardPage.findViewById(R.id.btn_page_delete);
        stackScrim = dashboardPage.findViewById(R.id.stack_scrim);

        pager = findViewById(R.id.pager);
        indicator = findViewById(R.id.indicator);
        fpsView = findViewById(R.id.fps);

        // Panels keep a 6 dp gap inside their cells, so the page padding can be small.
        int pad = Math.round(DRAWER_PAD_SIDE_DP * density);
        adapter = new PagesAdapter(dashboardPage, new AppsPageView.IconBinder() {
            @Override
            public void bind(AppPanelView view, AppEntry entry) {
                bindDrawerPanel(view, entry);
            }

            @Override
            public void bindFolder(AppPanelView view) {
                bindHiddenFolder(view);
            }
        },
                new int[]{pad, Math.round(DRAWER_PAD_TOP_DP * density), pad, Math.round(DRAWER_PAD_BOTTOM_DP * density)});
        pager.setAdapter(adapter);
        pager.setOffscreenPageLimit(1);
        // ViewPager2's inner RecyclerView is focusable and fills the screen. After any key press (panel
        // buttons, steering wheel) the system's default focus highlight would wash the whole screen grey.
        pager.getChildAt(0).setDefaultFocusHighlightEnabled(false);
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                indicator.setPosition(position + positionOffset);
                updateWallpaperOffset(position + positionOffset);
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                // Widget updates wait while pages move or the drawer covers the dashboard.
                SafeWidgetView.setUpdatesHeld(state != ViewPager2.SCROLL_STATE_IDLE || pager.getCurrentItem() != 0);
            }
        });
        pager.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != pagerW || b - t != pagerH) {
                pagerW = r - l;
                pagerH = b - t;
                v.post(this::updateDrawer);
            }
        });

        dashboard.setListener(this);
        dashboard.setGrid(store.getCols(), store.getRows());
        syncDashboard();

        btnEdit.setOnClickListener(v -> setEditMode(true));
        btnDone.setOnClickListener(v -> {
            // Editing a stack's pages: Done goes back to editing the dashboard.
            if (stackEdit != null) endStackEdit();
            else setEditMode(false);
        });
        // Every button that opens something is guarded: a second tap (or a tap while the first
        // dialog is still animating in) must not open a second one on top.
        btnSettings.setOnClickListener(guarded(() -> {
            settingsStarting = true; // cleared in onResume, when we are back
            startActivity(new Intent(this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }));
        btnAddApp.setOnClickListener(guarded(this::showAppPicker));
        btnOverlap.setOnClickListener(v -> {
            prefs.setAllowOverlap(!prefs.isAllowOverlap());
            updateOverlapButton();
            Toast.makeText(this, prefs.isAllowOverlap() ? R.string.overlap_on : R.string.overlap_off,
                    Toast.LENGTH_SHORT).show();
        });
        btnToFront.setOnClickListener(v -> restack(true));
        btnToBack.setOnClickListener(v -> restack(false));
        updateOverlapButton();
        btnAddWidget.setOnClickListener(guarded(this::showWidgetPicker));
        btnEditStack.setOnClickListener(v -> startStackEdit());
        btnPagePrev.setOnClickListener(v -> {
            if (stackEditView != null) stackEditView.showPage(stackEdit.page - 1);
        });
        btnPageNext.setOnClickListener(v -> {
            if (stackEditView != null) stackEditView.showPage(stackEdit.page + 1);
        });
        btnPageMoveUp.setOnClickListener(v -> moveStackPage(-1));
        btnPageMoveDown.setOnClickListener(v -> moveStackPage(1));
        btnPageAdd.setOnClickListener(v -> addStackPage());
        btnPageDelete.setOnClickListener(guarded(this::deleteStackPage));
        btnItemOptions.setOnClickListener(guarded(() -> {
            DashboardItem sel = activeGrid().getSelectedItem();
            if (hasLabel(sel)) showLabelOptions(sel);
            else if (sel != null && sel.isWidget()) showWidgetStyle(sel);
        }));
        actions = new ActionController(this, store, new ActionController.Host() {
            @Override
            public int[] defaultTileSpan() {
                float tile = APP_TILE_DP * density;
                return new int[]{spanX(tile), spanY(tile)};
            }

            @Override
            public boolean place(DashboardItem item) {
                return placeItem(item);
            }
        });
        actions.onRestoreInstanceState(savedInstanceState);
        if (savedInstanceState == null && launcherApps.getPinItemRequest(getIntent()) != null) {
            // Started by a pin request: handle it once the dashboard has its size.
            Intent pin = getIntent();
            setIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            dashboard.post(() -> handlePinRequest(pin));
        }
        btnAddAction.setOnClickListener(guarded(actions::showPicker));
        updateItemOptionsButton(null);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // A launcher never finishes on back.
                if (stackEdit != null) endStackEdit();
                else if (editMode) setEditMode(false);
                else if (pager.getCurrentItem() != 0) pager.setCurrentItem(0, true);
            }
        });

        applyBackground();
        updateFpsOverlay();
        repo.addListener(appsListener);
        repo.addRemovalListener(removalListener);
        IntentFilter pf = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addDataScheme("package");
        registerReceiver(pluginReceiver, pf);
        if (BuildConfig.DEBUG) {
            // adb shell am broadcast -a de.wischbgr.headstart.DEBUG_TRACK_CHANGE [--ez back true]
            registerReceiver(debugTrackReceiver, new IntentFilter("de.wischbgr.headstart.DEBUG_TRACK_CHANGE"));
        }
        prefs.sp().registerOnSharedPreferenceChangeListener(this);
        if (repo.isLoaded()) onAppsChanged();
    }

    /** Debug builds: replays the track-change animation on every visible media card. */
    private final android.content.BroadcastReceiver debugTrackReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent intent) {
            debugTrackChange(getWindow().getDecorView(), intent.getBooleanExtra("back", false));
        }
    };

    private static void debugTrackChange(View v, boolean back) {
        if (v instanceof de.wischbgr.headstart.plugin.WidgetCardView) {
            if (v.isShown()) ((de.wischbgr.headstart.plugin.WidgetCardView) v).debugTrackChange(back);
            return;
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) debugTrackChange(g.getChildAt(i), back);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        settingsStarting = false;
    }

    @Override
    protected void onStart() {
        super.onStart();
        widgetHost.startListening();
    }

    @Override
    protected void onStop() {
        super.onStop();
        try {
            widgetHost.stopListening();
        } catch (RuntimeException e) {
            Log.w(TAG, "stopListening failed", e);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        repo.removeListener(appsListener);
        repo.removeRemovalListener(removalListener);
        unregisterReceiver(pluginReceiver);
        if (BuildConfig.DEBUG) unregisterReceiver(debugTrackReceiver);
        prefs.sp().unregisterOnSharedPreferenceChangeListener(this);
        if (fpsMeter != null) fpsMeter.stop();
        if (hiddenDialog != null) hiddenDialog.dismiss();
        actions.shutdown();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        actions.onSaveInstanceState(outState);
        outState.putInt(STATE_PENDING_WIDGET, pendingWidgetId);
    }

    /** Home pressed while we are already running: go back to the dashboard. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)) {
            boolean alreadyInFront = hasWindowFocus()
                    && (intent.getFlags() & Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0;
            if (openDialog != null) openDialog.dismiss();
            if (hiddenDialog != null) hiddenDialog.dismiss();
            if (editMode) setEditMode(false);
            pager.setCurrentItem(0, alreadyInFront);
        } else {
            handlePinRequest(intent);
        }
    }

    // ------------------------------------------------------------------ pin requests

    /**
     * Apps asking to add a shortcut or widget to the home screen (CONFIRM_PIN_SHORTCUT /
     * CONFIRM_PIN_APPWIDGET, Android 8+; only sent to the default home app). The tile is placed
     * at the first free spot and shown selected in edit mode, so it can be moved right away.
     */
    private void handlePinRequest(Intent intent) {
        LauncherApps.PinItemRequest req = launcherApps.getPinItemRequest(intent);
        if (req == null || !req.isValid()) return;
        if (openDialog != null) openDialog.dismiss();
        endStackEdit(); // pinned items go on the dashboard itself
        if (hiddenDialog != null) hiddenDialog.dismiss();
        if (req.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
            boolean wasEdit = editMode;
            // Edit mode first: switching it on clears the selection, placing selects the new tile.
            setEditMode(true);
            if (!actions.acceptPinnedShortcut(req)) setEditMode(wasEdit);
        } else if (req.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET) {
            AppWidgetProviderInfo info = req.getAppWidgetProviderInfo(this);
            if (info == null) return;
            if (pendingWidgetId != -1) cancelPendingWidget(pendingWidgetId);
            pendingWidgetPin = req;
            bindWidget(info);
        }
    }

    // ------------------------------------------------------------------ dashboard

    /** Widget plugins installed, updated or removed: recreate the views of plugin widgets. */
    private final BroadcastReceiver pluginReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String pkg = intent.getData() != null ? intent.getData().getSchemeSpecificPart() : null;
            if (pkg == null || !BuiltinWidgets.onPackageChanged(LauncherActivity.this, pkg)) return;
            java.util.function.Predicate<DashboardItem> plugin = item -> item.type == DashboardItem.TYPE_BUILTIN
                    && !BuiltinWidgets.isBuiltIn(item.builtin);
            dashboard.dropViews(plugin);
            for (DashboardItem it : store.getItems()) {
                StackWidgetView sv = stackView(it);
                if (sv != null) sv.dropViews(plugin);
            }
            syncDashboard();
        }
    };

    private void syncDashboard() {
        dashboard.setItems(store.getItems(), this::createItemView);
        for (DashboardItem it : store.getItems()) {
            StackWidgetView sv = stackView(it);
            if (sv != null) sv.sync();
        }
        if (stackEdit != null && stackView(stackEdit) != stackEditView) endStackEdit(); // it is gone
        updateEmptyHint();
        // Hidden screens of removed App window cards go (and the apps on them with them).
        Set<Long> appWindows = new HashSet<>();
        for (DashboardItem it : store.allItems()) {
            if (it.type == DashboardItem.TYPE_BUILTIN && BuiltinWidgets.APP_WINDOW.equals(it.builtin)) {
                appWindows.add(it.id);
            }
        }
        AppWindows.retainOnly(appWindows);
    }

    private void updateEmptyHint() {
        emptyHint.setVisibility(store.getItems().isEmpty() && !editMode ? View.VISIBLE : View.GONE);
    }

    /** The view of a stack on the dashboard, or null (not a stack, or no view yet). */
    private StackWidgetView stackView(DashboardItem item) {
        if (item == null || !item.isStack()) return null;
        View v = dashboard.viewFor(item.id);
        return v instanceof StackWidgetView ? (StackWidgetView) v : null;
    }

    /** The view of an item on the dashboard or on a stack's page, or null. */
    private View viewForItem(long id) {
        View v = dashboard.viewFor(id);
        if (v != null) return v;
        for (DashboardItem it : store.getItems()) {
            StackWidgetView sv = stackView(it);
            if (sv != null && (v = sv.viewFor(id)) != null) return v;
        }
        return null;
    }

    /** The grid being edited: the page of the stack being edited, else the dashboard. */
    private DashboardView activeGrid() {
        return stackEditView != null ? stackEditView.currentPage() : dashboard;
    }

    /** The pages of stacks: their items behave like the dashboard's. */
    private final DashboardView.Listener pageListener = new DashboardView.Listener() {
        @Override
        public void onItemChanged(DashboardItem item) {
            store.save();
        }

        @Override
        public void onItemDeleteRequested(DashboardItem item) {
            deleteItem(item);
        }

        @Override
        public void onItemSizeChanged(DashboardItem item, View view, int widthPx, int heightPx) {
            LauncherActivity.this.onItemSizeChanged(item, view, widthPx, heightPx);
        }

        @Override
        public void onSelectionChanged(DashboardItem selected) {
            if (stackEdit != null) updateItemOptionsButton(selected);
        }

        @Override
        public void onEmptyTap(int screenX, int screenY) {
            LauncherActivity.this.onEmptyTap(screenX, screenY);
        }
    };

    private View createItemView(DashboardItem item) {
        if (item.isStack()) {
            StackWidgetView sv = new StackWidgetView(this, item, this::createItemView, pageListener, () -> {
                store.save();
                if (stackEdit == item) updateToolbar(); // the move buttons depend on the page shown
            });
            sv.setAllowOverlap(prefs.isAllowOverlap());
            WidgetStyler.apply(sv, item);
            return sv;
        }
        switch (item.type) {
            case DashboardItem.TYPE_APP: {
                AppIconView v = new AppIconView(this);
                bindDashboardIcon(v, item);
                // Dashboard icons only launch. App info / uninstall live in the drawer.
                v.setOnClickListener(x -> launch(v.getEntry(), v));
                return v;
            }
            case DashboardItem.TYPE_ACTION: {
                AppIconView v = new AppIconView(this);
                bindActionTile(v, item);
                v.setOnClickListener(x -> actions.launch(item, v));
                return v;
            }
            case DashboardItem.TYPE_WIDGET: {
                AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(item.widgetId);
                if (info == null) info = rebindWidget(item);
                if (info == null) return placeholder(getString(R.string.widget_unavailable));
                View wv = widgetHost.createView(widgetContext, item.widgetId, info);
                WidgetStyler.apply(wv, item);
                return wv;
            }
            case DashboardItem.TYPE_BUILTIN: {
                BuiltinWidget bw = BuiltinWidgets.find(this, item.builtin);
                if (bw == null) return placeholder(getString(R.string.widget_unavailable));
                try {
                    View bv = bw.createView(this);
                    if (WidgetAction.applies(item, bv)) {
                        // No tap action of its own: the widget's Tap / Long press settings.
                        long id = item.id;
                        bv.setTag(R.id.widget_actions, Boolean.TRUE);
                        if (bv instanceof TapActionWidget) {
                            // Its own tap decides first (location permission), then runs this.
                            ((TapActionWidget) bv).setTapAction(() -> runWidgetAction(id, WidgetAction.K_TAP, bv));
                        } else {
                            bv.setOnClickListener(x -> runWidgetAction(id, WidgetAction.K_TAP, x));
                        }
                        bv.setOnLongClickListener(x -> runWidgetAction(id, WidgetAction.K_LONG, x));
                    }
                    WidgetStyler.apply(bv, item);
                    if (bv instanceof AppWindowView) ((AppWindowView) bv).setItemId(item.id);
                    return bv;
                } catch (RuntimeException | LinkageError e) {
                    // A broken plugin must not take the launcher down.
                    Log.w(TAG, "widget " + item.builtin + " failed", e);
                    return placeholder(getString(R.string.widget_unavailable));
                }
            }
            default:
                return placeholder("?");
        }
    }

    /** A widget's Tap or Long press action; false if it has none. */
    private boolean runWidgetAction(long itemId, String key, View source) {
        DashboardItem item = store.find(itemId);
        WidgetAction a = item != null ? WidgetAction.of(item, key) : null;
        if (a == null) return false;
        if (WidgetAction.KIND_APP.equals(a.kind)) {
            AppEntry e = repo.find(a.target);
            if (e == null) {
                // The app's launch activity changed (update): any of its drawer entries.
                for (AppEntry x : repo.getApps()) if (x.packageName().equals(a.pkg)) e = x;
            }
            launch(e, source);
        } else {
            actions.launch(a, source);
        }
        return true;
    }

    private void bindDashboardIcon(AppIconView v, DashboardItem item) {
        AppEntry e = repo.find(item.component);
        v.bind(e, item.packageName());
        v.setCustomLabel(item.customLabel);
        v.setShowLabel(item.showsLabel(prefs.isShowLabels()));
    }

    private void bindActionTile(AppIconView v, DashboardItem item) {
        Bitmap[] icons = ActionIcons.load(this, item.id);
        v.bindIcon(icons[0], item.hideBadge ? null : icons[1], item.title);
        v.setCustomLabel(item.customLabel);
        v.setShowLabel(item.showsLabel(prefs.isShowLabels()));
    }

    /** App shortcuts and action tiles have a label (with Show/Hide/custom options). */
    private static boolean hasLabel(DashboardItem item) {
        return item != null && (item.type == DashboardItem.TYPE_APP || item.type == DashboardItem.TYPE_ACTION);
    }

    private View placeholder(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(0xAAFFFFFF);
        tv.setBackgroundResource(R.drawable.bg_placeholder);
        return tv;
    }

    @Override
    public void onItemChanged(DashboardItem item) {
        StackWidgetView sv = stackView(item);
        if (sv != null) {
            // A stack got a new size: its pages too, and what no longer fits on them moves in.
            DashboardStore.fitStack(item);
            sv.sync();
        }
        store.save();
    }

    @Override
    public void onItemDeleteRequested(DashboardItem item) {
        deleteItem(item);
    }

    /** Removes an item from the dashboard or a stack page; a stack goes with everything on it. */
    private void deleteItem(DashboardItem item) {
        List<DashboardItem> gone = new ArrayList<>();
        gone.add(item);
        if (item.pages != null) for (List<DashboardItem> p : item.pages) gone.addAll(p);
        store.remove(item);
        releaseItems(gone);
        syncDashboard();
    }

    /** After items were removed: their widget ids, action icons and pinned shortcuts go. */
    private void releaseItems(List<DashboardItem> items) {
        for (DashboardItem it : items) {
            if (it.type == DashboardItem.TYPE_WIDGET) widgetHost.deleteAppWidgetId(it.widgetId);
            actions.onItemRemoved(it);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onItemSizeChanged(DashboardItem item, View view, int widthPx, int heightPx) {
        if (view instanceof AppWidgetHostView) {
            int w = Math.round(widthPx / density);
            int h = Math.round(heightPx / density);
            ((AppWidgetHostView) view).updateAppWidgetSize(new Bundle(), w, h, w, h);
        }
    }

    @Override
    public void onSelectionChanged(DashboardItem selected) {
        updateItemOptionsButton(selected);
    }

    private void updateItemOptionsButton(DashboardItem selected) {
        boolean enabled = hasLabel(selected) || (selected != null && selected.isWidget());
        setEnabled(btnItemOptions, enabled);
        setEnabled(btnToFront, selected != null);
        setEnabled(btnToBack, selected != null);
        setEnabled(btnEditStack, selected != null && selected.isStack());
    }

    private static void setEnabled(ImageButton b, boolean enabled) {
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.35f);
    }

    /** Overlap toggle: accent colour while on. */
    private void updateOverlapButton() {
        boolean on = prefs.isAllowOverlap();
        dashboard.setAllowOverlap(on);
        for (DashboardItem it : store.getItems()) {
            StackWidgetView sv = stackView(it);
            if (sv != null) sv.setAllowOverlap(on);
        }
        btnOverlap.setActivated(on);
        btnOverlap.setImageTintList(ColorStateList.valueOf(on ? getColor(R.color.accent) : Color.WHITE));
    }

    /** Bring to front / send to back for the selected item; the order is saved. */
    private void restack(boolean toFront) {
        DashboardView grid = activeGrid();
        DashboardItem sel = grid.getSelectedItem();
        if (sel == null) return;
        if (toFront) store.moveToFront(sel);
        else store.moveToBack(sel);
        grid.applyStackingOrder();
    }

    /** Label options of one dashboard app shortcut: Default / Show / Hide plus a custom text. */
    /** True while one of our dialogs is open (or Settings is being started). */
    private boolean somethingOpen() {
        return settingsStarting
                || (openDialog != null && openDialog.isShowing())
                || (hiddenDialog != null && hiddenDialog.isShowing())
                || actions.isPickerShowing();
    }

    /** Click listener that does nothing while another dialog is open. */
    private View.OnClickListener guarded(Runnable action) {
        return v -> {
            if (!somethingOpen()) action.run();
        };
    }

    private void showLabelOptions(DashboardItem item) {
        View content = getLayoutInflater().inflate(R.layout.dialog_shortcut_label, null, false);
        RadioGroup group = content.findViewById(R.id.label_mode);
        RadioButton def = content.findViewById(R.id.mode_default);
        def.setText(getString(R.string.label_default, getString(prefs.isShowLabels()
                ? R.string.label_default_shown : R.string.label_default_hidden)));
        group.check(item.labelMode == DashboardItem.LABEL_SHOW ? R.id.mode_show
                : item.labelMode == DashboardItem.LABEL_HIDE ? R.id.mode_hide : R.id.mode_default);
        TextInputLayout labelLayout =
                content.findViewById(R.id.custom_label_layout);
        EditText text = content.findViewById(R.id.custom_label);
        AppEntry e = repo.find(item.component);
        String name = item.type == DashboardItem.TYPE_ACTION ? item.title
                : e != null ? e.label : item.packageName();
        labelLayout.setPlaceholderText(name);
        if (item.customLabel != null) text.setText(item.customLabel);
        CheckBox badge = content.findViewById(R.id.show_badge);
        boolean isAction = item.type == DashboardItem.TYPE_ACTION;
        badge.setVisibility(isAction ? View.VISIBLE : View.GONE);
        if (isAction) labelLayout.setHelperText(getString(R.string.custom_label_helper_action));
        badge.setChecked(!item.hideBadge);

        openDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(name)
                .setView(content)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    int checked = group.getCheckedRadioButtonId();
                    item.labelMode = checked == R.id.mode_show ? DashboardItem.LABEL_SHOW
                            : checked == R.id.mode_hide ? DashboardItem.LABEL_HIDE
                            : DashboardItem.LABEL_DEFAULT;
                    String t = text.getText() == null ? "" : text.getText().toString().trim();
                    item.customLabel = t.isEmpty() ? null : t;
                    if (isAction) item.hideBadge = !badge.isChecked();
                    store.save();
                    View v = viewForItem(item.id);
                    if (v instanceof AppIconView) {
                        if (item.type == DashboardItem.TYPE_ACTION) bindActionTile((AppIconView) v, item);
                        else bindDashboardIcon((AppIconView) v, item);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Background, transparency, corners and text colour of one widget (live preview). */
    private void showWidgetStyle(DashboardItem item) {
        View v = viewForItem(item.id);
        if (v == null) return;
        openDialog = new WidgetStyleDialog(this, item, v, actions, store::save).show();
    }

    private void setEditMode(boolean on) {
        if (!on) endStackEdit();
        editMode = on;
        dashboard.setEditMode(on);
        pager.setUserInputEnabled(!on);
        if (on) pager.setCurrentItem(0, true);
        updateToolbar();
        indicator.animate().alpha(on ? 0f : 1f).setDuration(150).start();
        updateEmptyHint();
    }

    /** Toolbar buttons for normal mode, edit mode, and editing a stack's pages. */
    private void updateToolbar() {
        boolean stack = stackEdit != null;
        int edit = editMode ? View.VISIBLE : View.GONE;
        btnEdit.setVisibility(editMode ? View.GONE : View.VISIBLE);
        for (View b : new View[]{btnAddApp, btnAddAction, btnAddWidget, btnItemOptions, btnOverlap,
                btnToFront, btnToBack, btnDone}) {
            b.setVisibility(edit);
        }
        btnSettings.setVisibility(editMode && !stack ? View.VISIBLE : View.GONE);
        btnEditStack.setVisibility(editMode && !stack ? View.VISIBLE : View.GONE);
        for (View b : new View[]{btnPagePrev, btnPageNext, btnPageMoveUp, btnPageMoveDown, btnPageAdd, btnPageDelete}) {
            b.setVisibility(stack ? View.VISIBLE : View.GONE);
        }
        if (stack) {
            int n = stackEdit.pages.size();
            setEnabled(btnPagePrev, n > 1);
            setEnabled(btnPageNext, n > 1);
            setEnabled(btnPageDelete, n > 1);
            setEnabled(btnPageMoveUp, stackEdit.page > 0);
            setEnabled(btnPageMoveDown, stackEdit.page < n - 1);
        }
    }

    // ------------------------------------------------------------------ stacks

    /** Edits the selected stack's pages in place: the rest of the dashboard is dimmed. */
    private void startStackEdit() {
        DashboardItem sel = dashboard.getSelectedItem();
        StackWidgetView sv = stackView(sel);
        if (!editMode || sv == null) return;
        stackEdit = sel;
        stackEditView = sv;
        dashboard.setOpenItem(sel.id);
        sv.setAllowOverlap(prefs.isAllowOverlap());
        sv.setEditing(true);
        stackScrim.show(sv, this::endStackEdit);
        updateToolbar();
        updateItemOptionsButton(null);
    }

    /** Back to editing the dashboard, with the stack selected. */
    private void endStackEdit() {
        if (stackEdit == null) return;
        DashboardItem stack = stackEdit;
        StackWidgetView sv = stackEditView;
        stackEdit = null;
        stackEditView = null;
        sv.setEditing(false);
        stackScrim.show(null, null);
        dashboard.setOpenItem(-1);
        if (editMode && store.getItems().contains(stack)) dashboard.setSelected(stack.id);
        updateToolbar();
        updateItemOptionsButton(dashboard.getSelectedItem());
    }

    /** Moves the page shown one place up (-1) or down (1); it stays shown. */
    private void moveStackPage(int by) {
        if (stackEdit == null) return;
        int from = stackEdit.page;
        int to = from + by;
        if (to < 0 || to >= stackEdit.pages.size()) return;
        java.util.Collections.swap(stackEdit.pages, from, to);
        stackEdit.page = to;
        store.save();
        stackEditView.sync();
        updateToolbar();
        Toast.makeText(this, getString(R.string.stack_page, to + 1, stackEdit.pages.size()), Toast.LENGTH_SHORT).show();
    }

    /** A new empty page after the one shown, which is then shown. */
    private void addStackPage() {
        if (stackEdit == null) return;
        int at = stackEdit.page + 1;
        stackEdit.pages.add(at, new ArrayList<>());
        store.save();
        stackEditView.sync();
        stackEditView.showPage(at);
        updateToolbar();
        Toast.makeText(this, getString(R.string.stack_page, at + 1, stackEdit.pages.size()), Toast.LENGTH_SHORT).show();
    }

    /** Deletes the page shown (asks first if there is anything on it); a stack keeps one page. */
    private void deleteStackPage() {
        if (stackEdit == null || stackEdit.pages.size() < 2) return;
        DashboardItem stack = stackEdit;
        List<DashboardItem> page = stack.pages.get(stack.page);
        Runnable delete = () -> {
            if (stackEdit != stack || !stack.pages.remove(page)) return;
            stack.page = Math.max(0, stack.page - 1);
            store.save();
            releaseItems(page);
            syncDashboard();
            updateToolbar();
            updateItemOptionsButton(null);
        };
        if (page.isEmpty()) {
            delete.run();
            return;
        }
        openDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.page_delete_title)
                .setMessage(getResources().getQuantityString(R.plurals.page_delete_items, page.size(), page.size()))
                .setPositiveButton(R.string.page_delete, (d, w) -> delete.run())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        setButtonIcon(openDialog, AlertDialog.BUTTON_POSITIVE, R.drawable.ic_delete);
        tintButton(openDialog, AlertDialog.BUTTON_POSITIVE, DESTRUCTIVE_RED);
    }

    private int spanX(float px) {
        return Math.max(1, Math.min(store.getCols(), (int) Math.ceil(px / dashboard.getCellWidth() - 0.01f)));
    }

    private int spanY(float px) {
        return Math.max(1, Math.min(store.getRows(), (int) Math.ceil(px / dashboard.getCellHeight() - 0.01f)));
    }

    /** Adds an item at the first free spot (top-left, overlapping, if there is none). */
    private boolean placeItem(int type, int w, int h, String component, int widgetId, String builtin) {
        return placeItem(new DashboardItem(store.newId(), type, 0, 0, w, h, component, widgetId, builtin));
    }

    /** Moves the item to the first free spot that fits its size (else top-left) and adds it. */
    private boolean placeItem(DashboardItem item) {
        if (stackEdit != null) {
            // On the stack page shown, at most as large as the stack.
            List<DashboardItem> page = stackEdit.pages.get(stackEdit.page);
            item.w = Math.min(item.w, stackEdit.w);
            item.h = Math.min(item.h, stackEdit.h);
            int[] pos = DashboardStore.findFree(page, stackEdit.w, stackEdit.h, item.w, item.h);
            if (pos == null) pos = new int[]{0, 0};
            item.x = pos[0];
            item.y = pos[1];
            page.add(item);
            store.save();
            stackEditView.sync();
            stackEditView.currentPage().setSelected(item.id);
            return true;
        }
        // First free spot; with none left the item goes to the top-left corner, overlapping.
        int[] pos = store.findFree(item.w, item.h);
        if (pos == null) pos = new int[]{0, 0};
        item.x = pos[0];
        item.y = pos[1];
        store.add(item);
        syncDashboard();
        dashboard.setSelected(item.id);
        return true;
    }

    private void showAppPicker() {
        List<AppEntry> apps = repo.getApps();
        AppPickerAdapter a = new AppPickerAdapter(this, apps);
        openDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.add_app)
                .setAdapter(a, (d, which) -> {
                    if (!((Dialog) d).isShowing()) return; // second tap of a double tap
                    AppEntry e = a.getItem(which);
                    float tile = APP_TILE_DP * density;
                    placeItem(DashboardItem.TYPE_APP, spanX(tile), spanY(tile), e.key, -1, null);
                })
                .show();
    }

    private void showWidgetPicker() {
        // No stacks in stacks, and no Audio stack either (two vertical pagers in one another).
        WidgetPickerAdapter a = new WidgetPickerAdapter(this, widgetManager.getInstalledProviders(),
                stackEdit == null ? kind -> true
                        : kind -> !BuiltinWidgets.STACK.equals(kind) && !BuiltinWidgets.AUDIO_STACK.equals(kind));
        openDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.add_widget)
                .setAdapter(a, (d, which) -> {
                    if (!((Dialog) d).isShowing()) return; // second tap of a double tap
                    WidgetPickerAdapter.Entry e = a.getItem(which);
                    if (e.builtin != null) {
                        placeItem(DashboardItem.TYPE_BUILTIN,
                                spanX(e.builtin.defaultWidthDp() * density),
                                spanY(e.builtin.defaultHeightDp() * density),
                                null, -1, e.builtin.kind());
                    } else {
                        bindWidget(e.provider);
                    }
                })
                .show();
    }

    // ------------------------------------------------------------------ AppWidget binding

    /**
     * The widget's binding is gone (Headstart was reinstalled, e.g. with another signing key, or
     * restored from a backup): bind the same provider to a new id, if Headstart may bind widgets
     * without asking (`adb shell appwidget grantbind --package de.wischbgr.headstart`, or "Always
     * allow" in the bind dialog). The widget starts fresh: its own settings are not carried over.
     */
    private AppWidgetProviderInfo rebindWidget(DashboardItem item) {
        ComponentName provider = item.component != null ? ComponentName.unflattenFromString(item.component) : null;
        if (provider == null) return null;
        int id = widgetHost.allocateAppWidgetId();
        try {
            if (widgetManager.bindAppWidgetIdIfAllowed(id, provider)) {
                AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
                if (info != null) {
                    Log.i(TAG, "widget " + item.component + " bound again: " + item.widgetId + " -> " + id);
                    item.widgetId = id;
                    store.save();
                    return info;
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "binding " + item.component + " again failed", e);
        }
        widgetHost.deleteAppWidgetId(id);
        return null;
    }

    @SuppressWarnings("deprecation")
    private void bindWidget(AppWidgetProviderInfo info) {
        int id = widgetHost.allocateAppWidgetId();
        pendingWidgetId = id;
        if (widgetManager.bindAppWidgetIdIfAllowed(id, info.getProfile(), info.provider, null)) {
            configureOrAdd(id);
        } else {
            // Not allowed yet: the system shows its "allow this launcher to create widgets" dialog.
            Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
            try {
                startActivityForResult(intent, REQ_BIND_WIDGET);
            } catch (ActivityNotFoundException e) {
                cancelPendingWidget(id);
                Toast.makeText(this, R.string.widget_bind_failed, Toast.LENGTH_LONG).show();
            }
        }
    }

    private void configureOrAdd(int id) {
        AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
        if (info == null) {
            cancelPendingWidget(id);
            return;
        }
        if (pendingWidgetPin != null) {
            // Bound: tell the requesting app which widget id it got.
            Bundle extras = new Bundle();
            extras.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            boolean accepted = pendingWidgetPin.isValid() && pendingWidgetPin.accept(extras);
            if (!accepted) {
                pendingWidgetPin = null;
                cancelPendingWidget(id);
                return;
            }
        }
        if (info.configure != null) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE_WIDGET, null);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                Log.w(TAG, "Widget configure activity failed, adding without it", e);
            }
        }
        addWidgetItem(id, info);
    }

    private void addWidgetItem(int id, AppWidgetProviderInfo info) {
        pendingWidgetId = -1;
        if (pendingWidgetPin != null) {
            pendingWidgetPin = null;
            setEditMode(true); // before placing: placing selects the new tile
        }
        boolean ok = placeItem(DashboardItem.TYPE_WIDGET, spanX(info.minWidth), spanY(info.minHeight),
                info.provider.flattenToString(), id, null);
        if (!ok) widgetHost.deleteAppWidgetId(id);
    }

    private void cancelPendingWidget(int id) {
        if (id != -1) widgetHost.deleteAppWidgetId(id);
        pendingWidgetId = -1;
        pendingWidgetPin = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (actions.onActivityResult(requestCode, resultCode, data)) return;
        if (requestCode != REQ_BIND_WIDGET && requestCode != REQ_CONFIGURE_WIDGET) return;
        int id = data != null
                ? data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                : pendingWidgetId;
        if (resultCode != RESULT_OK) {
            cancelPendingWidget(id);
            return;
        }
        if (requestCode == REQ_BIND_WIDGET) {
            configureOrAdd(id);
        } else {
            AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
            if (info != null) addWidgetItem(id, info);
            else cancelPendingWidget(id);
        }
    }

    // ------------------------------------------------------------------ app drawer

    private void onAppsChanged() {
        updateDrawer();
        for (DashboardItem item : store.allItems()) {
            if (item.type != DashboardItem.TYPE_APP) continue;
            View v = viewForItem(item.id);
            if (v instanceof AppIconView) bindDashboardIcon((AppIconView) v, item);
        }
    }

    private void updateDrawer() {
        if (pagerW == 0 || pagerH == 0) return;
        int cols = prefs.getDrawerCols();
        int rows = prefs.getDrawerRows();
        if (cols <= 0) cols = Math.max(1, (int) ((pagerW / density - 2 * DRAWER_PAD_SIDE_DP) / DRAWER_CELL_W_DP));
        if (rows <= 0) rows = Math.max(1, (int) ((pagerH / density - DRAWER_PAD_TOP_DP - DRAWER_PAD_BOTTOM_DP) / DRAWER_CELL_H_DP));
        drawerCols = cols;
        drawerCellH = Math.round((pagerH - DRAWER_PAD_TOP_DP * density - DRAWER_PAD_BOTTOM_DP * density) / rows);
        List<AppEntry> visible = new ArrayList<>();
        List<AppEntry> hiddenApps = hiddenApps(visible);
        adapter.setData(visible, !hiddenApps.isEmpty(), cols, rows);
        // Keep every page attached. With only the neighbours kept, the dashboard was detached on the
        // second drawer page and re-attached when a scroll began there: all its widgets set up again
        // (car service, GPS, media sessions) right at the start of the swipe, which stalled it.
        int keep = Math.max(1, adapter.getItemCount() - 1);
        if (pager.getOffscreenPageLimit() != keep) pager.setOffscreenPageLimit(keep);
        indicator.setPageCount(adapter.getItemCount());
        if (hiddenDialog != null) {
            if (hiddenApps.isEmpty()) {
                hiddenDialog.dismiss();
            } else {
                hiddenDialog.setPanelStyle(prefs.getDrawerStyle());
                hiddenDialog.setApps(hiddenApps);
            }
        }
    }

    /** Splits the installed apps into hidden (returned) and visible ({@code visibleOut}), both sorted. */
    private List<AppEntry> hiddenApps(List<AppEntry> visibleOut) {
        Set<String> hidden = prefs.getHiddenApps();
        List<AppEntry> hiddenApps = new ArrayList<>();
        for (AppEntry e : repo.getApps()) {
            if (hidden.contains(e.key)) hiddenApps.add(e);
            else if (visibleOut != null) visibleOut.add(e);
        }
        return hiddenApps;
    }

    /** The "Hidden Apps" folder after the last app in the drawer. */
    private void bindHiddenFolder(AppPanelView v) {
        v.bindFolder(getString(R.string.hidden_apps_folder), getDrawable(R.drawable.ic_folder_hidden),
                hiddenApps(null).size(), prefs.getDrawerStyle());
        v.setOnClickListener(x -> showHiddenApps());
        v.setOnLongClickListener(null);
        v.setLongClickable(false);
    }

    private void showHiddenApps() {
        if (somethingOpen()) return;
        List<AppEntry> apps = hiddenApps(null);
        if (apps.isEmpty()) return;
        if (hiddenDialog != null) hiddenDialog.dismiss();
        HiddenAppsDialog dlg = new HiddenAppsDialog(this, getString(R.string.hidden_apps_folder), drawerCols,
                drawerCellH, prefs.getDrawerStyle(), new HiddenAppsDialog.Callbacks() {
            @Override
            public void onLaunch(AppEntry entry, View source) {
                launch(entry, source);
                if (hiddenDialog != null) hiddenDialog.dismiss();
            }

            @Override
            public void onLongPress(AppEntry entry, View source) {
                showAppActions(entry, source);
            }
        });
        dlg.setApps(apps);
        dlg.setOnDismissListener(() -> {
            if (hiddenDialog == dlg) hiddenDialog = null;
        });
        hiddenDialog = dlg;
        dlg.show();
    }

    private void bindDrawerPanel(AppPanelView v, AppEntry e) {
        v.bind(e, prefs.getDrawerStyle());
        v.setOnClickListener(x -> launch(e, v));
        v.setOnLongClickListener(x -> {
            showAppActions(e, v);
            return true;
        });
    }

    private void launch(AppEntry e, View source) {
        if (e == null) {
            Toast.makeText(this, R.string.app_not_installed, Toast.LENGTH_SHORT).show();
            return;
        }
        Rect bounds = new Rect();
        source.getGlobalVisibleRect(bounds);
        Bundle opts = ActivityOptions.makeClipRevealAnimation(source, 0, 0,
                source.getWidth(), source.getHeight()).toBundle();
        // An app shown in an App window card is moved out of it first.
        AppWindows.openFullScreen(e.packageName(), () -> {
            try {
                launcherApps.startMainActivity(e.component, e.user, bounds, opts);
            } catch (RuntimeException ex) {
                Log.w(TAG, "Launch failed: " + e.key, ex);
                Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showAppActions(AppEntry e, View anchor) {
        if (openDialog != null && openDialog.isShowing()) return;
        LayerDrawable icon = new LayerDrawable(new Drawable[]{new BitmapDrawable(getResources(), e.icon)});
        int size = Math.round(40 * density);
        icon.setLayerSize(0, size, size);
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(this)
                .setTitle(e.label)
                .setIcon(icon)
                .setMessage(e.packageName())
                .setNeutralButton(R.string.app_info, (d, w) -> {
                    Rect bounds = new Rect();
                    anchor.getGlobalVisibleRect(bounds);
                    try {
                        launcherApps.startAppDetailsActivity(e.component, e.user, bounds, null);
                    } catch (RuntimeException ex) {
                        Log.w(TAG, "App details failed", ex);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null);
        if (e.canUninstall()) {
            b.setPositiveButton(R.string.uninstall, (d, w) -> {
                try {
                    startActivity(new Intent(Intent.ACTION_DELETE,
                            Uri.fromParts("package", e.packageName(), null)));
                } catch (ActivityNotFoundException ex) {
                    Toast.makeText(this, R.string.uninstall_failed, Toast.LENGTH_SHORT).show();
                }
            });
        }
        openDialog = b.show();
        setButtonIcon(openDialog, AlertDialog.BUTTON_NEUTRAL, R.drawable.ic_info);
        setButtonIcon(openDialog, AlertDialog.BUTTON_POSITIVE, R.drawable.ic_delete);
        tintButton(openDialog, AlertDialog.BUTTON_POSITIVE, DESTRUCTIVE_RED);
    }

    /** Red for destructive dialog actions (same red as the GPS card's "no satellites"). */
    private static final int DESTRUCTIVE_RED = 0xFFEF5350;

    /** Colours a dialog button's text, icon and touch ripple. */
    private static void tintButton(AlertDialog dialog, int which, int color) {
        Button button = dialog.getButton(which);
        if (button == null) return;
        button.setTextColor(color);
        if (button instanceof MaterialButton) {
            MaterialButton mb = (MaterialButton) button;
            mb.setIconTint(ColorStateList.valueOf(color));
            mb.setRippleColor(ColorStateList.valueOf((color & 0x00FFFFFF) | 0x33000000));
        }
    }

    /** Puts an icon in front of a dialog button's text (Material buttons tint it like the text). */
    private static void setButtonIcon(AlertDialog dialog, int which, int iconRes) {
        Button button = dialog.getButton(which);
        if (button instanceof MaterialButton) {
            ((MaterialButton) button).setIconResource(iconRes);
        }
    }

    /** An app was really uninstalled (not updated): drop its shortcuts and widgets. */
    private void onPackageRemoved(String pkg) {
        boolean changed = false;
        for (DashboardItem item : store.allItems()) {
            if (item.type == DashboardItem.TYPE_BUILTIN || !pkg.equals(item.packageName())) continue;
            if (item.type == DashboardItem.TYPE_WIDGET) widgetHost.deleteAppWidgetId(item.widgetId);
            if (item.type == DashboardItem.TYPE_ACTION) ActionIcons.delete(this, item.id);
            store.remove(item);
            changed = true;
        }
        if (changed) syncDashboard();
    }

    // ------------------------------------------------------------------ settings & background

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (key == null) return;
        switch (key) {
            case Prefs.K_GRID_COLS:
            case Prefs.K_GRID_ROWS:
                store.setGrid(prefs.getGridCols(), prefs.getGridRows());
                dashboard.setGrid(store.getCols(), store.getRows());
                syncDashboard(); // stack pages: grids of the stacks' new sizes
                break;
            case Prefs.K_SHOW_LABELS:
                for (DashboardItem item : store.allItems()) {
                    View v = viewForItem(item.id);
                    if (v instanceof AppIconView) {
                        ((AppIconView) v).setShowLabel(item.showsLabel(prefs.isShowLabels()));
                    }
                }
                break;
            case Prefs.K_DRAWER_COLS:
            case Prefs.K_DRAWER_ROWS:
            case Prefs.K_HIDDEN:
            case Prefs.K_DRAWER_STYLE:
                updateDrawer();
                break;
            case Prefs.K_BG_MODE:
            case Prefs.K_BG_COLOR:
            case Prefs.K_BG_STAMP:
                applyBackground();
                break;
            case Prefs.K_SHOW_FPS:
                updateFpsOverlay();
                break;
            case Prefs.K_RESTORED:
                // A backup replaced layout and settings: build everything anew from them.
                recreate();
                break;
            default:
                break;
        }
    }

    /**
     * The background is the window background, drawn once by the decor view behind everything
     * (including the system bars). Pages have no background of their own, so there's no overdraw.
     */
    private void applyBackground() {
        Drawable d = null;
        if (Prefs.BG_IMAGE.equals(prefs.getBgMode())) {
            File f = Prefs.backgroundFile(this);
            if (f.exists()) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.HARDWARE;
                Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                if (bm != null) d = new CenterCropDrawable(bm);
            }
        }
        boolean system = prefs.isBgSystem();
        // The window's surface is only see-through if it is created that way: switching between
        // the system wallpaper and an own background at runtime needs a fresh window (otherwise
        // frames aren't cleared and moving content leaves trails).
        if (bgSystemApplied != null && bgSystemApplied != system) {
            recreate();
            return;
        }
        bgSystemApplied = system;
        if (system) {
            // See-through window over Android's wallpaper (static or live).
            d = new ColorDrawable(Color.TRANSPARENT);
            getWindow().setFormat(PixelFormat.TRANSLUCENT);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().setFormat(PixelFormat.OPAQUE);
        }
        if (d == null) d = new ColorDrawable(prefs.getBgColor() | Color.BLACK);
        getWindow().setBackgroundDrawable(d);
        if (system) pager.post(() -> updateWallpaperOffset(pager.getCurrentItem()));
    }

    /** Background mode the window was set up for; null until the first applyBackground. */
    private Boolean bgSystemApplied;

    /** Tells the wallpaper which page is shown (0 = dashboard … 1 = last drawer page), for parallax. */
    private void updateWallpaperOffset(float page) {
        if (!prefs.isBgSystem() || pager.getWindowToken() == null || pager.getAdapter() == null) return;
        int n = pager.getAdapter().getItemCount();
        WallpaperManager wm = WallpaperManager.getInstance(this);
        wm.setWallpaperOffsetSteps(n > 1 ? 1f / (n - 1) : 1f, 1f);
        wm.setWallpaperOffsets(pager.getWindowToken(), n > 1 ? page / (n - 1) : 0.5f, 0.5f);
    }

    /** Taps on empty dashboard space go to a live wallpaper (some react to them). */
    @Override
    public void onEmptyTap(int screenX, int screenY) {
        if (!prefs.isBgSystem() || dashboard.getWindowToken() == null) return;
        WallpaperManager.getInstance(this).sendWallpaperCommand(dashboard.getWindowToken(),
                WallpaperManager.COMMAND_TAP, screenX, screenY, 0, null);
    }

    private void updateFpsOverlay() {
        boolean show = prefs.isShowFps();
        fpsView.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            if (fpsMeter == null) fpsMeter = new FpsMeter(getWindow(), fpsView);
            fpsMeter.start();
        } else if (fpsMeter != null) {
            fpsMeter.stop();
        }
    }
}
