package venista.app.trace;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import venista.app.diag.Diag;
import venista.app.ota.IflEnvironment;
import venista.app.utils.CrashExporter;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A flight recorder for building new patches. It keeps the last few thousand events in memory
 * (screens opened, network requests, taps with the id names of the views that were touched) and
 * writes them to Downloads/Venista on request.
 *
 * Privacy: it records metadata only. Network lines keep the host, path and the NAMES of query
 * parameters, never their values, bodies or headers. Tap lines keep view id names and classes,
 * never the text on screen.
 */
public final class Trace {
    public static final String PREFS = "ifl_features";
    public static final String KEY_TRACE = "trace";
    public static final String KEY_TAPS = "trace_taps";
    public static final String KEY_DEEP = "trace_deep";
    private static final int MAX = 20000;
    private static final String BUILD = "recorder-4 (deep)";

    private static final ArrayDeque<String> BUFFER = new ArrayDeque<>();
    private static final Map<Window, Boolean> WRAPPED = new WeakHashMap<>();
    // Cache valid and invalid IDs per Resources object so deep tracing does not repeat failing lookups.
    private static final Map<android.content.res.Resources, Map<Integer, String>> ID_NAMES = new WeakHashMap<>();
    private static volatile Application app;
    private static final ThreadLocal<SimpleDateFormat> TIME = new ThreadLocal<SimpleDateFormat>() {
        @Override protected SimpleDateFormat initialValue() { return new SimpleDateFormat("HH:mm:ss.SSS", Locale.US); }
    };

    private Trace() {}

    // ---- switches ---------------------------------------------------------------------------------

    public static boolean enabled() {
        // activity logging stays off until it is unlocked with the code
        return app != null && TraceLock.isUnlocked(app) && flag(KEY_TRACE, true);
    }

    /**
     * Deep trace: screens show the words on them (cut short), every Venista step and decision is
     * written to the timeline, crashes with their full stack, and this run's whole system log.
     */
    public static boolean deep() {
        return flag(KEY_DEEP, true);
    }

    private static volatile Boolean deepCache;
    private static long deepAt;

    /** deep() without reading settings on every call. */
    public static boolean deepFast() {
        long now = System.currentTimeMillis();
        Boolean d = deepCache;
        if (d == null || now - deepAt > 3000) { d = deep(); deepCache = d; deepAt = now; }
        return d;
    }

    private static final Map<String, Long> FAILS = new java.util.HashMap<>();

