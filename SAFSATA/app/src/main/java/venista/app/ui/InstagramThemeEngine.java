package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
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
import android.view.inspector.WindowInspector;
import android.webkit.WebView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.trace.Trace;

/**
 * Runtime theme engine for Instagram's own Activities, Dialogs, Bottom Sheets, Comment Sheets,
 * Popups, Menus, DM bars, buttons, fields, monochrome icons, and navigation chrome (never touches
 * SAFSATA's own settings UI).
 *
 * <p>Key guarantees:
 * <ul>
 *   <li>Solid, crisp, opaque surfaces — zero foggy, blurry, or muddy translucent overlays.</li>
 *   <li>Strict WCAG contrast check on every recolored TextView/EditText/link/icon so text never disappears.</li>
 *   <li>Handles ColorDrawable, GradientDrawable (fill + stroke), LayerDrawable, RippleDrawable,
 *       InsetDrawable, and StateListDrawable (API 29+) so buttons, pills, rows, and sheets stay unified.</li>
 *   <li>Detects recycled RecyclerView rows &amp; direct Theme A -&gt; Theme B switches with zero stale colors.</li>
 *   <li>Keeps photos, videos, reels media, avatars, story rings, and colored brand icons untouched.</li>
 *   <li>Syncs Android 12+ UiModeManager on cold start so Compose/IGDS resources match the saved theme.</li>
 *   <li>Coordinates cleanly with {@link InstagramChromeLayout}'s tab bar hairline LayerDrawable.</li>
 *   <li>Full snapshot &amp; restore when switching back to "Instagram Default".</li>
 * </ul>
 * </p>
 */
public final class InstagramThemeEngine {
    private static final int TAG_WATCHER = 0x7f0f1f12;
    private static final int TAG_TAB_HAIRLINE = 0x7f0f1f16;
    private static final String TAB_HAIRLINE_MARK = "ifl_tab_hairline";
    private static final int MAX_DEPTH = 36;

    private static boolean installed;
    private static final List<WeakReference<Watcher>> WATCHERS = new ArrayList<>();
    private static volatile int lastThemedCount;
    private static volatile String lastActivityName = "";
    private static volatile long lastAppliedAt;

    private InstagramThemeEngine() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        SafsataThemes.attachAppContext(app);
        // Cold-start sync so Android 12+ night mode / Compose resources match the saved theme immediately.
        SafsataThemes.ThemeSpec initial = SafsataThemes.current(app);
        SafsataThemes.syncNightMode(app, initial);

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

