package venista.app.activity;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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

import venista.app.font.FontManager;
import venista.app.ui.Icons;
import venista.app.ui.SafsataThemes;

/**
 * Direct-apply local themes screen for Instagram (no previews, no store, no remote server).
 *
 * Tap any theme to apply it immediately across the entire Instagram app (auto-syncing native
 * Light/Dark mode on Android 12+ so native surfaces match with zero conflict).
 */
public class ifl_a_look extends Activity {
    public static final String PREFS = "ifl_look", THEME = "theme";

    // Fixed crisp SAFSATA UI palette
    private static final int SAF_BG = 0xFF000000;
    private static final int SAF_CARD = 0xFF141418;
    private static final int SAF_SURFACE = 0xFF202026;
    private static final int SAF_STROKE = 0x26FFFFFF;
    private static final int SAF_TEXT = 0xFFFFFFFF;
    private static final int SAF_SUB = 0xFF98989F;
    private static final int SAF_ACCENT = 0xFF0A84FF;
    private static final int GREEN = 0xFF30D158;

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

    private static final class TileRef {
        SafsataThemes.ThemeSpec spec;
        LinearLayout row;
        TextView check;
    }

    private static final class ModeCardRef {
        String key;
        LinearLayout card;
        View statusDot;
        TextView title;
    }

    private ScrollView mainScroll;
    private View customCardView;
    private final List<ModeCardRef> modeCards = new ArrayList<>();
    private LinearLayout listBox;
    private LinearLayout emptyBox;
    private EditText searchInput;
    private TextView clearBtn;
    private TextView restorePill;
    private final List<TileRef> tileRefs = new ArrayList<>();
    private final List<TextView> categoryChips = new ArrayList<>();
    private final String[] catKeys = {
            SafsataThemes.CAT_ALL,
            SafsataThemes.CAT_LIGHT,
            SafsataThemes.CAT_DARK,
            SafsataThemes.CAT_AMOLED,
            SafsataThemes.CAT_COLORFUL,
            SafsataThemes.CAT_VIBRANT,
            SafsataThemes.CAT_MINIMAL
    };

    // Compact inline custom color editor state (no preview box)
    private int customBg;
    private int customCard;
    private int customAccent;
    private int customText;
    private int editTarget = TARGET_ACCENT;
    private boolean updatingSliders;
    private LinearLayout customEditorBody;
    private TextView customToggleBtn;
    private TextView customHexBadge;
    private View customColorDot;
    private final List<TextView> targetTabs = new ArrayList<>();
    private LinearLayout quickSwatchRow;
    private SeekBar seekR, seekG, seekB;
    private TextView valR, valG, valB;
    private LinearLayout savedPalettesBox;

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
        refreshSelection();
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

