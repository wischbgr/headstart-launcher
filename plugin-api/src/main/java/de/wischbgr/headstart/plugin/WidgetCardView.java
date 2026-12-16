package de.wischbgr.headstart.plugin;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Base of the head unit widgets: a rounded panel in the drawer panel style with a header line
 * (icon + caption), a title, a subtitle, an optional progress bar, optional cover art and a row
 * of control buttons. Everything is laid out by hand from the widget size: controls below the
 * text, or to the right of it on wide, low widgets; lines that don't fit are dropped
 * (header, then subtitle, then progress). Tapping the panel outside the buttons opens the app.
 */
public class WidgetCardView extends ViewGroup implements StyleableWidget {

    private static final String TAG = "WidgetCardView";

    protected final float density;
    private final int tint;
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressFg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF progressRect = new RectF();

    private final ImageView headerIcon;
    private final TextView caption;
    private final TextView title;
    private final TextView subtitle;
    private final FadingImageView art;
    /** Dark pill behind the header while it sits on the cover (hero layout). */
    private final View headerPill;
    private final List<ImageButton> buttons = new ArrayList<>();
    private ImageButton primaryButton;

    private final GradientDrawable panelMask = new GradientDrawable();
    private final List<GradientDrawable> buttonCircles = new ArrayList<>();
    private WidgetStyle style = WidgetStyle.DEFAULT;
    /** Colour of the header icon (the card's colour unless set), and whether the caption takes it too. */
    private int headerColor;
    private boolean captionColored;

    private float progress = -1f;
    private boolean showProgress;
    /**
     * Smooth progress: every change moves the bar from where it is to the new value in
     * {@link #MOVE_MS}, easing out; frames are drawn only during the move. A bar that just
     * appears starts at its value.
     */
    private float moveFrom = -1f;
    private long moveStart;
    private static final long MOVE_MS = 250;
    private static final android.view.animation.Interpolator MOVE_EASE =
            new android.view.animation.DecelerateInterpolator();
    private ComponentName openTarget;
    private String openPackage;

    public WidgetCardView(Context context, int iconRes, int tint) {
        super(context);
        this.tint = tint;
        this.headerColor = tint;
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);

        headerIcon = new ImageView(context);
        headerIcon.setImageResource(iconRes);
        addView(headerIcon);

        caption = line(context, false);
        title = line(context, true);
        // The title may wrap to two lines (between words) when it doesn't fit on one.
        title.setSingleLine(false);
        title.setMaxLines(1);
        title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        title.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        subtitle = line(context, false);