    /** Triggers an immediate repaint on all attached Instagram Activities and windows. */
    public static void requestRefresh() {
        final List<Watcher> live = new ArrayList<>();
        synchronized (WATCHERS) {
            for (int i = WATCHERS.size() - 1; i >= 0; i--) {
                Watcher w = WATCHERS.get(i).get();
                if (w == null) {
                    WATCHERS.remove(i);
                    continue;
                }
                w.forceNext = true;
                live.add(w);
            }
        }
        for (final Watcher w : live) {
            try {
                final Activity a = w.activity;
                if (a == null || a.isFinishing() || a.isDestroyed()) continue;
                a.runOnUiThread(() -> {
                    try {
                        Window win = a.getWindow();
                        View decor = win != null ? win.getDecorView() : null;
                        if (decor != null) {
                            w.forceNext = true;
                            w.applyNow();
                            decor.invalidate();
                            decor.postInvalidateOnAnimation();
                        }
                    } catch (Throwable ignored) { }
                });
            } catch (Throwable ignored) { }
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
        return a.getClass().getName().startsWith("com.instagram");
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
            int bg = SafsataThemes.ensureOpaque(theme.bg);
            int nav = SafsataThemes.ensureOpaque(theme.card);
            w.setBackgroundDrawable(new ColorDrawable(bg));
            if (Build.VERSION.SDK_INT >= 21) {
                w.setStatusBarColor(bg);
                w.setNavigationBarColor(nav);
            }
            if (Build.VERSION.SDK_INT >= 28) {
                w.setNavigationBarDividerColor(SafsataThemes.dividerColor(theme));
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

        // Snapshots keyed by Drawable/View for clean restore & recycled-view detection.
        final WeakHashMap<View, Drawable> origBg = new WeakHashMap<>();
        final WeakHashMap<Drawable, Integer> origDrawColor = new WeakHashMap<>();
        final WeakHashMap<Drawable, Integer> lastDrawColor = new WeakHashMap<>();
        final WeakHashMap<TextView, Integer> origText = new WeakHashMap<>();
        final WeakHashMap<TextView, Integer> lastText = new WeakHashMap<>();
        final WeakHashMap<TextView, ColorStateList> origLink = new WeakHashMap<>();
        final WeakHashMap<TextView, ColorStateList> origCompoundDrawTint = new WeakHashMap<>();
        final WeakHashMap<EditText, Integer> origHint = new WeakHashMap<>();
        final WeakHashMap<EditText, Integer> origHighlight = new WeakHashMap<>();
        final WeakHashMap<ImageView, ColorStateList> origImgTint = new WeakHashMap<>();
        final WeakHashMap<ImageView, Integer> lastImgTintColor = new WeakHashMap<>();
        final WeakHashMap<ImageView, Boolean> hadImgTint = new WeakHashMap<>();
        final WeakHashMap<CompoundButton, ColorStateList> origCompoundTint = new WeakHashMap<>();
        final WeakHashMap<ProgressBar, ColorStateList> origProgTint = new WeakHashMap<>();
        final WeakHashMap<SeekBar, ColorStateList> origSeekTint = new WeakHashMap<>();

        String appliedThemeId = SafsataThemes.DEFAULT_ID;
        int appliedGen = -1;
        Boolean appliedLight;
        long lastRun;
        boolean forceNext;
        int themedCount;
        boolean recreatedOnce;

        Watcher(Activity activity) {
            this.activity = activity;
        }

        @Override public boolean onPreDraw() {
            long now = SystemClock.uptimeMillis();
            if (!forceNext && now - lastRun < 450) return true;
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
                boolean polarityFlipped = appliedLight != null
                        && !theme.isDefault
                        && appliedLight.booleanValue() != theme.isLight;

                if (theme.isDefault) {
                    if (!SafsataThemes.DEFAULT_ID.equals(appliedThemeId)) {
                        restoreAll(win, decor);
                        appliedThemeId = SafsataThemes.DEFAULT_ID;
                        appliedGen = gen;
                        appliedLight = null;
                        forceNext = false;
                        themedCount = 0;
                        lastThemedCount = 0;
                        lastActivityName = activity.getClass().getSimpleName();
                        lastAppliedAt = System.currentTimeMillis();
                        Trace.step("ig.theme", "restored default on " + lastActivityName);
                    }
                    return;
                }

                // On Android < 31 (no setApplicationNightMode), recreate once when switching Light <-> Dark
                // on safe non-auth/non-call screens so XML resources reload cleanly.
                if (polarityFlipped && Build.VERSION.SDK_INT < 31 && !recreatedOnce && canSafelyRecreate(activity)) {
                    recreatedOnce = true;
                    appliedThemeId = theme.id;
                    appliedGen = gen;
                    appliedLight = theme.isLight;
                    activity.recreate();
                    return;
                }
                if (themeChanged) {
                    recreatedOnce = false;
                }

                String actName = activity.getClass().getSimpleName().toLowerCase(Locale.ROOT);
                boolean isMediaScreen = isPureMediaActivity(actName);

                captureWindowIfNeeded(win, decor);
                applyWindow(win, theme, isMediaScreen);

                themedCount = 0;
                if (!isMediaScreen) {
                    walk(decor, theme, 0, false, false, SafsataThemes.ensureOpaque(theme.bg));
                }

                // Also theme dialogs, comment sheets, bottom sheets, menus & popups on Android 10+.
                // Even on a Story/Reel viewer screen, opened sheets/comments/menus are cleanly themed.
                if (Build.VERSION.SDK_INT >= 29) {
                    try {
                        List<View> globals = WindowInspector.getGlobalWindowViews();
                        for (View root : globals) {
                            if (root == null || root == decor) continue;
                            if (isSafsataOverlayLayer(root)) continue;
                            if (root.getContext() instanceof Activity && root.getContext() != activity) continue;
                            walk(root, theme, 0, false, true, SafsataThemes.ensureOpaque(theme.card));
                        }
                    } catch (Throwable ignored) { }
                }

                appliedThemeId = theme.id;
                appliedGen = gen;
                appliedLight = theme.isLight;
                forceNext = false;
                lastThemedCount = themedCount;
                lastActivityName = activity.getClass().getSimpleName();
                lastAppliedAt = System.currentTimeMillis();
            } catch (Throwable t) {
                Diag.fail("ig.theme.apply", t);
            }
        }

        private static boolean isPureMediaActivity(String actName) {
            // Avoid matching settings/archive/highlights screens that merely contain "story" or "reel".
            if (actName.contains("setting") || actName.contains("archive") || actName.contains("highlight")
                    || actName.contains("comment") || actName.contains("profile") || actName.contains("direct")) {
                return false;
            }
            return actName.contains("reelviewer")
                    || actName.contains("reel_viewer")
                    || actName.contains("clipsviewer")
                    || actName.contains("storyviewer")
                    || actName.contains("cameraview")
                    || actName.contains("livebroadcast");
        }

        private static boolean canSafelyRecreate(Activity a) {
            String n = a.getClass().getSimpleName().toLowerCase(Locale.ROOT);
            return !n.contains("login") && !n.contains("auth") && !n.contains("challenge")
                    && !n.contains("signup") && !n.contains("call") && !n.contains("rtc")
                    && !n.contains("camera") && !n.contains("live");
        }

        private static boolean isSafsataOverlayLayer(View root) {
            return "ifl_layer".equals(root.getTag());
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

        private void applyWindow(Window win, SafsataThemes.ThemeSpec theme, boolean isMediaScreen) {
            try {
                int bg = isMediaScreen ? 0xFF000000 : SafsataThemes.ensureOpaque(theme.bg);
                int nav = isMediaScreen ? 0xFF000000 : SafsataThemes.ensureOpaque(theme.card);
                View decor = win.getDecorView();
                Drawable curBg = decor != null ? decor.getBackground() : null;
                if (!(curBg instanceof ColorDrawable) || ((ColorDrawable) curBg).getColor() != bg) {
                    win.setBackgroundDrawable(new ColorDrawable(bg));
                }
                if (Build.VERSION.SDK_INT >= 21) {
                    if (win.getStatusBarColor() != bg) win.setStatusBarColor(bg);
                    if (win.getNavigationBarColor() != nav) win.setNavigationBarColor(nav);
                }
                if (Build.VERSION.SDK_INT >= 28) {
                    int div = isMediaScreen ? 0xFF000000 : SafsataThemes.dividerColor(theme);
                    if (win.getNavigationBarDividerColor() != div) win.setNavigationBarDividerColor(div);
                }
                setDarkSystemBarIcons(win, !isMediaScreen && theme.isLight);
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

            for (Map.Entry<View, Drawable> e : origBg.entrySet()) {
                View v = e.getKey();
                if (v != null) {
                    try { v.setBackground(e.getValue()); } catch (Throwable ignored) { }
                }
            }
            origBg.clear();

            for (Map.Entry<Drawable, Integer> e : origDrawColor.entrySet()) {
                Drawable d = e.getKey();
                Integer col = e.getValue();
                if (d == null || col == null) continue;
                try {
                    if (d instanceof ColorDrawable) {
                        ((ColorDrawable) d).setColor(col);
                    } else if (d instanceof GradientDrawable) {
                        ((GradientDrawable) d).setColor(col);
                    }
                } catch (Throwable ignored) { }
            }
            origDrawColor.clear();
            lastDrawColor.clear();

            for (Map.Entry<TextView, Integer> e : origText.entrySet()) {
                TextView tv = e.getKey();
                Integer col = e.getValue();
                if (tv != null && col != null) {
                    try { tv.setTextColor(col); } catch (Throwable ignored) { }
                }
            }
            origText.clear();
            lastText.clear();

            for (Map.Entry<TextView, ColorStateList> e : origLink.entrySet()) {
                TextView tv = e.getKey();
                if (tv != null && e.getValue() != null) {
                    try { tv.setLinkTextColor(e.getValue()); } catch (Throwable ignored) { }
                }
            }
            origLink.clear();

            if (Build.VERSION.SDK_INT >= 23) {
                for (Map.Entry<TextView, ColorStateList> e : origCompoundDrawTint.entrySet()) {
                    TextView tv = e.getKey();
                    if (tv != null) {
                        try { tv.setCompoundDrawableTintList(e.getValue()); } catch (Throwable ignored) { }
                    }
                }
            }
            origCompoundDrawTint.clear();

            for (Map.Entry<EditText, Integer> e : origHint.entrySet()) {
                EditText et = e.getKey();
                Integer col = e.getValue();
                if (et != null && col != null) {
                    try { et.setHintTextColor(col); } catch (Throwable ignored) { }
                }
            }
            origHint.clear();

            for (Map.Entry<EditText, Integer> e : origHighlight.entrySet()) {
                EditText et = e.getKey();
                Integer col = e.getValue();
                if (et != null && col != null) {
                    try { et.setHighlightColor(col); } catch (Throwable ignored) { }
                }
            }
            origHighlight.clear();

            for (Map.Entry<ImageView, ColorStateList> e : origImgTint.entrySet()) {
                ImageView iv = e.getKey();
                if (iv != null) {
                    try { iv.setImageTintList(e.getValue()); } catch (Throwable ignored) { }
                }
            }
            origImgTint.clear();
            lastImgTintColor.clear();
            hadImgTint.clear();

            for (Map.Entry<CompoundButton, ColorStateList> e : origCompoundTint.entrySet()) {
                CompoundButton cb = e.getKey();
                if (cb != null) {
                    try { cb.setButtonTintList(e.getValue()); } catch (Throwable ignored) { }
                }
            }
            origCompoundTint.clear();

            for (Map.Entry<ProgressBar, ColorStateList> e : origProgTint.entrySet()) {
                ProgressBar pb = e.getKey();
                if (pb != null && Build.VERSION.SDK_INT >= 21) {
                    try {
                        pb.setIndeterminateTintList(e.getValue());
                        pb.setProgressTintList(e.getValue());
                    } catch (Throwable ignored) { }
                }
            }
            origProgTint.clear();

            for (Map.Entry<SeekBar, ColorStateList> e : origSeekTint.entrySet()) {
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

        private void walk(View v, SafsataThemes.ThemeSpec theme, int depth,
                          boolean insideTabBar, boolean isPopupWindow, int currentBg) {
            if (v == null || depth > MAX_DEPTH || v.getVisibility() == View.GONE) return;
            if ("ifl_layer".equals(v.getTag())) return;
            if (v instanceof SurfaceView || v instanceof TextureView
                    || v instanceof VideoView || v instanceof WebView) {
                return;
            }

            String idName = safeIdName(v);
            if (shouldSkipSubtree(idName)) return;

            boolean isChromeBar = isChromeBarName(idName);
            boolean isSheetOrMenu = isSheetOrMenuName(idName) || isPopupWindow;
            boolean inTab = insideTabBar || isTabBarName(idName);

            int nextBg = recolorBackground(v, theme, isChromeBar || inTab, isSheetOrMenu, currentBg);

            if (v instanceof ImageView) {
                ImageView iv = (ImageView) v;
                if (inTab) {
                    recolorTabIcon(iv, theme);
                } else {
                    recolorNeutralIcon(iv, idName, theme, nextBg);
                }
            } else if (v instanceof SeekBar && Build.VERSION.SDK_INT >= 21) {
                SeekBar sb = (SeekBar) v;
                if (!origSeekTint.containsKey(sb)) {
                    origSeekTint.put(sb, sb.getThumbTintList());
                }
                int acc = SafsataThemes.ensureReadable(theme.accent, nextBg, 2.8);
                ColorStateList curThumb = sb.getThumbTintList();
                ColorStateList curProg = sb.getProgressTintList();
                if (curThumb == null || curThumb.getDefaultColor() != acc
                        || curProg == null || curProg.getDefaultColor() != acc) {
                    ColorStateList csl = ColorStateList.valueOf(acc);
                    sb.setThumbTintList(csl);
                    sb.setProgressTintList(csl);
                }
                themedCount++;
            } else if (v instanceof ProgressBar && Build.VERSION.SDK_INT >= 21) {
                ProgressBar pb = (ProgressBar) v;
                if (!origProgTint.containsKey(pb)) {
                    origProgTint.put(pb, pb.getIndeterminateTintList());
                }
                int acc = SafsataThemes.ensureReadable(theme.accent, nextBg, 2.8);
                ColorStateList curInd = pb.getIndeterminateTintList();
                ColorStateList curProg = pb.getProgressTintList();
                if (curInd == null || curInd.getDefaultColor() != acc
                        || curProg == null || curProg.getDefaultColor() != acc) {
                    ColorStateList csl = ColorStateList.valueOf(acc);
                    pb.setIndeterminateTintList(csl);
                    pb.setProgressTintList(csl);
                }
                themedCount++;
            } else if (v instanceof CompoundButton && Build.VERSION.SDK_INT >= 21) {
                CompoundButton cb = (CompoundButton) v;
                if (!origCompoundTint.containsKey(cb)) {
                    origCompoundTint.put(cb, cb.getButtonTintList());
                }
                int offCol = SafsataThemes.ensureReadable(theme.sub, nextBg, 2.5);
                ColorStateList curBtn = cb.getButtonTintList();
                int[] checkedState = {android.R.attr.state_checked};
                int[] defaultState = {};
                if (curBtn == null
                        || curBtn.getColorForState(checkedState, 0) != theme.accent
                        || curBtn.getColorForState(defaultState, 0) != offCol) {
                    int[][] states = {checkedState, defaultState};
                    int[] colors = {theme.accent, offCol};
                    cb.setButtonTintList(new ColorStateList(states, colors));
                }
                recolorText(cb, theme, nextBg);
                themedCount++;
            } else if (v instanceof EditText) {
                recolorEditText((EditText) v, theme, nextBg);
            } else if (v instanceof TextView) {
                recolorText((TextView) v, theme, nextBg);
            }

            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                int count = g.getChildCount();
                for (int i = 0; i < count; i++) {
                    walk(g.getChildAt(i), theme, depth + 1, inTab, isPopupWindow, nextBg);
                }
            }
        }

        private int recolorBackground(View v, SafsataThemes.ThemeSpec theme,
                                      boolean isBar, boolean isSheet, int parentBg) {
            Drawable bg = v.getBackground();
            // Coordinate directly with InstagramChromeLayout's tabBar hairline LayerDrawable.
            if (TAB_HAIRLINE_MARK.equals(v.getTag(TAG_TAB_HAIRLINE)) && bg instanceof LayerDrawable) {
                LayerDrawable ld = (LayerDrawable) bg;
                int solidCard = SafsataThemes.ensureOpaque(theme.card);
                int divider = SafsataThemes.dividerColor(theme);
                if (ld.getNumberOfLayers() >= 2) {
                    if (ld.getDrawable(0) instanceof ColorDrawable) {
                        ((ColorDrawable) ld.getDrawable(0)).setColor(solidCard);
                    }
                    if (ld.getDrawable(1) instanceof ColorDrawable) {
                        ((ColorDrawable) ld.getDrawable(1)).setColor(divider);
                    }
                }
                return solidCard;
            }

            if (bg == null) {
                if (isBar) {
                    if (!origBg.containsKey(v)) origBg.put(v, null);
                    int solidCard = SafsataThemes.ensureOpaque(theme.card);
                    v.setBackgroundColor(solidCard);
                    themedCount++;
                    return solidCard;
                }
                return parentBg;
            }

            // First try direct mutable ColorDrawable safely
            if (bg instanceof ColorDrawable) {
                ColorDrawable cd = (ColorDrawable) bg;
                int cur = cd.getColor();
                Integer last = lastDrawColor.get(cd);
                if (!origDrawColor.containsKey(cd) || (last != null && last != cur)) {
                    if (!isThemeableNeutralBg(cur, isBar || isSheet)) return parentBg;
                    if (!origBg.containsKey(v)) origBg.put(v, cd);
                    origDrawColor.put(cd, cur);
                }
                int origColor = origDrawColor.get(cd);
                int target = mapSurfaceColor(origColor, theme, isBar, isSheet);
                if (cur != target) {
                    Drawable mut = cd.mutate();
                    if (mut instanceof ColorDrawable) {
                        ((ColorDrawable) mut).setColor(target);
                        if (mut != cd) {
                            origDrawColor.put(mut, origColor);
                            lastDrawColor.put(mut, target);
                            v.setBackground(mut);
                        } else {
                            lastDrawColor.put(cd, target);
                        }
                    } else {
                        v.setBackgroundColor(target);
                    }
                }
                themedCount++;
                return SafsataThemes.ensureOpaque(target);
            }

            // Unwrap and recolor GradientDrawable, LayerDrawable, RippleDrawable, InsetDrawable, StateListDrawable
            int resolved = recolorDrawableTree(bg, theme, isBar, isSheet, 0);
            if (resolved != Color.TRANSPARENT) {
                themedCount++;
                return SafsataThemes.ensureOpaque(resolved);
            }
            return parentBg;
        }

        private int recolorDrawableTree(Drawable d, SafsataThemes.ThemeSpec theme,
                                        boolean isBar, boolean isSheet, int depth) {
            if (d == null || depth > 4) return Color.TRANSPARENT;

            if (d instanceof ColorDrawable) {
                ColorDrawable cd = (ColorDrawable) d;
                int cur = cd.getColor();
                Integer last = lastDrawColor.get(cd);
                if (!origDrawColor.containsKey(cd) || (last != null && last != cur)) {
                    if (!isThemeableNeutralBg(cur, isBar || isSheet)) return Color.TRANSPARENT;
                    origDrawColor.put(cd, cur);
                }
                int origColor = origDrawColor.get(cd);
                int target = mapSurfaceColor(origColor, theme, isBar, isSheet);
                if (cur != target) {
                    cd.mutate();
                    cd.setColor(target);
                }
                lastDrawColor.put(cd, target);
                return target;
            }

            if (d instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24) {
                try {
                    GradientDrawable gd = (GradientDrawable) d;
                    ColorStateList csl = gd.getColor();
                    int result = Color.TRANSPARENT;
                    if (csl != null) {
                        int cur = csl.getDefaultColor();
                        Integer last = lastDrawColor.get(gd);
                        if (!origDrawColor.containsKey(gd) || (last != null && last != cur)) {
                            if (isThemeableNeutralBg(cur, isBar || isSheet)) {
                                origDrawColor.put(gd, cur);
                            }
                        }
                        if (origDrawColor.containsKey(gd)) {
                            int origColor = origDrawColor.get(gd);
                            int target = mapSurfaceColor(origColor, theme, isBar, isSheet);
                            if (cur != target) {
                                gd.mutate();
                                gd.setColor(target);
                            }
                            lastDrawColor.put(gd, target);
                            result = target;
                        }
                    }
                    return result;
                } catch (Throwable ignored) {
                    return Color.TRANSPARENT;
                }
            }

            if (d instanceof InsetDrawable && Build.VERSION.SDK_INT >= 19) {
                return recolorDrawableTree(((InsetDrawable) d).getDrawable(), theme, isBar, isSheet, depth + 1);
            }

            if (d instanceof LayerDrawable) {
                LayerDrawable ld = (LayerDrawable) d;
                int picked = Color.TRANSPARENT;
                int n = ld.getNumberOfLayers();
                for (int i = 0; i < n; i++) {
                    // Never overwrite ripple mask layers
                    if (d instanceof RippleDrawable && ld.getId(i) == android.R.id.mask) continue;
                    int r = recolorDrawableTree(ld.getDrawable(i), theme, isBar, isSheet, depth + 1);
                    if (r != Color.TRANSPARENT && picked == Color.TRANSPARENT) picked = r;
                }
                return picked;
            }

            if (d instanceof StateListDrawable && Build.VERSION.SDK_INT >= 29) {
                try {
                    StateListDrawable sld = (StateListDrawable) d;
                    int picked = Color.TRANSPARENT;
                    int n = sld.getStateCount();
                    for (int i = 0; i < n; i++) {
                        int r = recolorDrawableTree(sld.getStateDrawable(i), theme, isBar, isSheet, depth + 1);
                        if (r != Color.TRANSPARENT && picked == Color.TRANSPARENT) picked = r;
                    }
                    return picked;
                } catch (Throwable ignored) { }
            }

            return Color.TRANSPARENT;
        }

        private void recolorTabIcon(ImageView iv, SafsataThemes.ThemeSpec theme) {
            try {
                if (!hadImgTint.containsKey(iv)) {
                    hadImgTint.put(iv, Boolean.TRUE);
                    origImgTint.put(iv, iv.getImageTintList());
                }
                String name = safeIdName(iv);
                if (isProtectedImageName(name)) return;
                boolean selected = iv.isSelected() || (iv.getParent() instanceof View && ((View) iv.getParent()).isSelected());
                int iconColor = selected ? theme.accent : theme.sub;
                iconColor = SafsataThemes.ensureReadable(iconColor, theme.card, 3.0);
                ColorStateList cur = iv.getImageTintList();
                if (cur == null || cur.getDefaultColor() != iconColor) {
                    iv.setImageTintList(ColorStateList.valueOf(iconColor));
                }
                lastImgTintColor.put(iv, iconColor);
                themedCount++;
            } catch (Throwable ignored) { }
        }

        /**
         * Safely recolors monochrome UI icons (action bar, DM header, search, menu, back/more arrows)
         * that already carry a neutral tint so icons never disappear on Light/Dark/AMOLED flips,
         * while strictly preserving photos, avatars, hearts, stickers, and colored brand marks.
         */
        private void recolorNeutralIcon(ImageView iv, String name, SafsataThemes.ThemeSpec theme, int bgBehind) {
            try {
                if (isProtectedImageName(name)) return;
                // Wait until measured so unlaid-out photos/thumbnails are never misclassified as icons.
                int w = iv.getWidth();
                int h = iv.getHeight();
                if (w <= 0 || h <= 0) return;
                int maxPx = Math.round(48 * activity.getResources().getDisplayMetrics().density);
                if (w > maxPx || h > maxPx) return;
                if (iv.getDrawable() instanceof android.graphics.drawable.BitmapDrawable) return;
                ColorStateList curTint = iv.getImageTintList();
                if (curTint == null) return; // untinted icons are often multi-color rasters/avatars/logos
                int curColor = curTint.getDefaultColor();
                Integer last = lastImgTintColor.get(iv);
                if (!origImgTint.containsKey(iv) || (last != null && last != curColor)) {
                    if (!isThemeableIconColor(curColor)) return;
                    origImgTint.put(iv, curTint);
                }
                ColorStateList saved = origImgTint.get(iv);
                int orig = saved != null ? saved.getDefaultColor() : curColor;
                int target;
                if (isInstagramBlue(orig)) {
                    target = SafsataThemes.ensureReadable(theme.accent, bgBehind, 3.0);
                } else {
                    int lum = luminance(orig);
                    boolean primary = lum >= 200 || lum <= 60;
                    target = SafsataThemes.ensureReadable(primary ? theme.text : theme.sub, bgBehind, 3.1);
                }
                if (curColor != target) {
                    iv.setImageTintList(ColorStateList.valueOf(target));
                }
                lastImgTintColor.put(iv, target);
                themedCount++;
            } catch (Throwable ignored) { }
        }

        private void recolorEditText(EditText et, SafsataThemes.ThemeSpec theme, int bgBehind) {
            try {
                if (!origHint.containsKey(et)) {
                    origHint.put(et, et.getCurrentHintTextColor());
                }
                if (!origHighlight.containsKey(et)) {
                    origHighlight.put(et, et.getHighlightColor());
                }
                int readableSub = SafsataThemes.ensureReadable(theme.sub, bgBehind, 3.0);
                if (et.getCurrentHintTextColor() != readableSub) {
                    et.setHintTextColor(readableSub);
                }
                int hl = SafsataThemes.withAlpha(theme.accent, 0x44);
                if (et.getHighlightColor() != hl) {
                    et.setHighlightColor(hl);
                }
                recolorText(et, theme, bgBehind);
            } catch (Throwable ignored) { }
        }

        private void recolorText(TextView tv, SafsataThemes.ThemeSpec theme, int bgBehind) {
            try {
                int current = tv.getCurrentTextColor();
                Integer last = lastText.get(tv);
                if (!origText.containsKey(tv) || (last != null && last != current)) {
                    if (!isThemeableTextColor(current)) return;
                    origText.put(tv, current);
                }
                Integer saved = origText.get(tv);
                int orig = saved != null ? saved : current;
                int target;
                if (isInstagramBlue(orig)) {
                    target = SafsataThemes.ensureReadable(theme.accent, bgBehind, 3.2);
                } else if (isLowSat(orig, 34)) {
                    int lum = luminance(orig);
                    boolean primary = lum >= 200 || lum <= 65;
                    target = SafsataThemes.ensureReadable(primary ? theme.text : theme.sub, bgBehind, primary ? 4.5 : 3.1);
                } else {
                    return;
                }
                if (current != target) {
                    tv.setTextColor(target);
                }
                lastText.put(tv, target);

                // Keep link text color aligned with the theme accent (only mutate when changed)
                int linkCol = SafsataThemes.ensureReadable(theme.accent, bgBehind, 3.1);
                if (!origLink.containsKey(tv)) {
                    origLink.put(tv, tv.getLinkTextColors());
                }
                ColorStateList curLink = tv.getLinkTextColors();
                if (curLink == null || curLink.getDefaultColor() != linkCol) {
                    tv.setLinkTextColor(linkCol);
                }

                // Tint neutral compound drawables (icons inside buttons, menu items, search pills)
                if (Build.VERSION.SDK_INT >= 23) {
                    ColorStateList cdt = tv.getCompoundDrawableTintList();
                    if (cdt != null && isThemeableIconColor(cdt.getDefaultColor())) {
                        if (!origCompoundDrawTint.containsKey(tv)) {
                            origCompoundDrawTint.put(tv, cdt);
                        }
                        if (cdt.getDefaultColor() != target) {
                            tv.setCompoundDrawableTintList(ColorStateList.valueOf(target));
                        }
                    }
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

        private static boolean isProtectedImageName(String name) {
            if (name.isEmpty()) return false;
            return name.contains("avatar")
                    || name.contains("profile_pic")
                    || name.contains("photo")
                    || name.contains("media")
                    || name.contains("thumbnail")
                    || name.contains("cover")
                    || name.contains("ring")
                    || name.contains("sticker")
                    || name.contains("emoji")
                    || name.contains("badge")
                    || name.contains("dot")
                    || name.contains("led")
                    || name.contains("verified")
                    || name.contains("video")
                    || name.contains("reel")
                    || name.contains("clip")
                    || name.contains("carousel")
                    || name.contains("story_avatar")
                    || name.contains("story_ring")
                    || name.contains("feed_image");
        }

        private static boolean shouldSkipSubtree(String name) {
            if (name.isEmpty()) return false;
            return name.contains("video_container")
                    || name.contains("video_view")
                    || name.contains("media_container")
                    || name.contains("media_group")
                    || name.contains("photo_media")
                    || name.contains("feed_image")
                    || name.contains("carousel_media")
                    || name.contains("reel_viewer_media")
                    || name.contains("reel_player")
                    || name.contains("clips_viewer")
                    || name.contains("story_viewer")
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
                    || name.contains("header_container")
                    || name.equals("tab_bar")
                    || name.equals("main_tab_bar")
                    || name.contains("navigation_bar")
                    || name.contains("composer")
                    || name.contains("thread_header")
                    || name.contains("search_bar")
                    || name.contains("reply_bar")
                    || name.contains("input_bar");
        }

        private static boolean isSheetOrMenuName(String name) {
            return name.contains("bottom_sheet")
                    || name.contains("action_sheet")
                    || name.contains("comment_sheet")
                    || name.contains("context_menu")
                    || name.contains("dialog")
                    || name.contains("popup")
                    || name.contains("comment_list")
                    || name.contains("modal_")
                    || name.contains("sheet_")
                    || name.contains("menu_")
                    || name.contains("popover")
                    || name.contains("snackbar")
                    || name.contains("tray");
        }

        private static boolean isThemeableNeutralBg(int color, boolean solidChrome) {
            int a = Color.alpha(color);
            if (a < (solidChrome ? 175 : 205)) return false;
            if (!isLowSat(color, 34)) return false;
            int lum = luminance(color);
            // Close the mid-gray gap so neutral gray dividers, pills & elevated cards stay unified.
            return lum <= 135 || lum >= 185;
        }

        /** Always returns crisp opaque colors so Instagram surfaces never look foggy or muddy. */
        private static int mapSurfaceColor(int origColor, SafsataThemes.ThemeSpec theme, boolean isBar, boolean isSheet) {
            int lum = luminance(origColor);
            if (isBar) return SafsataThemes.ensureOpaque(theme.card);
            if (isSheet) {
                return SafsataThemes.ensureOpaque(lum >= 242 || lum <= 18 ? theme.card : theme.surface);
            }
            if (lum >= 185) {
                if (lum >= 244) return SafsataThemes.ensureOpaque(theme.bg);
                if (lum >= 220) return SafsataThemes.ensureOpaque(theme.card);
                return SafsataThemes.ensureOpaque(theme.surface);
            }
            if (lum <= 20) return SafsataThemes.ensureOpaque(theme.bg);
            if (lum <= 64) return SafsataThemes.ensureOpaque(theme.card);
            return SafsataThemes.ensureOpaque(theme.surface);
        }

        private static boolean isThemeableTextColor(int color) {
            if (Color.alpha(color) < 165) return false;
            if (isInstagramBlue(color)) return true;
            return isLowSat(color, 34);
        }

        private static boolean isThemeableIconColor(int color) {
            if (Color.alpha(color) < 150) return false;
            if (isInstagramBlue(color)) return true;
            return isLowSat(color, 34);
        }

        private static boolean isInstagramBlue(int color) {
            int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
            // Covers IG/Meta primary blues: #0095F6, #0064E0, #3897F0, #4599FF, #1877F2
            return b >= 195 && g >= 85 && g <= 205 && r <= 110;
        }

        private static boolean isLowSat(int color, int maxDiff) {
            int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            return (max - min) <= maxDiff;
        }

        private static int luminance(int color) {
            return SafsataThemes.luminance(color);
        }
    }
}
