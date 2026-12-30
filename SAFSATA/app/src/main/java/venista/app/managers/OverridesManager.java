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
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import venista.app.managers.modals.ParseResult;
import venista.app.utils.types.PreferenceKeys;

public class OverridesManager {
    public static final String BUNDLED_MAPPING_ASSET = "mobileconfig/id_name_mapping.json";
    public static final int MAX_MAPPING_BYTES = 20 * 1024 * 1024;
    private static final Object BUNDLED_INSTALL_LOCK = new Object();
    private static final AtomicBoolean autoInstallStarted = new AtomicBoolean(false);

    private Activity act;
    private PreferenceManager preferenceManager;
    private File overrideFile;
    private File mappingFile;

    public OverridesManager(Activity act) {
        this.act = act;
        this.preferenceManager = new PreferenceManager(act);

        boolean debugModeState = preferenceManager.getPreferenceBoolean(PreferenceKeys.ifl_enable_debug_mode, false);
        if (debugModeState) {
            this.overrideFile = new File(act.getExternalFilesDir(null), "venista_files/mc_overrides.json");
            this.mappingFile = new File(act.getExternalFilesDir(null), "venista_files/example_mapping.json");
        } else {
            this.overrideFile = new File(act.getFilesDir() + "/mobileconfig", "mc_overrides.json");
            this.mappingFile = new File(act.getFilesDir() + "/mobileconfig", "id_name_mapping.json");
        }
    }

    public static File defaultMobileConfigDir(Context ctx) {
        return new File(ctx.getFilesDir(), "mobileconfig");
    }

    public static File defaultMappingFile(Context ctx) {
        return new File(defaultMobileConfigDir(ctx), "id_name_mapping.json");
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
        try {
            File parent = overrideFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            String payload = content.has("backup")
                    ? content.getJSONObject("backup").toString()
                    : content.toString();
            try (FileOutputStream fos = new FileOutputStream(overrideFile);
                 OutputStreamWriter osw = new OutputStreamWriter(fos, StandardCharsets.UTF_8)) {
                osw.write(payload);
                osw.flush();
            }
            return "SUCCESS";
        } catch (Exception e) {
            e.printStackTrace();
            return e.getMessage();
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
                String[] parts = array.get(i).toString().split(": : ");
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
}
