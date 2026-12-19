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
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;

import venista.app.R;

import java.util.HashMap;
import java.util.Map;

/**
 * Coloured tile icons for the features added by this fork. Each icon is a rounded square with its
 * own gradient and a white glyph; switched-off features turn grey, and tapping pops the icon.
 */
public final class Icons {
    private Icons() {}

    /** Glyph paths on a 24x24 grid. */
    private static final String GHOST = "M12,2C7.58,2 4,5.58 4,10v12l2.67,-2 2.66,2 2.67,-2 2.67,2 2.66,-2L20,22V10c0,-4.42 -3.58,-8 -8,-8zM9,11.5A1.5,1.5 0 1,1 9,8.5 1.5,1.5 0 0,1 9,11.5zM15,11.5A1.5,1.5 0 1,1 15,8.5 1.5,1.5 0 0,1 15,11.5z";
    private static final String SHIELD = "M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12L21,5l-9,-4zM10,17l-4,-4 1.41,-1.41L10,14.17l6.59,-6.59L18,9l-8,8z";
    private static final String BADGE = "M20,7h-5V4c0,-1.1 -0.9,-2 -2,-2h-2c-1.1,0 -2,0.9 -2,2v3H4c-1.1,0 -2,0.9 -2,2v11c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V9c0,-1.1 -0.9,-2 -2,-2zM11,4h2v5h-2V4zM9,15a2,2 0 1,1 0.01,0zM15,13h4v2h-4zM15,16h3v2h-3z";
    private static final String PLAY = "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM10,16.5v-9l6,4.5 -6,4.5z";
    private static final String NOTE = "M14,2H6c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V8l-6,-6zM16,18H8v-2h8v2zM16,14H8v-2h8v2zM13,9V3.5L18.5,9H13z";
    private static final String CHAT = "M20,2H4c-1.1,0 -2,0.9 -2,2v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM6,9h12v2H6V9zM14,14H6v-2h8v2zM18,8H6V6h12v2z";
    private static final String HISTORY = "M13,3c-4.97,0 -9,4.03 -9,9H1l3.89,3.89 0.07,0.14L9,12H6c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9zM12,8v5l4.28,2.54 0.72,-1.21 -3.5,-2.08V8H12z";
    private static final String TRACE = "M3.5,18.49l6,-6.01 4,4L22,6.92l-1.41,-1.41 -7.09,7.97 -4,-4L2,16.99z";
    private static final String TOUCH = "M9,11.24V7.5C9,6.12 10.12,5 11.5,5S14,6.12 14,7.5v3.74c1.21,-0.81 2,-2.18 2,-3.74C16,5.01 13.99,3 11.5,3S7,5.01 7,7.5c0,1.56 0.79,2.93 2,3.74zM18.84,15.87l-4.54,-2.26c-0.17,-0.07 -0.35,-0.11 -0.54,-0.11H13v-6c0,-0.83 -0.67,-1.5 -1.5,-1.5S10,6.67 10,7.5v10.74l-3.43,-0.72c-0.08,-0.01 -0.15,-0.03 -0.24,-0.03 -0.31,0 -0.59,0.13 -0.79,0.33l-0.79,0.8 4.94,4.94c0.27,0.27 0.65,0.44 1.06,0.44h6.79c0.75,0 1.33,-0.55 1.44,-1.28l0.75,-5.27c0.01,-0.07 0.02,-0.14 0.02,-0.2 0,-0.62 -0.38,-1.16 -0.91,-1.38z";
    private static final String SAVE = "M17,3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V7l-4,-4zM12,19c-1.66,0 -3,-1.34 -3,-3s1.34,-3 3,-3 3,1.34 3,3 -1.34,3 -3,3zM15,9H5V5h10v4z";
    private static final String SEARCH = "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z";
    private static final String BUG = "M20,8h-2.81c-0.45,-0.78 -1.07,-1.45 -1.82,-1.96L17,4.41 15.59,3l-2.17,2.17C12.96,5.06 12.49,5 12,5s-0.96,0.06 -1.41,0.17L8.41,3 7,4.41l1.62,1.63C7.88,6.55 7.26,7.22 6.81,8H4v2h2.09c-0.05,0.33 -0.09,0.66 -0.09,1v1H4v2h2v1c0,0.34 0.04,0.67 0.09,1H4v2h2.81c1.04,1.79 2.97,3 5.19,3s4.15,-1.21 5.19,-3H20v-2h-2.09c0.05,-0.33 0.09,-0.66 0.09,-1v-1h2v-2h-2v-1c0,-0.34 -0.04,-0.67 -0.09,-1H20V8zM14,16h-4v-2h4v2zM14,12h-4v-2h4v2z";
    private static final String FONT = "M9.93,13.5h4.14L12,7.98zM20,2L4,2c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2L22,4c0,-1.1 -0.9,-2 -2,-2zM15.88,18l-1.12,-3h-5.5l-1.12,3H5.5l5,-12h2l5,12h-1.62z";
    private static final String EMOJI = "M11.99,2C6.47,2 2,6.48 2,12s4.47,10 9.99,10C17.52,22 22,17.52 22,12S17.52,2 11.99,2zM8.5,8a1.5,1.5 0 1,1 0,3 1.5,1.5 0 0,1 0,-3zM15.5,8a1.5,1.5 0 1,1 0,3 1.5,1.5 0 0,1 0,-3zM12,18c-2.33,0 -4.31,-1.46 -5.11,-3.5h10.22C16.31,16.54 14.33,18 12,18z";
    private static final String RESET = "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -7.99,8s3.57,8 7.99,8c3.73,0 6.84,-2.55 7.73,-6h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78L13,11h7V4l-2.35,2.35z";
    private static final String MIC = "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z";
    private static final String CALL = "M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z";
    private static final String DOWNLOAD = "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z";
    private static final String EYE_OFF = "M12,7c2.76,0 5,2.24 5,5 0,0.65 -0.13,1.26 -0.36,1.83l2.92,2.92c1.51,-1.26 2.7,-2.89 3.43,-4.75 -1.73,-4.39 -6,-7.5 -11,-7.5 -1.4,0 -2.74,0.25 -3.98,0.7l2.16,2.16C10.74,7.13 11.35,7 12,7zM2,4.27l2.28,2.28 0.46,0.46C3.08,8.3 1.78,10.02 1,12c1.73,4.39 6,7.5 11,7.5 1.55,0 3.03,-0.3 4.38,-0.84l0.42,0.42L19.73,22 21,20.73 3.27,3 2,4.27zM7.53,9.8l1.55,1.55c-0.05,0.21 -0.08,0.43 -0.08,0.65 0,1.66 1.34,3 3,3 0.22,0 0.44,-0.03 0.65,-0.08l1.55,1.55c-0.67,0.33 -1.41,0.53 -2.2,0.53 -2.76,0 -5,-2.24 -5,-5 0,-0.79 0.2,-1.53 0.53,-2.2z";
    private static final String GRID = "M3,3h8v8H3V3zM13,3h8v8h-8V3zM3,13h8v8H3v-8zM13,13h8v8h-8v-8z";
    private static final String CHART = "M5,9.2h3V19H5V9.2zM10.6,5h2.8v14h-2.8V5zM16.2,13H19v6h-2.8v-6z";
    private static final String PALETTE = "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9c0.83,0 1.5,-0.67 1.5,-1.5 0,-0.39 -0.15,-0.74 -0.39,-1.01 -0.23,-0.26 -0.38,-0.61 -0.38,-0.99 0,-0.83 0.67,-1.5 1.5,-1.5H16c2.76,0 5,-2.24 5,-5 0,-4.42 -4.03,-8 -9,-8zM6.5,12a1.5,1.5 0 1,1 0,-3 1.5,1.5 0 0,1 0,3zM9.5,8a1.5,1.5 0 1,1 0,-3 1.5,1.5 0 0,1 0,3zM14.5,8a1.5,1.5 0 1,1 0,-3 1.5,1.5 0 0,1 0,3zM17.5,12a1.5,1.5 0 1,1 0,-3 1.5,1.5 0 0,1 0,3z";
    private static final String FILM = "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4C2.9,4 2,4.9 2,6v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4h-4z";
    private static final String MAP = "M20.5,3l-0.16,0.03L15,5.1 9,3 3.36,4.9c-0.21,0.07 -0.36,0.25 -0.36,0.48V20.5c0,0.28 0.22,0.5 0.5,0.5l0.16,-0.03L9,18.9l6,2.1 5.64,-1.9c0.21,-0.07 0.36,-0.25 0.36,-0.48V3.5c0,-0.28 -0.22,-0.5 -0.5,-0.5zM15,19l-6,-2.11V5l6,2.11V19z";
    private static final String TUNE = "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10zM15,9h2V7h4V5h-4V3h-2v6z";
    private static final String TRASH = "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z";

