/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.managers;

import android.app.Activity;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.*;
import java.util.Objects;

import venista.app.managers.modals.ParseResult;
import venista.app.utils.types.PreferenceKeys;

public class OverridesManager {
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
        return mappingFile.exists();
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
            if (fileCreated) {
                return true;
            } else {
                return false;
            }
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
            if (fileCreated) {
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            Toast.makeText(act, e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public boolean existsOverrideFile() {
        return overrideFile.exists();
    }

    public void deleteOverrideFile() {
        overrideFile.delete();
    }

    public JSONArray readMappingFile() {
        try {
            FileInputStream fileInputStream = new FileInputStream(mappingFile);
            InputStreamReader inputStreamReader = new InputStreamReader(fileInputStream);
            BufferedReader bufferedReader = new BufferedReader(inputStreamReader);

            StringBuilder content = new StringBuilder();

            String line;
            while ((line = bufferedReader.readLine()) != null) {
                content.append(line);
                content.append("\n");
            }
            return new JSONArray(content.toString());
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public JSONObject readBackupFile(Uri uri) {
        StringBuilder stringBuilder = new StringBuilder();
        try (InputStream inputStream =
                     act.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(Objects.requireNonNull(inputStream)))) {
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
            }
            JSONObject jsonObject = new JSONObject(stringBuilder.toString());
            return jsonObject;
        } catch (FileNotFoundException fileNotFoundException) {
            fileNotFoundException.printStackTrace();
            return null;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public JSONArray readMappingFileFromUri(Uri uri) {
        StringBuilder stringBuilder = new StringBuilder();
        try (InputStream inputStream =
                     act.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(Objects.requireNonNull(inputStream)))) {
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
            }

            return new JSONArray(stringBuilder.toString());
        } catch (FileNotFoundException fileNotFoundException) {
            fileNotFoundException.printStackTrace();
            return null;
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
            FileOutputStream fos = new FileOutputStream(overrideFile);
            OutputStreamWriter osw = new OutputStreamWriter(fos);

            if (content.has("backup")) {
                osw.write(content.getJSONObject("backup").toString());
            } else {
                osw.write(content.toString());

            }
            osw.close();
            fos.close();
            return "SUCCESS";
        } catch (Exception e) {
            e.printStackTrace();
            return e.getMessage();
        }
    }

    public boolean writeContentIntoBackupFile(Uri backup_file_uri, JSONObject content) {
        try {
            OutputStream outputStream = act.getContentResolver().openOutputStream(backup_file_uri);
            OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
            outputStreamWriter.write(content.toString());
            outputStreamWriter.flush();
            outputStreamWriter.close();
            outputStream.close();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean writeContentIntoMappingFile(Uri mapping_file_url, JSONArray content) {
        try {
            OutputStream outputStream = act.getContentResolver().openOutputStream(mapping_file_url);
            OutputStreamWriter outputStreamWriter = new OutputStreamWriter(outputStream);
            outputStreamWriter.write(content.toString());
            outputStreamWriter.flush();
            outputStreamWriter.close();
            outputStream.close();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public JSONObject readOverrideFile() {
        try {
            FileInputStream fileInputStream = new FileInputStream(overrideFile);
            InputStreamReader inputStreamReader = new InputStreamReader(fileInputStream);
            BufferedReader bufferedReader = new BufferedReader(inputStreamReader);

            StringBuilder content = new StringBuilder();

            String line;
            while ((line = bufferedReader.readLine()) != null) {
                content.append(line);
                content.append("\n");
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
                    String mappingRaw = mappingContent.get(i).toString();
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
            subs.put(
                    flagSubs[i],
                    flagSubs[i + 1]
            );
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
