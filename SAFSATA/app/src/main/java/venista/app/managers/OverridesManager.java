/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.managers;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import venista.app.managers.modals.ParseResult;
import venista.app.utils.types.PreferenceKeys;

public class OverridesManager {
    public static final String BUNDLED_MAPPING_ASSET = "mobileconfig/id_name_mapping.json";
    public static final String OVERRIDES_FILE_NAME = "mc_overrides.json";
    public static final String OVERRIDES_BACKUP_NAME = "mc_overrides.ifl_backup.json";
    public static final String MAPPING_FILE_NAME = "id_name_mapping.json";
    public static final String MAPPING_BACKUP_NAME = "id_name_mapping.ifl_backup.json";
    public static final String INSTAFEL_KV_SEPARATOR = ": : ";
    public static final int MAX_MAPPING_BYTES = 20 * 1024 * 1024;
    private static final Object BUNDLED_INSTALL_LOCK = new Object();
    private static final Object OVERRIDES_IO_LOCK = new Object();
    private static final AtomicBoolean autoInstallStarted = new AtomicBoolean(false);

    private Activity act;
    private Context ctx;
    private PreferenceManager preferenceManager;
    private boolean debugModePath;
    private File overrideFile;
    private File mappingFile;

    public OverridesManager(Activity act) {
        this.act = act;
        this.ctx = act;
        initPaths(act);
    }

    public OverridesManager(Context context) {
        this.act = context instanceof Activity ? (Activity) context : null;
        this.ctx = context;
        initPaths(context);
    }

    private void initPaths(Context context) {
        this.preferenceManager = new PreferenceManager(context);
        boolean debugModeState = preferenceManager.getPreferenceBoolean(PreferenceKeys.ifl_enable_debug_mode, false);
        this.debugModePath = debugModeState;
        if (debugModeState && context.getExternalFilesDir(null) != null) {
            this.overrideFile = new File(context.getExternalFilesDir(null), "venista_files/" + OVERRIDES_FILE_NAME);
            this.mappingFile = new File(context.getExternalFilesDir(null), "venista_files/example_mapping.json");
        } else {
            this.debugModePath = false;
            this.overrideFile = new File(context.getFilesDir() + "/mobileconfig", OVERRIDES_FILE_NAME);
            this.mappingFile = new File(context.getFilesDir() + "/mobileconfig", MAPPING_FILE_NAME);
        }
    }

    public static File defaultMobileConfigDir(Context ctx) {
        return new File(ctx.getFilesDir(), "mobileconfig");
    }

    public static File defaultOverridesFile(Context ctx) {
        return new File(defaultMobileConfigDir(ctx), OVERRIDES_FILE_NAME);
    }

    public static File defaultMappingFile(Context ctx) {
        return new File(defaultMobileConfigDir(ctx), MAPPING_FILE_NAME);
    }

    public static boolean hasBundledMapping(Context ctx) {
        if (ctx == null) return false;
        try (InputStream in = ctx.getAssets().open(BUNDLED_MAPPING_ASSET)) {
            return in != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static long getBundledMappingSize(Context ctx) {
        if (ctx == null) return -1L;
        try (InputStream in = ctx.getAssets().open(BUNDLED_MAPPING_ASSET)) {
            if (in == null) return -1L;
            long total = 0L;
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_MAPPING_BYTES) return -1L;
            }
            return total;
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    /**
     * Installs the APK-bundled mapping asset into files/mobileconfig/id_name_mapping.json on a
     * background daemon thread ONLY if no user mapping file already exists.
     */
    public static void installBundledMappingAsync(Context ctx) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        if (!autoInstallStarted.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                int count = installBundledMappingIfMissing(appCtx);
                if (count > 0) {
                    Log.i("SAFSATA", "Installed bundled id_name_mapping.json (" + count + " entries).");
                }
            } catch (Throwable err) {
                Log.w("SAFSATA", "Bundled mapping auto-install skipped: " + err.getMessage());
            }
        }, "InstavionBundledMapping");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /**
     * Copies assets/mobileconfig/id_name_mapping.json to files/mobileconfig/id_name_mapping.json
     * ONLY when the destination does not already exist (never overwrites user-imported files).
     *
     * @return number of validated config entries installed, 0 if skipped (user file exists),
     *         or -1 if bundled asset is missing/invalid.
     */
    public static int installBundledMappingIfMissing(Context ctx) {
        if (ctx == null) return -1;
        synchronized (BUNDLED_INSTALL_LOCK) {
            File target = defaultMappingFile(ctx);
            if (target.isFile() && target.length() > 0L) {
                return 0;
            }
            return copyBundledMappingInternal(ctx, target, null);
        }
    }

