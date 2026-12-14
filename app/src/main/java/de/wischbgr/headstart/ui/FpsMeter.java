package de.wischbgr.headstart.ui;

import android.os.Handler;
import android.os.HandlerThread;
import android.view.FrameMetrics;
import android.view.Window;
import android.widget.TextView;

import java.util.Locale;

/**
 * Debug overlay: measures the frames this window really renders (FrameMetrics), so a swipe
 * shows whether it hits the panel's refresh rate.
 *
 * <p>Frames are grouped into "bursts" (no gap longer than 100 ms). For each burst of at least
 * 5 frames it shows the fps, the number of janky frames (render time longer than one vsync
 * interval) and the slowest frame. Idle time renders nothing, so it doesn't count.
 */
public final class FpsMeter implements Window.OnFrameMetricsAvailableListener {

    private static final long BURST_GAP_NS = 100_000_000L;
    private static final long REPORT_NS = 500_000_000L;

    private final Window window;
    private final TextView label;
    private final float refreshRate;
    private final long frameNs;
    private HandlerThread thread;

    // Accessed only on the metrics thread.
    private long firstVsync = -1;
    private long lastVsync = -1;
    private int frames;
    private int jank;
    private long maxNs;

    @SuppressWarnings("deprecation")
    public FpsMeter(Window window, TextView label) {
        this.window = window;
        this.label = label;
        this.refreshRate = window.getWindowManager().getDefaultDisplay().getRefreshRate();
        this.frameNs = (long) (1_000_000_000L / Math.max(refreshRate, 1f));
    }

    public void start() {
        if (thread != null) return;
        thread = new HandlerThread("fps-meter");
        thread.start();
        window.addOnFrameMetricsAvailableListener(this, new Handler(thread.getLooper()));
        label.setText(String.format(Locale.US, "panel %.0f Hz · swipe to measure", refreshRate));
    }

    public void stop() {
        if (thread == null) return;
        window.removeOnFrameMetricsAvailableListener(this);
        thread.quitSafely();
        thread = null;
    }

    @Override
    public void onFrameMetricsAvailable(Window w, FrameMetrics m, int dropCount) {
        long vsync = m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP);
        long total = m.getMetric(FrameMetrics.TOTAL_DURATION);
        if (lastVsync < 0 || vsync - lastVsync > BURST_GAP_NS) {
            report();
            firstVsync = vsync;
            frames = 0;
            jank = 0;
            maxNs = 0;
        }
        lastVsync = vsync;
        frames++;
        if (total > frameNs) jank++;
        maxNs = Math.max(maxNs, total);
        if (vsync - firstVsync >= REPORT_NS) {
            report();
            firstVsync = vsync;
            frames = 1;
            jank = 0;
            maxNs = 0;
        }
    }

    private void report() {
        if (frames < 5 || lastVsync <= firstVsync) return;
        double fps = (frames - 1) * 1e9 / (lastVsync - firstVsync);
        final String text = String.format(Locale.US,
                "panel %.0f Hz · %.1f fps · jank %d/%d · max %.1f ms",
                refreshRate, fps, jank, frames, maxNs / 1e6);
        label.post(() -> label.setText(text));
    }
}
