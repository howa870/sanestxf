package venista.app.features;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import venista.app.trace.Trace;

/**
 * Instagram's GraphQL records of the accounts it shows, by username, as they pass through the
 * badge hook. A record can write itself out as JSON with every field Instagram has for that
 * account, also the ones the app never shows.
 */
public final class UserData {
    private static final Map<String, WeakReference<Object>> TREES = new LinkedHashMap<String, WeakReference<Object>>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, WeakReference<Object>> e) { return size() > 800; }
    };
    private static final Map<Class<?>, Method> JSON = new java.util.HashMap<>();

    private UserData() {}

    static void remember(String username, Object tree) {
        if (username == null || tree == null) return;
        synchronized (TREES) { TREES.put(username.toLowerCase(java.util.Locale.ROOT), new WeakReference<>(tree)); }
    }

    /** Returns the live in-memory Pando tree for this username without touching Archive or disk. */
    static Object peekTree(String username) {
        if (username == null) return null;
        String key = username.toLowerCase(java.util.Locale.ROOT).replace("@", "").trim();
        synchronized (TREES) {
            WeakReference<Object> r = TREES.get(key);
            return r == null ? null : r.get();
        }
    }

    /** Everything Instagram has about this account as JSON text, or null when it was not seen. */
    public static String json(String username) {
        if (username == null) return null;
        Object tree;
        synchronized (TREES) {
            WeakReference<Object> r = TREES.get(username.toLowerCase(java.util.Locale.ROOT).replace("@", "").trim());
            tree = r == null ? null : r.get();
        }
        if (tree == null) return null;
        String out = serializeTree(tree);
        if (out != null) {
            try {
                android.app.Application app = (android.app.Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
                if (app != null) venista.app.archive.Archive.get(app).savePerson(username.toLowerCase(java.util.Locale.ROOT), out);
            } catch (Throwable ignored) { }
        }
        return out;
    }

    /**
     * Serializes a live Instagram Pando tree to JSON strictly in memory without saving anything to
     * {@link venista.app.archive.Archive} or disk. Returns null when unavailable.
     */
    public static String serializeTree(Object tree) {
        if (tree == null) return null;
        try {
            Method m;
            synchronized (JSON) {
                if (!JSON.containsKey(tree.getClass())) {
                    Method found = null;
                    for (Class<?> c = tree.getClass(); c != null && found == null; c = c.getSuperclass()) {
                        for (Method x : c.getDeclaredMethods()) {
                            if (x.getReturnType() != String.class || !x.getName().toLowerCase(java.util.Locale.ROOT).contains("json")) continue;
                            boolean ok = true;
                            for (Class<?> p : x.getParameterTypes()) if (p != boolean.class) ok = false;
                            if (ok) { found = x; break; }
                        }
                    }
                    if (found != null) found.setAccessible(true);
                    JSON.put(tree.getClass(), found);
                    Trace.step("userdata", "JSON writer of " + tree.getClass().getSimpleName() + ": " + (found == null ? "none" : found.getName()));
                }
                m = JSON.get(tree.getClass());
            }
            if (m == null) return null;
            Object[] args = new Object[m.getParameterCount()];
            for (int i = 0; i < args.length; i++) args[i] = Boolean.FALSE;
            Object out = m.invoke(tree, args);
            return out instanceof String ? (String) out : null;
        } catch (Throwable t) {
            Trace.step("userdata", "JSON failed: " + t);
            return null;
        }
    }

    public static int count() {
        synchronized (TREES) { return TREES.size(); }
    }

    public static boolean known(String username) {
        synchronized (TREES) { return username != null && TREES.containsKey(username.toLowerCase(java.util.Locale.ROOT)); }
    }
}
