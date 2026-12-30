package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.app.UiModeManager;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import venista.app.diag.Diag;

/**
 * Single unified Light / Dark theme engine controlling BOTH Instagram's native UI
 * (Android Resources, XML/IGDS attributes, Jetpack Compose {@code isSystemInDarkTheme()},
 * Prism light/dark token selection, and WebViews) AND SAFSATA's own UI together.
 *
 * <p>Two modes only (Light and Dark), plus Auto (follows the system/Instagram night state).
 * Never forces Dark as default, never injects AMOLED {@code #000000} overrides, and never
 * mutates {@link Configuration#colorMode}, Display P3 wide-color gamut, or media pixels.</p>
 */
public final class InstagramThemeEngine {
    // Standard AppCompatDelegate constants (used via reflection so R8 stripping cannot crash).
    private static final int APPCOMPAT_MODE_NIGHT_FOLLOW_SYSTEM = -1;
    private static final int APPCOMPAT_MODE_NIGHT_NO = 1;
    private static final int APPCOMPAT_MODE_NIGHT_YES = 2;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();

    private static final List<WeakReference<Activity>> LIVE_ACTIVITIES = new ArrayList<>();
    private static final WeakHashMap<Activity, Integer> APPLIED_GEN = new WeakHashMap<>();
    // Keyed by Activity class name (NOT instance) so recreate() creating a new instance can never loop.
    private static final Map<String, Integer> RECREATED_CLASS_GEN = new HashMap<>();

    private static volatile Application appRef;
    private static volatile boolean attached;
    private static volatile int switchGeneration = 1;
    private static volatile String lastAppliedMode = "";
    private static volatile String lastScreen = "";
    private static volatile long lastAppliedAt;
    private static volatile int lastThemedCount;

    private InstagramThemeEngine() {}

    /** Initializes the unified engine before Instagram's first Activity renders. */
    public static void start(Application app) {
        if (app == null) return;
        appRef = app;
        SafsataThemes.attachAppContext(app);

        // Apply saved unified preference immediately on cold start (default: MODE_AUTO).
        String savedMode = SafsataStyle.getMode(app);
        applyModeInternal(app, savedMode, false);

        if (attached) return;
        attached = true;

        app.registerComponentCallbacks(new ComponentCallbacks() {
            @Override public void onConfigurationChanged(Configuration newConfig) {
                try {
                    String mode = SafsataStyle.getMode(app);
                    if (SafsataStyle.MODE_LIGHT.equals(mode) || SafsataStyle.MODE_DARK.equals(mode)) {
                        // Re-assert ONLY the night-mask bits so explicit Light/Dark stays consistent
                        // if a host configuration dispatch arrives while keeping colorMode/Display P3 intact.
                        applyNightMaskToResources(app, SafsataStyle.MODE_DARK.equals(mode));
                    } else {
                        int flags = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
                        if (flags == Configuration.UI_MODE_NIGHT_YES) {
                            SafsataStyle.reportInstagramDark(app, true);
                        } else if (flags == Configuration.UI_MODE_NIGHT_NO) {
                            SafsataStyle.reportInstagramDark(app, false);
                        }
                    }
                } catch (Throwable ignored) { }
            }

            @Override public void onLowMemory() { }
        });

        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPreCreated(Activity a, Bundle savedInstanceState) {
                // Runs on API 29+ BEFORE super.onCreate inflates XML/IGDS/Compose themes.
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                try {
                    applyToActivityResources(a, SafsataStyle.getMode(a));
                } catch (Throwable ignored) { }
            }

            @Override public void onActivityCreated(Activity a, Bundle savedInstanceState) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                try {
                    track(a);
                    String mode = SafsataStyle.getMode(a);
                    applyToActivityResources(a, mode);
                    applyWindowBarsIfSafsata(a);
                    synchronized (LOCK) {
                        APPLIED_GEN.put(a, switchGeneration);
                    }
                } catch (Throwable ignored) { }
            }

