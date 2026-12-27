package venista.app.ui;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.Map;

import venista.app.R;

/**
 * Refined iOS 18 squircle icons with crisp SF-Symbols-inspired stroke glyphs, subtle upper-half
 * glass sheen, and fine inset border highlight. Switched-off states gracefully desaturate to slate.
 * All public signatures are preserved for full patcher compatibility.
 */
public final class Icons {
    private Icons() {}

    /** Crisp 24x24 stroke-based SVG paths rendered via SvgPath.parse. */
    private static final String GHOST =
            "M12 2.5C7.9 2.5 5 5.6 5 9.8V20.5L7.8 18.4L10.3 20.5L12 18.8L13.7 20.5L16.2 18.4L19 20.5V9.8C19 5.6 16.1 2.5 12 2.5Z"
            + "M9.2 10.6A0.9 0.9 0 1 0 9.2 10.59Z M14.8 10.6A0.9 0.9 0 1 0 14.8 10.59Z";
    private static final String SHIELD =
            "M12 2.6L4.5 5.8V11.6C4.5 16.4 7.7 20.1 12 21.5C16.3 20.1 19.5 16.4 19.5 11.6V5.8L12 2.6Z"
            + "M9.1 12.1L11.1 14.1L15.1 10.1";
    private static final String BADGE =
            "M12 3.2L14.4 5.2L17.5 5.4L18.6 8.3L20.8 10.6L19.6 13.5L20 16.6L17.1 17.8L15 20.2L12 19.2L9 20.2L6.9 17.8L4 16.6L4.4 13.5L3.2 10.6L5.4 8.3L6.5 5.4L9.6 5.2Z"
            + "M9.2 12.1L11.1 14L15 10.1";
    private static final String PLAY =
            "M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3Z M10.2 8.7L15.8 12L10.2 15.3Z";
    private static final String NOTE =
            "M7 3.2H14.2L18.5 7.5V19A1.8 1.8 0 0 1 16.7 20.8H7.3A1.8 1.8 0 0 1 5.5 19V5A1.8 1.8 0 0 1 7.3 3.2Z"
            + "M14 3.4V7.8H18.4 M8.8 12H15.2 M8.8 15.6H13.4";
    private static final String CHAT =
            "M6.4 4.5H17.6A2.6 2.6 0 0 1 20.2 7.1V14.3A2.6 2.6 0 0 1 17.6 16.9H10.5L6.2 20.2V16.9A2.6 2.6 0 0 1 3.8 14.3V7.1A2.6 2.6 0 0 1 6.4 4.5Z"
            + "M8.3 9.4H15.7 M8.3 12.7H13.1";
    private static final String HISTORY =
            "M4.2 12A7.8 7.8 0 1 0 6.5 6.4L4.2 8.6 M4.2 4.6V8.6H8.2 M12 7.8V12.2L15 14";
    private static final String TRACE =
            "M3.5 12H7.2L9.8 6.4L14.2 17.6L16.8 12H20.5";
    private static final String TOUCH =
            "M12 10.5A2.2 2.2 0 1 0 12 14.9A2.2 2.2 0 1 0 12 10.5Z"
            + "M12 6A6.7 6.7 0 0 0 5.5 12.7 M18.5 12.7A6.7 6.7 0 0 0 12 6 M12 19.2V21";
    private static final String SAVE =
            "M6.2 3.8H15.4L19.2 7.6V18.4A1.8 1.8 0 0 1 17.4 20.2H6.6A1.8 1.8 0 0 1 4.8 18.4V5.6A1.8 1.8 0 0 1 6.6 3.8Z"
            + "M8.2 3.8V8.2H14.8V3.8 M8.2 20.2V14.2H15.8V20.2";
    private static final String SEARCH =
            "M10.8 4.4A6.4 6.4 0 1 0 10.8 17.2A6.4 6.4 0 1 0 10.8 4.4Z M15.6 15.6L19.8 19.8";
    private static final String BUG =
            "M9 9.5C9 7.5 10.3 6 12 6C13.7 6 15 7.5 15 9.5V14.5C15 16.5 13.7 18 12 18C10.3 18 9 16.5 9 14.5Z"
            + "M9.5 6.4L8.2 4.6 M14.5 6.4L15.8 4.6 M4.8 12H9 M15 12H19.2 M5.6 8.2L9 9.5 M18.4 8.2L15 9.5 M5.6 16.2L9 14.8 M18.4 16.2L15 14.8";
    private static final String FONT =
            "M5 6.5V4.8H19V6.5 M12 4.8V19.2 M9.1 19.2H14.9";
    private static final String EMOJI =
            "M12 3.2A8.8 8.8 0 1 0 12 20.8A8.8 8.8 0 1 0 12 3.2Z"
            + "M8.6 14C9.5 15.4 10.7 16.1 12 16.1C13.3 16.1 14.5 15.4 15.4 14"
            + "M9 9.9H9.1 M15 9.9H15.1";
    private static final String RESET =
            "M5 12A7 7 0 1 1 7.1 17 M5 7.5V12H9.5";
    private static final String MIC =
            "M12 3.6A2.9 2.9 0 0 1 14.9 6.5V11.3A2.9 2.9 0 0 1 9.1 11.3V6.5A2.9 2.9 0 0 1 12 3.6Z"
            + "M6.2 10.9A5.8 5.8 0 0 0 17.8 10.9 M12 16.7V20.4 M8.8 20.4H15.2";
    private static final String CALL =
            "M6.5 4.2H9.4L10.8 8L8.8 9.6A11.4 11.4 0 0 0 14.4 15.2L16 13.2L19.8 14.6V17.5A2.2 2.2 0 0 1 17.4 19.8C10 19.2 4.8 14 4.2 6.6A2.2 2.2 0 0 1 6.5 4.2Z";
    private static final String DOWNLOAD =
            "M12 4.2V14.8 M7.8 10.9L12 15.1L16.2 10.9 M5 19.2H19";
    private static final String EYE_OFF =
            "M3.8 3.8L20.2 20.2 M10.6 6.2A9.2 9.2 0 0 1 12 6.1C16.8 6.1 20.1 10.3 20.8 12C20.4 12.9 19.4 14.5 17.8 15.8"
            + "M6.3 8.1C4.6 9.4 3.6 11.1 3.2 12C3.9 13.7 7.2 17.9 12 17.9C13.3 17.9 14.5 17.6 15.6 17.1"
            + "M10.1 10.2A2.6 2.6 0 0 0 13.8 13.9";
    private static final String GRID =
            "M4.5 4.5H10.2V10.2H4.5Z M13.8 4.5H19.5V10.2H13.8Z M4.5 13.8H10.2V19.5H4.5Z M13.8 13.8H19.5V19.5H13.8Z";
    private static final String LAYERS =
            "M12 3.8L20 8L12 12.2L4 8Z M4 12.4L12 16.6L20 12.4 M4 16.4L12 20.4L20 16.4";
    private static final String LOCK =
            "M6.5 10.5H17.5A1.8 1.8 0 0 1 19.3 12.3V18.4A1.8 1.8 0 0 1 17.5 20.2H6.5A1.8 1.8 0 0 1 4.7 18.4V12.3A1.8 1.8 0 0 1 6.5 10.5Z"
            + "M8.3 10.5V7.6A3.7 3.7 0 0 1 15.7 7.6V10.5";
    private static final String CHART =
            "M5 19.5H19 M7.5 19.5V13.2 M12 19.5V6.8 M16.5 19.5V10.2";
    private static final String PALETTE =
            "M12 3.4A8.6 8.6 0 0 0 12 20.6C13.3 20.6 14 19.8 14 18.8C14 18.1 13.7 17.5 13.4 17C13 16.4 13.5 15.6 14.3 15.6H16.2A4.4 4.4 0 0 0 20.6 11.2A8.2 8.2 0 0 0 12 3.4Z"
            + "M7.8 11.5H7.9 M9.8 7.8H9.9 M14.2 7.8H14.3 M16.5 11H16.6";
    private static final String FILM =
            "M4.5 5.2H19.5A1.6 1.6 0 0 1 21.1 6.8V17.2A1.6 1.6 0 0 1 19.5 18.8H4.5A1.6 1.6 0 0 1 2.9 17.2V6.8A1.6 1.6 0 0 1 4.5 5.2Z"
            + "M7.5 5.2V18.8 M16.5 5.2V18.8 M2.9 12H21.1 M2.9 8.6H7.5 M2.9 15.4H7.5 M16.5 8.6H21.1 M16.5 15.4H21.1";
    private static final String MAP =
            "M3.6 6.2L9.2 3.8L14.8 6.2L20.4 3.8V17.8L14.8 20.2L9.2 17.8L3.6 20.2Z M9.2 3.8V17.8 M14.8 6.2V20.2";
    private static final String TUNE =
            "M4 7H9.5 M13.5 7H20 M11.5 5A2 2 0 1 0 11.5 9A2 2 0 1 0 11.5 5Z"
            + "M4 12H14 M18 12H20 M16 10A2 2 0 1 0 16 14A2 2 0 1 0 16 10Z"
            + "M4 17H6.5 M10.5 17H20 M8.5 15A2 2 0 1 0 8.5 19A2 2 0 1 0 8.5 15Z";
    private static final String WRENCH =
            "M14.7 6.3A1 1 0 0 0 14.7 7.7L16.3 9.3A1 1 0 0 0 17.7 9.3L20.4 6.6A5.2 5.2 0 0 1 13.7 13.3L6.9 20.1A1.9 1.9 0 0 1 4.2 17.4L11 10.6A5.2 5.2 0 0 1 17.7 3.9Z";
    private static final String GEAR =
            "M12 8.7A3.3 3.3 0 1 0 12 15.3A3.3 3.3 0 1 0 12 8.7Z"
            + "M12 3.2V5.3 M12 18.7V20.8 M5.8 5.8L7.3 7.3 M16.7 16.7L18.2 18.2 M3.2 12H5.3 M18.7 12H20.8 M5.8 18.2L7.3 16.7 M16.7 7.3L18.2 5.8";
    private static final String MORE =
            "M6.5 12H6.6 M12 12H12.1 M17.5 12H17.6";
    private static final String TRANSLATE =
            "M4.5 6.8H13.5 M9 4.5V6.8 M11.6 6.8C10.8 10.4 8.5 13.3 5.2 15.1 M6.8 10.4C7.9 12.1 9.5 13.6 11.4 14.7"
            + "M13.2 19.2L16.4 11.2L19.6 19.2 M14.3 16.8H18.5";
    private static final String HOME =
            "M4.2 10.6L12 4L19.8 10.6 M6.2 9.4V18.8A1.4 1.4 0 0 0 7.6 20.2H16.4A1.4 1.4 0 0 0 17.8 18.8V9.4 M10 20.2V14.8H14V20.2";
    private static final String INFO =
            "M12 3.2A8.8 8.8 0 1 0 12 20.8A8.8 8.8 0 1 0 12 3.2Z M12 11.2V16.2 M12 8H12.1";
    private static final String CHEV_LEFT = "M14.5 6.5L9 12L14.5 17.5";
    private static final String CHEV_RIGHT = "M9.5 6.5L15 12L9.5 17.5";