    private static final String GEAR = "M12,8a4,4 0 1,0 0.01,0zM10.5,2h3l0.5,2.6 1.7,0.7 2.2,-1.5 2.1,2.1 -1.5,2.2 0.7,1.7 2.8,0.7v3l-2.8,0.5 -0.7,1.7 1.5,2.2 -2.1,2.1 -2.2,-1.5 -1.7,0.7 -0.5,2.8h-3l-0.5,-2.8 -1.7,-0.7 -2.2,1.5 -2.1,-2.1 1.5,-2.2 -0.7,-1.7 -2.8,-0.5v-3l2.8,-0.5 0.7,-1.7 -1.5,-2.2 2.1,-2.1 2.2,1.5 1.7,-0.7z";

    private static final String MORE = "M6,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM18,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z";

    private static final String TRANSLATE = "M12.87,15.07l-2.54,-2.51 0.03,-0.03c1.74,-1.94 2.98,-4.17 3.71,-6.53H17V4h-7V2H8v2H1v1.99h11.17C11.5,7.92 10.44,9.75 9,11.35 8.07,10.32 7.3,9.19 6.69,8h-2c0.73,1.63 1.73,3.17 2.98,4.56l-5.09,5.02L4,19l5,-5 3.11,3.11 0.76,-2.04zM18.5,10h-2L12,22h2l1.12,-3h4.75L21,22h2l-4.5,-12zM15.88,17l1.62,-4.33L19.12,17h-3.24z";

