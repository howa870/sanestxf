package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.managers.OverridesManager;
import venista.app.ota.IflEnvironment;
import venista.app.ui.InfoSheet;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Standalone import/export screen for Instagram config files:
 * - files/mobileconfig/mc_overrides.json
 * - files/mobileconfig/id_name_mapping.json
 * Supports validation, automatic backups before overwrite/remove, restore, raw viewing,
 * export to Download/INSTAVION (Android 10+) or SAF Save-As (Android 9), and restart prompt.
 * Contains no Developer Mode, Employee Mode, or native debug menu launchers.
 */
public class ifl_a_config_files extends Activity {
    private static final int REQ_IMPORT_OVERRIDES = 7301;
    private static final int REQ_IMPORT_MAPPING = 7302;
    private static final int REQ_EXPORT_OVERRIDES = 7303;
    private static final int REQ_EXPORT_MAPPING = 7304;
    private static final int MAX_FILE_BYTES = 20 * 1024 * 1024;

    private LinearLayout list;
    private boolean dark;
    private SafsataStyle.Palette p;
    private OverridesManager overridesManager;

    private int overridesCount;
    private int mappingCount;

    private File dir() { return new File(getFilesDir(), "mobileconfig"); }
    private File overridesFile() { return new File(dir(), "mc_overrides.json"); }
    private File overridesBackup() { return new File(dir(), "mc_overrides.ifl_backup.json"); }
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
        overridesCount = 0;
        mappingCount = 0;

