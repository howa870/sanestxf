package venista.app.activity;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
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
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * SAFSATA ULTRA LUXURY Fonts & Emoji page.
 * Auto-synced Light/Dark dual-mode UI with calm cards and limited royal purple accent.
 * Keeps the repository manifest URL, background downloader, progress updates, cache naming,
 * and FontManager installation flow 100% intact.
 */
public class ifl_a_fonts_repo extends Activity {
    // raw manifest in the repository; each item: {name, kind:"font"|"emoji", size, url, preview, by}
    private static String MANIFEST() { return venista.app.sec.Vt.g(5); }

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
    private boolean dark;
    private SafsataStyle.Palette p;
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
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);
        initTypefaces();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(p.bg);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(column, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(28));
        sv.addView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);

        String storeTitle = Txt.s(R.string.ifl_fonts_repo_title);
        if (storeTitle == null || storeTitle.trim().isEmpty()) {
            storeTitle = ar ? "الخطوط والإيموجي" : "Fonts & Emoji";
        }
        String storeSub = Txt.s(R.string.ifl_fonts_repo_desc);
        if (storeSub == null || storeSub.trim().isEmpty()) {
            storeSub = ar ? "تصفح وثبّت الخطوط والإيموجي مباشرة" : "Browse and apply fonts & emoji";
        }
        LinearLayout header = SafsataStyle.header(this, storeTitle, storeSub, dark);
        countBadge = SafsataStyle.text(this, ar ? "SAFSATA" : "SAFSATA", 11f, p.accent, true);
        countBadge.setPadding(dp(10), dp(5), dp(10), dp(5));
        countBadge.setBackground(SafsataStyle.roundedBg(p.accentSoft, dpF(10), 0, 0));
        header.addView(countBadge);
        column.addView(header);

        column.addView(buildIntroCard());
        column.addView(buildSearchBar());
        column.addView(buildCategoryBar());

        stateBox = new LinearLayout(this);
        stateBox.setOrientation(LinearLayout.VERTICAL);
        column.addView(stateBox, matchWrap(10, 0));

        emptySearchBox = buildEmptySearchState();
        emptySearchBox.setVisibility(View.GONE);
        column.addView(emptySearchBox, matchWrap(12, 0));

        cardsBox = new LinearLayout(this);
        cardsBox.setOrientation(LinearLayout.VERTICAL);
        LayoutTransition lt = new LayoutTransition();
        lt.setDuration(200);
        try { lt.enableTransitionType(LayoutTransition.CHANGING); } catch (Throwable ignored) { }
        cardsBox.setLayoutTransition(lt);
        column.addView(cardsBox, matchWrap(6, 4));

        updateChips();
        showLoadingState();
        load();
    }

    @Override protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private void initTypefaces() {
        tfRegular = SafsataStyle.typeface(false);
        tfMedium = SafsataStyle.typeface(true);
    }

    // ---- calm intro card -------------------------------------------------------------------------

    private View buildIntroCard() {
        LinearLayout card = SafsataStyle.card(this, dark);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        ImageView emblem = new ImageView(this);
        emblem.setImageDrawable(storeBadgeIcon());
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(dp(44), dp(44));
        elp.setMarginEnd(dp(12));
        card.addView(emblem, elp);

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.VERTICAL);
        cols.addView(SafsataStyle.text(
                this,
                ar ? "مكتبة خطوط وإيموجي منتقاة" : "Curated Fonts & Emoji",
                14f, p.text, true));
        TextView sub = SafsataStyle.text(
                this,
                ar ? "اضغط على تحميل للتثبيت والتطبيق مباشرة داخل SAFSATA." : "Tap download to install and apply directly.",
                11.5f, p.sub, false);
        sub.setLineSpacing(0f, 1.2f);
        LinearLayout.LayoutParams slp = matchWrap(3, 0);
        cols.addView(sub, slp);
        card.addView(cols, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lp = matchWrap(0, 12);
        card.setLayoutParams(lp);
        return card;
    }

    // ---- search & category bar -------------------------------------------------------------------

    private View buildSearchBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setPadding(dp(14), 0, dp(10), 0);
        wrap.setBackground(SafsataStyle.cardBg(this, dark, 14));

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(venista.app.ui.Icons.searchIcon(p.sub));
        wrap.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        searchInput = new EditText(this);
        searchInput.setHint(ar ? "ابحث عن خط أو إيموجي…" : "Search fonts or emoji…");
        searchInput.setTextColor(p.text);
        searchInput.setHintTextColor(p.sub);
        searchInput.setTextSize(13.5f);
        searchInput.setTypeface(tfRegular);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setPadding(dp(10), dp(10), dp(8), dp(10));
        searchInput.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        searchInput.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        wrap.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        clearSearchBtn = SafsataStyle.text(this, "✕", 12f, p.sub, true);
        clearSearchBtn.setGravity(Gravity.CENTER);
        clearSearchBtn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        GradientDrawable xbg = new GradientDrawable();
        xbg.setShape(GradientDrawable.OVAL);
        xbg.setColor(p.surface);
        clearSearchBtn.setBackground(xbg);
        clearSearchBtn.setVisibility(View.GONE);
        clearSearchBtn.setOnClickListener(v -> searchInput.setText(""));
        wrap.addView(clearSearchBtn, new LinearLayout.LayoutParams(dp(26), dp(26)));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b2, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b2, int c) {
                query = s == null ? "" : s.toString();
                clearSearchBtn.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                applyFilter();
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        lp.bottomMargin = dp(10);
        wrap.setLayoutParams(lp);
        return wrap;
    }

    private View buildCategoryBar() {
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setGravity(Gravity.CENTER_VERTICAL);
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        seg.setBackground(SafsataStyle.surfaceBg(this, dark, 14));

        String[] names = ar
                ? new String[]{"الكل", "الخطوط", "الإيموجي"}
                : new String[]{"All", "Fonts", "Emoji"};

        for (int i = 0; i < 3; i++) {
            final int kind = i;
            TextView chip = SafsataStyle.text(this, names[i], 12.5f, p.sub, true);
            chip.setGravity(Gravity.CENTER);
            chip.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            chip.setPadding(dp(8), dp(9), dp(8), dp(9));
            chip.setMaxLines(1);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setClickable(true);
            chip.setFocusable(true);
            SafsataStyle.applyPressScale(chip);
            chip.setOnClickListener(v -> {
                if (filterKind == kind) return;
                filterKind = kind;
                updateChips();
                applyFilter();
            });
            chips[i] = chip;
            seg.addView(chip, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        LinearLayout.LayoutParams lp = matchWrap(0, 8);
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
                chip.setBackground(SafsataStyle.roundedBg(p.accent, dpF(10), 0, 0));
                chip.setTextColor(Color.WHITE);
            } else {
                chip.setBackground(null);
                chip.setTextColor(p.sub);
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
            it.card.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        emptySearchBox.setVisibility(!items.isEmpty() && visibleCount == 0 ? View.VISIBLE : View.GONE);
    }

    // ---- state views -----------------------------------------------------------------------------

    private void showLoadingState() {
        stateBox.removeAllViews();
        stateBox.setVisibility(View.VISIBLE);

        LinearLayout box = SafsataStyle.card(this, dark);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(28), dp(20), dp(28));

        ProgressBar spinner = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            spinner.setIndeterminateTintList(ColorStateList.valueOf(p.accent));
        }
        box.addView(spinner, new LinearLayout.LayoutParams(dp(32), dp(32)));

        String msg = Txt.s(R.string.ifl_fonts_repo_loading);
        if (msg == null || msg.trim().isEmpty()) msg = ar ? "جارٍ تحميل القائمة…" : "Loading fonts…";
        TextView tv = SafsataStyle.text(this, msg, 13.5f, p.sub, false);
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        box.addView(tv, matchWrap(12, 0));

        stateBox.addView(box, matchWrap(0, 0));
    }

    private void showMessageState(String msg, boolean showRetry) {
        stateBox.removeAllViews();
        stateBox.setVisibility(View.VISIBLE);

        LinearLayout box = SafsataStyle.card(this, dark);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(26), dp(20), dp(24));

        TextView tv = SafsataStyle.text(this, msg, 13.5f, p.sub, false);
        tv.setGravity(Gravity.CENTER);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tv.setLineSpacing(0f, 1.25f);
        box.addView(tv, matchWrap(0, 0));

        if (showRetry) {
            TextView retry = SafsataStyle.primaryButton(this, ar ? "إعادة المحاولة" : "Retry", dark, v -> {
                showLoadingState();
                load();
            });
            retry.setMinHeight(dp(40));
            retry.setPadding(dp(24), dp(8), dp(24), dp(8));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(14);
            box.addView(retry, rlp);
        }

        stateBox.addView(box, matchWrap(0, 0));
    }

    private LinearLayout buildEmptySearchState() {
        LinearLayout box = SafsataStyle.emptyState(
                this,
                ar ? "لا توجد نتائج مطابقة لبحثك" : "No matching fonts or emoji",
                ar ? "جرّب كلمة بحث أخرى أو اعرض الكل" : "Try another query or reset filters",
                dark);
        TextView reset = SafsataStyle.secondaryButton(this, ar ? "عرض الكل" : "Show all", dark, v -> {
            filterKind = 0;
            searchInput.setText("");
            updateChips();
            applyFilter();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(14);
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
                        c.setTranslationY(dp(8));
                        cardsBox.addView(c);
                        c.animate().alpha(1f).translationY(0f)
                                .setStartDelay(Math.min(i * 30L, 240L))
                                .setDuration(220)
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
                            emptyMsg = ar ? "لا توجد عناصر متاحة بعد" : "No items available yet";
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
                        failMsg = ar ? "تعذّر الوصول للمكتبة — تحقق من اتصالك" : "Couldn't reach the library — check your connection";
                    }
                    showMessageState(failMsg, true);
                });
            }
        });
    }

    // ---- item card -------------------------------------------------------------------------------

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

        LinearLayout card = SafsataStyle.card(this, dark);
        card.setPadding(dp(15), dp(15), dp(15), dp(15));
        card.setLayoutParams(matchWrap(0, SafsataStyle.GAP_CARD));

        // Header row: name + size badge
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = SafsataStyle.text(this, name, 15.5f, p.text, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginEnd(dp(10));
        head.addView(title, tlp);

        String sizeStr = size > 0
                ? String.format(Locale.US, "%.1f MB", size / 1048576.0)
                : (ar ? "تلقائي" : "Auto");
        TextView sizePill = SafsataStyle.text(this, sizeStr, 11f, p.sub, true);
        sizePill.setTextDirection(View.TEXT_DIRECTION_LTR);
        sizePill.setPadding(dp(9), dp(4), dp(9), dp(4));
        sizePill.setBackground(SafsataStyle.surfaceBg(this, dark, 8));
        head.addView(sizePill);
        card.addView(head);

        // Meta row: type + status + source
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);

        String typeText = emoji
                ? (ar ? "إيموجي" : "Emoji")
                : (ar ? "خط • " + inferFontFormat(url) : "Font • " + inferFontFormat(url));
        TextView typeChip = badge(typeText, p.surface, p.text);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tclp.setMarginEnd(dp(8));
        metaRow.addView(typeChip, tclp);

        int dlBg = dark ? 0x2430D158 : 0x1616A34A;
        final TextView statusBadge = badge(
                downloaded ? (ar ? "✓ تم التحميل" : "✓ Downloaded") : (ar ? "غير محمّل" : "Not downloaded"),
                downloaded ? dlBg : p.surface,
                downloaded ? p.success : p.sub);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.setMarginEnd(dp(8));
        metaRow.addView(statusBadge, stlp);

        if (!by.isEmpty()) {
            TextView sourceTv = SafsataStyle.text(this, by, 11.5f, p.sub, false);
            sourceTv.setMaxLines(1);
            sourceTv.setEllipsize(TextUtils.TruncateAt.END);
            metaRow.addView(sourceTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        card.addView(metaRow, matchWrap(9, 0));

        // Preview panel
        LinearLayout previewPanel = new LinearLayout(this);
        previewPanel.setOrientation(LinearLayout.VERTICAL);
        previewPanel.setPadding(dp(14), dp(12), dp(14), dp(12));
        previewPanel.setBackground(SafsataStyle.surfaceBg(this, dark, 14));
        if (Build.VERSION.SDK_INT >= 21) previewPanel.setClipToOutline(true);

        ImageView img = new ImageView(this);
        img.setAdjustViewBounds(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(emoji ? 68 : 64));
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
            specimenAr.setTextSize(20);
            specimenAr.setTextColor(p.text);
            specimenAr.setGravity(Gravity.CENTER);
            specimenAr.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            if (cachedTf != null) specimenAr.setTypeface(cachedTf);
            previewPanel.addView(specimenAr, matchWrap(0, 0));

            specimenEn.setText(ar ? "معاينة الإيموجي" : "Emoji preview");
            specimenEn.setTextSize(11);
            specimenEn.setTextColor(p.sub);
            specimenEn.setTypeface(tfRegular);
            specimenEn.setGravity(Gravity.CENTER);
            specimenEn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            previewPanel.addView(specimenEn, matchWrap(6, 0));
        } else {
            specimenAr.setText("أبجد هوز حطي كلمن • ١٢٣٤٥٦");
            specimenAr.setTextSize(16f);
            specimenAr.setTextColor(p.text);
            specimenAr.setTypeface(cachedTf != null ? cachedTf : tfMedium);
            specimenAr.setGravity(Gravity.CENTER);
            specimenAr.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            specimenAr.setMaxLines(2);
            specimenAr.setEllipsize(TextUtils.TruncateAt.END);
            previewPanel.addView(specimenAr, matchWrap(0, 0));

            specimenEn.setText("Aa Bb Cc • SAFSATA • 0123456789");
            specimenEn.setTextSize(12.5f);
            specimenEn.setTextColor(p.sub);
            specimenEn.setTextDirection(View.TEXT_DIRECTION_LTR);
            specimenEn.setTypeface(cachedTf != null ? cachedTf : tfRegular);
            specimenEn.setGravity(Gravity.CENTER);
            specimenEn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            specimenEn.setMaxLines(1);
            specimenEn.setEllipsize(TextUtils.TruncateAt.END);
            previewPanel.addView(specimenEn, matchWrap(5, 0));
        }
        card.addView(previewPanel, matchWrap(12, 0));

        // Progress area
        final LinearLayout progWrap = new LinearLayout(this);
        progWrap.setOrientation(LinearLayout.VERTICAL);
        progWrap.setVisibility(View.GONE);

        LinearLayout progMeta = new LinearLayout(this);
        progMeta.setOrientation(LinearLayout.HORIZONTAL);
        progMeta.setGravity(Gravity.CENTER_VERTICAL);
        progMeta.addView(SafsataStyle.text(this, ar ? "جارٍ التحميل والتجهيز…" : "Downloading…", 11.5f, p.sub, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView progPct = SafsataStyle.text(this, "0%", 11.5f, p.accent, true);
        progPct.setTextDirection(View.TEXT_DIRECTION_LTR);
        progMeta.addView(progPct);
        progWrap.addView(progMeta);

        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setProgressDrawable(makeProgressDrawable());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
        bp.topMargin = dp(6);
        progWrap.addView(bar, bp);
        card.addView(progWrap, matchWrap(10, 0));

        // Full-width Download / Apply button
        String idleBtnText = Txt.s(R.string.ifl_fonts_repo_download);
        if (idleBtnText == null || idleBtnText.trim().isEmpty()) {
            idleBtnText = ar ? "تحميل وتطبيق" : "Download";
        }
        if (downloaded) {
            idleBtnText = ar ? "تطبيق الخط الآن" : "Apply";
        }

        final TextView btn = SafsataStyle.primaryButton(this, idleBtnText, dark, null);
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
            setButtonColor(btn, p.surface, p.sub);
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
                        setButtonColor(btn, p.success, Color.WHITE);
                        int dlBg = dark ? 0x2430D158 : 0x1616A34A;
                        updateBadge(statusBadge, ar ? "✓ تم التحميل" : "✓ Downloaded", dlBg, p.success);
                        if (finalTf != null) {
                            specimenAr.setTypeface(finalTf);
                            if (!emoji) specimenEn.setTypeface(finalTf);
                        }
                    } else {
                        String dl = Txt.s(R.string.ifl_fonts_repo_download);
                        btn.setText(dl == null || dl.isEmpty() ? (ar ? "تحميل" : "Download") : dl);
                        setButtonColor(btn, p.accent, Color.WHITE);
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
                    setButtonColor(btn, p.accent, Color.WHITE);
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
                        into.animate().alpha(1f).setDuration(200).start();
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

    private TextView badge(String text, int bgColor, int fgColor) {
        TextView tv = SafsataStyle.text(this, text, 10.5f, fgColor, true);
        tv.setPadding(dp(9), dp(4), dp(9), dp(4));
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        updateBadge(tv, text, bgColor, fgColor);
        return tv;
    }

    private void updateBadge(TextView tv, String text, int bgColor, int fgColor) {
        tv.setText(text);
        tv.setTextColor(fgColor);
        tv.setBackground(SafsataStyle.roundedBg(bgColor, dpF(8), 0, 0));
    }

    private void setButtonColor(TextView btn, int bgColor, int fgColor) {
        btn.setTextColor(fgColor);
        btn.setBackground(SafsataStyle.ripple(
                this,
                SafsataStyle.roundedBg(bgColor, dpF(SafsataStyle.R_BTN), 0, 0),
                SafsataStyle.R_BTN,
                dark));
    }

    private Drawable makeProgressDrawable() {
        GradientDrawable track = SafsataStyle.roundedBg(p.surface, dpF(3), 0, 0);
        GradientDrawable fill = SafsataStyle.roundedBg(p.accent, dpF(3), 0, 0);
        ClipDrawable clip = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{track, clip});
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.progress);
        return ld;
    }

    private Drawable storeBadgeIcon() {
        final int fillColor = p.accentSoft;
        final int textColor = p.accent;
        return new Drawable() {
            final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                bg.setColor(fillColor);
                txt.setColor(textColor);
                txt.setTextAlign(Paint.Align.CENTER);
                txt.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h);
                c.drawRoundRect(new RectF(0, 0, w, h), s * 0.26f, s * 0.26f, bg);
                txt.setTextSize(s * 0.42f);
                Paint.FontMetrics fm = txt.getFontMetrics();
                c.drawText("Aa", w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, txt);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(ColorFilter cf) { }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private LinearLayout.LayoutParams matchWrap(int marginTopDp, int marginBottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (marginTopDp > 0) lp.topMargin = dp(marginTopDp);
        if (marginBottomDp > 0) lp.bottomMargin = dp(marginBottomDp);
        return lp;
    }

    private int dp(int v) {
        return SafsataStyle.dp(this, v);
    }

    private float dpF(float v) {
        return SafsataStyle.dpF(this, v);
    }
}