    private static final class Spec {
        final String glyph; final int c1, c2;
        Spec(String glyph, String a, String b) { this.glyph = glyph; c1 = Color.parseColor(a); c2 = Color.parseColor(b); }
    }

    private static Spec spec(String glyph, String a, String b) { return new Spec(glyph, a, b); }

    /** Looks up the icon for a tile title; null when the title does not belong to this fork. */
    private static Map<String, Spec> table(Context c) {
        Map<String, Spec> m = new HashMap<>();
        Spec ghost = spec(GHOST, "#7C4DFF", "#B388FF");
        put(m, c, ghost, R.string.ifl_ghost_tile_on, R.string.ifl_ghost_tile_off);
        put(m, c, spec(SHIELD, "#00C853", "#69F0AE"), R.string.ifl_shield_on, R.string.ifl_shield_off);
        put(m, c, spec(BADGE, "#2979FF", "#82B1FF"), R.string.ifl_employee_on, R.string.ifl_employee_off);
        put(m, c, spec(PLAY, "#FF1744", "#FF8A80"), R.string.ifl_autoplay_on, R.string.ifl_autoplay_off);
        put(m, c, spec(NOTE, "#FFAB00", "#FFE57F"), R.string.ifl_notes_on, R.string.ifl_notes_off);
        put(m, c, spec(CHAT, "#00B8D4", "#84FFFF"), R.string.ifl_dmsave_on, R.string.ifl_dmsave_off);
        put(m, c, spec(HISTORY, "#F50057", "#FF80AB"), R.string.ifl_dmh_tile, 0);
        put(m, c, spec(TRACE, "#6200EA", "#B388FF"), R.string.ifl_trace_on, R.string.ifl_trace_off);
        put(m, c, spec(TOUCH, "#00BFA5", "#A7FFEB"), R.string.ifl_taps_on, R.string.ifl_taps_off);
        put(m, c, spec(SAVE, "#304FFE", "#8C9EFF"), R.string.ifl_trace_save, 0);
        put(m, c, spec(SEARCH, "#FF6D00", "#FFD180"), R.string.ifl_dmscan_tile, 0);
        put(m, c, spec(BUG, "#D50000", "#FF8A80"), R.string.ifl_diag_tile, 0);
        put(m, c, spec(FONT, "#AA00FF", "#EA80FC"), R.string.ifl_font_tile, R.string.ifl_font_tile_set);
        put(m, c, spec(EMOJI, "#FFD600", "#FFFF8D"), R.string.ifl_emoji_tile, R.string.ifl_emoji_tile_set);
        put(m, c, spec(RESET, "#546E7A", "#B0BEC5"), R.string.ifl_font_reset, 0);
        put(m, c, spec(MIC, "#E91E63", "#F48FB1"), R.string.ifl_voice_tile_title, 0);
        put(m, c, spec(CALL, "#00C853", "#B9F6CA"), R.string.ifl_call_tile_on, R.string.ifl_call_tile_off);
        put(m, c, spec(DOWNLOAD, "#0091EA", "#80D8FF"), R.string.ifl_media_tile, 0);
        put(m, c, spec(CHAT, "#FF4081", "#FF9E80"), R.string.ifl_typing_on, R.string.ifl_typing_off);
        put(m, c, spec(EYE_OFF, "#651FFF", "#B388FF"), R.string.ifl_seen_on, R.string.ifl_seen_off);
        put(m, c, spec(DOWNLOAD, "#00B0FF", "#18FFFF"), R.string.ifl_postbtn_on, R.string.ifl_postbtn_off);
        put(m, c, spec(FILM, "#FF5252", "#FF8A80"), R.string.ifl_ui_h264, 0);
        put(m, c, spec(CHAT, "#00B8D4", "#84FFFF"), R.string.ifl_ui_dm_media, 0);
        put(m, c, spec(MAP, "#FF6D00", "#FFD180"), R.string.ifl_ui_visits, 0);
        put(m, c, spec(EYE_OFF, "#651FFF", "#B388FF"), R.string.ifl_ui_sugg_posts, 0);
        put(m, c, spec(EYE_OFF, "#00897B", "#80CBC4"), R.string.ifl_ui_counts, 0);
        put(m, c, spec(GRID, "#5E35B1", "#B39DDB"), R.string.ifl_ui_tabs, 0);
        put(m, c, spec(EYE_OFF, "#D81B60", "#F48FB1"), R.string.ifl_hidden_title, 0);
        put(m, c, spec(SAVE, "#3949AB", "#9FA8DA"), R.string.ifl_archive_title, 0);
        put(m, c, spec(PALETTE, "#8E24AA", "#CE93D8"), R.string.ifl_look_title, 0);
        put(m, c, spec(CHART, "#00ACC1", "#80DEEA"), R.string.ifl_usage_title, 0);
        put(m, c, spec(GEAR, "#455A64", "#B0BEC5"), R.string.ifl_mc_title, 0);
        put(m, c, spec(DOWNLOAD, "#0091EA", "#80D8FF"), R.string.ifl_fonts_repo_title, 0);
        put(m, c, spec(GHOST, "#7C4DFF", "#B388FF"), R.string.ifl_section_privacy, 0);
        put(m, c, spec(CHAT, "#00B8D4", "#84FFFF"), R.string.ifl_section_messages, 0);
        put(m, c, spec(DOWNLOAD, "#0091EA", "#80D8FF"), R.string.ifl_section_media, 0);
        put(m, c, spec(PLAY, "#FF1744", "#FF8A80"), R.string.ifl_section_reels, 0);
        put(m, c, spec(EYE_OFF, "#651FFF", "#B388FF"), R.string.ifl_section_hiding, 0);
        put(m, c, spec(PALETTE, "#8E24AA", "#CE93D8"), R.string.ifl_section_look, 0);
        put(m, c, spec(BUG, "#D50000", "#FF8A80"), R.string.ifl_section_tools, 0);
        put(m, c, spec(GEAR, "#455A64", "#B0BEC5"), R.string.ifl_ui_general, 0);
        put(m, c, spec(TRACE, "#6200EA", "#B388FF"), R.string.ifl_about_title, 0);
        return m;
    }