        art = new FadingImageView(context);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setVisibility(GONE);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (heroCover) {
                    // Card corners on top; the bottom edge fades out, so no corners there.
                    float r = cornerPx();
                    outline.setRoundRect(0, 0, view.getWidth(), Math.round(view.getHeight() + r), r);
                } else {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 8 * density);
                }
            }
        });
        art.setClipToOutline(true);
        art.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) onArtResized();
        });
        art.setCameraDistance(10000 * density); // flat-looking flip, no fisheye
        title.setCameraDistance(10000 * density);
        subtitle.setCameraDistance(10000 * density);
        // Under everything: in the hero layout the header and the text lie on the cover.
        addView(art, 0);
        headerPill = new View(context);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x73000000);
        pill.setCornerRadius(999);
        headerPill.setBackground(pill);
        addView(headerPill, 1);

        // Ripple over the whole panel; the panel itself is drawn in onDraw.
        panelMask.setColor(Color.WHITE);
        setForeground(new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), null, panelMask));
        setOnClickListener(v -> openApp());
        applyStyle();
    }

    private TextView line(Context context, boolean bold) {
        TextView t = new TextView(context);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        addView(t);
        return t;
    }

    // ------------------------------------------------------------------ content

    protected void setCaption(CharSequence s) {
        setText(caption, s);
    }

    protected void setTitle(CharSequence s) {
        setText(title, s);
    }

    protected void setSubtitle(CharSequence s) {
        setText(subtitle, s);
    }

    private void setText(TextView t, CharSequence s) {
        if (s == null) s = "";
        if (!TextUtils.equals(t.getText(), s)) {
            t.setText(s);
            requestLayout(); // text sizes follow the text
        }
    }

    /**
     * Colour of the header icon, e.g. for a state (GPS fix, call); by default the card's colour.
     * With {@code caption} the header text takes it too.
     */
    protected void setHeaderColor(int color, boolean caption) {
        if (color == headerColor && caption == captionColored) return;
        headerColor = color;
        captionColored = caption;
        applyStyle();
    }

    /** Back to the card's own colour. */
    protected void resetHeaderColor() {
        setHeaderColor(tint, false);
    }

    /** 0..1, or negative to hide the bar. */
    protected void setProgress(float p) {
        boolean show = p >= 0 && progressAllowed;
        if (show != showProgress) {
            showProgress = show;
            requestLayout();
        }
        if (progress != p) {
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
            moveFrom = progress >= 0 && p >= 0 ? shownProgress(now) : -1f;
            moveStart = now;
            progress = p;
            invalidate();
        }
    }

    /** The bar's position now: on the way from moveFrom to progress, or progress. */
    private float shownProgress(long now) {
        if (moveFrom < 0 || progress < 0) return progress;
        float t = (now - moveStart) / (float) MOVE_MS;
        if (t >= 1f) {
            moveFrom = -1f;
            return progress;
        }
        return moveFrom + (progress - moveFrom) * MOVE_EASE.getInterpolation(Math.max(0f, t));
    }

    /**
     * The cover, or null. Any size: the card shrinks it in the background to the size it is shown at
     * (never larger), again when that size changes, so hand over the app's own bitmap. The same
     * picture again is ignored, except while a track change waits for its cover (since API 6).
     */
    protected void setArt(Bitmap bm) {
        int job = ++artJobs;
        Bitmap before = artOriginal;
        artOriginal = bm;
        if (bm == null) {
            newestArt.accumulateAndGet(job, Math::max);
            receiveArt(null);
            return;
        }
        boolean waiting = flipFirstHalf || awaitingArt;
        if (!waiting && bm == before) return;
        boolean dedupe = !waiting && before != null;
        int[] box = artBox();
        ART_EXEC.execute(() -> {
            // The same picture again changes nothing, and the one before it still comes.
            if (dedupe && samePicture(bm, before)) return;
            newestArt.accumulateAndGet(job, Math::max);
            Bitmap shown = shrink(bm, box[0], box[1]);
            shown.prepareToDraw(); // the GPU upload starts now, not in the frame that shows it
            post(() -> {
                if (job == newestArt.get()) receiveArt(shown);
            });
        });
    }

    /** A cover, shrunk to its place, arrives (on the main thread). */
    private void receiveArt(Bitmap bm) {
        if (flipFirstHalf) {
            pendingArt = bm; // comes in at the half-way point
            hasPendingArt = true;
            return;
        }
        if (awaitingArt) {
            // The new track's cover, after the texts came in: now it comes in too.
            awaitingArt = false;
            removeCallbacks(artTimeout);
            applyArt(bm);
            animateArtIn();
            return;
        }
        applyArt(bm);
    }

    // ------------------------------------------------------------------ cover size

    /** Shrinks covers off the main thread. */
    private static final java.util.concurrent.ExecutorService ART_EXEC =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "card-art");
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            });
    /** The cover as handed over; artBitmap is it shrunk to its place. */
    private Bitmap artOriginal;
    /** setArt calls so far; resizes so far. */
    private int artJobs, resizeJob;
    /**
     * The newest setArt that brings another picture (or none): older results are dropped, a repeat
     * of the same picture (decided on the background thread) doesn't count.
     */
    private final java.util.concurrent.atomic.AtomicInteger newestArt = new java.util.concurrent.atomic.AtomicInteger();

    /**
     * The cover's place: the cover view once laid out, else the card (later fixed by
     * onArtResized), else the screen.
     */
    private int[] artBox() {
        if (art.getWidth() > 0 && art.getHeight() > 0) return new int[]{art.getWidth(), art.getHeight()};
        if (getWidth() > 0 && getHeight() > 0) return new int[]{getWidth(), getHeight()};
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    /** Size of bm filling a w × h box (cropped, as the cover view shows it), never larger than bm. */
    private static int[] fillSize(Bitmap bm, int w, int h) {
        int bw = bm.getWidth(), bh = bm.getHeight();
        if (w <= 0 || h <= 0) return new int[]{bw, bh};
        float sc = Math.min(1f, Math.max(w / (float) bw, h / (float) bh));
        return new int[]{Math.max(1, Math.round(bw * sc)), Math.max(1, Math.round(bh * sc))};
    }

    /**
     * bm shrunk to fill w × h: halved step by step (each step averages 2 × 2 pixels, so fine detail
     * doesn't turn grainy), then scaled the rest of the way. bm itself if it is no larger.
     */
    private static Bitmap shrink(Bitmap bm, int w, int h) {
        int[] t = fillSize(bm, w, h);
        if (t[0] >= bm.getWidth() && t[1] >= bm.getHeight()) return bm;
        Bitmap cur = bm.getConfig() == Bitmap.Config.HARDWARE ? bm.copy(Bitmap.Config.ARGB_8888, false) : bm;
        if (cur == null) return bm;
        while (cur.getWidth() / 2 >= t[0] && cur.getHeight() / 2 >= t[1]) {
            cur = Bitmap.createScaledBitmap(cur, cur.getWidth() / 2, cur.getHeight() / 2, true);
        }
        if (cur.getWidth() != t[0] || cur.getHeight() != t[1]) {
            cur = Bitmap.createScaledBitmap(cur, t[0], t[1], true);
        }
        return cur;
    }

    private static boolean samePicture(Bitmap a, Bitmap b) {
        if (a == b) return true;
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return false;
        try {
            return a.sameAs(b);
        } catch (RuntimeException e) {
            return false; // e.g. a hardware bitmap
        }
    }

    /** The cover's place changed (another layout, the card resized): shrink the original again. */
    private void onArtResized() {
        Bitmap original = artOriginal;
        if (original == null || flipFirstHalf || awaitingArt || art.getWidth() <= 0 || art.getHeight() <= 0) return;
        int[] t = fillSize(original, art.getWidth(), art.getHeight());
        if (artBitmap != null && artBitmap.getWidth() == t[0] && artBitmap.getHeight() == t[1]) return;
        int aj = newestArt.get(), rj = ++resizeJob;
        int w = art.getWidth(), h = art.getHeight();
        ART_EXEC.execute(() -> {
            Bitmap shown = shrink(original, w, h);
            shown.prepareToDraw();
            post(() -> {
                if (aj == newestArt.get() && rj == resizeJob && !flipFirstHalf && !awaitingArt) applyArt(shown);
            });
        });
    }

    private void applyArt(Bitmap bm) {
        artBitmap = bm;
        boolean show = bm != null && coverAllowed;
        art.setImageBitmap(show ? bm : null);
        if (show != (art.getVisibility() == VISIBLE)) {
            art.setVisibility(show ? VISIBLE : GONE);
            requestLayout();
        }
    }

    // ------------------------------------------------------------------ track change: cover flip

    /** Out: turn to the edge while fading away; in: the new cover turns back while fading in. */
    private static final long FLIP_WAIT_MS = 900, FLIP_OUT_MS = 260, FLIP_IN_MS = 320;
    /** A ⏮/⏭ press on the card counts for the next track change within this time. */
    private static final long PRESS_WINDOW_MS = 4000;
    /** Changes this close together (metadata arriving in pieces) keep the first one's direction. */
    private static final long BURST_MS = 1200;
    private Object trackId, previousTrackId;
    private long pressAt = -PRESS_WINDOW_MS, lastChangeAt = -BURST_MS;
    private boolean pressBack;
    /** Out phase running; texts (and the cover, if it came) come in at its end. */
    private boolean flipFirstHalf;
    /** Texts are in, the cover is hidden until the new one arrives (or FLIP_WAIT_MS). */
    private boolean awaitingArt;
    private boolean flipBackwards, hasPendingArt, textsIn, artIn;
    private Bitmap pendingArt;
    private final Runnable artTimeout = this::onArtTimeout;

    private void onArtTimeout() {
        awaitingArt = false;
        animateArtIn(); // no new cover came: the current one comes back
    }

    /**
     * Identity of the current track (e.g. title + artist, or the file). When it changes while the
     * card is visible, the cover flips over to the new one (it waits up to 900 ms for a cover that
     * is still loading) and title and subtitle fade back in; without a cover only the text fades.
     * Call it before setting the new track's texts and cover. null = nothing playing (no change).
     * <p>Direction: the card's last ⏮/⏭ press (within 4 s; used up by the change it caused);
     * otherwise backwards when the new track is the one played before (⏮ on the steering wheel,
     * phone or app); otherwise forwards. A second change within 1.2 s without a new press
     * (metadata arriving in pieces) keeps that one's direction and does not restart the animation;
     * a new press always starts a new one (quick skipping).
     */
    protected void setTrackId(Object id) {
        if (id == null || id.equals(trackId)) return;
        Object before = trackId;
        Object prevSeen = previousTrackId;
        trackId = id;
        if (before == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        // A ⏮/⏭ press since the last change makes this a new change of its own, however soon
        // after the last one it comes (quick skipping): the running animation ends and a new one
        // starts in the press's direction. Only without a press is a quick second change taken as
        // the same change arriving in pieces.
        boolean freshPress = pressAt > lastChangeAt && now - pressAt < PRESS_WINDOW_MS;
        boolean burst = !freshPress && now - lastChangeAt < BURST_MS;
        lastChangeAt = now;
        String why;
        if (burst) {
            why = "burst";
            // flipBackwards stays; "before" was only a partial id, keep the real previous track
        } else {
            boolean pressed = now - pressAt < PRESS_WINDOW_MS;
            if (pressed) {
                flipBackwards = pressBack;
                pressAt = -PRESS_WINDOW_MS; // used up
                why = "press";
            } else {
                flipBackwards = id.equals(previousTrackId);
                why = flipBackwards ? "history" : "default";
            }
            previousTrackId = before;
        }
        android.util.Log.d("HeadstartCard", getClass().getSimpleName() + " track change "
                + (flipBackwards ? "back" : "forward") + " (" + why + "): [" + oneLine(before) + "] -> ["
                + oneLine(id) + "] previous [" + oneLine(prevSeen) + "] shown " + isShown());
        if (!isShown() || getWindowToken() == null) return;
        if (burst && flipRunning) return; // more of the same change: the running animation carries on
        startFlip();
    }

    /** The card's ⏮ (back = true) or ⏭ was pressed: the change it causes runs that way. */
    protected void noteSkip(boolean back) {
        Log.d("HeadstartCard", getClass().getSimpleName() + " press " + (back ? "prev" : "next"));
        pressBack = back;
        pressAt = android.os.SystemClock.uptimeMillis();
    }

    /**
     * Debug builds: plays the track-change animation with the current cover and texts, as if a
     * new track had started (no real change). Logs the cover's state while it runs.
     */
    public void debugTrackChange(boolean back) {
        if (trackId == null) trackId = "debug";
        android.graphics.drawable.Drawable d = art.getDrawable();
        Bitmap bm = d instanceof android.graphics.drawable.BitmapDrawable
                ? ((android.graphics.drawable.BitmapDrawable) d).getBitmap() : null;
        noteSkip(back);
        lastChangeAt = -BURST_MS;
        setTrackId(new Object());
        if (bm != null) postDelayed(() -> setArt(bm), 100);
        for (int ms : new int[]{120, 160, 220, 300, 420, 520, 650}) {
            postDelayed(() -> Log.d("HeadstartCard", "probe +" + ms + ": art alpha " + art.getAlpha()
                    + " rotX " + art.getRotationX() + " rotY " + art.getRotationY() + " scale " + art.getScaleX()
                    + " vis " + art.getVisibility() + " " + art.getWidth() + "x" + art.getHeight()
                    + " layer " + art.getLayerType() + " clip " + art.getClipToOutline()), ms);
        }
    }

    private static String oneLine(Object o) {
        return o == null ? "-" : String.valueOf(o).replace('\n', '|');
    }

    /** Same as {@code noteSkip(true)}. */
    protected void noteSkipBack() {
        noteSkip(true);
    }

    /**
     * Out: the old cover and texts leave (turning, shrinking or sliding, by the chosen animation)
     * while they fade away; at the half-way point the new ones come in the opposite way while
     * fading in. "dir" is -1 after ⏮, so the motion runs backwards.
     */
    /**
     * Starts the out phase at once, also while an earlier change is still animating (quick
     * skipping): the cover and texts leave from wherever they are, no jump to the end first.
     */
    private void startFlip() {
        removeCallbacks(flipHalfway);
        removeCallbacks(flipDone);
        removeCallbacks(artTimeout);
        flipRunning = true;
        flipFirstHalf = true;
        awaitingArt = false;
        textsIn = false;
        artIn = false;
        hasPendingArt = false;
        pendingArt = null;
        flipKind = trackAnimation;
        flipDir = flipBackwards ? -1f : 1f;
        boolean none = flipKind == HostStyle.TRACK_NONE;
        // While the cover turns, no clipping to its rounded outline: on the head unit's GPU a view
        // clipped to its outline is not drawn at all while it has a 3D rotation.
        art.setClipToOutline(false);
        // The old texts leave as pictures, as they are on screen now (the views get the new texts
        // right after this call and stay hidden until the half-way point).
        List<View> out = new ArrayList<>();
        for (TextView t : new TextView[]{title, subtitle}) {
            View g = addGhost(t);
            if (g != null) out.add(g);
            t.animate().cancel();
            resetTransform(t);
            t.setAlpha(0f);
        }
        art.animate().cancel();
        if (art.getVisibility() == VISIBLE && art.getAlpha() > 0.01f && !none) out.add(art);
        long outMs = none ? FLIP_OUT_MS / 2 : FLIP_OUT_MS;
        for (View v : out) {
            int layer = layerOf(v);
            animateOut(v, depth(layer), v.animate().alpha(0f).setDuration(outMs)
                    .setStartDelay(layer * STAGGER_MS)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator()));
        }
        postDelayed(flipHalfway, outMs + 2 * STAGGER_MS);
    }

    private final Runnable flipHalfway = this::onFlipHalfway;
    private final Runnable flipDone = this::onFlipDone;

    private void onFlipHalfway() {
        flipFirstHalf = false;
        removeGhosts();
        boolean none = flipKind == HostStyle.TRACK_NONE;
        for (View v : new View[]{title, subtitle}) animateIn(v, none);
        if (hasPendingArt) {
            hasPendingArt = false;
            Bitmap bm = pendingArt;
            pendingArt = null;
            applyArt(bm);
            animateArtIn();
        } else if (art.getVisibility() == VISIBLE && !none) {
            // The new cover is not there yet (Spotify sends it 0.3-0.6 s after the title): the
            // texts come in now, the cover when it arrives.
            art.setAlpha(0f);
            awaitingArt = true;
            postDelayed(artTimeout, FLIP_WAIT_MS);
        } else {
            animateArtIn();
        }
        postDelayed(flipDone, FLIP_IN_MS + 2 * STAGGER_MS);
    }

    private void animateIn(View v, boolean none) {
        int layer = layerOf(v);
        resetTransform(v);
        v.setAlpha(0f);
        if (!none) prepareIn(v, depth(layer));
        v.animate().rotationX(0).rotationY(0).scaleX(1f).scaleY(1f).translationX(0).alpha(1f)
                .setDuration(FLIP_IN_MS).setStartDelay(layer * STAGGER_MS)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    private void animateArtIn() {
        if (flipKind == HostStyle.TRACK_NONE || art.getVisibility() != VISIBLE) {
            resetTransform(art);
        } else {
            animateIn(art, false);
        }
        removeCallbacks(artInDone);
        postDelayed(artInDone, FLIP_IN_MS);
    }

    private final Runnable artInDone = this::onArtInDone;

    private void onArtInDone() {
        artIn = true;
        art.setClipToOutline(true);
        art.resetPivot();
        if (textsIn) flipRunning = false;
    }

    private void onFlipDone() {
        textsIn = true;
        title.resetPivot();
        subtitle.resetPivot();
        if (artIn) flipRunning = false;
    }

    private int flipKind;
    private float flipDir;
    private boolean flipRunning;
    private final List<View> ghosts = new ArrayList<>();

    /**
     * Parallax: the cover (layer 0) leads and moves the most, the title (1) follows a little later
     * and moves less, the subtitle (2) last and least, like layers at different depths.
     */
    private static final long STAGGER_MS = 45;

    private static float depth(int layer) {
        return layer == 0 ? 1f : layer == 1 ? 0.7f : 0.45f;
    }

    private int layerOf(View v) {
        if (v == title) return 1;
        if (v == subtitle) return 2;
        Object tag = v.getTag();
        return tag instanceof Integer ? (Integer) tag : 0; // ghosts carry their layer
    }

    /** The leaving move of the chosen animation, scaled by the layer's depth, on top of the fade. */
    private void animateOut(View v, float k, android.view.ViewPropertyAnimator a) {
        float dir = flipDir * k;
        switch (flipKind) {
            case HostStyle.TRACK_FLIP_SIDEWAYS:
                a.rotationY(-90 * dir);
                break;
            case HostStyle.TRACK_TUMBLE:
                a.rotationX(70 * dir).rotationY(-70 * dir).scaleX(1 - 0.15f * k).scaleY(1 - 0.15f * k);
                break;
            case HostStyle.TRACK_ZOOM:
                a.scaleX(1 - 0.2f * k).scaleY(1 - 0.2f * k);
                break;
            case HostStyle.TRACK_SLIDE:
                a.translationX(-v.getWidth() * 0.35f * dir);
                break;
            case HostStyle.TRACK_SWING:
                // Hinge on the left (⏮: on the right); a door still turning keeps its hinge.
                if (v.getRotationY() == 0) v.setPivotX(flipDir > 0 ? 0 : v.getWidth());
                a.rotationY(80 * dir);
                break;
            case HostStyle.TRACK_NONE:
                break;
            default: // TRACK_FLIP_OVER: around the horizontal axis, top away first
                a.rotationX(90 * dir);
                break;
        }
        a.start();
    }

    /** Start state of the arriving move: the mirror of the leaving one. */
    private void prepareIn(View v, float k) {
        float dir = flipDir * k;
        switch (flipKind) {
            case HostStyle.TRACK_FLIP_SIDEWAYS:
                v.setRotationY(90 * dir);
                break;
            case HostStyle.TRACK_TUMBLE:
                v.setRotationX(-70 * dir);
                v.setRotationY(70 * dir);
                v.setScaleX(1 - 0.15f * k);
                v.setScaleY(1 - 0.15f * k);
                break;
            case HostStyle.TRACK_ZOOM:
                v.setScaleX(1 + 0.12f * k);
                v.setScaleY(1 + 0.12f * k);
                break;
            case HostStyle.TRACK_SLIDE:
                v.setTranslationX(v.getWidth() * 0.35f * dir);
                break;
            case HostStyle.TRACK_SWING:
                v.setPivotX(flipDir > 0 ? v.getWidth() : 0); // comes in on the other hinge
                v.setRotationY(-80 * dir);
                break;
            default:
                v.setRotationX(-90 * dir);
                break;
        }
    }

    /** A picture of a text view as it is now, drawn over the card where the view is. */
    private View addGhost(TextView v) {
        if (v.getVisibility() != VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0 || v.length() == 0
                || v.getAlpha() < 0.01f) return null;
        Bitmap bm = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bm));
        ImageView g = new ImageView(getContext());
        g.setImageBitmap(bm);
        g.setTag(layerOf(v));
        g.setCameraDistance(10000 * density);
        g.measure(exactly(v.getWidth()), exactly(v.getHeight()));
        g.layout(v.getLeft(), v.getTop(), v.getRight(), v.getBottom());
        // Where the text is right now (also half-way through coming in).
        g.setAlpha(v.getAlpha());
        g.setRotationX(v.getRotationX());
        g.setRotationY(v.getRotationY());
        g.setScaleX(v.getScaleX());
        g.setScaleY(v.getScaleY());
        g.setTranslationX(v.getTranslationX());
        if (v.isPivotSet()) {
            g.setPivotX(v.getPivotX());
            g.setPivotY(v.getPivotY());
        }
        getOverlay().add(g);
        ghosts.add(g);
        return g;
    }

    private void removeGhosts() {
        for (View g : ghosts) {
            g.animate().cancel();
            getOverlay().remove(g);
        }
        ghosts.clear();
    }

    private static void resetTransform(View v) {
        v.setRotationX(0);
        v.setRotationY(0);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setTranslationX(0);
        v.setAlpha(1f);
        v.resetPivot();
    }

    /** Ends a running animation at once (new change, or the card left the screen). */
    private void finishFlip() {
        removeCallbacks(artTimeout);
        removeCallbacks(flipHalfway);
        removeCallbacks(flipDone);
        removeCallbacks(artInDone);
        boolean apply = hasPendingArt;
        Bitmap bm = pendingArt;
        awaitingArt = false;
        flipFirstHalf = false;
        flipRunning = false;
        hasPendingArt = false;
        pendingArt = null;
        if (apply) applyArt(bm);
        removeGhosts();
        for (View v : new View[]{art, title, subtitle}) {
            v.animate().cancel();
            resetTransform(v);
        }
        art.setClipToOutline(true);
    }

    @Override
    protected void onDetachedFromWindow() {
        finishFlip();
        super.onDetachedFromWindow();
    }

    /**
     * Lets the card use the "hero" layout when it is tall enough (height at least ¾ of the width
     * and 200 dp): the header at the top left, title and subtitle in a slot of fixed height, then
     * progress and controls, all in the same places whatever the texts. With cover art, the cover
     * spans the top, fading out into the panel, the header sits in a pill on it and the texts
     * over its lower edge. Cards shown in turn (the Audio stack) all allow it, so nothing moves
     * between them either.
     */
    protected void setHeroArt(boolean allowed) {
        if (heroAllowed == allowed) return;
        heroAllowed = allowed;
        requestLayout();
    }

    private boolean coverAllowed = true, progressAllowed = true;
    /** The cover last set (shown only while covers are allowed). */
    private Bitmap artBitmap;
    private int trackAnimation = HostStyle.TRACK_FLIP_OVER;

    /** Cover art shown (default) or not; without it a tall card uses the hero layout without cover. */
    protected void setCoverShown(boolean shown) {
        if (coverAllowed == shown) return;
        coverAllowed = shown;
        finishFlip();
        applyArt(artBitmap);
    }

    /** Progress bar shown when the card sets one (default) or never. */
    protected void setProgressShown(boolean shown) {
        if (progressAllowed == shown) return;
        progressAllowed = shown;
        float p = progress;
        progress = -2f; // force the update
        setProgress(p);
    }

    /** The animation on a track change, one of HostStyle.TRACK_*; default TRACK_FLIP_OVER. */
    protected void setTrackAnimation(int kind) {
        trackAnimation = kind;
    }

    /** Adds a control button; the primary one (play/pause) gets a round background. */
    protected ImageButton addButton(int iconRes, int descRes, boolean primary, Runnable action) {
        ImageButton b = new ImageButton(getContext());
        b.setImageResource(iconRes);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setContentDescription(getContext().getString(descRes));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        if (primary) buttonCircles.add(circle);
        else circle.setColor(Color.TRANSPARENT);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), circle, mask));
        b.setOnClickListener(v -> {
            try {
                action.run();
            } catch (RuntimeException e) {
                Log.w(TAG, "control failed", e);
            }
        });
        addView(b);
        buttons.add(b);
        if (primary) primaryButton = b;
        applyStyle();
        return b;
    }

    protected void setButtonIcon(ImageButton b, int iconRes) {
        Object tag = b.getTag();
        if (tag instanceof Integer && (Integer) tag == iconRes) return;
        b.setTag(iconRes);
        b.setImageResource(iconRes);
    }

    /** What a tap on the panel opens: a component, falling back to the package's launch intent. */
    protected void setOpenTarget(String pkg, String cls) {
        openPackage = pkg;
        openTarget = cls != null ? new ComponentName(pkg, cls) : null;
    }

    protected void openApp() {
        Context c = getContext();
        try {
            if (openTarget != null) {
                c.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(openTarget)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "open " + openTarget + " failed", e);
        }
        if (openPackage == null) return;
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(openPackage);
        if (launch != null) {
            try {
                c.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) {
                Log.w(TAG, "open " + openPackage + " failed", e);
            }
        }
    }

    // ------------------------------------------------------------------ panel

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyStyle(); // the drawer style may have changed
    }

    @Override
    public void setWidgetStyle(WidgetStyle style) {
        boolean headerChanged = style != null && style.hideHeader != this.style.hideHeader;
        this.style = style != null ? style : WidgetStyle.DEFAULT;
        applyStyle();
        if (headerChanged) requestLayout();
    }

    @Override
    public boolean hasHeader() {
        return true;
    }

    @Override
    public int defaultBackgroundColor() {
        return HostStyle.defaultPanelColor(tint);
    }

    private float cornerPx() {
        return style.cornerPx(defaultCornerDp(), density);
    }

    private void applyStyle() {
        panelPaint.setColor(style.backgroundColor(defaultBackgroundColor()));
        panelMask.setCornerRadius(cornerPx());
        int fg = style.textColor(0xFF);
        int fg2 = style.textColor(0xB3);
        headerIcon.setImageTintList(ColorStateList.valueOf(headerColor));
        caption.setTextColor(captionColored ? headerColor : fg2);
        title.setTextColor(fg);
        subtitle.setTextColor(fg2);
        progressBg.setColor(style.textColor(0x33));
        progressFg.setColor(style.textColor(0xE6));
        for (ImageButton b : buttons) b.setImageTintList(ColorStateList.valueOf(fg));
        for (GradientDrawable c : buttonCircles) c.setColor(style.textColor(0x33));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        rect.set(0, 0, getWidth(), getHeight());
        float r = cornerPx();
        if (panelPaint.getAlpha() > 0) canvas.drawRoundRect(rect, r, r, panelPaint);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (showProgress && progress >= 0 && progressRect.width() > 0) {
            float shown = shownProgress(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
            if (moveFrom >= 0) postInvalidateOnAnimation(); // still moving: next frame
            float pr = progressRect.height() / 2f;
            canvas.drawRoundRect(progressRect, pr, pr, progressBg);
            float right = progressRect.left + progressRect.width() * Math.min(1f, shown);
            if (right > progressRect.left) {
                canvas.drawRoundRect(progressRect.left, progressRect.top, right, progressRect.bottom, pr, pr, progressFg);
            }
        }
    }

    // ------------------------------------------------------------------ layout

    private int artL, artT, artS;
    private int textL, textR;
    private int headerTop, titleTop, subTop;
    private boolean headerShown, subShown;
    private int btnSize, btnTop, btnLeft, btnGap;

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
        if (w == 0 || h == 0) return;

        if (measureHero(w, h)) return;

        float pad = clamp(h * 0.08f, 6 * density, 14 * density);
        float innerW = w - 2 * pad;
        float innerH = h - 2 * pad;
        int n = 0;
        for (ImageButton b : buttons) if (b.getVisibility() != GONE) n++;

        // Controls: right of the text on wide, low widgets, else in a row at the bottom.
        boolean wide = n > 0 && innerW > 2.6f * innerH;
        float textBottom = pad + innerH;
        float textRight = pad + innerW;
        if (n > 0) {
            if (wide) {
                btnSize = (int) clamp(innerH * 0.62f, 28 * density, 64 * density);
                // The text keeps at least half of the width.
                btnSize = (int) Math.min(btnSize, innerW * 0.5f / (n * 1.15f));
                btnGap = (int) (btnSize * 0.15f);
                int rowW = n * btnSize + (n - 1) * btnGap;
                btnLeft = (int) (pad + innerW - rowW);
                btnTop = (int) (pad + (innerH - btnSize) / 2f);
                textRight = btnLeft - 8 * density;
            } else {
                btnSize = (int) clamp(innerH * 0.32f, 26 * density, 64 * density);
                btnSize = (int) Math.min(btnSize, innerW / (n * 1.25f));
                btnGap = (int) (btnSize * 0.25f);
                int rowW = n * btnSize + (n - 1) * btnGap;
                btnLeft = (int) (pad + (innerW - rowW) / 2f);
                btnTop = (int) (pad + innerH - btnSize);
                textBottom = btnTop - 4 * density;
            }
        }
        float textTop = pad;
        float textH = Math.max(0, textBottom - textTop);
        float textLeft = pad;

        // Cover art: a square on the left of the text, as tall as the text area but at most 40 % of
        // its width (tall cards), centred vertically; left out below 40 dp.
        float artMax = Math.min(textH, (textRight - textLeft) * 0.4f);
        if (art.getVisibility() != GONE && artMax >= 40 * density) {
            artS = (int) artMax;
            artL = (int) textLeft;
            artT = (int) (textTop + (textH - artS) / 2f);
            textLeft += artS + 10 * density;
            art.measure(exactly(artS), exactly(artS));
        } else {
            artS = 0;
            art.measure(exactly(0), exactly(0));
        }
        textL = (int) textLeft;
        textR = (int) Math.max(textLeft, textRight);
        int tw = textR - textL;

        // Text lines: title always; header, subtitle and progress only when there is room.
        headerShown = textH >= 44 * density && !style.hideHeader;
        subShown = textH >= 60 * density && subtitle.length() > 0;
        boolean prog = showProgress && textH >= 76 * density;
        float progH = prog ? 4 * density : 0;
        float wHeader = headerShown ? 0.2f : 0;
        float wSub = subShown ? 0.26f : 0;
        float sum = wHeader + 0.42f + wSub;
        float avail = textH - (prog ? progH + 8 * density : 0);
        float titlePx = Math.min(avail * 0.42f / sum * 0.82f, 40 * density);
        titlePx = Math.max(titlePx, 10 * density);
        float headerPx = Math.max(Math.min(titlePx * 0.48f, 15 * density), 10 * density);
        float subPx = Math.max(Math.min(titlePx * 0.62f, 22 * density), 10 * density);
        // Long texts shrink before they are cut: header to 75 %, subtitle to 60 %.
        int capW0 = Math.max(0, tw - (int) (headerPx * 1.15f) - (int) (5 * density));
        headerPx = fit(caption, headerPx, capW0, 0.75f, 9 * density);
        subPx = fit(subtitle, subPx, tw, 0.6f, 10 * density);
        setPx(caption, headerPx);
        setPx(subtitle, subPx);

        int iconS = (int) (headerPx * 1.15f);
        int capW = Math.max(0, tw - iconS - (int) (5 * density));
        headerIcon.measure(exactly(headerShown ? iconS : 0), exactly(headerShown ? iconS : 0));
        caption.measure(exactly(headerShown ? capW : 0), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        subtitle.measure(exactly(subShown ? tw : 0), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

        // The title gets what the other lines leave: one line, or two if it is too long.
        float gap = 4 * density;
        float others = (headerShown ? Math.max(iconS, caption.getMeasuredHeight()) + gap : 0)
                + (subShown ? subtitle.getMeasuredHeight() + gap : 0)
                + (prog ? progH + 2 * gap : 0);
        titlePx = fitTitle(titlePx, tw, textH - others);
        setPx(title, titlePx);
        if (title.getMaxLines() != titleLines) title.setMaxLines(titleLines);
        // An empty title takes no room (e.g. Bluetooth phone without a phone: header and a small line).
        title.measure(exactly(tw), title.length() == 0 ? exactly(0)
                : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

        // Vertical block: header, title, subtitle, progress; centred in the text area.
        float block = title.getMeasuredHeight();
        if (headerShown) block += Math.max(iconS, caption.getMeasuredHeight()) + gap;
        if (subShown) block += subtitle.getMeasuredHeight() + gap;
        if (prog) block += progH + 2 * gap;
        float y = textTop + Math.max(0, (textH - block) / 2f);
        headerTop = (int) y;
        if (headerShown) y += Math.max(iconS, caption.getMeasuredHeight()) + gap;
        titleTop = (int) y;
        y += title.getMeasuredHeight();
        if (subShown) {
            y += gap;
            subTop = (int) y;
            y += subtitle.getMeasuredHeight();
        }
        if (prog) {
            y += 2 * gap;
            progressRect.set(textL, y, textR, y + progH);
        } else {
            progressRect.setEmpty();
        }

        for (ImageButton b : buttons) {
            int s = b.getVisibility() == GONE ? 0 : btnSize;
            b.setPadding(s / 5, s / 5, s / 5, s / 5);
            b.measure(exactly(s), exactly(s));
        }
    }

    // ------------------------------------------------------------------ hero layout

    private boolean heroAllowed;
    /** The hero layout is in use (decided in onMeasure). */
    private boolean hero;
    /** The hero layout with a cover (fading cover, pill, text shadows). */
    private boolean heroCover;
    private int heroH;
    private int pillL, pillT, pillR, pillB;

    /** Measures the hero layout if it applies; false: use the normal one. */
    private boolean measureHero(int w, int h) {
        // Tall cards that allow it use these positions also without a cover, so the label, texts,
        // progress and controls sit in the same places on every card of a stack (Audio).
        boolean cover = art.getVisibility() != GONE;
        boolean use = heroAllowed && h >= w * 0.75f && h >= 200 * density;
        int n = 0;
        for (ImageButton b : buttons) if (b.getVisibility() != GONE) n++;
        float pad = clamp(w * 0.045f, 8 * density, 24 * density);
        int tw = (int) (w - 2 * pad);
        int hh = (int) Math.min(w, h * 0.62f);
        // The hero layout always keeps the progress bar's place, shown or not, so the controls of
        // cards with and without a bar (or with it switched off) sit at the same height.
        float progH = 4 * density;
        float gap = 4 * density;
        float minControls = n > 0 ? 40 * density : 0;

        if (use) {
            // Same text sizes as the normal layout (title up to 40 dp, header and subtitle from it);
            // the title steps down only when the controls would not fit below the text.
            use = false;
            headerShown = !style.hideHeader;
            for (float titlePx = 40 * density; titlePx >= 14 * density; titlePx -= 2 * density) {
                layoutHeroText(w, tw, pad, hh, titlePx, gap, progH);
                if (h - pad - (heroTextBottom + 8 * density) >= minControls) {
                    use = true;
                    break;
                }
            }
        }
        hero = use;
        boolean onCover = use && cover;
        if (onCover != heroCover) {
            heroCover = onCover;
            art.setHero(onCover);
            art.invalidateOutline();
            int shadow = onCover ? 0x99000000 : 0;
            float sr = onCover ? 4 * density : 0;
            title.setShadowLayer(sr, 0, onCover ? density : 0, shadow);
            subtitle.setShadowLayer(sr, 0, onCover ? density : 0, shadow);
        }
        if (!use) {
            headerPill.measure(exactly(0), exactly(0));
            return false;
        }
        heroH = cover ? hh : 0;
        art.measure(exactly(cover ? w : 0), exactly(cover ? hh : 0));
        // The dark pill behind the label is only needed on a cover.
        if (!cover) headerPill.measure(exactly(0), exactly(0));

        // Controls centred in what is left.
        float top = heroTextBottom + 8 * density, bottom = h - pad;
        if (n > 0) {
            btnSize = (int) clamp((bottom - top) * 0.8f, 26 * density, 64 * density);
            btnSize = (int) Math.min(btnSize, tw / (n * 1.3f));
            btnGap = (int) (btnSize * 0.3f);
            int rowW = n * btnSize + (n - 1) * btnGap;
            btnLeft = (w - rowW) / 2;
            btnTop = (int) (top + (bottom - top - btnSize) / 2f);
        }
        for (ImageButton b : buttons) {
            int s = b.getVisibility() == GONE ? 0 : btnSize;
            b.setPadding(s / 5, s / 5, s / 5, s / 5);
            b.measure(exactly(s), exactly(s));
        }
        return true;
    }

    /** Bottom of the text block (and progress bar) of the last layoutHeroText. */
    private float heroTextBottom;

    /**
     * Header pill, title (one or two lines) and subtitle for a title size: the block sits over the
     * cover's lower edge, mostly on its faded part, below the header pill.
     */
    private void layoutHeroText(int w, int tw, float pad, int hh, float titlePx, float gap, float progH) {
        textL = (int) pad;
        textR = (int) (w - pad);
        float headerPx = Math.max(Math.min(titlePx * 0.48f, 15 * density), 10 * density);
        float subPx = Math.max(Math.min(titlePx * 0.62f, 22 * density), 10 * density);

        // Header in a pill on the cover.
        setPx(caption, headerPx);
        int iconS = (int) (headerPx * 1.15f);
        float padX = headerPx * 0.75f, padY = headerPx * 0.4f;
        measurePaint.set(caption.getPaint());
        int capW = (int) Math.max(0, Math.min(measurePaint.measureText(caption.getText(), 0, caption.length()) + 2,
                tw * 0.7f - iconS - 2 * padX));
        headerIcon.measure(exactly(headerShown ? iconS : 0), exactly(headerShown ? iconS : 0));
        caption.measure(exactly(headerShown ? capW : 0), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int rowH = Math.max(iconS, caption.getMeasuredHeight());
        headerTop = (int) (pad + padY);
        pillL = (int) (pad - padX * 0.5f);
        pillT = (int) pad;
        pillR = (int) (pad + iconS + 5 * density + capW + padX * 0.5f);
        pillB = (int) (headerTop + rowH + padY);
        headerPill.measure(exactly(headerShown ? pillR - pillL : 0), exactly(headerShown ? pillB - pillT : 0));

        // Title and subtitle, sized like the normal layout, in a slot of fixed height: room for a
        // two-line title and a subtitle line at the nominal sizes, whatever the texts are, so the
        // progress bar and the controls below never move with the track. The texts sit at the
        // slot's bottom (a one-line title just above the subtitle).
        float titleSlot = lineHeight(title, titlePx, 2), subSlot = lineHeight(subtitle, subPx, 1);
        float slotH = titleSlot + gap + subSlot;
        float minTop = headerShown ? pillB + 6 * density : pad;
        float slotTop = Math.max(Math.max(hh - slotH * 0.8f, hh * 0.45f), minTop);
        float slotBottom = slotTop + slotH;

        subPx = fit(subtitle, subPx, tw, 0.6f, 10 * density);
        setPx(subtitle, subPx);
        subShown = subtitle.length() > 0;
        subtitle.measure(exactly(subShown ? tw : 0), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        float px = fitTitle(titlePx, tw, titleSlot);
        setPx(title, px);
        if (title.getMaxLines() != titleLines) title.setMaxLines(titleLines);
        title.measure(exactly(tw), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));

        float textBottom = slotBottom;
        if (subShown) {
            subTop = (int) (slotBottom - subtitle.getMeasuredHeight());
            textBottom = subTop - gap;
        }
        titleTop = (int) Math.max(textBottom - title.getMeasuredHeight(), slotTop);
        float y = slotBottom + 3 * gap;
        if (showProgress) progressRect.set(textL, y, textR, y + progH);
        else progressRect.setEmpty();
        heroTextBottom = y + progH;
    }

    /** Height of n lines of a text view's font at a size, as its measure would give it. */
    private float lineHeight(TextView tv, float px, int lines) {
        measurePaint.set(tv.getPaint());
        measurePaint.setTextSize(px);
        Paint.FontMetrics fm = measurePaint.getFontMetrics();
        float h = lines * (fm.descent - fm.ascent);
        if (tv.getIncludeFontPadding()) h += (fm.ascent - fm.top) + (fm.bottom - fm.descent);
        return h;
    }

    private void layoutHero() {
        art.layout(0, 0, art.getMeasuredWidth(), heroH);
        if (headerShown) {
            if (heroH > 0) headerPill.layout(pillL, pillT, pillR, pillB);
            else headerPill.layout(0, 0, 0, 0);
            int iconS = headerIcon.getMeasuredWidth();
            int capH = caption.getMeasuredHeight();
            int rowH = Math.max(iconS, capH);
            headerIcon.layout(textL, headerTop + (rowH - iconS) / 2, textL + iconS, headerTop + (rowH + iconS) / 2);
            int cx = textL + iconS + (int) (5 * density);
            caption.layout(cx, headerTop + (rowH - capH) / 2, cx + caption.getMeasuredWidth(), headerTop + (rowH + capH) / 2);
        } else {
            headerPill.layout(0, 0, 0, 0);
            headerIcon.layout(0, 0, 0, 0);
            caption.layout(0, 0, 0, 0);
        }
        title.layout(textL, titleTop, textR, titleTop + title.getMeasuredHeight());
        if (subShown) subtitle.layout(textL, subTop, textR, subTop + subtitle.getMeasuredHeight());
        else subtitle.layout(0, 0, 0, 0);
        int x = btnLeft;
        for (ImageButton btn : buttons) {
            if (btn.getVisibility() == GONE) {
                btn.layout(0, 0, 0, 0);
                continue;
            }
            btn.layout(x, btnTop, x + btnSize, btnTop + btnSize);
            x += btnSize + btnGap;
        }
    }

    /**
     * Cover art. In the hero layout its lower half fades out to transparent (own layer, alpha
     * mask) and it is cropped from the top: it fills the width and loses only its bottom, which
     * fades anyway, instead of losing top and bottom equally (CENTER_CROP).
     */
    private static final class FadingImageView extends ImageView {
        private final Paint mask = new Paint();
        private final android.graphics.Matrix matrix = new android.graphics.Matrix();
        private boolean hero;
        private int maskH = -1;

        FadingImageView(Context context) {
            super(context);
            mask.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
        }

        void setHero(boolean on) {
            if (hero == on) return;
            hero = on;
            setLayerType(on ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE, null);
            setScaleType(on ? ScaleType.MATRIX : ScaleType.CENTER_CROP);
            updateMatrix();
            invalidate();
        }

        @Override
        public void setImageBitmap(Bitmap bm) {
            super.setImageBitmap(bm);
            updateMatrix();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            updateMatrix();
        }

        /** Fill the view, centred across, anchored at the top. */
        private void updateMatrix() {
            if (!hero || getDrawable() == null || getWidth() == 0) return;
            int dw = getDrawable().getIntrinsicWidth(), dh = getDrawable().getIntrinsicHeight();
            if (dw <= 0 || dh <= 0) return;
            float sc = Math.max(getWidth() / (float) dw, getHeight() / (float) dh);
            matrix.setScale(sc, sc);
            matrix.postTranslate((getWidth() - dw * sc) / 2f, 0);
            setImageMatrix(matrix);
        }

        @Override
        public void draw(Canvas c) {
            super.draw(c);
            if (!hero) return;
            // Drawn into the view's own hardware layer (setHero), so DST_IN only fades the cover.
            int h = getHeight();
            if (h != maskH) {
                maskH = h;
                mask.setShader(new android.graphics.LinearGradient(0, h * 0.45f, 0, h,
                        0xFF000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP));
            }
            c.drawRect(0, 0, getWidth(), h, mask);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (hero) {
            layoutHero();
            return;
        }
        headerPill.layout(0, 0, 0, 0);
        if (artS > 0) art.layout(artL, artT, artL + artS, artT + artS);
        else art.layout(0, 0, 0, 0);
        if (headerShown) {
            int iconS = headerIcon.getMeasuredWidth();
            int capH = caption.getMeasuredHeight();
            int rowH = Math.max(iconS, capH);
            int iy = headerTop + (rowH - iconS) / 2;
            headerIcon.layout(textL, iy, textL + iconS, iy + iconS);
            int cx = textL + iconS + (int) (5 * density);
            int cy = headerTop + (rowH - capH) / 2;
            caption.layout(cx, cy, cx + caption.getMeasuredWidth(), cy + capH);
        } else {
            headerIcon.layout(0, 0, 0, 0);
            caption.layout(0, 0, 0, 0);
        }
        title.layout(textL, titleTop, textL + title.getMeasuredWidth(), titleTop + title.getMeasuredHeight());
        if (subShown) {
            subtitle.layout(textL, subTop, textL + subtitle.getMeasuredWidth(), subTop + subtitle.getMeasuredHeight());
        } else {
            subtitle.layout(0, 0, 0, 0);
        }
        int x = btnLeft;
        for (ImageButton btn : buttons) {
            if (btn.getVisibility() == GONE) {
                btn.layout(0, 0, 0, 0);
                continue;
            }
            btn.layout(x, btnTop, x + btnSize, btnTop + btnSize);
            x += btnSize + btnGap;
        }
    }

    private final Paint measurePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float fit(TextView t, float px, int width, float minScale, float minPx) {
        if (width <= 0 || t.length() == 0) return px;
        measurePaint.set(t.getPaint());
        measurePaint.setTextSize(px);
        float need = measurePaint.measureText(t.getText(), 0, t.length());
        if (need <= width) return px;
        return Math.max(Math.max(px * width / need * 0.98f, px * minScale), minPx);
    }

    private final android.text.TextPaint titlePaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private int titleLines = 1;

    /**
     * Title size for the given width and height: as is if it fits; a little smaller on one line;
     * else on two lines (between words, never splitting one) at the largest size that fits the
     * height; else as small as needed on one line (down to 10 dp, then it is cut).
     */
    private float fitTitle(float px, int width, float room) {
        titleLines = 1;
        CharSequence text = title.getText();
        if (width <= 0 || text.length() == 0) return px;
        titlePaint.set(title.getPaint());
        titlePaint.setTextSize(px);
        float need = titlePaint.measureText(text, 0, text.length());
        if (need <= width) return px;
        float one = px * width / need * 0.98f; // a little margin against rounding
        if (one >= px * 0.8f) return one;
        float minPx = 10 * density;
        for (float sz = px; sz > one && sz >= minPx; sz -= px * 0.05f) {
            titlePaint.setTextSize(sz);
            Paint.FontMetrics fm = titlePaint.getFontMetrics();
            if (2 * (fm.descent - fm.ascent) > room) continue;
            if (widestWord(text) > width) continue;
            android.text.StaticLayout l = android.text.StaticLayout.Builder
                    .obtain(text, 0, text.length(), titlePaint, width)
                    .setIncludePad(false)
                    .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE)
                    .setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
                    .build();
            if (l.getLineCount() <= 2) {
                titleLines = 2;
                return sz;
            }
        }
        return Math.max(one, minPx);
    }

    private float widestWord(CharSequence text) {
        float max = 0;
        int start = 0;
        int n = text.length();
        for (int i = 0; i <= n; i++) {
            if (i == n || Character.isWhitespace(text.charAt(i))) {
                if (i > start) max = Math.max(max, titlePaint.measureText(text, start, i));
                start = i + 1;
            }
        }
        return max;
    }

    private static void setPx(TextView t, float px) {
        if (Math.abs(t.getTextSize() - px) > 0.05f) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
    }

    private static int exactly(int px) {
        return MeasureSpec.makeMeasureSpec(Math.max(0, px), MeasureSpec.EXACTLY);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
