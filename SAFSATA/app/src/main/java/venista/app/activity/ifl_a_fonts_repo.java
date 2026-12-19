package venista.app.activity;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import venista.app.R;
import venista.app.font.FontManager;
import venista.app.trace.Trace;
import venista.app.ui.Txt;

/**
 * A store of fonts and emoji sets kept in a repository (a manifest JSON with, for each item, a
 * name, a small preview picture and the font file). The list shows the preview pictures only, so
 * nothing heavy is downloaded to browse; tapping "download" pulls the font itself in the
 * background with a progress bar and then sets it as the app's text or emoji font.
 *
 * The manifest URL is {@link #MANIFEST()}; point it at your own to offer any TTF/OTF.
 */
public class ifl_a_fonts_repo extends Activity {
    // raw manifest in the repository; each item: {name, kind:"font"|"emoji", size, url, preview, by}
    private static String MANIFEST() { return venista.app.sec.Vt.g(5); }
    private static final int BG = 0xFF000000, CARD = 0xFF1C1C1E, LABEL = 0xFF98989F, BLUE = 0xFF0A84FF, GREEN = 0xFF30D158;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService NET = Executors.newFixedThreadPool(3);

    private LinearLayout list;
    // one entry per card so the search/filter can show or hide them without reloading
    private static final class Item { View card; String name; boolean emoji; }
    private final java.util.List<Item> items = new java.util.ArrayList<>();
    private String query = "";
    private int filterKind = 0; // 0 = all, 1 = fonts, 2 = emoji
    private android.widget.TextView[] chips;

