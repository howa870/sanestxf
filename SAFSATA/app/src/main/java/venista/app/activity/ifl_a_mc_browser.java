package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import venista.app.R;
import venista.app.managers.OverridesManager;
import venista.app.managers.OverridesManager.ConfigItem;
import venista.app.managers.OverridesManager.OverrideStore;
import venista.app.managers.OverridesManager.ParamItem;
import venista.app.ui.Icons;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * MetaConfig Settings & Overrides browser wired directly to the active id_name_mapping.json
 * dictionary (local file or APK-bundled read-only fallback) and mc_overrides.json.
 *
 * All I/O and parsing run off the UI thread. Writes always back up the existing file first
 * and commit atomically via a temporary file.
 */
public class ifl_a_mc_browser extends Activity {
    public static final String EXTRA_FILTER_MODE = "filter_mode";
    public static final String EXTRA_SEARCH_QUERY = "search_query";
    public static final String EXTRA_OPEN_CONFIG_ID = "open_config_id";

    private static final int FILTER_ALL = 0;
    private static final int FILTER_MODIFIED = 1;
    private static final int FILTER_NAMED = 2;
    private static final int FILTER_UNNAMED = 3;
    private static final int PAGE_SIZE = 60;

    private boolean dark;
    private SafsataStyle.Palette p;
    private OverridesManager overridesManager;