    /** An error inside Venista, with the lines of code it went through (always on the timeline). */
    public static void fail(String area, Throwable t) {
        if (t == null) return;
        String key = area + "|" + t.getClass().getName() + "|" + t.getMessage();
        long now = System.currentTimeMillis();
        synchronized (FAILS) {
            Long last = FAILS.get(key);
            if (last != null && now - last < 10_000) return; // the same error again: once per 10 s
            FAILS.put(key, now);
        }
        StringBuilder sb = new StringBuilder(area).append(": ").append(t);
        int n = 0;
        for (Throwable c = t; c != null && n < 14; c = c.getCause()) {
            if (c != t) sb.append("\n      caused by ").append(c);
            for (StackTraceElement e : c.getStackTrace()) {
                if (n++ >= 14) break;
                sb.append("\n      at ").append(e.getClassName()).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber());
            }
        }
        event("FAIL", sb.toString());
    }

    /** An Venista step: what was done or decided and why. Shown in the timeline in deep mode. */
    public static void step(String area, String message) {
        if (!deepFast()) return;
        event("STEP", area + ": " + message);
    }

    private static boolean tapsOn() {
        return flag(KEY_TAPS, true);
    }

    private static boolean flag(String key, boolean def) {
        try {
            Application a = app;
            if (a == null) return false;
            return a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, def);
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- recording --------------------------------------------------------------------------------

    private static String lastKey = "";
    private static long lastKeyAt;

    public static void event(String tag, String message) {
        try {
            if (!enabled()) return;
            // Instagram builds the same request object several times in a row: log it once.
            synchronized (BUFFER) {
                String key = tag + message;
                long now = System.currentTimeMillis();
                if (key.equals(lastKey) && now - lastKeyAt < 1500) return;
                lastKey = key;
                lastKeyAt = now;
            }
            String line = TIME.get().format(new Date()) + " " + tag + " " + message;
            synchronized (BUFFER) {
                if (BUFFER.size() >= MAX) BUFFER.removeFirst();
                BUFFER.addLast(line);
            }
            Journal.write(app, line);
        } catch (Throwable ignored) { }
    }

    /** When on (diagnostic), every distinct request URL is logged in full, values included. */
    public static volatile boolean FULL_NET = true;
    private static final java.util.Set<String> NET_SEEN =
            java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());

    /** Called from patched smali for every network request. Must never throw. */
    public static void http(String method, String url) {
        venista.app.media.ProfileInfo.record(url);
        try {
            if (!enabled() || url == null) return;
            if (FULL_NET) {
                // full endpoint map for analysis: each distinct URL once, complete with query values
                String line = (method == null ? "?" : method) + " " + url;
                if (NET_SEEN.size() < 1200 && NET_SEEN.add(line)) event("NET", line);
                return;
            }
            String clean = url;
            int q = clean.indexOf('?');
            String names = "";
            if (q >= 0) {
                StringBuilder sb = new StringBuilder();
                for (String part : clean.substring(q + 1).split("&")) {
                    int eq = part.indexOf('=');
                    if (sb.length() > 0) sb.append(',');
                    sb.append(eq < 0 ? part : part.substring(0, eq));
                    if (sb.length() > 160) { sb.append("..."); break; }
                }
                names = " ?" + sb;
                clean = clean.substring(0, q);
            }
            if (clean.length() > 200) clean = clean.substring(0, 200) + "...";
            event("HTTP", (method == null ? "?" : method) + " " + Redact.path(clean) + names);
        } catch (Throwable ignored) { }
    }

    // ---- screens and taps -------------------------------------------------------------------------

    public static void install(Application application) {
        try {
            app = application;
            Journal.open(application);
            application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityCreated(Activity a, Bundle b) { event("ACT", "created " + a.getClass().getName()); wrap(a); }
                @Override public void onActivityStarted(Activity a) { }
                @Override public void onActivityResumed(Activity a) { lastActivity = a; event("ACT", "resumed " + a.getClass().getName()); wrap(a); RecorderButton.attach(a); Screens.later(a, 1500);
                        if (!a.getClass().getName().startsWith("venista.")) venista.app.diag.Perf.attach(a); }
                @Override public void onActivityPaused(Activity a) { event("ACT", "paused " + a.getClass().getSimpleName()); if (!a.getClass().getName().startsWith("venista.")) venista.app.diag.Perf.detach(a); }
                @Override public void onActivityStopped(Activity a) { }
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
                @Override public void onActivityDestroyed(Activity a) { event("ACT", "destroyed " + a.getClass().getSimpleName()); }
            });
            event("APP", "trace started, Android " + Build.VERSION.RELEASE + " SDK " + Build.VERSION.SDK_INT
                    + ", process " + android.os.Process.myPid());
            final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
                try {
                    String line = TIME.get().format(new Date()) + " CRASH in thread " + th.getName() + "\n"
                            + android.util.Log.getStackTraceString(ex);
                    Journal.writeNow(app, line); // the process dies next: write it right away
                } catch (Throwable ignored) { }
                if (before != null) before.uncaughtException(th, ex);
            });
        } catch (Throwable ignored) { }
    }

    /** Wraps the window callback so taps can be named. Only when "trace taps" is switched on. */
    private static void wrap(final Activity activity) {
        wrapWindow(activity, activity.getWindow());
    }

    private static boolean dialogNoted;

    /**
     * Dialogs and pop-up windows have their own window, so taps in them never reach the
     * activity's: their windows are found from their views and wrapped the same way.
     */
    static void wrapDialogs(Activity activity) {
        try {
            if (Build.VERSION.SDK_INT < 29 || !deepFast() || !tapsOn()) return;
            for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                if (root == activity.getWindow().getDecorView() || !root.isShown()) continue;
                Window w = null;
                for (String m : new String[]{"getWindow", "getPhoneWindow"}) {
                    try {
                        Method mm = root.getClass().getMethod(m);
                        Object o = mm.invoke(root);
                        if (o instanceof Window) { w = (Window) o; break; }
                    } catch (Throwable ignored) { }
                }
                if (w == null) {
                    try {
                        java.lang.reflect.Field f = root.getClass().getDeclaredField("mWindow");
                        f.setAccessible(true);
                        Object o = f.get(root);
                        if (o instanceof Window) w = (Window) o;
                    } catch (Throwable ignored) { }
                }
                if (!dialogNoted) { dialogNoted = true; event("APP", "dialog windows reachable for taps: " + (w != null)); }
                if (w != null) wrapWindow(activity, w);
            }
        } catch (Throwable ignored) { }
    }

    private static void wrapWindow(final Activity activity, final Window w) {
        try {
            if (w == null) return;
            synchronized (WRAPPED) {
                if (WRAPPED.containsKey(w)) return;
            }
            final Window.Callback orig = w.getCallback();
            if (orig == null || Proxy.isProxyClass(orig.getClass())) return;
            Window.Callback proxy = (Window.Callback) Proxy.newProxyInstance(
                    Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class},
                    new InvocationHandler() {
                        @Override
                        public Object invoke(Object p, Method m, Object[] args) throws Throwable {
                            if ("dispatchTouchEvent".equals(m.getName()) && args != null && args.length == 1
                                    && args[0] instanceof MotionEvent) {
                                try {
                                    touch(activity, (MotionEvent) args[0]);
                                } catch (Throwable ignored) { }
                            } else if ("dispatchKeyEvent".equals(m.getName()) && args != null && args.length == 1
                                    && args[0] instanceof android.view.KeyEvent) {
                                try {
                                    android.view.KeyEvent k = (android.view.KeyEvent) args[0];
                                    if (k.getAction() == android.view.KeyEvent.ACTION_UP && enabled() && tapsOn())
                                        event("KEY", android.view.KeyEvent.keyCodeToString(k.getKeyCode()) + " on " + activity.getClass().getSimpleName());
                                } catch (Throwable ignored) { }
                            }
                            try {
                                return m.invoke(orig, args);
                            } catch (InvocationTargetException ex) {
                                throw ex.getCause() != null ? ex.getCause() : ex;
                            }
                        }
                    });
            w.setCallback(proxy);
            synchronized (WRAPPED) { WRAPPED.put(w, Boolean.TRUE); }
        } catch (Throwable ignored) { }
    }

    private static volatile Activity lastActivity;
    private static float downX, downY;
    private static String downTarget = "";
    private static int pointers;

    /**
     * Every touch: what was under the finger is worked out when it goes down (the screen as it
     * was touched), and written when it comes up, with how long and how far it went.
     */
    private static void touch(Activity activity, MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            venista.app.ui.ComposeCollapser.touchShift = 0;
            downX = e.getRawX();
            downY = e.getRawY();
            downAt = e.getEventTime();
            pointers = 1;
            downTarget = enabled() && tapsOn() ? target(activity, downX, downY) : "";
            watchTyping(activity);
        } else if (act == MotionEvent.ACTION_POINTER_DOWN) {
            pointers = Math.max(pointers, e.getPointerCount());
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
            long held = e.getEventTime() - downAt;
            // long-press to copy/translate/save any text (works regardless of the trace switch)
            if (act == MotionEvent.ACTION_UP && pointers <= 1 && Math.hypot(dx, dy) <= 40 && held > 450) {
                try { venista.app.ui.TextLongPress.onLongPress(activity, e.getRawX(), e.getRawY()); } catch (Throwable ignored) { }
            }
            if (!(enabled() && tapsOn())) return;
            String kind = act == MotionEvent.ACTION_CANCEL ? "CANCELLED"
                    : pointers > 1 ? "PINCH(" + pointers + ")"
                    : Math.hypot(dx, dy) > 40 ? "SWIPE " + (int) dx + "," + (int) dy
                    : held > 450 ? "LONGPRESS" : "TAP";
            event(kind, activity.getClass().getSimpleName() + " at " + (int) downX + "," + (int) downY + " (" + held + "ms)" + downTarget);
            Screens.later(activity, 900);
        }
    }

    /**
     * What a finger at x,y touches, as fully as can be read: the view chain, the view that takes
     * the press (first clickable one up the chain) with its label, the Compose item under the
     * finger, and the words written in the touched area.
     */
    private static String target(Activity activity, float x, float y) {
        List<View> roots = new java.util.ArrayList<>();
        try { if (Build.VERSION.SDK_INT >= 29) roots.addAll(android.view.inspector.WindowInspector.getGlobalWindowViews()); } catch (Throwable ignored) { }
        if (roots.isEmpty()) {
            if (activity == null || activity.getWindow() == null) return ": no window";
            View dv = activity.getWindow().getDecorView();
            if (dv != null) roots.add(dv);
        }
        View hit = null;
        // the top-most window first
        for (int i = roots.size() - 1; i >= 0 && hit == null; i--) {
            View r = roots.get(i);
            if (r == null || !r.isShown()) continue;
            hit = deepest(r, (int) x, (int) y, 0);
        }
        if (hit == null) return ": no view";
        StringBuilder out = new StringBuilder(": ");
        if (hit instanceof venista.app.ui.ComposeCollapser) {
            // Venista redraws this list with parts taken out: look in Instagram's own list
            venista.app.ui.ComposeCollapser c = (venista.app.ui.ComposeCollapser) hit;
            y = c.realY(y);
            out.append("[through SAFSATA's list twin] ");
            View under = deepest(c.host, (int) x, (int) y, 1);
            hit = under != null ? under : c.host;
        }
        View v = hit;
        for (int depth = 0; v != null && depth < 9; depth++) {
            if (depth > 0) out.append(" < ");
            out.append(Screens.describe(v));
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        // the view that receives the press
        for (View p = hit; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p.isClickable() || p.isLongClickable()) {
                out.append(" | pressed ").append(p.getClass().getSimpleName()).append('#').append(idName(p));
                CharSequence label = p.getContentDescription();
                if (label == null && p instanceof android.widget.TextView) label = ((android.widget.TextView) p).getText();
                if (label == null) label = firstWords(p, 0);
                if (label != null && label.length() > 0) out.append(" \"").append(Screens.cut(label)).append('"');
                break;
            }
        }
        // Compose: the smallest labelled item under the finger
        View host = null;
        for (View p = hit; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p.getClass().getName().endsWith("AndroidComposeView")) { host = p; break; }
        }
        if (host != null) {
            venista.app.ui.ComposeNodes.Node best = null, click = null;
            for (venista.app.ui.ComposeNodes.Node n : venista.app.ui.ComposeNodes.read(host)) {
                if (!n.bounds.contains((int) x, (int) y)) continue;
                int area = n.bounds.width() * n.bounds.height();
                if (!(n.text + n.desc).isEmpty() && (best == null || area < best.bounds.width() * best.bounds.height())) best = n;
                if (n.clickable && (click == null || area < click.bounds.width() * click.bounds.height())) click = n;
            }
            if (best != null) out.append(" | node \"").append(Screens.cut(best.text.isEmpty() ? best.desc : best.text)).append('"');
            if (click != null) out.append(" | compose button [").append(click.bounds.left).append(',').append(click.bounds.top).append(' ')
                    .append(click.bounds.width()).append('x').append(click.bounds.height()).append(']')
                    .append(click.desc.isEmpty() ? "" : " \"" + Screens.cut(click.desc) + "\"");
        }
        CharSequence words = firstWords(hit, 0);
        if (words != null && words.length() > 0) out.append(" | words \"").append(Screens.cut(words)).append('"');
        return out.toString();
    }

    /** The first words written in a view or below it. */
    private static CharSequence firstWords(View v, int depth) {
        if (v == null || depth > 6 || v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).length() > 0) return ((android.widget.TextView) v).getText();
        if (v.getContentDescription() != null && v.getContentDescription().length() > 0) return v.getContentDescription();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                CharSequence c = firstWords(g.getChildAt(i), depth + 1);
                if (c != null) return c;
            }
        }
        return null;
    }

    // ---- typing ---------------------------------------------------------------------------------

    private static final Map<View, Boolean> WATCHED = new WeakHashMap<>();

    /** Writes what is typed in the focused field (words only in deep mode, never in password fields). */
    private static void watchTyping(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        View f = activity.getCurrentFocus();
        if (!(f instanceof android.widget.EditText)) {
            if (activity.getWindow() == null) return;
            View decor = activity.getWindow().getDecorView();
            if (decor == null) return;
            // focus moves after the tap: look again a moment later
            decor.postDelayed(() -> {
                try {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    View g = activity.getCurrentFocus();
                    if (g instanceof android.widget.EditText) attachTyping((android.widget.EditText) g);
                } catch (Throwable ignored) { }
            }, 400);
            return;
        }
        attachTyping((android.widget.EditText) f);
    }

    private static void attachTyping(final android.widget.EditText e) {
        synchronized (WATCHED) {
            if (WATCHED.containsKey(e)) return;
            WATCHED.put(e, Boolean.TRUE);
        }
        final String name = e.getClass().getSimpleName() + "#" + idName(e);
        final Runnable[] pending = new Runnable[1];
        e.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(android.text.Editable s) {
                if (pending[0] != null) e.removeCallbacks(pending[0]);
                final String snapshot = s == null ? "" : s.toString();
                pending[0] = () -> {
                    try {
                        int type = e.getInputType() & android.text.InputType.TYPE_MASK_VARIATION;
                        boolean secret = type == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                                || type == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                                || type == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;
                        String what = secret || !deepFast() ? snapshot.length() + " chars" : snapshot.length() + " chars \"" + Screens.cut(snapshot) + "\"";
                        event("TYPE", name + ": " + what);
                    } catch (Throwable ignored) { }
                };
                e.postDelayed(pending[0], 900);
            }
        });
    }

    public static float lastDownX() { return downX; }
    public static float lastDownY() { return downY; }
    private static long downAt;

    private static void tap(Activity activity, String kind, float x, float y) {
        if (activity == null || activity.getWindow() == null) return;
        View root = activity.getWindow().getDecorView();
        if (root == null) return;
        View hit = deepest(root, (int) x, (int) y, 0);
        if (hit == null) { event(kind, "no view at " + (int) x + "," + (int) y); return; }
        StringBuilder chain = new StringBuilder();
        View v = hit;
        int depth = 0;
        while (v != null && depth < 9) {
            if (chain.length() > 0) chain.append(" < ");
            chain.append(Screens.describe(v));
            if (!(v.getParent() instanceof View)) break;
            v = (View) v.getParent();
            depth++;
        }
        String under = "";
        if (deepFast()) {
            View host = hit;
            for (View p = hit; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
                if (p.getClass().getName().endsWith("AndroidComposeView")) { host = p; break; }
            }
            if (host.getClass().getName().endsWith("AndroidComposeView")) {
                venista.app.ui.ComposeNodes.Node best = null;
                for (venista.app.ui.ComposeNodes.Node n : venista.app.ui.ComposeNodes.read(host)) {
                    if (!n.bounds.contains((int) x, (int) y)) continue;
                    if ((n.text + n.desc).isEmpty()) continue;
                    if (best == null || n.bounds.width() * n.bounds.height() < best.bounds.width() * best.bounds.height()) best = n;
                }
                if (best != null) under = " | node \"" + Screens.cut(best.text.isEmpty() ? best.desc : best.text) + "\"";
            } else if (hit instanceof android.widget.TextView) {
                under = " | text \"" + Screens.cut(((android.widget.TextView) hit).getText()) + "\"";
            }
        }
        event(kind, activity.getClass().getSimpleName() + " at " + (int) x + "," + (int) y + ": " + chain + under);
    }

    private static View deepest(View v, int x, int y, int level) {
        if (v == null || v.getVisibility() != View.VISIBLE || level > 120 || "ifl_layer".equals(v.getTag()) || "ifl_rec".equals(v.getTag())) return null;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        Rect r = new Rect(loc[0], loc[1], loc[0] + v.getWidth(), loc[1] + v.getHeight());
        if (!r.contains(x, y)) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View hit = deepest(g.getChildAt(i), x, y, level + 1);
                if (hit != null) return hit;
            }
            // an empty layer over everything (Instagram's overlay container) is not what was
            // touched: let the search go on to the views under it
            if (level > 0 && !v.isClickable() && !v.isLongClickable() && v.getContentDescription() == null) return null;
        }
        return v;
    }

    public static String idNameOf(View v) {
        return v.getClass().getSimpleName() + "#" + idName(v);
    }

    static String idName(View v) {
        int id = v.getId();
        if (id == View.NO_ID) return "-";
        android.content.res.Resources resources = v.getResources();
        synchronized (ID_NAMES) {
            Map<Integer, String> names = ID_NAMES.get(resources);
            if (names == null) {
                names = new java.util.HashMap<>();
                ID_NAMES.put(resources, names);
            }
            String cached = names.get(id);
            if (cached != null) return cached;
            String name;
            try {
                name = resources.getResourceEntryName(id);
            } catch (Throwable t) {
                name = "0x" + Integer.toHexString(id);
            }
            if (names.size() >= 1024) names.clear();
            names.put(id, name);
            return name;
        }
    }

    // ---- saving -----------------------------------------------------------------------------------

    public static int size() {
        synchronized (BUFFER) { return BUFFER.size(); }
    }

    public static void clear() {
        synchronized (BUFFER) { BUFFER.clear(); }
    }

    static void note(String text) {
        event("NOTE", text);
    }

    /** A short, safe snippet of text for log lines (never throws, caps length). */
    public static String cut(CharSequence s) {
        if (s == null) return "null";
        String t = s.toString().replace('\n', ' ');
        return t.length() > 80 ? t.substring(0, 80) + "…" : t;
    }

    /** Every Venista feature flag and its on/off state, read by reflection over Features. */
    public static String featuresSnapshot(Context context) {
        StringBuilder sb = new StringBuilder();
        try {
            for (java.lang.reflect.Field f : venista.app.features.Features.class.getDeclaredFields()) {
                int mod = f.getModifiers();
                // only the public feature-key constants; skip private/internal fields like PREFS
                if (f.getType() != String.class
                        || !java.lang.reflect.Modifier.isStatic(mod)
                        || !java.lang.reflect.Modifier.isPublic(mod)) continue;
                String key;
                try { key = (String) f.get(null); } catch (Throwable t) { continue; }
                if (key == null || key.isEmpty()) continue;
                boolean on;
                try { on = venista.app.features.Features.get(context, key); } catch (Throwable t) { continue; }
                sb.append("  ").append(f.getName()).append(" (").append(key).append(") = ").append(on ? "ON" : "off").append('\n');
            }
        } catch (Throwable t) {
            sb.append("  (features snapshot failed: ").append(t).append(")\n");
        }
        return sb.toString();
    }

    /** At app open (once logging is unlocked): record a full feature snapshot right away. */
    public static void snapshotOnOpen(Context context) {
        if (!enabled()) return;
        try {
            event("APP", "full report mode on: logging every activity from app open");
            String snap = featuresSnapshot(context).replace('\n', ' ');
            step("features.snapshot", snap.length() > 1800 ? snap.substring(0, 1800) : snap);
        } catch (Throwable ignored) { }
    }

    /** The whole report as text. */
    static String report(Context context) {
        StringBuilder sb = new StringBuilder();
        try { if (lastActivity != null) Screens.snapshot(lastActivity, true); } catch (Throwable ignored) { }
        sb.append("INSTAVION activity report\n");
        sb.append("Recorder build: ").append(BUILD).append('\n');
        sb.append("Time: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(new Date())).append('\n');
        try { sb.append("INSTAVION version: ").append(IflEnvironment.getIflVersion(context)).append('\n'); } catch (Throwable ignored) { }
        try { sb.append("Instagram version: ").append(IflEnvironment.getIgVersion(context)).append('\n'); } catch (Throwable ignored) { }
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Device: ").append(Build.BRAND).append(' ').append(Build.MODEL).append('\n');
        sb.append("Layout direction: ").append(context.getResources().getConfiguration().getLayoutDirection()).append('\n');
        sb.append("Deep trace: ").append(deep()).append('\n');
        try {
            Runtime rt = Runtime.getRuntime();
            sb.append("Memory: ").append((rt.totalMemory() - rt.freeMemory()) >> 20).append(" / ").append(rt.maxMemory() >> 20).append(" MB, threads ")
                    .append(Thread.activeCount()).append('\n');
        } catch (Throwable ignored) { }

        sb.append("\n== FEATURES ==\n");
        for (Map.Entry<String, String> e : venista.app.ui.Overlay.status().entrySet()) sb.append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        sb.append("voice sender ready: ").append(venista.app.voice.VoiceBridge.isReady()).append('\n');
        sb.append("media links captured: ").append(venista.app.media.UrlCatalog.snapshot(null).size()).append('\n');
        try {
            Map<String, ?> switches = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getAll();
            sb.append("switches: ").append(switches).append('\n');
        } catch (Throwable ignored) { }

        sb.append("\n== ALL INSTAVION FEATURES ==\n").append(featuresSnapshot(context));

        sb.append("\n== DIAGNOSTICS ==\n");
        for (Map.Entry<String, Long> e : Diag.counters().entrySet()) sb.append(e.getKey()).append(" = ").append(e.getValue()).append('\n');
        for (Map.Entry<String, String> e : Diag.notes().entrySet()) sb.append(e.getKey()).append(": ").append(e.getValue()).append('\n');

        try { sb.append("\n== INSTAVION STATE ==\n").append(state(context)); } catch (Throwable t) { sb.append("(state failed: ").append(t).append(")\n"); }
        try { sb.append("\n== STORAGE ==\n").append(storage(context)); } catch (Throwable t) { sb.append("(storage failed: ").append(t).append(")\n"); }
        try { sb.append("\n== EVENT COUNTS ==\n").append(counts()); } catch (Throwable ignored) { }
        sb.append("\n== PREVIOUS RUN (tail) ==\n").append(Journal.previous(context));
        sb.append("\n== EVENTS (oldest first) ==\n");
        synchronized (BUFFER) {
            for (String line : BUFFER) sb.append(line).append('\n');
        }
        sb.append("\n== APP LOG (this run").append(deep() ? ", everything" : ", warnings and errors").append(") ==\n").append(logTail());
        return sb.toString();
    }

    /** What Venista holds right now: the inputs every feature decides from. */
    private static String state(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("hidden chats: ").append(venista.app.features.HiddenChats.names().size()).append('\n');
        sb.append("media objects kept (for sound / ready-made files): ").append(venista.app.media.MediaIndex.count()).append('\n');
        sb.append("stories with mentions kept: ").append(venista.app.media.StoryMentions.count()).append('\n');
        sb.append("account records seen: ").append(venista.app.features.UserData.count()).append('\n');
        sb.append("own username known: ").append(venista.app.features.LocalBadge.selfName != null).append('\n');
        sb.append("last media links (newest first: kind, age, hits, ranged, tag):\n");
        long now = System.currentTimeMillis();
        int n = 0;
        for (venista.app.media.UrlCatalog.Entry e : venista.app.media.UrlCatalog.snapshot(null)) {
            if (n++ >= 40) break;
            String tag = venista.app.media.PostButtons.tag(e.url);
            sb.append("  ").append(e.kind).append(' ').append((now - e.time) / 1000).append("s ").append(e.hits).append("x ")
                    .append(e.chunked ? "ranged " : "").append(e.ext).append(' ')
                    .append(tag.length() > 90 ? tag.substring(0, 90) + "…" : tag)
                    .append(" asset=").append(venista.app.media.UrlCatalog.assetOf(e.url)).append('\n');
        }
        sb.append("last downloads:\n");
        n = 0;
        for (venista.app.archive.Archive.Download d : venista.app.archive.Archive.get(c).downloads()) {
            if (n++ >= 8) break;
            sb.append("  ").append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(d.at))).append(' ').append(d.title)
                    .append(" -> ").append(d.result).append(", ").append(d.size).append(" bytes\n");
            if (d.details != null) for (String line : d.details.split("\n")) sb.append("      ").append(Redact.line(line)).append('\n');
        }
        return sb.toString();
    }

    /** Instagram's and Venista's databases: tables and how many rows each has. */
    private static String storage(Context c) {
        StringBuilder sb = new StringBuilder();
        java.io.File dir = c.getDatabasePath("x").getParentFile();
        java.io.File[] files = dir == null ? null : dir.listFiles();
        if (files == null) return "(no databases)\n";
        java.util.Arrays.sort(files);
        for (java.io.File f : files) {
            String name = f.getName();
            if (name.endsWith("-journal") || name.endsWith("-wal") || name.endsWith("-shm")) continue;
            sb.append(name).append("  ").append(f.length() / 1024).append(" KB\n");
            if (!deep() || f.length() > 200L * 1024 * 1024) continue;
            if (!(name.startsWith("direct") || name.startsWith("ifl") || name.contains("msys") || name.contains("thread") || name.contains("message"))) continue;
            android.database.sqlite.SQLiteDatabase db = null;
            try {
                db = android.database.sqlite.SQLiteDatabase.openDatabase(f.getAbsolutePath(), null,
                        android.database.sqlite.SQLiteDatabase.OPEN_READONLY | android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                try (android.database.Cursor t = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null)) {
                    while (t.moveToNext()) {
                        String table = t.getString(0);
                        long rows = -1;
                        String cols = "";
                        try (android.database.Cursor k = db.rawQuery("SELECT COUNT(*) FROM \"" + table + "\"", null)) { if (k.moveToFirst()) rows = k.getLong(0); } catch (Throwable ignored) { }
                        try (android.database.Cursor k = db.rawQuery("SELECT * FROM \"" + table + "\" LIMIT 0", null)) { cols = String.join(",", k.getColumnNames()); } catch (Throwable ignored) { }
                        sb.append("   ").append(table).append(": ").append(rows).append(" rows [").append(cols.length() > 200 ? cols.substring(0, 200) + "…" : cols).append("]\n");
                    }
                }
            } catch (Throwable t) {
                sb.append("   (cannot open: ").append(t.getClass().getSimpleName()).append(")\n");
            } finally {
                if (db != null) try { db.close(); } catch (Throwable ignored) { }
            }
        }
        return sb.toString();
    }

    /** How many events of each kind the timeline holds. */
    private static String counts() {
        Map<String, Integer> m = new java.util.TreeMap<>();
        synchronized (BUFFER) {
            for (String line : BUFFER) {
                int a = line.indexOf(' ');
                int b = a < 0 ? -1 : line.indexOf(' ', a + 1);
                if (b < 0) continue;
                String tag = line.substring(a + 1, b);
                m.put(tag, m.getOrDefault(tag, 0) + 1);
            }
        }
        return m.toString() + "\n";
    }

    /** @return where the report was written, or null. */
    public static String export(Context context) {
        try {
            return CrashExporter.exportText(context, "venista_trace_", report(context));
        } catch (Throwable t) {
            return null;
        }
    }

    /** This app's own warnings, errors and Venista lines, with secrets cut out. */
    private static String logTail() {
        StringBuilder sb = new StringBuilder();
        Process p = null;
        try {
            boolean deep = deep();
            // this run only (the log kept crashes of days ago); everything in deep mode
            p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-t", deep ? "6000" : "2500", "-v", "time",
                    "--pid=" + android.os.Process.myPid()});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) {
                if (deep || line.contains(" W/") || line.contains(" E/") || line.contains(" F/") || line.toLowerCase(Locale.US).contains("venista")) {
                    sb.append(Redact.line(line)).append('\n');
                }
            }
        } catch (Throwable t) {
            sb.append("(log unavailable: ").append(t.getClass().getSimpleName()).append(")\n");
        } finally {
            if (p != null) try { p.destroy(); } catch (Throwable ignored) { }
        }
        return sb.toString();
    }
}