    private static final class Spec {
        final String glyph;
        final int c1, c2;
        final float strokeW;

        Spec(String glyph, String a, String b) {
            this(glyph, a, b, 1.95f);
        }

        Spec(String glyph, String a, String b, float strokeW) {
            this.glyph = glyph;
            this.c1 = Color.parseColor(a);
            this.c2 = Color.parseColor(b);
            this.strokeW = strokeW;
        }
    }

    private static Spec spec(String glyph, String a, String b) {
        return new Spec(glyph, a, b);
    }

    private static Spec spec(String glyph, String a, String b, float strokeW) {
        return new Spec(glyph, a, b, strokeW);
    }

    /** Cohesive INSTAVION luxury icon palette: warm obsidian-bronze + refined metallic gold accent. */
    private static Map<String, Spec> table(Context c) {
        Map<String, Spec> m = new HashMap<>();
        final String p1 = "#E6B630", p2 = "#A87708"; // rich metallic gold accent
        final String s1 = "#2E2922", s2 = "#181511"; // crisp obsidian bronze
        final String t1 = "#4A453E", t2 = "#2F2C27"; // clean neutral charcoal slate

        // Privacy / Ghost / Security (accented)
        put(m, c, spec(GHOST, p1, p2), R.string.ifl_ghost_tile_on, R.string.ifl_ghost_tile_off);
        put(m, c, spec(SHIELD, p1, p2), R.string.ifl_shield_on, R.string.ifl_shield_off);
        put(m, c, spec(BADGE, s1, s2), R.string.ifl_employee_on, R.string.ifl_employee_off);
        put(m, c, spec(EYE_OFF, p1, p2), R.string.ifl_seen_on, R.string.ifl_seen_off);
        put(m, c, spec(LOCK, p1, p2), R.string.ifl_hidden_title, 0);

        // Messages
        put(m, c, spec(CHAT, s1, s2), R.string.ifl_dmsave_on, R.string.ifl_dmsave_off);
        put(m, c, spec(HISTORY, p1, p2), R.string.ifl_dmh_tile, 0);
        put(m, c, spec(CHAT, p1, p2), R.string.ifl_typing_on, R.string.ifl_typing_off);
        put(m, c, spec(CHAT, s1, s2), R.string.ifl_ui_dm_media, 0);
        put(m, c, spec(SAVE, s1, s2), R.string.ifl_archive_title, 0);
        put(m, c, spec(MAP, s1, s2), R.string.ifl_ui_visits, 0);

        // Media & Calls
        put(m, c, spec(DOWNLOAD, p1, p2), R.string.ifl_media_tile, 0);
        put(m, c, spec(DOWNLOAD, p1, p2), R.string.ifl_postbtn_on, R.string.ifl_postbtn_off);
        put(m, c, spec(FILM, s1, s2), R.string.ifl_ui_h264, 0);
        put(m, c, spec(MIC, s1, s2), R.string.ifl_voice_tile_title, 0);
        put(m, c, spec(CALL, s1, s2), R.string.ifl_call_tile_on, R.string.ifl_call_tile_off);

        // Reels & Stories
        put(m, c, spec(PLAY, s1, s2), R.string.ifl_autoplay_on, R.string.ifl_autoplay_off);
        put(m, c, spec(NOTE, s1, s2), R.string.ifl_notes_on, R.string.ifl_notes_off);

        // Hiding
        put(m, c, spec(EYE_OFF, s1, s2), R.string.ifl_ui_sugg_posts, 0);
        put(m, c, spec(EYE_OFF, s1, s2), R.string.ifl_ui_counts, 0);
        put(m, c, spec(GRID, s1, s2), R.string.ifl_ui_tabs, 0);

        // Appearance
        put(m, c, spec(FONT, p1, p2), R.string.ifl_font_tile, R.string.ifl_font_tile_set);
        put(m, c, spec(EMOJI, s1, s2), R.string.ifl_emoji_tile, R.string.ifl_emoji_tile_set);
        put(m, c, spec(RESET, t1, t2), R.string.ifl_font_reset, 0);
        put(m, c, spec(PALETTE, p1, p2), R.string.ifl_look_title, 0);
        put(m, c, spec(DOWNLOAD, s1, s2), R.string.ifl_fonts_repo_title, 0);

        // Tools & Diagnostics
        put(m, c, spec(TRACE, s1, s2), R.string.ifl_trace_on, R.string.ifl_trace_off);
        put(m, c, spec(TOUCH, s1, s2), R.string.ifl_taps_on, R.string.ifl_taps_off);
        put(m, c, spec(SAVE, s1, s2), R.string.ifl_trace_save, 0);
        put(m, c, spec(SEARCH, s1, s2), R.string.ifl_dmscan_tile, 0);
        put(m, c, spec(BUG, s1, s2), R.string.ifl_diag_tile, 0);
        put(m, c, spec(CHART, s1, s2), R.string.ifl_usage_title, 0);
        put(m, c, spec(GEAR, t1, t2), R.string.ifl_mc_title, 0);

        // Sections (calm unified identity)
        put(m, c, spec(GHOST, p1, p2), R.string.ifl_section_privacy, 0);
        put(m, c, spec(CHAT, p1, p2), R.string.ifl_section_messages, 0);
        put(m, c, spec(DOWNLOAD, p1, p2), R.string.ifl_section_media, 0);
        put(m, c, spec(PLAY, s1, s2), R.string.ifl_section_reels, 0);
        put(m, c, spec(LAYERS, s1, s2), R.string.ifl_section_hiding, 0);
        put(m, c, spec(PALETTE, p1, p2), R.string.ifl_section_look, 0);
        put(m, c, spec(WRENCH, s1, s2), R.string.ifl_section_tools, 0);
        put(m, c, spec(GEAR, t1, t2), R.string.ifl_ui_general, 0);
        put(m, c, spec(INFO, s1, s2), R.string.ifl_about_title, 0);
        return m;
    }

