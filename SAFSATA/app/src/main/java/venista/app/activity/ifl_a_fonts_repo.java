package venista.app.activity;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import venista.app.R;
import venista.app.font.FontManager;
import venista.app.trace.Trace;
import venista.app.ui.GradientHeaderDrawable;
import venista.app.ui.Icons;
import venista.app.ui.Txt;

/**
 * Luxury iOS-inspired Fonts & Emoji Store for SAFSATA.
 * Keeps the existing repository manifest URL, background downloader, progress updates,
 * cache file naming, and FontManager installation flow 100% intact.
 */
public class ifl_a_fonts_repo extends Activity {
    // raw manifest in the repository; each item: {name, kind:"font"|"emoji", size, url, preview, by}
    private static String MANIFEST() { return venista.app.sec.Vt.g(5); }

    // SAFSATA dark palette (OLED black + dark slate cards + iOS blue & violet accents)
    private static final int BG = 0xFF000000;
    private static final int CARD = 0xFF15151A;
    private static final int CARD_STROKE = 0x22FFFFFF;
    private static final int SURFACE = 0xFF1C1C22;
    private static final int PREVIEW_BG = 0xFF0C0C10;
    private static final int LABEL = 0xFF98989F;
    private static final int SUB_LIGHT = 0xFFD4D4DC;
    private static final int BLUE = 0xFF0A84FF;
    private static final int VIOLET = 0xFF6E5CE6;
    private static final int GREEN = 0xFF30D158;
    private static final int GREEN_DARK = 0xFF16A34A;
    private static final int AMBER_TEXT = 0xFFFCD34D;
    private static final int VIOLET_TEXT = 0xFFC4B5FD;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService NET = Executors.newFixedThreadPool(3);

    private static final class Item {
        View card;
        String name;
        String by;
        boolean emoji;
    }