    private final ExecutorService ioExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "InstavionMcBrowserIO");
        t.setDaemon(true);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;

    private ScrollView scrollView;
    private LinearLayout root;
    private LinearLayout contentContainer;
    private EditText searchInput;

    private volatile boolean loading = true;
    private volatile String mappingSource = "none";
    private volatile long mappingLastModified;
    private volatile long overridesLastModified;
    private volatile int totalParamsCount;
    private volatile int placeholderConfigCount;
    private volatile int placeholderParamCount;
    private volatile List<ConfigItem> allConfigs = new ArrayList<>();
    private volatile OverrideStore overrideStore = new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, false, false);

    private List<ConfigItem> filteredConfigs = new ArrayList<>();
    private int filterMode = FILTER_ALL;
    private String searchQuery = "";
    private int displayLimit = PAGE_SIZE;
    private ConfigItem selectedConfig;
    private String pendingOpenConfigId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(savedInstanceState);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        overridesManager = new OverridesManager(this);
        SafsataStyle.applySystemBars(this);

        if (getIntent() != null) {
            int fm = getIntent().getIntExtra(EXTRA_FILTER_MODE, FILTER_ALL);
            if (fm >= FILTER_ALL && fm <= FILTER_UNNAMED) {
                filterMode = fm;
            }
            String q = getIntent().getStringExtra(EXTRA_SEARCH_QUERY);
            if (q != null) searchQuery = q.trim();
            pendingOpenConfigId = getIntent().getStringExtra(EXTRA_OPEN_CONFIG_ID);
        }

        scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(p.bg);
        scrollView.setFillViewport(true);
        scrollView.setVerticalScrollBarEnabled(false);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(28));
        scrollView.addView(root);
        setContentView(scrollView);

        buildHeaderAndSearch();

        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(contentContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        render();
        reloadDataAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
            return;
        }
        // Keep overrides count fresh when returning from Experiment Editor or Config Files.
        overridesManager = new OverridesManager(this);
        refreshOverridesOnlyAsync();
    }

    @Override
    protected void onDestroy() {
        if (pendingSearch != null) mainHandler.removeCallbacks(pendingSearch);
        mainHandler.removeCallbacksAndMessages(null);
        ioExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (selectedConfig != null) {
            selectedConfig = null;
            render();
            scrollView.scrollTo(0, 0);
            return;
        }
        super.onBackPressed();
    }

    private void buildHeaderAndSearch() {
        boolean ar = isArabic();
        root.addView(SafsataStyle.header(this,
                ar ? "إعدادات MetaConfig والتعديلات" : "MetaConfig Settings & Overrides",
                ar ? "تصفح القاموس الكامل، البحث بالاسم أو المعرّف، وتعديل mc_overrides.json بأمان."
                        : "Browse the full dictionary, search by name or ID, and edit mc_overrides.json safely.",
                dark));

        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(12), 0, dp(10), 0);
        searchBox.setMinimumHeight(dp(44));
        searchBox.setBackground(SafsataStyle.roundedBg(
                p.card, dp(SafsataStyle.R_BTN_SM), p.stroke, SafsataStyle.strokePx(this)));

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.searchIcon(p.accent));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(17), dp(17));
        ilp.setMarginEnd(dp(10));
        searchBox.addView(icon, ilp);

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setHint(ar ? "ابحث بالاسم أو ID (مثال: reels أو 24298)" : "Search by name or ID (e.g. reels or 24298)");
        searchInput.setHintTextColor(p.sub);
        searchInput.setTextColor(p.text);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        searchInput.setTypeface(SafsataStyle.typeface(false));
        searchInput.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        if (!searchQuery.isEmpty()) searchInput.setText(searchQuery);
        searchBox.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView xDummy = SafsataStyle.text(this, "×", 18f, p.sub, true);
        xDummy.setPadding(dp(8), dp(4), dp(8), dp(4));
        xDummy.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        xDummy.setOnClickListener(v -> searchInput.setText(""));
        searchBox.addView(xDummy);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                final String next = s == null ? "" : s.toString().trim();
                xDummy.setVisibility(next.isEmpty() ? View.GONE : View.VISIBLE);
                if (pendingSearch != null) mainHandler.removeCallbacks(pendingSearch);
                pendingSearch = () -> {
                    searchQuery = next;
                    displayLimit = PAGE_SIZE;
                    selectedConfig = null;
                    applyFilter();
                    render();
                };
                mainHandler.postDelayed(pendingSearch, 180L);
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(4);
        root.addView(searchBox, slp);
    }

    private boolean isAlive() {
        return !isFinishing() && (Build.VERSION.SDK_INT < 17 || !isDestroyed());
    }

    private void runOnUiIfAlive(Runnable r) {
        mainHandler.post(() -> {
            if (isAlive()) r.run();
        });
    }

    private void reloadDataAsync() {
        loading = true;
        runOnUiIfAlive(this::render);
        ioExec.execute(() -> {
            OverridesManager mgr = new OverridesManager(getApplicationContext());
            JSONArray rawMap = mgr.readEffectiveMappingArray();
            String src = mgr.getEffectiveMappingSource();
            long mapTs = mgr.getMappingLastModified();
            List<ConfigItem> parsed = mgr.loadMappingEntries(rawMap);

            int pTotal = 0;
            int phCfg = 0;
            int phParam = 0;
            for (ConfigItem item : parsed) {
                if (item.placeholder) phCfg++;
                pTotal += item.params.size();
                for (ParamItem pi : item.params) {
                    if (pi.placeholder) phParam++;
                }
            }

            OverrideStore store = mgr.loadOverrideStore();
            long ovTs = mgr.getOverrideLastModified();

            overridesManager = mgr;
            allConfigs = parsed;
            mappingSource = src;
            mappingLastModified = mapTs;
            overridesLastModified = ovTs;
            totalParamsCount = pTotal;
            placeholderConfigCount = phCfg;
            placeholderParamCount = phParam;
            overrideStore = store;
            loading = false;

            runOnUiIfAlive(() -> {
                if (pendingOpenConfigId != null) {
                    ConfigItem target = findConfigById(pendingOpenConfigId);
                    pendingOpenConfigId = null;
                    if (target != null) selectedConfig = target;
                }
                applyFilter();
                render();
            });
        });
    }

    private void refreshOverridesOnlyAsync() {
        ioExec.execute(() -> {
            OverrideStore store = overridesManager.loadOverrideStore();
            long ovTs = overridesManager.getOverrideLastModified();
            overrideStore = store;
            overridesLastModified = ovTs;
            runOnUiIfAlive(() -> {
                if (!loading) {
                    applyFilter();
                    render();
                }
            });
        });
    }

    private ConfigItem findConfigById(String cid) {
        if (cid == null) return null;
        for (ConfigItem item : allConfigs) {
            if (cid.equals(item.id)) return item;
        }
        return null;
    }

    private void applyFilter() {
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.US);
        List<ConfigItem> out = new ArrayList<>();
        OverrideStore store = overrideStore;
        for (ConfigItem item : allConfigs) {
            if (filterMode == FILTER_MODIFIED && !store.hasConfig(item.id)) continue;
            if (filterMode == FILTER_NAMED && item.placeholder) continue;
            if (filterMode == FILTER_UNNAMED && !item.placeholder && !item.hasPlaceholderParam()) continue;
            if (!q.isEmpty() && !item.searchBlob.contains(q)) continue;
            out.add(item);
        }
        // If filtering modified configs and user has overrides for IDs not in the dictionary,
        // include synthetic read-safe entries preserving the original IDs.
        if (filterMode == FILTER_MODIFIED || !q.isEmpty()) {
            for (String oid : store.getConfigIds()) {
                if (findConfigById(oid) != null) continue;
                if (!q.isEmpty() && !oid.toLowerCase(Locale.US).contains(q)) continue;
                Map<String, String> paramsMap = store.getConfigParams(oid);
                List<ParamItem> pList = new ArrayList<>();
                for (String pid : paramsMap.keySet()) {
                    pList.add(new ParamItem(pid, "", true));
                }
                out.add(new ConfigItem(oid, "", true, pList, oid.toLowerCase(Locale.US)));
            }
        }
        filteredConfigs = out;
    }

    private void render() {
        contentContainer.removeAllViews();
        if (selectedConfig != null) {
            renderConfigDetails(selectedConfig);
            return;
        }

        boolean ar = isArabic();

        // 1. Summary & Quick Actions Card
        LinearLayout summaryCard = SafsataStyle.card(this, dark);
        summaryCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = dp(12);
        contentContainer.addView(summaryCard, sLp);

        if (loading) {
            summaryCard.addView(SafsataStyle.text(this,
                    ar ? "جارٍ تحميل القاموس وقراءة التعديلات..." : "Loading dictionary & overrides...",
                    13.5f, p.text, true));
            return;
        }

        String srcLabel = sourceLabel(mappingSource, ar);
        summaryCard.addView(SafsataStyle.text(this,
                ar ? ("الإعدادات: " + allConfigs.size() + "  ·  المعاملات: " + totalParamsCount + "  ·  المصدر: " + srcLabel)
                        : ("Configs: " + allConfigs.size() + "  ·  Params: " + totalParamsCount + "  ·  Source: " + srcLabel),
                12f, p.text, true));

        TextView modLine = SafsataStyle.text(this,
                ar ? ("التعديلات النشطة: " + overrideStore.getConfigCount() + " مجموعة ("
                        + overrideStore.getTotalParamCount() + " معامل)  ·  آخر تحديث للقاموس: "
                        + formatDate(mappingLastModified, ar))
                        : ("Active overrides: " + overrideStore.getConfigCount() + " configs ("
                        + overrideStore.getTotalParamCount() + " params)  ·  Dict updated: "
                        + formatDate(mappingLastModified, ar)),
                11.5f, p.sub, false);
        LinearLayout.LayoutParams mlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlLp.topMargin = dp(4);
        summaryCard.addView(modLine, mlLp);

        if (overridesLastModified > 0L) {
            TextView ovTime = SafsataStyle.text(this,
                    (ar ? "آخر تعديل لـ mc_overrides.json: " : "mc_overrides.json updated: ")
                            + formatDate(overridesLastModified, ar),
                    11f, p.sub, false);
            LinearLayout.LayoutParams otLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            otLp.topMargin = dp(2);
            summaryCard.addView(ovTime, otLp);
        }

        if (overrideStore.isFileCorrupt()) {
            TextView warn = SafsataStyle.text(this,
                    ar ? "تحذير: ملف mc_overrides.json الحالي غير صالح ولن يتم الكتابة فوقه تلقائياً."
                            : "Warning: current mc_overrides.json is invalid JSON and will not be overwritten automatically.",
                    11.5f, p.danger, true);
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wLp.topMargin = dp(6);
            summaryCard.addView(warn, wLp);
        }

        // Quick action row 1
        LinearLayout actRow1 = new LinearLayout(this);
        actRow1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ar1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ar1Lp.topMargin = dp(10);
        summaryCard.addView(actRow1, ar1Lp);

        TextView btnEditor = SafsataStyle.primaryButton(this,
                ar ? "محرر التجارب" : "Experiment Editor", dark,
                v -> startActivity(new Intent(this, ifl_a_experiment_editor.class)));
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.setMarginEnd(dp(6));
        actRow1.addView(btnEditor, b1Lp);

        TextView btnFiles = SafsataStyle.secondaryButton(this,
                ar ? "استيراد/تصدير" : "Import/Export", dark,
                v -> startActivity(new Intent(this, ifl_a_config_files.class)));
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b2Lp.setMarginStart(dp(6));
        actRow1.addView(btnFiles, b2Lp);

        // Quick action row 2
        LinearLayout actRow2 = new LinearLayout(this);
        actRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ar2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ar2Lp.topMargin = dp(8);
        summaryCard.addView(actRow2, ar2Lp);

        TextView btnRefresh = SafsataStyle.secondaryButton(this,
                ar ? "تحديث البيانات" : "Refresh", dark,
                v -> reloadDataAsync());
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r1Lp.setMarginEnd(dp(6));
        actRow2.addView(btnRefresh, r1Lp);

        if (overrideStore.getTotalParamCount() > 0 || overrideStore.isFileExists()) {
            TextView btnClear = SafsataStyle.dangerButton(this,
                    ar ? "مسح التعديلات" : "Clear Overrides", dark,
                    v -> confirmClearAllOverrides());
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cLp.setMarginStart(dp(6));
            actRow2.addView(btnClear, cLp);
        } else {
            File backup = overridesManager.getOverrideBackupFile();
            if (backup != null && backup.isFile()) {
                TextView btnRestore = SafsataStyle.secondaryButton(this,
                        ar ? "استعادة النسخة" : "Restore Backup", dark,
                        v -> confirmRestoreBackup());
                LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                rbLp.setMarginStart(dp(6));
                actRow2.addView(btnRestore, rbLp);
            }
        }

        // 2. Filter Chips
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsScroll.addView(chipsRow);
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csLp.topMargin = dp(12);
        contentContainer.addView(chipsScroll, csLp);

        addFilterChip(chipsRow, ar ? ("الكل (" + allConfigs.size() + ")") : ("All (" + allConfigs.size() + ")"), FILTER_ALL);
        addFilterChip(chipsRow, ar ? ("معدّل (" + overrideStore.getConfigCount() + ")") : ("Modified (" + overrideStore.getConfigCount() + ")"), FILTER_MODIFIED);
        int namedCount = Math.max(0, allConfigs.size() - placeholderConfigCount);
        addFilterChip(chipsRow, ar ? ("بأسماء (" + namedCount + ")") : ("Named (" + namedCount + ")"), FILTER_NAMED);
        addFilterChip(chipsRow, ar ? ("أسماء ناقصة (" + (placeholderConfigCount + placeholderParamCount) + ")") : ("Unnamed (" + (placeholderConfigCount + placeholderParamCount) + ")"), FILTER_UNNAMED);

        // 3. Dictionary missing warning
        if (allConfigs.isEmpty()) {
            LinearLayout empty = SafsataStyle.emptyState(this,
                    ar ? "لا يوجد قاموس أسماء محمّل" : "No dictionary loaded",
                    ar ? "افتح صفحة استيراد/تصدير لتثبيت النسخة المدمجة أو استيراد id_name_mapping.json."
                            : "Open Import/Export to install the bundled mapping or import id_name_mapping.json.",
                    dark);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eLp.topMargin = dp(14);
            contentContainer.addView(empty, eLp);
            return;
        }

        // 4. Result count label
        TextView countLabel = SafsataStyle.text(this,
                ar ? ("النتائج المطابقة: " + filteredConfigs.size()) : ("Matching configs: " + filteredConfigs.size()),
                11.5f, p.accent, true);
        countLabel.setPadding(dp(4), dp(12), dp(4), dp(6));
        contentContainer.addView(countLabel);

        if (filteredConfigs.isEmpty()) {
            LinearLayout empty = SafsataStyle.emptyState(this,
                    filterMode == FILTER_MODIFIED
                            ? (ar ? "لا توجد تعديلات محفوظة حالياً" : "No active overrides yet")
                            : (ar ? "لا توجد نتائج مطابقة لبحثك" : "No matching configs found"),
                    filterMode == FILTER_MODIFIED
                            ? (ar ? "افتح أي إعداد من تبويب «الكل» لتعديله وحفظه داخل mc_overrides.json."
                            : "Open any config from the All tab to override values in mc_overrides.json.")
                            : (ar ? "جرّب البحث باسم آخر أو رقم معرّف Config ID."
                            : "Try another name or numeric Config ID."),
                    dark);
            contentContainer.addView(empty);
            return;
        }

        int shown = Math.min(filteredConfigs.size(), displayLimit);
        for (int i = 0; i < shown; i++) {
            contentContainer.addView(buildConfigCard(filteredConfigs.get(i)));
        }

        if (shown < filteredConfigs.size()) {
            int remaining = filteredConfigs.size() - shown;
            TextView moreBtn = SafsataStyle.secondaryButton(this,
                    ar ? ("عرض المزيد (" + remaining + " متبقٍ)") : ("Load More (" + remaining + " remaining)"),
                    dark,
                    v -> {
                        displayLimit += PAGE_SIZE;
                        render();
                    });
            LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mbLp.topMargin = dp(10);
            contentContainer.addView(moreBtn, mbLp);
        }
    }

    private void addFilterChip(LinearLayout parent, String label, int mode) {
        TextView chip = SafsataStyle.chip(this, label, filterMode == mode, dark, v -> {
            filterMode = mode;
            displayLimit = PAGE_SIZE;
            applyFilter();
            render();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        parent.addView(chip, lp);
    }

    private View buildConfigCard(final ConfigItem item) {
        boolean ar = isArabic();
        boolean isModified = overrideStore.hasConfig(item.id);
        int modCount = overrideStore.getConfigParams(item.id).size();

        LinearLayout card = SafsataStyle.card(this, dark);
        card.setPadding(dp(14), dp(12), dp(12), dp(12));
        card.setBackground(SafsataStyle.ripple(this,
                SafsataStyle.cardBg(this, dark, SafsataStyle.R_CARD), SafsataStyle.R_CARD, dark));
        SafsataStyle.applyPressScale(card);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(row);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String titleText = item.placeholder
                ? (item.name.isEmpty() ? ("ID: " + item.id) : (item.name + "  [" + (ar ? "بدون اسم حقيقي" : "placeholder") + "]"))
                : item.name;
        TextView tvName = SafsataStyle.text(this, titleText, 13.5f, isModified ? p.accent : p.text, true);
        tvName.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvName.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        tvName.setMaxLines(2);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(tvName);

        StringBuilder meta = new StringBuilder();
        meta.append("ID: ").append(item.id);
        meta.append("  ·  ").append(item.params.size()).append(ar ? " معامل" : " params");
        if (isModified) {
            meta.append("  ·  ").append(ar ? ("معدّل: " + modCount) : ("Modified: " + modCount));
        }
        TextView tvMeta = SafsataStyle.text(this, meta.toString(), 11.5f, isModified ? p.success : p.sub, isModified);
        tvMeta.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvMeta.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.topMargin = dp(4);
        texts.addView(tvMeta, mp);

        boolean rtl = SafsataStyle.isRtl(this);
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(Icons.chevron(rtl, isModified ? p.accent : p.sub));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(16), dp(16));
        alp.setMarginStart(dp(8));
        row.addView(arrow, alp);

        card.setOnClickListener(v -> {
            selectedConfig = item;
            render();
            scrollView.scrollTo(0, 0);
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        card.setLayoutParams(lp);
        return card;
    }

    private void renderConfigDetails(final ConfigItem cfg) {
        boolean ar = isArabic();

        // Back button to list
        TextView backBtn = SafsataStyle.secondaryButton(this,
                ar ? "← العودة إلى قائمة الإعدادات" : "← Back to Config List", dark,
                v -> {
                    selectedConfig = null;
                    render();
                    scrollView.scrollTo(0, 0);
                });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        contentContainer.addView(backBtn, blp);

        // Config header card
        LinearLayout hdr = SafsataStyle.card(this, dark);
        hdr.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(10);
        contentContainer.addView(hdr, hlp);

        TextView nameTv = SafsataStyle.text(this,
                cfg.name.isEmpty() ? (ar ? "إعداد بدون اسم (معرّف فقط)" : "Unnamed Config (ID only)") : cfg.name,
                15.5f, p.text, true);
        nameTv.setTypeface(SafsataStyle.typeface(true), Typeface.BOLD);
        nameTv.setTextDirection(View.TEXT_DIRECTION_LTR);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        hdr.addView(nameTv);

        Map<String, String> activeParams = overrideStore.getConfigParams(cfg.id);
        TextView idTv = SafsataStyle.text(this,
                "Config ID: " + cfg.id + "  ·  " + cfg.params.size() + (ar ? " معامل" : " params")
                        + (activeParams.isEmpty() ? "" : ("  ·  " + (ar ? "معدّل: " : "Overridden: ") + activeParams.size())),
                12f, activeParams.isEmpty() ? p.sub : p.success, false);
        idTv.setTextDirection(View.TEXT_DIRECTION_LTR);
        idTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams idLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        idLp.topMargin = dp(4);
        hdr.addView(idTv, idLp);

        if (cfg.placeholder) {
            TextView phNote = SafsataStyle.text(this,
                    ar ? "ملاحظة: لا يتوفر اسم مقروء لهذا الإعداد في القاموس الرسمي، لذا تم الحفاظ على المعرّف الأصلي كما هو دون اختلاق اسم."
                            : "Note: No readable name is available in the dictionary; the original ID is preserved without inventing a name.",
                    11.5f, p.sub, false);
            LinearLayout.LayoutParams pnLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pnLp.topMargin = dp(6);
            hdr.addView(phNote, pnLp);
        }

        // Actions row
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.topMargin = dp(10);
        hdr.addView(actions, acLp);

        TextView addParamBtn = SafsataStyle.primaryButton(this,
                ar ? "إضافة/تعديل معامل بـ ID" : "Edit Param by ID", dark,
                v -> showCustomParamDialog(cfg));
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        apLp.setMarginEnd(dp(6));
        actions.addView(addParamBtn, apLp);

        if (!activeParams.isEmpty()) {
            TextView revertCfgBtn = SafsataStyle.dangerButton(this,
                    ar ? "حذف تعديلات المجموعة" : "Revert Config", dark,
                    v -> confirmRevertConfig(cfg));
            LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rcLp.setMarginStart(dp(6));
            actions.addView(revertCfgBtn, rcLp);
        }

        // Parameters section
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.US);
        TextView pLbl = SafsataStyle.text(this,
                ar ? "المعاملات (اضغط على أي معامل لتعديل قيمته)" : "Parameters (tap any row to override)",
                11.5f, p.accent, true);
        pLbl.setPadding(dp(4), dp(14), dp(4), dp(6));
        contentContainer.addView(pLbl);

        if (cfg.params.isEmpty()) {
            contentContainer.addView(SafsataStyle.emptyState(this,
                    ar ? "لا توجد معاملات مسجلة في القاموس" : "No parameters listed in dictionary",
                    ar ? "يمكنك إضافة معامل يدوياً باستخدام زر «إضافة/تعديل معامل بـ ID»."
                            : "Use \"Edit Param by ID\" above to add a raw parameter override.",
                    dark));
            return;
        }

        for (ParamItem pi : cfg.params) {
            String curVal = activeParams.get(pi.id);
            boolean hitSearch = !q.isEmpty() && (pi.id.contains(q) || pi.name.toLowerCase(Locale.US).contains(q));
            contentContainer.addView(buildParamCard(cfg, pi, curVal, hitSearch));
        }

        // Show any extra overridden param IDs not listed in dictionary
        for (Map.Entry<String, String> e : activeParams.entrySet()) {
            if (cfg.findParam(e.getKey()) != null) continue;
            ParamItem extra = new ParamItem(e.getKey(), "", true);
            contentContainer.addView(buildParamCard(cfg, extra, e.getValue(), false));
        }
    }

    private View buildParamCard(final ConfigItem cfg, final ParamItem pi, final String currentOverride, boolean highlight) {
        boolean ar = isArabic();
        boolean overridden = currentOverride != null;

        LinearLayout card = SafsataStyle.card(this, dark);
        card.setPadding(dp(14), dp(11), dp(14), dp(11));
        if (overridden) {
            card.setBackground(SafsataStyle.roundedBg(
                    SafsataStyle.blend(p.card, p.accent, dark ? 0.14f : 0.08f),
                    dp(SafsataStyle.R_CARD), p.accent, SafsataStyle.strokePx(this)));
        } else if (highlight) {
            card.setBackground(SafsataStyle.roundedBg(
                    p.card, dp(SafsataStyle.R_CARD), SafsataStyle.withAlpha(p.accent, 0x88), SafsataStyle.strokePx(this)));
        }
        SafsataStyle.applyPressScale(card);

        String title = pi.name.isEmpty() ? ("Param ID: " + pi.id) : pi.name;
        TextView tvName = SafsataStyle.text(this, title, 13.5f, overridden ? p.accent : p.text, true);
        tvName.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvName.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        card.addView(tvName);

        String sub = "Param ID: " + pi.id
                + (pi.placeholder ? (ar ? "  ·  اسم بديل" : "  ·  placeholder") : "")
                + (overridden ? ("  ·  " + (ar ? "القيمة: " : "Override: ") + currentOverride) : (ar ? "  ·  افتراضي" : "  ·  default"));
        TextView tvSub = SafsataStyle.text(this, sub, 11.5f, overridden ? p.success : p.sub, overridden);
        tvSub.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvSub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(4);
        card.addView(tvSub, slp);

        card.setOnClickListener(v -> showEditOverrideDialog(cfg, pi.id, pi.name, currentOverride));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(7);
        card.setLayoutParams(lp);
        return card;
    }

    private void showCustomParamDialog(final ConfigItem cfg) {
        boolean ar = isArabic();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));

        final EditText pidIn = new EditText(this);
        pidIn.setSingleLine(true);
        pidIn.setHint(ar ? "Param ID (مثال: 0)" : "Param ID (e.g. 0)");
        box.addView(pidIn);

        new AlertDialog.Builder(this, SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "اختيار رقم المعامل" : "Enter Parameter ID")
                .setView(box)
                .setPositiveButton(ar ? "متابعة" : "Next", (d, w) -> {
                    String pid = pidIn.getText().toString().trim();
                    if (pid.isEmpty()) {
                        Toast.makeText(this, ar ? "أدخل رقم Param ID" : "Enter a Param ID", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    ParamItem known = cfg.findParam(pid);
                    showEditOverrideDialog(cfg, pid, known != null ? known.name : "", overrideStore.get(cfg.id, pid));
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void showEditOverrideDialog(final ConfigItem cfg, final String paramId, final String paramName, final String currentVal) {
        boolean ar = isArabic();
        if (overrideStore.isFileCorrupt()) {
            Toast.makeText(this,
                    ar ? "ملف mc_overrides.json الحالي غير صالح؛ أصلحه أو استعد النسخة الاحتياطية أولاً."
                            : "Current mc_overrides.json is invalid; restore backup or fix it first.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));

        TextView info = SafsataStyle.text(this,
                "Config " + cfg.id + (cfg.name.isEmpty() ? "" : (" (" + cfg.name + ")"))
                        + "\nParam " + paramId + (paramName == null || paramName.isEmpty() ? "" : (" (" + paramName + ")")),
                11.5f, p.sub, false);
        info.setTextDirection(View.TEXT_DIRECTION_LTR);
        info.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        box.addView(info);

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(ar ? "القيمة (true / false / رقم / نص)" : "Value (true / false / number / string)");
        if (currentVal != null) input.setText(currentVal);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(10);
        box.addView(input, ilp);

        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(10);
        box.addView(presets, plp);

        TextView btnTrue = SafsataStyle.chip(this, "true", "true".equalsIgnoreCase(currentVal), dark, v -> input.setText("true"));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginEnd(dp(6));
        presets.addView(btnTrue, tLp);

        TextView btnFalse = SafsataStyle.chip(this, "false", "false".equalsIgnoreCase(currentVal), dark, v -> input.setText("false"));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fLp.setMarginStart(dp(6));
        presets.addView(btnFalse, fLp);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "تعديل قيمة المعامل" : "Edit Parameter Override")
                .setView(box)
                .setPositiveButton(ar ? "حفظ (مع نسخة احتياطية)" : "Save (with Backup)", (d, w) -> {
                    final String val = input.getText().toString().trim();
                    if (val.isEmpty()) {
                        Toast.makeText(this, ar ? "القيمة فارغة" : "Value is empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    saveOverrideAsync(cfg.id, paramId, val);
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null);

        if (currentVal != null) {
            builder.setNeutralButton(ar ? "حذف التعديل" : "Remove", (d, w) -> removeOverrideAsync(cfg.id, paramId));
        }
        builder.show();
    }

    private void saveOverrideAsync(final String cid, final String pid, final String val) {
        final boolean ar = isArabic();
        ioExec.execute(() -> {
            overrideStore.set(cid, pid, val);
            boolean ok = overridesManager.saveOverrideStoreWithBackup(overrideStore);
            overridesLastModified = overridesManager.getOverrideLastModified();
            if (ok) {
                venista.app.trace.Trace.event("MC", "Saved override " + cid + ":" + pid + "=" + val);
            }
            runOnUiIfAlive(() -> {
                Toast.makeText(this,
                        ok ? (ar ? "تم الحفظ في mc_overrides.json (مع نسخة احتياطية)" : "Saved to mc_overrides.json (backed up)")
                                : (ar ? "تعذّر حفظ التعديل" : "Failed saving override"),
                        Toast.LENGTH_SHORT).show();
                applyFilter();
                render();
            });
        });
    }

    private void removeOverrideAsync(final String cid, final String pid) {
        final boolean ar = isArabic();
        ioExec.execute(() -> {
            overrideStore.remove(cid, pid);
            boolean ok = overridesManager.saveOverrideStoreWithBackup(overrideStore);
            overridesLastModified = overridesManager.getOverrideLastModified();
            runOnUiIfAlive(() -> {
                Toast.makeText(this,
                        ok ? (ar ? "تم حذف التعديل (مع حفظ نسخة احتياطية)" : "Override removed (backed up)")
                                : (ar ? "تعذّر حذف التعديل" : "Failed removing override"),
                        Toast.LENGTH_SHORT).show();
                applyFilter();
                render();
            });
        });
    }

    private void confirmRevertConfig(final ConfigItem cfg) {
        boolean ar = isArabic();
        SafsataStyle.confirm(this,
                ar ? "حذف تعديلات المجموعة؟" : "Revert config overrides?",
                ar ? ("سيتم حذف جميع التعديلات الخاصة بـ " + cfg.id + " بعد حفظ نسخة احتياطية من الملف.")
                        : ("Remove all overrides for config " + cfg.id + " after saving a backup?"),
                ar ? "حذف" : "Revert",
                true,
                () -> ioExec.execute(() -> {
                    overrideStore.removeConfig(cfg.id);
                    boolean ok = overridesManager.saveOverrideStoreWithBackup(overrideStore);
                    overridesLastModified = overridesManager.getOverrideLastModified();
                    runOnUiIfAlive(() -> {
                        Toast.makeText(this, ok ? Txt.s(R.string.ifl_mc_done) : "✗", Toast.LENGTH_SHORT).show();
                        applyFilter();
                        render();
                    });
                }));
    }

    private void confirmClearAllOverrides() {
        boolean ar = isArabic();
        SafsataStyle.confirm(this,
                ar ? "مسح جميع التعديلات؟" : "Clear all overrides?",
                ar ? "سيتم إنشاء نسخة احتياطية تلقائية في mc_overrides.ifl_backup.json قبل مسح الملف المحلي."
                        : "A backup will be saved to mc_overrides.ifl_backup.json before clearing local overrides.",
                ar ? "مسح مع نسخ احتياطي" : "Backup & Clear",
                true,
                () -> ioExec.execute(() -> {
                    boolean ok = overridesManager.clearOverridesWithBackup();
                    if (ok) {
                        overrideStore = new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, false, false);
                        overridesLastModified = 0L;
                    }
                    runOnUiIfAlive(() -> {
                        Toast.makeText(this,
                                ok ? (ar ? "تم المسح وحُفظت نسخة احتياطية" : "Cleared & backed up")
                                        : (ar ? "تعذّر إنشاء النسخة الاحتياطية؛ لم يُمسح الملف" : "Backup failed; file kept safe"),
                                Toast.LENGTH_LONG).show();
                        applyFilter();
                        render();
                    });
                }));
    }

    private void confirmRestoreBackup() {
        boolean ar = isArabic();
        SafsataStyle.confirm(this,
                ar ? "استعادة النسخة الاحتياطية؟" : "Restore overrides backup?",
                ar ? "سيتم استعادة mc_overrides.ifl_backup.json إلى mc_overrides.json."
                        : "Restore mc_overrides.ifl_backup.json to mc_overrides.json.",
                ar ? "استعادة" : "Restore",
                false,
                () -> ioExec.execute(() -> {
                    boolean ok = overridesManager.restoreOverridesBackup();
                    if (ok) {
                        overrideStore = overridesManager.loadOverrideStore();
                        overridesLastModified = overridesManager.getOverrideLastModified();
                    }
                    runOnUiIfAlive(() -> {
                        Toast.makeText(this, ok ? Txt.s(R.string.ifl_mc_done) : "✗", Toast.LENGTH_SHORT).show();
                        applyFilter();
                        render();
                    });
                }));
    }

    private String sourceLabel(String src, boolean ar) {
        if ("local".equals(src)) return ar ? "ملف محلي" : "Local";
        if ("debug_local".equals(src)) return ar ? "مسار تصحيح محلي" : "Debug Local";
        if ("bundled".equals(src)) return ar ? "النسخة المدمجة" : "Bundled";
        return ar ? "غير متوفر" : "None";
    }

    private String formatDate(long ts, boolean ar) {
        if (ts <= 0L) return ar ? "النسخة المدمجة" : "Bundled";
        return new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(new Date(ts));
    }

    private boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
