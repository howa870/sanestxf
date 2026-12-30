package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import venista.app.AppEnv;
import venista.app.R;
import venista.app.features.Features;
import venista.app.managers.OverridesManager;
import venista.app.ota.IflEnvironment;
import venista.app.ui.InfoSheet;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;
import venista.app.utils.AppHomeSheet;

/**
 * Developer Mode & Instagram MetaConfig console.
 * Works both WITH and WITHOUT id_name_mapping.json:
 * - Launches Instagram's native MetaConfig / Feature Flags screen (via AppHomeSheet + DevHolder).
 * - Displays live patch/session/file status without reading cookies, tokens, or passwords.
 * - Searches, inspects, adds, edits, and deletes real entries in files/mobileconfig/mc_overrides.json.
 * - Exports and imports real id_name_mapping.json files (validated against OverridesManager schema).
 * - Preserves Instagram's official MobileConfig sync and all backup/restore/restart actions.
 */
public class ifl_a_metaconfig extends Activity {
    private static final int REQ_IMPORT_OVERRIDES = 7301;
    private static final int REQ_IMPORT_MAPPING = 7302;
    private static final int MAX_FILE_BYTES = 20 * 1024 * 1024;
    private static final int MAX_VISIBLE_ROWS = 80;

    private LinearLayout list;
    private LinearLayout browserResults;
    private TextView browserCount;
    private EditText searchInput;
    private boolean dark;
    private SafsataStyle.Palette p;
    private OverridesManager overridesManager;

    private Object overridesRoot;
    private JSONObject parsedMapping;
    private List<FlagRow> cachedOverrides = new ArrayList<>();
    private List<FlagRow> cachedMapping = new ArrayList<>();
    private String lastQuery = "";

    private static final class FlagRow {
        final String configId;
        final String paramId;
        final String keyPath;
        final String flagName;
        final String paramName;
        final Object value;
        final boolean isOverride;
        final boolean flatKey;

        FlagRow(String configId, String paramId, String keyPath, String flagName,
                String paramName, Object value, boolean isOverride, boolean flatKey) {
            this.configId = configId;
            this.paramId = paramId;
            this.keyPath = keyPath;
            this.flagName = flagName == null ? "" : flagName;
            this.paramName = paramName == null ? "" : paramName;
            this.value = value;
            this.isOverride = isOverride;
            this.flatKey = flatKey;
        }
    }

    private File dir() { return new File(getFilesDir(), "mobileconfig"); }
    private File file() { return new File(dir(), "mc_overrides.json"); }
    private File backup() { return new File(dir(), "mc_overrides.ifl_backup.json"); }
    private File mappingFile() { return new File(dir(), "id_name_mapping.json"); }
    private File mappingBackup() { return new File(dir(), "id_name_mapping.ifl_backup.json"); }

    @Override protected void onCreate(Bundle b) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(b);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        overridesManager = new OverridesManager(this);
        SafsataStyle.applySystemBars(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(p.bg);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(list, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(28));
        sv.addView(list);
        setContentView(sv);
        reloadAndRender();
    }

    @Override protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private void reloadData() {
        overridesRoot = file().isFile() ? readJson(file()) : null;
        parsedMapping = null;
        cachedOverrides = new ArrayList<>();
        cachedMapping = new ArrayList<>();

        if (mappingFile().isFile()) {
            Object rawMap = readJson(mappingFile());
            if (rawMap instanceof JSONArray) {
                parsedMapping = overridesManager.parseMappingFile((JSONArray) rawMap);
            }
        }

        if (overridesRoot instanceof JSONObject) {
            collectOverrides((JSONObject) overridesRoot);
        }
        if (parsedMapping != null) {
            collectMapping(parsedMapping);
        }
    }