    /**
     * Installs or restores the APK-bundled mapping asset after creating a backup of any existing
     * local file. Never modifies the existing file if the bundled asset is missing or invalid.
     *
     * @return number of validated config entries installed, or -1 on error.
     */
    public static int installBundledMappingForce(Context ctx, File backupTarget) {
        if (ctx == null) return -1;
        synchronized (BUNDLED_INSTALL_LOCK) {
            return copyBundledMappingInternal(ctx, defaultMappingFile(ctx), backupTarget);
        }
    }

    private static int copyBundledMappingInternal(Context ctx, File target, File backupTarget) {
        byte[] raw = readBundledMappingBytes(ctx);
        if (raw == null || raw.length == 0) return -1;

        int validCount = validateMappingBytes(raw);
        if (validCount <= 0) {
            Log.w("SAFSATA", "Bundled id_name_mapping.json failed validation.");
            return -1;
        }

        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            Log.w("SAFSATA", "Could not create directory: " + parent.getAbsolutePath());
            return -1;
        }

        if (backupTarget != null && target.isFile() && target.length() > 0L) {
            if (!copyFile(target, backupTarget)) {
                Log.w("SAFSATA", "Could not create backup before replacing mapping.");
                return -1;
            }
        }

        File tmp = new File(parent, target.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(raw);
            out.flush();
        } catch (Throwable t) {
            tmp.delete();
            Log.w("SAFSATA", "Failed writing temp mapping file: " + t.getMessage());
            return -1;
        }

