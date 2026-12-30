package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Single source of truth for the SAFSATA ULTRA LUXURY design system.
 *
 * <p>Single source of truth for SAFSATA design tokens and unified Light/Dark mode state.
 * Preserves {@link android.content.res.Configuration#colorMode} / Display P3 and media colors.</p>
 *
 * <p>Two calm themes ONLY (Light and Dark), plus Auto (follows the system/Instagram night state).
 * Switching mode via {@link #setMode(Context, String)} updates BOTH Instagram's native UI
 * (through {@link InstagramThemeEngine}) and all SAFSATA windows, dialogs, menus, and badges.</p>
 */
public final class SafsataStyle {
    public static final String PREFS = "ifl_look";
    public static final String KEY_UI_MODE = "safsata_ui_mode";
    private static final String KEY_LAST_IG_DARK = "safsata_last_ig_dark";

    public static final String MODE_AUTO = "auto";
    public static final String MODE_LIGHT = "light";
    public static final String MODE_DARK = "dark";

    // Dual-mode palette tokens (INSTAVION Luxury Obsidian Black & Gold / Clean Ivory & Rich Antique Gold)
    public static final int LIGHT_BG = 0xFFF8F4EA;
    public static final int LIGHT_CARD = 0xFFFFFFFF;
    public static final int LIGHT_SURFACE = 0xFFF1EBDD;
    public static final int LIGHT_STROKE = 0x47C69214;
    public static final int LIGHT_DIVIDER = 0x26B08010;
    public static final int LIGHT_TEXT = 0xFF17130E;
    public static final int LIGHT_SUB = 0xFF5A4E3C;
    public static final int LIGHT_ACCENT = 0xFFB8860B;
    public static final int LIGHT_ACCENT_SOFT = 0x1CD4A017;
    public static final int LIGHT_SUCCESS = 0xFF197A42;
    public static final int LIGHT_DANGER = 0xFFC62828;
    public static final int LIGHT_RIPPLE = 0x1FC69214;
    public static final int LIGHT_SWITCH_OFF = 0xFFCFCAC2;

    public static final int DARK_BG = 0xFF070706;
    public static final int DARK_CARD = 0xFF141311;
    public static final int DARK_SURFACE = 0xFF1E1C18;
    public static final int DARK_STROKE = 0x52D9AD36;
    public static final int DARK_DIVIDER = 0x2AD9AD36;
    public static final int DARK_TEXT = 0xFFFAF6EC;
    public static final int DARK_SUB = 0xFFBCB3A2;
    public static final int DARK_ACCENT = 0xFFF0C649;
    public static final int DARK_ACCENT_SOFT = 0x26E0B43E;
    public static final int DARK_SUCCESS = 0xFF34C759;
    public static final int DARK_DANGER = 0xFFFF5A52;
    public static final int DARK_RIPPLE = 0x28F0C649;
    public static final int DARK_SWITCH_OFF = 0xFF3A3834;

    // Unified geometry (dp)
    public static final int R_CARD = 18;
    public static final int R_BTN = 14;
    public static final int R_BTN_SM = 12;
    public static final int R_SHEET = 24;
    public static final int R_ICON = 10;
    public static final int H_BTN_PRIMARY = 46;
    public static final int H_BTN_SECONDARY = 36;
    public static final int PAD_SCREEN = 16;
    public static final int GAP_CARD = 12;

    private static final AtomicInteger GENERATION = new AtomicInteger(1);
    private static volatile Boolean detectedIgDark;
    private static volatile boolean observerInstalled;

    private SafsataStyle() {}

    /** Color bundle for one resolved mode (Light or Dark). */
    public static final class Palette {
        public final boolean dark;
        public final int bg;
        public final int card;
        public final int surface;
        public final int stroke;
        public final int divider;
        public final int text;
        public final int sub;
        public final int accent;
        public final int accentSoft;
        public final int success;
        public final int danger;
        public final int ripple;
        public final int switchOff;

        private Palette(boolean dark) {
            this.dark = dark;
            this.bg = dark ? DARK_BG : LIGHT_BG;
            this.card = dark ? DARK_CARD : LIGHT_CARD;
            this.surface = dark ? DARK_SURFACE : LIGHT_SURFACE;
            this.stroke = dark ? DARK_STROKE : LIGHT_STROKE;
            this.divider = dark ? DARK_DIVIDER : LIGHT_DIVIDER;
            this.text = dark ? DARK_TEXT : LIGHT_TEXT;
            this.sub = dark ? DARK_SUB : LIGHT_SUB;
            this.accent = dark ? DARK_ACCENT : LIGHT_ACCENT;
            this.accentSoft = dark ? DARK_ACCENT_SOFT : LIGHT_ACCENT_SOFT;
            this.success = dark ? DARK_SUCCESS : LIGHT_SUCCESS;
            this.danger = dark ? DARK_DANGER : LIGHT_DANGER;
            this.ripple = dark ? DARK_RIPPLE : LIGHT_RIPPLE;
            this.switchOff = dark ? DARK_SWITCH_OFF : LIGHT_SWITCH_OFF;
        }
    }

    private static final Palette LIGHT_PALETTE = new Palette(false);
    private static final Palette DARK_PALETTE = new Palette(true);

    public static Palette palette(boolean dark) {
        return dark ? DARK_PALETTE : LIGHT_PALETTE;
    }

    public static Palette palette(Context c) {
        return palette(isDark(c));
    }

    public static int generation() {
        return GENERATION.get();
    }

    /** Installs a lightweight read-only observer tracking Instagram's real Light/Dark state. */
    public static void start(Application app) {
        if (observerInstalled || app == null) return;
        observerInstalled = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.getClass().getName().startsWith("venista.")) return;
                observeInstagramActivity(a);
                // Re-sample shortly after resume once Instagram finishes painting its theme surface.
                try {
                    View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
                    if (decor != null) {
                        decor.postDelayed(() -> {
                            try {
                                if (!a.isFinishing() && !a.isDestroyed()) observeInstagramActivity(a);
                            } catch (Throwable ignored) { }
                        }, 180L);
                    }
                } catch (Throwable ignored) { }
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    /** Read-only sampling of an Instagram Activity's real Light/Dark surface color. */
    public static void observeInstagramActivity(Activity a) {
        if (a == null || a.getClass().getName().startsWith("venista.")) return;
        try {
            Window w = a.getWindow();
            if (w == null) return;
            View decor = w.getDecorView();
            if (decor == null) return;

            int sampled = sampleOpaqueBackground(decor.findViewById(android.R.id.content), a);
            if (sampled == Color.TRANSPARENT) {
                String[] bars = {"action_bar", "action_bar_container", "toolbar", "header_container"};
                for (String name : bars) {
                    int id = a.getResources().getIdentifier(name, "id", a.getPackageName());
                    if (id == 0) continue;
                    View bar = decor.findViewById(id);
                    if (bar != null && bar.isShown()) {
                        sampled = sampleOpaqueBackground(bar, a);
                        if (sampled != Color.TRANSPARENT) break;
                    }
                }
            }
            if (sampled == Color.TRANSPARENT) {
                sampled = sampleOpaqueBackground(decor, a);
            }
            if (sampled != Color.TRANSPARENT) {
                reportInstagramSurface(a, sampled);
                return;
            }
            int flags = a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (flags == Configuration.UI_MODE_NIGHT_YES) {
                reportInstagramDark(a, true);
            } else if (flags == Configuration.UI_MODE_NIGHT_NO) {
                reportInstagramDark(a, false);
            }
        } catch (Throwable ignored) { }
    }

    /** Updates cached Instagram Light/Dark state from a sampled opaque Instagram background color. */
    public static void reportInstagramSurface(Context c, int opaqueBgColor) {
        if (opaqueBgColor == Color.TRANSPARENT) return;
        reportInstagramDark(c, isDarkColor(opaqueBgColor));
    }

    /** Records Instagram's observed Light/Dark state without altering Instagram's own UI. */
    public static void reportInstagramDark(Context c, boolean igDark) {
        Boolean prev = detectedIgDark;
        detectedIgDark = igDark;
        if (prev != null && prev == igDark) return;
        if (c != null) {
            try {
                c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_LAST_IG_DARK, igDark)
                        .apply();
            } catch (Throwable ignored) { }
        }
        if (MODE_AUTO.equals(getMode(c))) {
            GENERATION.incrementAndGet();
            InstagramChromeLayout.requestRefresh();
        }
    }

    public static boolean isDarkColor(int color) {
        return relLuminance(color) < 0.45;
    }

    private static double relLuminance(int color) {
        double r = linearize(Color.red(color) / 255.0);
        double g = linearize(Color.green(color) / 255.0);
        double b = linearize(Color.blue(color) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearize(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static int sampleOpaqueBackground(View v, Context c) {
        if (v != null) {
            int col = extractSolidColor(v.getBackground());
            if (col != Color.TRANSPARENT && Color.alpha(col) >= 220) {
                return Color.rgb(Color.red(col), Color.green(col), Color.blue(col));
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                int limit = Math.min(g.getChildCount(), 4);
                for (int i = 0; i < limit; i++) {
                    View ch = g.getChildAt(i);
                    if (ch == null || !ch.isShown()) continue;
                    int cc = extractSolidColor(ch.getBackground());
                    if (cc != Color.TRANSPARENT && Color.alpha(cc) >= 220) {
                        return Color.rgb(Color.red(cc), Color.green(cc), Color.blue(cc));
                    }
                }
            }
        }
        try {
            if (c != null && c.getTheme() != null) {
                TypedValue tv = new TypedValue();
                if (c.getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true)) {
                    if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                        return Color.rgb(Color.red(tv.data), Color.green(tv.data), Color.blue(tv.data));
                    }
                }
            }
        } catch (Throwable ignored) { }
        return Color.TRANSPARENT;
    }

    private static int extractSolidColor(Drawable d) {
        if (d == null) return Color.TRANSPARENT;
        if (d instanceof ColorDrawable) return ((ColorDrawable) d).getColor();
        if (d instanceof LayerDrawable) {
            LayerDrawable ld = (LayerDrawable) d;
            if (ld.getNumberOfLayers() > 0) return extractSolidColor(ld.getDrawable(0));
        }
        if (d instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24) {
            ColorStateList csl = ((GradientDrawable) d).getColor();
            if (csl != null) return csl.getDefaultColor();
        }
        return Color.TRANSPARENT;
    }

    /** Returns the saved SAFSATA-only mode: {@code "auto"}, {@code "light"}, or {@code "dark"}. */
    public static String getMode(Context c) {
        if (c == null) return MODE_AUTO;
        try {
            SharedPreferences sp = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String m = sp.getString(KEY_UI_MODE, MODE_AUTO);
            if (MODE_LIGHT.equals(m) || MODE_DARK.equals(m) || MODE_AUTO.equals(m)) return m;
        } catch (Throwable ignored) { }
        return MODE_AUTO;
    }

    /** Persists unified mode and applies it to BOTH Instagram's native engine and SAFSATA UI. */
    public static void setMode(Context c, String mode) {
        String clean = (MODE_LIGHT.equals(mode) || MODE_DARK.equals(mode)) ? mode : MODE_AUTO;
        if (c != null) {
            try {
                c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_UI_MODE, clean)
                        .putString(SafsataThemes.KEY_THEME_ID, clean)
                        .commit();
            } catch (Throwable ignored) { }
        }
        GENERATION.incrementAndGet();
        InstagramThemeEngine.onModeChanged(c, clean, true);
        InstagramChromeLayout.requestRefresh();
    }

    /** Reads Instagram/system configuration night state (read-only; never forces dark when undefined). */
    public static boolean isSystemDark(Context c) {
        try {
            if (c != null) {
                int flags = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                if (flags == Configuration.UI_MODE_NIGHT_YES) return true;
                if (flags == Configuration.UI_MODE_NIGHT_NO) return false;
            }
            int sysFlags = Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (sysFlags == Configuration.UI_MODE_NIGHT_YES) return true;
            if (sysFlags == Configuration.UI_MODE_NIGHT_NO) return false;
        } catch (Throwable ignored) { }
        return false;
    }

    /** Resolves whether SAFSATA UIs should currently render in Dark mode. */
    public static boolean isDark(Context c) {
        String mode = getMode(c);
        if (MODE_LIGHT.equals(mode)) return false;
        if (MODE_DARK.equals(mode)) return true;

        // Auto mode: prioritize live observed Instagram surface luminance over system config.
        Boolean live = detectedIgDark;
        if (live != null) return live;
        if (c != null) {
            try {
                SharedPreferences sp = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                if (sp.contains(KEY_LAST_IG_DARK)) {
                    return sp.getBoolean(KEY_LAST_IG_DARK, false);
                }
            } catch (Throwable ignored) { }
        }
        return isSystemDark(c);
    }

    /** Platform AlertDialog theme strictly aligned with SAFSATA's resolved Light/Dark mode. */
    public static int dialogTheme(Context c) {
        return isDark(c)
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
    }

    /** Platform NoActionBar Activity theme strictly aligned with SAFSATA's resolved Light/Dark mode. */
    public static int activityTheme(Context c) {
        return isDark(c)
                ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar;
    }

    /** Human-readable localized label for the active SAFSATA UI mode. */
    public static String modeLabel(Context c) {
        boolean ar = isArabic();
        String m = getMode(c);
        boolean darkNow = isDark(c);
        if (MODE_LIGHT.equals(m)) return ar ? "نهاري" : "Light";
        if (MODE_DARK.equals(m)) return ar ? "ليلي" : "Dark";
        return ar
                ? ("تلقائي · " + (darkNow ? "ليلي الآن" : "نهاري الآن"))
                : ("Auto · " + (darkNow ? "Dark now" : "Light now"));
    }

    /** Applies status and navigation bar colors strictly to a SAFSATA Activity window. */
    public static void applySystemBars(Activity a) {
        if (a == null) return;
        try {
            boolean dark = isDark(a);
            Palette p = palette(dark);
            Window w = a.getWindow();
            if (w == null) return;
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
            w.setStatusBarColor(p.bg);
            w.setNavigationBarColor(p.bg);
            View decor = w.getDecorView();
            if (decor != null) {
                if (Build.VERSION.SDK_INT >= 30) {
                    WindowInsetsController ctl = decor.getWindowInsetsController();
                    if (ctl != null) {
                        int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                        ctl.setSystemBarsAppearance(dark ? 0 : mask, mask);
                    }
                } else {
                    int flags = decor.getSystemUiVisibility();
                    int lightMask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= 26) {
                        lightMask |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                    decor.setSystemUiVisibility(dark ? (flags & ~lightMask) : (flags | lightMask));
                }
            }
        } catch (Throwable ignored) { }
    }

    public static boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isRtl(Context c) {
        try {
            return c.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return isArabic();
        }
    }

    public static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static float dpF(Context c, float value) {
        return value * c.getResources().getDisplayMetrics().density;
    }

    public static int strokePx(Context c) {
        return Math.max(1, Math.round(0.75f * c.getResources().getDisplayMetrics().density));
    }

    public static int hairlinePx(Context c) {
        return Math.max(1, Math.round(0.5f * c.getResources().getDisplayMetrics().density));
    }

    public static Typeface typeface(boolean medium) {
        Typeface base = Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL);
        try {
            Typeface mapped = venista.app.font.FontManager.map(base);
            if (mapped != null) return mapped;
        } catch (Throwable ignored) { }
        return base != null ? base : (medium ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    public static GradientDrawable roundedBg(int fill, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    public static GradientDrawable cardBg(Context c, boolean dark) {
        return cardBg(c, dark, R_CARD);
    }

    public static GradientDrawable cardBg(Context c, boolean dark, int radiusDp) {
        Palette p = palette(dark);
        return roundedBg(p.card, dpF(c, radiusDp), p.stroke, strokePx(c));
    }

    public static GradientDrawable surfaceBg(Context c, boolean dark, int radiusDp) {
        Palette p = palette(dark);
        return roundedBg(p.surface, dpF(c, radiusDp), p.stroke, hairlinePx(c));
    }

    public static GradientDrawable sheetBg(Context c, boolean dark) {
        Palette p = palette(dark);
        float r = dpF(c, R_SHEET);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(p.card);
        d.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        d.setStroke(strokePx(c), p.stroke);
        return d;
    }

    public static Drawable ripple(Context c, Drawable content, int cornerDp, boolean dark) {
        Palette p = palette(dark);
        if (Build.VERSION.SDK_INT >= 21) {
            GradientDrawable mask = roundedBg(Color.WHITE, dpF(c, cornerDp), 0, 0);
            return new RippleDrawable(ColorStateList.valueOf(p.ripple), content, mask);
        }
        return content;
    }

    public static LinearLayout card(Context c, boolean dark) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(cardBg(c, dark, R_CARD));
        if (Build.VERSION.SDK_INT >= 21) box.setClipToOutline(true);
        return box;
    }

    public static View divider(Context c, boolean dark, int horizontalMarginDp) {
        Palette p = palette(dark);
        View line = new View(c);
        line.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, hairlinePx(c));
        lp.setMarginStart(dp(c, horizontalMarginDp));
        lp.setMarginEnd(dp(c, horizontalMarginDp));
        line.setLayoutParams(lp);
        return line;
    }

    public static TextView text(Context c, String value, float sp, int color, boolean medium) {
        TextView tv = new TextView(c);
        tv.setText(value);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(typeface(medium));
        tv.setIncludeFontPadding(false);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return tv;
    }

    public static TextView sectionLabel(Context c, String label, boolean dark) {
        Palette p = palette(dark);
        TextView tv = text(c, label, 11.5f, p.sub, true);
        tv.setPadding(dp(c, 6), 0, dp(c, 6), dp(c, 8));
        if (Build.VERSION.SDK_INT >= 21) tv.setLetterSpacing(0.03f);
        return tv;
    }

    /** Refined metallic gold gradient drawable for primary luxury actions and active states. */
    public static GradientDrawable goldGradientBg(Context c, boolean dark, int radiusDp, int strokeColor, int strokePx) {
        int[] colors = dark
                ? new int[]{0xFFF8D86B, 0xFFE8BA34, 0xFFC89614}
                : new int[]{0xFFD9A624, 0xFFB8860B, 0xFF946904};
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dpF(c, radiusDp));
        if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
            d.setStroke(strokePx, strokeColor);
        }
        return d;
    }

    /** Primary luxury action button (46dp height, 14dp radius, refined metallic gold gradient). */
    public static TextView primaryButton(Context c, String label, boolean dark, View.OnClickListener onClick) {
        int fg = dark ? 0xFF161108 : Color.WHITE;
        TextView btn = text(c, label, 14f, fg, true);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinHeight(dp(c, H_BTN_PRIMARY));
        btn.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        btn.setBackground(ripple(c, goldGradientBg(c, dark, R_BTN, 0, 0), R_BTN, dark));
        if (onClick != null) btn.setOnClickListener(onClick);
        applyPressScale(btn);
        return btn;
    }

    /** Secondary neutral action button (38dp height, 12dp radius). */
    public static TextView secondaryButton(Context c, String label, boolean dark, View.OnClickListener onClick) {
        Palette p = palette(dark);
        TextView btn = text(c, label, 13f, p.text, true);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinHeight(dp(c, 40));
        btn.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        btn.setBackground(ripple(c, surfaceBg(c, dark, R_BTN_SM), R_BTN_SM, dark));
        if (onClick != null) btn.setOnClickListener(onClick);
        applyPressScale(btn);
        return btn;
    }

    /** Calm danger button (delete/reset destructive actions). */
    public static TextView dangerButton(Context c, String label, boolean dark, View.OnClickListener onClick) {
        Palette p = palette(dark);
        int soft = dark ? 0x26FF453A : 0x16C62828;
        int stroke = dark ? 0x4AFF453A : 0x33C62828;
        TextView btn = text(c, label, 13f, p.danger, true);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinHeight(dp(c, 40));
        btn.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        btn.setBackground(ripple(c, roundedBg(soft, dpF(c, R_BTN_SM), stroke, strokePx(c)), R_BTN_SM, dark));
        if (onClick != null) btn.setOnClickListener(onClick);
        applyPressScale(btn);
        return btn;
    }

    /** Filter chip (36dp height, 12dp radius). */
    public static TextView chip(Context c, String label, boolean selected, boolean dark, View.OnClickListener onClick) {
        Palette p = palette(dark);
        int selFg = dark ? 0xFF161108 : Color.WHITE;
        TextView tv = text(c, label, 12.5f, selected ? selFg : p.text, selected);
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tv.setSingleLine(true);
        tv.setMinHeight(dp(c, H_BTN_SECONDARY));
        tv.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        GradientDrawable bg = selected
                ? goldGradientBg(c, dark, R_BTN_SM, 0, 0)
                : roundedBg(p.surface, dpF(c, R_BTN_SM), p.stroke, hairlinePx(c));
        tv.setBackground(ripple(c, bg, R_BTN_SM, dark));
        if (onClick != null) tv.setOnClickListener(onClick);
        return tv;
    }

    /** Top handle bar for bottom sheets (36x4dp). */
    public static View dialogHandle(Context c, boolean dark) {
        View handle = new View(c);
        handle.setBackground(roundedBg(dark ? 0x66F0C649 : 0x55B8860B, dpF(c, 2), 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 36), dp(c, 4));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(c, 14);
        handle.setLayoutParams(lp);
        return handle;
    }

    /** Themed confirmation dialog for sensitive or destructive operations (reset, clear, delete). */
    public static void confirm(Context c, String title, String message,
                               String confirmLabel, boolean destructive, final Runnable onConfirm) {
        if (c == null || onConfirm == null) return;
        try {
            if (c instanceof Activity) {
                Activity a = (Activity) c;
                if (a.isFinishing() || a.isDestroyed()) return;
            }
            boolean ar = isArabic();
            String okText = (confirmLabel != null && !confirmLabel.isEmpty())
                    ? confirmLabel
                    : (ar ? "تأكيد" : "Confirm");
            android.app.AlertDialog d = new android.app.AlertDialog.Builder(c, dialogTheme(c))
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton(okText, (dialog, which) -> onConfirm.run())
                    .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                    .create();
            d.show();
            Palette p = palette(c);
            android.widget.Button pos = d.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
            if (pos != null) pos.setTextColor(destructive ? p.danger : p.accent);
            android.widget.Button neg = d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE);
            if (neg != null) neg.setTextColor(p.sub);
        } catch (Throwable ignored) { }
    }

    /** Standard unified top header for SAFSATA sub-pages with back chevron, title, and optional subtitle. */
    public static LinearLayout header(final Activity a, String title, String subtitle, boolean dark) {
        Palette p = palette(dark);
        boolean rtl = isRtl(a);

        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setPadding(0, dp(a, 4), 0, dp(a, 14));

        ImageView back = new ImageView(a);
        back.setImageDrawable(Icons.backChevron(rtl, p.text));
        int pad = dp(a, 9);
        back.setPadding(pad, pad, pad, pad);
        back.setBackground(ripple(a, surfaceBg(a, dark, R_BTN_SM), R_BTN_SM, dark));
        back.setOnClickListener(v -> {
            applyTapFeedback(v);
            a.finish();
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(a, 38), dp(a, 38));
        blp.setMarginEnd(dp(a, 12));
        wrap.addView(back, blp);

        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = text(a, title, 20f, p.text, true);
        tvTitle.setTypeface(typeface(true), Typeface.BOLD);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tvTitle);

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView tvSub = text(a, subtitle, 12f, p.sub, false);
            tvSub.setMaxLines(2);
            tvSub.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(a, 3);
            texts.addView(tvSub, slp);
        }
        wrap.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return wrap;
    }

    /** Clean empty-state card message used across Downloads, Fonts, Archive, and DM History. */
    public static LinearLayout emptyState(Context c, String title, String subtitle, boolean dark) {
        Palette p = palette(dark);
        LinearLayout box = card(c, dark);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(c, 22), dp(c, 28), dp(c, 22), dp(c, 28));

        TextView t = text(c, title, 14.5f, p.text, true);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = text(c, subtitle, 12f, p.sub, false);
            s.setGravity(Gravity.CENTER);
            s.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(c, 6);
            box.addView(s, slp);
        }
        return box;
    }

    /** Subtle calm tap feedback (no excessive bounce). */
    public static void applyTapFeedback(View v) {
        if (v == null) return;
        try {
            v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75)
                    .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start())
                    .start();
        } catch (Throwable ignored) { }
    }

    /** Soft press-scale listener for luxury cards and buttons. */
    public static void applyPressScale(View v) {
        if (v == null) return;
        v.setOnTouchListener((view, e) -> {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.98f).scaleY(0.98f).setDuration(80).start();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
            }
            return false;
        });
    }

    /** Applies edge-to-edge top/bottom system bar insets to a SAFSATA Activity root View. */
    public static void applySystemBarInsets(View target, final int baseH, final int baseTop, final int baseBot) {
        if (target == null) return;
        target.setPadding(baseH, baseTop, baseH, baseBot);
        target.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0, bot = 0;
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets sb = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                    top = sb.top;
                    bot = sb.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bot = insets.getSystemWindowInsetBottom();
                }
            } catch (Throwable ignored) { }
            v.setPadding(baseH, baseTop + top, baseH, baseBot + bot);
            return insets;
        });
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public static int blend(int from, int to, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - r;
        return Color.rgb(
                Math.round(Color.red(from) * inv + Color.red(to) * r),
                Math.round(Color.green(from) * inv + Color.green(to) * r),
                Math.round(Color.blue(from) * inv + Color.blue(to) * r));
    }
}