    private void collectOverrides(JSONObject root) {
        List<String> keys = sortedKeys(root);
        for (String key : keys) {
            Object node = root.opt(key);
            if (node instanceof JSONObject) {
                JSONObject inner = (JSONObject) node;
                List<String> subKeys = sortedKeys(inner);
                for (String subKey : subKeys) {
                    Object v = inner.opt(subKey);
                    String[] names = lookupNames(key, subKey);
                    cachedOverrides.add(new FlagRow(key, subKey, key + ":" + subKey,
                            names[0], names[1], v, true, false));
                }
            } else {
                String cfg = key;
                String prm = "";
                int sep = key.indexOf(':');
                if (sep > 0) {
                    cfg = key.substring(0, sep);
                    prm = key.substring(sep + 1);
                }
                String[] names = lookupNames(cfg, prm);
                cachedOverrides.add(new FlagRow(cfg, prm, key, names[0], names[1], node, true, true));
            }
        }
    }

    private void collectMapping(JSONObject map) {
        List<String> flagIds = sortedKeys(map);
        for (String flagId : flagIds) {
            JSONObject entry = map.optJSONObject(flagId);
            if (entry == null) continue;
            String fName = entry.optString("name", "");
            JSONObject subs = entry.optJSONObject("subs");
            if (subs != null && subs.length() > 0) {
                for (String subId : sortedKeys(subs)) {
                    String sName = subs.optString(subId, "");
                    cachedMapping.add(new FlagRow(flagId, subId, flagId + ":" + subId,
                            fName, sName, null, false, false));
                }
            } else {
                cachedMapping.add(new FlagRow(flagId, "", flagId, fName, "", null, false, false));
            }
        }
    }

    private String[] lookupNames(String configId, String paramId) {
        if (parsedMapping == null || configId == null) return new String[]{"", ""};
        JSONObject entry = parsedMapping.optJSONObject(configId);
        if (entry == null) return new String[]{"", ""};
        String fName = entry.optString("name", "");
        String pName = "";
        if (paramId != null && !paramId.isEmpty()) {
            JSONObject subs = entry.optJSONObject("subs");
            if (subs != null) pName = subs.optString(paramId, "");
        }
        return new String[]{fName, pName};
    }

    private void reloadAndRender() {
        reloadData();
        render();
    }