    private static void put(Map<String, Spec> m, Context c, Spec s, int on, int off) {
        if (on != 0) m.put(c.getString(on), s);
        if (off != 0) m.put(c.getString(off), new Spec(s.glyph, "#78909C", "#B0BEC5"));
        // the "set" variants of the font tiles stay coloured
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

    /** The coloured icon registered for a tile title, or null when there is none. */
    public static Drawable of(Context c, int titleRes) {
        Spec s = table(c).get(c.getString(titleRes));
        return s == null ? null : new Glyph(s);
    }

    /** The gear shown at the top of Instagram's home page. */
    public static Drawable settings() {
        return new Glyph(spec(GEAR, "#7C4DFF", "#00B0FF"));
    }

    /** The "more" button shown on each comment. */
    public static Drawable more() {
        return new Glyph(spec(MORE, "#6B7280", "#9CA3AF"));
    }

    /** The "send a sound file" button above the chat box. */
    public static Drawable voiceFile() {
        return new Glyph(spec(MIC, "#7C4DFF", "#FF4081"));
    }

    /** Copy / translate a caption or bio. */
    public static Drawable text() {
        return new Glyph(spec(TRANSLATE, "#0D9488", "#22C55E"));
    }

    /** A neutral tile icon for rows that have no icon of their own. */
    public static Drawable defaultTile() {
        return new Glyph(spec(TUNE, "#8B5CF6", "#C4B5FD"));
    }

    /** The round download glyph used by the buttons drawn over posts. */
    public static Drawable download() {
        return new Glyph(spec(DOWNLOAD, "#0091EA", "#00E5FF"));
    }

    /** A plain, quick press feedback on a tapped button — a small dip, no bounce or rotation. */
    public static void pop(View icon) {
        try {
            ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(icon,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 0.92f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 0.92f, 1f));
            a.setDuration(140);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator());
            a.start();
        } catch (Throwable ignored) { }
    }

    private static final class Glyph extends Drawable {
        private final Spec spec;
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path;

        Glyph(Spec spec) {
            this.spec = spec;
            Path p = SvgPath.parse(spec.glyph);
            path = p == null ? new Path() : p;
            path.setFillType(Path.FillType.EVEN_ODD);
            fg.setColor(Color.WHITE);
            fg.setShadowLayer(2f, 0, 1f, 0x55000000);
        }

        @Override public void draw(Canvas canvas) {
            RectF r = new RectF(getBounds());
            bg.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, spec.c1, spec.c2, Shader.TileMode.CLAMP));
            float rad = r.width() * 0.3f;
            canvas.drawRoundRect(r, rad, rad, bg);
            canvas.save();
            float inset = r.width() * 0.2f;
            float scale = (r.width() - 2 * inset) / 24f;
            canvas.translate(r.left + inset, r.top + inset);
            canvas.scale(scale, scale);
            canvas.drawPath(path, fg);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { bg.setAlpha(alpha); fg.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bg.setColorFilter(cf); fg.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
