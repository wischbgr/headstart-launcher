package de.wischbgr.headstart.widget;

import android.animation.TimeInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * A number that glides to each new target instead of jumping. A new target starts from the value
 * shown at that moment, so a chain of GPS fixes (one per second) turns into one continuous motion:
 * with a linear interpolator and a duration a bit longer than the fix interval the value never
 * stops between fixes. Angles take the short way round (350° → 10° goes through 0°).
 * Times are animation-clock milliseconds (AnimationUtils.currentAnimationTimeMillis).
 */
final class SmoothValue {

    private final boolean angle;
    private TimeInterpolator interpolator = new LinearInterpolator();
    private boolean has;
    private float from, to;
    private long start, duration;

    SmoothValue(boolean angle) {
        this.angle = angle;
    }

    SmoothValue interpolator(TimeInterpolator i) {
        interpolator = i;
        return this;
    }

    boolean hasValue() {
        return has;
    }

    /** Animates from the current value to {@code target}; the first value is shown at once. */
    void set(float target, long durationMs, long now) {
        if (!has || durationMs <= 0) {
            from = to = angle ? norm(target) : target;
            has = true;
            duration = 0;
            return;
        }
        float cur = value(now);
        if (angle) {
            cur = norm(cur);
            float d = norm(target - cur);
            if (d > 180) d -= 360;
            from = cur;
            to = cur + d;
        } else {
            from = cur;
            to = target;
        }
        if (from == to) {
            duration = 0;
            return;
        }
        start = now;
        duration = durationMs;
    }

    /** The value to show now (angles: 0..360). */
    float value(long now) {
        float v;
        if (duration <= 0 || now >= start + duration) {
            v = to;
        } else {
            float t = Math.max(0f, (now - start) / (float) duration);
            v = from + (to - from) * interpolator.getInterpolation(t);
        }
        return angle ? norm(v) : v;
    }

    boolean animating(long now) {
        return duration > 0 && now < start + duration;
    }

    private static float norm(float a) {
        a %= 360f;
        return a < 0 ? a + 360f : a;
    }
}
