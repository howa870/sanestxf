package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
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
 * Focused Experiment Editor backed strictly by the local mc_overrides.json file and the active
 * id_name_mapping.json dictionary. Supports quick add/edit by ID, boolean flip, search, revert,
 * backup restore, and direct navigation to the full MetaConfig dictionary and import/export screen.
 */
public class ifl_a_experiment_editor extends Activity {
    private boolean dark;
    private SafsataStyle.Palette p;
    private OverridesManager overridesManager;

    private final ExecutorService ioExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "InstavionExpEditorIO");
        t.setDaemon(true);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private LinearLayout listContainer;
    private EditText filterInput;
    private String filterQuery = "";

    private volatile boolean loading = true;
    private volatile Map<String, ConfigItem> dictById = new HashMap<>();
    private volatile OverrideStore store = new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, false, false);
    private volatile long overridesLastMod;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(savedInstanceState);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        overridesManager = new OverridesManager(this);
        SafsataStyle.applySystemBars(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(p.bg);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(28));
        sv.addView(root);
        setContentView(sv);

        boolean ar = isArabic();
        root.addView(SafsataStyle.header(this,
                ar ? "محرر التجارب (Experiment Editor)" : "Experiment Editor",
                ar ? "إضافة وتعديل وحذف القيم التجريبية المحفوظة داخل mc_overrides.json فقط دون قيم وهمية."
                        : "Add, edit, toggle, and revert real local experiments stored in mc_overrides.json.",
                dark));

        // Filter bar
        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(12), 0, dp(10), 0);
        searchBox.setMinimumHeight(dp(42));
        searchBox.setBackground(SafsataStyle.roundedBg(
                p.card, dp(SafsataStyle.R_BTN_SM), p.stroke, SafsataStyle.strokePx(this)));

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.searchIcon(p.accent));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(17), dp(17));
        ilp.setMarginEnd(dp(10));
        searchBox.addView(icon, ilp);

        filterInput = new EditText(this);
        filterInput.setSingleLine(true);
        filterInput.setBackground(null);
        filterInput.setHint(ar ? "تصفية التجارب المعدّلة..." : "Filter modified experiments...");
        filterInput.setHintTextColor(p.sub);
        filterInput.setTextColor(p.text);
        filterInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        filterInput.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        filterInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                filterQuery = s == null ? "" : s.toString().trim().toLowerCase(Locale.US);
                render();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        searchBox.addView(filterInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(searchBox);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        render();
        loadAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
            return;
        }
        overridesManager = new OverridesManager(this);
        loadAsync();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        ioExec.shutdownNow();
        super.onDestroy();
    }

    private boolean isAlive() {
        return !isFinishing() && (Build.VERSION.SDK_INT < 17 || !isDestroyed());
    }

    private void runOnUiIfAlive(Runnable r) {
        mainHandler.post(() -> {
            if (isAlive()) r.run();
        });
    }

    private void loadAsync() {
        loading = true;
        runOnUiIfAlive(this::render);
        ioExec.execute(() -> {
            OverridesManager mgr = new OverridesManager(getApplicationContext());
            JSONArray rawMap = mgr.readEffectiveMappingArray();
            List<ConfigItem> list = mgr.loadMappingEntries(rawMap);
            Map<String, ConfigItem> map = new HashMap<>(list.size());
            for (ConfigItem c : list) map.put(c.id, c);

            OverrideStore s = mgr.loadOverrideStore();
            long ts = mgr.getOverrideLastModified();

            overridesManager = mgr;
            dictById = map;
            store = s;
            overridesLastMod = ts;
            loading = false;
            runOnUiIfAlive(this::render);
        });
    }

    private void render() {
        boolean ar = isArabic();
        listContainer.removeAllViews();

        // Top actions card
        LinearLayout topCard = SafsataStyle.card(this, dark);
        topCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(12);
        listContainer.addView(topCard, tlp);

        if (loading) {
            topCard.addView(SafsataStyle.text(this,
                    ar ? "جارٍ قراءة mc_overrides.json والقاموس..." : "Loading mc_overrides.json & dictionary...",
                    13f, p.text, true));
            return;
        }

        String stats = ar
                ? ("التجارب النشطة: " + store.getConfigCount() + " مجموعة  ·  " + store.getTotalParamCount()
                        + " معامل  ·  الصيغة: " + store.getFormatLabel())
                : ("Active: " + store.getConfigCount() + " configs  ·  " + store.getTotalParamCount()
                        + " params  ·  Format: " + store.getFormatLabel());
        topCard.addView(SafsataStyle.text(this, stats, 12f, p.text, true));

        TextView pathTv = SafsataStyle.text(this,
                (overridesManager.getOverrideFile() != null ? overridesManager.getOverrideFile().getAbsolutePath() : "files/mobileconfig/mc_overrides.json")
                        + (overridesLastMod > 0 ? ("\n" + (ar ? "آخر تعديل: " : "Updated: ") + formatDate(overridesLastMod)) : ""),
                11f, p.sub, false);
        pathTv.setTextDirection(View.TEXT_DIRECTION_LTR);
        pathTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(4);
        topCard.addView(pathTv, plp);

        if (store.isFileCorrupt()) {
            TextView warn = SafsataStyle.text(this,
                    ar ? "تحذير: ملف mc_overrides.json الحالي غير صالح؛ تم منع التعديل لحمايته."
                            : "Warning: current mc_overrides.json is invalid JSON; editing is locked to protect it.",
                    11.5f, p.danger, true);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp.topMargin = dp(6);
            topCard.addView(warn, wlp);
        }

        topCard.addView(primaryBtn(ar ? "إضافة / تعديل تجربة بـ ID" : "Add / Edit Experiment by ID",
                v -> showAddExperimentDialog()));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(8);
        topCard.addView(row, rlp);

        TextView btnDict = SafsataStyle.secondaryButton(this,
                ar ? "تصفح القاموس الكامل" : "Browse Dictionary", dark,
                v -> startActivity(new Intent(this, ifl_a_mc_browser.class)));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dLp.setMarginEnd(dp(6));
        row.addView(btnDict, dLp);

        TextView btnFiles = SafsataStyle.secondaryButton(this,
                ar ? "استيراد / تصدير" : "Import / Export", dark,
                v -> startActivity(new Intent(this, ifl_a_config_files.class)));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fLp.setMarginStart(dp(6));
        row.addView(btnFiles, fLp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(8);
        topCard.addView(row2, r2lp);

        File backup = overridesManager.getOverrideBackupFile();
        if (backup != null && backup.isFile()) {
            TextView btnRestore = SafsataStyle.secondaryButton(this,
                    ar ? "استعادة النسخة" : "Restore Backup", dark,
                    v -> confirmRestore());
            LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rbLp.setMarginEnd(dp(6));
            row2.addView(btnRestore, rbLp);
        }

        if (store.getTotalParamCount() > 0 || store.isFileExists()) {
            TextView btnClear = SafsataStyle.dangerButton(this,
                    ar ? "مسح الكل (مع نسخة)" : "Clear All (Backup)", dark,
                    v -> confirmClearAll());
            LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (backup != null && backup.isFile()) clLp.setMarginStart(dp(6));
            row2.addView(btnClear, clLp);
        }

        topCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restart), v -> confirmRestart()));

        // Active overrides list
        List<String> configIds = store.getConfigIds();
        if (configIds.isEmpty()) {
            LinearLayout empty = SafsataStyle.emptyState(this,
                    ar ? "لا توجد تجارب معدّلة حالياً" : "No overridden experiments",
                    ar ? "اضغط «إضافة / تعديل تجربة بـ ID» أو تصفح القاموس الكامل لتعديل أي قيمة حقيقية."
                            : "Tap \"Add / Edit Experiment by ID\" or open the dictionary to modify real values.",
                    dark);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = dp(14);
            listContainer.addView(empty, elp);
            return;
        }

        int shown = 0;
        for (String cid : configIds) {
            ConfigItem cfg = dictById.get(cid);
            String cname = cfg != null ? cfg.name : "";
            Map<String, String> params = store.getConfigParams(cid);
            for (Map.Entry<String, String> pe : params.entrySet()) {
                String pid = pe.getKey();
                String val = pe.getValue();
                ParamItem pi = cfg != null ? cfg.findParam(pid) : null;
                String pname = pi != null ? pi.name : "";

                if (!filterQuery.isEmpty()) {
                    String hay = (cid + " " + cname + " " + pid + " " + pname + " " + val).toLowerCase(Locale.US);
                    if (!hay.contains(filterQuery)) continue;
                }
                listContainer.addView(buildExperimentCard(cid, cname, pid, pname, val));
                shown++;
            }
        }

        if (shown == 0) {
            LinearLayout empty = SafsataStyle.emptyState(this,
                    ar ? "لا توجد نتائج مطابقة للتصفية" : "No matching experiments",
                    ar ? "غيّر كلمة البحث لعرض جميع التجارب المحفوظة." : "Change your filter to view all overrides.",
                    dark);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = dp(12);
            listContainer.addView(empty, elp);
        }
    }

    private View buildExperimentCard(final String cid, final String cname,
                                     final String pid, final String pname, final String val) {
        boolean ar = isArabic();
        boolean isBool = "true".equalsIgnoreCase(val) || "false".equalsIgnoreCase(val);

        LinearLayout card = SafsataStyle.card(this, dark);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        String head = (cname == null || cname.isEmpty()) ? ("Config ID: " + cid) : cname;
        TextView tvHead = SafsataStyle.text(this, head, 13.5f, p.text, true);
        tvHead.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvHead.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        tvHead.setMaxLines(2);
        tvHead.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(tvHead);

        String sub = (pname == null || pname.isEmpty() ? ("Param " + pid) : pname)
                + "  (" + cid + ":" + pid + ")";
        TextView tvSub = SafsataStyle.text(this, sub, 11.5f, p.sub, false);
        tvSub.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvSub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(3);
        card.addView(tvSub, slp);

        TextView tvVal = SafsataStyle.text(this,
                (ar ? "القيمة الحالية: " : "Current value: ") + val,
                12.5f, p.accent, true);
        tvVal.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvVal.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(5);
        card.addView(tvVal, vlp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(9);
        card.addView(actions, alp);

        if (isBool) {
            final String flipped = "true".equalsIgnoreCase(val) ? "false" : "true";
            TextView flipBtn = SafsataStyle.chip(this,
                    (ar ? "قلب → " : "Flip → ") + flipped, true, dark,
                    v -> saveOverrideAsync(cid, pid, flipped));
            LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            flLp.setMarginEnd(dp(6));
            actions.addView(flipBtn, flLp);
        }

        TextView editBtn = SafsataStyle.secondaryButton(this, ar ? "تعديل" : "Edit", dark,
                v -> showEditDialog(cid, cname, pid, pname, val));
        editBtn.setMinHeight(dp(36));
        LinearLayout.LayoutParams elLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        elLp.setMarginEnd(dp(6));
        actions.addView(editBtn, elLp);

        TextView delBtn = SafsataStyle.dangerButton(this, ar ? "حذف" : "Delete", dark,
                v -> removeOverrideAsync(cid, pid));
        delBtn.setMinHeight(dp(36));
        actions.addView(delBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        card.setLayoutParams(clp);
        return card;
    }

    private void showAddExperimentDialog() {
        boolean ar = isArabic();
        if (store.isFileCorrupt()) {
            Toast.makeText(this,
                    ar ? "ملف mc_overrides.json غير صالح؛ استعد النسخة الاحتياطية أولاً."
                            : "Current mc_overrides.json is invalid JSON; restore backup first.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));

        final EditText cidIn = new EditText(this);
        cidIn.setSingleLine(true);
        cidIn.setHint(ar ? "Config ID (مثال: 23355)" : "Config ID (e.g. 23355)");
        box.addView(cidIn);

        final EditText pidIn = new EditText(this);
        pidIn.setSingleLine(true);
        pidIn.setHint(ar ? "Param ID (مثال: 0)" : "Param ID (e.g. 0)");
        box.addView(pidIn);

        final TextView preview = SafsataStyle.text(this, "", 11f, p.sub, false);
        preview.setTextDirection(View.TEXT_DIRECTION_LTR);
        preview.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prevLp.topMargin = dp(4);
        box.addView(preview, prevLp);

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                String cId = cidIn.getText().toString().trim();
                String pId = pidIn.getText().toString().trim();
                ConfigItem cfg = dictById.get(cId);
                if (cfg == null) {
                    preview.setText(cId.isEmpty() ? "" : (ar ? "غير موجود بالقاموس (سيُحفظ بالمعرّف الأصلي)" : "Not in dictionary (raw ID preserved)"));
                } else {
                    ParamItem pi = cfg.findParam(pId);
                    preview.setText(cfg.name + (pi != null ? ("  /  " + pi.name) : ""));
                }
            }
            @Override public void afterTextChanged(Editable s) { }
        };
        cidIn.addTextChangedListener(watcher);
        pidIn.addTextChangedListener(watcher);

        final EditText valIn = new EditText(this);
        valIn.setSingleLine(true);
        valIn.setHint(ar ? "القيمة (true / false / رقم / نص)" : "Value (true / false / number / string)");
        box.addView(valIn);

        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(8);
        box.addView(presets, plp);

        TextView btnTrue = SafsataStyle.chip(this, "true", false, dark, v -> valIn.setText("true"));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginEnd(dp(6));
        presets.addView(btnTrue, tLp);

        TextView btnFalse = SafsataStyle.chip(this, "false", false, dark, v -> valIn.setText("false"));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fLp.setMarginStart(dp(6));
        presets.addView(btnFalse, fLp);

        new AlertDialog.Builder(this, SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "إضافة / تعديل تجربة" : "Add / Edit Experiment")
                .setView(box)
                .setPositiveButton(ar ? "حفظ" : "Save", (d, w) -> {
                    String cid = cidIn.getText().toString().trim();
                    String pid = pidIn.getText().toString().trim();
                    String val = valIn.getText().toString().trim();
                    if (cid.isEmpty() || pid.isEmpty() || val.isEmpty()) {
                        Toast.makeText(this,
                                ar ? "يرجى إدخال Config ID و Param ID والقيمة" : "Enter Config ID, Param ID, and value",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    saveOverrideAsync(cid, pid, val);
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void showEditDialog(final String cid, final String cname,
                                final String pid, final String pname, final String currentVal) {
        boolean ar = isArabic();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));

        TextView info = SafsataStyle.text(this,
                cid + (cname == null || cname.isEmpty() ? "" : (" · " + cname))
                        + "\n" + pid + (pname == null || pname.isEmpty() ? "" : (" · " + pname)),
                11.5f, p.sub, false);
        info.setTextDirection(View.TEXT_DIRECTION_LTR);
        info.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        box.addView(info);

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(currentVal == null ? "" : currentVal);
        box.addView(input);

        new AlertDialog.Builder(this, SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "تعديل قيمة التجربة" : "Edit Experiment Value")
                .setView(box)
                .setPositiveButton(ar ? "حفظ" : "Save", (d, w) -> {
                    String next = input.getText().toString().trim();
                    if (next.isEmpty()) {
                        Toast.makeText(this, ar ? "القيمة فارغة" : "Value is empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    saveOverrideAsync(cid, pid, next);
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void saveOverrideAsync(final String cid, final String pid, final String val) {
        final boolean ar = isArabic();
        ioExec.execute(() -> {
            store.set(cid, pid, val);
            boolean ok = overridesManager.saveOverrideStoreWithBackup(store);
            overridesLastMod = overridesManager.getOverrideLastModified();
            if (ok) venista.app.trace.Trace.event("EXP", "Saved " + cid + ":" + pid + "=" + val);
            runOnUiIfAlive(() -> {
                Toast.makeText(this,
                        ok ? (ar ? "تم الحفظ في mc_overrides.json" : "Saved to mc_overrides.json")
                                : (ar ? "فشل الحفظ" : "Save failed"),
                        Toast.LENGTH_SHORT).show();
                render();
            });
        });
    }

    private void removeOverrideAsync(final String cid, final String pid) {
        final boolean ar = isArabic();
        ioExec.execute(() -> {
            store.remove(cid, pid);
            boolean ok = overridesManager.saveOverrideStoreWithBackup(store);
            overridesLastMod = overridesManager.getOverrideLastModified();
            runOnUiIfAlive(() -> {
                Toast.makeText(this,
                        ok ? (ar ? "تم حذف التجربة (مع حفظ نسخة احتياطية)" : "Deleted (backed up)")
                                : (ar ? "فشل الحذف" : "Delete failed"),
                        Toast.LENGTH_SHORT).show();
                render();
            });
        });
    }

    private void confirmClearAll() {
        boolean ar = isArabic();
        SafsataStyle.confirm(this,
                ar ? "مسح كل التجارب؟" : "Clear all experiments?",
                ar ? "سيُحفظ mc_overrides.ifl_backup.json تلقائياً قبل المسح."
                        : "A backup will be saved to mc_overrides.ifl_backup.json before clearing.",
                ar ? "مسح مع نسخ" : "Backup & Clear",
                true,
                () -> ioExec.execute(() -> {
                    boolean ok = overridesManager.clearOverridesWithBackup();
                    if (ok) {
                        store = new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, false, false);
                        overridesLastMod = 0L;
                    }
                    runOnUiIfAlive(() -> {
                        Toast.makeText(this, ok ? Txt.s(R.string.ifl_mc_done) : "✗", Toast.LENGTH_SHORT).show();
                        render();
                    });
                }));
    }

    private void confirmRestore() {
        boolean ar = isArabic();
        SafsataStyle.confirm(this,
                ar ? "استعادة النسخة الاحتياطية؟" : "Restore backup?",
                ar ? "استعادة mc_overrides.ifl_backup.json إلى mc_overrides.json."
                        : "Restore mc_overrides.ifl_backup.json to mc_overrides.json.",
                ar ? "استعادة" : "Restore",
                false,
                () -> ioExec.execute(() -> {
                    boolean ok = overridesManager.restoreOverridesBackup();
                    if (ok) {
                        store = overridesManager.loadOverrideStore();
                        overridesLastMod = overridesManager.getOverrideLastModified();
                    }
                    runOnUiIfAlive(() -> {
                        Toast.makeText(this, ok ? Txt.s(R.string.ifl_mc_done) : "✗", Toast.LENGTH_SHORT).show();
                        render();
                    });
                }));
    }

    private void confirmRestart() {
        SafsataStyle.confirm(this,
                Txt.s(R.string.ifl_mc_restart),
                Txt.s(R.string.ifl_mc_restart_q),
                Txt.s(R.string.ifl_mc_restart),
                false,
                () -> {
                    Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(i);
                    }
                    finishAffinity();
                    android.os.Process.killProcess(android.os.Process.myPid());
                });
    }

    private TextView primaryBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.primaryButton(this, label, dark, click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView secondaryBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.secondaryButton(this, label, dark, click);
        t.setMinHeight(dp(40));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private String formatDate(long ts) {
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
