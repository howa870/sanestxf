package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsetsController;
import android.webkit.WebView;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.trace.Trace;

/**
 * Runtime theme engine for Instagram's own Activities ONLY (never touches SAFSATA UI).
 *
 * Uses the same ActivityLifecycleCallbacks + ViewTreeObserver.OnPreDrawListener pattern
 * as FeedHider / UiHider / Cleaner / BadgePainter inside the patched APK.
 *
 * What this genuinely recolors at runtime (no APK rebuild required):
 * - Window background, Status Bar, Navigation Bar & Divider, and system bar icon contrast
 * - Neutral solid ColorDrawable & GradientDrawable backgrounds on containers, bars, cards & sheets
 * - Bottom tab bar & top action bar surfaces and selected tab icon accents
 * - Standard Android controls (ProgressBar, Switch/CheckBox/RadioButton, SeekBar)
 * - Known Instagram blue links/buttons and neutral primary/secondary TextView colors
 *
 * What it deliberately skips (and honestly discloses in the UI):
 * - Photos, videos, reels media, avatars, story rings, red like hearts, camera/SurfaceView/WebView
 * - Custom Canvas / Litho / Bloks / Jetpack Compose internals that paint outside View backgrounds
 *
 * Original colors/drawables are snapshotted per Activity/View so switching back to
 * "Instagram Default" restores Instagram cleanly without restarting.
 */
public final class InstagramThemeEngine {
    private static final int TAG_WATCHER = 0x7f0f1f12;
    private static final int TAG_TAB_HAIRLINE = 0x7f0f1f16;
    private static final String TAB_HAIRLINE_MARK = "ifl_tab_hairline";

    private static boolean installed;
    private static final List<WeakReference<Watcher>> WATCHERS = new ArrayList<>();
    private static volatile int lastThemedCount;
    private static volatile String lastActivityName = "";
    private static volatile long lastAppliedAt;