        if (!tmp.renameTo(target)) {
            boolean copied = copyFile(tmp, target);
            tmp.delete();
            if (!copied) {
                Log.w("SAFSATA", "Failed committing temp mapping file to target.");
                return -1;
            }
        }
        return validCount;
    }

    private static byte[] readBundledMappingBytes(Context ctx) {
        try (InputStream in = ctx.getAssets().open(BUNDLED_MAPPING_ASSET);
             ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > MAX_MAPPING_BYTES) {
                    throw new IllegalArgumentException("Bundled mapping exceeds 20 MB limit");
                }
            }
            return bo.toByteArray();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int validateMappingBytes(byte[] raw) {
        try {
            if (raw == null || raw.length == 0 || raw.length > MAX_MAPPING_BYTES) return -1;
            String text = new String(raw, StandardCharsets.UTF_8).trim();
            if (!text.startsWith("[")) return -1;
            JSONArray arr = new JSONArray(text);
            int valid = 0;
            for (int i = 0; i < arr.length(); i++) {
                String entry = arr.optString(i, null);
                if (entry == null || entry.isEmpty()) return -1;
                String[] parts = entry.split(":");
                if (parts.length < 2 || parts[0].isEmpty() || parts[1].isEmpty()) return -1;
                if ((parts.length - 2) % 2 != 0) return -1;
                valid++;
            }
            return valid;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static boolean copyFile(File from, File to) {
        try (InputStream in = new FileInputStream(from);
             OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public long getMappingFileSize() throws IOException {
        if (mappingFile != null && mappingFile.exists() && mappingFile.isFile()) {
            return mappingFile.length();
        }
        return 0L;
    }

    public File getMappingFile() {
        return mappingFile;
    }

    public File getOverrideFile() {
        return overrideFile;
    }

    public File getOverrideBackupFile() {
        if (overrideFile == null || overrideFile.getParentFile() == null) return null;
        return new File(overrideFile.getParentFile(), OVERRIDES_BACKUP_NAME);
    }

    public File getMappingBackupFile() {
        if (mappingFile == null || mappingFile.getParentFile() == null) return null;
        return new File(mappingFile.getParentFile(), MAPPING_BACKUP_NAME);
    }

    public boolean isDebugModePath() {
        return debugModePath;
    }

    public long getOverrideLastModified() {
        return (overrideFile != null && overrideFile.isFile()) ? overrideFile.lastModified() : 0L;
    }

    public long getMappingLastModified() {
        if (mappingFile != null && mappingFile.isFile()) {
            return mappingFile.lastModified();
        }
        File def = ctx != null ? defaultMappingFile(ctx) : null;
        return (def != null && def.isFile()) ? def.lastModified() : 0L;
    }

    public boolean existsMappingFile() {
        return mappingFile != null && mappingFile.exists();
    }

    public boolean createMappingFileDebug() {
        try {
            File folder = new File(act.getExternalFilesDir(null), "venista_files");
            File iflCrashlogFile = new File(folder.getPath(), "example_mapping.json");
            if (!folder.exists()) {
                folder.mkdirs();
            }
            boolean fileCreated = false;
            if (!iflCrashlogFile.exists()) {
                fileCreated = iflCrashlogFile.createNewFile();
            }
            return fileCreated;
        } catch (Exception e) {
            Toast.makeText(act, e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public boolean createOverrideFileDebug() {
        try {
            File folder = new File(act.getExternalFilesDir(null), "venista_files");
            File iflCrashlogFile = new File(folder.getPath(), "mc_overrides.json");
            if (!folder.exists()) {
                folder.mkdirs();
            }
            boolean fileCreated = false;
            if (!iflCrashlogFile.exists()) {
                fileCreated = iflCrashlogFile.createNewFile();
            }
            return fileCreated;
        } catch (Exception e) {
            Toast.makeText(act, e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public boolean existsOverrideFile() {
        return overrideFile != null && overrideFile.exists();
    }

    public void deleteOverrideFile() {
        if (overrideFile != null) {
            overrideFile.delete();
        }
    }

    public JSONArray readMappingFile() {
        if (mappingFile == null || !mappingFile.isFile() || mappingFile.length() > MAX_MAPPING_BYTES) {
            return null;
        }
        try (FileInputStream fileInputStream = new FileInputStream(mappingFile);
             InputStreamReader inputStreamReader = new InputStreamReader(fileInputStream, StandardCharsets.UTF_8);
             BufferedReader bufferedReader = new BufferedReader(inputStreamReader)) {
            StringBuilder content = new StringBuilder();
            String line;
            while ((line = bufferedReader.readLine()) != null) {
                content.append(line).append("\n");
            }
            String s = content.toString().trim();
            if (!s.startsWith("[")) return null;
            return new JSONArray(s);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public JSONObject readBackupFile(Uri uri) {
        StringBuilder stringBuilder = new StringBuilder();
        try (InputStream inputStream = act.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(Objects.requireNonNull(inputStream), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
            }
            return new JSONObject(stringBuilder.toString());
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public JSONArray readMappingFileFromUri(Uri uri) {
        StringBuilder stringBuilder = new StringBuilder();
        try (InputStream inputStream = act.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(Objects.requireNonNull(inputStream), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
                if (stringBuilder.length() > MAX_MAPPING_BYTES) {
                    throw new IllegalArgumentException("Mapping file exceeds 20 MB limit");
                }
            }
            String s = stringBuilder.toString().trim();
            if (!s.startsWith("[")) return null;
            return new JSONArray(s);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public String writeContentIntoOverridesFile(JSONObject content) {
        synchronized (OVERRIDES_IO_LOCK) {
            try {
                if (overrideFile == null || content == null) {
                    return "Invalid overrides target or content";
                }
                String payload = content.has("backup") && content.optJSONObject("backup") != null
                        ? content.getJSONObject("backup").toString()
                        : content.toString();
                if (!writeUtf8AtomicWithBackup(overrideFile, getOverrideBackupFile(), payload)) {
                    return "Failed to write overrides file safely";
                }
                return "SUCCESS";
            } catch (Exception e) {
                e.printStackTrace();
                return e.getMessage();
            }
        }
    }

    public boolean writeContentIntoBackupFile(Uri backup_file_uri, JSONObject content) {
        try (OutputStream outputStream = act.getContentResolver().openOutputStream(backup_file_uri);
             OutputStreamWriter outputStreamWriter = new OutputStreamWriter(Objects.requireNonNull(outputStream), StandardCharsets.UTF_8)) {
            outputStreamWriter.write(content.toString());
            outputStreamWriter.flush();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean writeContentIntoMappingFile(Uri mapping_file_url, JSONArray content) {
        try (OutputStream outputStream = act.getContentResolver().openOutputStream(mapping_file_url);
             OutputStreamWriter outputStreamWriter = new OutputStreamWriter(Objects.requireNonNull(outputStream), StandardCharsets.UTF_8)) {
            outputStreamWriter.write(content.toString());
            outputStreamWriter.flush();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public JSONObject readOverrideFile() {
        if (overrideFile == null || !overrideFile.isFile() || overrideFile.length() > MAX_MAPPING_BYTES) {
            return null;
        }
        try (FileInputStream fileInputStream = new FileInputStream(overrideFile);
             InputStreamReader inputStreamReader = new InputStreamReader(fileInputStream, StandardCharsets.UTF_8);
             BufferedReader bufferedReader = new BufferedReader(inputStreamReader)) {
            StringBuilder content = new StringBuilder();
            String line;
            while ((line = bufferedReader.readLine()) != null) {
                content.append(line).append("\n");
            }
            return new JSONObject(content.toString());
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public JSONObject parseMappingFile(JSONArray mappingContent) {
        try {
            if (mappingContent != null) {
                JSONObject mappingObjects = new JSONObject();
                for (int i = 0; i < mappingContent.length(); i++) {
                    Object rawObj = mappingContent.opt(i);
                    if (!(rawObj instanceof String)) continue;
                    String mappingRaw = (String) rawObj;
                    ParseResult map = convertMappingIntoObject(mappingRaw);
                    if (map != null) {
                        mappingObjects.put(map.getFlagId(), map.getMappingObject());
                    }
                }
                Log.v("SAFSATA", "Parsed " + mappingObjects.length() + " item");
                return mappingObjects;
            } else {
                return null;
            }
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private ParseResult convertMappingIntoObject(String mappingRaw) throws JSONException {
        if (mappingRaw == null || mappingRaw.isEmpty()) return null;
        String[] flagSubs = mappingRaw.split(":");
        if (flagSubs.length < 2) return null;
        JSONObject map = new JSONObject();
        JSONObject subs = new JSONObject();
        for (int i = 2; i + 1 < flagSubs.length; i += 2) {
            subs.put(flagSubs[i], flagSubs[i + 1]);
        }
        map.put("name", flagSubs[1]);
        map.put("subs", subs);
        return new ParseResult(flagSubs[0], map);
    }

    public JSONArray getOverrideKeyValues(String string) {
        try {
            JSONArray array = new JSONArray(string);
            JSONArray parsed = new JSONArray();
            for (int i = 0; i < array.length(); i++) {
                String[] parts = array.get(i).toString().split(INSTAFEL_KV_SEPARATOR);
                if (parts.length < 2) continue;
                JSONArray parsedItem = new JSONArray();
                parsedItem.put(parts[0]);
                parsedItem.put(parts[1]);
                parsed.put(parsedItem);
            }
            return parsed;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Extended MetaConfig Dictionary, Search & Safe Override Store Helpers
    // -------------------------------------------------------------------------

    /**
     * Reads the APK-bundled dictionary directly from assets without touching user files.
     */
    public JSONArray readBundledMappingArray() {
        if (ctx == null) return null;
        byte[] raw = readBundledMappingBytes(ctx);
        if (raw == null || raw.length == 0) return null;
        try {
            String s = new String(raw, StandardCharsets.UTF_8).trim();
            if (!s.startsWith("[")) return null;
            return new JSONArray(s);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Reads the active mapping dictionary: prefers local mappingFile, then default internal
     * files/mobileconfig/id_name_mapping.json (when debug mode path is active), then the APK-bundled
     * asset as a read-only fallback. Never overwrites user files.
     */
    public JSONArray readEffectiveMappingArray() {
        JSONArray local = readMappingFile();
        if (local != null && local.length() > 0) {
            return local;
        }
        if (debugModePath && ctx != null) {
            File def = defaultMappingFile(ctx);
            JSONArray defArr = readJsonArrayFile(def);
            if (defArr != null && defArr.length() > 0) {
                return defArr;
            }
        }
        return readBundledMappingArray();
    }

    /**
     * Returns which dictionary source is currently active:
     * "debug_local", "local", "bundled", or "none".
     */
    public String getEffectiveMappingSource() {
        if (mappingFile != null && mappingFile.isFile() && mappingFile.length() > 0L) {
            JSONArray arr = readJsonArrayFile(mappingFile);
            if (arr != null && arr.length() > 0) {
                return debugModePath ? "debug_local" : "local";
            }
        }
        if (debugModePath && ctx != null) {
            File def = defaultMappingFile(ctx);
            if (def.isFile() && def.length() > 0L) {
                JSONArray defArr = readJsonArrayFile(def);
                if (defArr != null && defArr.length() > 0) {
                    return "local";
                }
            }
        }
        if (ctx != null && hasBundledMapping(ctx)) {
            return "bundled";
        }
        return "none";
    }

    private static JSONArray readJsonArrayFile(File file) {
        if (file == null || !file.isFile() || file.length() <= 0L || file.length() > MAX_MAPPING_BYTES) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(file);
             InputStreamReader isr = new InputStreamReader(fis, StandardCharsets.UTF_8);
             BufferedReader br = new BufferedReader(isr)) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
                if (sb.length() > MAX_MAPPING_BYTES) return null;
            }
            String s = sb.toString().trim();
            if (!s.startsWith("[")) return null;
            return new JSONArray(s);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean isPlaceholderConfigName(String configId, String name) {
        if (name == null) return true;
        String n = name.trim();
        if (n.isEmpty()) return true;
        if (configId != null && n.equals(configId.trim())) return true;
        String lower = n.toLowerCase(Locale.US);
        if (lower.startsWith("group_") && isAllDigits(lower.substring(6))) return true;
        if (lower.startsWith("cfg_") && isAllDigits(lower.substring(4))) return true;
        if (lower.startsWith("config_") && isAllDigits(lower.substring(7))) return true;
        if (lower.startsWith("mc_") && isAllDigits(lower.substring(3))) return true;
        if (lower.startsWith("better_gating_mc_")) return true;
        if (lower.equals("unknown") || lower.equals("unnamed")) return true;
        return isAllDigits(lower);
    }

    public static boolean isPlaceholderParamName(String paramId, String name) {
        if (name == null) return true;
        String n = name.trim();
        if (n.isEmpty()) return true;
        if (paramId != null && n.equals(paramId.trim())) return true;
        String lower = n.toLowerCase(Locale.US);
        if (lower.startsWith("param_") && isAllDigits(lower.substring(6))) return true;
        if (lower.startsWith("p") && lower.length() > 1 && isAllDigits(lower.substring(1))) return true;
        if (lower.equals("unknown") || lower.equals("unnamed")) return true;
        return isAllDigits(lower);
    }

    private static boolean isAllDigits(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static final class ParamItem {
        public final String id;
        public final String name;
        public final boolean placeholder;

        public ParamItem(String id, String name, boolean placeholder) {
            this.id = id;
            this.name = name;
            this.placeholder = placeholder;
        }
    }

    public static final class ConfigItem {
        public final String id;
        public final String name;
        public final boolean placeholder;
        public final List<ParamItem> params;
        public final String searchBlob;

        public ConfigItem(String id, String name, boolean placeholder, List<ParamItem> params, String searchBlob) {
            this.id = id;
            this.name = name;
            this.placeholder = placeholder;
            this.params = params;
            this.searchBlob = searchBlob;
        }

        public boolean hasPlaceholderParam() {
            for (ParamItem p : params) {
                if (p.placeholder) return true;
            }
            return false;
        }

        public ParamItem findParam(String paramId) {
            if (paramId == null) return null;
            for (ParamItem p : params) {
                if (paramId.equals(p.id)) return p;
            }
            return null;
        }
    }

    /**
     * Parses a mapping JSONArray into fast searchable ConfigItem objects while preserving original
     * IDs and handling unnamed or partial entries gracefully without crashing.
     */
    public List<ConfigItem> loadMappingEntries(JSONArray mappingContent) {
        List<ConfigItem> result = new ArrayList<>();
        if (mappingContent == null) return result;
        Set<String> seenIds = new LinkedHashSet<>();
        for (int i = 0; i < mappingContent.length(); i++) {
            Object rawObj = mappingContent.opt(i);
            if (!(rawObj instanceof String)) continue;
            String raw = ((String) rawObj).trim();
            if (raw.isEmpty()) continue;
            String[] parts = raw.split(":");
            if (parts.length == 0) continue;
            String cid = parts[0].trim();
            if (cid.isEmpty() || !seenIds.add(cid)) continue;

            String cname = parts.length >= 2 ? parts[1].trim() : "";
            boolean cfgPlaceholder = isPlaceholderConfigName(cid, cname);
            String displayName = cname.isEmpty() ? "" : cname;

            List<ParamItem> params = new ArrayList<>();
            StringBuilder blob = new StringBuilder(cid.length() + displayName.length() + 64);
            blob.append(cid).append(' ').append(displayName.toLowerCase(Locale.US));

            for (int j = 2; j < parts.length; j += 2) {
                String pid = parts[j].trim();
                if (pid.isEmpty()) continue;
                String pname = (j + 1 < parts.length) ? parts[j + 1].trim() : "";
                boolean pPlaceholder = isPlaceholderParamName(pid, pname);
                params.add(new ParamItem(pid, pname, pPlaceholder));
                blob.append(' ').append(pid).append(' ').append(pname.toLowerCase(Locale.US));
            }
            result.add(new ConfigItem(cid, displayName, cfgPlaceholder, params, blob.toString()));
        }
        return result;
    }

    /**
     * Flexible in-memory representation of mc_overrides.json supporting Instafel's canonical
     * format ({"configId": ["paramId: : value"]}) as well as nested object, flat object,
     * backup envelope, and array variants. Unmodified entries are preserved on save.
     */
    public static final class OverrideStore {
        public static final int FORMAT_INSTAFEL_OBJECT_ARRAY = 0;
        public static final int FORMAT_NESTED_OBJECT = 1;
        public static final int FORMAT_FLAT_OBJECT = 2;
        public static final int FORMAT_ARRAY = 3;

        private final int format;
        private final boolean fileExists;
        private final boolean fileCorrupt;
        private final Map<String, Map<String, String>> data = new LinkedHashMap<>();

        public OverrideStore(int format, boolean fileExists, boolean fileCorrupt) {
            this.format = format;
            this.fileExists = fileExists;
            this.fileCorrupt = fileCorrupt;
        }

        public int getFormat() { return format; }
        public boolean isFileExists() { return fileExists; }
        public boolean isFileCorrupt() { return fileCorrupt; }

        public String getFormatLabel() {
            switch (format) {
                case FORMAT_NESTED_OBJECT: return "Nested Object";
                case FORMAT_FLAT_OBJECT: return "Flat Object";
                case FORMAT_ARRAY: return "Array";
                default: return "Instafel Object/Array";
            }
        }

        public boolean hasConfig(String configId) {
            Map<String, String> m = data.get(configId);
            return m != null && !m.isEmpty();
        }

        public String get(String configId, String paramId) {
            Map<String, String> m = data.get(configId);
            return m == null ? null : m.get(paramId);
        }

        public Map<String, String> getConfigParams(String configId) {
            Map<String, String> m = data.get(configId);
            return m == null ? Collections.emptyMap() : new LinkedHashMap<>(m);
        }

        public List<String> getConfigIds() {
            return new ArrayList<>(data.keySet());
        }

        public int getConfigCount() {
            return data.size();
        }

        public int getTotalParamCount() {
            int n = 0;
            for (Map<String, String> m : data.values()) {
                n += m.size();
            }
            return n;
        }

        public void set(String configId, String paramId, String value) {
            if (configId == null || configId.trim().isEmpty()
                    || paramId == null || paramId.trim().isEmpty()
                    || value == null) {
                return;
            }
            String cid = configId.trim();
            String pid = paramId.trim();
            Map<String, String> m = data.get(cid);
            if (m == null) {
                m = new LinkedHashMap<>();
                data.put(cid, m);
            }
            m.put(pid, value);
        }

        public boolean remove(String configId, String paramId) {
            if (configId == null || paramId == null) return false;
            Map<String, String> m = data.get(configId);
            if (m == null) return false;
            boolean removed = m.remove(paramId) != null;
            if (m.isEmpty()) {
                data.remove(configId);
            }
            return removed;
        }

        public boolean removeConfig(String configId) {
            if (configId == null) return false;
            return data.remove(configId) != null;
        }

        public void clear() {
            data.clear();
        }

        public String toJsonString() throws JSONException {
            if (format == FORMAT_NESTED_OBJECT) {
                JSONObject root = new JSONObject();
                for (Map.Entry<String, Map<String, String>> entry : data.entrySet()) {
                    JSONObject params = new JSONObject();
                    for (Map.Entry<String, String> pe : entry.getValue().entrySet()) {
                        params.put(pe.getKey(), pe.getValue());
                    }
                    root.put(entry.getKey(), params);
                }
                return root.toString(2);
            }
            if (format == FORMAT_FLAT_OBJECT) {
                JSONObject root = new JSONObject();
                for (Map.Entry<String, Map<String, String>> entry : data.entrySet()) {
                    for (Map.Entry<String, String> pe : entry.getValue().entrySet()) {
                        root.put(entry.getKey() + ":" + pe.getKey(), pe.getValue());
                    }
                }
                return root.toString(2);
            }
            if (format == FORMAT_ARRAY) {
                JSONArray root = new JSONArray();
                for (Map.Entry<String, Map<String, String>> entry : data.entrySet()) {
                    for (Map.Entry<String, String> pe : entry.getValue().entrySet()) {
                        root.put(entry.getKey() + ":" + pe.getKey() + ":" + pe.getValue());
                    }
                }
                return root.toString(2);
            }
            // Canonical Instafel / Instagram format: {"<configId>": ["<paramId>: : <value>", ...]}
            JSONObject root = new JSONObject();
            for (Map.Entry<String, Map<String, String>> entry : data.entrySet()) {
                JSONArray arr = new JSONArray();
                for (Map.Entry<String, String> pe : entry.getValue().entrySet()) {
                    arr.put(pe.getKey() + INSTAFEL_KV_SEPARATOR + pe.getValue());
                }
                root.put(entry.getKey(), arr);
            }
            return root.toString(2);
        }

        public static OverrideStore parse(String rawText) {
            if (rawText == null || rawText.trim().isEmpty()) {
                return new OverrideStore(FORMAT_INSTAFEL_OBJECT_ARRAY, false, false);
            }
            String s = rawText.trim();
            try {
                if (s.startsWith("[")) {
                    JSONArray arr = new JSONArray(s);
                    OverrideStore store = new OverrideStore(FORMAT_ARRAY, true, false);
                    for (int i = 0; i < arr.length(); i++) {
                        String line = arr.optString(i, null);
                        if (line == null) continue;
                        int sep = line.indexOf(INSTAFEL_KV_SEPARATOR);
                        if (sep > 0) {
                            String left = line.substring(0, sep).trim();
                            String val = line.substring(sep + INSTAFEL_KV_SEPARATOR.length());
                            int cIdx = left.indexOf(':');
                            if (cIdx > 0) {
                                store.set(left.substring(0, cIdx), left.substring(cIdx + 1), val);
                            }
                            continue;
                        }
                        String[] parts = line.split(":", 3);
                        if (parts.length == 3) {
                            store.set(parts[0], parts[1], parts[2]);
                        }
                    }
                    return store;
                }

                JSONObject obj = new JSONObject(s);
                if (obj.has("backup") && obj.optJSONObject("backup") != null) {
                    obj = obj.getJSONObject("backup");
                }
                int detectedFormat = detectObjectFormat(obj);
                OverrideStore store = new OverrideStore(detectedFormat, true, false);
                for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                    String key = it.next();
                    Object val = obj.opt(key);
                    if (val instanceof JSONArray) {
                        JSONArray arr = (JSONArray) val;
                        for (int i = 0; i < arr.length(); i++) {
                            String item = arr.optString(i, null);
                            if (item == null) continue;
                            int sep = item.indexOf(INSTAFEL_KV_SEPARATOR);
                            if (sep > 0) {
                                store.set(key, item.substring(0, sep), item.substring(sep + INSTAFEL_KV_SEPARATOR.length()));
                            } else {
                                int colon = item.indexOf(':');
                                if (colon > 0) {
                                    store.set(key, item.substring(0, colon), item.substring(colon + 1));
                                }
                            }
                        }
                    } else if (val instanceof JSONObject) {
                        JSONObject sub = (JSONObject) val;
                        for (Iterator<String> pit = sub.keys(); pit.hasNext(); ) {
                            String pid = pit.next();
                            store.set(key, pid, String.valueOf(sub.opt(pid)));
                        }
                    } else if (val != null) {
                        int colon = key.indexOf(':');
                        if (colon > 0) {
                            store.set(key.substring(0, colon), key.substring(colon + 1), String.valueOf(val));
                        }
                    }
                }
                return store;
            } catch (Throwable t) {
                return new OverrideStore(FORMAT_INSTAFEL_OBJECT_ARRAY, true, true);
            }
        }

        private static int detectObjectFormat(JSONObject obj) {
            boolean sawArray = false;
            boolean sawNested = false;
            boolean sawFlat = false;
            for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                String k = it.next();
                Object v = obj.opt(k);
                if (v instanceof JSONArray) sawArray = true;
                else if (v instanceof JSONObject) sawNested = true;
                else if (k.indexOf(':') > 0) sawFlat = true;
            }
            if (sawArray) return FORMAT_INSTAFEL_OBJECT_ARRAY;
            if (sawNested) return FORMAT_NESTED_OBJECT;
            if (sawFlat) return FORMAT_FLAT_OBJECT;
            return FORMAT_INSTAFEL_OBJECT_ARRAY;
        }
    }

    /**
     * Loads mc_overrides.json safely into an OverrideStore (supports all known formats).
     */
    public OverrideStore loadOverrideStore() {
        synchronized (OVERRIDES_IO_LOCK) {
            if (overrideFile == null || !overrideFile.isFile()) {
                return new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, false, false);
            }
            if (overrideFile.length() == 0L) {
                return new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, true, false);
            }
            if (overrideFile.length() > MAX_MAPPING_BYTES) {
                return new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, true, true);
            }
            try (FileInputStream fis = new FileInputStream(overrideFile);
                 InputStreamReader isr = new InputStreamReader(fis, StandardCharsets.UTF_8);
                 BufferedReader br = new BufferedReader(isr)) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                    if (sb.length() > MAX_MAPPING_BYTES) {
                        return new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, true, true);
                    }
                }
                return OverrideStore.parse(sb.toString());
            } catch (Throwable t) {
                return new OverrideStore(OverrideStore.FORMAT_INSTAFEL_OBJECT_ARRAY, true, true);
            }
        }
    }

    /**
     * Saves an OverrideStore atomically after backing up any existing mc_overrides.json.
     */
    public boolean saveOverrideStoreWithBackup(OverrideStore store) {
        if (store == null || overrideFile == null) return false;
        synchronized (OVERRIDES_IO_LOCK) {
            try {
                String json = store.toJsonString();
                return writeUtf8AtomicWithBackup(overrideFile, getOverrideBackupFile(), json);
            } catch (Throwable t) {
                Log.w("SAFSATA", "Failed saving override store: " + t.getMessage());
                return false;
            }
        }
    }

    /**
     * Clears local mc_overrides.json ONLY after creating a verified backup copy.
     */
    public boolean clearOverridesWithBackup() {
        synchronized (OVERRIDES_IO_LOCK) {
            if (overrideFile == null || !overrideFile.isFile()) return true;
            File backup = getOverrideBackupFile();
            if (backup == null || !copyFile(overrideFile, backup)) {
                return false;
            }
            return overrideFile.delete();
        }
    }

    /**
     * Restores mc_overrides.ifl_backup.json atomically to mc_overrides.json.
     */
    public boolean restoreOverridesBackup() {
        synchronized (OVERRIDES_IO_LOCK) {
            File backup = getOverrideBackupFile();
            if (overrideFile == null || backup == null || !backup.isFile()) return false;
            File parent = overrideFile.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
            File tmp = new File(parent, overrideFile.getName() + ".tmp");
            if (!copyFile(backup, tmp)) {
                tmp.delete();
                return false;
            }
            if (!tmp.renameTo(overrideFile)) {
                boolean ok = copyFile(tmp, overrideFile);
                tmp.delete();
                return ok;
            }
            return true;
        }
    }

    private static boolean writeUtf8AtomicWithBackup(File target, File backupTarget, String content) {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            return false;
        }
        if (backupTarget != null && target.isFile() && target.length() > 0L) {
            if (!copyFile(target, backupTarget)) {
                return false;
            }
        }
        File tmp = new File(parent, target.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Throwable t) {
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(target)) {
            boolean ok = copyFile(tmp, target);
            tmp.delete();
            return ok;
        }
        return true;
    }
}
