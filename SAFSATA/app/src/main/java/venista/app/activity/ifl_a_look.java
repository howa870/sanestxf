package venista.app.activity;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.font.FontManager;
import venista.app.trace.Trace;
import venista.app.ui.Icons;
import venista.app.ui.InstagramThemeEngine;
import venista.app.ui.SafsataThemes;
import venista.app.ui.Txt;

/**
 * SAFSATA's Themes Store — controls themes applied directly to Instagram's UI
 * at runtime via {@link InstagramThemeEngine} (does NOT recolor SAFSATA itself).
 *
 * - Keeps PREFS = "ifl_look" and THEME = "theme" for Instagram's existing
 *   dark/light/system night mode via UiModeManager.setApplicationNightMode (Android 12+).
 * - Stores the selected Instagram theme under "ig_theme_id" (default = "default"
 *   for untouched original Instagram).
 * - Keeps SAFSATA's own settings UI in a fixed sleek dark iOS palette.
 */
public class ifl_a_look extends Activity {
    public static final String PREFS = "ifl_look", THEME = "theme";

    // Fixed SAFSATA UI palette (independent of the selected Instagram theme)
    private static final int SAF_BG = 0xFF000000;
    private static final int SAF_CARD = 0xFF141418;
    private static final int SAF_SURFACE = 0xFF202026;
    private static final int SAF_STROKE = 0x22FFFFFF;
    private static final int SAF_TEXT = 0xFFFFFFFF;
    private static final int SAF_SUB = 0xFF98989F;
    private static final int SAF_ACCENT = 0xFF0A84FF;
    private static final int GREEN = 0xFF30D158;
    private static final int GREEN_DARK = 0xFF16A34A;

    private static final class CardRef {
        SafsataThemes.ThemeSpec spec;
        LinearLayout card;
        TextView statusBadge;
        TextView applyBtn;
    }

    private LinearLayout cardsBox;
    private LinearLayout emptyBox;
    private EditText searchInput;
    private TextView clearBtn;
    private TextView statusTitle;
    private TextView statusMeta;
    private View statusDot;
    private final List<CardRef> cardRefs = new ArrayList<>();
    private final List<TextView> categoryChips = new ArrayList<>();
    private final List<TextView> nightSegBtns = new ArrayList<>();
    private final String[] catKeys = {
            SafsataThemes.CAT_ALL,
            SafsataThemes.CAT_DARK,
            SafsataThemes.CAT_COLORFUL,
            SafsataThemes.CAT_VIBRANT,
            SafsataThemes.CAT_MINIMAL
    };

    private String query = "";
    private String activeCat = SafsataThemes.CAT_ALL;
    private boolean ar;
    private Typeface tfRegular;
    private Typeface tfMedium;
    private SafsataThemes.ThemeSpec activeIgTheme;

    @Override protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        try {
            ar = "ar".equals(Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            ar = true;
        }
        initTypefaces();
        activeIgTheme = SafsataThemes.current(this);
        buildScreen();
    }

    @Override protected void onResume() {
        super.onResume();
        activeIgTheme = SafsataThemes.current(this);
        refreshStatusAndCards();
    }

    private void initTypefaces() {
        tfRegular = Typeface.create("sans-serif", Typeface.NORMAL);
        tfMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        try {
            Typeface r = FontManager.map(tfRegular);
            if (r != null) tfRegular = r;
        } catch (Throwable ignored) { }
        try {
            Typeface m = FontManager.map(tfMedium);
            if (m != null) tfMedium = m;
        } catch (Throwable ignored) { }
    }

    private void buildScreen() {
        if (Build.VERSION.SDK_INT >= 21) {
            try {
                getWindow().setStatusBarColor(SAF_BG);
                getWindow().setNavigationBarColor(SAF_BG);
            } catch (Throwable ignored) { }
        }

        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(SAF_BG);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);

        LinearLayout rootColumn = new LinearLayout(this);
        rootColumn.setOrientation(LinearLayout.VERTICAL);
        rootColumn.setPadding(dp(16), statusBarHeight() + dp(10), dp(16), dp(36));
        if (Build.VERSION.SDK_INT >= 16) {
            LayoutTransition lt = new LayoutTransition();
            lt.setDuration(180);
            rootColumn.setLayoutTransition(lt);
        }