        if (overridesFile().isFile()) {
            Object rawOverrides = readJson(overridesFile());
            if (rawOverrides != null) {
                overridesCount = entries(rawOverrides);
            }
        }
        if (mappingFile().isFile()) {
            Object rawMap = readJson(mappingFile());
            if (rawMap instanceof JSONArray) {
                JSONObject parsed = overridesManager.parseMappingFile((JSONArray) rawMap);
                if (parsed != null) {
                    mappingCount = parsed.length();
                }
            }
        }
    }

    private void reloadAndRender() {
        reloadData();
        render();
    }

    private void render() {
        boolean ar = isArabic();
        list.removeAllViews();
        list.addView(SafsataStyle.header(this,
                ar ? "استيراد وتصدير ملفات الإعدادات" : "Import & Export Config Files",
                ar ? "إدارة ملفَي mc_overrides.json و id_name_mapping.json مع نسخ احتياطي تلقائي قبل الاستبدال أو الحذف."
                        : "Manage mc_overrides.json and id_name_mapping.json with automatic backups before overwrite or removal.",
                dark));

        File f = overridesFile();
        File mf = mappingFile();

        // 1. Files Status Card
        LinearLayout status = card(ar ? "حالة الملفات الحالية" : "Current Files Status");
        row(status, "mc_overrides.json",
                f.isFile()
                        ? (overridesCount + (ar ? " قيمة (" : " entries (") + formatBytes(f.length()) + ")")
                        : Txt.s(R.string.ifl_mc_none));
        row(status, "id_name_mapping.json",
                mf.isFile()
                        ? (mappingCount + (ar ? " عنصر (" : " flags (") + formatBytes(mf.length()) + ")")
                        : Txt.s(R.string.ifl_mc_none));

        // 2. mc_overrides.json Card
        LinearLayout overridesCard = card(ar ? "ملف التعديلات (mc_overrides.json)" : "Overrides File (mc_overrides.json)");
        overridesCard.addView(SafsataStyle.text(this,
                ar ? "يُحفظ داخل files/mobileconfig/mc_overrides.json وتُنشأ نسخة احتياطية قبل الاستبدال أو الحذف."
                        : "Stored in files/mobileconfig/mc_overrides.json. A backup is saved before overwrite or removal.",
                11.5f, p.sub, false));
        overridesCard.addView(primaryBtn(Txt.s(R.string.ifl_mc_import), v -> openDocument(REQ_IMPORT_OVERRIDES)));
        if (f.isFile()) {
            overridesCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_view), v -> viewOverridesRaw()));
            overridesCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_export), v ->
                    exportFile(f, "mc_overrides_" + timestamp() + ".json", REQ_EXPORT_OVERRIDES)));
            overridesCard.addView(dangerBtn(Txt.s(R.string.ifl_mc_remove), v -> confirm(Txt.s(R.string.ifl_mc_remove), () -> {
                copy(f, overridesBackup());
                done(f.delete(), true);
            })));
        }
        if (overridesBackup().isFile()) {
            overridesCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restore),
                    v -> confirm(Txt.s(R.string.ifl_mc_restore), () -> done(copy(overridesBackup(), f), true))));
        }

        // 3. id_name_mapping.json Card
        LinearLayout mapCard = card(ar ? "ملف الأسماء (id_name_mapping.json)" : "Name Mapping (id_name_mapping.json)");
        mapCard.addView(SafsataStyle.text(this,
                ar ? "يتحقق التطبيق من صحة بنية JSONArray (id:name:...) قبل الحفظ، وتُنشأ نسخة احتياطية تلقائياً."
                        : "Validates JSONArray (id:name:...) structure before saving and keeps an automatic backup.",
                11.5f, p.sub, false));
        mapCard.addView(primaryBtn(
                ar ? "استيراد id_name_mapping.json" : "Import id_name_mapping.json",
                v -> openDocument(REQ_IMPORT_MAPPING)));
        if (mf.isFile()) {
            String exportName = safeIgVersionFileName() + ".json";
            mapCard.addView(secondaryBtn(
                    (ar ? "تصدير Mapping (" : "Export Mapping (") + exportName + ")",
                    v -> exportFile(mf, exportName, REQ_EXPORT_MAPPING)));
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

        // 4. Restart Card
        LinearLayout restartCard = card(ar ? "تطبيق التغييرات" : "Apply Changes");
        restartCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restart), v -> restart()));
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

    private void openDocument(int requestCode) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        startActivityForResult(i, requestCode);
    }

    private void exportFile(File src, String suggestedName, int legacyRequestCode) {
        if (src == null || !src.isFile()) {
            Toast.makeText(this, isArabic() ? "الملف غير موجود" : "File not found", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            exportFileToDownloads(src, suggestedName);
        } else {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, suggestedName);
            startActivityForResult(i, legacyRequestCode);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;

        if (req == REQ_EXPORT_OVERRIDES || req == REQ_EXPORT_MAPPING) {
            File src = (req == REQ_EXPORT_OVERRIDES) ? overridesFile() : mappingFile();
            copyFileToUri(src, data.getData());
            return;
        }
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
                writeJsonWithBackup(overridesFile(), overridesBackup(), s);
                venista.app.trace.Trace.event("ACT", "mc_overrides.json imported: " + entries(parsed) + " entries");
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
                venista.app.trace.Trace.event("ACT", "id_name_mapping.json imported: " + check.length() + " flags");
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

    private void copyFileToUri(File src, Uri dest) {
        try (InputStream in = new FileInputStream(src); OutputStream o = getContentResolver().openOutputStream(dest)) {
            if (o == null) throw new IllegalStateException("Could not open destination file");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            Toast.makeText(this, Txt.s(R.string.ifl_archive_exported, src.getName()), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void viewOverridesRaw() {
        Object o = readJson(overridesFile());
        List<InfoSheet.Row> rows = new ArrayList<>();
        String raw = o == null ? "" : o.toString();
        if (o instanceof JSONObject) InfoSheet.addJson(raw, rows);
        else rows.add(new InfoSheet.Row("json", raw.length() > 20000 ? raw.substring(0, 20000) + "…" : raw, true));
        InfoSheet.show(this, null, "mc_overrides.json", null, rows, raw);
    }

    private void exportFileToDownloads(File src, String name) {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/INSTAVION");
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IllegalStateException("Could not create export file");
            try (OutputStream o = getContentResolver().openOutputStream(uri); InputStream in = new FileInputStream(src)) {
                if (o == null) throw new IllegalStateException("Could not open export stream");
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
        new AlertDialog.Builder(this).setMessage(what + "?")
                .setPositiveButton(android.R.string.ok, (d, w) -> go.run())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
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

    private LinearLayout card(String title) {
        LinearLayout c = SafsataStyle.card(this, dark);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(SafsataStyle.text(this, title, 14f, p.text, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView secondaryBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.secondaryButton(this, label, dark, click);
        t.setMinHeight(dp(42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView dangerBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.dangerButton(this, label, dark, click);
        t.setMinHeight(dp(42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
