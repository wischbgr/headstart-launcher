package de.wischbgr.headstart.ziqi;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.wischbgr.headstart.plugin.ConfigurableWidget;
import de.wischbgr.headstart.plugin.StyleableWidget;
import de.wischbgr.headstart.plugin.WidgetSetting;
import de.wischbgr.headstart.plugin.WidgetSettings;
import de.wischbgr.headstart.plugin.WidgetStyle;

/**
 * "Audio" super widget: the Radio, Music, Bluetooth music and Media apps cards stacked vertically.
 * Swipe up / down to switch (wraps around). It follows the audio source: when the head unit's
 * source changes, or a media app (Spotify, …) starts playing, it moves to that card; a swipe shows
 * another card until the source changes again.
 * Settings: which cards are in the stack, following the source or not, and those of the cards
 * (animation, cover, progress, media app, tuner bar), which all cards that have them share.
 */
public class AudioStackView extends FrameLayout implements StyleableWidget, CarLink.Listener, ConfigurableWidget {

    /** Head unit source of each card; the media apps card has none (it follows media sessions). */
    private static final int[] SOURCES = {CarKeys.APP_RADIO, CarKeys.APP_MUSIC, CarKeys.APP_BT_MUSIC, -1};
    private static final int MEDIA_APPS = 3;
    /** Setting keys: each card in the stack or not; following the source. */
    private static final String[] K_CARDS = {"card_radio", "card_music", "card_bt_music", "card_media"};
    private static final String K_FOLLOW = "follow";

    /** All four cards, in the order of SOURCES. */
    private final View[] all;
    /** The cards in the stack (setting), in the same order. */
    private View[] cards;
    private final List<List<WidgetSetting>> cardSettings = new ArrayList<>();
    private boolean follow = true;
    private final float density;
    private final int touchSlop, minFling;
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private WidgetStyle style = WidgetStyle.DEFAULT;

    /** Current position in cards; fractional while dragging or animating. */
    private float pos;
    private ValueAnimator anim;
    private int lastSource = -1;

    private float downX, downY, dragStartPos;
    private boolean dragging;
    private VelocityTracker velocity;

    public AudioStackView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        ViewConfiguration vc = ViewConfiguration.get(context);
        touchSlop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity() * 4;
        MediaAppWidgetView media = new MediaAppWidgetView(context);
        media.setPlayingListener(() -> {
            if (follow) moveTo(MEDIA_APPS);
        });
        all = new View[]{new RadioWidgetView(context), new MusicWidgetView(context), new BtMusicWidgetView(context), media};
        cards = all;
        for (View c : all) {
            addView(c, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            cardSettings.add(((ConfigurableWidget) c).settings());
        }
        setWillNotDraw(false);
        applyPositions();
    }

    // ------------------------------------------------------------------ settings

    @Override
    public List<WidgetSetting> settings() {
        Context c = getContext();
        CharSequence[] names = {c.getText(R.string.builtin_radio), c.getText(R.string.builtin_music),
                c.getText(R.string.builtin_bt_music), c.getText(R.string.set_card_media)};
        List<WidgetSetting> list = new ArrayList<>();
        for (int i = 0; i < K_CARDS.length; i++) list.add(WidgetSetting.onOff(K_CARDS[i], names[i], true));
        list.add(WidgetSetting.onOff(K_FOLLOW, c.getText(R.string.set_follow), true));
        // Then the cards' own, each key once (Music, Bluetooth music and Media apps share theirs).
        Set<String> keys = new HashSet<>();
        for (WidgetSetting s : list) keys.add(s.key);
        for (int i : new int[]{1, 2, 3, 0}) { // the media cards' first, the radio's tuner bar last
            for (WidgetSetting s : cardSettings.get(i)) if (keys.add(s.key)) list.add(s);
        }
        return list;
    }

    @Override
    public void applySettings(WidgetSettings values) {
        follow = values.isOn(K_FOLLOW);
        List<View> on = new ArrayList<>();
        for (int i = 0; i < all.length; i++) {
            ((ConfigurableWidget) all[i]).applySettings(values.with(cardSettings.get(i)));
            if (values.isOn(K_CARDS[i])) on.add(all[i]);
        }
        if (on.isEmpty()) on.add(all[MEDIA_APPS]); // never an empty stack
        View shown = cards[Math.round(pos) % cards.length];
        View[] next = on.toArray(new View[0]);
        if (java.util.Arrays.equals(next, cards)) return;
        cards = next;
        for (View c : all) if (!on.contains(c)) c.setVisibility(GONE);
        int keep = on.indexOf(shown);
        if (anim != null) anim.cancel();
        setPos(keep >= 0 ? keep : 0);
    }

    /** Index in the stack of the card with this index in {@link #all}, or -1 if it is left out. */
    private int indexOf(int allIndex) {
        for (int i = 0; i < cards.length; i++) if (cards[i] == all[allIndex]) return i;
        return -1;
    }