    private static void put(Map<String, Spec> m, Context c, Spec s, int on, int off) {
        if (on != 0) m.put(c.getString(on), s);
        if (off != 0) m.put(c.getString(off), new Spec(s.glyph, "#78746D", "#56534E"));
        if (off != 0 && (on == R.string.ifl_font_tile || on == R.string.ifl_emoji_tile)) m.put(c.getString(off), s);
    }

    private static final java.util.WeakHashMap<Context, Map<String, Spec>> CACHE = new java.util.WeakHashMap<>();

    /** Called by TileCompact whenever its title changes. Returns true when an icon was applied. */
    public static boolean apply(ImageView view, String title) {
        if (title == null) return false;
        Context c = view.getContext();
        Map<String, Spec> m;
        synchronized (CACHE) {
            m = CACHE.get(c);
            if (m == null) { m = table(c); CACHE.put(c, m); }
        }
        Spec s = m.get(title);
        if (s == null) return false;
        view.setImageTintList(null);
        view.setImageDrawable(new Glyph(s));
        return true;
    }

    /** The coloured squircle icon registered for a tile title, or null when there is none. */
    public static Drawable of(Context c, int titleRes) {
        Spec s = table(c).get(c.getString(titleRes));
        return s == null ? null : new Glyph(s);
    }

