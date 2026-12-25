package venista.app.ui;

import android.content.Context;
import android.graphics.Color;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unified SAFSATA ULTRA LUXURY theme registry.
 *
 * <p>Two calm appearances ONLY (Light and Dark), plus Auto (follows system/Instagram night mode).
 * Switching via {@link #apply(Context, String)} updates BOTH Instagram's native UI (through
 * {@link InstagramThemeEngine} using Android's native night mode APIs) and all SAFSATA add-ons.
 * {@link #resolvePrismDarkColor(long)} remains a pass-through so Prism resolves its authentic
 * Light/Dark tokens natively without breaking Display P3 or media colors.</p>
 */
public final class SafsataThemes {
    public static final String PREFS = SafsataStyle.PREFS;
    public static final String KEY_THEME_ID = "ig_theme_id";
    public static final String DEFAULT_ID = SafsataStyle.MODE_AUTO;
    public static final String MODE_AUTO_ID = SafsataStyle.MODE_AUTO;
    public static final String MODE_LIGHT_ID = SafsataStyle.MODE_LIGHT;
    public static final String MODE_DARK_ID = SafsataStyle.MODE_DARK;

    public static final class ThemeSpec {
        public final String id;
        public final String nameAr;
        public final String nameEn;
        public final int bg;
        public final int card;
        public final int surface;
        public final int stroke;
        public final int text;
        public final int sub;
        public final int accent;
        public final int accent2;
        public final boolean isDefault;
        public final boolean isLight;

        ThemeSpec(String id, String nameAr, String nameEn,
                  int bg, int card, int surface, int stroke, int text, int sub,
                  int accent, int accent2, boolean isDefault, boolean isLight) {
            this.id = id;
            this.nameAr = nameAr;
            this.nameEn = nameEn;
            this.bg = bg;
            this.card = card;
            this.surface = surface;
            this.stroke = stroke;
            this.text = text;
            this.sub = sub;
            this.accent = accent;
            this.accent2 = accent2;
            this.isDefault = isDefault;
            this.isLight = isLight;
        }

        public String name(boolean ar) {
            return ar ? nameAr : nameEn;
        }
    }

    private static final ThemeSpec LIGHT = new ThemeSpec(
            MODE_LIGHT_ID, "نهاري", "Light",
            SafsataStyle.LIGHT_BG, SafsataStyle.LIGHT_CARD, SafsataStyle.LIGHT_SURFACE,
            SafsataStyle.LIGHT_STROKE, SafsataStyle.LIGHT_TEXT, SafsataStyle.LIGHT_SUB,
            SafsataStyle.LIGHT_ACCENT, SafsataStyle.LIGHT_ACCENT, false, true);

    private static final ThemeSpec DARK = new ThemeSpec(
            MODE_DARK_ID, "ليلي", "Dark",
            SafsataStyle.DARK_BG, SafsataStyle.DARK_CARD, SafsataStyle.DARK_SURFACE,
            SafsataStyle.DARK_STROKE, SafsataStyle.DARK_TEXT, SafsataStyle.DARK_SUB,
            SafsataStyle.DARK_ACCENT, SafsataStyle.DARK_ACCENT, false, false);

    private static final ThemeSpec AUTO = new ThemeSpec(
            MODE_AUTO_ID, "تلقائي", "Auto",
            SafsataStyle.DARK_BG, SafsataStyle.DARK_CARD, SafsataStyle.DARK_SURFACE,
            SafsataStyle.DARK_STROKE, SafsataStyle.DARK_TEXT, SafsataStyle.DARK_SUB,
            SafsataStyle.DARK_ACCENT, SafsataStyle.DARK_ACCENT, true, false);

    private static final List<ThemeSpec> ALL = Collections.unmodifiableList(Arrays.asList(AUTO, LIGHT, DARK));

    private static volatile Context appCtx;

    private SafsataThemes() {}

    public static void attachAppContext(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        appCtx = app != null ? app : c;
    }

    /**
     * Pass-through bridge preserved for binary compatibility with older Smali hooks.
     * Always returns {@code original} so Instagram's native Compose/Prism colors remain 100% intact.
     */
    public static long resolvePrismDarkColor(long original) {
        return original;
    }

    public static List<ThemeSpec> all() {
        return ALL;
    }

    public static ThemeSpec byId(String id) {
        if (MODE_LIGHT_ID.equals(id)) return LIGHT;
        if (MODE_DARK_ID.equals(id)) return DARK;
        return AUTO;
    }

    public static ThemeSpec current(Context c) {
        Context ctx = c != null ? c : appCtx;
        return SafsataStyle.isDark(ctx) ? DARK : LIGHT;
    }

    public static String currentId(Context c) {
        return SafsataStyle.getMode(c != null ? c : appCtx);
    }

    public static int generation() {
        return SafsataStyle.generation();
    }

    /** Saves unified appearance mode (auto / light / dark) and updates Instagram + SAFSATA. */
    public static ThemeSpec apply(Context c, String id) {
        String mode;
        if (MODE_LIGHT_ID.equals(id)) mode = SafsataStyle.MODE_LIGHT;
        else if (MODE_DARK_ID.equals(id)) mode = SafsataStyle.MODE_DARK;
        else mode = SafsataStyle.MODE_AUTO;
        SafsataStyle.setMode(c, mode);
        return current(c);
    }

    public static ThemeSpec resetToDefault(Context c) {
        return apply(c, MODE_AUTO_ID);
    }

    /** Delegates night mode synchronization to the unified {@link InstagramThemeEngine}. */
    public static void syncNightMode(Context c, ThemeSpec spec) {
        String mode = spec == null ? SafsataStyle.MODE_AUTO : spec.id;
        InstagramThemeEngine.onModeChanged(c != null ? c : appCtx, mode, true);
    }

    public static int dividerColor(ThemeSpec spec) {
        return (spec != null && spec.isLight) ? SafsataStyle.LIGHT_DIVIDER : SafsataStyle.DARK_DIVIDER;
    }

    public static int withAlpha(int color, int alpha) {
        return SafsataStyle.withAlpha(color, alpha);
    }

    public static int ensureOpaque(int color) {
        return 0xFF000000 | (color & 0x00FFFFFF);
    }

    public static int blend(int from, int to, float ratio) {
        return SafsataStyle.blend(from, to, ratio);
    }

    public static int luminance(int color) {
        return (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000;
    }

    public static double contrastRatio(int c1, int c2) {
        double l1 = relLuminance(ensureOpaque(c1));
        double l2 = relLuminance(ensureOpaque(c2));
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    public static int ensureReadable(int fg, int bg, double minRatio) {
        int ofg = ensureOpaque(fg);
        int obg = ensureOpaque(bg);
        if (contrastRatio(ofg, obg) >= minRatio) return ofg;
        return luminance(obg) >= 150 ? SafsataStyle.LIGHT_TEXT : SafsataStyle.DARK_TEXT;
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
}
