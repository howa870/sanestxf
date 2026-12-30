package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.diag.Perf;
import venista.app.trace.Trace;

/**
 * Buttons drawn over Instagram's window that stay glued to Instagram's own views: they are moved
 * right before every frame is drawn, so they scroll together with what they belong to.
 * Failures only hide the buttons.
 */
public abstract class Overlay {
    private static final long SCAN_MS = 120;

    /** One button and the Instagram view it follows. */
    public static final class Pin {
        public final ImageView button;
        public final View anchor;
        final ViewGroup host;

        Pin(ImageView button, View anchor, ViewGroup host) {
            this.button = button;
            this.anchor = anchor;
            this.host = host;
        }
    }

    private final WeakHashMap<Activity, Screen> active = new WeakHashMap<>();
    private boolean installed;
    private final String name = getClass().getSimpleName();

    /** Views on this screen that should carry a button. */
    protected abstract void anchors(Screen screen, List<View> out);

    /** A new, unattached button for the given anchor. */
    protected abstract ImageView create(Screen screen, View anchor);

    /** Writes the button's position, relative to the layer, into out. False hides it. */
    protected abstract boolean place(Screen screen, View anchor, int size, int[] out);

    /** Instagram's own row the button should live in, or null to draw it over the window. */
    protected ViewGroup host(View anchor) {
        return null;
    }

    /** For hosted buttons: writes the wanted position inside the host into out. */
    protected boolean placeInHost(Screen screen, View anchor, int size, int[] out) {
        return false;
    }

    protected boolean enabled(Activity a) {
        return true;
    }

    protected int sizeDp() {
        return 34;
    }

    /** What each overlay is doing, for the recorder's report. */
    private static final Map<String, String> STATUS = new java.util.concurrent.ConcurrentHashMap<>();
    private int lastCount = -1;
    private int lastShown = -1;
    private String lastError = "";

    public static Map<String, String> status() {
        return new java.util.TreeMap<>(STATUS);
    }

    static void say(String name, String text) {
        STATUS.put(name, text);
        Trace.event("FEATURE", name + " " + text);
    }

    private void report(Activity a, int anchors, int shown) {
        if (anchors == lastCount && shown == lastShown) return;
        lastCount = anchors;
        lastShown = shown;
        String text = "anchors=" + anchors + " shown=" + shown + " on " + a.getClass().getSimpleName();
        STATUS.put(getClass().getSimpleName(), text + (lastError.isEmpty() ? "" : " lastError=" + lastError));
        Trace.event("FEATURE", getClass().getSimpleName() + " " + text);
    }

    private void failed(String step, Throwable t) {
        String text = step + ": " + android.util.Log.getStackTraceString(t);
        if (text.length() > 900) text = text.substring(0, 900);
        if (text.equals(lastError)) return;
        lastError = text;
        STATUS.put(getClass().getSimpleName(), "ERROR " + text);
        Diag.note("overlay." + getClass().getSimpleName(), text);
        Trace.event("ERROR", getClass().getSimpleName() + " " + text);
    }