    private LinearLayout cardsBox;
    private LinearLayout stateBox;
    private LinearLayout emptySearchBox;
    private TextView countBadge;
    private EditText searchInput;
    private TextView clearSearchBtn;
    private final List<Item> items = new ArrayList<>();
    private final TextView[] chips = new TextView[3];
    private String query = "";
    private int filterKind = 0; // 0 = all, 1 = fonts, 2 = emoji
    private boolean ar;
    private Typeface tfRegular;
    private Typeface tfMedium;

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
        if (Build.VERSION.SDK_INT >= 21) {
            try {
                getWindow().setStatusBarColor(0xFF000000);
                getWindow().setNavigationBarColor(0xFF000000);
            } catch (Throwable ignored) { }
        }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), statusBarHeight() + dp(10), dp(16), dp(32));
        sv.addView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);

        column.addView(buildTopBar());
        column.addView(buildHeroCard());
        column.addView(buildSearchBar());
        column.addView(buildCategoryBar());

        stateBox = new LinearLayout(this);
        stateBox.setOrientation(LinearLayout.VERTICAL);
        column.addView(stateBox, matchWrap(0, 14));

        emptySearchBox = buildEmptySearchState();
        emptySearchBox.setVisibility(View.GONE);
        column.addView(emptySearchBox, matchWrap(0, 16));

        cardsBox = new LinearLayout(this);
        cardsBox.setOrientation(LinearLayout.VERTICAL);
        LayoutTransition lt = new LayoutTransition();
        lt.setDuration(220);
        try {
            lt.setAnimator(LayoutTransition.APPEARING, lt.getAnimator(LayoutTransition.APPEARING));
            lt.enableTransitionType(LayoutTransition.CHANGING);
        } catch (Throwable ignored) { }
        cardsBox.setLayoutTransition(lt);
        column.addView(cardsBox, matchWrap(0, 4));

        updateChips();
        showLoadingState();
        load();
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

    // ---- top bar & hero --------------------------------------------------------------------------

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = dp(12);
        bar.setLayoutParams(blp);

        FrameLayout backBtn = new FrameLayout(this);
        GradientDrawable backBg = new GradientDrawable();
        backBg.setShape(GradientDrawable.OVAL);
        backBg.setColor(SURFACE);
        backBg.setStroke(hairline(), CARD_STROKE);
        backBtn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), backBg, ovalMask()));
        backBtn.setClickable(true);
        backBtn.setFocusable(true);
        attachPressScale(backBtn);
        backBtn.setOnClickListener(v -> finish());

        ImageView backIcon = new ImageView(this);
        backIcon.setImageDrawable(Icons.backChevron(ar, Color.WHITE));
        FrameLayout.LayoutParams bilp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER);
        backBtn.addView(backIcon, bilp);
        bar.addView(backBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        countBadge = label(ar ? "متجر SAFSATA" : "SAFSATA Store", 12, SUB_LIGHT, true);
        countBadge.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(SURFACE);
        cbg.setCornerRadius(dp(999));
        cbg.setStroke(hairline(), CARD_STROKE);
        countBadge.setBackground(cbg);
        bar.addView(countBadge);

        return bar;
    }

    private View buildHeroCard() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(18), dp(18), dp(18));
        hero.setBackground(new GradientHeaderDrawable(dp(24)));
        hero.setClipToOutline(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        ImageView emblem = new ImageView(this);
        emblem.setImageDrawable(storeBadgeIcon());
        top.addView(emblem, new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(14));
        titleCol.setLayoutParams(tlp);

        String storeTitle = Txt.s(R.string.ifl_fonts_repo_title);
        if (storeTitle == null || storeTitle.trim().isEmpty()) {
            storeTitle = ar ? "متجر الخطوط والإيموجي" : "Fonts & Emoji Store";
        }
        TextView title = label(storeTitle, 20.5f, Color.WHITE, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(title);

        TextView brand = label(ar ? "SAFSATA • خطوط عربية وإيموجي منتقاة" : "SAFSATA • Curated fonts & emoji", 11.5f, 0xD8FFFFFF, false);
        LinearLayout.LayoutParams blp = matchWrap(3, 0);
        titleCol.addView(brand, blp);

        top.addView(titleCol);
        hero.addView(top);

        String descText = Txt.s(R.string.ifl_fonts_repo_desc);
        if (descText == null || descText.trim().isEmpty()) {
            descText = ar
                    ? "تصفح الخطوط والإيموجي بمعاينة أنيقة، ثم اضغط تحميل للتثبيت والتطبيق مباشرة."
                    : "Browse fonts and emoji sets with clean previews, then download to install and apply.";
        }
        TextView desc = label(descText, 12.5f, 0xE6FFFFFF, false);
        desc.setLineSpacing(0, 1.25f);
        hero.addView(desc, matchWrap(12, 0));

        LinearLayout.LayoutParams hlp = matchWrap(0, 0);
        hlp.bottomMargin = dp(14);
        hero.setLayoutParams(hlp);
        return hero;
    }

    // ---- search & category bar -------------------------------------------------------------------

    private View buildSearchBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setPadding(dp(14), 0, dp(10), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadius(dp(16));
        bg.setStroke(hairline(), CARD_STROKE);
        wrap.setBackground(bg);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.searchIcon(LABEL));
        wrap.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        searchInput = new EditText(this);
        searchInput.setHint(ar ? "ابحث عن خط أو إيموجي…" : "Search fonts or emoji…");
        searchInput.setTextColor(Color.WHITE);
        searchInput.setHintTextColor(LABEL);
        searchInput.setTextSize(14.5f);
        searchInput.setTypeface(tfRegular);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setPadding(dp(10), dp(12), dp(8), dp(12));
        searchInput.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        searchInput.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        wrap.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        clearSearchBtn = label("✕", 13, SUB_LIGHT, true);
        clearSearchBtn.setGravity(Gravity.CENTER);
        clearSearchBtn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        GradientDrawable xbg = new GradientDrawable();
        xbg.setShape(GradientDrawable.OVAL);
        xbg.setColor(0xFF2E2E38);
        clearSearchBtn.setBackground(xbg);
        clearSearchBtn.setVisibility(View.GONE);
        clearSearchBtn.setOnClickListener(v -> {
            searchInput.setText("");
            clearSearchBtn.animate().scaleX(0.8f).scaleY(0.8f).setDuration(90).start();
        });
        wrap.addView(clearSearchBtn, new LinearLayout.LayoutParams(dp(26), dp(26)));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {
                query = s == null ? "" : s.toString();
                clearSearchBtn.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                if (!query.isEmpty()) {
                    clearSearchBtn.setScaleX(1f);
                    clearSearchBtn.setScaleY(1f);
                }
                applyFilter();
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.bottomMargin = dp(12);
        wrap.setLayoutParams(lp);
        return wrap;
    }

    private View buildCategoryBar() {
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setGravity(Gravity.CENTER_VERTICAL);
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF141418);
        bg.setCornerRadius(dp(16));
        bg.setStroke(hairline(), 0x1FFFFFFF);
        seg.setBackground(bg);

        String[] names = ar
                ? new String[]{"الكل", "الخطوط", "الإيموجي"}
                : new String[]{"All", "Fonts", "Emoji"};

        for (int i = 0; i < 3; i++) {
            final int kind = i;
            TextView chip = label(names[i], 13, LABEL, true);
            chip.setGravity(Gravity.CENTER);
            chip.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            chip.setPadding(dp(8), dp(10), dp(8), dp(10));
            chip.setMaxLines(1);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setClickable(true);
            chip.setFocusable(true);
            attachPressScale(chip);
            chip.setOnClickListener(v -> {
                if (filterKind == kind) return;
                filterKind = kind;
                updateChips();
                applyFilter();
                chip.setScaleX(0.94f);
                chip.setScaleY(0.94f);
                chip.animate().scaleX(1f).scaleY(1f).setDuration(180)
                        .setInterpolator(new DecelerateInterpolator()).start();
            });
            chips[i] = chip;
            seg.addView(chip, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        LinearLayout.LayoutParams lp = matchWrap(0, 0);
        lp.bottomMargin = dp(8);
        seg.setLayoutParams(lp);
        return seg;
    }

    private void updateChips() {
        int allCount = items.size();
        int emojiCount = 0;
        for (Item it : items) if (it.emoji) emojiCount++;
        int fontCount = allCount - emojiCount;

        String[] base = ar
                ? new String[]{"الكل", "الخطوط", "الإيموجي"}
                : new String[]{"All", "Fonts", "Emoji"};
        int[] counts = new int[]{allCount, fontCount, emojiCount};

        for (int i = 0; i < 3; i++) {
            TextView chip = chips[i];
            if (chip == null) continue;
            chip.setText(allCount > 0 ? (base[i] + " (" + counts[i] + ")") : base[i]);
            boolean active = i == filterKind;
            if (active) {
                GradientDrawable g = new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT, new int[]{BLUE, VIOLET});
                g.setCornerRadius(dp(12));
                chip.setBackground(g);
                chip.setTextColor(Color.WHITE);
            } else {
                chip.setBackground(null);
                chip.setTextColor(LABEL);
            }
        }

        if (countBadge != null && allCount > 0) {
            countBadge.setText(ar ? (allCount + " عنصر") : (allCount + " items"));
        }
    }

    private void applyFilter() {
        String q = query.trim().toLowerCase(Locale.ROOT);
        int visibleCount = 0;
        for (Item it : items) {
            boolean kindOk = filterKind == 0
                    || (filterKind == 1 && !it.emoji)
                    || (filterKind == 2 && it.emoji);
            boolean nameOk = q.isEmpty()
                    || it.name.toLowerCase(Locale.ROOT).contains(q)
                    || (it.by != null && it.by.toLowerCase(Locale.ROOT).contains(q));
            boolean show = kindOk && nameOk;
            if (show) visibleCount++;
            int targetVis = show ? View.VISIBLE : View.GONE;
            if (it.card.getVisibility() != targetVis) {
                it.card.setVisibility(targetVis);
                if (show) {
                    it.card.setAlpha(0f);
                    it.card.setTranslationY(dp(8));
                    it.card.animate().alpha(1f).translationY(0f).setDuration(200)
                            .setInterpolator(new DecelerateInterpolator()).start();
                }
            }
        }
        emptySearchBox.setVisibility(!items.isEmpty() && visibleCount == 0 ? View.VISIBLE : View.GONE);
    }

    // ---- state views -----------------------------------------------------------------------------

    private void showLoadingState() {
        stateBox.removeAllViews();
        stateBox.setVisibility(View.VISIBLE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(28), dp(20), dp(28));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(20));
        bg.setStroke(hairline(), CARD_STROKE);
        box.setBackground(bg);

        ProgressBar spinner = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            spinner.setIndeterminateTintList(ColorStateList.valueOf(BLUE));
        }
        box.addView(spinner, new LinearLayout.LayoutParams(dp(34), dp(34)));

        String msg = Txt.s(R.string.ifl_fonts_repo_loading);
        if (msg == null || msg.trim().isEmpty()) msg = ar ? "جارٍ تحميل المتجر…" : "Loading store…";
        TextView tv = label(msg, 14, SUB_LIGHT, false);
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(tv, matchWrap(12, 0));

        stateBox.addView(box, matchWrap(0, 0));
    }

    private void showMessageState(String msg, boolean showRetry) {
        stateBox.removeAllViews();
        stateBox.setVisibility(View.VISIBLE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(26), dp(20), dp(24));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(20));
        bg.setStroke(hairline(), CARD_STROKE);
        box.setBackground(bg);

        TextView tv = label(msg, 14, SUB_LIGHT, false);
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tv.setLineSpacing(0, 1.25f);
        box.addView(tv, matchWrap(0, 0));

        if (showRetry) {
            TextView retry = label(ar ? "إعادة المحاولة" : "Retry", 14, Color.WHITE, true);
            retry.setGravity(Gravity.CENTER);
            retry.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            retry.setPadding(dp(22), dp(11), dp(22), dp(11));
            GradientDrawable rbg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT, new int[]{BLUE, VIOLET});
            rbg.setCornerRadius(dp(14));
            retry.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(0x33FFFFFF), rbg, rounded(Color.WHITE, 14)));
            attachPressScale(retry);
            retry.setOnClickListener(v -> {
                showLoadingState();
                load();
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(14);
            box.addView(retry, rlp);
        }

        stateBox.addView(box, matchWrap(0, 0));
    }

    private LinearLayout buildEmptySearchState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(26), dp(20), dp(24));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(20));
        bg.setStroke(hairline(), CARD_STROKE);
        box.setBackground(bg);

        TextView tv = label(
                ar ? "لا توجد نتائج مطابقة لبحثك" : "No matching fonts or emoji",
                14.5f, SUB_LIGHT, true);
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(tv, matchWrap(0, 0));

        TextView reset = label(ar ? "عرض الكل" : "Show all", 13.5f, Color.WHITE, true);
        reset.setGravity(Gravity.CENTER);
        reset.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        reset.setPadding(dp(20), dp(10), dp(20), dp(10));
        GradientDrawable rbg = new GradientDrawable();
        rbg.setColor(0xFF282832);
        rbg.setCornerRadius(dp(12));
        rbg.setStroke(hairline(), CARD_STROKE);
        reset.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), rbg, rounded(Color.WHITE, 12)));
        attachPressScale(reset);
        reset.setOnClickListener(v -> {
            filterKind = 0;
            searchInput.setText("");
            updateChips();
            applyFilter();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(12);
        box.addView(reset, rlp);
        return box;
    }

    // ---- manifest loading ------------------------------------------------------------------------

    private void load() {
        NET.execute(() -> {
            try {
                String json = fetchText(MANIFEST());
                JSONArray arr = new JSONObject(json).optJSONArray("items");
                if (arr == null) arr = new JSONArray(json);
                final JSONArray loaded = arr;
                Trace.step("fonts.repo", "manifest loaded: " + loaded.length() + " items");
                MAIN.post(() -> {
                    stateBox.setVisibility(View.GONE);
                    cardsBox.removeAllViews();
                    items.clear();
                    for (int i = 0; i < loaded.length(); i++) {
                        JSONObject o = loaded.optJSONObject(i);
                        if (o == null) continue;
                        View c = buildItemCard(o);
                        c.setAlpha(0f);
                        c.setTranslationY(dp(10));
                        cardsBox.addView(c);
                        c.animate().alpha(1f).translationY(0f)
                                .setStartDelay(Math.min(i * 35L, 280L))
                                .setDuration(240)
                                .setInterpolator(new DecelerateInterpolator())
                                .start();

                        Item it = new Item();
                        it.card = c;
                        it.name = o.optString("name", "");
                        it.by = o.optString("by", "");
                        it.emoji = "emoji".equalsIgnoreCase(o.optString("kind", ""));
                        items.add(it);
                    }
                    if (loaded.length() == 0) {
                        String emptyMsg = Txt.s(R.string.ifl_fonts_repo_empty);
                        if (emptyMsg == null || emptyMsg.trim().isEmpty()) {
                            emptyMsg = ar ? "لا توجد عناصر في المتجر بعد" : "No items in the store yet";
                        }
                        showMessageState(emptyMsg, true);
                    }
                    updateChips();
                    applyFilter();
                });
            } catch (Throwable t) {
                Trace.step("fonts.repo", "manifest failed: " + t);
                MAIN.post(() -> {
                    String failMsg = Txt.s(R.string.ifl_fonts_repo_failed);
                    if (failMsg == null || failMsg.trim().isEmpty()) {
                        failMsg = ar ? "تعذّر الوصول للمتجر — تحقق من اتصالك" : "Couldn't reach the store — check your connection";
                    }
                    showMessageState(failMsg, true);
                });
            }
        });
    }

    // ---- luxury item card ------------------------------------------------------------------------

    private File cacheFileFor(String url, boolean emoji) {
        return new File(getCacheDir(),
                "repo_" + Integer.toHexString(url.hashCode()) + (emoji ? ".emoji" : ".font"));
    }

    private View buildItemCard(JSONObject o) {
        final String name = o.optString("name", "?");
        final String url = o.optString("url", "");
        final String preview = o.optString("preview", "");
        final boolean emoji = "emoji".equalsIgnoreCase(o.optString("kind", "font"));
        final long size = o.optLong("size", 0);
        final String by = o.optString("by", "").trim();
        final File cachedFile = url.isEmpty() ? null : cacheFileFor(url, emoji);
        final boolean downloaded = cachedFile != null && cachedFile.isFile() && cachedFile.length() > 0;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(CARD);
        cardBg.setCornerRadius(dp(20));
        cardBg.setStroke(hairline(), CARD_STROKE);
        card.setBackground(cardBg);
        card.setClipToOutline(true);
        LinearLayout.LayoutParams clp = matchWrap(0, 14);
        card.setLayoutParams(clp);

        // 1) Header row — title (weight=1) + isolated size pill (zero overlap ever)
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = label(name, 16.5f, Color.WHITE, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginEnd(dp(10));
        head.addView(title, tlp);

        String sizeStr = size > 0
                ? String.format(Locale.US, "%.1f MB", size / 1048576.0)
                : (ar ? "تلقائي" : "Auto");
        TextView sizePill = label(sizeStr, 11.5f, SUB_LIGHT, true);
        sizePill.setTextDirection(View.TEXT_DIRECTION_LTR);
        sizePill.setPadding(dp(10), dp(5), dp(10), dp(5));
        sizePill.setMaxLines(1);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(0xFF23232B);
        sbg.setCornerRadius(dp(10));
        sbg.setStroke(hairline(), 0x1AFFFFFF);
        sizePill.setBackground(sbg);
        head.addView(sizePill);

        card.addView(head);

        // 2) Metadata & Status badges row (Type + Source + Downloaded/Not Downloaded)
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);

        String typeText = emoji
                ? (ar ? "إيموجي" : "Emoji")
                : (ar ? "خط • " + inferFontFormat(url) : "Font • " + inferFontFormat(url));
        TextView typeChip = pillBadge(typeText, emoji ? 0x26F59E0B : 0x266E5CE6, emoji ? AMBER_TEXT : VIOLET_TEXT);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tclp.setMarginEnd(dp(8));
        metaRow.addView(typeChip, tclp);

        final TextView statusBadge = pillBadge(
                downloaded ? (ar ? "✓ تم التحميل" : "✓ Downloaded") : (ar ? "غير محمّل" : "Not downloaded"),
                downloaded ? 0x2430D158 : 0xFF22222A,
                downloaded ? 0xFF6EE7B7 : LABEL);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.setMarginEnd(dp(8));
        metaRow.addView(statusBadge, stlp);

        if (!by.isEmpty()) {
            TextView sourceTv = label(by, 11.5f, LABEL, false);
            sourceTv.setMaxLines(1);
            sourceTv.setEllipsize(TextUtils.TruncateAt.END);
            sourceTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            metaRow.addView(sourceTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        card.addView(metaRow, matchWrap(10, 0));

        // 3) Dedicated Preview Showcase Panel (Bitmap + Bilingual Font Specimen / Emoji Strip)
        LinearLayout previewPanel = new LinearLayout(this);
        previewPanel.setOrientation(LinearLayout.VERTICAL);
        previewPanel.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(PREVIEW_BG);
        pbg.setCornerRadius(dp(14));
        pbg.setStroke(hairline(), 0x18FFFFFF);
        previewPanel.setBackground(pbg);
        previewPanel.setClipToOutline(true);

        ImageView img = new ImageView(this);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(emoji ? 72 : 68));
        ip.bottomMargin = dp(8);
        if (!preview.isEmpty()) {
            previewPanel.addView(img, ip);
            thumb(preview, img);
        }

        Typeface cachedTf = null;
        if (downloaded && cachedFile != null) {
            try { cachedTf = Typeface.createFromFile(cachedFile); } catch (Throwable ignored) { }
        }

        final TextView specimenAr = new TextView(this);
        final TextView specimenEn = new TextView(this);

        if (emoji) {
            specimenAr.setText("😀  😂  ❤️  🔥  🥰  👍🏽  ✨  🎉  🥹  🇮🇶");
            specimenAr.setTextSize(21);
            specimenAr.setTextColor(Color.WHITE);
            specimenAr.setGravity(Gravity.CENTER);
            specimenAr.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            specimenAr.setLineSpacing(0, 1.2f);
            if (cachedTf != null) specimenAr.setTypeface(cachedTf);
            previewPanel.addView(specimenAr, matchWrap(0, 0));

            specimenEn.setText(ar ? "معاينة حقيقية للإيموجي داخل الواجهة" : "Emoji preview");
            specimenEn.setTextSize(11);
            specimenEn.setTextColor(LABEL);
            specimenEn.setTypeface(tfRegular);
            specimenEn.setGravity(Gravity.CENTER);
            specimenEn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            previewPanel.addView(specimenEn, matchWrap(6, 0));
        } else {
            specimenAr.setText("أبجد هوز حطي كلمن • ١٢٣٤٥٦");
            specimenAr.setTextSize(16.5f);
            specimenAr.setTextColor(Color.WHITE);
            specimenAr.setTypeface(cachedTf != null ? cachedTf : tfMedium);
            specimenAr.setGravity(Gravity.CENTER);
            specimenAr.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            specimenAr.setMaxLines(2);
            specimenAr.setEllipsize(TextUtils.TruncateAt.END);
            previewPanel.addView(specimenAr, matchWrap(0, 0));

            specimenEn.setText("Aa Bb Cc • SAFSATA • 0123456789");
            specimenEn.setTextSize(13.5f);
            specimenEn.setTextColor(0xFFC8C8D4);
            specimenEn.setTextDirection(View.TEXT_DIRECTION_LTR);
            specimenEn.setTypeface(cachedTf != null ? cachedTf : tfRegular);
            specimenEn.setGravity(Gravity.CENTER);
            specimenEn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            specimenEn.setMaxLines(1);
            specimenEn.setEllipsize(TextUtils.TruncateAt.END);
            previewPanel.addView(specimenEn, matchWrap(5, 0));
        }

        card.addView(previewPanel, matchWrap(12, 0));

        // 4) Progress area (shown only while downloading)
        final LinearLayout progWrap = new LinearLayout(this);
        progWrap.setOrientation(LinearLayout.VERTICAL);
        progWrap.setVisibility(View.GONE);

        LinearLayout progMeta = new LinearLayout(this);
        progMeta.setOrientation(LinearLayout.HORIZONTAL);
        progMeta.setGravity(Gravity.CENTER_VERTICAL);
        TextView progLabel = label(ar ? "جارٍ التحميل والتجهيز…" : "Downloading…", 11.5f, SUB_LIGHT, false);
        progMeta.addView(progLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView progPct = label("0%", 11.5f, 0xFF60A5FA, true);
        progPct.setTextDirection(View.TEXT_DIRECTION_LTR);
        progMeta.addView(progPct);
        progWrap.addView(progMeta);

        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setProgressDrawable(makeProgressDrawable());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        bp.topMargin = dp(6);
        progWrap.addView(bar, bp);

        card.addView(progWrap, matchWrap(10, 0));

        // 5) Full-width Download / Apply button
        String idleBtnText = Txt.s(R.string.ifl_fonts_repo_download);
        if (idleBtnText == null || idleBtnText.trim().isEmpty()) {
            idleBtnText = ar ? "تحميل وتطبيق" : "Download";
        }
        if (downloaded) {
            idleBtnText = ar ? "تطبيق الخط الآن" : "Apply";
        }

        final TextView btn = label(idleBtnText, 14.5f, Color.WHITE, true);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        applyButtonStyle(btn, BLUE, VIOLET);
        attachPressScale(btn);
        card.addView(btn, matchWrap(12, 0));

        btn.setOnClickListener(v -> {
            if (url.isEmpty()) {
                Toast.makeText(this, name, Toast.LENGTH_SHORT).show();
                return;
            }
            btn.setEnabled(false);
            String dlText = Txt.s(R.string.ifl_fonts_repo_downloading);
            if (dlText == null || dlText.trim().isEmpty()) {
                dlText = ar ? "جارٍ التحميل…" : "Downloading…";
            }
            btn.setText(dlText);
            applyButtonStyle(btn, 0xFF3A3A44, 0xFF2C2C34);
            progWrap.setVisibility(View.VISIBLE);
            progPct.setText("0%");
            bar.setProgress(0);
            download(name, url, emoji, progWrap, bar, progPct, btn, statusBadge, specimenAr, specimenEn);
        });

        return card;
    }

    /** Downloads the font in background with progress updates, then installs it via FontManager. */
    private void download(String name, String url, boolean emoji,
                          LinearLayout progWrap, ProgressBar bar, TextView progPct,
                          TextView btn, TextView statusBadge,
                          TextView specimenAr, TextView specimenEn) {
        NET.execute(() -> {
            File out = cacheFileFor(url, emoji);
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
                            final int pct = (int) Math.min(99, got * 100 / len);
                            MAIN.post(() -> {
                                bar.setProgress(pct);
                                progPct.setText(pct + "%");
                            });
                        }
                    }
                } finally {
                    h.disconnect();
                }
                Trace.step("fonts.repo", "downloaded " + name + " (" + got / 1024 + " KB), installing as " + (emoji ? "emoji" : "text"));
                MAIN.post(() -> {
                    bar.setProgress(100);
                    progPct.setText("100%");
                });
                final FontManager.Result r = FontManager.chooseFile(this, out, emoji);
                Typeface loadedTf = null;
                try { loadedTf = Typeface.createFromFile(out); } catch (Throwable ignored) { }
                final Typeface finalTf = loadedTf;
                MAIN.post(() -> {
                    progWrap.setVisibility(View.GONE);
                    btn.setEnabled(true);
                    boolean ok = r == FontManager.Result.OK;
                    if (ok) {
                        btn.setText(Txt.s(R.string.ifl_fonts_repo_applied));
                        applyButtonStyle(btn, GREEN, GREEN_DARK);
                        updatePillBadge(statusBadge,
                                ar ? "✓ تم التحميل" : "✓ Downloaded", 0x2430D158, 0xFF6EE7B7);
                        if (finalTf != null) {
                            specimenAr.setTypeface(finalTf);
                            if (!emoji) specimenEn.setTypeface(finalTf);
                        }
                        btn.setScaleX(0.95f);
                        btn.setScaleY(0.95f);
                        btn.animate().scaleX(1f).scaleY(1f).setDuration(220)
                                .setInterpolator(new DecelerateInterpolator()).start();
                    } else {
                        String dl = Txt.s(R.string.ifl_fonts_repo_download);
                        btn.setText(dl == null || dl.isEmpty() ? (ar ? "تحميل" : "Download") : dl);
                        applyButtonStyle(btn, BLUE, VIOLET);
                    }
                    int msg = r == FontManager.Result.OK ? R.string.ifl_font_applied
                            : r == FontManager.Result.NOT_A_FONT ? R.string.ifl_font_not_a_font
                            : r == FontManager.Result.TOO_BIG ? R.string.ifl_font_too_big
                            : r == FontManager.Result.NEEDS_TEXT_BASE ? R.string.ifl_font_needs_text
                            : R.string.ifl_font_error;
                    Toast.makeText(this, Txt.s(msg), Toast.LENGTH_LONG).show();
                });
            } catch (Throwable t) {
                out.delete();
                Trace.step("fonts.repo", "download failed: " + t);
                MAIN.post(() -> {
                    progWrap.setVisibility(View.GONE);
                    btn.setEnabled(true);
                    String dl = Txt.s(R.string.ifl_fonts_repo_download);
                    btn.setText(dl == null || dl.isEmpty() ? (ar ? "تحميل" : "Download") : dl);
                    applyButtonStyle(btn, BLUE, VIOLET);
                    Toast.makeText(this, Txt.s(R.string.ifl_fonts_repo_failed), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    // ---- networking & thumbnail ------------------------------------------------------------------

    private void thumb(String url, ImageView into) {
        NET.execute(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(12000);
                h.setReadTimeout(20000);
                Bitmap bm;
                try (InputStream in = h.getInputStream()) { bm = BitmapFactory.decodeStream(in); }
                finally { h.disconnect(); }
                if (bm != null) {
                    MAIN.post(() -> {
                        into.setAlpha(0f);
                        into.setImageBitmap(bm);
                        into.animate().alpha(1f).setDuration(220).start();
                    });
                } else {
                    MAIN.post(() -> into.setVisibility(View.GONE));
                }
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
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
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

    // ---- small UI helpers ------------------------------------------------------------------------

    private static String inferFontFormat(String url) {
        if (url == null) return "TTF/OTF";
        String low = url.toLowerCase(Locale.ROOT);
        int q = low.indexOf('?');
        if (q >= 0) low = low.substring(0, q);
        if (low.endsWith(".otf")) return "OTF";
        if (low.endsWith(".ttc")) return "TTC";
        if (low.endsWith(".ttf")) return "TTF";
        return "TTF/OTF";
    }

    private TextView label(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? tfMedium : tfRegular, bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setGravity(Gravity.START);
        return t;
    }

    private TextView pillBadge(String text, int bgColor, int fgColor) {
        TextView tv = label(text, 11, fgColor, true);
        tv.setPadding(dp(9), dp(4), dp(9), dp(4));
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        updatePillBadge(tv, text, bgColor, fgColor);
        return tv;
    }

    private void updatePillBadge(TextView tv, String text, int bgColor, int fgColor) {
        tv.setText(text);
        tv.setTextColor(fgColor);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgColor);
        g.setCornerRadius(dp(999));
        tv.setBackground(g);
    }

    private void applyButtonStyle(TextView btn, int startColor, int endColor) {
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{startColor, endColor});
        bg.setCornerRadius(dp(14));
        btn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), bg, rounded(Color.WHITE, 14)));
    }

    private Drawable makeProgressDrawable() {
        GradientDrawable track = new GradientDrawable();
        track.setColor(0xFF262630);
        track.setCornerRadius(dp(999));

        GradientDrawable fill = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{BLUE, VIOLET});
        fill.setCornerRadius(dp(999));
        ClipDrawable clip = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);

        LayerDrawable ld = new LayerDrawable(new Drawable[]{track, clip});
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.progress);
        return ld;
    }

    private Drawable storeBadgeIcon() {
        return new Drawable() {
            final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                txt.setColor(Color.WHITE);
                txt.setTextAlign(Paint.Align.CENTER);
                txt.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                dot.setColor(0xFF93C5FD);
            }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h);
                bg.setShader(new LinearGradient(0, 0, w, h,
                        new int[]{0xFF3B82F6, 0xFF7C3AED}, null, Shader.TileMode.CLAMP));
                c.drawRoundRect(new RectF(0, 0, w, h), s * 0.28f, s * 0.28f, bg);

                Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
                sheen.setStyle(Paint.Style.STROKE);
                sheen.setStrokeWidth(Math.max(1.5f, s * 0.03f));
                sheen.setColor(0x55FFFFFF);
                c.drawRoundRect(new RectF(s * 0.02f, s * 0.02f, w - s * 0.02f, h - s * 0.02f),
                        s * 0.26f, s * 0.26f, sheen);

                txt.setTextSize(s * 0.44f);
                Paint.FontMetrics fm = txt.getFontMetrics();
                float ty = h / 2f - (fm.ascent + fm.descent) / 2f + s * 0.02f;
                c.drawText("Aa", w / 2f - s * 0.03f, ty, txt);

                c.drawCircle(w * 0.78f, h * 0.24f, s * 0.065f, dot);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(ColorFilter cf) { }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private static void attachPressScale(View v) {
        v.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(150)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
            return false;
        });
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable ovalMask() {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.WHITE);
        return g;
    }

    private LinearLayout.LayoutParams matchWrap(int marginTopDp, int marginBottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (marginTopDp > 0) lp.topMargin = dp(marginTopDp);
        if (marginBottomDp > 0) lp.bottomMargin = dp(marginBottomDp);
        return lp;
    }

    private int statusBarHeight() {
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return getResources().getDimensionPixelSize(id);
        } catch (Throwable ignored) { }
        return dp(24);
    }

    private int hairline() {
        return Math.max(1, Math.round(0.8f * getResources().getDisplayMetrics().density));
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
