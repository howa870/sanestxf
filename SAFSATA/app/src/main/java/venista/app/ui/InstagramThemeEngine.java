package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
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
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.trace.Trace;

/**
 * Runtime theme engine for Instagram's own Activities, Dialogs, Bottom Sheets, Comment Sheets,
 * Popups, Menus, DM bars, and navigation chrome (never touches SAFSATA's own settings UI).
 *
 * <p>Key guarantees:
 * <ul>
 *   <li>Solid, crisp, opaque surfaces — zero foggy, blurry, or muddy translucent overlays.</li>
 *   <li>Strict WCAG contrast check on every recolored TextView/EditText so text never disappears.</li>
 *   <li>Covers dialogs/sheets/menus/comment sheets across Android 10+ via WindowInspector.</li>
 *   <li>Keeps photos, videos, reels media, avatars, story rings, and native red/brand icons untouched.</li>
 *   <li>Coordinates cleanly with {@link InstagramChromeLayout}'s tab bar hairline LayerDrawable.</li>
 *   <li>Full snapshot &amp; restore when switching back to "Instagram Default".</li>
 * </ul>
 * </p>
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

    /** Triggers an immediate repaint on all attached Instagram Activities and windows. */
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
            w.setBackgroundDrawable(new ColorDrawable(SafsataThemes.ensureOpaque(theme.bg)));
            if (Build.VERSION.SDK_INT >= 21) {
                w.setStatusBarColor(SafsataThemes.ensureOpaque(theme.bg));
                w.setNavigationBarColor(SafsataThemes.ensureOpaque(theme.card));
            }
            if (Build.VERSION.SDK_INT >= 28) {
                w.setNavigationBarDividerColor(SafsataThemes.ensureOpaque(
                        SafsataThemes.blend(theme.card, theme.isLight ? 0xFF000000 : 0xFFFFFFFF, 0.14f)));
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
        final WeakHashMap<EditText, Integer> origHint = new WeakHashMap<>();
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
            if (!forceNext && now - lastRun < 220) return true;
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

                String actName = activity.getClass().getSimpleName().toLowerCase(Locale.ROOT);
                boolean isMediaScreen = actName.contains("reelviewer")
                        || actName.contains("story")
                        || actName.contains("camera")
                        || actName.contains("live");

                captureWindowIfNeeded(win, decor);
                applyWindow(win, theme, isMediaScreen);

                themedCount = 0;
                if (!isMediaScreen) {
                    walk(decor, theme, 0, false, false, SafsataThemes.ensureOpaque(theme.bg));
                }

                // Also theme dialogs, comment sheets, bottom sheets, menus & popups on Android 10+.
                // Even on a Story/Reel screen, opened sheets/comments/menus are cleanly themed.
                if (Build.VERSION.SDK_INT >= 29) {
                    try {
                        List<View> globals = WindowInspector.getGlobalWindowViews();
                        for (View root : globals) {
                            if (root == null || root == decor) continue;
                            if (isSafsataOverlayLayer(root)) continue;
                            // Skip unrelated windows belonging to another Activity class (like SAFSATA settings)
                            if (root.getContext() instanceof Activity && root.getContext() != activity) continue;
                            walk(root, theme, 0, false, true, SafsataThemes.ensureOpaque(theme.card));
                        }
                    } catch (Throwable ignored) { }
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

        private static boolean isSafsataOverlayLayer(View root) {
            Object tag = root.getTag();
            return "ifl_layer".equals(tag);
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
                win.setBackgroundDrawable(new ColorDrawable(bg));
                if (Build.VERSION.SDK_INT >= 21) {
                    win.setStatusBarColor(bg);
                    win.setNavigationBarColor(nav);
                }
                if (Build.VERSION.SDK_INT >= 28) {
                    win.setNavigationBarDividerColor(isMediaScreen
                            ? 0xFF000000
                            : SafsataThemes.ensureOpaque(SafsataThemes.blend(nav, theme.isLight ? 0xFF000000 : 0xFFFFFFFF, 0.14f)));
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

            for (java.util.Map.Entry<EditText, Integer> e : origHint.entrySet()) {
                EditText et = e.getKey();
                Integer col = e.getValue();
                if (et != null && col != null) {
                    try { et.setHintTextColor(col); } catch (Throwable ignored) { }
                }
            }
            origHint.clear();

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

        private void walk(View v, SafsataThemes.ThemeSpec theme, int depth,
                          boolean insideTabBar, boolean isPopupWindow, int currentBg) {
            if (v == null || depth > 30 || v.getVisibility() == View.GONE) return;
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
                int divider = SafsataThemes.ensureOpaque(
                        SafsataThemes.blend(solidCard, theme.isLight ? 0xFF000000 : 0xFFFFFFFF, 0.14f));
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

            if (bg instanceof ColorDrawable) {
                int current = ((ColorDrawable) bg).getColor();
                if (!origBg.containsKey(v)) {
                    if (!isThemeableNeutralBg(current, isBar || isSheet)) return parentBg;
                    origBg.put(v, bg);
                }
                int origColor = current;
                Drawable saved = origBg.get(v);
                if (saved instanceof ColorDrawable) origColor = ((ColorDrawable) saved).getColor();
                int target = mapSurfaceColor(origColor, theme, isBar, isSheet);
                if (current != target) {
                    v.setBackgroundColor(target);
                }
                themedCount++;
                return SafsataThemes.ensureOpaque(target);
            }

            if (bg instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24) {
                try {
                    GradientDrawable gd = (GradientDrawable) bg;
                    ColorStateList csl = gd.getColor();
                    if (csl == null) return parentBg;
                    int current = csl.getDefaultColor();
                    if (!origGradColor.containsKey(v)) {
                        if (!isThemeableNeutralBg(current, isBar || isSheet)) return parentBg;
                        origGradColor.put(v, current);
                    }
                    Integer saved = origGradColor.get(v);
                    int origColor = saved != null ? saved : current;
                    int target = mapSurfaceColor(origColor, theme, isBar, isSheet);
                    if (current != target) {
                        gd.mutate();
                        gd.setColor(target);
                    }
                    themedCount++;
                    return SafsataThemes.ensureOpaque(target);
                } catch (Throwable ignored) { }
            }
            return parentBg;
        }

        private void recolorTabIcon(ImageView iv, SafsataThemes.ThemeSpec theme) {
            try {
                if (!hadImgTint.containsKey(iv)) {
                    hadImgTint.put(iv, Boolean.TRUE);
                    origImgTint.put(iv, iv.getImageTintList());
                }
                String name = safeIdName(iv);
                if (name.contains("avatar") || name.contains("profile_pic") || name.contains("ring")
                        || name.contains("badge") || name.contains("dot") || name.contains("led")) {
                    return;
                }
                boolean selected = iv.isSelected() || (iv.getParent() instanceof View && ((View) iv.getParent()).isSelected());
                int iconColor = selected ? theme.accent : theme.sub;
                iconColor = SafsataThemes.ensureReadable(iconColor, theme.card, 3.0);
                iv.setImageTintList(ColorStateList.valueOf(iconColor));
                themedCount++;
            } catch (Throwable ignored) { }
        }

        private void recolorEditText(EditText et, SafsataThemes.ThemeSpec theme, int bgBehind) {
            try {
                if (!origHint.containsKey(et)) {
                    origHint.put(et, et.getCurrentHintTextColor());
                }
                int readableSub = SafsataThemes.ensureReadable(theme.sub, bgBehind, 3.0);
                et.setHintTextColor(readableSub);
                recolorText(et, theme, bgBehind);
            } catch (Throwable ignored) { }
        }

        private void recolorText(TextView tv, SafsataThemes.ThemeSpec theme, int bgBehind) {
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
                    target = SafsataThemes.ensureReadable(theme.accent, bgBehind, 3.2);
                } else if (isLowSat(orig, 24)) {
                    int lum = luminance(orig);
                    boolean primary = lum >= 210 || lum <= 55;
                    target = SafsataThemes.ensureReadable(primary ? theme.text : theme.sub, bgBehind, primary ? 4.5 : 3.1);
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
                    || name.contains("header_container")
                    || name.equals("tab_bar")
                    || name.equals("main_tab_bar")
                    || name.contains("navigation_bar")
                    || name.contains("composer")
                    || name.contains("thread_header");
        }

        private static boolean isSheetOrMenuName(String name) {
            return name.contains("bottom_sheet")
                    || name.contains("action_sheet")
                    || name.contains("comment_sheet")
                    || name.contains("context_menu")
                    || name.contains("dialog")
                    || name.contains("popup")
                    || name.contains("comment_list");
        }

        private static boolean isThemeableNeutralBg(int color, boolean solidChrome) {
            int a = Color.alpha(color);
            if (a < (solidChrome ? 180 : 210)) return false;
            if (!isLowSat(color, 26)) return false;
            int lum = luminance(color);
            return lum <= 105 || lum >= 205;
        }

        /** Always returns crisp opaque colors so Instagram surfaces never look foggy or muddy. */
        private static int mapSurfaceColor(int origColor, SafsataThemes.ThemeSpec theme, boolean isBar, boolean isSheet) {
            int lum = luminance(origColor);
            if (isBar) return SafsataThemes.ensureOpaque(theme.card);
            if (isSheet) {
                return SafsataThemes.ensureOpaque(lum >= 242 || lum <= 18 ? theme.card : theme.surface);
            }
            if (lum >= 205) {
                if (lum >= 244) return SafsataThemes.ensureOpaque(theme.bg);
                if (lum >= 224) return SafsataThemes.ensureOpaque(theme.card);
                return SafsataThemes.ensureOpaque(theme.surface);
            }
            if (lum <= 22) return SafsataThemes.ensureOpaque(theme.bg);
            if (lum <= 60) return SafsataThemes.ensureOpaque(theme.card);
            return SafsataThemes.ensureOpaque(theme.surface);
        }

        private static boolean isThemeableTextColor(int color) {
            if (Color.alpha(color) < 170) return false;
            if (isInstagramBlue(color)) return true;
            return isLowSat(color, 24);
        }

        private static boolean isInstagramBlue(int color) {
            int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
            return b >= 205 && g >= 105 && g <= 195 && r <= 100;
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
