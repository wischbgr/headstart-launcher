# Headstart Launcher

A minimal home screen for Android head units (target: ZQ9109, Android 10, 1600×600 @ 240 dpi, ~80 Hz panel).
Draft version.

## Build

```sh
JAVA_HOME=/snap/android-studio/current/jbr ./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell cmd package set-home-activity de.wischbgr.headstart/.LauncherActivity
```

Or open the folder in Android Studio.

## Emulator (matches the head unit)

An AVD with Android 10 (API 29), 1600×600, 240 dpi, landscape. See `tools/create_avd.sh`.

## Features

- **Dashboard** (page 0): a free grid, 48×18 cells by default (changeable in settings). It holds app shortcuts,
  Android AppWidgets and built-in widgets.
- **App drawer**: swipe left. Apps are sorted alphabetically, as many grid pages as needed.
  Each app is a rounded panel with the icon on the left and the name next to it (one line, shrinks 18→13 sp
  before cutting off). Panel style: dark / light translucent or tinted by the icon's colour (Settings).
  Columns/rows are automatic (4×3 on the unit) or set in settings. Long-press an app → *App info* / *Uninstall*.
  If apps are hidden, a **Hidden Apps** folder (folder symbol, badge with the count) follows the last app. It opens a
  nearly full screen dialog with a scrolling grid of the hidden apps in the same panels; tap launches,
  long-press → *App info* / *Uninstall*, Back or a tap outside closes it.
- **Edit mode** (pencil, top right; the only button on the dashboard): add app / add widget; tap to select, drag to move,
  drag an edge or corner to resize, tap the red × to remove. Overlapping placements are rejected
  (red preview, the item jumps back) unless the **overlap toggle** (layers icon, blue while on; saved) allows them,
  e.g. to hide a widget's own padding under its neighbour. **Bring to front / Send to back** set the stacking
  order of the selected item (saved as the item order in `dashboard.json`; it also decides which item gets a tap).
  New items go to the first free spot, or to the top-left corner (overlapping) if there is none.
  **Add app action** (⚡ in the edit toolbar): pick an app, then one of its actions. These are launcher
  shortcuts (pinned while on the dashboard), "create shortcut" activities, or any exported activity we may start
  (also from packages without a launcher icon). There is a filter field. The tile shows the action icon with an app badge;
  icons are saved once to `files/actions/<id>.png`.
  The label button in the edit toolbar (enabled while an app shortcut is selected) sets that shortcut's
  label to Default (follow the global setting) / Show / Hide, plus an optional custom label for that shortcut only.
  For actions it also has "Show small app icon" (the app badge on the action icon).
- **Add to home screen from apps** (Android 8+, only while Headstart is the default home app): apps that pin a
  shortcut (e.g. Chrome "Add to Home screen", Maps routes) or a widget (`requestPinAppWidget`) get it placed at the
  first free spot; the launcher switches to edit mode with the new tile selected so it can be moved right away.
  `PinRequestActivity` receives the request in its own task (the system starts it with CLEAR_TASK) and forwards it.
  Debug builds have `.debug.PinTestActivity` (`am start -n de.wischbgr.headstart/.debug.PinTestActivity --es what
  shortcut|widget`).
- **Settings** (gear in the edit toolbar): dashboard grid size, show labels, drawer columns/rows,
  hidden apps, background (solid colour or image with a crop dialog), FPS/jank overlay.

## Design decisions (agreed 2026-12-14)

| Topic | Decision |
|---|---|
| Language / UI | Java, AndroidX Views (AppCompat, ViewPager2, RecyclerView, Material 3) |
| System bars | Kept; the background is drawn behind them, content goes inside the insets |
| Edit UX | Drag to move, 4 edges + corners resize, × badge removes; overlap blocked unless toggled on (front/back buttons) |
| Top icons | Overlay the grid (top right); only the pencil outside edit mode, settings is in the edit toolbar |
| Drawer grid | Auto from screen size, can be overridden |
| Storage | `files/dashboard.json` (atomic) + SharedPreferences `headstart.xml` |
| App actions | Long-press in the **drawer only** (dashboard long-press does nothing) |

## Performance notes

- Icons are rendered once to **HARDWARE bitmaps** (GPU upload at load time), and `AppIconView` draws
  bitmap + text directly (no child views).
- The background is the **window background** (one opaque layer); pages have no backgrounds (no overdraw).
- The dashboard page is one long-lived view: widgets are not recreated while paging.
- The debug overlay (Settings → Debug) uses `FrameMetrics` to measure the frames really rendered during swipes.

## Layout of the code

```
de.wischbgr.headstart
├── HeadstartApp, Prefs, LauncherActivity
├── actions/   ActionCatalog (discovery), ActionController (picker, launch, pins), ActionIcons
├── model/     AppRepository (LauncherApps, icon cache), AppEntry, DashboardStore (JSON), DashboardItem
├── ui/        DashboardView (grid + edit mode), AppsPageView, AppIconView, PagesAdapter,
│              PageIndicator, FpsMeter, CenterCropDrawable, AppPickerAdapter
├── widget/    BuiltinWidget (interface), BuiltinWidgets (registry), ClockWidgetView, WidgetPickerAdapter
└── settings/  SettingsActivity, HiddenAppsActivity, ColorPickerDialog, CropActivity, CropView
```

### Adding a built-in widget

Implement `BuiltinWidget` (kind, label, default size in dp, `createView`) and add it to
`BuiltinWidgets.ALL`. The `kind` string is saved in `dashboard.json`, so keep it stable.