    private void render() {
        boolean ar = isArabic();
        list.removeAllViews();
        list.addView(SafsataStyle.header(this,
                ar ? "وضع المطوّر و MetaConfig" : "Developer Mode & MetaConfig",
                Txt.s(R.string.ifl_mc_desc), dark));

        // 1. Live Status Card
        File f = file();
        File mf = mappingFile();
        boolean unlockPatch = AppEnv.isPatchApplied("unlock_developer_options");
        boolean empPatch = AppEnv.isPatchApplied("employee_mode");
        boolean empEnabled = Features.get(this, Features.EMPLOYEE);
        boolean devBound = isDevHolderBound();

        LinearLayout status = card(ar ? "الحالة الفعلية" : "Live Status");
        row(status, "unlock_developer_options", patchLabel(unlockPatch, ar));
        row(status, "employee_mode", patchLabel(empPatch, ar) + (empEnabled ? (ar ? " • مفعّل" : " • ON") : (ar ? " • متوقف" : " • OFF")));
        row(status, ar ? "جلسة Instagram الأصلية" : "Native IG Session",
                devBound ? (ar ? "متصلة (DevHolder)" : "Bound (DevHolder)") : (ar ? "غير مربوطة بعد" : "Not bound yet"));
        row(status, "mc_overrides.json",
                f.isFile() ? (cachedOverrides.size() + (ar ? " قيمة" : " entries")) : Txt.s(R.string.ifl_mc_none));
        row(status, "id_name_mapping.json",
                mf.isFile()
                        ? ((parsedMapping == null ? 0 : parsedMapping.length()) + (ar ? " عنصر (" : " flags (") + formatBytes(mf.length()) + ")")
                        : (ar ? "غير متوفر بعد" : "Not available yet"));

        TextView note = SafsataStyle.text(this,
                ar ? "دون Mapping تظل شاشة MobileConfig الأصلية، وتحديثات خوادم Instagram الرسمية، والبحث/التعديل بالمعرفات الرقمية، والاستيراد/التصدير تعمل بشكل كامل."
                        : "Without a mapping file, Instagram's native MetaConfig screen, official server updates, numeric ID search/editing, and import/export remain fully functional.",
                11.5f, p.sub, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.topMargin = dp(10);
        status.addView(note, noteLp);

        // 2. Native Developer Tools Card
        LinearLayout nativeCard = card(ar ? "أدوات المطوّر الأصلية" : "Native Developer Tools");
        nativeCard.addView(primaryBtn(
                ar ? "فتح MobileConfig / Feature Flags الأصلي" : "Open Native MetaConfig / Feature Flags",
                v -> launchNativeDeveloperOptions()));

        LinearLayout empRow = new LinearLayout(this);
        empRow.setOrientation(LinearLayout.HORIZONTAL);
        empRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams empLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        empLp.topMargin = dp(12);
        LinearLayout empText = new LinearLayout(this);
        empText.setOrientation(LinearLayout.VERTICAL);
        empText.addView(SafsataStyle.text(this,
                ar ? "وضع الموظف المحلي (is_employee)" : "Local Employee Mode (is_employee)",
                13.5f, p.text, true));
        empText.addView(SafsataStyle.text(this,
                ar ? "يُظهر خيارات المطوّر داخل Instagram والقائمة السريعة عند التفعيل"
                        : "Exposes developer shortcut & local is_employee reads when patched",
                11.5f, p.sub, false));
        empRow.addView(empText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch empSwitch = new Switch(this);
        empSwitch.setChecked(empEnabled);
        empSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Features.set(ifl_a_metaconfig.this, Features.EMPLOYEE, isChecked);
            Toast.makeText(ifl_a_metaconfig.this,
                    Txt.s(isChecked ? R.string.ifl_employee_on : R.string.ifl_employee_off),
                    Toast.LENGTH_LONG).show();
            render();
        });
        empRow.addView(empSwitch);
        nativeCard.addView(empRow, empLp);

        // 3. Interactive Flag Browser & Search Card
        LinearLayout browserCard = card(ar ? "استعراض والبحث في Flags" : "Browse & Search Flags");
        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setHint(parsedMapping != null
                ? (ar ? "ابحث بالاسم أو Config ID أو Param ID أو القيمة..." : "Search name, config ID, param ID, or value...")
                : (ar ? "ابحث بـ Config ID أو Param ID أو القيمة..." : "Search config ID, param ID, or value..."));
        searchInput.setTextColor(p.text);
        searchInput.setHintTextColor(p.sub);
        searchInput.setTextSize(13.5f);
        searchInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        searchInput.setBackground(SafsataStyle.surfaceBg(this, dark, 12));
        searchInput.setText(lastQuery);
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.topMargin = dp(10);
        browserCard.addView(searchInput, searchLp);

        browserCard.addView(secondaryBtn(
                ar ? "إضافة قيمة (Override) يدوياً" : "Add Override Manually",
                v -> showAddOverrideDialog()));

        browserCount = SafsataStyle.text(this, "", 11.5f, p.sub, false);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countLp.topMargin = dp(8);
        browserCard.addView(browserCount, countLp);

        browserResults = new LinearLayout(this);
        browserResults.setOrientation(LinearLayout.VERTICAL);
        browserCard.addView(browserResults);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                lastQuery = s == null ? "" : s.toString();
                refreshBrowser(lastQuery);
            }
        });
        refreshBrowser(lastQuery);

        // 4. Overrides File Actions Card
        LinearLayout acts = card(ar ? "ملف التعديلات (mc_overrides.json)" : "Overrides File (mc_overrides.json)");
        acts.addView(primaryBtn(Txt.s(R.string.ifl_mc_import), v -> openDocument(REQ_IMPORT_OVERRIDES)));
        if (f.isFile()) {
            acts.addView(secondaryBtn(Txt.s(R.string.ifl_mc_view), v -> viewOverridesRaw()));
            acts.addView(secondaryBtn(Txt.s(R.string.ifl_mc_export), v ->
                    exportFileToDownloads(f, "mc_overrides_" + timestamp() + ".json")));
            acts.addView(dangerBtn(Txt.s(R.string.ifl_mc_remove), v -> confirm(Txt.s(R.string.ifl_mc_remove), () -> {
                copy(f, backup());
                done(f.delete(), true);
            })));
        }
        if (backup().isFile()) {
            acts.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restore),
                    v -> confirm(Txt.s(R.string.ifl_mc_restore), () -> done(copy(backup(), f), true))));
        }

        // 5. Mapping File Actions Card
        LinearLayout mapCard = card(ar ? "ملف الأسماء (id_name_mapping.json)" : "Name Mapping (id_name_mapping.json)");
        mapCard.addView(SafsataStyle.text(this,
                ar ? "لا يُستخدم أي Mapping من إصدار مختلف. يمكنك تصدير الملف الحقيقي بعد تنزيله من Instagram أو استيراد ملف متوافق يدوياً."
                        : "Never uses a mapping from a different version. Export Instagram's real downloaded mapping or import a verified matching file.",
                11.5f, p.sub, false));
        mapCard.addView(primaryBtn(
                ar ? "استيراد Mapping (JSON)" : "Import Mapping (JSON)",
                v -> openDocument(REQ_IMPORT_MAPPING)));
        if (mf.isFile()) {
            String exportName = safeIgVersionFileName() + ".json";
            mapCard.addView(secondaryBtn(
                    (ar ? "تصدير Mapping (" : "Export Mapping (") + exportName + ")",
                    v -> exportFileToDownloads(mf, exportName)));
            mapCard.addView(dangerBtn(
                    ar ? "إزالة ملف Mapping المحلي" : "Remove Local Mapping",
                    v -> confirm(ar ? "إزالة ملف Mapping" : "Remove Mapping", () -> {
                        copy(mf, mappingBackup());
                        done(mf.delete(), false);
                    })));
        }
        if (mappingBackup().isFile()) {
            mapCard.addView(secondaryBtn(
                    ar ? "استعادة نسخة Mapping الاحتياطية" : "Restore Mapping Backup",
                    v -> confirm(ar ? "استعادة نسخة Mapping" : "Restore Mapping", () -> done(copy(mappingBackup(), mf), false))));
        }

        // 6. Restart Card
        LinearLayout restartCard = card(ar ? "تطبيق التغييرات" : "Apply Changes");
        restartCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restart), v -> restart()));
    }

    private void refreshBrowser(String rawQuery) {
        if (browserResults == null || browserCount == null) return;
        boolean ar = isArabic();
        String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        browserResults.removeAllViews();

        List<FlagRow> matches = new ArrayList<>();
        for (FlagRow r : cachedOverrides) {
            if (matchesQuery(r, q)) matches.add(r);
        }
        // When user searches with a valid real mapping, also show non-overridden real mapping entries.
        if (!q.isEmpty() && !cachedMapping.isEmpty()) {
            for (FlagRow m : cachedMapping) {
                if (matches.size() >= MAX_VISIBLE_ROWS) break;
                if (!matchesQuery(m, q)) continue;
                boolean already = false;
                for (FlagRow o : matches) {
                    if (o.configId.equals(m.configId) && o.paramId.equals(m.paramId)) {
                        already = true;
                        break;
                    }
                }
                if (!already) matches.add(m);
            }
        }

        if (matches.isEmpty()) {
            if (cachedOverrides.isEmpty() && cachedMapping.isEmpty()) {
                browserCount.setText(ar
                        ? "لا توجد تعديلات أو ملف Mapping بعد. يمكنك استخدام شاشة MobileConfig الأصلية أو إضافة/استيراد mc_overrides.json."
                        : "No overrides or mapping loaded yet. Use Instagram's native MetaConfig screen or import/add mc_overrides.json.");
            } else if (q.isEmpty() && cachedOverrides.isEmpty()) {
                browserCount.setText(ar
                        ? "تم تحميل Mapping (" + cachedMapping.size() + " عنصر). اكتب للبحث عن أي اسم أو Config ID."
                        : "Mapping loaded (" + cachedMapping.size() + " items). Type to search by name or config ID.");
            } else {
                browserCount.setText(ar ? "لا توجد نتائج مطابقة للبحث." : "No matching flags found.");
            }
            return;
        }

        int shown = Math.min(matches.size(), MAX_VISIBLE_ROWS);
        browserCount.setText(ar
                ? "عرض " + shown + " من أصل " + matches.size() + " نتيجة"
                : "Showing " + shown + " of " + matches.size() + " results");

        for (int i = 0; i < shown; i++) {
            final FlagRow item = matches.get(i);
            browserResults.addView(buildFlagRowView(item, ar));
        }
    }

    private View buildFlagRowView(final FlagRow item, boolean ar) {
        LinearLayout rowBox = new LinearLayout(this);
        rowBox.setOrientation(LinearLayout.VERTICAL);
        rowBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        rowBox.setBackground(SafsataStyle.surfaceBg(this, dark, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        rowBox.setLayoutParams(lp);

        String title;
        if (!item.flagName.isEmpty() || !item.paramName.isEmpty()) {
            title = item.flagName + (item.paramName.isEmpty() ? "" : " › " + item.paramName);
        } else {
            title = item.keyPath;
        }
        TextView tvTitle = SafsataStyle.text(this, title, 12.5f, p.text, true);
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        rowBox.addView(tvTitle);

        String meta = "ID: " + item.keyPath + "  •  "
                + (item.isOverride
                ? ((ar ? "القيمة: " : "Value: ") + String.valueOf(item.value))
                : (ar ? "من Mapping (غير معدّل محلياً)" : "From mapping (not overridden)"));
        TextView tvMeta = SafsataStyle.text(this, meta, 11.5f, item.isOverride ? p.accent : p.sub, false);
        rowBox.addView(tvMeta);

        rowBox.setOnClickListener(v -> showEditOverrideDialog(item));
        return rowBox;
    }

    private boolean matchesQuery(FlagRow r, String q) {
        if (q.isEmpty()) return true;
        return r.configId.toLowerCase(Locale.ROOT).contains(q)
                || r.paramId.toLowerCase(Locale.ROOT).contains(q)
                || r.keyPath.toLowerCase(Locale.ROOT).contains(q)
                || r.flagName.toLowerCase(Locale.ROOT).contains(q)
                || r.paramName.toLowerCase(Locale.ROOT).contains(q)
                || (r.isOverride && String.valueOf(r.value).toLowerCase(Locale.ROOT).contains(q));
    }

    private void showAddOverrideDialog() {
        boolean ar = isArabic();
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(12), dp(20), dp(4));

        final EditText etConfig = new EditText(this);
        etConfig.setHint(ar ? "Config ID (رقم حقيقي)" : "Config ID (real numeric ID)");
        etConfig.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(etConfig);

        final EditText etParam = new EditText(this);
        etParam.setHint(ar ? "Param ID (اختياري لمفاتيح مسطّحة)" : "Param ID (optional for flat keys)");
        etParam.setInputType(InputType.TYPE_CLASS_NUMBER);
        form.addView(etParam);

        final EditText etVal = new EditText(this);
        etVal.setHint(ar ? "القيمة (true / false / رقم / نص)" : "Value (true / false / number / string)");
        form.addView(etVal);

        new AlertDialog.Builder(this, SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "إضافة قيمة إلى mc_overrides.json" : "Add Override to mc_overrides.json")
                .setView(form)
                .setPositiveButton(ar ? "حفظ" : "Save", (d, w) -> {
                    String cfg = etConfig.getText().toString().trim();
                    String prm = etParam.getText().toString().trim();
                    String valRaw = etVal.getText().toString().trim();
                    if (cfg.isEmpty() || valRaw.isEmpty()) {
                        Toast.makeText(this, ar ? "أدخل Config ID والقيمة" : "Enter config ID and value", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    saveOverrideValue(cfg, prm, false, parseTypedValue(valRaw));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showEditOverrideDialog(final FlagRow item) {
        boolean ar = isArabic();
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(12), dp(20), dp(4));

        String headerText = "ID: " + item.keyPath
                + (item.flagName.isEmpty() ? "" : "\n" + item.flagName)
                + (item.paramName.isEmpty() ? "" : " › " + item.paramName);
        form.addView(SafsataStyle.text(this, headerText, 12f, p.sub, false));

        final EditText etVal = new EditText(this);
        etVal.setHint(ar ? "القيمة (true / false / رقم / نص)" : "Value (true / false / number / string)");
        if (item.isOverride && item.value != null) {
            etVal.setText(String.valueOf(item.value));
        }
        form.addView(etVal);

        AlertDialog.Builder b = new AlertDialog.Builder(this, SafsataStyle.dialogTheme(this))
                .setTitle(item.isOverride ? (ar ? "تعديل القيمة" : "Edit Override") : (ar ? "تعيين Override" : "Set Override"))
                .setView(form)
                .setPositiveButton(ar ? "حفظ" : "Save", (d, w) -> {
                    String valRaw = etVal.getText().toString().trim();
                    if (valRaw.isEmpty()) return;
                    saveOverrideValue(item.configId, item.paramId, item.flatKey, parseTypedValue(valRaw));
                })
                .setNegativeButton(android.R.string.cancel, null);
        if (item.isOverride) {
            b.setNeutralButton(ar ? "حذف التعديل" : "Delete", (d, w) -> deleteOverride(item));
        }
        b.show();
    }

    private Object parseTypedValue(String raw) {
        if ("true".equalsIgnoreCase(raw)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(raw)) return Boolean.FALSE;
        try {
            if (raw.contains(".")) return Double.parseDouble(raw);
            return Long.parseLong(raw);
        } catch (NumberFormatException ignored) {
            return raw;
        }
    }

    private void saveOverrideValue(String configId, String paramId, boolean flatKey, Object value) {
        try {
            JSONObject root = (overridesRoot instanceof JSONObject)
                    ? new JSONObject(overridesRoot.toString())
                    : new JSONObject();
            if (flatKey || paramId == null || paramId.isEmpty()) {
                String k = (paramId == null || paramId.isEmpty()) ? configId : (configId + ":" + paramId);
                root.put(k, value);
            } else {
                JSONObject inner = root.optJSONObject(configId);
                if (inner == null) {
                    inner = new JSONObject();
                    root.put(configId, inner);
                }
                inner.put(paramId, value);
            }
            writeJsonWithBackup(file(), backup(), root.toString());
            venista.app.trace.Trace.event("ACT", "MetaConfig override saved: " + configId + ":" + paramId);
            reloadAndRender();
            askRestart();
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void deleteOverride(FlagRow item) {
        try {
            if (!(overridesRoot instanceof JSONObject)) return;
            JSONObject root = new JSONObject(overridesRoot.toString());
            if (item.flatKey || item.paramId.isEmpty()) {
                root.remove(item.keyPath);
            } else {
                JSONObject inner = root.optJSONObject(item.configId);
                if (inner != null) {
                    inner.remove(item.paramId);
                    if (inner.length() == 0) root.remove(item.configId);
                }
            }
            writeJsonWithBackup(file(), backup(), root.toString());
            reloadAndRender();
            askRestart();
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void writeJsonWithBackup(File target, File backupTarget, String jsonText) throws Exception {
        if (!dir().isDirectory() && !dir().mkdirs()) {
            throw new IllegalStateException("cannot make files/mobileconfig");
        }
        if (target.isFile()) copy(target, backupTarget);
        try (OutputStream o = new FileOutputStream(target)) {
            o.write(jsonText.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void launchNativeDeveloperOptions() {
        boolean ar = isArabic();
        try {
            Class<?> holder = Class.forName("venista.app.utils.DevHolder");
            Method getAct = holder.getMethod("getActivity");
            Method getSes = holder.getMethod("getSession");
            final Object hostAct = getAct.invoke(null);
            final Object hostSes = getSes.invoke(null);
            if (!(hostAct instanceof Activity) || hostSes == null) {
                Toast.makeText(this,
                        ar ? "اضغط مطوّلاً على زر الرئيسية داخل Instagram أولاً لربط الجلسة، ثم أعد المحاولة."
                                : "Long-press the Home button inside Instagram first to bind the session, then try again.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            final Activity igAct = (Activity) hostAct;
            final boolean[] hadError = {false};
            igAct.runOnUiThread(() -> {
                AppHomeSheet launcher = new AppHomeSheet(igAct) {
                    @Override public void onDeveloperOptionsError(Throwable error) {
                        hadError[0] = true;
                        super.onDeveloperOptionsError(error);
                    }
                };
                launcher.openDeveloperOptions();
                if (!hadError[0]) {
                    try { finish(); } catch (Throwable ignored) { }
                }
            });
        } catch (Throwable t) {
            Toast.makeText(this,
                    ar ? "تعذّر الوصول إلى مشغّل MobileConfig الأصلي. تأكد من تطبيق باتش instafel و unlock_developer_options."
                            : "Unable to invoke native MobileConfig launcher. Ensure instafel and unlock_developer_options patches are applied.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private boolean isDevHolderBound() {
        try {
            Class<?> holder = Class.forName("venista.app.utils.DevHolder");
            Object a = holder.getMethod("getActivity").invoke(null);
            Object s = holder.getMethod("getSession").invoke(null);
            return a != null && s != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void openDocument(int requestCode) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        startActivityForResult(i, requestCode);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req != REQ_IMPORT_OVERRIDES && req != REQ_IMPORT_MAPPING) return;
        boolean ar = isArabic();
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            if (in == null) throw new IllegalStateException("Cannot open selected file");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > MAX_FILE_BYTES) throw new IllegalArgumentException("file larger than 20 MB");
            }
            String s = bo.toString("UTF-8").trim();
            if (req == REQ_IMPORT_OVERRIDES) {
                Object parsed = s.startsWith("[") ? new JSONArray(s) : new JSONObject(s);
                writeJsonWithBackup(file(), backup(), s);
                venista.app.trace.Trace.event("ACT", "MetaConfig overrides imported: " + entries(parsed) + " entries");
                Toast.makeText(this, Txt.s(R.string.ifl_mc_imported, String.valueOf(entries(parsed))), Toast.LENGTH_LONG).show();
                reloadAndRender();
                askRestart();
            } else {
                if (!s.startsWith("[")) {
                    throw new IllegalArgumentException(ar
                            ? "صيغة Mapping غير صالحة (يجب أن تكون JSONArray)."
                            : "Invalid mapping format (expected JSONArray).");
                }
                JSONArray arr = new JSONArray(s);
                JSONObject check = overridesManager.parseMappingFile(arr);
                if (check == null || check.length() == 0) {
                    throw new IllegalArgumentException(ar
                            ? "ملف Mapping لا يحتوي بنية صالحة (id:name:...)."
                            : "Mapping file does not contain valid id:name:... entries.");
                }
                writeJsonWithBackup(mappingFile(), mappingBackup(), s);
                Toast.makeText(this,
                        ar ? "تم استيراد Mapping (" + check.length() + " عنصر)."
                                : "Imported mapping (" + check.length() + " flags).",
                        Toast.LENGTH_LONG).show();
                reloadAndRender();
            }
        } catch (Throwable t) {
            new AlertDialog.Builder(this)
                    .setTitle(Txt.s(R.string.ifl_mc_bad))
                    .setMessage(String.valueOf(t.getMessage()))
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        }
    }

    private void viewOverridesRaw() {
        Object o = readJson(file());
        List<InfoSheet.Row> rows = new ArrayList<>();
        String raw = o == null ? "" : o.toString();
        if (o instanceof JSONObject) InfoSheet.addJson(raw, rows);
        else rows.add(new InfoSheet.Row("json", raw.length() > 20000 ? raw.substring(0, 20000) + "…" : raw, true));
        InfoSheet.show(this, null, "mc_overrides.json", null, rows, raw);
    }

    private void exportFileToDownloads(File src, String name) {
        try {
            if (Build.VERSION.SDK_INT < 29) throw new IllegalStateException("Android 10+");
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/INSTAVION");
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IllegalStateException("Could not create export file");
            try (OutputStream o = getContentResolver().openOutputStream(uri); InputStream in = new FileInputStream(src)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            }
            Toast.makeText(this, Txt.s(R.string.ifl_archive_exported, "Download/INSTAVION/" + name), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t), Toast.LENGTH_LONG).show();
        }
    }

    private String safeIgVersionFileName() {
        try {
            String ver = IflEnvironment.getIgVersion(this);
            if (ver != null && !ver.trim().isEmpty() && !ver.contains("_igver_")) {
                return ver.trim().replace(".", "d");
            }
        } catch (Throwable ignored) { }
        return "id_name_mapping_" + timestamp();
    }

    private String timestamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    private String patchLabel(boolean applied, boolean ar) {
        return applied ? (ar ? "مطبّق" : "Applied") : (ar ? "غير مطبّق" : "Not applied");
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void askRestart() {
        new AlertDialog.Builder(this).setMessage(Txt.s(R.string.ifl_mc_restart_q))
                .setPositiveButton(Txt.s(R.string.ifl_mc_restart), (d, w) -> restart())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void restart() {
        Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
        }
        finishAffinity();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void done(boolean ok, boolean offerRestart) {
        Toast.makeText(this, ok ? Txt.s(R.string.ifl_mc_done) : "✗", Toast.LENGTH_SHORT).show();
        reloadAndRender();
        if (ok && offerRestart) askRestart();
    }

    private void confirm(String what, Runnable go) {
        new AlertDialog.Builder(this).setMessage(what + "?").setPositiveButton(android.R.string.ok, (d, w) -> go.run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private static Object readJson(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String s = bo.toString("UTF-8").trim();
            return s.startsWith("[") ? new JSONArray(s) : new JSONObject(s);
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<String> sortedKeys(JSONObject o) {
        List<String> keys = new ArrayList<>();
        Iterator<String> it = o.keys();
        while (it.hasNext()) keys.add(it.next());
        Collections.sort(keys);
        return keys;
    }

    private static int entries(Object o) {
        if (o instanceof JSONObject) {
            int n = 0;
            JSONObject j = (JSONObject) o;
            for (Iterator<String> it = j.keys(); it.hasNext(); ) {
                Object v = j.opt(it.next());
                n += v instanceof JSONObject || v instanceof JSONArray ? entries(v) : 1;
            }
            return n;
        }
        if (o instanceof JSONArray) {
            int n = 0;
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) {
                Object v = a.opt(i);
                n += v instanceof JSONObject || v instanceof JSONArray ? entries(v) : 1;
            }
            return n;
        }
        return 0;
    }

    private static boolean copy(File from, File to) {
        try (InputStream in = new FileInputStream(from); OutputStream o = new FileOutputStream(to)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- small views ----------------------------------------------------------------------------

    private LinearLayout card(String title) {
        LinearLayout c = SafsataStyle.card(this, dark);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(SafsataStyle.text(this, title, 14f, p.text, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        list.addView(c, lp);
        return c;
    }

    private void row(LinearLayout card, String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(8), 0, dp(2));
        r.addView(SafsataStyle.text(this, label, 12.5f, p.sub, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(SafsataStyle.text(this, value, 12.5f, p.text, true));
        card.addView(r);
    }

    private TextView primaryBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.primaryButton(this, label, dark, click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView secondaryBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.secondaryButton(this, label, dark, click);
        t.setMinHeight(dp(42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView dangerBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.dangerButton(this, label, dark, click);
        t.setMinHeight(dp(42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