        rootColumn.addView(buildTopBar());
        rootColumn.addView(buildHero(), matchWrap(14, 0));
        rootColumn.addView(buildActiveStatusCard(), matchWrap(12, 0));
        rootColumn.addView(buildNightModeCard(), matchWrap(12, 0));
        rootColumn.addView(buildSearchBar(), matchWrap(14, 0));
        rootColumn.addView(buildCategoryBar(), matchWrap(12, 0));

        cardsBox = new LinearLayout(this);
        cardsBox.setOrientation(LinearLayout.VERTICAL);
        rootColumn.addView(cardsBox, matchWrap(12, 0));

        cardRefs.clear();
        for (SafsataThemes.ThemeSpec spec : SafsataThemes.all()) {
            CardRef ref = buildThemeCard(spec);
            cardRefs.add(ref);
            cardsBox.addView(ref.card, matchWrap(12, 0));
        }

        emptyBox = buildEmptyState();
        emptyBox.setVisibility(View.GONE);
        rootColumn.addView(emptyBox, matchWrap(28, 0));

        // Honest technical note at footer
        TextView foot = label(
                ar ? "يتم التطبيق مباشرة أثناء تشغيل Instagram على النوافذ والأشرطة والخلفيات وأيقونات التبويب وعناصر التحكم. لا تتأثر واجهة SAFSATA. بعض عناصر Compose/Canvas والصور والريلز تبقى بألوان إنستغرام الأصلية."
                        : "Themes apply live to Instagram's native windows, bars, neutral surfaces, tab icons, and controls. SAFSATA's own UI is never recolored. Some Compose/Canvas internals and media keep Instagram's native colors.",
                11, SAF_SUB, false);
        foot.setGravity(Gravity.CENTER);
        foot.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        foot.setLineSpacing(dp(2), 1f);
        foot.setPadding(dp(8), dp(22), dp(8), dp(8));
        rootColumn.addView(foot);