    // ------------------------------------------------------------------ source

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastSource = -1;
        if (CarLink.get().isAvailable()) CarLink.get().addListener(this, CarKeys.CUR_SOURCE, CarLink.TYPE_INT);
    }

    @Override
    protected void onDetachedFromWindow() {
        CarLink.get().removeListener(this);
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    public void onCarData(String key, Object value) {
        int source = value instanceof Integer ? (Integer) value : 0;
        boolean first = lastSource == -1;
        if (source == lastSource) return;
        lastSource = source;
        // Not following: only the first report places the stack (on the playing source).
        if (!follow && !first) return;
        for (int i = 0; i < SOURCES.length; i++) {
            if (SOURCES[i] != source) continue;
            int k = indexOf(i);
            if (k < 0) return;
            if (first) setPos(k);
            else moveTo(i);
            return;
        }
    }

    /** Shows the card with index i in {@link #all}: at once while hidden, else animated (not while the user drags). */
    private void moveTo(int allIndex) {
        int i = indexOf(allIndex);
        if (i < 0) return;
        if (!isShown()) setPos(i);
        else if (!dragging) animateTo(nearest(i));
    }

    /** Index i or i ± n, whichever is closest to the current position (short way round). */
    private float nearest(int i) {
        int n = cards.length;
        float best = i;
        for (int k = -1; k <= 1; k++) if (Math.abs(i + k * n - pos) < Math.abs(best - pos)) best = i + k * n;
        return best;
    }

    // ------------------------------------------------------------------ positions

    private void setPos(float p) {
        int n = cards.length;
        pos = ((p % n) + n) % n;
        applyPositions();
    }

    private void applyPositions() {
        int n = cards.length;
        float h = getHeight();
        for (int i = 0; i < n; i++) {
            float d = i - pos;
            // Wrap into (-n/2, n/2] so the neighbour across the end slides in from the right side.
            while (d > n / 2f) d -= n;
            while (d <= -n / 2f) d += n;
            View c = cards[i];
            boolean visible = Math.abs(d) < 1f;
            c.setVisibility(visible ? VISIBLE : INVISIBLE);
            c.setTranslationY(d * h);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        applyPositions();
    }

    private void animateTo(float target) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, target);
        anim.setDuration(Math.min(320, (long) (220 * Math.max(0.5f, Math.abs(target - pos)))));
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            pos = (float) a.getAnimatedValue();
            applyPositions();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (anim == animation) setPos(Math.round(pos));
            }
        });
        anim.start();
    }

    // ------------------------------------------------------------------ swipe

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (cards.length < 2) return false; // one card: nothing to swipe to
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragging = false;
                trackVelocity(e, true);
                break;
            case MotionEvent.ACTION_MOVE:
                trackVelocity(e, false);
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;
                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.2f) {
                    startDrag(e);
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                recycleVelocity();
                break;
            default:
                break;
        }
        return false;
    }

    private void startDrag(MotionEvent e) {
        dragging = true;
        downY = e.getY();
        if (anim != null) anim.cancel();
        dragStartPos = Math.round(pos);
        pos = dragStartPos + (pos - Math.round(pos));
        ViewParent p = getParent();
        if (p != null) p.requestDisallowInterceptTouchEvent(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (cards.length < 2) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Nothing under the finger took the touch (e.g. the panel's edge): we may still drag.
                downX = e.getX();
                downY = e.getY();
                trackVelocity(e, true);
                return true;
            case MotionEvent.ACTION_MOVE:
                trackVelocity(e, false);
                if (!dragging) {
                    float dx = e.getX() - downX;
                    float dy = e.getY() - downY;
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.2f) startDrag(e);
                    else return true;
                }
                float h = Math.max(1, getHeight());
                // Finger up = next card (it comes in from below).
                pos = dragStartPos - (e.getY() - downY) / h;
                pos = Math.max(dragStartPos - 1, Math.min(dragStartPos + 1, pos));
                applyPositions();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    trackVelocity(e, false);
                    float vy = 0;
                    if (velocity != null) {
                        velocity.computeCurrentVelocity(1000);
                        vy = velocity.getYVelocity();
                    }
                    float target;
                    if (Math.abs(vy) > minFling) target = dragStartPos + (vy < 0 ? 1 : -1);
                    else target = Math.round(pos);
                    dragging = false;
                    animateTo(target);
                }
                recycleVelocity();
                return true;
            default:
                return true;
        }
    }

    private void trackVelocity(MotionEvent e, boolean reset) {
        if (velocity == null) velocity = VelocityTracker.obtain();
        else if (reset) velocity.clear();
        velocity.addMovement(e);
    }

    private void recycleVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    // ------------------------------------------------------------------ dots

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        int n = cards.length;
        if (n < 2) return;
        float r = 2.5f * density;
        float gap = 9 * density;
        float x = getWidth() - 7 * density;
        float y0 = getHeight() / 2f - gap * (n - 1) / 2f;
        float p = ((pos % n) + n) % n;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(i - p);
            d = Math.min(d, n - d);
            float on = Math.max(0, 1 - d);
            dotPaint.setColor(style.textColor(Math.round(0x50 + (0xE6 - 0x50) * on)));
            canvas.drawCircle(x, y0 + i * gap, r * (1 + 0.3f * on), dotPaint);
        }
    }

    // ------------------------------------------------------------------ style

    @Override
    public void setWidgetStyle(WidgetStyle style) {
        this.style = style != null ? style : WidgetStyle.DEFAULT;
        for (View c : all) ((StyleableWidget) c).setWidgetStyle(this.style);
        invalidate();
    }

    @Override
    public boolean hasHeader() {
        return true;
    }

    @Override
    public int defaultBackgroundColor() {
        return ((StyleableWidget) all[0]).defaultBackgroundColor();
    }
}
