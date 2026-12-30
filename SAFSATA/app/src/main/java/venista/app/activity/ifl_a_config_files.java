package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
 *
 * Features:
 * - Background-thread loading/parsing so large (~1.8 MB) mapping files never freeze the UI.
 * - Safe atomic writes with automatic backup before overwrite or removal.
 * - Bundled mapping support (assets/mobileconfig/id_name_mapping.json): auto-installed on
 *   first run only when absent, never overwriting a user file, with explicit restore button.
 * - Export to Download/INSTAVION (Android 10+) or SAF Save-As (Android 9).
 * - Contains no Developer Mode, Employee Mode, or native debug menu launchers.
 */
public class ifl_a_config_files extends Activity {
    private static final int REQ_IMPORT_OVERRIDES = 7301;
    private static final int REQ_IMPORT_MAPPING = 7302;
    private static final int REQ_EXPORT_OVERRIDES = 7303;
    private static final int REQ_EXPORT_MAPPING = 7304;
    private static final int MAX_FILE_BYTES = OverridesManager.MAX_MAPPING_BYTES;

    private LinearLayout list;
    private boolean dark;
    private SafsataStyle.Palette p;
    private OverridesManager overridesManager;

    private final ExecutorService ioExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "InstavionConfigFilesIO");
        t.setDaemon(true);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile boolean loading = true;
    private volatile int overridesCount;
    private volatile boolean overridesCorrupt;
    private volatile int mappingCount;
    private volatile boolean mappingCorrupt;
    private volatile boolean bundledAvailable;
    private volatile long bundledSizeBytes = -1L;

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

        render();
        reloadAsync();
    }

    @Override protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    @Override protected void onDestroy() {
        ioExec.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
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

    private void reloadAsync() {
        loading = true;
        runOnUiIfAlive(this::render);
        ioExec.execute(() -> {
            int ovCount = 0;
            boolean ovBad = false;
            int mpCount = 0;
            boolean mpBad = false;

            File ov = overridesFile();
            if (ov.isFile()) {
                Object rawOverrides = readJson(ov);
                if (rawOverrides != null) {
                    ovCount = entries(rawOverrides);
                } else {
                    ovBad = true;
                }
            }

            File mf = mappingFile();
            if (mf.isFile()) {
                Object rawMap = readJson(mf);
                if (rawMap instanceof JSONArray) {
                    JSONObject parsed = overridesManager.parseMappingFile((JSONArray) rawMap);
                    if (parsed != null && parsed.length() > 0) {
                        mpCount = parsed.length();
                    } else {
                        mpBad = true;
                    }
                } else {
                    mpBad = true;
                }
            }

            boolean hasBundled = OverridesManager.hasBundledMapping(this);
            long bundledBytes = hasBundled ? OverridesManager.getBundledMappingSize(this) : -1L;

            overridesCount = ovCount;
            overridesCorrupt = ovBad;
            mappingCount = mpCount;
            mappingCorrupt = mpBad;
            bundledAvailable = hasBundled && bundledBytes > 0L;
            bundledSizeBytes = bundledBytes;
            loading = false;

            runOnUiIfAlive(this::render);
        });
    }

    private void render() {
        boolean ar = isArabic();
        list.removeAllViews();
        list.addView(SafsataStyle.header(this,
                ar ? "استيراد وتصدير ملفات الإعدادات" : "Import & Export Config Files",
                ar ? "إدارة ملفَي mc_overrides.json و id_name_mapping.json مع نسخ احتياطي تلقائي ودعم النسخة المدمجة."
                        : "Manage mc_overrides.json and id_name_mapping.json with automatic backups and bundled mapping support.",
                dark));

        File f = overridesFile();
        File mf = mappingFile();

        // 1. Files Status Card
        LinearLayout status = card(ar ? "حالة الملفات الحالية" : "Current Files Status");
        String ovStatus;
        if (loading) {
            ovStatus = ar ? "جارٍ القراءة..." : "Loading...";
        } else if (!f.isFile()) {
            ovStatus = Txt.s(R.string.ifl_mc_none);
        } else if (overridesCorrupt) {
            ovStatus = ar ? "ملف غير صالح (" + formatBytes(f.length()) + ")" : "Invalid JSON (" + formatBytes(f.length()) + ")";
        } else {
            ovStatus = overridesCount + (ar ? " قيمة (" : " entries (") + formatBytes(f.length()) + ")";
        }

        String mpStatus;
        if (loading) {
            mpStatus = ar ? "جارٍ التحليل..." : "Parsing...";
        } else if (!mf.isFile()) {
            mpStatus = Txt.s(R.string.ifl_mc_none);
        } else if (mappingCorrupt) {
            mpStatus = ar ? "ملف غير صالح (" + formatBytes(mf.length()) + ")" : "Invalid JSON (" + formatBytes(mf.length()) + ")";
        } else {
            mpStatus = mappingCount + (ar ? " مجموعة (" : " configs (") + formatBytes(mf.length()) + ")";
        }

        String bundledStatus;
        if (loading) {
            bundledStatus = ar ? "جارٍ الفحص..." : "Checking...";
        } else if (bundledAvailable) {
            bundledStatus = (ar ? "متاحة (" : "Available (") + formatBytes(bundledSizeBytes) + ")";
        } else {
            bundledStatus = ar ? "غير مدمجة" : "Not bundled";
        }

        row(status, "mc_overrides.json", ovStatus);
        row(status, "id_name_mapping.json", mpStatus);
        row(status, ar ? "النسخة المدمجة" : "Bundled Mapping", bundledStatus);

        // 2. mc_overrides.json Card
        LinearLayout overridesCard = card(ar ? "ملف التعديلات (mc_overrides.json)" : "Overrides File (mc_overrides.json)");
        overridesCard.addView(SafsataStyle.text(this,
                ar ? "يُحفظ داخل files/mobileconfig/mc_overrides.json وتُنشأ نسخة احتياطية قبل الاستبدال أو الحذف."
                        : "Stored in files/mobileconfig/mc_overrides.json. A backup is saved before overwrite or removal.",
                11.5f, p.sub, false));
        overridesCard.addView(primaryBtn(Txt.s(R.string.ifl_mc_import), v -> openDocument(REQ_IMPORT_OVERRIDES)));
        if (f.isFile()) {
            if (!overridesCorrupt) {
                overridesCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_view), v -> viewOverridesRaw()));
            }
            overridesCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_export), v ->
                    exportFile(f, "mc_overrides_" + timestamp() + ".json", REQ_EXPORT_OVERRIDES)));
            overridesCard.addView(dangerBtn(Txt.s(R.string.ifl_mc_remove), v -> confirm(Txt.s(R.string.ifl_mc_remove), () ->
                    ioExec.execute(() -> {
                        boolean backedUp = copy(f, overridesBackup());
                        boolean deleted = backedUp && f.delete();
                        runOnUiIfAlive(() -> done(deleted, true));
                    }))));
        }
        if (overridesBackup().isFile()) {
            overridesCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restore),
                    v -> confirm(Txt.s(R.string.ifl_mc_restore), () ->
                            ioExec.execute(() -> {
                                boolean ok = copyAtomic(overridesBackup(), f);
                                runOnUiIfAlive(() -> done(ok, true));
                            }))));
        }

        // 3. id_name_mapping.json Card
        LinearLayout mapCard = card(ar ? "ملف الأسماء (id_name_mapping.json)" : "Name Mapping (id_name_mapping.json)");
        mapCard.addView(SafsataStyle.text(this,
                ar ? "يتحقق التطبيق من صحة بنية JSONArray (id:name:...) في الخلفية قبل الحفظ، ولا يستبدل ملفك تلقائياً."
                        : "Validates JSONArray (id:name:...) structure off the UI thread before saving and never overwrites user files automatically.",
                11.5f, p.sub, false));
        mapCard.addView(primaryBtn(
                ar ? "استيراد id_name_mapping.json" : "Import id_name_mapping.json",
                v -> openDocument(REQ_IMPORT_MAPPING)));
        if (bundledAvailable) {
            String bundledLabel = mf.isFile()
                    ? (ar ? "استعادة النسخة المدمجة (مع نسخ احتياطي)" : "Restore Bundled Mapping (with Backup)")
                    : (ar ? "تثبيت النسخة المدمجة" : "Install Bundled Mapping");
            mapCard.addView(secondaryBtn(bundledLabel, v -> confirm(bundledLabel, this::installBundledMappingAction)));
        }
        if (mf.isFile()) {
            String exportName = safeIgVersionFileName() + ".json";
            mapCard.addView(secondaryBtn(
                    (ar ? "تصدير Mapping (" : "Export Mapping (") + exportName + ")",
                    v -> exportFile(mf, exportName, REQ_EXPORT_MAPPING)));
            mapCard.addView(dangerBtn(
                    ar ? "إزالة ملف Mapping المحلي" : "Remove Local Mapping",
                    v -> confirm(ar ? "إزالة ملف Mapping" : "Remove Mapping", () ->
                            ioExec.execute(() -> {
                                boolean backedUp = copy(mf, mappingBackup());
                                boolean deleted = backedUp && mf.delete();
                                runOnUiIfAlive(() -> done(deleted, false));
                            }))));
        }
        if (mappingBackup().isFile()) {
            mapCard.addView(secondaryBtn(
                    ar ? "استعادة نسخة Mapping الاحتياطية" : "Restore Mapping Backup",
                    v -> confirm(ar ? "استعادة نسخة Mapping" : "Restore Mapping", () ->
                            ioExec.execute(() -> {
                                boolean ok = copyAtomic(mappingBackup(), mf);
                                runOnUiIfAlive(() -> done(ok, false));
                            }))));
        }

        // 4. Restart Card
        LinearLayout restartCard = card(ar ? "تطبيق التغييرات" : "Apply Changes");
        restartCard.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restart), v -> restart()));
    }

    private void installBundledMappingAction() {
        boolean ar = isArabic();
        Toast.makeText(this, ar ? "جارٍ تثبيت النسخة المدمجة..." : "Installing bundled mapping...", Toast.LENGTH_SHORT).show();
        ioExec.execute(() -> {
            int count = OverridesManager.installBundledMappingForce(this, mappingBackup());
            runOnUiIfAlive(() -> {
                if (count > 0) {
                    venista.app.trace.Trace.event("ACT", "bundled id_name_mapping.json installed: " + count + " configs");
                    Toast.makeText(this,
                            ar ? "تم تثبيت النسخة المدمجة (" + count + " مجموعة)."
                                    : "Installed bundled mapping (" + count + " configs).",
                            Toast.LENGTH_LONG).show();
                    reloadAsync();
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle(Txt.s(R.string.ifl_mc_bad))
                            .setMessage(ar
                                    ? "تعذّر تثبيت النسخة المدمجة أو الملف غير صالح."
                                    : "Could not install bundled mapping or asset is invalid.")
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                }
            });
        });
    }

    private void writeJsonWithBackup(File target, File backupTarget, String jsonText) throws Exception {
        if (!dir().isDirectory() && !dir().mkdirs()) {
            throw new IllegalStateException("cannot make files/mobileconfig");
        }
        if (target.isFile()) {
            if (!copy(target, backupTarget)) {
                throw new IllegalStateException("could not back up existing file");
            }
        }
        File tmp = new File(dir(), target.getName() + ".tmp");
        try (OutputStream o = new FileOutputStream(tmp)) {
            o.write(jsonText.getBytes(StandardCharsets.UTF_8));
            o.flush();
        } catch (Exception e) {
            tmp.delete();
            throw e;
        }
        if (!tmp.renameTo(target)) {
            boolean ok = copy(tmp, target);
            tmp.delete();
            if (!ok) throw new IllegalStateException("failed replacing target file");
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

        final Uri uri = data.getData();
        if (req == REQ_EXPORT_OVERRIDES || req == REQ_EXPORT_MAPPING) {
            final File src = (req == REQ_EXPORT_OVERRIDES) ? overridesFile() : mappingFile();
            ioExec.execute(() -> copyFileToUri(src, uri));
            return;
        }
        if (req != REQ_IMPORT_OVERRIDES && req != REQ_IMPORT_MAPPING) return;

        final boolean ar = isArabic();
        Toast.makeText(this, ar ? "جارٍ فحص واستيراد الملف..." : "Validating & importing file...", Toast.LENGTH_SHORT).show();

        ioExec.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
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
                    int count = entries(parsed);
                    writeJsonWithBackup(overridesFile(), overridesBackup(), s);
                    venista.app.trace.Trace.event("ACT", "mc_overrides.json imported: " + count + " entries");
                    runOnUiIfAlive(() -> {
                        Toast.makeText(this, Txt.s(R.string.ifl_mc_imported, String.valueOf(count)), Toast.LENGTH_LONG).show();
                        reloadAsync();
                        askRestart();
                    });
                } else {
                    if (!s.startsWith("[")) {
                        throw new IllegalArgumentException(ar
                                ? "صيغة Mapping غير صالحة (يجب أن تكون JSONArray)."
                                : "Invalid mapping format (expected JSONArray).");
                    }
                    int validEntries = OverridesManager.validateMappingBytes(s.getBytes(StandardCharsets.UTF_8));
                    if (validEntries <= 0) {
                        throw new IllegalArgumentException(ar
                                ? "ملف Mapping لا يحتوي بنية صالحة (id:name:...)."
                                : "Mapping file does not contain valid id:name:... entries.");
                    }
                    JSONArray arr = new JSONArray(s);
                    JSONObject check = overridesManager.parseMappingFile(arr);
                    if (check == null || check.length() == 0) {
                        throw new IllegalArgumentException(ar
                                ? "تعذّر تحليل ملف Mapping."
                                : "Could not parse mapping file.");
                    }
                    writeJsonWithBackup(mappingFile(), mappingBackup(), s);
                    int flagCount = check.length();
                    venista.app.trace.Trace.event("ACT", "id_name_mapping.json imported: " + flagCount + " configs");
                    runOnUiIfAlive(() -> {
                        Toast.makeText(this,
                                ar ? "تم استيراد Mapping (" + flagCount + " مجموعة)."
                                        : "Imported mapping (" + flagCount + " configs).",
                                Toast.LENGTH_LONG).show();
                        reloadAsync();
                    });
                }
            } catch (Throwable t) {
                final String msg = String.valueOf(t.getMessage());
                runOnUiIfAlive(() -> new AlertDialog.Builder(this)
                        .setTitle(Txt.s(R.string.ifl_mc_bad))
                        .setMessage(msg)
                        .setPositiveButton(android.R.string.ok, null)
                        .show());
            }
        });
    }

    private void copyFileToUri(File src, Uri dest) {
        try (InputStream in = new FileInputStream(src); OutputStream o = getContentResolver().openOutputStream(dest)) {
            if (o == null) throw new IllegalStateException("Could not open destination file");
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            o.flush();
            runOnUiIfAlive(() -> Toast.makeText(this, Txt.s(R.string.ifl_archive_exported, src.getName()), Toast.LENGTH_LONG).show());
        } catch (Throwable t) {
            final String msg = String.valueOf(t.getMessage());
            runOnUiIfAlive(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
        }
    }

    private void viewOverridesRaw() {
        ioExec.execute(() -> {
            Object o = readJson(overridesFile());
            String raw = o == null ? "" : o.toString();
            runOnUiIfAlive(() -> {
                List<InfoSheet.Row> rows = new ArrayList<>();
                if (o instanceof JSONObject) InfoSheet.addJson(raw, rows);
                else rows.add(new InfoSheet.Row("json", raw.length() > 20000 ? raw.substring(0, 20000) + "…" : raw, true));
                InfoSheet.show(this, null, "mc_overrides.json", null, rows, raw);
            });
        });
    }

    private void exportFileToDownloads(File src, String name) {
        ioExec.execute(() -> {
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
                    o.flush();
                }
                runOnUiIfAlive(() -> Toast.makeText(this, Txt.s(R.string.ifl_archive_exported, "Download/INSTAVION/" + name), Toast.LENGTH_LONG).show());
            } catch (Throwable t) {
                final String msg = String.valueOf(t);
                runOnUiIfAlive(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
            }
        });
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
        reloadAsync();
        if (ok && offerRestart) askRestart();
    }

    private void confirm(String what, Runnable go) {
        new AlertDialog.Builder(this).setMessage(what + "?")
                .setPositiveButton(android.R.string.ok, (d, w) -> go.run())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static Object readJson(File f) {
        if (f == null || !f.isFile() || f.length() > MAX_FILE_BYTES) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String s = bo.toString("UTF-8").trim();
            if (s.isEmpty()) return null;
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
            o.flush();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean copyAtomic(File from, File to) {
        File parent = to.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
        File tmp = new File(parent, to.getName() + ".tmp");
        if (!copy(from, tmp)) {
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(to)) {
            boolean ok = copy(tmp, to);
            tmp.delete();
            return ok;
        }
        return true;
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
