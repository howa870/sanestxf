package venista.app.activity;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

import venista.app.R;
import venista.app.font.FontManager;
import venista.app.ui.Txt;

/**
 * Theme and fonts in one page, with all their details: the theme chosen for Instagram and the one
 * in use now, the text font and the emoji font (file, size, family, what they can draw, a live
 * preview), the story fonts, and buttons to change each of them.
 */
public class ifl_a_look extends Activity {
    private static final int BG = 0xFF000000, CARD = 0xFF1C1C1E, LABEL = 0xFF98989F, BLUE = 0xFF0A84FF;
    public static final String PREFS = "ifl_look", THEME = "theme";
    private LinearLayout list;

    @Override protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(40), dp(16), dp(24));
        sv.addView(list);
        setContentView(sv);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        list.removeAllViews();
        list.addView(text(Txt.s(R.string.ifl_look_title), 22, Color.WHITE, true));

        // ---- theme ----
        int chosen = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(THEME, -1);
        boolean nightNow = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        String[] names = {Txt.s(R.string.ifl_theme_dark), Txt.s(R.string.ifl_theme_light), Txt.s(R.string.ifl_theme_system)};
        LinearLayout theme = card(Txt.s(R.string.ifl_theme_title));
        row(theme, Txt.s(R.string.ifl_look_chosen), chosen < 0 ? names[2] : names[chosen]);
        row(theme, Txt.s(R.string.ifl_look_now), nightNow ? names[0] : names[1]);
        String phone = "-";
        try {
            UiModeManager ui = (UiModeManager) getSystemService(UI_MODE_SERVICE);
            int m = ui.getNightMode();
            phone = m == UiModeManager.MODE_NIGHT_YES ? names[0] : m == UiModeManager.MODE_NIGHT_NO ? names[1] : names[2];
        } catch (Throwable ignored) { }
        row(theme, Txt.s(R.string.ifl_look_phone), phone);
        row(theme, Txt.s(R.string.ifl_look_how), Build.VERSION.SDK_INT >= 31 ? "UiModeManager.setApplicationNightMode (Android " + Build.VERSION.RELEASE + ")"
                : Txt.s(R.string.ifl_look_old_android));
        LinearLayout tb = buttons(theme);
        for (int i = 0; i < 3; i++) {
            final int w = i;
            tb.addView(button(names[i], i == (chosen < 0 ? 2 : chosen), v -> applyNight(w)));
        }

        // ---- text font ----
        LinearLayout font = card(Txt.s(R.string.ifl_ui_font));
        fontRows(font, FontManager.textFileNow(), false);
        LinearLayout fb = buttons(font);
        fb.addView(button(Txt.s(R.string.ifl_look_change), false, v -> pick(false)));

        // ---- emoji font ----
        LinearLayout emoji = card(Txt.s(R.string.ifl_ui_emoji));
        fontRows(emoji, FontManager.emojiFileNow(), true);
        row(emoji, Txt.s(R.string.ifl_look_emoji_mode), FontManager.hasEmoji()
                ? Txt.s(R.string.ifl_look_emoji_user) : Txt.s(R.string.ifl_look_emoji_phone));
        LinearLayout eb = buttons(emoji);
        eb.addView(button(Txt.s(R.string.ifl_look_change), false, v -> pick(true)));

        // ---- story fonts ----
        LinearLayout story = card(Txt.s(R.string.ifl_sf_title));
        int n = 0;
        try { n = venista.app.story.StoryFonts.cached().size(); } catch (Throwable ignored) { }
        row(story, Txt.s(R.string.ifl_look_count), String.valueOf(n));
        row(story, Txt.s(R.string.ifl_look_effects), Txt.s(R.string.ifl_look_effects_d));
        LinearLayout sb = buttons(story);
        sb.addView(button(Txt.s(R.string.ifl_look_open), false, v -> startActivity(new Intent(this, ifl_a_story_fonts.class))));

        // ---- reset ----
        LinearLayout reset = card(Txt.s(R.string.ifl_font_reset));
        LinearLayout rb = buttons(reset);
        rb.addView(button(Txt.s(R.string.ifl_font_reset), false, v -> {
            FontManager.reset(this);
            Toast.makeText(this, Txt.s(R.string.ifl_font_was_reset), Toast.LENGTH_SHORT).show();
            render();
        }));
    }

    private void applyNight(int which) {
        try {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(THEME, which).apply();
            UiModeManager ui = (UiModeManager) getSystemService(UI_MODE_SERVICE);
            int mode = which == 0 ? UiModeManager.MODE_NIGHT_YES : which == 1 ? UiModeManager.MODE_NIGHT_NO : UiModeManager.MODE_NIGHT_AUTO;
            if (Build.VERSION.SDK_INT >= 31) ui.setApplicationNightMode(mode);
            venista.app.trace.Trace.event("ACT", "theme set to " + which);
            Toast.makeText(this, Txt.s(R.string.ifl_theme_done), Toast.LENGTH_LONG).show();
            render();
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t), Toast.LENGTH_LONG).show();
        }
    }

    private void pick(boolean emoji) {
        // the font is chosen on the main settings page, which knows how to import it
        startActivity(new Intent(this, ifl_a_menu.class).putExtra("pick_font", emoji ? "emoji" : "text"));
    }

    private void fontRows(LinearLayout card, File file, boolean emoji) {
        if (file == null) {
            row(card, Txt.s(R.string.ifl_look_file), Txt.s(R.string.ifl_look_none));
            return;
        }
        row(card, Txt.s(R.string.ifl_look_file), file.getName());
        if (file.exists()) {
            row(card, Txt.s(R.string.ifl_look_size), String.format(Locale.US, "%.2f MB", file.length() / 1048576.0));
            row(card, Txt.s(R.string.ifl_look_kind), kind(file));
        }
        Typeface tf = null;
        try { if (file.exists()) tf = Typeface.createFromFile(file); } catch (Throwable ignored) { }
        if (tf != null) {
            Paint p = new Paint();
            p.setTypeface(tf);
            StringBuilder can = new StringBuilder();
            String[][] tests = {{"Arabic", "ع"}, {"Latin", "A"}, {"Digits", "7"}, {"Arabic digits", "٧"}, {"Persian", "پ"},
                    {"Emoji 😀", "😀"}, {"Emoji ❤️", "❤️"}, {"Emoji 🫨 (15)", "🫨"}, {"Emoji 🫩 (16)", "🫩"}};
            for (String[] t : tests) can.append(p.hasGlyph(t[1]) ? "✓ " : "✗ ").append(t[0]).append('\n');
            row(card, Txt.s(R.string.ifl_look_draws), can.toString().trim());
            TextView preview = text(emoji ? "😀 😂 ❤️ 🔥 👍🏽 🇮🇶 🥺 🫨" : "أبجد هوز حطي كلمن ١٢٣ — SAFSATA 123", 20, Color.WHITE, false);
            preview.setTypeface(tf);
            preview.setPadding(0, dp(8), 0, dp(4));
            card.addView(preview);
        }
    }

    private static String kind(File f) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            byte[] m = new byte[4];
            if (in.read(m) < 4) return "?";
            if (m[0] == 'O' && m[1] == 'T' && m[2] == 'T' && m[3] == 'O') return "OpenType (CFF) .otf";
            if (m[0] == 0 && m[1] == 1 && m[2] == 0 && m[3] == 0) return "TrueType .ttf";
            if (m[0] == 't' && m[1] == 't' && m[2] == 'c' && m[3] == 'f') return "TrueType collection .ttc";
            return "?";
        } catch (Throwable t) {
            return "?";
        }
    }

    // ---- small views ----------------------------------------------------------------------------

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(14));
        c.setBackground(g);
        c.addView(text(title, 16, Color.WHITE, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        list.addView(c, lp);
        return c;
    }

    private void row(LinearLayout card, String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(6), 0, 0);
        r.addView(text(label, 12, LABEL, false));
        TextView v = text(value, 14, Color.WHITE, false);
        v.setTextIsSelectable(true);
        r.addView(v);
        card.addView(r);
    }

    private LinearLayout buttons(LinearLayout card) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setPadding(0, dp(10), 0, 0);
        card.addView(b);
        return b;
    }

    private TextView button(String s, boolean on, View.OnClickListener click) {
        TextView t = text(s, 13.5f, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? BLUE : 0xFF2A3038);
        g.setCornerRadius(dp(18));
        t.setBackground(g);
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        t.setLayoutParams(lp);
        return t;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @SuppressWarnings("unused")
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
}