    private InstagramThemeEngine() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        // Warm cache from SharedPreferences on startup
        SafsataThemes.current(app);
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (!isInstagramActivity(a)) return;
                attachAndApply(a);
            }
            @Override public void onActivityStarted(Activity a) {
                if (!isInstagramActivity(a)) return;
                attachAndApply(a);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) {
                if (!isInstagramActivity(a)) return;
                SafsataThemes.ThemeSpec theme = SafsataThemes.current(a);
                if (!theme.isDefault) {
                    applyWindowOnly(a, theme);
                }
            }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                try {
                    Window win = a.getWindow();
                    View decor = win != null ? win.getDecorView() : null;
                    if (decor != null) {
                        Object tag = decor.getTag(TAG_WATCHER);
                        if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                            ViewTreeObserver vto = decor.getViewTreeObserver();
                            if (vto != null && vto.isAlive()) {
                                vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                            }
                        }
                        decor.setTag(TAG_WATCHER, null);
                    }
                } catch (Throwable ignored) { }
                synchronized (WATCHERS) {
                    for (int i = WATCHERS.size() - 1; i >= 0; i--) {
                        Watcher w = WATCHERS.get(i).get();
                        if (w == null || w.activity == a) WATCHERS.remove(i);
                    }
                }
            }
        });
    }

    /** Triggers an immediate repaint on all currently attached Instagram Activities. */
    public static void requestRefresh() {
        synchronized (WATCHERS) {
            for (int i = WATCHERS.size() - 1; i >= 0; i--) {
                Watcher w = WATCHERS.get(i).get();
                if (w == null) {
                    WATCHERS.remove(i);
                    continue;
                }
                w.forceNext = true;
            }
        }
    }

    public static int lastThemedViews() {
        return lastThemedCount;
    }

    public static String lastScreenName() {
        return lastActivityName;
    }

    public static long lastAppliedAt() {
        return lastAppliedAt;
    }

    private static boolean isInstagramActivity(Activity a) {
        if (a == null) return false;
        String name = a.getClass().getName();
        return name.startsWith("com.instagram");
    }

    private static void attachAndApply(Activity a) {
        try {
            Window win = a.getWindow();
            if (win == null) return;
            View decor = win.getDecorView();
            if (decor == null) return;
            Watcher w = (Watcher) decor.getTag(TAG_WATCHER);
            if (w == null) {
                w = new Watcher(a);
                decor.setTag(TAG_WATCHER, w);
                decor.getViewTreeObserver().addOnPreDrawListener(w);
                synchronized (WATCHERS) {
                    WATCHERS.add(new WeakReference<>(w));
                }
            }
            w.forceNext = true;
            w.applyNow();
        } catch (Throwable t) {
            Diag.fail("ig.theme.attach", t);
        }
    }

    private static void applyWindowOnly(Activity a, SafsataThemes.ThemeSpec theme) {
        try {
            Window w = a.getWindow();
            if (w == null) return;
            w.setBackgroundDrawable(new ColorDrawable(theme.bg));
            if (Build.VERSION.SDK_INT >= 21) {
                w.setStatusBarColor(theme.bg);
                w.setNavigationBarColor(theme.card);
            }
            if (Build.VERSION.SDK_INT >= 28) {
                w.setNavigationBarDividerColor(theme.stroke);
            }
            setDarkSystemBarIcons(w, theme.isLight);
        } catch (Throwable ignored) { }
    }

    private static void setDarkSystemBarIcons(Window w, boolean lightBg) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    c.setSystemBarsAppearance(lightBg ? mask : 0, mask);
                }
            } else if (Build.VERSION.SDK_INT >= 26) {
                View decor = w.getDecorView();
                int flags = decor.getSystemUiVisibility();
                int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                decor.setSystemUiVisibility(lightBg ? (flags | mask) : (flags & ~mask));
            }
        } catch (Throwable ignored) { }
    }

    private static final class WindowSnapshot {
        Drawable bg;
        int statusColor;
        int navColor;
        int navDivider;
        int sysFlags;
        boolean captured;
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity activity;
        final WindowSnapshot winSnap = new WindowSnapshot();
        final WeakHashMap<View, Drawable> origBg = new WeakHashMap<>();
        final WeakHashMap<View, Integer> origGradColor = new WeakHashMap<>();
        final WeakHashMap<TextView, Integer> origText = new WeakHashMap<>();
        final WeakHashMap<ImageView, ColorStateList> origImgTint = new WeakHashMap<>();
        final WeakHashMap<ImageView, Boolean> hadImgTint = new WeakHashMap<>();
        final WeakHashMap<CompoundButton, ColorStateList> origCompoundTint = new WeakHashMap<>();
        final WeakHashMap<ProgressBar, ColorStateList> origProgTint = new WeakHashMap<>();
        final WeakHashMap<SeekBar, ColorStateList> origSeekTint = new WeakHashMap<>();

        String appliedThemeId = SafsataThemes.DEFAULT_ID;
        int appliedGen = -1;
        long lastRun;
        boolean forceNext;
        int themedCount;

        Watcher(Activity activity) {
            this.activity = activity;
        }

        @Override public boolean onPreDraw() {
            long now = SystemClock.uptimeMillis();
            if (!forceNext && now - lastRun < 200) return true;
            lastRun = now;
            applyNow();
            return true;
        }

        void applyNow() {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                Window win = activity.getWindow();
                if (win == null) return;
                View decor = win.getDecorView();
                if (decor == null) return;

                int gen = SafsataThemes.generation();
                SafsataThemes.ThemeSpec theme = SafsataThemes.current(activity);
                boolean themeChanged = !theme.id.equals(appliedThemeId) || gen != appliedGen;
                if (themeChanged) {
                    forceNext = false;
                }

                if (theme.isDefault) {
                    if (!SafsataThemes.DEFAULT_ID.equals(appliedThemeId)) {
                        restoreAll(win, decor);
                        appliedThemeId = SafsataThemes.DEFAULT_ID;
                        appliedGen = gen;
                        themedCount = 0;
                        lastThemedCount = 0;
                        lastActivityName = activity.getClass().getSimpleName();
                        lastAppliedAt = System.currentTimeMillis();
                        Trace.step("ig.theme", "restored default on " + lastActivityName);
                    }
                    return;
                }

                // Skip full-screen video/story viewers so media & overlays keep true contrast
                String actName = activity.getClass().getSimpleName().toLowerCase(Locale.ROOT);
                boolean isMediaScreen = actName.contains("reelviewer")
                        || actName.contains("story")
                        || actName.contains("camera")
                        || actName.contains("live")
                        || actName.contains("video");

                captureWindowIfNeeded(win, decor);
                applyWindow(win, theme);

                themedCount = 0;
                if (!isMediaScreen) {
                    walk(decor, theme, 0, false);
                }
                appliedThemeId = theme.id;
                appliedGen = gen;
                lastThemedCount = themedCount;
                lastActivityName = activity.getClass().getSimpleName();
                lastAppliedAt = System.currentTimeMillis();
            } catch (Throwable t) {
                Diag.fail("ig.theme.apply", t);
            }
        }

        private void captureWindowIfNeeded(Window win, View decor) {
            if (winSnap.captured) return;
            winSnap.captured = true;
            try {
                winSnap.bg = decor.getBackground();
                if (Build.VERSION.SDK_INT >= 21) {
                    winSnap.statusColor = win.getStatusBarColor();
                    winSnap.navColor = win.getNavigationBarColor();
                }
                if (Build.VERSION.SDK_INT >= 28) {
                    winSnap.navDivider = win.getNavigationBarDividerColor();
                }
                winSnap.sysFlags = decor.getSystemUiVisibility();
            } catch (Throwable ignored) { }
        }

        private void applyWindow(Window win, SafsataThemes.ThemeSpec theme) {
            try {
                win.setBackgroundDrawable(new ColorDrawable(theme.bg));
                if (Build.VERSION.SDK_INT >= 21) {
                    win.setStatusBarColor(theme.bg);
                    win.setNavigationBarColor(theme.card);
                }
                if (Build.VERSION.SDK_INT >= 28) {
                    win.setNavigationBarDividerColor(theme.stroke);
                }
                setDarkSystemBarIcons(win, theme.isLight);
            } catch (Throwable ignored) { }
        }

        private void restoreAll(Window win, View decor) {
            try {
                if (winSnap.captured) {
                    decor.setBackground(winSnap.bg);
                    if (Build.VERSION.SDK_INT >= 21) {
                        win.setStatusBarColor(winSnap.statusColor);
                        win.setNavigationBarColor(winSnap.navColor);
                    }
                    if (Build.VERSION.SDK_INT >= 28) {
                        win.setNavigationBarDividerColor(winSnap.navDivider);
                    }
                    decor.setSystemUiVisibility(winSnap.sysFlags);
                }
            } catch (Throwable ignored) { }

            for (java.util.Map.Entry<View, Drawable> e : origBg.entrySet()) {
                View v = e.getKey();
                if (v != null) {
                    try { v.setBackground(e.getValue()); } catch (Throwable ignored) { }
                }
            }
            origBg.clear();

            for (java.util.Map.Entry<View, Integer> e : origGradColor.entrySet()) {
                View v = e.getKey();
                Integer col = e.getValue();
                if (v != null && col != null && v.getBackground() instanceof GradientDrawable) {
                    try { ((GradientDrawable) v.getBackground()).setColor(col); } catch (Throwable ignored) { }
                }
            }
            origGradColor.clear();

            for (java.util.Map.Entry<TextView, Integer> e : origText.entrySet()) {
                TextView tv = e.getKey();
                Integer col = e.getValue();
                if (tv != null && col != null) {
                    try { tv.setTextColor(col); } catch (Throwable ignored) { }
                }
            }
            origText.clear();

            for (java.util.Map.Entry<ImageView, ColorStateList> e : origImgTint.entrySet()) {
                ImageView iv = e.getKey();
                if (iv != null) {
                    try { iv.setImageTintList(e.getValue()); } catch (Throwable ignored) { }
                }
            }
            origImgTint.clear();
            hadImgTint.clear();

            for (java.util.Map.Entry<CompoundButton, ColorStateList> e : origCompoundTint.entrySet()) {
                CompoundButton cb = e.getKey();
                if (cb != null) {
                    try { cb.setButtonTintList(e.getValue()); } catch (Throwable ignored) { }
                }
            }
            origCompoundTint.clear();

            for (java.util.Map.Entry<ProgressBar, ColorStateList> e : origProgTint.entrySet()) {
                ProgressBar pb = e.getKey();
                if (pb != null && Build.VERSION.SDK_INT >= 21) {
                    try {
                        pb.setIndeterminateTintList(e.getValue());
                        pb.setProgressTintList(e.getValue());
                    } catch (Throwable ignored) { }
                }
            }
            origProgTint.clear();

            for (java.util.Map.Entry<SeekBar, ColorStateList> e : origSeekTint.entrySet()) {
                SeekBar sb = e.getKey();
                if (sb != null && Build.VERSION.SDK_INT >= 21) {
                    try {
                        sb.setThumbTintList(e.getValue());
                        sb.setProgressTintList(e.getValue());
                    } catch (Throwable ignored) { }
                }
            }
            origSeekTint.clear();
        }

        private void walk(View v, SafsataThemes.ThemeSpec theme, int depth, boolean insideTabBar) {
            if (v == null || depth > 28 || v.getVisibility() == View.GONE) return;
            if (v instanceof SurfaceView || v instanceof TextureView
                    || v instanceof VideoView || v instanceof WebView) {
                return;
            }

            String idName = safeIdName(v);
            if (shouldSkipSubtree(idName)) return;

            boolean isChromeBar = isChromeBarName(idName);
            boolean inTab = insideTabBar || isTabBarName(idName);

            // 1. Background surface recoloring (neutral solid backgrounds only)
            recolorBackground(v, theme, isChromeBar || inTab);

            // 2. Controls & icons
            if (v instanceof ImageView && inTab) {
                recolorTabIcon((ImageView) v, theme);
            } else if (v instanceof SeekBar && Build.VERSION.SDK_INT >= 21) {
                SeekBar sb = (SeekBar) v;
                if (!origSeekTint.containsKey(sb)) {
                    origSeekTint.put(sb, sb.getThumbTintList());
                }
                ColorStateList csl = ColorStateList.valueOf(theme.accent);
                sb.setThumbTintList(csl);
                sb.setProgressTintList(csl);
                themedCount++;
            } else if (v instanceof ProgressBar && Build.VERSION.SDK_INT >= 21) {
                ProgressBar pb = (ProgressBar) v;
                if (!origProgTint.containsKey(pb)) {
                    origProgTint.put(pb, pb.getIndeterminateTintList());
                }
                ColorStateList csl = ColorStateList.valueOf(theme.accent);
                pb.setIndeterminateTintList(csl);
                pb.setProgressTintList(csl);
                themedCount++;
            } else if (v instanceof CompoundButton && Build.VERSION.SDK_INT >= 21) {
                CompoundButton cb = (CompoundButton) v;
                if (!origCompoundTint.containsKey(cb)) {
                    origCompoundTint.put(cb, cb.getButtonTintList());
                }
                int[][] states = {{android.R.attr.state_checked}, {}};
                int[] colors = {theme.accent, theme.sub};
                cb.setButtonTintList(new ColorStateList(states, colors));
                themedCount++;
            } else if (v instanceof TextView) {
                recolorText((TextView) v, theme);
            }

            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                int count = g.getChildCount();
                for (int i = 0; i < count; i++) {
                    walk(g.getChildAt(i), theme, depth + 1, inTab);
                }
            }
        }

        private void recolorBackground(View v, SafsataThemes.ThemeSpec theme, boolean isBar) {
            // Do not overwrite InstagramChromeLayout's custom tabBar hairline LayerDrawable.
            if (TAB_HAIRLINE_MARK.equals(v.getTag(TAG_TAB_HAIRLINE))) return;
            Drawable bg = v.getBackground();
            if (bg == null) {
                if (isBar) {
                    if (!origBg.containsKey(v)) origBg.put(v, null);
                    v.setBackgroundColor(theme.card);
                    themedCount++;
                }
                return;
            }
            if (bg instanceof ColorDrawable) {
                int current = ((ColorDrawable) bg).getColor();
                if (!origBg.containsKey(v)) {
                    if (!isThemeableNeutralBg(current)) return;
                    origBg.put(v, bg);
                }
                int origColor = current;
                Drawable saved = origBg.get(v);
                if (saved instanceof ColorDrawable) origColor = ((ColorDrawable) saved).getColor();
                int target = mapSurfaceColor(origColor, theme, isBar);
                if (current != target) {
                    v.setBackgroundColor(target);
                }
                themedCount++;
            } else if (bg instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24) {
                try {
                    GradientDrawable gd = (GradientDrawable) bg;
                    ColorStateList csl = gd.getColor();
                    if (csl == null) return;
                    int current = csl.getDefaultColor();
                    if (!origGradColor.containsKey(v)) {
                        if (!isThemeableNeutralBg(current)) return;
                        origGradColor.put(v, current);
                    }
                    Integer saved = origGradColor.get(v);
                    int origColor = saved != null ? saved : current;
                    int target = mapSurfaceColor(origColor, theme, isBar);
                    if (current != target) {
                        gd.mutate();
                        gd.setColor(target);
                    }
                    themedCount++;
                } catch (Throwable ignored) { }
            }
        }

        private void recolorTabIcon(ImageView iv, SafsataThemes.ThemeSpec theme) {
            try {
                if (!hadImgTint.containsKey(iv)) {
                    hadImgTint.put(iv, Boolean.TRUE);
                    origImgTint.put(iv, iv.getImageTintList());
                }
                String name = safeIdName(iv);
                if (name.contains("avatar") || name.contains("profile_pic") || name.contains("ring")) {
                    return;
                }
                boolean selected = iv.isSelected() || (iv.getParent() instanceof View && ((View) iv.getParent()).isSelected());
                iv.setImageTintList(ColorStateList.valueOf(selected ? theme.accent : theme.sub));
                themedCount++;
            } catch (Throwable ignored) { }
        }

        private void recolorText(TextView tv, SafsataThemes.ThemeSpec theme) {
            try {
                int current = tv.getCurrentTextColor();
                if (!origText.containsKey(tv)) {
                    if (!isThemeableTextColor(current)) return;
                    origText.put(tv, current);
                }
                Integer saved = origText.get(tv);
                int orig = saved != null ? saved : current;
                int target;
                if (isInstagramBlue(orig)) {
                    target = theme.accent;
                } else if (isLowSat(orig, 22)) {
                    int lum = luminance(orig);
                    if (lum >= 115) {
                        // Originally light text (from dark IG mode)
                        target = lum >= 220 ? theme.text : theme.sub;
                    } else {
                        // Originally dark text (from light IG mode)
                        target = lum <= 50 ? theme.text : theme.sub;
                    }
                } else {
                    return;
                }
                if (current != target) {
                    tv.setTextColor(target);
                }
                themedCount++;
            } catch (Throwable ignored) { }
        }

        private static String safeIdName(View v) {
            int id = v.getId();
            if (id == View.NO_ID || id <= 0x7f000000) return "";
            try {
                return v.getResources().getResourceEntryName(id).toLowerCase(Locale.ROOT);
            } catch (Throwable ignored) {
                return "";
            }
        }

        private static boolean shouldSkipSubtree(String name) {
            if (name.isEmpty()) return false;
            return name.contains("video_container")
                    || name.contains("media_container")
                    || name.contains("photo_media")
                    || name.contains("reel_viewer_media")
                    || name.contains("camera_")
                    || name.contains("story_ring")
                    || name.contains("gradient_spinner")
                    || name.contains("avatar_image")
                    || name.contains("profile_pic")
                    || name.contains("sticker_");
        }

        private static boolean isTabBarName(String name) {
            return name.equals("tab_bar")
                    || name.equals("main_tab_bar")
                    || name.equals("tab_bar_container")
                    || name.equals("tab_bar_shadow");
        }

        private static boolean isChromeBarName(String name) {
            return name.contains("action_bar")
                    || name.contains("toolbar")
                    || name.contains("bottom_sheet")
                    || name.contains("header_container")
                    || name.equals("tab_bar")
                    || name.equals("main_tab_bar")
                    || name.contains("navigation_bar");
        }

        private static boolean isThemeableNeutralBg(int color) {
            int a = Color.alpha(color);
            if (a < 210) return false;
            if (!isLowSat(color, 26)) return false;
            int lum = luminance(color);
            // Match Instagram's neutral dark surfaces (dark mode) and neutral light surfaces (light mode)
            return lum <= 96 || lum >= 210;
        }

        private static int mapSurfaceColor(int origColor, SafsataThemes.ThemeSpec theme, boolean isBar) {
            int a = Color.alpha(origColor);
            int lum = luminance(origColor);
            int target;
            if (isBar) {
                target = theme.card;
            } else if (lum >= 210) {
                if (lum >= 244) target = theme.bg;
                else if (lum >= 225) target = theme.card;
                else target = theme.surface;
            } else if (lum <= 22) {
                target = theme.bg;
            } else if (lum <= 58) {
                target = theme.card;
            } else {
                target = theme.surface;
            }
            return a >= 250 ? target : SafsataThemes.withAlpha(target, a);
        }

        private static boolean isThemeableTextColor(int color) {
            if (Color.alpha(color) < 180) return false;
            if (isInstagramBlue(color)) return true;
            // Any opaque low-saturation neutral text (dark on light mode or light on dark mode)
            return isLowSat(color, 22);
        }

        private static boolean isInstagramBlue(int color) {
            int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
            return b >= 210 && g >= 110 && g <= 195 && r <= 95;
        }

        private static boolean isLowSat(int color, int maxDiff) {
            int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            return (max - min) <= maxDiff;
        }

        private static int luminance(int color) {
            return (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000;
        }
    }
}
