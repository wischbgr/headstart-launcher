# Headstart Launcher: developer notes

The full feature reference, design decisions and code layout. For the overview see the [README](../README.md).

Target: ZQ9109 head unit, Android 10, 1600×600 @ 240 dpi, ~80 Hz panel.

## Build

```sh
JAVA_HOME=/snap/android-studio/current/jbr ./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell cmd package set-home-activity de.wischbgr.headstart/.LauncherActivity
```

Or open the folder in Android Studio.

Release builds (`./gradlew :app:assembleRelease :ziqi:assembleRelease`) are signed with the key named in a
`keystore.properties` file in the project root, which git ignores (never commit it or the key):

```properties
storeFile=/path/to/release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

With it, debug builds use that key too, so test and release builds install over each other. Without it
release builds fall back to the debug key. Headstart and its plugins must be signed with the same key; Android
also refuses to update an app signed with another key, so switching keys needs an uninstall. To keep the
dashboard and settings, copy `files/` and `shared_prefs/` out of `/data/data/de.wischbgr.headstart` as root
before, and back after the install (`chown` to the new app uid, `restorecon`). Other apps' widgets lose their
binding with the uninstall: after `adb shell appwidget grantbind --package de.wischbgr.headstart` Headstart binds
them again by itself on the next start (new widget ids; the widgets' own settings start fresh). Notification
access (`cmd notification allow_listener …`), the home app (`cmd package set-home-activity …`) and the APatch
root entry (APatch drops it on uninstall) have to be set again too.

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
  With a **widget** selected, the same button opens its **look** (like Device Info's widget settings):
  background Default/None or a colour, transparency, corner radius and (Headstart's own widgets) text colour
  White / Black / a colour, plus Reset. Changes show on the dashboard right away (the dialog sits beside the
  widget, no dimming) and are saved per item (`bgColor`, `bgAlpha`, `cornerDp`, `textColor`). Headstart's
  widgets draw it themselves (`StyleableWidget`); other apps' widgets get a panel behind them and are clipped
  to its corners once a corner radius is set.
- **Stack** (built-in widget, kind `stack`, `ui/StackWidgetView`): vertical pages, swiped up/down like the Audio
  stack (wrapping around; *Page dots* setting: Right / Left / Hidden, shown on the right while the pages are edited). Every page is a `DashboardView` of
  the stack's own size in cells (same cell size as the dashboard, so items look the same), holding apps, actions,
  AppWidgets and built-in widgets placed freely. Only the page shown is visible; the others are INVISIBLE.
  - Saved in the stack's item as `"pages": [[items…], …]` (positions relative to the page) and `"page"` (the
    page shown). Ids are unique across the whole layout (`DashboardStore.allItems()`, `find(id)`); everything that
    walks all items (shortcut pins, uninstalls, App windows, backup widget ids) includes the pages.
  - Editing: in edit mode, select the stack and tap the stack button (*Edit the stack's pages*). The rest of the
    dashboard is dimmed (`StackEditScrim`; a tap on it ends the editing), the stack gets a dark backdrop and the
    page shown is edited in place with the usual handles. Add app / action / widget put new items on that page;
    the label, front/back and overlap buttons work on it too. Extra buttons: previous / next page, move page up / down
    (the page shown swaps with its neighbour and stays shown), add page (after the one shown), delete page (asks if anything is on it; a stack keeps one page). Done or Back go back to
    editing the dashboard. The dashboard stays in edit mode meanwhile (`DashboardView.setOpenItem`), so App windows
    keep their touches off.
  - No stacks in stacks, and no Audio stack in a stack (two vertical pagers in one another): the widget picker
    leaves them out there. Pin requests from apps end the stack editing and go on the dashboard.
  - Resizing a stack moves what no longer fits on its pages in, and shrinks it where it is larger than the stack
    (`DashboardStore.fitStack`). Deleting a stack deletes what is on it (widget ids, action icons, pins).
- **Add to home screen from apps** (Android 8+, only while Headstart is the default home app): apps that pin a
  shortcut (e.g. Chrome "Add to Home screen", Maps routes) or a widget (`requestPinAppWidget`) get it placed at the
  first free spot; the launcher switches to edit mode with the new tile selected so it can be moved right away.
  `PinRequestActivity` receives the request in its own task (the system starts it with CLEAR_TASK) and forwards it.
  Debug builds have `.debug.PinTestActivity` (`am start -n de.wischbgr.headstart/.debug.PinTestActivity --es what
  shortcut|widget`).
- **Head unit widgets**, replacing the stock ZQ launcher's cards. GPS is built in; the ZiQi cards (Radio, Music,
  BT music, Bluetooth, Tyre pressure) come from the separate **ZiQi plugin APK** (`ziqi/`, see *Widget plugins*),
  installed on demand and offered only where the ZiQi carService exists. Each card is a rounded panel in the drawer panel style
  and lays itself out from its size: controls below the text, or to the right on wide, low cards; header,
  subtitle and progress bar are dropped when there is no room, and long titles shrink (to 60 %) before they are cut.
  Cover art sits left of the text: as tall as the text area, at most 40 % of its width, left out below 40 dp.
  `setArt` shows covers as they come, unscaled (plugin API 6): the ZiQi cards hand over the app's own bitmap
  (Spotify's are about 640 px); on a background thread the card skips the same picture again (except while a
  track change waits for its cover). Covers from files/URIs are decoded at a power-of-two fraction covering the card.
  Cards may allow the **hero** layout (`setHeroArt(true)`; Radio, Media apps, Music and Bluetooth music do). On a card at
  least ¾ as high as wide and ≥ 200 dp it fixes the positions: label top left, texts in a fixed slot, progress and
  controls below, also without a cover (then no pill, no shadow), so the Audio stack's cards all line up. With a cover, the cover spans the top (62 % of the height), cropped from the top (only
  its bottom is cut) and its lower half fading to transparent into the panel style; the header sits in a dark pill
  on it, title and subtitle (same sizes as the normal layout: title up to 40 dp, two lines if needed; smaller only
  when the controls would not fit) in a slot of fixed height (two title lines + a subtitle line, texts at its
  bottom), so progress and controls stay put whatever the track, with a soft shadow over its lower edge, then progress and the controls centred
  below. Otherwise the normal layout.
  **Track change**: cards report a track id (`setTrackId`: Media apps app + title + artist, Music the file, BT
  title + artist); when it changes on a visible card the cover and the texts leave at once while fading away
  (260 ms; the old texts as pictures in the card's overlay), then the new texts come in the opposite way while fading
  in (320 ms) and the new cover once it has settled (it stays hidden until then, at most 2 s after the half-way
  point, then the latest step, or the current cover if none came). Apps deliver the cover in steps: Spotify sends
  no cover, its grey placeholder (480 px), then the cover (300 px), 0.6–2 s after the title. During the wait
  "no cover" is not an answer and a cover counts once it stayed 150 ms; repeats of the same picture are skipped
  (the first cover after a change always counts). Later changes fade over the shown cover (250 ms,
  `TransitionDrawable`), and "no cover" only hides it if nothing follows within 600 ms: shown as they came,
  these steps made the cover vanish for single frames or the placeholder flash up. A change during an animation (quick skipping) starts the next one from wherever the cover and
  texts are, without a jump. Parallax: the cover leads and moves the most, the title follows 45 ms later moving 70 %, the subtitle
  another 45 ms later moving 45 %. How it moves is a widget setting of Music,
  Bluetooth music and Audio (Animation; `setTrackAnimation`, `HostStyle.TRACK_*`): Flip (over the horizontal axis, default), Turn (sideways), Tumble (both axes,
  shrinking), Zoom (shrinks out, new one settles from slightly larger), Slide, Door (swings on a side hinge),
  or None (instant cover, text still fades). Media apps hands on a new track's cover even if it is the same
  picture. Without a cover only the text moves. Direction: backwards after the card's ⏮, forwards after its ⏭ (`noteSkip`, within 4 s, used up by
  the change); otherwise the direction the card's data shows (`setTrackId(id, direction)`, plugin API 7: Media apps
  looks the new track up in the app's queue; Spotify's holds the current track, then what comes next, so a track
  missing from it came from before; this also covers the steering wheel and panel buttons, which the card doesn't
  see); otherwise backwards when the new track was played before (the card keeps a history of 50 tracks both ways,
  so going back several tracks and forward again works), else forwards. A second change within 1.2 s with neither a
  press nor a direction (metadata arriving in pieces) keeps the first one's direction; a new press or direction
  always starts a new animation (quick skipping ends the running one).
  Each decision is logged (`adb logcat -s HeadstartCard`).
  While the cover turns, its clipping to the rounded outline is off: on the ZQ9109's PowerVR GPU a view clipped
  to its outline is not drawn while it has a 3D rotation (it vanished for the whole turn). The clipping comes back
  only once the cover is flat again: switched on by the 320 ms timer alone, the animation sometimes ended a frame
  later and the cover vanished for that one frame (a flicker at the end).
  Debug builds replay the animation on visible cards: `adb shell am broadcast -a
  de.wischbgr.headstart.DEBUG_TRACK_CHANGE [--ez back true]` (logs the cover's state as it runs).
  Tapping the card outside the buttons opens the app.
  - **Radio**: frequency, band (FM1–3 / AM), on/off, position in the band. Prev/next follow the factory setting
    `radio_ui_prev_next_func` (presets by default, else step or seek). ▶ / ■ enters / exits the radio source.
  - **Music** (USB/SD player): title, artist · album, track n/total, progress, cover art (from the player's
    image provider). Controls go to the player by the `android.car.action.MEDIA_CMD` broadcast.
  - **Bluetooth music**: AVRCP title/artist, phone name, cover (the BT service saves the phone's AVRCP cover
    to a file and reports its path in `state.bt.album_art`); A2DP prev / play-pause / next.
  - **Bluetooth**: connected phone, call state.
  - **GPS**: fix accuracy (±m) and satellites used/in view (Android location); speed and heading are separate
    widgets. Tap opens GPS Test
    (`com.chartcross.gpstest`), else the head unit's GPS app; it asks for the location permission first if missing.
  - **Audio** (super widget): the Radio, Music, Bluetooth music and Media apps cards stacked; swipe up/down to
    switch (wraps around, dots on the right edge). It follows the audio source: when the head unit's source
    changes, or a media app starts playing, it moves to that card; a swipe shows another one until the source
    changes again. Its look applies to all four cards.
  - **Media apps** (4th card of Audio): Headstart's media session card (`plugin.MediaSessionCardView`,
    plugin API 8, the same as the built-in **Media** widget) with the head unit added: the media session of whichever app plays (Spotify, YouTube Music,
    podcasts, …; the head unit's own players and Bluetooth are left out): app name (Spotify green, YouTube Music
    red), title, artist · album, cover, progress, prev / play-pause / next. A playing app wins, else the last one.
    Needs notification access for Headstart (`.media.MediaListenerService`, which does nothing itself; plugin
    code finds it via `HostMedia.listener()`): until then the card says so and a tap opens Android's
    Notification access page. ▶ first ends the Radio, Music or BT music source (exit_app), then plays after
    400 ms. The cover comes from the content/file URI in the session when there is one (no web URLs: no
    internet permission), else as the bitmap in it. The URI names the right cover from the first update on, while the
    bitmaps come in steps (Spotify: none, its grey placeholder, then 300 px); Spotify's provider is exported and
    gives 640 px about 1.1–1.4 s after the title. If an app's URI can't be read, the card uses its bitmaps from then on.
    Tap opens the app (its session activity). With no session ▶ opens the last used media app.
  - **Tyre pressure**: four wheels with pressure, temperature and the TPMS colours/warnings, from the
    `android.car.action.broadcast_zq_tpms` broadcast; "No TPMS data" until a receiver reports.

  Header icons are coloured: Radio orange, Music purple, Bluetooth blue (the phone turns green during a call),
  Tyre pressure cyan (red on a warning). The GPS icon and "GPS" show the state: red = no satellites or GPS off,
  orange = no fix, yellow = fix worse than ±5 m, green = ±5 m or better.

- **Driving widgets** (built in, Android location, no head unit service needed): **Speed** (km/h in a
  240° arc gauge, 0–200), **Altitude** (metres above sea level from the NMEA GGA sentence, else the GPS
  ellipsoid height; ± vertical accuracy below), **Compass** (rose that turns so the marker on top shows
  the direction of travel; wide widgets add "NE" + degrees next to it; needs ≥ 3 km/h, standing keeps the last
  heading) and **Trip** (distance and start time). Values glide instead of jumping: each new fix starts a linear
  animation from the value on screen, lasting 1.15 × the measured time between fixes, so the motion never stops
  between fixes (`SmoothValue`; angles take the short way through 0°). The views redraw each frame only while a
  value moves. All four share one GPS subscription (`LocationHub`), running while one of them is on screen.
  - **Trip** counts only fixes with ≤ 25 m accuracy while moving (≥ 3.6 km/h), and skips gaps over 10 s and
    jumps the speed can't explain, so GPS jitter while parked and time with another app in front don't add up.
    It counts only while Headstart gets fixes (another app in front: no). Tap starts a new trip; one also starts
    by itself after 120 min without moving. Saved in the `trip` preferences.
  - Every widget with a header (these four, GPS, the ZiQi cards) can hide it: edit mode → label button →
    Title: Shown / Hidden (saved per widget as `hideHeader`; the body then uses the space). Tyre pressure still
    shows a warning in its header.
  - Tap on Speed, Altitude or Compass does nothing by default (their Tap / Long press settings can add an
    action); the GPS card opens the GPS app. Any of them asks for the location permission first if missing.

- **Media** (built in, kind `media`, every device): the media session card on its own, for Spotify, YouTube
  Music, podcasts… without a ZiQi unit. The card is `plugin.MediaSessionCardView` (sessions, covers from the
  cover URI, track changes with the queue's direction, settings App / Animation / Cover / Progress); the
  built-in `widget.MediaWidgetView` only hands it Headstart's texts and icons (`Res`: resource ids, since a
  plugin's resources are not Headstart's), and ZiQi's Media apps card extends it with the unit's audio source
  (▶ ends Radio/Music/BT first; the unit's own players and Bluetooth are left out). Unlike Media apps, it also
  follows the Bluetooth audio session. Its own state (the last app) is in the `media` preferences.
- **Mobile data** (built in, offered where the device has telephony, no permission needed): reception of the
  unit's own modem: four signal bars, generation (5G / 4G+ / 4G / 3G / 2G; dimmed while there is no mobile data
  connection), operator and signal power (LTE: RSRP in dBm). Bars and dBm glide to new values. Instead it says
  No SIM, SIM locked, Airplane mode or No service. Tap opens the mobile network settings.

  Like the stock cards, prev/play/next only control their app while it is the audio source; otherwise the first
  press makes it the source (`request.app.enter_app`, which also brings up its screen). Opening Music or Radio
  from the card also switches the source.
- **Settings** (gear in the edit toolbar): dashboard grid size, show labels, drawer columns/rows,
  hidden apps, background (solid colour, image with a crop dialog, or **System & Live Wallpaper**),
  FPS/jank overlay; About: version and Source, a link to the GitHub project (opens the browser).
  **Backup** (`settings/Backup`): Backup writes one JSON file through Android's file picker (DocumentsUI; name
  `headstart-backup-<date>.json`): the dashboard (items, widget settings, styles), the settings and the images
  they use (action icons, the own background image, base64), but no running state (trip counter, last media
  app) and not the MediaTek blocker. Restore reads and checks the whole file first, asks (date, version, item
  count), then replaces images, settings and layout (the layout last: grid changes save the old one) and the
  launcher rebuilds itself (`Prefs.K_RESTORED` → `recreate()`). App widget ids are kept only if they still show
  the same widget; others are bound anew when shown (needs the bind permission; otherwise "unavailable"), and
  ids the old layout no longer uses are given back. "System & Live Wallpaper" makes the launcher window see-through over Android's wallpaper and opens
  Android's wallpaper chooser (incl. the live wallpaper picker). Page swipes set the wallpaper offsets (parallax),
  taps on empty dashboard space are sent to the wallpaper (`COMMAND_TAP`). Switching into or out of this mode
  recreates the activity: the window surface is only see-through if it is created that way.
  **Head unit** (only shown if `persist.vendor.heavy.loading.support` can be read, i.e. on the ZQ9109's
  MediaTek firmware): a switch for MediaTek's background-app blocker. With it on (firmware default) the
  firmware force-stops a non-system app whose process ended in the background and won't start its services
  until one of its activities is opened, which keeps sideloaded live wallpapers from starting. Tapping the row
  flips it with Headstart's own root if allowed (APatch → Superuser; `su -c setprop …` on a background thread,
  checked by reading the property back) and offers to reboot. Without root (su missing or denied) it copies the
  command (`su -c 'setprop persist.vendor.heavy.loading.support 0|1'`), opens Termux to paste it in and shows
  a toast. su is only ever called on that tap. The firmware only reads the property at boot, so the row notes
  a pending change until the next reboot.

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
| Head unit widgets | Radio, Music, BT music, Bluetooth, GPS, TPMS; data from carService like the stock launcher; Headstart style |
| ZiQi widgets | Separate plugin APK (code loaded into Headstart, same signing key); GPS stays built in |
| Widget look | All widgets: colour, transparency, corners, text colour (own widgets); via the label button, live preview |

## Performance notes

- Icons are rendered once to **HARDWARE bitmaps** (GPU upload at load time), and `AppIconView` draws
  bitmap + text directly (no child views).
- The background is the **window background** (one opaque layer); pages have no backgrounds (no overdraw).
  With the system wallpaper the window is translucent and the wallpaper is a second layer (a live one renders
  all the time), so that mode costs more GPU time.
- The dashboard page is one long-lived view: widgets are not recreated while paging.
- The debug overlay (Settings → Debug) uses `FrameMetrics` to measure the frames really rendered during swipes.
- A card's title and subtitle are **software layers**: the CPU draws each text once per change into a picture,
  the GPU only moves, turns and fades it. Drawn by the GPU, the unit (PowerVR GE8320) blurred the shadow of every
  glyph on its own: the first frame with a new title took 85–137 render passes (150–260 ms, the track change stood
  still), and fading a shadowed text cost an extra pass per frame.
- **No system calls while drawing**: on the unit each one (a binder call) can block the main thread 20–50 ms
  when the system is busy, e.g. with a track change. The GPS widgets ask `LocationHub`, which keeps the permission
  (once granted) and the GPS state (from the location listener); Mobile data works out its state and operator
  on each change. The same goes for the Media apps card: it keeps the playback state and metadata its
  `MediaController.Callback` delivers instead of asking the controller (one blocking call each, the metadata
  with its cover bitmap), and updates arriving together make one refresh. It used to make about five calls per
  update; Spotify sends dozens of updates on a track change, which cost the text animation 1 refresh in 5.

- **App window** (`embed/`, kind `app_window`, Android 10 + root only): another app running inside a card,
  fully usable by touch. Settings: the app (`WidgetSetting.app`, plugin API 5) and the DPI the app sees (120 up to at least 240 in steps of 8,
  default the screen's own density, 240 on the unit: lower shows more of the app, smaller, but the app has more to draw;
  at 168 Device Info scrolled at 40 fps in a card instead of 80). How it works:
  - Each card gets a hidden screen (a virtual display, flags PUBLIC | OWN_CONTENT_ONLY | DESTROY_CONTENT_ON_REMOVAL).
    Its content is drawn into a container layer under the card's `SurfaceView` (`IWindowSession.reparentDisplayContent`,
    as the platform's `ActivityView` does), and Android routes touches into it by itself (a portal input window)
    wherever Headstart's window has a tap-exclude region (`updateTapExcludeRegion`): the card's visible area minus
    views above it, none in edit mode.
  - The screens are owned by a **root helper** (`Helper`), started with `su 1000 -c "CLASSPATH=<apk> app_process …"`.
    It runs as the system user because Android 10 (`ActivityStackSupervisor.isCallerAllowedToLaunchOnDisplay`) lets
    an app open further activities on a virtual display only if the app or the system owns it. On a Headstart-owned
    display, Sygic's splash screen opening its map pushed the whole task out to the main screen. The helper hands
    its binder (`IEmbedHelper`) to Headstart through the non-exported `EmbedProvider`, accepts calls only from
    Headstart's uid, and exits when Headstart closes its stdin (so its screens, and the apps on them, end with Headstart).
  - Starting an app on a screen and moving tasks between screens go through a long-lived `su` shell (`RootShell`:
    `cmd activity start-activity --display`, `cmd activity display move-stack`). The task list comes from
    `cmd activity stack list`, read again whenever a root `logcat -b events` stream reports a task event (no polling).
  - ZiQi's own `ActivityView` can't be used: it registers a task listener that needs MANAGE_ACTIVITY_STACKS (signature)
    and would crash Headstart. The hidden-API check is passed with "double reflection" (`Hidden`), which Android 11 blocks.
  - An app is in one place only. The card starts its app the first time; opened full screen (Headstart's drawer and
    dashboard icons move it out of the card first, see `AppWindows.openFullScreen`), the card says so and a tap brings
    it back; closed (Back inside the card), a tap starts it again.
  - Speed: the app's layers must stay plain for the unit's hardware composer (MediaTek HWC). Rounded corners
    (`SurfaceView.setCornerRadius`) or the colour layer behind an opaque SurfaceView make SurfaceFlinger compose
    with the GPU: with a Google Maps card Headstart's median frame went from 12 to 32 ms (99 % janky). So the
    surface is TRANSLUCENT (no colour layer) and square; the card's corners only round its own background.
    The screen is attached again only when the display, window or surface changes.
  - Not used: an APatch module. Making Headstart a privileged app gives ACTIVITY_EMBEDDING, which only helps apps
    that declare `allowEmbedded`; the permission that would help (INTERNAL_SYSTEM_WINDOW) is signature-only.

## Layout of the code

```
de.wischbgr.headstart
├── HeadstartApp, Prefs, LauncherActivity
├── actions/   ActionCatalog (discovery), ActionController (picker, launch, pins), ActionIcons
├── model/     AppRepository (LauncherApps, icon cache), AppEntry, DashboardStore (JSON), DashboardItem
├── ui/        DashboardView (grid + edit mode), StackWidgetView (Stack), StackEditScrim, AppsPageView,
│              AppIconView, PagesAdapter, PageIndicator, FpsMeter, CenterCropDrawable, AppPickerAdapter
├── embed/     AppWindowView (App window card), AppWindows (screens, tasks), Helper (root helper, system user),
│              HelperClient, EmbedProvider, RootShell, TaskList, Hidden; aidl/…/IEmbedHelper.aidl
├── widget/    BuiltinWidget (interface), BuiltinWidgets (registry), ClockWidgetView, WidgetPickerAdapter
│              GpsWidgetView, WidgetPlugins (finds and loads plugin APKs),
│              PanelWidgetView (drawn widget base), SmoothValue, MobileWidgetView,
│              LocationHub, TripCounter, DriveWidgetView (GPS base) +
│              Speed/Altitude/Compass/TripWidgetView
└── settings/  SettingsActivity, HiddenAppsActivity, ColorPickerDialog, CropActivity, CropView