        scrollView.addView(rootColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scrollView);
        refreshStatusAndCards();
        applyFilters();
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        boolean rtl = ar;
        FrameLayout back = new FrameLayout(this);
        GradientDrawable bg = rounded(SAF_SURFACE, 999);
        bg.setStroke(dp(1) / 2, SAF_STROKE);
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF), bg, rounded(Color.WHITE, 999)));
        attachPress(back);
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(Icons.backChevron(rtl, SAF_TEXT));
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER);
        back.addView(arrow, alp);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(36), dp(36)));

        View sp = new View(this);
        bar.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView countPill = label(
                (SafsataThemes.all().size() - 1) + (ar ? " سمة لـ Instagram" : " IG Themes"),
                11, SAF_TEXT, true);
        countPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable pbg = rounded(SAF_SURFACE, 999);
        pbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        countPill.setBackground(pbg);
        bar.addView(countPill);
        return bar;
    }

    private View buildHero() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF1A1432, 0xFF0E2954, 0xFF1E1B4B});
        bg.setCornerRadius(dp(24));
        bg.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        card.setBackground(bg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(this, R.string.ifl_look_title));
        row.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(13));

        TextView title = label(ar ? "متجر سمات Instagram" : "Instagram Themes", 21, Color.WHITE, true);
        title.setTypeface(tfMedium, Typeface.BOLD);
        texts.addView(title);

        TextView sub = label(
                ar ? "تتحكم هذه الصفحة بألوان Instagram الأصلي مباشرة — واجهة SAFSATA تبقى ثابتة."
                        : "Recolors Instagram's native UI live — SAFSATA stays unchanged.",
                12, 0xD9E4ECFF, false);
        sub.setLineSpacing(dp(1), 1f);
        texts.addView(sub, matchWrap(3, 0));

        row.addView(texts, tlp);
        card.addView(row);
        return card;
    }

    private View buildActiveStatusCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable bg = rounded(SAF_CARD, 20);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        card.setBackground(bg);

        statusDot = new View(this);
        card.addView(statusDot, new LinearLayout.LayoutParams(dp(12), dp(12)));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.setMarginStart(dp(11));
        mlp.setMarginEnd(dp(10));

        statusTitle = label("", 14, SAF_TEXT, true);
        meta.addView(statusTitle);
        statusMeta = label("", 11, SAF_SUB, false);
        statusMeta.setLineSpacing(dp(1), 1f);
        meta.addView(statusMeta, matchWrap(2, 0));
        card.addView(meta, mlp);

        TextView openBtn = label(ar ? "فتح Instagram" : "Open IG", 12, Color.WHITE, true);
        openBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable obg = rounded(SAF_ACCENT, 12);
        openBtn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), obg, rounded(Color.WHITE, 12)));
        attachPress(openBtn);
        openBtn.setOnClickListener(v -> returnToInstagram());
        card.addView(openBtn);
        return card;
    }

    private View buildNightModeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable bg = rounded(SAF_CARD, 20);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        card.setBackground(bg);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = label(ar ? "وضع Instagram الأساسي" : "Instagram Base Mode", 14, SAF_TEXT, true);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = label(ar ? "Android 12+" : "Android 12+", 10, 0xFF93C5FD, true);
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        badge.setBackground(rounded(0x240A84FF, 999));
        head.addView(badge);
        card.addView(head);

        TextView hint = label(
                ar ? "لأفضل نتيجة مع السمات المخصصة، أبقِ وضع Instagram على «داكن»."
                        : "For best results with custom themes, keep Instagram on Dark mode.",
                11, SAF_SUB, false);
        card.addView(hint, matchWrap(3, 0));

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        seg.setBackground(rounded(SAF_BG, 14));

        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int cur = sp.getInt(THEME, 0);
        String[] labels = {
                ar ? "داكن" : "Dark",
                ar ? "فاتح" : "Light",
                ar ? "النظام" : "System"
        };
        nightSegBtns.clear();
        for (int i = 0; i < 3; i++) {
            final int modeIdx = i;
            TextView btn = label(labels[i], 12, SAF_TEXT, true);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(8), dp(8), dp(8), dp(8));
            applyNightBtnStyle(btn, i == cur);
            btn.setOnClickListener(v -> applyNightMode(modeIdx));
            nightSegBtns.add(btn);
            seg.addView(btn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        card.addView(seg, matchWrap(10, 0));
        return card;
    }

    private void applyNightBtnStyle(TextView btn, boolean selected) {
        btn.setTextColor(selected ? Color.WHITE : SAF_SUB);
        btn.setBackground(selected ? rounded(SAF_SURFACE, 11) : null);
    }

    private void applyNightMode(int which) {
        try {
            UiModeManager ui = (UiModeManager) getSystemService(Context.UI_MODE_SERVICE);
            int mode = which == 0 ? UiModeManager.MODE_NIGHT_YES
                    : which == 1 ? UiModeManager.MODE_NIGHT_NO
                    : UiModeManager.MODE_NIGHT_AUTO;
            if (Build.VERSION.SDK_INT >= 31 && ui != null) {
                ui.setApplicationNightMode(mode);
            }
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(THEME, which).apply();
            for (int i = 0; i < nightSegBtns.size(); i++) {
                applyNightBtnStyle(nightSegBtns.get(i), i == which);
            }
            Trace.event("ACT", "ig night mode set to " + which);
            Toast.makeText(this, Txt.s(R.string.ifl_theme_done), Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t), Toast.LENGTH_SHORT).show();
        }
    }

    private View buildSearchBar() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(13), 0, dp(10), 0);
        box.setMinimumHeight(dp(44));
        GradientDrawable bg = rounded(SAF_CARD, 14);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        box.setBackground(bg);

        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Icons.searchIcon(SAF_SUB));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(18), dp(18));
        ilp.setMarginEnd(dp(9));
        box.addView(ic, ilp);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setHint(ar ? "ابحث عن سمة (AMOLED، Galaxy، Neon...)" : "Search themes (AMOLED, Galaxy, Neon...)");
        searchInput.setHintTextColor(SAF_SUB);
        searchInput.setTextColor(SAF_TEXT);
        searchInput.setTextSize(13.5f);
        searchInput.setTypeface(tfRegular);
        searchInput.setPadding(0, dp(10), 0, dp(10));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s.toString().trim().toLowerCase(Locale.ROOT);
                if (clearBtn != null) clearBtn.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                applyFilters();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        box.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        clearBtn = label("×", 18, SAF_SUB, true);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        clearBtn.setVisibility(View.GONE);
        clearBtn.setOnClickListener(v -> searchInput.setText(""));
        box.addView(clearBtn);
        return box;
    }

    private View buildCategoryBar() {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        categoryChips.clear();

        List<SafsataThemes.ThemeSpec> all = SafsataThemes.all();
        for (int i = 0; i < catKeys.length; i++) {
            final String key = catKeys[i];
            int count = 0;
            for (SafsataThemes.ThemeSpec s : all) {
                if (SafsataThemes.CAT_ALL.equals(key) || s.category.equals(key)) count++;
            }
            TextView chip = label(catLabel(key) + " (" + count + ")", 12, SAF_TEXT, true);
            chip.setPadding(dp(13), dp(8), dp(13), dp(8));
            chip.setTag(key);
            attachPress(chip);
            chip.setOnClickListener(v -> {
                activeCat = key;
                refreshCategoryChips();
                applyFilters();
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) clp.setMarginStart(dp(8));
            row.addView(chip, clp);
            categoryChips.add(chip);
        }
        hsv.addView(row);
        refreshCategoryChips();
        return hsv;
    }

    private void refreshCategoryChips() {
        for (TextView chip : categoryChips) {
            boolean sel = activeCat.equals(chip.getTag());
            chip.setTextColor(sel ? Color.WHITE : SAF_SUB);
            GradientDrawable bg = rounded(sel ? SAF_ACCENT : SAF_CARD, 999);
            bg.setStroke(Math.max(1, dp(1) / 2), sel ? Color.TRANSPARENT : SAF_STROKE);
            chip.setBackground(bg);
        }
    }

    private CardRef buildThemeCard(final SafsataThemes.ThemeSpec spec) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(13), dp(13), dp(13));
        card.setClipToOutline(true);

        // Mini Instagram Preview
        card.addView(buildInstagramMiniPreview(spec), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104)));

        // Title + Badge row
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = label(spec.name(ar), 15, SAF_TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        nameCol.addView(title);

        String subTxt = spec.isDefault
                ? (ar ? "استعادة ألوان إنستغرام الأصلية" : "Restore untouched Instagram colors")
                : (catLabel(spec.category) + (spec.isAmoled ? " · AMOLED" : ""));
        TextView sub = label(subTxt, 11, SAF_SUB, false);
        nameCol.addView(sub, matchWrap(2, 0));
        header.addView(nameCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = label("", 10, SAF_TEXT, true);
        badge.setPadding(dp(9), dp(4), dp(9), dp(4));
        header.addView(badge);
        card.addView(header, matchWrap(10, 0));

        // Swatches + Apply button
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        swatches.setGravity(Gravity.CENTER_VERTICAL);
        int[] cols = spec.swatches();
        for (int i = 0; i < cols.length; i++) {
            View dot = new View(this);
            GradientDrawable dbg = rounded(cols[i], 999);
            dbg.setStroke(Math.max(1, dp(1) / 2), 0x44FFFFFF);
            dot.setBackground(dbg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(17), dp(17));
            if (i > 0) dlp.setMarginStart(dp(5));
            swatches.addView(dot, dlp);
        }
        foot.addView(swatches, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView applyBtn = label("", 12, Color.WHITE, true);
        applyBtn.setGravity(Gravity.CENTER);
        applyBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        attachPress(applyBtn);
        applyBtn.setOnClickListener(v -> applyInstagramTheme(spec));
        foot.addView(applyBtn);

        card.addView(foot, matchWrap(11, 0));
        card.setOnClickListener(v -> applyInstagramTheme(spec));

        CardRef ref = new CardRef();
        ref.spec = spec;
        ref.card = card;
        ref.statusBadge = badge;
        ref.applyBtn = applyBtn;
        return ref;
    }

    /** Realistic mini preview showing how Instagram's top bar, stories, feed card & bottom tabs look. */
    private View buildInstagramMiniPreview(SafsataThemes.ThemeSpec spec) {
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setPadding(dp(9), dp(8), dp(9), dp(8));
        GradientDrawable fbg = rounded(spec.bg, 15);
        fbg.setStroke(Math.max(1, dp(1) / 2), spec.stroke);
        frame.setBackground(fbg);

        // Mini IG Top Bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView igWord = label("Instagram", 10, spec.text, true);
        top.addView(igWord, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View dotA = new View(this);
        dotA.setBackground(rounded(spec.sub, 99));
        top.addView(dotA, new LinearLayout.LayoutParams(dp(7), dp(7)));
        View dotB = new View(this);
        dotB.setBackground(rounded(spec.accent, 99));
        LinearLayout.LayoutParams dbp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dbp.setMarginStart(dp(5));
        top.addView(dotB, dbp);
        frame.addView(top);

        // Mini Story Circles row
        LinearLayout stories = new LinearLayout(this);
        stories.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 4; i++) {
            View ring = new View(this);
            GradientDrawable rbg = rounded(spec.card, 999);
            rbg.setStroke(Math.max(2, dp(1)), i == 0 ? spec.accent : (i == 1 ? spec.accent2 : spec.stroke));
            ring.setBackground(rbg);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(18), dp(18));
            if (i > 0) rlp.setMarginStart(dp(6));
            stories.addView(ring, rlp);
        }
        frame.addView(stories, matchWrap(7, 0));

        // Mini Feed Card
        LinearLayout post = new LinearLayout(this);
        post.setOrientation(LinearLayout.HORIZONTAL);
        post.setGravity(Gravity.CENTER_VERTICAL);
        post.setPadding(dp(8), dp(6), dp(8), dp(6));
        post.setBackground(rounded(spec.card, 9));
        View thumb = new View(this);
        GradientDrawable tbg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{spec.heroStart, spec.heroMid, spec.accent});
        tbg.setCornerRadius(dp(6));
        thumb.setBackground(tbg);
        post.addView(thumb, new LinearLayout.LayoutParams(dp(22), dp(22)));

        LinearLayout lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        llp.setMarginStart(dp(8));
        View l1 = new View(this);
        l1.setBackground(rounded(SafsataThemes.withAlpha(spec.text, 0xCC), 2));
        lines.addView(l1, new LinearLayout.LayoutParams(dp(54), dp(4)));
        View l2 = new View(this);
        l2.setBackground(rounded(SafsataThemes.withAlpha(spec.sub, 0xAA), 2));
        LinearLayout.LayoutParams l2p = new LinearLayout.LayoutParams(dp(36), dp(3));
        l2p.topMargin = dp(4);
        lines.addView(l2, l2p);
        post.addView(lines, llp);

        View followChip = new View(this);
        followChip.setBackground(rounded(spec.accent, 999));
        post.addView(followChip, new LinearLayout.LayoutParams(dp(22), dp(8)));

        frame.addView(post, matchWrap(6, 0));

        // Mini Bottom Tab Bar
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER);
        tabs.setPadding(0, dp(5), 0, 0);
        for (int i = 0; i < 5; i++) {
            View bar = new View(this);
            bar.setBackground(rounded(i == 0 ? spec.accent : SafsataThemes.withAlpha(spec.sub, 0x77), 99));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(i == 0 ? dp(14) : dp(8), dp(3));
            if (i > 0) blp.setMarginStart(dp(10));
            tabs.addView(bar, blp);
        }
        frame.addView(tabs, matchWrap(2, 0));
        return frame;
    }

    private void refreshStatusAndCards() {
        SafsataThemes.ThemeSpec cur = activeIgTheme != null ? activeIgTheme : SafsataThemes.current(this);
        statusDot.setBackground(rounded(cur.isDefault ? 0xFF8E8E93 : cur.accent, 999));
        statusTitle.setText(cur.name(ar));

        int count = InstagramThemeEngine.lastThemedViews();
        String screen = InstagramThemeEngine.lastScreenName();
        if (cur.isDefault) {
            statusMeta.setText(ar
                    ? "يعمل إنستغرام الآن بألوانه الأصلية الكاملة"
                    : "Instagram is using its original untouched colors");
        } else if (count > 0 && screen != null && !screen.isEmpty()) {
            statusMeta.setText(ar
                    ? ("نشط على Instagram · آخر شاشة: " + screen + " (" + count + " عنصر)")
                    : ("Active on Instagram · last: " + screen + " (" + count + " views)"));
        } else {
            statusMeta.setText(ar
                    ? "محفوظة وجاهزة — اضغط «فتح Instagram» لرؤيتها مباشرة"
                    : "Saved & ready — tap Open IG to see it live");
        }

        for (CardRef ref : cardRefs) {
            boolean applied = ref.spec.id.equals(cur.id);
            GradientDrawable cbg = rounded(SAF_CARD, 20);
            cbg.setStroke(applied ? Math.max(2, dp(1)) : Math.max(1, dp(1) / 2),
                    applied ? GREEN : SAF_STROKE);
            ref.card.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x1FFFFFFF), cbg, rounded(Color.WHITE, 20)));

            ref.statusBadge.setText(applied
                    ? (ar ? "مطبّقة ✓" : "Active ✓")
                    : (ar ? "واجهة Instagram" : "Instagram UI"));
            ref.statusBadge.setTextColor(applied ? GREEN : SAF_SUB);
            ref.statusBadge.setBackground(rounded(applied ? 0x2430D158 : SAF_SURFACE, 999));

            ref.applyBtn.setText(applied
                    ? (ar ? "مطبّقة ✓" : "Applied ✓")
                    : (ref.spec.isDefault ? (ar ? "استعادة" : "Restore") : (ar ? "تطبيق السمة" : "Apply Theme")));
            GradientDrawable bbg = applied
                    ? new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{GREEN, GREEN_DARK})
                    : rounded(ref.spec.isDefault ? SAF_SURFACE : ref.spec.accent, 12);
            ref.applyBtn.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x33FFFFFF), bbg, rounded(Color.WHITE, 12)));
            ref.applyBtn.setTextColor(applied ? Color.WHITE : (isBright(ref.spec.accent) && !ref.spec.isDefault ? 0xFF0A0A0C : Color.WHITE));
        }
    }

    private void applyInstagramTheme(SafsataThemes.ThemeSpec spec) {
        activeIgTheme = SafsataThemes.apply(this, spec.id);
        refreshStatusAndCards();
        String msg = spec.isDefault
                ? (ar ? "تمت استعادة ألوان Instagram الأصلية" : "Restored original Instagram colors")
                : (ar ? ("تم تطبيق «" + spec.nameAr + "» على Instagram — ارجع لإنستغرام لرؤيتها")
                : ("Applied " + spec.nameEn + " to Instagram — return to IG to view"));
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void returnToInstagram() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(launch);
                return;
            }
        } catch (Throwable ignored) { }
        finish();
    }

    private void applyFilters() {
        int shown = 0;
        for (CardRef ref : cardRefs) {
            boolean catOk = SafsataThemes.CAT_ALL.equals(activeCat) || ref.spec.category.equals(activeCat);
            boolean textOk = query.isEmpty()
                    || ref.spec.nameAr.toLowerCase(Locale.ROOT).contains(query)
                    || ref.spec.nameEn.toLowerCase(Locale.ROOT).contains(query)
                    || ref.spec.id.toLowerCase(Locale.ROOT).contains(query);
            boolean show = catOk && textOk;
            ref.card.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) shown++;
        }
        emptyBox.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
    }

    private LinearLayout buildEmptyState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(26), dp(20), dp(26));
        GradientDrawable bg = rounded(SAF_CARD, 20);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        box.setBackground(bg);

        TextView t = label(ar ? "لم يتم العثور على سمات مطابقة" : "No matching themes found", 14, SAF_TEXT, true);
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView reset = label(ar ? "عرض الكل" : "Show All", 12, Color.WHITE, true);
        reset.setPadding(dp(16), dp(9), dp(16), dp(9));
        reset.setBackground(rounded(SAF_ACCENT, 12));
        reset.setOnClickListener(v -> {
            activeCat = SafsataThemes.CAT_ALL;
            searchInput.setText("");
            refreshCategoryChips();
            applyFilters();
        });
        box.addView(reset, matchWrap(12, 0));
        return box;
    }

    private String catLabel(String cat) {
        if (SafsataThemes.CAT_DARK.equals(cat)) return ar ? "داكنة" : "Dark";
        if (SafsataThemes.CAT_COLORFUL.equals(cat)) return ar ? "ملوّنة" : "Colorful";
        if (SafsataThemes.CAT_VIBRANT.equals(cat)) return ar ? "جريئة" : "Vibrant";
        if (SafsataThemes.CAT_MINIMAL.equals(cat)) return ar ? "هادئة" : "Minimal";
        return ar ? "الكل" : "All";
    }

    private static boolean isBright(int c) {
        int lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
        return lum >= 185;
    }

    private int statusBarHeight() {
        try {
            int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) return getResources().getDimensionPixelSize(resId);
        } catch (Throwable ignored) { }
        return dp(24);
    }

    private TextView label(String text, float sp, int color, boolean medium) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(medium ? tfMedium : tfRegular);
        return tv;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private LinearLayout.LayoutParams matchWrap(float topDp, float bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private void attachPress(final View v) {
        v.setOnTouchListener((view, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(120)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
            return false;
        });
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
