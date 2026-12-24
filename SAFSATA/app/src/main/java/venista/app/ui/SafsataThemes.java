package venista.app.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registry of built-in local Instagram UI themes controlled from SAFSATA's Themes settings.
 *
 * No store, server, or remote downloads are used. All presets and custom colors are stored
 * locally inside the existing "ifl_look" SharedPreferences and applied ONLY to Instagram's
 * own Activities via {@link InstagramThemeEngine} at runtime (never to SAFSATA's UI).
 */
public final class SafsataThemes {
    public static final String PREFS = "ifl_look";
    public static final String KEY_THEME_ID = "ig_theme_id";
    public static final String DEFAULT_ID = "default";
    public static final String CUSTOM_ID = "custom";

    public static final String KEY_CUSTOM_BG = "custom_bg";
    public static final String KEY_CUSTOM_CARD = "custom_card";
    public static final String KEY_CUSTOM_ACCENT = "custom_accent";
    public static final String KEY_CUSTOM_TEXT = "custom_text";
    public static final String KEY_SAVED_PALETTES = "saved_palettes";
    public static final int MAX_SAVED_PALETTES = 5;

    public static final int DEFAULT_CUSTOM_BG = 0xFF0A0F1E;
    public static final int DEFAULT_CUSTOM_CARD = 0xFF141C32;
    public static final int DEFAULT_CUSTOM_ACCENT = 0xFF38BDF8;
    public static final int DEFAULT_CUSTOM_TEXT = 0xFFF8FAFC;

    public static final class SavedPalette {
        public final String id;
        public final String name;
        public final int bg;
        public final int card;
        public final int accent;
        public final int text;

        public SavedPalette(String id, String name, int bg, int card, int accent, int text) {
            this.id = id;
            this.name = name;
            this.bg = ensureOpaque(bg);
            this.card = ensureOpaque(card);
            this.accent = ensureOpaque(accent);
            this.text = ensureOpaque(text);
        }
    }

    public static final String CAT_ALL = "all";
    public static final String CAT_DARK = "dark";
    public static final String CAT_AMOLED = "amoled";
    public static final String CAT_LIGHT = "light";
    public static final String CAT_COLORFUL = "colorful";
    public static final String CAT_VIBRANT = "vibrant";
    public static final String CAT_MINIMAL = "minimal";

    public static final String MODE_LIGHT_ID = "pure_light";
    public static final String MODE_DARK_ID = "dark_gray";
    public static final String MODE_AMOLED_ID = "amoled";

    public static final class ThemeSpec {
        public final String id;
        public final String nameAr;
        public final String nameEn;
        public final String category;
        public final int bg;
        public final int card;
        public final int surface;
        public final int stroke;
        public final int text;
        public final int sub;
        public final int accent;
        public final int accent2;
        public final int heroStart;
        public final int heroMid;
        public final int heroEnd;
        public final boolean isDefault;
        public final boolean isAmoled;
        public final boolean isLight;
        public final boolean isCustom;

        ThemeSpec(String id, String nameAr, String nameEn, String category,
                  int bg, int card, int surface, int stroke, int text, int sub,
                  int accent, int accent2, int heroStart, int heroMid, int heroEnd,
                  boolean isDefault, boolean isAmoled) {
            this(id, nameAr, nameEn, category, bg, card, surface, stroke, text, sub,
                    accent, accent2, heroStart, heroMid, heroEnd, isDefault, isAmoled, false);
        }

        ThemeSpec(String id, String nameAr, String nameEn, String category,
                  int bg, int card, int surface, int stroke, int text, int sub,
                  int accent, int accent2, int heroStart, int heroMid, int heroEnd,
                  boolean isDefault, boolean isAmoled, boolean isCustom) {
            this.id = id;
            this.nameAr = nameAr;
            this.nameEn = nameEn;
            this.category = category;
            this.bg = bg;
            this.card = card;
            this.surface = surface;
            this.stroke = stroke;
            this.text = text;
            this.sub = sub;
            this.accent = accent;
            this.accent2 = accent2;
            this.heroStart = heroStart;
            this.heroMid = heroMid;
            this.heroEnd = heroEnd;
            this.isDefault = isDefault;
            this.isAmoled = isAmoled;
            this.isLight = luminance(bg) >= 170;
            this.isCustom = isCustom;
        }

        public String name(boolean ar) {
            return ar ? nameAr : nameEn;
        }

        public int[] swatches() {
            return new int[]{bg, card, accent, accent2};
        }
    }

    private static final List<ThemeSpec> ALL;
    private static final AtomicInteger GENERATION = new AtomicInteger(1);
    private static volatile ThemeSpec cached;
    private static volatile Context appCtx;

    /** Called early from InstagramThemeEngine.start() so static Compose hooks can read saved theme prefs. */
    public static void attachAppContext(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        appCtx = app != null ? app : c;
    }

    /**
     * Runtime bridge invoked by AmoledThemePatch's Smali hook in BasePrismColors / BasePrismColorsV2.
     *
     * <p>Strict safety rules:
     * <ul>
     *   <li>Only modifies confirmed opaque <b>Compose sRGB</b> (colorSpaceId == 0) or opaque
     *       <b>32-bit ARGB</b> dark-neutral values. Display P3 and all non-sRGB Compose color spaces
     *       (as well as translucent, colored, or unconfirmed encodings) are returned unmodified.</li>
     *   <li>Separates modes safely: Light/Default keep {@code original}; True Black AMOLED uses
     *       {@code #000000}; Dark Gray keeps its charcoal background ({@code #121214}, distinct from
     *       AMOLED yet high-contrast ~18.6:1 on white); Custom never blindly replaces {@code BLACK}
     *       with an arbitrary {@code spec.bg} because &lt;clinit&gt; cannot tell background from
     *       foreground text/icon usage — it returns {@code original} unless the custom theme itself
     *       is near-black AMOLED.</li>
     * </ul>
     */
    public static long resolvePrismDarkColor(long original) {
        try {
            Context c = appCtx != null ? appCtx : venista.app.utils.AppInit.ctx;
            ThemeSpec spec = c != null ? current(c) : cached;
            if (spec == null || spec.isDefault || spec.isLight) {
                return original;
            }
            if (spec.isCustom) {
                // At <clinit> time we cannot know if BLACK is used for a background or foreground text/icon.
                // Never blindly replace it with a colored/custom spec.bg; only honor true-black AMOLED custom bg.
                return spec.isAmoled ? repackConfirmedDark(original, 0xFF000000) : original;
            }
            if (spec.isAmoled) {
                return repackConfirmedDark(original, 0xFF000000);
            }
            // Dark Gray (#121214) and other dark charcoal presets stay distinct from AMOLED #000000
            // while keeping strong contrast if referenced as dark foreground text on light surfaces.
            if (luminance(spec.bg) <= 36) {
                return repackConfirmedDark(original, spec.bg);
            }
            return original;
        } catch (Throwable ignored) {
            return original;
        }
    }

    /**
     * Repacks {@code argb} ONLY when {@code original} is strictly confirmed to be either:
     * 1) Opaque Jetpack Compose sRGB ULong (colorSpaceId == 0, low 32 bits == 0, alpha == 0xFF), or
     * 2) Opaque 32-bit ARGB stored in a long (upper 32 bits 0 or sign-extended 0xFFFFFFFF, alpha == 0xFF),
     * AND the original color itself is dark-neutral. Any Display P3 / non-sRGB / unconfirmed encoding
     * is returned completely untouched.
     */
    private static long repackConfirmedDark(long original, int argb) {
        int opaque = ensureOpaque(argb);
        // 1) Confirmed opaque Compose sRGB ULong: AARRGGBB_00000000L (colorSpaceId == 0).
        // Non-sRGB spaces (including Display P3, id 1..63) pack Float16 channels and always have
        // non-zero bits in the low 32 bits, so they are safely excluded here.
        if ((original & 0xFFFFFFFFL) == 0L && (original >>> 56) == 0xFFL) {
            int origArgb = (int) (original >>> 32);
            if (!isDarkNeutralArgb(origArgb)) return original;
            return ((long) opaque) << 32;
        }
        // 2) Confirmed opaque 32-bit ARGB in long (unsigned or Dalvik sign-extended).
        long hi = original >>> 32;
        if ((hi == 0L || hi == 0xFFFFFFFFL) && ((original >>> 24) & 0xFFL) == 0xFFL) {
            int origArgb = (int) original;
            if (!isDarkNeutralArgb(origArgb)) return original;
            return (hi << 32) | (opaque & 0xFFFFFFFFL);
        }
        // Unconfirmed / Display P3 / non-sRGB / translucent -> preserve original untouched.
        return original;
    }

    private static boolean isDarkNeutralArgb(int color) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return luminance(color) <= 45 && (max - min) <= 20;
    }

    static {
        List<ThemeSpec> list = new ArrayList<>();
        // Restore-default option first
        list.add(t(DEFAULT_ID, "افتراضي إنستغرام", "Instagram Default", CAT_MINIMAL,
                0xFF000000, 0xFF121212, 0xFF262626, 0x26FFFFFF, 0xFFFFFFFF, 0xFFA8A8A8,
                0xFF0095F6, 0xFFE1306C, 0xFF0B0B0F, 0xFF1C1C22, 0xFF26262E, true, false));

        // 6 cohesive Light themes
        list.add(t("pure_light", "أبيض نقي", "Pure Light", CAT_LIGHT,
                0xFFFFFFFF, 0xFFF5F6F8, 0xFFE8EAEE, 0x1F000000, 0xFF111114, 0xFF63636E,
                0xFF007AFF, 0xFF5856D6, 0xFFEAF2FF, 0xFFCFE0FF, 0xFF007AFF, false, false));
        list.add(t("soft_sand", "رملي دافئ", "Soft Sand", CAT_LIGHT,
                0xFFFAF6F0, 0xFFF1EADF, 0xFFE5DACB, 0x243D2C1A, 0xFF2A2118, 0xFF7A6856,
                0xFFC67A3D, 0xFF9C5E2D, 0xFFF2E2CF, 0xFFE1C3A0, 0xFFC67A3D, false, false));
        list.add(t("sky_day", "سماء صافية", "Sky Day", CAT_LIGHT,
                0xFFF3F8FF, 0xFFE5F0FE, 0xFFD2E4FC, 0x240284C7, 0xFF0F172A, 0xFF475569,
                0xFF0284C7, 0xFF2563EB, 0xFFDBEAFE, 0xFF93C5FD, 0xFF0284C7, false, false));
        list.add(t("mint_breeze", "نعناع هادئ", "Mint Breeze", CAT_LIGHT,
                0xFFF2FBF7, 0xFFE2F4EC, 0xFFCDE9DC, 0x24059669, 0xFF062C22, 0xFF47695E,
                0xFF059669, 0xFF0D9488, 0xFFD1FAE5, 0xFF6EE7B7, 0xFF059669, false, false));
        list.add(t("rose_day", "وردي نهاري", "Rose Day", CAT_LIGHT,
                0xFFFFF5F7, 0xFFFCE7ED, 0xFFF7D4DE, 0x24E11D48, 0xFF2C1018, 0xFF7A4B58,
                0xFFE11D48, 0xFFEC4899, 0xFFFFE4E6, 0xFFFDA4AF, 0xFFE11D48, false, false));
        list.add(t("lavender_day", "لافندر فاتح", "Lavender Day", CAT_LIGHT,
                0xFFF7F5FF, 0xFFECE8FC, 0xFFDDD6FA, 0x247C3AED, 0xFF1F1638, 0xFF5B4E7A,
                0xFF7C3AED, 0xFF6366F1, 0xFFEDE9FE, 0xFFC4B5FD, 0xFF7C3AED, false, false));

        // 24 dark / AMOLED / vibrant / minimal presets
        list.add(t("amoled", "AMOLED Black", "AMOLED Black", CAT_DARK,
                0xFF000000, 0xFF0B0B0F, 0xFF16161C, 0x24FFFFFF, 0xFFFFFFFF, 0xFF98989F,
                0xFF0A84FF, 0xFF5E5CE6, 0xFF0B0B14, 0xFF1B1F4A, 0xFF0A84FF, false, true));
        list.add(t("pure_black", "الأسود الكامل", "Pure Black", CAT_DARK,
                0xFF000000, 0xFF080808, 0xFF141414, 0x22FFFFFF, 0xFFFFFFFF, 0xFF8E8E93,
                0xFFE5E5EA, 0xFF8E8E93, 0xFF080808, 0xFF1A1A1A, 0xFF333336, false, true));
        list.add(t("dark_gray", "الرمادي الداكن", "Dark Gray", CAT_MINIMAL,
                0xFF121214, 0xFF1D1D21, 0xFF2A2A30, 0x24FFFFFF, 0xFFF5F5F7, 0xFFA1A1AA,
                0xFF60A5FA, 0xFF818CF8, 0xFF1C1C22, 0xFF2C2C34, 0xFF475569, false, false));
        list.add(t("midnight", "Midnight", "Midnight", CAT_DARK,
                0xFF060914, 0xFF10162B, 0xFF1A2240, 0x2E6366F1, 0xFFEEF2FF, 0xFFA5B4FC,
                0xFF6366F1, 0xFF38BDF8, 0xFF090E24, 0xFF1E1B4B, 0xFF312E81, false, false));
        list.add(t("galaxy", "Galaxy", "Galaxy", CAT_VIBRANT,
                0xFF070614, 0xFF13112B, 0xFF201C42, 0x388B5CF6, 0xFFF5F3FF, 0xFFC4B5FD,
                0xFF8B5CF6, 0xFFEC4899, 0xFF0F1035, 0xFF4C1D95, 0xFFDB2777, false, false));
        list.add(t("purple", "البنفسجي الملكي", "Purple", CAT_COLORFUL,
                0xFF0C0714, 0xFF1A1228, 0xFF261A3A, 0x33A855F7, 0xFFFFFFFF, 0xFFC4B5FD,
                0xFFA855F7, 0xFF7C3AED, 0xFF1E1036, 0xFF4C1D95, 0xFF9333EA, false, false));
        list.add(t("blue", "الأزرق الكهربائي", "Blue", CAT_COLORFUL,
                0xFF050B16, 0xFF0E182B, 0xFF162440, 0x333B82F6, 0xFFFFFFFF, 0xFF93C5FD,
                0xFF3B82F6, 0xFF06B6D4, 0xFF0A1931, 0xFF1D4ED8, 0xFF0EA5E9, false, false));
        list.add(t("pink", "الوردي المخملي", "Pink", CAT_COLORFUL,
                0xFF14070F, 0xFF25101D, 0xFF36182A, 0x33EC4899, 0xFFFFFFFF, 0xFFF9A8D4,
                0xFFEC4899, 0xFFF43F5E, 0xFF311026, 0xFF9D174D, 0xFFEC4899, false, false));
        list.add(t("rose_gold", "Rose Gold", "Rose Gold", CAT_MINIMAL,
                0xFF140D0F, 0xFF24181B, 0xFF332327, 0x38FDA4AF, 0xFFFFF1F2, 0xFFFECDD3,
                0xFFFB7185, 0xFFF59E0B, 0xFF2C171B, 0xFF9F1239, 0xFFD97706, false, false));
        list.add(t("neon", "Neon", "Neon", CAT_VIBRANT,
                0xFF04080E, 0xFF0B1420, 0xFF122032, 0x4400F5D4, 0xFFFFFFFF, 0xFF7DD3FC,
                0xFF00F5D4, 0xFF00BBF9, 0xFF051923, 0xFF006D77, 0xFF00BBF9, false, true));
        list.add(t("cyberpunk", "Cyberpunk", "Cyberpunk", CAT_VIBRANT,
                0xFF0A0612, 0xFF180F26, 0xFF26173B, 0x44FF007F, 0xFFFFFBEB, 0xFFFDE047,
                0xFFFF007F, 0xFFFACC15, 0xFF1E0836, 0xFFBE185D, 0xFFEAB308, false, false));
        list.add(t("ocean", "Ocean", "Ocean", CAT_COLORFUL,
                0xFF031016, 0xFF09202B, 0xFF10303E, 0x3306B6D4, 0xFFECFEFF, 0xFF67E8F9,
                0xFF06B6D4, 0xFF0284C7, 0xFF04202E, 0xFF0E7490, 0xFF06B6D4, false, false));
        list.add(t("red", "الأحمر القرمزي", "Red", CAT_VIBRANT,
                0xFF120607, 0xFF221012, 0xFF32181B, 0x33EF4444, 0xFFFFFFFF, 0xFFFCA5A5,
                0xFFEF4444, 0xFFDC2626, 0xFF2B0B0E, 0xFF991B1B, 0xFFEF4444, false, false));
        list.add(t("green", "الأخضر الزمردي", "Green", CAT_COLORFUL,
                0xFF05110B, 0xFF0E2118, 0xFF163124, 0x3322C55E, 0xFFFFFFFF, 0xFF86EFAC,
                0xFF22C55E, 0xFF10B981, 0xFF062519, 0xFF15803D, 0xFF10B981, false, false));
        list.add(t("gold", "الذهبي الفاخر", "Gold", CAT_MINIMAL,
                0xFF0E0B05, 0xFF1D170C, 0xFF2B2313, 0x38F59E0B, 0xFFFFFBF0, 0xFFFCD34D,
                0xFFF59E0B, 0xFFD97706, 0xFF241A08, 0xFF92400E, 0xFFD97706, false, false));
        list.add(t("silver", "الفضي التيتانيوم", "Silver", CAT_MINIMAL,
                0xFF0F1115, 0xFF1B1F26, 0xFF272D36, 0x33CBD5E1, 0xFFF8FAFC, 0xFFCBD5E1,
                0xFF94A3B8, 0xFFE2E8F0, 0xFF1E293B, 0xFF475569, 0xFF64748B, false, false));
        list.add(t("lavender", "Lavender", "Lavender", CAT_MINIMAL,
                0xFF100E19, 0xFF1E1A2D, 0xFF2B253E, 0x33C4B5FD, 0xFFF5F3FF, 0xFFDDD6FE,
                0xFFA78BFA, 0xFF818CF8, 0xFF211B38, 0xFF5B21B6, 0xFF8B5CF6, false, false));
        list.add(t("arctic", "Arctic", "Arctic", CAT_MINIMAL,
                0xFF091118, 0xFF12202C, 0xFF1C3040, 0x337DD3FC, 0xFFF0F9FF, 0xFFBAE6FD,
                0xFF38BDF8, 0xFF818CF8, 0xFF0C1E2E, 0xFF0369A1, 0xFF38BDF8, false, false));
        list.add(t("sunset", "Sunset", "Sunset", CAT_VIBRANT,
                0xFF140A0B, 0xFF261415, 0xFF361D1E, 0x38FB923C, 0xFFFFF7ED, 0xFFFDBA74,
                0xFFF97316, 0xFFEC4899, 0xFF2E1019, 0xFFEA580C, 0xFFDB2777, false, false));
        list.add(t("material_dark", "Material Dark", "Material Dark", CAT_DARK,
                0xFF121212, 0xFF1E1E1E, 0xFF2C2C2C, 0x24FFFFFF, 0xFFEAEAEA, 0xFFA3A3A3,
                0xFFBB86FC, 0xFF03DAC6, 0xFF1A1A1A, 0xFF3700B3, 0xFF03DAC6, false, false));
        list.add(t("emerald", "Emerald", "Emerald", CAT_COLORFUL,
                0xFF04100E, 0xFF0B201C, 0xFF122E29, 0x3334D399, 0xFFECFDF5, 0xFF6EE7B7,
                0xFF10B981, 0xFF14B8A6, 0xFF05241E, 0xFF047857, 0xFF0D9488, false, false));
        list.add(t("crimson", "Crimson Night", "Crimson Night", CAT_DARK,
                0xFF0E0507, 0xFF1D0D12, 0xFF2B141C, 0x33E11D48, 0xFFFFF1F2, 0xFFFDA4AF,
                0xFFE11D48, 0xFF9333EA, 0xFF240912, 0xFF881337, 0xFFBE123C, false, false));
        list.add(t("sapphire", "Sapphire", "Sapphire", CAT_COLORFUL,
                0xFF040917, 0xFF0B152E, 0xFF132245, 0x3360A5FA, 0xFFEFF6FF, 0xFF93C5FD,
                0xFF2563EB, 0xFF4F46E5, 0xFF081433, 0xFF1E40AF, 0xFF4F46E5, false, false));
        list.add(t("mocha", "Mocha", "Mocha", CAT_MINIMAL,
                0xFF120D0A, 0xFF201813, 0xFF2E221B, 0x33D6A377, 0xFFFAF5F0, 0xFFD6BCA6,
                0xFFC08457, 0xFF9A6B4C, 0xFF241A13, 0xFF6D4C3D, 0xFFA16B47, false, false));
        ALL = Collections.unmodifiableList(list);
    }

    private SafsataThemes() {}

    private static ThemeSpec t(String id, String nameAr, String nameEn, String category,
                               int bg, int card, int surface, int stroke, int text, int sub,
                               int accent, int accent2, int heroStart, int heroMid, int heroEnd,
                               boolean isDefault, boolean isAmoled) {
        return new ThemeSpec(id, nameAr, nameEn, category, bg, card, surface, stroke,
                text, sub, accent, accent2, heroStart, heroMid, heroEnd, isDefault, isAmoled, false);
    }

    public static List<ThemeSpec> all() {
        return ALL;
    }

    public static ThemeSpec byId(String id) {
        if (CUSTOM_ID.equals(id)) {
            ThemeSpec s = cached;
            if (s != null && s.isCustom) return s;
            return makeCustomSpec(DEFAULT_CUSTOM_BG, DEFAULT_CUSTOM_CARD, DEFAULT_CUSTOM_ACCENT, DEFAULT_CUSTOM_TEXT);
        }
        if (id != null) {
            for (ThemeSpec spec : ALL) {
                if (spec.id.equals(id)) return spec;
            }
        }
        return ALL.get(0);
    }

    public static ThemeSpec byId(Context c, String id) {
        if (CUSTOM_ID.equals(id)) {
            return customSpec(c);
        }
        return byId(id);
    }

    public static ThemeSpec customSpec(Context c) {
        int bg = DEFAULT_CUSTOM_BG;
        int card = DEFAULT_CUSTOM_CARD;
        int accent = DEFAULT_CUSTOM_ACCENT;
        int text = DEFAULT_CUSTOM_TEXT;
        if (c != null) {
            try {
                SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                bg = ensureOpaque(sp.getInt(KEY_CUSTOM_BG, bg));
                card = ensureOpaque(sp.getInt(KEY_CUSTOM_CARD, card));
                accent = ensureOpaque(sp.getInt(KEY_CUSTOM_ACCENT, accent));
                text = ensureOpaque(sp.getInt(KEY_CUSTOM_TEXT, text));
            } catch (Throwable ignored) { }
        }
        return makeCustomSpec(bg, card, accent, text);
    }

    public static ThemeSpec makeCustomSpec(int bg, int card, int accent, int text) {
        bg = ensureOpaque(bg);
        card = ensureOpaque(card);
        accent = ensureOpaque(accent);
        text = ensureOpaque(text);
        boolean light = luminance(bg) >= 170;
        // Guarantee subtle visible separation between bg, card, and surface so UI never flattens.
        if (Math.abs(luminance(card) - luminance(bg)) < 8) {
            card = blend(bg, light ? 0xFF000000 : 0xFFFFFFFF, light ? 0.05f : 0.07f);
        }
        int surface = blend(card, light ? 0xFF000000 : 0xFFFFFFFF, light ? 0.08f : 0.11f);
        // Guarantee readable primary & secondary text against both bg and card.
        int safeText = ensureReadable(text, bg, 4.5);
        safeText = ensureReadable(safeText, card, 4.0);
        int sub = ensureReadable(blend(safeText, bg, 0.36f), card, 3.0);
        int safeAccent = ensureReadable(accent, bg, 3.0);
        int stroke = light ? withAlpha(0xFF000000, 0x24) : withAlpha(safeAccent, 0x3A);
        int accent2 = blend(safeAccent, light ? 0xFF000000 : 0xFFFFFFFF, 0.22f);
        int heroStart = blend(card, safeAccent, 0.16f);
        int heroMid = blend(card, safeAccent, 0.34f);
        boolean amoled = !light && luminance(bg) <= 6;
        return new ThemeSpec(CUSTOM_ID, "ألوانك المخصصة", "Custom Colors", light ? CAT_LIGHT : (amoled ? CAT_AMOLED : CAT_DARK),
                bg, card, surface, stroke, safeText, sub, safeAccent, accent2,
                heroStart, heroMid, safeAccent, false, amoled, true);
    }

    public static ThemeSpec current(Context c) {
        if (c != null) {
            try {
                SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String id = sp.getString(KEY_THEME_ID, DEFAULT_ID);
                ThemeSpec spec = CUSTOM_ID.equals(id) ? customSpec(c) : byId(id);
                cached = spec;
                return spec;
            } catch (Throwable ignored) { }
        }
        ThemeSpec s = cached;
        return s != null ? s : ALL.get(0);
    }

    public static String currentId(Context c) {
        return current(c).id;
    }

    public static int generation() {
        return GENERATION.get();
    }

    /** Saves the selected preset Instagram theme synchronously, syncs IG night mode, and repaints immediately. */
    public static ThemeSpec apply(Context c, String id) {
        ThemeSpec spec = byId(c, id);
        cached = spec;
        if (c != null) {
            try {
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_THEME_ID, spec.id)
                        .commit();
            } catch (Throwable ignored) { }
            syncNightMode(c, spec);
        }
        GENERATION.incrementAndGet();
        InstagramThemeEngine.requestRefresh();
        InstagramChromeLayout.requestRefresh();
        return spec;
    }

    /** Saves custom colors synchronously, syncs IG night mode, and activates immediately. */
    public static ThemeSpec saveCustom(Context c, int bg, int card, int accent, int text) {
        ThemeSpec spec = makeCustomSpec(bg, card, accent, text);
        cached = spec;
        if (c != null) {
            try {
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_THEME_ID, CUSTOM_ID)
                        .putInt(KEY_CUSTOM_BG, spec.bg)
                        .putInt(KEY_CUSTOM_CARD, spec.card)
                        .putInt(KEY_CUSTOM_ACCENT, spec.accent)
                        .putInt(KEY_CUSTOM_TEXT, spec.text)
                        .commit();
            } catch (Throwable ignored) { }
            syncNightMode(c, spec);
        }
        GENERATION.incrementAndGet();
        InstagramThemeEngine.requestRefresh();
        InstagramChromeLayout.requestRefresh();
        return spec;
    }

    public static ThemeSpec resetToDefault(Context c) {
        return apply(c, DEFAULT_ID);
    }

    public static int dividerColor(ThemeSpec spec) {
        int base = spec != null ? ensureOpaque(spec.card) : 0xFF141418;
        boolean light = spec != null && spec.isLight;
        return ensureOpaque(blend(base, light ? 0xFF000000 : 0xFFFFFFFF, light ? 0.12f : 0.14f));
    }

    /** Lists up to 5 locally saved favorite custom color palettes. */
    public static List<SavedPalette> savedPalettes(Context c) {
        List<SavedPalette> out = new ArrayList<>();
        if (c == null) return out;
        try {
            String raw = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SAVED_PALETTES, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length() && out.size() < MAX_SAVED_PALETTES; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                String name = o.optString("name", "");
                if (id.isEmpty()) continue;
                out.add(new SavedPalette(
                        id,
                        name.isEmpty() ? "لوحة مخصصة" : name,
                        o.optInt("bg", DEFAULT_CUSTOM_BG),
                        o.optInt("card", DEFAULT_CUSTOM_CARD),
                        o.optInt("accent", DEFAULT_CUSTOM_ACCENT),
                        o.optInt("text", DEFAULT_CUSTOM_TEXT)
                ));
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** Saves a favorite custom color palette locally (newest first, capped at MAX_SAVED_PALETTES). */
    public static SavedPalette savePalette(Context c, String name, int bg, int card, int accent, int text) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) clean = "لوحة مخصصة";
        if (clean.length() > 28) clean = clean.substring(0, 28);
        String id = "p_" + System.currentTimeMillis();
        SavedPalette item = new SavedPalette(id, clean, bg, card, accent, text);
        if (c == null) return item;
        List<SavedPalette> all = savedPalettes(c);
        all.add(0, item);
        while (all.size() > MAX_SAVED_PALETTES) all.remove(all.size() - 1);
        writePalettes(c, all);
        return item;
    }

    /** Deletes a saved favorite custom color palette by id. */
    public static void deletePalette(Context c, String id) {
        if (c == null || id == null || id.isEmpty()) return;
        List<SavedPalette> all = savedPalettes(c);
        for (int i = all.size() - 1; i >= 0; i--) {
            if (id.equals(all.get(i).id)) all.remove(i);
        }
        writePalettes(c, all);
    }

    private static void writePalettes(Context c, List<SavedPalette> list) {
        try {
            JSONArray arr = new JSONArray();
            for (SavedPalette p : list) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("bg", p.bg);
                o.put("card", p.card);
                o.put("accent", p.accent);
                o.put("text", p.text);
                arr.put(o);
            }
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_SAVED_PALETTES, arr.toString())
                    .apply();
        } catch (Throwable ignored) { }
    }

    private static volatile int lastSyncedNightMode = -999;

    /**
     * Syncs Instagram's native UiMode (Android 12+) with the chosen SAFSATA theme so Compose/Litho
     * and native resources never fight between light and dark modes.
     */
    public static void syncNightMode(Context c, ThemeSpec spec) {
        if (c == null || spec == null) return;
        try {
            int themeIdx = spec.isDefault ? 2 : (spec.isLight ? 1 : 0); // 0=dark, 1=light, 2=system
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putInt("theme", themeIdx)
                    .commit();
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                android.app.UiModeManager ui = (android.app.UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
                if (ui != null) {
                    int mode = spec.isDefault
                            ? android.app.UiModeManager.MODE_NIGHT_AUTO
                            : (spec.isLight ? android.app.UiModeManager.MODE_NIGHT_NO : android.app.UiModeManager.MODE_NIGHT_YES);
                    if (lastSyncedNightMode != mode) {
                        ui.setApplicationNightMode(mode);
                        lastSyncedNightMode = mode;
                    }
                }
            }
        } catch (Throwable ignored) { }
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public static int ensureOpaque(int color) {
        return 0xFF000000 | (color & 0x00FFFFFF);
    }

    public static int blend(int from, int to, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - r;
        return Color.rgb(
                Math.round(Color.red(from) * inv + Color.red(to) * r),
                Math.round(Color.green(from) * inv + Color.green(to) * r),
                Math.round(Color.blue(from) * inv + Color.blue(to) * r));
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
        return luminance(obg) >= 150 ? 0xFF111114 : 0xFFFFFFFF;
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