plugin-api/  de.wischbgr.headstart.plugin: PluginApi, WidgetPlugin, PluginWidget, WidgetCardView, HostStyle,
             WidgetStyle, StyleableWidget, ConfigurableWidget, WidgetSetting, WidgetSettings
ziqi/        de.wischbgr.headstart.ziqi: ZiqiPlugin, CarLink, CarKeys, CarServiceCard,
             Radio/Music/BtMusic/BtPhone/TpmsWidgetView, AudioStackView (separate APK)
```

### Adding a built-in widget

Implement `BuiltinWidget` (kind, label, default size in dp, `createView`) and add it to
`BuiltinWidgets.ALL`. The `kind` string is saved in `dashboard.json`, so keep it stable.
`isAvailable(Context)` hides a widget from the picker (e.g. without carService).

### Widget plugins

Widgets can also come from separate APKs, loaded into Headstart's process (they look and behave
like built-in ones). The interface is the `plugin-api` module (`de.wischbgr.headstart.plugin`):

- A plugin declares an activity with an intent filter for `de.wischbgr.headstart.action.WIDGET_PLUGIN` and a
  meta-data `de.wischbgr.headstart.plugin.entry` naming its `WidgetPlugin` class, which lists `PluginWidget`s.
- It depends on `plugin-api` with `compileOnly`: at runtime the API classes (and the card base view
  `WidgetCardView`, `HostStyle`) come from Headstart (parent-first class loader).
- **It must be signed with Headstart's key**; others are ignored (their code would run with Headstart's rights).
  `apiVersion()` returns the `PluginApi.VERSION` it was built with; Headstart loads plugins from
  `PluginApi.MIN_VERSION` up to its own version (4 added widget settings, 5 the app setting, 6 setArt skips repeated covers, 7 setTrackId with a direction, 8 the media session card and Covers; 3 still loads).
- Views get a context with the plugin's resources, theme and class loader, so plugin `R` ids work.
- Installing, updating or removing a plugin while Headstart runs recreates the plugin widgets; without the plugin
  they show "Widget unavailable" and come back when it is installed again (the kinds are kept in `dashboard.json`).

#### Widget settings

A widget view (built-in or plugin) that implements `ConfigurableWidget` gets its own settings in the widget menu
(edit mode → label button), above the look settings. It declares them, and Headstart draws, saves and applies them:

```java
public class ClockWidgetView extends LinearLayout implements StyleableWidget, ConfigurableWidget {
    @Override
    public List<WidgetSetting> settings() {
        return Arrays.asList(
                WidgetSetting.choice("format", "Time", new String[]{"system", "24", "12"},
                        new CharSequence[]{"System", "24 h", "12 h"}, "system"),
                WidgetSetting.onOff("seconds", "Seconds", false),
                WidgetSetting.slider("size", "Size", 50, 150, 10, 100, " %")); // not in the real clock
    }