    private void applyFilter() {
        String q = query.trim().toLowerCase(java.util.Locale.ROOT);
        for (Item it : items) {
            boolean kindOk = filterKind == 0 || (filterKind == 1 && !it.emoji) || (filterKind == 2 && it.emoji);
            boolean nameOk = q.isEmpty() || it.name.toLowerCase(java.util.Locale.ROOT).contains(q);
            it.card.setVisibility(kindOk && nameOk ? View.VISIBLE : View.GONE);
        }
        if (chips != null) for (int i = 0; i < chips.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(14));
            g.setColor(i == filterKind ? BLUE : CARD);
            chips[i].setBackground(g);
        }
    }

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
        list.addView(text(Txt.s(R.string.ifl_fonts_repo_title), 22, Color.WHITE, true));
        TextView d = text(Txt.s(R.string.ifl_fonts_repo_desc), 13, LABEL, false);
        d.setPadding(0, dp(6), 0, dp(10));
        list.addView(d);

        // search box
        android.widget.EditText search = new android.widget.EditText(this);
        search.setHint("بحث…");
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(LABEL);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(CARD); sg.setCornerRadius(dp(12));
        search.setBackground(sg);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) { query = s.toString(); applyFilter(); }
            public void afterTextChanged(android.text.Editable s) {}
        });
        LinearLayout.LayoutParams sp2 = new LinearLayout.LayoutParams(-1, -2);
        sp2.bottomMargin = dp(8);
        list.addView(search, sp2);

        // category chips: All / Fonts / Emoji
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {"الكل", "خطوط", "إيموجي"};
        chips = new android.widget.TextView[3];
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView chip = text(labels[i], 13, Color.WHITE, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(14), dp(7), dp(14), dp(7));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.rightMargin = dp(8);
            chip.setOnClickListener(v -> { filterKind = k; applyFilter(); });
            chips[i] = chip;
            chipRow.addView(chip, cp);
        }
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(-1, -2);
        crp.bottomMargin = dp(10);
        list.addView(chipRow, crp);
        applyFilter(); // colour the chips

        TextView loading = text(Txt.s(R.string.ifl_fonts_repo_loading), 14, LABEL, false);
        list.addView(loading);
        load(loading);
    }

    private void load(TextView loading) {
        NET.execute(() -> {
            try {
                String json = fetchText(MANIFEST());
                JSONArray arr = new JSONObject(json).optJSONArray("items");
                if (arr == null) arr = new JSONArray(json);
                final JSONArray items = arr;
                Trace.step("fonts.repo", "manifest loaded: " + items.length() + " items");
                MAIN.post(() -> {
                    list.removeView(loading);
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject o = items.optJSONObject(i);
                        if (o == null) continue;
                        View c = card(o);
                        list.addView(c);
                        Item it = new Item();
                        it.card = c;
                        it.name = o.optString("name", "");
                        it.emoji = "emoji".equalsIgnoreCase(o.optString("kind", ""));
                        this.items.add(it);
                    }
                    if (items.length() == 0) list.addView(text(Txt.s(R.string.ifl_fonts_repo_empty), 14, LABEL, false));
                    applyFilter();
                });
            } catch (Throwable t) {
                Trace.step("fonts.repo", "manifest failed: " + t);
                MAIN.post(() -> loading.setText(Txt.s(R.string.ifl_fonts_repo_failed)));
            }
        });
    }

    private View card(JSONObject o) {
        final String name = o.optString("name", "?");
        final String url = o.optString("url", "");
        final String preview = o.optString("preview", "");
        final boolean emoji = "emoji".equalsIgnoreCase(o.optString("kind", "font"));
        final long size = o.optLong("size", 0);
        String by = o.optString("by", "");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(14));
        card.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        card.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        TextView title = text(name, 16, Color.WHITE, true);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(text((emoji ? "😊 " : "Aa ") + (size > 0 ? String.format(java.util.Locale.US, "%.1f MB", size / 1048576.0) : ""), 12, LABEL, false));
        card.addView(head);
        if (!by.isEmpty()) card.addView(text(by, 11, LABEL, false));

        // preview picture only — the heavy font file is not fetched to browse
        ImageView img = new ImageView(this);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_START);
        img.setBackgroundColor(0x11FFFFFF);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, dp(72));
        ip.topMargin = dp(8);
        card.addView(img, ip);
        if (!preview.isEmpty()) thumb(preview, img);
        else img.setVisibility(View.GONE);

        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(8);
        card.addView(bar, bp);

        TextView btn = text(Txt.s(R.string.ifl_fonts_repo_download), 14, Color.WHITE, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bgd = new GradientDrawable();
        bgd.setColor(BLUE);
        bgd.setCornerRadius(dp(12));
        btn.setBackground(bgd);
        LinearLayout.LayoutParams btp = new LinearLayout.LayoutParams(-1, -2);
        btp.topMargin = dp(10);
        card.addView(btn, btp);
        btn.setOnClickListener(v -> {
            if (url.isEmpty()) { Toast.makeText(this, name, Toast.LENGTH_SHORT).show(); return; }
            btn.setEnabled(false);
            btn.setText(Txt.s(R.string.ifl_fonts_repo_downloading));
            bar.setVisibility(View.VISIBLE);
            bar.setProgress(0);
            download(name, url, emoji, bar, btn, bgd);
        });
        return card;
    }

    /** The font itself, in the background, with the progress bar moving; then it is installed. */
    private void download(String name, String url, boolean emoji, ProgressBar bar, TextView btn, GradientDrawable bgd) {
        NET.execute(() -> {
            File out = new File(getCacheDir(), "repo_" + Integer.toHexString(url.hashCode()) + (emoji ? ".emoji" : ".font"));
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(60000);
                int len = h.getContentLength();
                long got = 0;
                try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(out)) {
                    byte[] buf = new byte[65536];
                    int n;
                    long lastPost = 0;
                    while ((n = in.read(buf)) > 0) {
                        o.write(buf, 0, n);
                        got += n;
                        if (len > 0 && System.currentTimeMillis() - lastPost > 60) {
                            lastPost = System.currentTimeMillis();
                            final int pct = (int) (got * 100 / len);
                            MAIN.post(() -> bar.setProgress(pct));
                        }
                    }
                } finally {
                    h.disconnect();
                }
                Trace.step("fonts.repo", "downloaded " + name + " (" + got / 1024 + " KB), installing as " + (emoji ? "emoji" : "text"));
                MAIN.post(() -> bar.setProgress(100));
                final FontManager.Result r = FontManager.chooseFile(this, out, emoji);
                MAIN.post(() -> {
                    bar.setVisibility(View.GONE);
                    btn.setEnabled(true);
                    boolean ok = r == FontManager.Result.OK;
                    btn.setText(Txt.s(ok ? R.string.ifl_fonts_repo_applied : R.string.ifl_fonts_repo_download));
                    bgd.setColor(ok ? GREEN : BLUE);
                    int msg = r == FontManager.Result.OK ? R.string.ifl_font_applied
                            : r == FontManager.Result.NOT_A_FONT ? R.string.ifl_font_not_a_font
                            : r == FontManager.Result.TOO_BIG ? R.string.ifl_font_too_big
                            : r == FontManager.Result.NEEDS_TEXT_BASE ? R.string.ifl_font_needs_text : R.string.ifl_font_error;
                    Toast.makeText(this, Txt.s(msg), Toast.LENGTH_LONG).show();
                });
            } catch (Throwable t) {
                out.delete();
                Trace.step("fonts.repo", "download failed: " + t);
                MAIN.post(() -> {
                    bar.setVisibility(View.GONE);
                    btn.setEnabled(true);
                    btn.setText(Txt.s(R.string.ifl_fonts_repo_download));
                    Toast.makeText(this, Txt.s(R.string.ifl_fonts_repo_failed), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void thumb(String url, ImageView into) {
        NET.execute(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(12000);
                h.setReadTimeout(20000);
                Bitmap bm;
                try (InputStream in = h.getInputStream()) { bm = BitmapFactory.decodeStream(in); }
                finally { h.disconnect(); }
                if (bm != null) MAIN.post(() -> into.setImageBitmap(bm));
                else MAIN.post(() -> into.setVisibility(View.GONE));
            } catch (Throwable t) {
                MAIN.post(() -> into.setVisibility(View.GONE));
            }
        });
    }

    private static String fetchText(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(20000);
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            }
            return bo.toString("UTF-8");
        } finally {
            h.disconnect();
        }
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
}