    /** Off-state muted warm-bronze squircle version of any registered tile icon (used by Quick Controls). */
    public static Drawable ofOff(Context c, int titleRes) {
        Spec s = table(c).get(c.getString(titleRes));
        if (s == null) return new Glyph(spec(TUNE, "#78746D", "#56534E"));
        return new Glyph(new Spec(s.glyph, "#78746D", "#56534E", s.strokeW));
    }

    /** Wraps an existing vector drawable inside a cohesive soft-tinted squircle badge. */
    public static Drawable plainIcon(Drawable src, int bgColor, int fgColor) {
        return new WrappedBadgeDrawable(src, bgColor, fgColor);
    }

    /** Directional chevron matching the approved Lucide icon language. */
    public static Drawable chevron(boolean rtl, int color) {
        return new StrokeOnlyDrawable(rtl ? CHEV_LEFT : CHEV_RIGHT, color, 2.0f);
    }

    /** Back chevron pointing towards the previous screen. */
    public static Drawable backChevron(boolean rtl, int color) {
        return new StrokeOnlyDrawable(rtl ? CHEV_RIGHT : CHEV_LEFT, color, 2.2f);
    }

    /** Crisp magnifying glass glyph for the search field. */
    public static Drawable searchIcon(int color) {
        return new StrokeOnlyDrawable(SEARCH, color, 2.0f);
    }