            @Override public void onActivityStarted(Activity a) {
                try {
                    track(a);
                } catch (Throwable ignored) { }
            }

            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                try {
                    track(a);
                    lastScreen = a.getClass().getSimpleName();
                    String mode = SafsataStyle.getMode(a);
                    String clsKey = a.getClass().getName();
                    if (SafsataStyle.MODE_LIGHT.equals(mode) || SafsataStyle.MODE_DARK.equals(mode)) {
                        boolean wantDark = SafsataStyle.MODE_DARK.equals(mode);
                        boolean needsRecreate;
                        synchronized (LOCK) {
                            Integer applied = APPLIED_GEN.get(a);
                            Integer recreated = RECREATED_CLASS_GEN.get(clsKey);
                            boolean maskMismatch = hasNightMaskMismatch(a, wantDark);
                            needsRecreate = (maskMismatch || (applied != null && applied != switchGeneration))
                                    && (recreated == null || recreated != switchGeneration);
                            APPLIED_GEN.put(a, switchGeneration);
                        }
                        applyToActivityResources(a, mode);
                        applyWindowBarsIfSafsata(a);
                        if (needsRecreate) {
                            scheduleSafeRecreate(a, switchGeneration);
                        }
                    } else {
                        // Auto mode: observe the Activity's actual resolved theme without overriding it.
                        Integer applied;
                        Integer recreated;
                        synchronized (LOCK) {
                            applied = APPLIED_GEN.get(a);
                            recreated = RECREATED_CLASS_GEN.get(clsKey);
                            APPLIED_GEN.put(a, switchGeneration);
                        }
                        if (applied != null && applied != switchGeneration
                                && (recreated == null || recreated != switchGeneration)) {
                            scheduleSafeRecreate(a, switchGeneration);
                        }
                    }
                } catch (Throwable ignored) { }
            }

            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle outState) { }

            @Override public void onActivityDestroyed(Activity a) {
                try {
                    untrack(a);
                    synchronized (LOCK) {
                        APPLIED_GEN.remove(a);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    /** Called by {@link SafsataStyle#setMode(Context, String)} whenever the user switches mode. */
    public static void onModeChanged(Context c, String mode, boolean recreateLiveActivities) {
        Context app = c != null ? c.getApplicationContext() : appRef;
        if (app == null) app = c;
        if (app == null) return;
        applyModeInternal(app, normalizeMode(mode), recreateLiveActivities);
    }

    /** Re-applies the persisted unified Light/Dark mode across Instagram and SAFSATA. */
    public static void requestRefresh() {
        Application app = appRef;
        if (app == null) return;
        applyModeInternal(app, SafsataStyle.getMode(app), true);
    }

    /**
     * Core native sync pipeline:
     * <ol>
     *   <li>Android 12+ (API 31+): {@link UiModeManager#setApplicationNightMode(int)} (official
     *       per-app override; persists natively and switches XML, IGDS, Compose, Prism, WebView).</li>
     *   <li>All versions: {@code AppCompatDelegate.setDefaultNightMode(int)} via reflection
     *       (safe when R8 strips androidx classes inside Instagram).</li>
     *   <li>All versions: night-mask-only {@link Configuration#uiMode} sync on Application
     *       resources (preserves {@link Configuration#colorMode}, Display P3, fontScale, locale).</li>
     *   <li>Live switch: guarded {@link Activity#recreate()} on active Activities whose config
     *       does not yet match (including Activities with {@code configChanges="uiMode"}).</li>
     * </ol>
     */
    private static void applyModeInternal(Context app, String mode, boolean recreateLive) {
        String clean = normalizeMode(mode);
        boolean modeActuallyChanged = !clean.equals(lastAppliedMode);
        lastAppliedMode = clean;
        if (modeActuallyChanged && recreateLive) {
            synchronized (LOCK) {
                switchGeneration++;
                RECREATED_CLASS_GEN.clear();
            }
        }

        // 1) Official per-app Android 12+ (API 31+) night mode API.
        applyUiModeManager(app, clean);

        // 2) AppCompatDelegate night mode via reflection (safe if stripped by R8).
        applyAppCompatNightMode(clean);

        // 3) Sync Application resources night-mask bits ONLY (never alters colorMode / Display P3).
        if (SafsataStyle.MODE_LIGHT.equals(clean)) {
            applyNightMaskToResources(app, false);
        } else if (SafsataStyle.MODE_DARK.equals(clean)) {
            applyNightMaskToResources(app, true);
        } else {
            restoreSystemNightMask(app);
        }

        lastAppliedAt = System.currentTimeMillis();
        Diag.note("theme.unified", "mode=" + clean + " gen=" + switchGeneration
                + " api=" + Build.VERSION.SDK_INT + " recreate=" + recreateLive);

        // 4) Sync live tracked Activities immediately (and recreate Instagram Activities on switch).
        if (recreateLive) {
            final int gen = switchGeneration;
            final boolean isAuto = SafsataStyle.MODE_AUTO.equals(clean);
            MAIN.post(() -> {
                List<Activity> snapshot = snapshotLive();
                int count = 0;
                for (Activity a : snapshot) {
                    if (a == null || a.isFinishing() || a.isDestroyed()) continue;
                    // SAFSATA's own settings Activity calls recreate() directly right after setMode().
                    if (a.getClass().getName().startsWith("venista.")) {
                        count++;
                        continue;
                    }
                    if (!isAuto) {
                        applyToActivityResources(a, clean);
                    } else {
                        restoreSystemNightMask(a);
                    }
                    scheduleSafeRecreate(a, gen);
                    count++;
                }
                lastThemedCount = count;
                InstagramChromeLayout.requestRefresh();
            });
        }
    }

    private static void applyUiModeManager(Context c, String mode) {
        if (Build.VERSION.SDK_INT < 31 || c == null) return;
        try {
            UiModeManager umm = (UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
            if (umm == null) return;
            int target;
            if (SafsataStyle.MODE_LIGHT.equals(mode)) {
                target = UiModeManager.MODE_NIGHT_NO;
            } else if (SafsataStyle.MODE_DARK.equals(mode)) {
                target = UiModeManager.MODE_NIGHT_YES;
            } else {
                target = UiModeManager.MODE_NIGHT_AUTO;
            }
            umm.setApplicationNightMode(target);
        } catch (Throwable t) {
            Diag.note("theme.umm", String.valueOf(t));
        }
    }

    private static void applyAppCompatNightMode(String mode) {
        try {
            int target;
            if (SafsataStyle.MODE_LIGHT.equals(mode)) {
                target = APPCOMPAT_MODE_NIGHT_NO;
            } else if (SafsataStyle.MODE_DARK.equals(mode)) {
                target = APPCOMPAT_MODE_NIGHT_YES;
            } else {
                target = APPCOMPAT_MODE_NIGHT_FOLLOW_SYSTEM;
            }
            Class<?> delegate = Class.forName("androidx.appcompat.app.AppCompatDelegate");
            Method setter = delegate.getMethod("setDefaultNightMode", int.class);
            setter.invoke(null, target);
        } catch (Throwable ignored) {
            // Safe fallback when R8 removes/renames AppCompatDelegate inside Instagram.
        }
    }

    private static void applyToActivityResources(Activity a, String mode) {
        if (a == null) return;
        if (SafsataStyle.MODE_LIGHT.equals(mode)) {
            applyNightMaskToResources(a, false);
        } else if (SafsataStyle.MODE_DARK.equals(mode)) {
            applyNightMaskToResources(a, true);
        }
    }

    /**
     * Updates ONLY {@link Configuration#UI_MODE_NIGHT_MASK} while keeping every other field
     * (especially {@link Configuration#colorMode} / Display P3 wide-color gamut, locale, and
     * fontScale) 100% preserved.
     */
    @SuppressWarnings("deprecation")
    private static void applyNightMaskToResources(Context c, boolean dark) {
        if (c == null) return;
        try {
            Resources res = c.getResources();
            if (res == null) return;
            Configuration current = res.getConfiguration();
            if (current == null) return;
            int targetFlag = dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
            if ((current.uiMode & Configuration.UI_MODE_NIGHT_MASK) == targetFlag) return;
            Configuration next = new Configuration(current);
            next.uiMode = (current.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | targetFlag;
            res.updateConfiguration(next, res.getDisplayMetrics());
        } catch (Throwable ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static void restoreSystemNightMask(Context c) {
        if (c == null) return;
        try {
            Resources sys = Resources.getSystem();
            Resources res = c.getResources();
            if (sys == null || res == null) return;
            int sysFlag = sys.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (sysFlag != Configuration.UI_MODE_NIGHT_NO && sysFlag != Configuration.UI_MODE_NIGHT_YES) {
                return;
            }
            Configuration current = res.getConfiguration();
            if ((current.uiMode & Configuration.UI_MODE_NIGHT_MASK) == sysFlag) return;
            Configuration next = new Configuration(current);
            next.uiMode = (current.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | sysFlag;
            res.updateConfiguration(next, res.getDisplayMetrics());
        } catch (Throwable ignored) { }
    }

    private static boolean hasNightMaskMismatch(Context c, boolean wantDark) {
        try {
            int flag = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            int want = wantDark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
            return flag != want;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void applyWindowBarsIfSafsata(Activity a) {
        if (a != null && a.getClass().getName().startsWith("venista.")) {
            SafsataStyle.applySystemBars(a);
        }
    }

    private static void scheduleSafeRecreate(final Activity a, final int gen) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        String clsKey = a.getClass().getName();
        synchronized (LOCK) {
            Integer prev = RECREATED_CLASS_GEN.get(clsKey);
            if (prev != null && prev == gen) return;
            RECREATED_CLASS_GEN.put(clsKey, gen);
        }
        try {
            Window w = a.getWindow();
            View decor = w != null ? w.getDecorView() : null;
            Runnable task = () -> {
                try {
                    if (!a.isFinishing() && !a.isDestroyed()) {
                        a.recreate();
                    }
                } catch (Throwable t) {
                    Diag.note("theme.recreate", a.getClass().getSimpleName() + ": " + t);
                }
            };
            if (decor != null) decor.post(task);
            else MAIN.post(task);
        } catch (Throwable ignored) { }
    }

    private static void track(Activity a) {
        if (a == null) return;
        synchronized (LOCK) {
            Iterator<WeakReference<Activity>> it = LIVE_ACTIVITIES.iterator();
            while (it.hasNext()) {
                Activity cur = it.next().get();
                if (cur == null) it.remove();
                else if (cur == a) return;
            }
            LIVE_ACTIVITIES.add(new WeakReference<>(a));
        }
    }

    private static void untrack(Activity a) {
        synchronized (LOCK) {
            Iterator<WeakReference<Activity>> it = LIVE_ACTIVITIES.iterator();
            while (it.hasNext()) {
                Activity cur = it.next().get();
                if (cur == null || cur == a) it.remove();
            }
        }
    }

    private static List<Activity> snapshotLive() {
        List<Activity> out = new ArrayList<>();
        synchronized (LOCK) {
            Iterator<WeakReference<Activity>> it = LIVE_ACTIVITIES.iterator();
            while (it.hasNext()) {
                Activity cur = it.next().get();
                if (cur == null) it.remove();
                else out.add(cur);
            }
        }
        return out;
    }

    private static String normalizeMode(String mode) {
        if (SafsataStyle.MODE_LIGHT.equals(mode)) return SafsataStyle.MODE_LIGHT;
        if (SafsataStyle.MODE_DARK.equals(mode)) return SafsataStyle.MODE_DARK;
        return SafsataStyle.MODE_AUTO;
    }

    public static int generation() {
        return switchGeneration;
    }

    public static int lastThemedViews() {
        return lastThemedCount;
    }

    public static String lastScreenName() {
        return lastScreen;
    }

    public static long lastAppliedAt() {
        return lastAppliedAt;
    }
}
