package venista.app.diag;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Tiny in-memory counters that the Diagnostics screen shows, so features can be checked on the device. */
public final class Diag {
    private static final Map<String, AtomicLong> COUNTERS = new ConcurrentHashMap<>();
    private static final Map<String, String> NOTES = new ConcurrentHashMap<>();

    private Diag() {}

    public static void hit(String key) {
        try {
            AtomicLong c = COUNTERS.get(key);
            if (c == null) {
                COUNTERS.putIfAbsent(key, new AtomicLong());
                c = COUNTERS.get(key);
            }
            c.incrementAndGet();
        } catch (Throwable ignored) { }
    }

    /** An Venista error: kept as a note and written to the timeline with where it happened. */
    public static void fail(String key, Throwable t) {
        note(key, String.valueOf(t));
        try { venista.app.trace.Trace.fail(key, t); } catch (Throwable ignored) { }
    }

    public static void note(String key, String value) {
        try {
            String v = value == null ? "" : value;
            String old = NOTES.put(key, v);
            // every change also goes on the timeline, so the order of what happened can be read
            if (!key.startsWith("perf.") && !v.equals(old)) venista.app.trace.Trace.step(key, v);
        } catch (Throwable ignored) { }
    }

    public static long get(String key) {
        AtomicLong c = COUNTERS.get(key);
        return c == null ? 0 : c.get();
    }

    public static Map<String, Long> counters() {
        Map<String, Long> out = new TreeMap<>();
        for (Map.Entry<String, AtomicLong> e : COUNTERS.entrySet()) out.put(e.getKey(), e.getValue().get());
        return out;
    }

    public static Map<String, String> notes() {
        return new TreeMap<>(NOTES);
    }
}