    /** Clean stroke icon for the floating frosted bottom dock. */
    public static Drawable dockIcon(String key, int color, boolean active) {
        float w = active ? 2.15f : 1.8f;
        String path;
        if ("dm".equals(key)) path = HISTORY;
        else if ("hidden".equals(key)) path = LOCK;
        else if ("about".equals(key)) path = INFO;
        else path = HOME;
        return new StrokeOnlyDrawable(path, color, w);
    }

    /** Layered geometric V emblem mark matching the approved INSTAVION identity. */
    public static Drawable emblem() {
        return new EmblemDrawable();
    }

    /** The gear shown at the top of Instagram's home page. */
    public static Drawable settings() {
        return new Glyph(spec(GEAR, "#E6B630", "#A87708"));
    }

    /** The "more" button shown on each comment. */
    public static Drawable more() {
        return new Glyph(spec(MORE, "#4A453E", "#2F2C27", 2.8f));
    }

    /** The "send a sound file" button above the chat box. */
    public static Drawable voiceFile() {
        return new Glyph(spec(MIC, "#E6B630", "#A87708"));
    }

    /** Copy / translate a caption or bio. */
    public static Drawable text() {
        return new Glyph(spec(TRANSLATE, "#E6B630", "#A87708"));
    }

    /** A neutral tile icon for rows that have no icon of their own. */
    public static Drawable defaultTile() {
        return new Glyph(spec(TUNE, "#E6B630", "#A87708"));
    }

