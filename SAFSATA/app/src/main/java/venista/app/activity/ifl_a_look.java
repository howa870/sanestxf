package venista.app.activity;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.text.InputType;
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
import android.widget.SeekBar;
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
 * SAFSATA's local built-in Themes screen (no store, server, or remote downloads).
 *
 * - Controls Instagram UI themes live via {@link InstagramThemeEngine} (SAFSATA settings UI stays fixed).
 * - Keeps PREFS = "ifl_look" and THEME = "theme" for Instagram's dark/light/system base mode.
 * - Includes built-in Dark, AMOLED, Light, Colorful, Vibrant & Minimal presets plus a live
 *   Custom Colors editor with hex input, RGB sliders, quick swatches, preview, and restore default.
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

    private static final int TARGET_BG = 0;
    private static final int TARGET_CARD = 1;
    private static final int TARGET_ACCENT = 2;
    private static final int TARGET_TEXT = 3;

    private static final int[] QUICK_BG_SWATCHES = {
            0xFF000000, 0xFF0A0F1E, 0xFF121214, 0xFF0F0A1A, 0xFF061614, 0xFF180A10, 0xFFFFFFFF, 0xFFFAF6F0
    };
    private static final int[] QUICK_ACCENT_SWATCHES = {
            0xFF0A84FF, 0xFF38BDF8, 0xFF8B5CF6, 0xFFEC4899, 0xFF10B981, 0xFFF59E0B, 0xFFEF4444, 0xFFE5E5EA
    };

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
    private TextView statusRestoreBtn;
    private final List<CardRef> cardRefs = new ArrayList<>();
    private final List<TextView> categoryChips = new ArrayList<>();
    private final List<TextView> nightSegBtns = new ArrayList<>();
    private final String[] catKeys = {
            SafsataThemes.CAT_ALL,
            SafsataThemes.CAT_DARK,
            SafsataThemes.CAT_LIGHT,
            SafsataThemes.CAT_COLORFUL,
            SafsataThemes.CAT_VIBRANT,
            SafsataThemes.CAT_MINIMAL
    };

    // Custom color editor state
    private int customBg;
    private int customCard;
    private int customAccent;
    private int customText;
    private int editTarget = TARGET_ACCENT;
    private boolean updatingSliders;
    private FrameLayout customPreviewSlot;
    private LinearLayout customEditorBody;
    private TextView customToggleBtn;
    private TextView customHexBadge;
    private View customColorDot;
    private TextView customActivePill;
    private final List<TextView> targetTabs = new ArrayList<>();
    private LinearLayout quickSwatchRow;
    private SeekBar seekR;
    private SeekBar seekG;
    private SeekBar seekB;
    private TextView valR;
    private TextView valG;
    private TextView valB;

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
        SafsataThemes.ThemeSpec savedCustom = SafsataThemes.customSpec(this);
        customBg = savedCustom.bg;
        customCard = savedCustom.card;
        customAccent = savedCustom.accent;
        customText = savedCustom.text;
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
        rootColumn.addView(buildCustomColorsCard(), matchWrap(12, 0));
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

        TextView foot = label(
                ar ? "جميع السمات مدمجة محلياً داخل سافساتا بدون متجر أو خادم خارجي. تُطبَّق مباشرة على نوافذ وأشرطة وخلفيات وأيقونات إنستغرام، وتبقى واجهة سافساتا ثابتة. قد تحتفظ بعض عناصر Compose/Canvas والصور والريلز بألوان إنستغرام الأصلية."
                        : "All themes are built in locally with no store or external server. Themes apply live to Instagram's windows, bars, neutral surfaces, tab icons, and controls while SAFSATA's own UI stays fixed. Some Compose/Canvas internals and media keep native colors.",
                11, SAF_SUB, false);
        foot.setGravity(Gravity.CENTER);
        foot.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        foot.setLineSpacing(dp(2), 1f);
        foot.setPadding(dp(8), dp(22), dp(8), dp(8));
        rootColumn.addView(foot);

        scrollView.addView(rootColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scrollView);
        refreshCustomEditor();
        refreshStatusAndCards();
        applyFilters();
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout back = new FrameLayout(this);
        GradientDrawable bg = rounded(SAF_SURFACE, 999);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF), bg, rounded(Color.WHITE, 999)));
        attachPress(back);
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(Icons.backChevron(ar, SAF_TEXT));
        back.addView(arrow, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(36), dp(36)));

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        int presetCount = SafsataThemes.all().size() - 1;
        TextView countPill = label(
                ar ? (presetCount + " سمة جاهزة + مخصصة") : (presetCount + " Presets + Custom"),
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

        TextView title = label(ar ? "سمات سافساتا" : "SAFSATA Themes", 21, Color.WHITE, true);
        title.setTypeface(tfMedium, Typeface.BOLD);
        texts.addView(title);

        TextView sub = label(
                ar ? "سمات داكنة وفاتحة وAMOLED مع ألوان مخصصة ومعاينة مباشرة — بدون متجر أو خادم."
                        : "Built-in Dark, Light & AMOLED presets plus live custom colors — no store or server.",
                12, 0xD9E4ECFF, false);
        sub.setLineSpacing(dp(1), 1f);
        texts.addView(sub, matchWrap(3, 0));

        row.addView(texts, tlp);
        card.addView(row);
        return card;
    }

    private View buildActiveStatusCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        GradientDrawable bg = rounded(SAF_CARD, 20);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        card.setBackground(bg);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        statusDot = new View(this);
        topRow.addView(statusDot, new LinearLayout.LayoutParams(dp(12), dp(12)));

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
        topRow.addView(meta, mlp);

        TextView openBtn = label(ar ? "فتح التطبيق" : "Open App", 12, Color.WHITE, true);
        openBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable obg = rounded(SAF_ACCENT, 12);
        openBtn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), obg, rounded(Color.WHITE, 12)));
        attachPress(openBtn);
        openBtn.setOnClickListener(v -> returnToInstagram());
        topRow.addView(openBtn);

        card.addView(topRow);

        statusRestoreBtn = label(ar ? "استعادة مظهر إنستغرام الافتراضي" : "Restore Default Instagram Look", 12, SAF_TEXT, true);
        statusRestoreBtn.setGravity(Gravity.CENTER);
        statusRestoreBtn.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable rbg = rounded(SAF_SURFACE, 12);
        rbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        statusRestoreBtn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF), rbg, rounded(Color.WHITE, 12)));
        attachPress(statusRestoreBtn);
        statusRestoreBtn.setOnClickListener(v -> restoreDefaultTheme());
        card.addView(statusRestoreBtn, matchWrap(10, 0));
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

        TextView t = label(ar ? "وضع إنستغرام الأساسي" : "Instagram Base Mode", 14, SAF_TEXT, true);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = label("Android 12+", 10, 0xFF93C5FD, true);
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        badge.setBackground(rounded(0x240A84FF, 999));
        head.addView(badge);
        card.addView(head);

        TextView hint = label(
                ar ? "لأفضل تباين: استخدم «داكن» مع السمات الداكنة/AMOLED، و«فاتح» مع السمات الفاتحة."
                        : "For best contrast: pair Dark with Dark/AMOLED themes, and Light with Light themes.",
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

    private View buildCustomColorsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = rounded(SAF_CARD, 20);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        card.setBackground(bg);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = label(ar ? "تخصيص الألوان" : "Custom Colors", 15, SAF_TEXT, true);
        titleCol.addView(title);
        TextView sub = label(
                ar ? "صمّم سمتك الخاصة مع معاينة فورية قبل التطبيق"
                        : "Design your own palette with live preview before applying",
                11, SAF_SUB, false);
        titleCol.addView(sub, matchWrap(2, 0));
        head.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        customActivePill = label(ar ? "مطبّقة ✓" : "Active ✓", 10, GREEN, true);
        customActivePill.setPadding(dp(9), dp(4), dp(9), dp(4));
        customActivePill.setBackground(rounded(0x2430D158, 999));
        customActivePill.setVisibility(View.GONE);
        head.addView(customActivePill);

        customToggleBtn = label(ar ? "تخصيص ▾" : "Edit ▾", 12, SAF_ACCENT, true);
        customToggleBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        customToggleBtn.setBackground(rounded(0x1F0A84FF, 10));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(dp(8));
        head.addView(customToggleBtn, tlp);
        card.addView(head);

        customPreviewSlot = new FrameLayout(this);
        card.addView(customPreviewSlot, matchWrap(11, 0));

        // Expandable editor controls
        customEditorBody = new LinearLayout(this);
        customEditorBody.setOrientation(LinearLayout.VERTICAL);
        customEditorBody.setVisibility(View.GONE);

        head.setOnClickListener(v -> toggleCustomEditor());
        customToggleBtn.setOnClickListener(v -> toggleCustomEditor());

        // Target selector tabs: BG, Card, Accent, Text
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(dp(3), dp(3), dp(3), dp(3));
        tabRow.setBackground(rounded(SAF_BG, 13));
        String[] tabNames = {
                ar ? "الخلفية" : "BG",
                ar ? "البطاقات" : "Card",
                ar ? "المميّز" : "Accent",
                ar ? "النص" : "Text"
        };
        targetTabs.clear();
        for (int i = 0; i < 4; i++) {
            final int target = i;
            TextView tab = label(tabNames[i], 11.5f, SAF_SUB, true);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(4), dp(8), dp(4), dp(8));
            tab.setOnClickListener(v -> {
                editTarget = target;
                refreshCustomEditor();
            });
            targetTabs.add(tab);
            tabRow.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        customEditorBody.addView(tabRow, matchWrap(12, 0));

        // Current color preview + clickable hex badge
        LinearLayout hexRow = new LinearLayout(this);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);
        customColorDot = new View(this);
        hexRow.addView(customColorDot, new LinearLayout.LayoutParams(dp(24), dp(24)));

        customHexBadge = label("#000000", 13, SAF_TEXT, true);
        customHexBadge.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable hbg = rounded(SAF_SURFACE, 10);
        hbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        customHexBadge.setBackground(hbg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.setMarginStart(dp(10));
        hexRow.addView(customHexBadge, hlp);

        TextView hexHint = label(ar ? "اضغط على الرمز لإدخال HEX" : "Tap code to enter HEX", 11, SAF_SUB, false);
        hexHint.setGravity(Gravity.END);
        hexRow.addView(hexHint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        customHexBadge.setOnClickListener(v -> showHexDialog());
        customEditorBody.addView(hexRow, matchWrap(10, 0));

        // Quick swatches
        HorizontalScrollView swScroll = new HorizontalScrollView(this);
        swScroll.setHorizontalScrollBarEnabled(false);
        quickSwatchRow = new LinearLayout(this);
        quickSwatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swScroll.addView(quickSwatchRow);
        customEditorBody.addView(swScroll, matchWrap(10, 0));

        // RGB Sliders
        valR = label("0", 11, 0xFFFF6B6B, true);
        valG = label("0", 11, 0xFF4ADE80, true);
        valB = label("0", 11, 0xFF60A5FA, true);
        seekR = makeColorSeekBar(0xFFFF453A, valR);
        seekG = makeColorSeekBar(0xFF30D158, valG);
        seekB = makeColorSeekBar(0xFF0A84FF, valB);
        customEditorBody.addView(sliderRow("R", seekR, valR, 0xFFFF6B6B), matchWrap(10, 0));
        customEditorBody.addView(sliderRow("G", seekG, valG, 0xFF4ADE80), matchWrap(6, 0));
        customEditorBody.addView(sliderRow("B", seekB, valB, 0xFF60A5FA), matchWrap(6, 0));

        card.addView(customEditorBody);

        // Action row: Apply custom + Reset default
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        TextView applyCustomBtn = label(ar ? "تطبيق الألوان المخصصة" : "Apply Custom Colors", 12.5f, Color.WHITE, true);
        applyCustomBtn.setGravity(Gravity.CENTER);
        applyCustomBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        applyCustomBtn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), rounded(SAF_ACCENT, 12), rounded(Color.WHITE, 12)));
        attachPress(applyCustomBtn);
        applyCustomBtn.setOnClickListener(v -> {
            activeIgTheme = SafsataThemes.saveCustom(this, customBg, customCard, customAccent, customText);
            refreshCustomEditor();
            refreshStatusAndCards();
            Toast.makeText(this,
                    ar ? "تم تطبيق ألوانك المخصصة — ارجع لإنستغرام لرؤيتها"
                            : "Custom colors applied — return to Instagram to view",
                    Toast.LENGTH_LONG).show();
        });
        actions.addView(applyCustomBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));

        TextView resetBtn = label(ar ? "الافتراضي" : "Reset", 12.5f, SAF_TEXT, true);
        resetBtn.setGravity(Gravity.CENTER);
        resetBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable rbg = rounded(SAF_SURFACE, 12);
        rbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        resetBtn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF), rbg, rounded(Color.WHITE, 12)));
        attachPress(resetBtn);
        resetBtn.setOnClickListener(v -> restoreDefaultTheme());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f);
        rlp.setMarginStart(dp(8));
        actions.addView(resetBtn, rlp);

        card.addView(actions, matchWrap(12, 0));
        return card;
    }

    private void toggleCustomEditor() {
        boolean show = customEditorBody.getVisibility() != View.VISIBLE;
        customEditorBody.setVisibility(show ? View.VISIBLE : View.GONE);
        customToggleBtn.setText(show ? (ar ? "إخفاء ▴" : "Hide ▴") : (ar ? "تخصيص ▾" : "Edit ▾"));
    }

    private LinearLayout sliderRow(String channel, SeekBar bar, TextView valueText, int tint) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView ch = label(channel, 12, tint, true);
        ch.setGravity(Gravity.CENTER);
        row.addView(ch, new LinearLayout.LayoutParams(dp(20), ViewGroup.LayoutParams.WRAP_CONTENT));

        row.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        valueText.setGravity(Gravity.END);
        row.addView(valueText, new LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private SeekBar makeColorSeekBar(int tint, final TextView valView) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(255);
        if (Build.VERSION.SDK_INT >= 21) {
            ColorStateList csl = ColorStateList.valueOf(tint);
            sb.setThumbTintList(csl);
            sb.setProgressTintList(csl);
        }
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                valView.setText(String.valueOf(progress));
                if (!fromUser || updatingSliders) return;
                int c = Color.rgb(seekR.getProgress(), seekG.getProgress(), seekB.getProgress());
                setCurrentTargetColor(c);
                refreshCustomPreviewAndHexOnly();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        return sb;
    }

    private int currentTargetColor() {
        if (editTarget == TARGET_BG) return customBg;
        if (editTarget == TARGET_CARD) return customCard;
        if (editTarget == TARGET_TEXT) return customText;
        return customAccent;
    }

    private void setCurrentTargetColor(int c) {
        c = SafsataThemes.ensureOpaque(c);
        if (editTarget == TARGET_BG) customBg = c;
        else if (editTarget == TARGET_CARD) customCard = c;
        else if (editTarget == TARGET_TEXT) customText = c;
        else customAccent = c;
    }

    private void refreshCustomEditor() {
        for (int i = 0; i < targetTabs.size(); i++) {
            boolean sel = i == editTarget;
            TextView tab = targetTabs.get(i);
            tab.setTextColor(sel ? Color.WHITE : SAF_SUB);
            tab.setBackground(sel ? rounded(SAF_SURFACE, 10) : null);
        }

        int col = currentTargetColor();
        updatingSliders = true;
        if (seekR != null) {
            seekR.setProgress(Color.red(col));
            seekG.setProgress(Color.green(col));
            seekB.setProgress(Color.blue(col));
            valR.setText(String.valueOf(Color.red(col)));
            valG.setText(String.valueOf(Color.green(col)));
            valB.setText(String.valueOf(Color.blue(col)));
        }
        updatingSliders = false;

        // Populate context-appropriate quick swatches
        if (quickSwatchRow != null) {
            quickSwatchRow.removeAllViews();
            int[] palette;
            if (editTarget == TARGET_BG || editTarget == TARGET_CARD) {
                palette = QUICK_BG_SWATCHES;
            } else if (editTarget == TARGET_TEXT) {
                palette = new int[]{0xFFFFFFFF, 0xFFE5E5EA, 0xFF94A3B8, 0xFF111114, 0xFF2A2118, 0xFF0F172A, 0xFF062C22, 0xFFFFF1F2};
            } else {
                palette = QUICK_ACCENT_SWATCHES;
            }
            for (int i = 0; i < palette.length; i++) {
                final int sw = palette[i];
                View dot = new View(this);
                GradientDrawable dbg = rounded(sw, 999);
                boolean selected = (sw & 0x00FFFFFF) == (col & 0x00FFFFFF);
                dbg.setStroke(selected ? dp(2) : Math.max(1, dp(1)),
                        selected ? GREEN : (isBright(sw) ? 0x44000000 : 0x44FFFFFF));
                dot.setBackground(dbg);
                dot.setOnClickListener(v -> {
                    setCurrentTargetColor(sw);
                    refreshCustomEditor();
                });
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(28), dp(28));
                if (i > 0) dlp.setMarginStart(dp(8));
                quickSwatchRow.addView(dot, dlp);
            }
        }
        refreshCustomPreviewAndHexOnly();
    }

    private void refreshCustomPreviewAndHexOnly() {
        int col = currentTargetColor();
        if (customColorDot != null) {
            GradientDrawable dbg = rounded(col, 999);
            dbg.setStroke(Math.max(1, dp(1)), isBright(col) ? 0x44000000 : 0x44FFFFFF);
            customColorDot.setBackground(dbg);
        }
        if (customHexBadge != null) {
            customHexBadge.setText(String.format(Locale.US, "#%06X", col & 0x00FFFFFF));
        }
        if (customPreviewSlot != null) {
            customPreviewSlot.removeAllViews();
            SafsataThemes.ThemeSpec previewSpec = SafsataThemes.makeCustomSpec(customBg, customCard, customAccent, customText);
            customPreviewSlot.addView(buildInstagramMiniPreview(previewSpec),
                    new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(104)));
        }
        if (customActivePill != null) {
            boolean isCustomActive = activeIgTheme != null && activeIgTheme.isCustom;
            customActivePill.setVisibility(isCustomActive ? View.VISIBLE : View.GONE);
        }
    }

    private void showHexDialog() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setHint("#RRGGBB");
        input.setText(String.format(Locale.US, "#%06X", currentTargetColor() & 0x00FFFFFF));
        input.setSelection(input.getText().length());
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(12), dp(20), dp(4));
        wrap.addView(input);

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(ar ? "إدخال رمز اللون HEX" : "Enter HEX Color")
                .setView(wrap)
                .setPositiveButton(ar ? "تطبيق" : "OK", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    if (!raw.startsWith("#")) raw = "#" + raw;
                    try {
                        int parsed = Color.parseColor(raw);
                        setCurrentTargetColor(parsed);
                        refreshCustomEditor();
                    } catch (IllegalArgumentException e) {
                        Toast.makeText(this,
                                ar ? "رمز غير صالح — استخدم صيغة #RRGGBB" : "Invalid HEX — use #RRGGBB",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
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
        searchInput.setHint(ar ? "ابحث عن سمة (AMOLED، فاتح، Galaxy، Neon...)" : "Search themes (AMOLED, Light, Galaxy...)");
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

        card.addView(buildInstagramMiniPreview(spec), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104)));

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
                : (catLabel(spec.category) + (spec.isAmoled ? " · AMOLED" : "") + (spec.isLight ? (ar ? " · فاتحة" : " · Light") : ""));
        TextView sub = label(subTxt, 11, SAF_SUB, false);
        nameCol.addView(sub, matchWrap(2, 0));
        header.addView(nameCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = label("", 10, SAF_TEXT, true);
        badge.setPadding(dp(9), dp(4), dp(9), dp(4));
        header.addView(badge);
        card.addView(header, matchWrap(10, 0));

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
            dbg.setStroke(Math.max(1, dp(1) / 2), isBright(cols[i]) ? 0x44000000 : 0x44FFFFFF);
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

    /** Realistic mini preview showing how the top bar, stories, feed card & bottom tabs look. */
    private View buildInstagramMiniPreview(SafsataThemes.ThemeSpec spec) {
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setPadding(dp(9), dp(8), dp(9), dp(8));
        GradientDrawable fbg = rounded(spec.bg, 15);
        fbg.setStroke(Math.max(1, dp(1) / 2), spec.isLight ? 0x26000000 : spec.stroke);
        frame.setBackground(fbg);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView word = label("SAFSATA", 10, spec.text, true);
        top.addView(word, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View dotA = new View(this);
        dotA.setBackground(rounded(spec.sub, 99));
        top.addView(dotA, new LinearLayout.LayoutParams(dp(7), dp(7)));
        View dotB = new View(this);
        dotB.setBackground(rounded(spec.accent, 99));
        LinearLayout.LayoutParams dbp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dbp.setMarginStart(dp(5));
        top.addView(dotB, dbp);
        frame.addView(top);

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

        LinearLayout post = new LinearLayout(this);
        post.setOrientation(LinearLayout.HORIZONTAL);
        post.setGravity(Gravity.CENTER_VERTICAL);
        post.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable pbg = rounded(spec.card, 9);
        if (spec.isLight) pbg.setStroke(Math.max(1, dp(1) / 2), 0x1A000000);
        post.setBackground(pbg);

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
        if (statusRestoreBtn != null) {
            statusRestoreBtn.setVisibility(cur.isDefault ? View.GONE : View.VISIBLE);
        }
        if (customActivePill != null) {
            customActivePill.setVisibility(cur.isCustom ? View.VISIBLE : View.GONE);
        }

        int count = InstagramThemeEngine.lastThemedViews();
        String screen = InstagramThemeEngine.lastScreenName();
        if (cur.isDefault) {
            statusMeta.setText(ar
                    ? "يعمل إنستغرام الآن بألوانه الأصلية الكاملة"
                    : "Instagram is using its original untouched colors");
        } else if (count > 0 && screen != null && !screen.isEmpty()) {
            statusMeta.setText(ar
                    ? ("نشط الآن · آخر شاشة: " + screen + " (" + count + " عنصر)")
                    : ("Active now · last: " + screen + " (" + count + " views)"));
        } else {
            statusMeta.setText(ar
                    ? "محفوظة وجاهزة — اضغط «فتح التطبيق» لرؤيتها مباشرة"
                    : "Saved & ready — tap Open App to see it live");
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
                    : (ref.spec.isLight ? (ar ? "فاتحة" : "Light") : (ref.spec.isAmoled ? "AMOLED" : (ar ? "جاهزة" : "Built-in"))));
            ref.statusBadge.setTextColor(applied ? GREEN : SAF_SUB);
            ref.statusBadge.setBackground(rounded(applied ? 0x2430D158 : SAF_SURFACE, 999));

            ref.applyBtn.setText(applied
                    ? (ar ? "مطبّقة ✓" : "Applied ✓")
                    : (ref.spec.isDefault ? (ar ? "استعادة" : "Restore") : (ar ? "تطبيق" : "Apply")));
            GradientDrawable bbg = applied
                    ? new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{GREEN, GREEN_DARK})
                    : rounded(ref.spec.isDefault ? SAF_SURFACE : ref.spec.accent, 12);
            ref.applyBtn.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x33FFFFFF), bbg, rounded(Color.WHITE, 12)));
            ref.applyBtn.setTextColor(applied ? Color.WHITE : (isBright(ref.spec.accent) && !ref.spec.isDefault ? 0xFF0A0A0C : Color.WHITE));
        }
    }

    private void restoreDefaultTheme() {
        activeIgTheme = SafsataThemes.resetToDefault(this);
        refreshStatusAndCards();
        Toast.makeText(this,
                ar ? "تمت استعادة ألوان إنستغرام الأصلية" : "Restored original Instagram colors",
                Toast.LENGTH_SHORT).show();
    }

    private void applyInstagramTheme(SafsataThemes.ThemeSpec spec) {
        activeIgTheme = SafsataThemes.apply(this, spec.id);
        refreshStatusAndCards();
        String msg = spec.isDefault
                ? (ar ? "تمت استعادة ألوان إنستغرام الأصلية" : "Restored original Instagram colors")
                : (ar ? ("تم تطبيق «" + spec.nameAr + "» — ارجع لإنستغرام لرؤيتها")
                : ("Applied " + spec.nameEn + " — return to Instagram to view"));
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
        if (SafsataThemes.CAT_LIGHT.equals(cat)) return ar ? "فاتحة" : "Light";
        if (SafsataThemes.CAT_COLORFUL.equals(cat)) return ar ? "ملوّنة" : "Colorful";
        if (SafsataThemes.CAT_VIBRANT.equals(cat)) return ar ? "جريئة" : "Vibrant";
        if (SafsataThemes.CAT_MINIMAL.equals(cat)) return ar ? "هادئة" : "Minimal";
        return ar ? "الكل" : "All";
    }

    private static boolean isBright(int c) {
        return SafsataThemes.luminance(c) >= 185;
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