    public void install(Application application) {
        if (installed) return;
        installed = true;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { start(a); }
            @Override public void onActivityPaused(Activity a) { stop(a); }
            @Override public void onActivityDestroyed(Activity a) { stop(a); }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    private void start(Activity a) {
        try {
            if (a.getClass().getName().startsWith("venista.") || active.containsKey(a) || !enabled(a)) return;
            Screen s = new Screen(a);
            active.put(a, s);
            s.begin();
            STATUS.put(getClass().getSimpleName(), "watching " + a.getClass().getSimpleName() + ", nothing found yet");
        } catch (Throwable t) {
            failed("start", t);
        }
    }

    private void stop(Activity a) {
        Screen s = active.remove(a);
        if (s != null) s.end();
    }

    public final class Screen implements ViewTreeObserver.OnPreDrawListener {
        public final Activity activity;
        public final View decor;
        public final FrameLayout layer;
        private final Map<View, Pin> pins = new HashMap<>();
        private final Map<String, Integer> ids = new HashMap<>();
        private final int[] origin = new int[2];
        private final int[] position = new int[2];
        private long lastScan;

        Screen(Activity a) {
            activity = a;
            decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
            layer = new FrameLayout(a);
            layer.setTag("ifl_layer");
            layer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        }

        void begin() {
            if (!(decor instanceof ViewGroup)) return;
            ViewTreeObserver observer = decor.getViewTreeObserver();
            if (observer == null || !observer.isAlive()) return;
            ((ViewGroup) decor).addView(layer, new FrameLayout.LayoutParams(-1, -1));
            observer.addOnPreDrawListener(this);
        }

        void end() {
            try {
                if (decor != null) {
                    ViewTreeObserver observer = decor.getViewTreeObserver();
                    if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
                    if (decor instanceof ViewGroup) ((ViewGroup) decor).removeView(layer);
                } else if (layer.getParent() instanceof ViewGroup) {
                    ((ViewGroup) layer.getParent()).removeView(layer);
                }
            } catch (Throwable ignored) { }
            for (Pin pin : pins.values()) detach(pin);
            pins.clear();
        }

        @Override public boolean onPreDraw() {
            if (activity == null || activity.isFinishing() || activity.isDestroyed() || activity.getWindow() == null || decor == null) return true;
            try {
                long now = SystemClock.uptimeMillis();
                if (now - lastScan >= SCAN_MS) {
                    lastScan = now;
                    long t = Perf.begin();
                    scan();
                    Perf.end(name + ".scan", t);
                }
                long tf = Perf.begin();
                follow();
                Perf.end(name + ".follow", tf);
                layer.setVisibility(View.VISIBLE);
            } catch (Throwable t) {
                layer.setVisibility(View.GONE); // until the next good frame
                failed("frame", t);
            }
            return true;
        }

        private void scan() {
            java.util.ArrayList<View> found = new java.util.ArrayList<>();
            anchors(this, found);
            java.util.Iterator<Map.Entry<View, Pin>> it = pins.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<View, Pin> e = it.next();
                if (!found.contains(e.getKey())) {
                    detach(e.getValue());
                    it.remove();
                }
            }
            for (View anchor : found) {
                if (pins.containsKey(anchor)) continue;
                try {
                    ImageView button = create(this, anchor);
                    button.setElevation(dp(4));
                    button.setVisibility(View.INVISIBLE);
                    pins.put(anchor, new Pin(button, anchor, attach(button, anchor)));
                } catch (Throwable t) {
                    failed("create", t);
                }
            }
        }

        private ViewGroup attach(ImageView button, View anchor) {
            int size = dp(sizeDp());
            ViewGroup host = host(anchor);
            if (host != null && !host.getClass().getName().contains("Litho")) {
                try {
                    if (host instanceof android.widget.LinearLayout) {
                        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(size, size);
                        lp.setMarginStart(-size); // takes no room, so Instagram's buttons stay put
                        host.addView(button, lp);
                    } else {
                        host.addView(button, new ViewGroup.LayoutParams(size, size));
                    }
                    return host;
                } catch (Throwable t) {
                    Diag.fail("overlay.host", t);
                }
            }
            layer.addView(button, new FrameLayout.LayoutParams(size, size));
            return null;
        }

        private void detach(Pin pin) {
            try {
                if (pin != null && pin.button != null && pin.button.getParent() instanceof ViewGroup) {
                    ((ViewGroup) pin.button.getParent()).removeView(pin.button);
                }
            } catch (Throwable ignored) { }
        }

        private void follow() {
            layer.getLocationOnScreen(origin);
            int size = dp(sizeDp());
            int shown = 0;
            for (Pin pin : pins.values()) {
                boolean show = pin.anchor.isAttachedToWindow() && pin.anchor.isShown();
                if (show && pin.host != null) {
                    show = placeInHost(this, pin.anchor, size, position);
                    if (show) {
                        ImageView b = pin.button;
                        if (b.getWidth() != size) {
                            int exact = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY);
                            b.measure(exact, exact);
                            b.layout(0, 0, size, size);
                        }
                        b.setTranslationX(position[0] - b.getLeft());
                        b.setTranslationY(position[1] - b.getTop());
                    }
                } else if (show && (show = place(this, pin.anchor, size, position))) {
                    pin.button.setTranslationX(position[0]);
                    pin.button.setTranslationY(position[1]);
                }
                pin.button.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
                if (show) shown++;
            }
            report(activity, pins.size(), shown);
        }

        /** The anchor's position relative to the layer. */
        public void locate(View anchor, int[] out) {
            anchor.getLocationOnScreen(out);
            out[0] -= origin[0];
            out[1] -= origin[1];
        }

        public int id(String name) {
            Integer cached = ids.get(name);
            if (cached == null) {
                cached = activity.getResources().getIdentifier(name, "id", activity.getPackageName());
                ids.put(name, cached);
            }
            return cached;
        }

        /** Every visible view carrying one of these id names. */
        public void collect(View v, List<View> out, String... names) {
            if (v.getVisibility() != View.VISIBLE || v == layer) return;
            int vid = v.getId();
            if (vid != View.NO_ID && vid != 0) {
                for (String name : names) {
                    if (vid == id(name) && v.getGlobalVisibleRect(new Rect())) {
                        out.add(v);
                        break;
                    }
                }
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out, names);
            }
        }

        public View first(String... names) {
            java.util.ArrayList<View> out = new java.util.ArrayList<>();
            collect(decor, out, names);
            return out.isEmpty() ? null : out.get(0);
        }

        public int dp(int v) {
            return Math.round(v * activity.getResources().getDisplayMetrics().density);
        }
    }
}