        mainScroll = new ScrollView(this);
        mainScroll.setBackgroundColor(SAF_BG);
        mainScroll.setFillViewport(true);
        mainScroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), statusBarHeight() + dp(10), dp(14), dp(30));
        if (Build.VERSION.SDK_INT >= 16) {
            LayoutTransition lt = new LayoutTransition();
            lt.setDuration(140);
            root.setLayoutTransition(lt);
        }

        root.addView(buildTopBar());
        root.addView(buildQuickModesGrid(), matchWrap(12, 0));
        root.addView(buildSearchBar(), matchWrap(12, 0));
        root.addView(buildCategoryBar(), matchWrap(10, 0));
        customCardView = buildCustomColorsCard();
        root.addView(customCardView, matchWrap(12, 0));

        TextView sectionLabel = label(
                ar ? "أو اختر لوحة جاهزة للتطبيق الفوري على التطبيق كله"
                        : "Or pick a preset to apply immediately across Instagram",
                11.5f, SAF_SUB, false);
        sectionLabel.setPadding(dp(4), dp(14), dp(4), dp(2));
        root.addView(sectionLabel);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox, matchWrap(6, 0));

        tileRefs.clear();
        for (SafsataThemes.ThemeSpec spec : SafsataThemes.all()) {
            TileRef ref = buildThemeRow(spec);
            tileRefs.add(ref);
            listBox.addView(ref.row, matchWrap(8, 0));
        }

        emptyBox = buildEmptyState();
        emptyBox.setVisibility(View.GONE);
        root.addView(emptyBox, matchWrap(24, 0));

        mainScroll.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(mainScroll);
        refreshCustomEditor();
        refreshSavedPalettes();
        refreshSelection();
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

        TextView title = label(ar ? "السمات" : "Themes", 18, SAF_TEXT, true);
        title.setTypeface(tfMedium, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(12));
        bar.addView(title, tlp);

        restorePill = label(ar ? "الافتراضي" : "Default", 11.5f, SAF_TEXT, true);
        restorePill.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable pbg = rounded(SAF_SURFACE, 999);
        pbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        restorePill.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF), pbg, rounded(Color.WHITE, 999)));
        restorePill.setOnClickListener(v -> applyThemeNow(SafsataThemes.byId(SafsataThemes.DEFAULT_ID)));
        bar.addView(restorePill);
        return bar;
    }

    private View buildQuickModesGrid() {
        modeCards.clear();
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(makeModeCard(
                SafsataThemes.MODE_LIGHT_ID,
                ar ? "فاتح" : "Light",
                ar ? "أبيض نقي ونص واضح" : "Clean white surface",
                0xFFFFFFFF,
                () -> applyThemeNow(SafsataThemes.byId(SafsataThemes.MODE_LIGHT_ID))
        ), weightedHalf(true));
        row1.addView(makeModeCard(
                SafsataThemes.MODE_DARK_ID,
                ar ? "داكن" : "Dark",
                ar ? "رمادي داكن مريح" : "Comfortable charcoal",
                0xFF1E1E24,
                () -> applyThemeNow(SafsataThemes.byId(SafsataThemes.MODE_DARK_ID))
        ), weightedHalf(false));
        grid.addView(row1, matchWrap(0, 0));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(makeModeCard(
                SafsataThemes.MODE_AMOLED_ID,
                ar ? "AMOLED أسود حقيقي" : "AMOLED True Black",
                ar ? "أسود مطلق #000000" : "Pure black #000000",
                0xFF000000,
                () -> applyThemeNow(SafsataThemes.byId(SafsataThemes.MODE_AMOLED_ID))
        ), weightedHalf(true));
        row2.addView(makeModeCard(
                SafsataThemes.CUSTOM_ID,
                ar ? "ألوان مخصصة" : "Custom Colors",
                ar ? "خلفيتك ولونك المميّز" : "Pick your own palette",
                SAF_ACCENT,
                this::openCustomEditorAndScroll
        ), weightedHalf(false));
        grid.addView(row2, matchWrap(8, 0));

        return grid;
    }

    private LinearLayout.LayoutParams weightedHalf(boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (first) lp.setMarginEnd(dp(4));
        else lp.setMarginStart(dp(4));
        return lp;
    }

    private View makeModeCard(String key, String titleText, String subText,
                              int swatchColor, Runnable onTap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        View swatch = new View(this);
        GradientDrawable sbg = rounded(swatchColor, 999);
        sbg.setStroke(Math.max(1, dp(1)), isBright(swatchColor) ? 0x44000000 : 0x55FFFFFF);
        swatch.setBackground(sbg);
        top.addView(swatch, new LinearLayout.LayoutParams(dp(16), dp(16)));

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        View statusDot = new View(this);
        statusDot.setBackground(rounded(GREEN, 999));
        statusDot.setVisibility(View.INVISIBLE);
        top.addView(statusDot, new LinearLayout.LayoutParams(dp(8), dp(8)));

        card.addView(top);

        TextView title = label(titleText, 13.5f, SAF_TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = matchWrap(8, 0);
        card.addView(title, tlp);

        TextView sub = label(subText, 10.5f, SAF_SUB, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(sub, matchWrap(2, 0));

        attachPress(card);
        card.setOnClickListener(v -> onTap.run());

        ModeCardRef ref = new ModeCardRef();
        ref.key = key;
        ref.card = card;
        ref.statusDot = statusDot;
        ref.title = title;
        modeCards.add(ref);
        return card;
    }

    private void openCustomEditorAndScroll() {
        if (customEditorBody != null && customEditorBody.getVisibility() != View.VISIBLE) {
            toggleCustomEditor();
        }
        if (mainScroll != null && customCardView != null) {
            mainScroll.post(() -> {
                try {
                    mainScroll.smoothScrollTo(0, Math.max(0, customCardView.getTop() - dp(10)));
                } catch (Throwable ignored) { }
            });
        }
    }

    private View buildSearchBar() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(12), 0, dp(10), 0);
        box.setMinimumHeight(dp(42));
        GradientDrawable bg = rounded(SAF_CARD, 13);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        box.setBackground(bg);

        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Icons.searchIcon(SAF_SUB));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(17), dp(17));
        ilp.setMarginEnd(dp(8));
        box.addView(ic, ilp);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setHint(ar ? "ابحث عن سمة..." : "Search themes...");
        searchInput.setHintTextColor(SAF_SUB);
        searchInput.setTextColor(SAF_TEXT);
        searchInput.setTextSize(13.5f);
        searchInput.setTypeface(tfRegular);
        searchInput.setPadding(0, dp(9), 0, dp(9));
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

        for (int i = 0; i < catKeys.length; i++) {
            final String key = catKeys[i];
            TextView chip = label(catLabel(key), 12, SAF_TEXT, true);
            chip.setPadding(dp(13), dp(7), dp(13), dp(7));
            chip.setTag(key);
            attachPress(chip);
            chip.setOnClickListener(v -> {
                activeCat = key;
                refreshCategoryChips();
                applyFilters();
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) clp.setMarginStart(dp(7));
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

    private View buildCustomColorsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        GradientDrawable bg = rounded(SAF_CARD, 16);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        card.setBackground(bg);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = label(ar ? "ألوان مخصصة" : "Custom Colors", 14.5f, SAF_TEXT, true);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        customToggleBtn = label(ar ? "تعديل ▾" : "Edit ▾", 12, SAF_ACCENT, true);
        customToggleBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        customToggleBtn.setBackground(rounded(0x1F0A84FF, 10));
        head.addView(customToggleBtn);
        card.addView(head);

        customEditorBody = new LinearLayout(this);
        customEditorBody.setOrientation(LinearLayout.VERTICAL);
        customEditorBody.setVisibility(View.GONE);

        head.setOnClickListener(v -> toggleCustomEditor());
        customToggleBtn.setOnClickListener(v -> toggleCustomEditor());

        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(dp(3), dp(3), dp(3), dp(3));
        tabRow.setBackground(rounded(SAF_BG, 11));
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
            tab.setPadding(dp(4), dp(7), dp(4), dp(7));
            tab.setOnClickListener(v -> {
                editTarget = target;
                refreshCustomEditor();
            });
            targetTabs.add(tab);
            tabRow.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        customEditorBody.addView(tabRow, matchWrap(10, 0));

        LinearLayout hexRow = new LinearLayout(this);
        hexRow.setOrientation(LinearLayout.HORIZONTAL);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);
        customColorDot = new View(this);
        hexRow.addView(customColorDot, new LinearLayout.LayoutParams(dp(22), dp(22)));

        customHexBadge = label("#000000", 12.5f, SAF_TEXT, true);
        customHexBadge.setPadding(dp(11), dp(5), dp(11), dp(5));
        GradientDrawable hbg = rounded(SAF_SURFACE, 9);
        hbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        customHexBadge.setBackground(hbg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.setMarginStart(dp(9));
        hexRow.addView(customHexBadge, hlp);
        customHexBadge.setOnClickListener(v -> showHexDialog());

        TextView hexHint = label(ar ? "اضغط لإدخال HEX" : "Tap for HEX", 11, SAF_SUB, false);
        hexHint.setGravity(Gravity.END);
        hexRow.addView(hexHint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        customEditorBody.addView(hexRow, matchWrap(9, 0));

        HorizontalScrollView swScroll = new HorizontalScrollView(this);
        swScroll.setHorizontalScrollBarEnabled(false);
        quickSwatchRow = new LinearLayout(this);
        quickSwatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swScroll.addView(quickSwatchRow);
        customEditorBody.addView(swScroll, matchWrap(9, 0));

        valR = label("0", 11, 0xFFFF6B6B, true);
        valG = label("0", 11, 0xFF4ADE80, true);
        valB = label("0", 11, 0xFF60A5FA, true);
        seekR = makeColorSeekBar(0xFFFF453A, valR);
        seekG = makeColorSeekBar(0xFF30D158, valG);
        seekB = makeColorSeekBar(0xFF0A84FF, valB);
        customEditorBody.addView(sliderRow("R", seekR, valR, 0xFFFF6B6B), matchWrap(9, 0));
        customEditorBody.addView(sliderRow("G", seekG, valG, 0xFF4ADE80), matchWrap(5, 0));
        customEditorBody.addView(sliderRow("B", seekB, valB, 0xFF60A5FA), matchWrap(5, 0));

        TextView applyCustomBtn = label(ar ? "تطبيق فوري على التطبيق" : "Apply Immediately", 13, Color.WHITE, true);
        applyCustomBtn.setGravity(Gravity.CENTER);
        applyCustomBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        applyCustomBtn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), rounded(SAF_ACCENT, 11), rounded(Color.WHITE, 11)));
        attachPress(applyCustomBtn);
        applyCustomBtn.setOnClickListener(v -> {
            activeIgTheme = SafsataThemes.saveCustom(this, customBg, customCard, customAccent, customText);
            refreshSelection();
            Toast.makeText(this,
                    ar ? "تم تطبيق ألوانك المخصصة فوراً" : "Custom colors applied immediately",
                    Toast.LENGTH_SHORT).show();
            returnToInstagram();
        });
        customEditorBody.addView(applyCustomBtn, matchWrap(11, 0));

        TextView savePaletteBtn = label(
                ar ? "حفظ اللوحة الحالية في المفضلة" : "Save current palette",
                12.5f, SAF_TEXT, true);
        savePaletteBtn.setGravity(Gravity.CENTER);
        savePaletteBtn.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable spbg = rounded(SAF_SURFACE, 11);
        spbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        savePaletteBtn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x28FFFFFF), spbg, rounded(Color.WHITE, 11)));
        attachPress(savePaletteBtn);
        savePaletteBtn.setOnClickListener(v -> showSavePaletteDialog());
        customEditorBody.addView(savePaletteBtn, matchWrap(8, 0));

        savedPalettesBox = new LinearLayout(this);
        savedPalettesBox.setOrientation(LinearLayout.VERTICAL);
        customEditorBody.addView(savedPalettesBox, matchWrap(8, 0));

        card.addView(customEditorBody);
        return card;
    }

    private TileRef buildThemeRow(final SafsataThemes.ThemeSpec spec) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(11), dp(13), dp(11));

        // Compact color dots showing background, card, and accent
        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        int[] cols = {spec.bg, spec.card, spec.accent};
        for (int i = 0; i < cols.length; i++) {
            View dot = new View(this);
            GradientDrawable dbg = rounded(cols[i], 999);
            dbg.setStroke(Math.max(1, dp(1)), isBright(cols[i]) ? 0x44000000 : 0x44FFFFFF);
            dot.setBackground(dbg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(20), dp(20));
            if (i > 0) dlp.setMarginStart(dp(-5));
            dots.addView(dot, dlp);
        }
        row.addView(dots);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(12));
        tlp.setMarginEnd(dp(8));

        TextView name = label(spec.name(ar), 14.5f, SAF_TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name);

        String tag = spec.isDefault
                ? (ar ? "ألوان إنستغرام الأصلية" : "Original Instagram colors")
                : (spec.isAmoled ? "AMOLED" : (spec.isLight ? (ar ? "فاتح" : "Light") : (ar ? "داكن" : "Dark")));
        texts.addView(label(tag, 11, SAF_SUB, false));
        row.addView(texts, tlp);

        TextView check = label("", 12, GREEN, true);
        check.setPadding(dp(10), dp(4), dp(10), dp(4));
        row.addView(check);

        attachPress(row);
        row.setOnClickListener(v -> applyThemeNow(spec));

        TileRef ref = new TileRef();
        ref.spec = spec;
        ref.row = row;
        ref.check = check;
        return ref;
    }

    private void applyThemeNow(SafsataThemes.ThemeSpec spec) {
        activeIgTheme = SafsataThemes.apply(this, spec.id);
        refreshSelection();
        String msg = spec.isDefault
                ? (ar ? "تمت استعادة مظهر إنستغرام الافتراضي" : "Restored original Instagram look")
                : (ar ? ("تم تطبيق «" + spec.nameAr + "» فوراً") : ("Applied " + spec.nameEn + " immediately"));
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        returnToInstagram();
    }

    private void refreshSelection() {
        SafsataThemes.ThemeSpec cur = activeIgTheme != null ? activeIgTheme : SafsataThemes.current(this);
        if (restorePill != null) {
            restorePill.setVisibility(cur.isDefault ? View.GONE : View.VISIBLE);
        }
        String activeModeKey;
        if (SafsataThemes.CUSTOM_ID.equals(cur.id)) {
            activeModeKey = SafsataThemes.CUSTOM_ID;
        } else if (cur.isDefault) {
            activeModeKey = "";
        } else if (cur.isAmoled) {
            activeModeKey = SafsataThemes.MODE_AMOLED_ID;
        } else if (cur.isLight) {
            activeModeKey = SafsataThemes.MODE_LIGHT_ID;
        } else {
            activeModeKey = SafsataThemes.MODE_DARK_ID;
        }
        for (ModeCardRef m : modeCards) {
            boolean active = m.key.equals(activeModeKey);
            GradientDrawable bg = rounded(active ? SAF_SURFACE : SAF_CARD, 14);
            bg.setStroke(active ? Math.max(2, dp(1.5f)) : Math.max(1, dp(1) / 2),
                    active ? GREEN : SAF_STROKE);
            m.card.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x22FFFFFF), bg, rounded(Color.WHITE, 14)));
            m.statusDot.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
            m.title.setTextColor(active ? Color.WHITE : SAF_TEXT);
        }
        for (TileRef ref : tileRefs) {
            boolean active = ref.spec.id.equals(cur.id);
            GradientDrawable bg = rounded(SAF_CARD, 15);
            bg.setStroke(active ? Math.max(2, dp(1)) : Math.max(1, dp(1) / 2),
                    active ? GREEN : SAF_STROKE);
            ref.row.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x22FFFFFF), bg, rounded(Color.WHITE, 15)));
            if (active) {
                ref.check.setText(ar ? "مطبّقة ✓" : "Active ✓");
                ref.check.setTextColor(GREEN);
                ref.check.setBackground(rounded(0x2430D158, 999));
            } else {
                ref.check.setText(ar ? "تطبيق" : "Apply");
                ref.check.setTextColor(SAF_SUB);
                ref.check.setBackground(rounded(SAF_SURFACE, 999));
            }
        }
    }

    private void toggleCustomEditor() {
        boolean show = customEditorBody.getVisibility() != View.VISIBLE;
        customEditorBody.setVisibility(show ? View.VISIBLE : View.GONE);
        customToggleBtn.setText(show ? (ar ? "إخفاء ▴" : "Hide ▴") : (ar ? "تعديل ▾" : "Edit ▾"));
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
                setCurrentTargetColor(Color.rgb(seekR.getProgress(), seekG.getProgress(), seekB.getProgress()));
                refreshHexOnly();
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
            tab.setBackground(sel ? rounded(SAF_SURFACE, 9) : null);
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

        if (quickSwatchRow != null) {
            quickSwatchRow.removeAllViews();
            int[] palette = (editTarget == TARGET_BG || editTarget == TARGET_CARD)
                    ? QUICK_BG_SWATCHES
                    : (editTarget == TARGET_TEXT
                    ? new int[]{0xFFFFFFFF, 0xFFE5E5EA, 0xFF94A3B8, 0xFF111114, 0xFF2A2118, 0xFF0F172A, 0xFF062C22, 0xFFFFF1F2}
                    : QUICK_ACCENT_SWATCHES);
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
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(26), dp(26));
                if (i > 0) dlp.setMarginStart(dp(8));
                quickSwatchRow.addView(dot, dlp);
            }
        }
        refreshHexOnly();
    }

    private void refreshHexOnly() {
        int col = currentTargetColor();
        if (customColorDot != null) {
            GradientDrawable dbg = rounded(col, 999);
            dbg.setStroke(Math.max(1, dp(1)), isBright(col) ? 0x44000000 : 0x44FFFFFF);
            customColorDot.setBackground(dbg);
        }
        if (customHexBadge != null) {
            customHexBadge.setText(String.format(Locale.US, "#%06X", col & 0x00FFFFFF));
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
                .setTitle(ar ? "رمز اللون HEX" : "HEX Color")
                .setView(wrap)
                .setPositiveButton(ar ? "تطبيق" : "OK", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    if (!raw.startsWith("#")) raw = "#" + raw;
                    try {
                        setCurrentTargetColor(Color.parseColor(raw));
                        refreshCustomEditor();
                    } catch (IllegalArgumentException e) {
                        Toast.makeText(this,
                                ar ? "رمز غير صالح (#RRGGBB)" : "Invalid HEX (#RRGGBB)",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void showSavePaletteDialog() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(ar ? "مثال: ليلي أزرق" : "e.g. Night Blue");
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(12), dp(20), dp(4));
        wrap.addView(input);

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(ar ? "حفظ لوحة الألوان" : "Save Color Palette")
                .setMessage(ar ? "يمكنك حفظ حتى 5 لوحات مفضلة على الجهاز." : "Save up to 5 favorite palettes locally.")
                .setView(wrap)
                .setPositiveButton(ar ? "حفظ" : "Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) name = ar ? "لوحة مخصصة" : "Custom Palette";
                    SafsataThemes.savePalette(this, name, customBg, customCard, customAccent, customText);
                    refreshSavedPalettes();
                    Toast.makeText(this, ar ? "تم حفظ اللوحة في المفضلة" : "Palette saved", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void refreshSavedPalettes() {
        if (savedPalettesBox == null) return;
        savedPalettesBox.removeAllViews();
        List<SafsataThemes.SavedPalette> list = SafsataThemes.savedPalettes(this);
        if (list.isEmpty()) return;

        TextView head = label(
                ar ? ("اللوحات المحفوظة (" + list.size() + "/" + SafsataThemes.MAX_SAVED_PALETTES + ")")
                        : ("Saved Palettes (" + list.size() + "/" + SafsataThemes.MAX_SAVED_PALETTES + ")"),
                11.5f, SAF_SUB, true);
        head.setPadding(dp(2), dp(4), dp(2), dp(4));
        savedPalettesBox.addView(head);

        for (final SafsataThemes.SavedPalette p : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(8), dp(8));
            GradientDrawable rbg = rounded(SAF_BG, 11);
            rbg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
            row.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x22FFFFFF), rbg, rounded(Color.WHITE, 11)));

            LinearLayout dots = new LinearLayout(this);
            dots.setOrientation(LinearLayout.HORIZONTAL);
            int[] cols = {p.bg, p.card, p.accent, p.text};
            for (int i = 0; i < cols.length; i++) {
                View dot = new View(this);
                GradientDrawable dbg = rounded(cols[i], 999);
                dbg.setStroke(Math.max(1, dp(1)), isBright(cols[i]) ? 0x44000000 : 0x44FFFFFF);
                dot.setBackground(dbg);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(16), dp(16));
                if (i > 0) dlp.setMarginStart(dp(-4));
                dots.addView(dot, dlp);
            }
            row.addView(dots);

            TextView name = label(p.name, 13, SAF_TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nlp.setMarginStart(dp(10));
            nlp.setMarginEnd(dp(6));
            row.addView(name, nlp);

            TextView del = label("×", 17, SAF_SUB, true);
            del.setGravity(Gravity.CENTER);
            del.setPadding(dp(9), dp(2), dp(9), dp(2));
            del.setOnClickListener(v -> {
                SafsataThemes.deletePalette(this, p.id);
                refreshSavedPalettes();
            });
            row.addView(del);

            row.setOnClickListener(v -> {
                customBg = p.bg;
                customCard = p.card;
                customAccent = p.accent;
                customText = p.text;
                refreshCustomEditor();
                activeIgTheme = SafsataThemes.saveCustom(this, customBg, customCard, customAccent, customText);
                refreshSelection();
                Toast.makeText(this,
                        ar ? ("تم تطبيق «" + p.name + "» فوراً") : ("Applied " + p.name),
                        Toast.LENGTH_SHORT).show();
                returnToInstagram();
            });

            savedPalettesBox.addView(row, matchWrap(5, 0));
        }
    }

    private void returnToInstagram() {
        // SafsataThemes.apply() / saveCustom() already trigger InstagramThemeEngine & InstagramChromeLayout refresh.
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
        for (TileRef ref : tileRefs) {
            boolean catOk = SafsataThemes.CAT_ALL.equals(activeCat)
                    || (SafsataThemes.CAT_AMOLED.equals(activeCat) ? ref.spec.isAmoled : ref.spec.category.equals(activeCat));
            boolean textOk = query.isEmpty()
                    || ref.spec.nameAr.toLowerCase(Locale.ROOT).contains(query)
                    || ref.spec.nameEn.toLowerCase(Locale.ROOT).contains(query)
                    || ref.spec.id.toLowerCase(Locale.ROOT).contains(query);
            boolean show = catOk && textOk;
            ref.row.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) shown++;
        }
        emptyBox.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
    }

    private LinearLayout buildEmptyState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(22), dp(20), dp(22));
        GradientDrawable bg = rounded(SAF_CARD, 16);
        bg.setStroke(Math.max(1, dp(1) / 2), SAF_STROKE);
        box.setBackground(bg);
        TextView t = label(ar ? "لا توجد سمات مطابقة" : "No matching themes", 13.5f, SAF_TEXT, true);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        return box;
    }

    private String catLabel(String cat) {
        if (SafsataThemes.CAT_LIGHT.equals(cat)) return ar ? "فاتح" : "Light";
        if (SafsataThemes.CAT_DARK.equals(cat)) return ar ? "داكن" : "Dark";
        if (SafsataThemes.CAT_AMOLED.equals(cat)) return "AMOLED";
        if (SafsataThemes.CAT_COLORFUL.equals(cat)) return ar ? "ملوّن" : "Colorful";
        if (SafsataThemes.CAT_VIBRANT.equals(cat)) return ar ? "جريء" : "Vibrant";
        if (SafsataThemes.CAT_MINIMAL.equals(cat)) return ar ? "هادئ" : "Minimal";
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
                view.animate().scaleX(0.98f).scaleY(0.98f).setDuration(80)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(110)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
            return false;
        });
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