    @Override
    public void applySettings(WidgetSettings values) {
        boolean seconds = values.isOn("seconds");
        String format = values.choice("format");
        int size = values.number("size");
        // ... update the view
    }
}
```

- Types: `onOff` (switch), `choice` (chips, keep names short; they wrap), `slider` (whole numbers, a unit after
  the value; `.decimals(1)` shows 22 as "2.2", `.offAt(value, "Off")` shows a word at one end).
- A widget that holds others (the Audio stack) lists their settings too and hands each its own with
  `WidgetSettings.with(card.settings())`.
- Values are saved **per placed widget** in `dashboard.json` (`"settings": {"seconds": true}`); only values that
  differ from the default are saved. Keys are stored: keep them stable.
- `applySettings` is called right after the view is created and after every change in the menu (live preview).
  A saved value that no longer fits (removed option, out of range) reads as the default.
- Reset in the menu resets both the look and the settings.
- Use labels from the plugin's own resources (the view's context has them). Exceptions in `settings()` or
  `applySettings()` are caught and logged; the widget then has no settings.
- `WidgetCardView` offers `setCoverShown`, `setProgressShown` (the tall cover layout keeps the bar's place
  either way, so the controls don't move) and `setTrackAnimation` for card widgets.
- `WidgetCardView.setProgress` moves the bar: every change goes from the bar's position to the new value in 250 ms,
  easing out (`DecelerateInterpolator`); a bar that just appears starts at its value. Frames are drawn only during
  the move, so with playback reported once a second the card rests about 3/4 of the time (an earlier linear glide
  over the whole interval redrew it on every frame while music played).

#### Tap and Long press

Headstart's own widgets that don't react to a tap get two more rows in the widget menu, **Tap** and **Long
press** (today: the Clock). Each opens the "Add action" picker: "None", an app ("Open …" at the top of the app's
actions; it starts like a drawer icon) or one of its shortcuts / activities / "create shortcut" results. The
pick is saved as a JSON string under the widget setting keys `tap_action` / `long_action`
(`actions.WidgetAction`: kind, package, target, label), so backups carry it. Shortcuts used there are pinned
like those of action tiles (`ActionController.updatePins` counts both) and unpinned when the widget, its action
or the menu's Reset drops them. Only a widget with an action takes touches; else they reach the dashboard behind
it as before (live wallpaper). The listeners are set when the view is created (`R.id.widget_actions` tag);
`WidgetStyler` switches clickable / long-clickable and the corner-shaped ripple with the settings.

Widgets whose tap is decided together with the setting implement `widget.TapActionWidget`: the GPS card opens a
GPS app by default (the Tap row and the picker's first row say "GPS app"); Speed, Altitude and Compass do
nothing by default ("None"). Their own tap still decides first: without the location permission a tap asks for
it, as before; then the user's action runs, else the default. With nothing to do (permission granted, no
action) Speed, Altitude and Compass don't take taps. Trip keeps its tap (reset) and gets no rows; plugin
widgets and the App window get none.

The settings of Headstart's widgets (defaults first):

| Widget | Settings |
|---|---|
| Clock | Time: System / 24 h / 12 h · Seconds · Date |
| Speed | Gauge end: 200 / 120 / 160 / 260 (tick every 20) · Gauge shown · Unit: km/h / mph |
| GPS | Big line: Accuracy / Satellites |
| Altitude | Accuracy line · Unit: m / ft |
| Compass | Text: Both / Direction / Degrees · Rose: Turns / North up (marker moves round) |
| Trip | Auto reset: 2 h / off / 1 h / 8 h without moving (one counter: the last Trip widget set wins) · Start time · Unit: km / mi |
| Mobile data | Signal: dBm / Percent (of -140..-44 dBm RSRP, else -113..-51) / Hidden · Operator |
| Music, Bluetooth music | Animation: Flip / Turn / Tumble / Zoom / Slide / Door / None · Cover · Progress |
| Radio | Tuner bar |
| Bluetooth | No phone: Full / Short (header only: "Bluetooth · No phone") |
| Audio | Cards in the stack (Radio, Music, Bluetooth music, Media apps; never none) · Follow source (off: only the first report places it) · the media settings above · App (Media apps card): Any / one installed media app (MediaBrowserService) · Tuner bar |
| Tyre pressure | Pressure: As sent / bar / psi / kPa · Temperature shown · Temp. unit: °C / °F · Low / High warning in bar (off by default; red value and header) |

The track change animation used to be one setting in Settings → Dashboard; on the first start after the change
`HeadstartApp` moves a non-default choice into the placed Music, Bluetooth music and Audio widgets.

Build and install the ZiQi plugin:

```
./gradlew :ziqi:assembleDebug
adb install -r ziqi/build/outputs/apk/debug/ziqi-debug.apk
```

### The ZiQi carService (`ziqi/…/CarLink`)

The stock apps talk to `ServiceManager.getService("car")` (`android.car.server.ICarService`) through a vendor
library. `CarLink` speaks the same binder protocol directly (registerCallback = 1, requestSync = 5,
requestOneway = 6; values with `request.dm.get_value`, changes as `callback.dm.data_changed`). It works from an
untrusted app on the unit. `adb shell dumpsys car` lists the registered clients (Headstart is one) and every
current value, e.g. `state.app.cur_source` (65536 radio, 65537 BT music, 65539 none, 65555 music).