    /** The round download glyph used by the buttons drawn over posts. */
    public static Drawable download() {
        return new Glyph(spec(DOWNLOAD, "#E6B630", "#A87708"));
    }

    /** Quick tactile press feedback on a tapped button. */
    public static void pop(View icon) {
        try {
            ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(icon,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 0.90f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 0.90f, 1f));
            a.setDuration(150);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator());
            a.start();
        } catch (Throwable ignored) { }
    }

    /** Glass-sheen iOS 18 squircle with crisp rounded-cap stroke glyph. */
    private static final class Glyph extends Drawable {
        private final Spec spec;
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path;
        private final RectF rect = new RectF();
        private final RectF borderRect = new RectF();
        private float lastW = -1f, lastH = -1f;

        Glyph(Spec spec) {
            this.spec = spec;
            Path p = SvgPath.parse(spec.glyph);
            path = p == null ? new Path() : p;
            border.setStyle(Paint.Style.STROKE);
            border.setColor(0x36FFFFFF);
            fg.setStyle(Paint.Style.STROKE);
            fg.setStrokeWidth(spec.strokeW);
            fg.setStrokeCap(Paint.Cap.ROUND);
            fg.setStrokeJoin(Paint.Join.ROUND);
            fg.setColor(Color.WHITE);
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width(), h = rect.height();
            if (w <= 0 || h <= 0) return;

            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                bg.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                        spec.c1, spec.c2, Shader.TileMode.CLAMP));
                sheen.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.top + h * 0.56f,
                        new int[]{0x42FFFFFF, 0x10FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            }

            float rad = w * 0.27f;
            canvas.drawRoundRect(rect, rad, rad, bg);
            canvas.drawRoundRect(rect, rad, rad, sheen);

            float sw = Math.max(1f, w * 0.025f);
            border.setStrokeWidth(sw);
            borderRect.set(rect.left + sw * 0.5f, rect.top + sw * 0.5f,
                    rect.right - sw * 0.5f, rect.bottom - sw * 0.5f);
            canvas.drawRoundRect(borderRect, Math.max(0f, rad - sw * 0.5f), Math.max(0f, rad - sw * 0.5f), border);

            canvas.save();
            float inset = w * 0.21f;
            float scale = (w - 2f * inset) / 24f;
            canvas.translate(rect.left + inset, rect.top + inset);
            canvas.scale(scale, scale);
            canvas.drawPath(path, fg);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
            bg.setAlpha(alpha);
            sheen.setAlpha(alpha);
            border.setAlpha(alpha);
            fg.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            bg.setColorFilter(cf);
            fg.setColorFilter(cf);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Standalone stroke icon for chevrons, search magnifying glass, and bottom dock tabs. */
    private static final class StrokeOnlyDrawable extends Drawable {
        private final Path path;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        StrokeOnlyDrawable(String d, int color, float strokeWidth) {
            Path p = SvgPath.parse(d);
            path = p == null ? new Path() : p;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeWidth);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width(), h = rect.height();
            if (w <= 0 || h <= 0) return;
            canvas.save();
            float size = Math.min(w, h);
            float dx = rect.left + (w - size) / 2f;
            float dy = rect.top + (h - size) / 2f;
            canvas.translate(dx, dy);
            canvas.scale(size / 24f, size / 24f);
            canvas.drawPath(path, paint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Wraps existing vector resource drawables inside a soft squircle badge. */
    private static final class WrappedBadgeDrawable extends Drawable {
        private final Drawable inner;
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF borderRect = new RectF();

        WrappedBadgeDrawable(Drawable src, int bgColor, int fgColor) {
            this.inner = src == null ? null : src.mutate();
            if (this.inner != null) this.inner.setTint(fgColor);
            bg.setColor(bgColor);
            border.setStyle(Paint.Style.STROKE);
            border.setColor(0x28FFFFFF);
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width();
            if (w <= 0) return;
            float rad = w * 0.27f;
            canvas.drawRoundRect(rect, rad, rad, bg);
            float sw = Math.max(1f, w * 0.025f);
            border.setStrokeWidth(sw);
            borderRect.set(rect.left + sw * 0.5f, rect.top + sw * 0.5f,
                    rect.right - sw * 0.5f, rect.bottom - sw * 0.5f);
            canvas.drawRoundRect(borderRect, Math.max(0f, rad - sw * 0.5f), Math.max(0f, rad - sw * 0.5f), border);
            if (inner != null) {
                int pad = Math.round(w * 0.23f);
                inner.setBounds(Math.round(rect.left) + pad, Math.round(rect.top) + pad,
                        Math.round(rect.right) - pad, Math.round(rect.bottom) - pad);
                inner.draw(canvas);
            }
        }

        @Override public void setAlpha(int alpha) {
            bg.setAlpha(alpha);
            border.setAlpha(alpha);
            if (inner != null) inner.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            bg.setColorFilter(cf);
            if (inner != null) inner.setColorFilter(cf);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Sculpted metallic-gold V emblem tile for INSTAVION branding spots. */
    private static final class EmblemDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vLeft = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vRight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path leftLeg = new Path();
        private final Path rightLeg = new Path();
        private final RectF rect = new RectF();
        private final RectF br = new RectF();
        private float lastW = -1f;

        EmblemDrawable() {
            bg.setColor(0x28D4AF37);
            border.setStyle(Paint.Style.STROKE);
            border.setColor(0x88E8C458);

            leftLeg.moveTo(4.6f, 5.6f);
            leftLeg.lineTo(9.85f, 5.6f);
            leftLeg.lineTo(9.85f, 6.4f);
            leftLeg.lineTo(8.65f, 6.55f);
            leftLeg.lineTo(12.2f, 15.1f);
            leftLeg.lineTo(12.2f, 18.4f);
            leftLeg.lineTo(11.45f, 18.4f);
            leftLeg.lineTo(5.95f, 6.55f);
            leftLeg.lineTo(4.6f, 6.4f);
            leftLeg.close();

            rightLeg.moveTo(14.7f, 5.6f);
            rightLeg.lineTo(19.4f, 5.6f);
            rightLeg.lineTo(19.4f, 6.4f);
            rightLeg.lineTo(18.05f, 6.55f);
            rightLeg.lineTo(12.55f, 18.4f);
            rightLeg.lineTo(11.9f, 18.4f);
            rightLeg.lineTo(11.9f, 15.1f);
            rightLeg.lineTo(16.35f, 6.55f);
            rightLeg.lineTo(14.7f, 6.4f);
            rightLeg.close();
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width(), h = rect.height();
            if (w <= 0 || h <= 0) return;
            if (w != lastW) {
                lastW = w;
                sheen.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                        0x40FFF0B8, 0x05D4AF37, Shader.TileMode.CLAMP));
                vLeft.setShader(new LinearGradient(4.6f, 5.6f, 12.2f, 18.4f,
                        new int[]{0xFFFFF2C2, 0xFFE8C458, 0xFFB8861E},
                        new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
                vRight.setShader(new LinearGradient(11.9f, 18.4f, 19.4f, 5.6f,
                        new int[]{0xFFA57718, 0xFFDCBA52, 0xFFFFF0B8},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            }
            float rad = w * 0.28f;
            canvas.drawRoundRect(rect, rad, rad, bg);
            canvas.drawRoundRect(rect, rad, rad, sheen);
            float sw = Math.max(1f, w * 0.032f);
            border.setStrokeWidth(sw);
            br.set(rect.left + sw * 0.5f, rect.top + sw * 0.5f,
                    rect.right - sw * 0.5f, rect.bottom - sw * 0.5f);
            canvas.drawRoundRect(br, Math.max(0f, rad - sw * 0.5f), Math.max(0f, rad - sw * 0.5f), border);
            canvas.save();
            float inset = w * 0.14f;
            float scale = (w - 2f * inset) / 24f;
            canvas.translate(rect.left + inset, rect.top + inset);
            canvas.scale(scale, scale);
            canvas.drawPath(leftLeg, vLeft);
            canvas.drawPath(rightLeg, vRight);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
            bg.setAlpha(alpha);
            sheen.setAlpha(alpha);
            border.setAlpha(alpha);
            vLeft.setAlpha(alpha);
            vRight.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            vLeft.setColorFilter(cf);
            vRight.setColorFilter(cf);
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
