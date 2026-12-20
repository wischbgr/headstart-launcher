# Headstart Launcher

**A fast, minimal home screen for Android car head units.**
Built for wide 1600×600 screens: big touch targets, live driving data and one media card for every audio source.

![Headstart on a ZQ9109 head unit](docs/images/dashboard.png)

## Highlights

### 🧩 A dashboard you lay out yourself
Put apps, app actions, Android widgets and Headstart's own widgets anywhere on a free grid.
Drag to move, pull an edge to resize, layer them, and give every widget its own background,
transparency, corners and text colour. Widgets have settings of their own too: units, gauge range,
which cards the Audio stack holds, tyre pressure warnings and more.

A **Stack** holds pages you swipe up and down, and each page is a small free grid of its own: put several
widgets, apps and actions on it, just like on the dashboard. Edit its pages in place from edit mode.

![Edit mode with the widget look dialog](docs/images/edit.png)

### 🎵 One card for all your music
The **Media** card shows any media app (Spotify, YouTube Music, podcasts…) on every device: it follows
whatever plays, or one app you choose. On ZiQi head units the **Audio** card stacks Radio, USB music,
Bluetooth music and the media apps, and switches to whatever starts playing.

<img src="docs/images/track-change.gif" alt="Skipping a track: the Door animation, recorded on the head unit" width="300" align="right">

- Cover art across the top of tall cards, fading into the panel
- Animated track changes: choose **Flip, Turn, Tumble, Zoom, Slide** or **Door** (shown here) per widget, with parallax between cover and text
- Prev / play / next control the head unit's audio source correctly; ▶ takes over from the radio

<br clear="right">

### 🚗 Driving widgets that glide
**Speed**, **Altitude**, **Heading** and **Trip** from the GPS. The values glide smoothly between fixes
instead of jumping once a second. The trip counter ignores GPS jitter while parked and restarts by itself
after a long stop.

<img src="docs/images/driving.gif" alt="Speed and heading gliding between GPS fixes" width="296">

There is also a **Mobile data** signal card, a **GPS** status card and a big **Clock**. A tap or long press on
the Clock and the GPS widgets can start any app or app shortcut you choose in its settings.

### 🗺️ Any app inside a card
The **App window** card runs another app right on the dashboard, fully usable by touch: a live navigation map
next to your music, for example. Pick the app in the card's settings. Android 10 only, and it needs root
(APatch, Magisk…: allow Headstart as a superuser app).

### 🗂️ App drawer with large tiles
Swipe left for your apps: alphabetical pages of large tiles that are easy to hit while driving.
Hide apps you never use; they go into a folder at the end.

![App drawer](docs/images/drawer.png)

### 📻 Head unit integration (ZiQi plugin)
On ZQ9109-style units, an optional plugin adds cards that talk to the unit's car service:
**Radio**, **USB music**, **Bluetooth music** and **phone**, and **tyre pressure**. It is offered only where that
service exists.

### And also
- Background: solid colour, your own image (with cropping), or the system wallpaper, including **live wallpapers**
- Apps can pin shortcuts and widgets to it (Chrome *Add to Home screen*, Maps routes…)
- Smooth at 80–120 Hz, with an optional FPS overlay
- No internet permission: it doesn't need one

## Install

Requirements: Android 10 or newer. It is designed for landscape head units around 1600×600, but runs on any device.

Download the APKs from the [latest release](https://github.com/wischbgr/headstart-launcher/releases/latest):
`headstart-<version>.apk`, and on ZiQi head units also `headstart-ziqi-plugin-<version>.apk` (the plugin only
loads into a Headstart signed with the same key, so take both from the same release). Install them, then pick
Headstart as the home app.

Or build it yourself:

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r ziqi/build/outputs/apk/debug/ziqi-debug.apk   # optional: head unit cards
adb shell cmd package set-home-activity de.wischbgr.headstart/.LauncherActivity
```

Or open the folder in Android Studio. For the media card, allow Headstart *Notification access* when it asks.
Android needs this for media playback info.

## For developers

Widgets can come from separate plugin APKs; the ZiQi cards are one. See
**[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)** for the full feature reference, design decisions, code layout
and how to write a widget plugin.

## License

[MIT](LICENSE)
