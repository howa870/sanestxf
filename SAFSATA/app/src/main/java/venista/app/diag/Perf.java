package venista.app.diag;

import android.app.Activity;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.FrameMetrics;
import android.view.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A measuring layer, built only to find what makes scrolling stutter. It works two ways at once:
 *
 *  - Frame metrics. Android hands every drawn frame's timing to a listener on a background thread
 *    (so this costs the drawing nothing). Each frame is split into its phases; the one that matters
 *    for our case is "other work" (UNKNOWN_DELAY) — the main thread being busy with something that
 *    is not the frame, which is exactly what our own polling would be. Frames over one refresh are
 *    counted as dropped, and the worst frame keeps its full breakdown.
 *
 *  - Spans. Each of our own pieces of per-frame or timed work wraps itself in {@link #begin} and
 *    {@link #end}. That records how many times it ran, its total and its worst single run, so the
 *    report says plainly which feature spends the most time on the main thread and how heavy each
 *    of its runs is. Two nanoTime reads per call, nothing more.
 *
 * Nothing here changes behaviour; it only watches. The report is on the Diagnostics screen and a
 * short line is written to the recorder whenever a run of ours is unusually slow.
 */
public final class Perf {

    private static final class Span {
        long count;
        long totalNanos;
        long maxNanos;
    }

    private static final Map<String, Span> SPANS = new ConcurrentHashMap<>();
    private static final long SLOW_RUN_MS = 16; // a single run of ours this long is worth a timeline line
    private static volatile boolean on = true;

    // ---- frames (set from the metrics listener thread) -----------------------------------------
    private static volatile long framesSeen;
    private static volatile long framesDropped;   // longer than one refresh
    private static volatile long framesJanky;      // longer than two refreshes
    private static volatile long framesFrozen;     // longer than ~100ms
    private static volatile long worstTotalUs;
    private static volatile String worstBreakdown = "";
    private static final long[] PHASE_US = new long[9]; // summed per phase, in microseconds
    private static long refreshNs = 16_666_667L;         // one frame, refined from the display

    private static HandlerThread thread;
    private static Handler handler;
    private static Object listener; // Window.OnFrameMetricsAvailableListener, held loosely

    private Perf() {}

    public static void enabled(boolean value) {
        on = value;
    }

    /** Start of a timed piece of our work. Pass the return value to {@link #end}. */
    public static long begin() {
        return on ? System.nanoTime() : 0L;
    }

    /** End of a timed piece. {@code key} groups runs, e.g. "chatlayer.tick" or "compose.query". */
    public static void end(String key, long begin) {
        if (begin == 0L) return;
        try {
            long d = System.nanoTime() - begin;
            Span s = SPANS.get(key);
            if (s == null) {
                SPANS.putIfAbsent(key, new Span());
                s = SPANS.get(key);
            }
            synchronized (s) {
                s.count++;
                s.totalNanos += d;
                if (d > s.maxNanos) s.maxNanos = d;
            }
            if (d > SLOW_RUN_MS * 1_000_000L) {
                Diag.note("perf.slowest." + key, (d / 1_000_000L) + "ms");
                venista.app.trace.Trace.event("PERF", key + " took " + (d / 1_000_000L) + "ms");
            }
        } catch (Throwable ignored) { }
    }

    /** Begins watching one Instagram window's frames. Safe to call for every resumed activity. */
    public static void attach(Activity activity) {
        if (!on || Build.VERSION.SDK_INT < 24) return;
        try {
            final Window window = activity.getWindow();
            if (window == null) return;
            try {
                float rate = activity.getResources().getDisplayMetrics().xdpi > 0
                        ? window.getWindowManager().getDefaultDisplay().getRefreshRate() : 60f;
                if (rate > 30f && rate < 200f) refreshNs = (long) (1_000_000_000L / rate);
            } catch (Throwable ignored) { }
            if (handler == null) {
                thread = new HandlerThread("IflPerf");
                thread.start();
                handler = new Handler(thread.getLooper());
            }
            Window.OnFrameMetricsAvailableListener l = new Window.OnFrameMetricsAvailableListener() {
                @Override public void onFrameMetricsAvailable(Window w, FrameMetrics m, int dropCountSinceLastInvocation) {
                    record(m);
                }
            };
            listener = l;
            window.addOnFrameMetricsAvailableListener(l, handler);
        } catch (Throwable t) {
            Diag.fail("perf.attach", t);
        }
    }

    public static void detach(Activity activity) {
        if (Build.VERSION.SDK_INT < 24) return;
        try {
            Window window = activity.getWindow();
            if (window != null && listener instanceof Window.OnFrameMetricsAvailableListener) {
                window.removeOnFrameMetricsAvailableListener((Window.OnFrameMetricsAvailableListener) listener);
            }
        } catch (Throwable ignored) { }
    }

    private static void record(FrameMetrics m) {
        try {
            if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1) return; // the first frame is always slow
            long total = m.getMetric(FrameMetrics.TOTAL_DURATION);
            framesSeen++;
            if (total > refreshNs) framesDropped++;
            if (total > refreshNs * 2) framesJanky++;
            if (total > 100_000_000L) framesFrozen++;
            synchronized (PHASE_US) {
                for (int i = 0; i < PHASE_US.length; i++) PHASE_US[i] += m.getMetric(i) / 1000L;
            }
            long totalUs = total / 1000L;
            if (totalUs > worstTotalUs) {
                worstTotalUs = totalUs;
                worstBreakdown = String.format(Locale.US,
                        "other=%d input=%d anim=%d measure/layout=%d draw=%d sync=%d issue=%d swap=%d (us)",
                        m.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION) / 1000L,
                        m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) / 1000L,
                        m.getMetric(FrameMetrics.ANIMATION_DURATION) / 1000L,
                        m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) / 1000L,
                        m.getMetric(FrameMetrics.DRAW_DURATION) / 1000L,
                        m.getMetric(FrameMetrics.SYNC_DURATION) / 1000L,
                        m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) / 1000L,
                        m.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION) / 1000L);
            }
        } catch (Throwable ignored) { }
    }

    private static final String[] PHASE_NAMES = {
            "other (main-thread work before the frame)", "input", "animation",
            "measure + layout", "draw (record)", "sync (upload)", "issue commands", "swap buffers", "TOTAL"
    };

    /** A full picture for the Diagnostics screen. */
    public static String report() {
        StringBuilder sb = new StringBuilder();
        long seen = framesSeen;
        sb.append("  frames drawn:      ").append(seen).append('\n');
        if (seen > 0) {
            sb.append("  dropped (>1 frame): ").append(framesDropped)
                    .append(" (").append(100 * framesDropped / seen).append("%)\n");
            sb.append("  janky  (>2 frames): ").append(framesJanky).append('\n');
            sb.append("  frozen (>100ms):    ").append(framesFrozen).append('\n');
            sb.append("  worst frame:        ").append(worstTotalUs / 1000L).append("ms\n");
            if (!worstBreakdown.isEmpty()) sb.append("    ").append(worstBreakdown).append('\n');
            sb.append("  average per frame (ms):\n");
            synchronized (PHASE_US) {
                for (int i = 0; i < PHASE_US.length; i++) {
                    double avg = PHASE_US[i] / 1000.0 / seen;
                    if (avg < 0.05 && i != 8) continue;
                    sb.append(String.format(Locale.US, "    %-40s %.2f%n", PHASE_NAMES[i], avg));
                }
            }
        }
        sb.append("\n  our main-thread work (worst first):\n");
        List<Map.Entry<String, Span>> spans = new ArrayList<>(SPANS.entrySet());
        spans.sort((a, b) -> Long.compare(b.getValue().maxNanos, a.getValue().maxNanos));
        for (Map.Entry<String, Span> e : spans) {
            Span s = e.getValue();
            synchronized (s) {
                double avgMs = s.count == 0 ? 0 : s.totalNanos / 1_000_000.0 / s.count;
                sb.append(String.format(Locale.US, "    %-24s runs=%-7d avg=%.2fms worst=%.1fms total=%dms%n",
                        e.getKey(), s.count, avgMs, s.maxNanos / 1_000_000.0, s.totalNanos / 1_000_000L));
            }
        }
        return sb.toString();
    }
}
