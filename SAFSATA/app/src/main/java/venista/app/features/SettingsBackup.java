package venista.app.features;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import venista.app.ui.AppLock;
import venista.app.ui.SafsataStyle;

/**
 * Local JSON export/import for INSTAVION settings via Android Storage Access Framework (SAF).
 * Never touches external servers and explicitly excludes Keystore-encrypted HiddenChats secrets,
 * PrivateVault encrypted media/keys, and private DM history.
 */
public final class SettingsBackup {
    public static final int REQ_EXPORT = 4501;
    public static final int REQ_IMPORT = 4502;
    private static final int SCHEMA_VERSION = 1;

    private SettingsBackup() {}

    public static void startExport(Activity a) {
        if (a == null) return;
        AppLock.suppressNextLock();
        String name = "INSTAVION_settings_"
                + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date()) + ".json";
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, name);
        a.startActivityForResult(i, REQ_EXPORT);
    }

    public static void startImport(Activity a) {
        if (a == null) return;
        AppLock.suppressNextLock();
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "*/*"});
        a.startActivityForResult(i, REQ_IMPORT);
    }

    /** Writes backup JSON to the chosen SAF URI. Returns number of exported settings entries. */
    public static int exportToUri(Context c, Uri uri) throws Exception {
        Context app = c.getApplicationContext();
        JSONObject root = new JSONObject();
        root.put("app", "INSTAVION");
        root.put("schema", SCHEMA_VERSION);
        root.put("created_at", System.currentTimeMillis());

        int count = 0;

        // Features booleans + save_folder
        JSONObject feat = new JSONObject();
        SharedPreferences fp = app.getSharedPreferences("ifl_features", Context.MODE_PRIVATE);
        for (String key : Features.ALL_BOOLEAN_KEYS) {
            if (fp.contains(key)) {
                feat.put(key, fp.getBoolean(key, false));
                count++;
            }
        }
        if (fp.contains("save_folder")) {
            feat.put("save_folder", fp.getString("save_folder", "INSTAVION"));
            count++;
        }
        root.put("features", feat);

        // Appearance mode only (no theme store)
        SharedPreferences lp = app.getSharedPreferences(SafsataStyle.PREFS, Context.MODE_PRIVATE);
        if (lp.contains(SafsataStyle.KEY_UI_MODE)) {
            JSONObject look = new JSONObject();
            look.put(SafsataStyle.KEY_UI_MODE, lp.getString(SafsataStyle.KEY_UI_MODE, SafsataStyle.MODE_AUTO));
            root.put("look", look);
            count++;
        }

        // Hidden bottom tabs
        SharedPreferences tp = app.getSharedPreferences("ifl_tabs", Context.MODE_PRIVATE);
        Set<String> hiddenTabs = tp.getStringSet("hidden", null);
        if (hiddenTabs != null) {
            JSONArray arr = new JSONArray();
            for (String s : hiddenTabs) arr.put(s);
            root.put("tabs_hidden", arr);
            count++;
        }

        // Locked chat list (names only; biometric check itself stays device-local)
        SharedPreferences cl = app.getSharedPreferences("ifl_chat_lock", Context.MODE_PRIVATE);
        Set<String> lockedChats = cl.getStringSet("chats", null);
        if (lockedChats != null) {
            JSONArray arr = new JSONArray();
            for (String s : lockedChats) arr.put(s);
            root.put("chat_lock", arr);
            count++;
        }

        // Notification rules (sounds & call highlights)
        JSONObject notify = dumpPrimitives(app.getSharedPreferences(ChatNotifyRules.PREFS, Context.MODE_PRIVATE));
        if (notify.length() > 0) {
            root.put("chat_notify", notify);
            count += notify.length();
        }

        // Chat backgrounds, text shortcuts, translator
        JSONObject bg = dumpPrimitives(app.getSharedPreferences("ifl_chat_bg", Context.MODE_PRIVATE));
        if (bg.length() > 0) {
            root.put("chat_bg", bg);
            count += bg.length();
        }
        JSONObject shortcuts = dumpPrimitives(app.getSharedPreferences("ifl_text_shortcuts", Context.MODE_PRIVATE));
        if (shortcuts.length() > 0) {
            root.put("text_shortcuts", shortcuts);
            count += shortcuts.length();
        }
        JSONObject trans = dumpPrimitives(app.getSharedPreferences("ifl_translate", Context.MODE_PRIVATE));
        if (trans.length() > 0) {
            root.put("translate", trans);
            count += trans.length();
        }

        byte[] bytes = root.toString(2).getBytes(StandardCharsets.UTF_8);
        ContentResolver cr = app.getContentResolver();
        try (OutputStream out = cr.openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("Cannot open backup destination");
            out.write(bytes);
        }
        return count;
    }

    /** Reads backup JSON from the chosen SAF URI and restores recognized settings safely. */
    public static int importFromUri(Context c, Uri uri) throws Exception {
        Context app = c.getApplicationContext();
        ContentResolver cr = app.getContentResolver();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("Cannot read backup file");
            byte[] tmp = new byte[16 * 1024];
            int n;
            while ((n = in.read(tmp)) > 0) {
                if (buf.size() + n > 4 * 1024 * 1024) {
                    throw new IllegalArgumentException("Backup file too large");
                }
                buf.write(tmp, 0, n);
            }
        }
        String text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        JSONObject root = new JSONObject(text);
        int schema = root.optInt("schema", 0);
        if (schema != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported backup schema: " + schema);
        }

        int restored = 0;

        // Features
        JSONObject feat = root.optJSONObject("features");
        if (feat != null) {
            SharedPreferences.Editor ed = app.getSharedPreferences("ifl_features", Context.MODE_PRIVATE).edit();
            Set<String> allowed = new HashSet<>();
            for (String k : Features.ALL_BOOLEAN_KEYS) allowed.add(k);
            Iterator<String> it = feat.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (allowed.contains(k) && feat.opt(k) instanceof Boolean) {
                    ed.putBoolean(k, feat.optBoolean(k));
                    restored++;
                } else if ("save_folder".equals(k) && feat.opt(k) instanceof String) {
                    ed.putString("save_folder", venista.app.media.UrlDownloader.sanitizeFolder(feat.optString(k)));
                    restored++;
                }
            }
            ed.apply();
            Features.invalidateCache();
        }

        // Look
        JSONObject look = root.optJSONObject("look");
        if (look != null && look.has(SafsataStyle.KEY_UI_MODE)) {
            String mode = look.optString(SafsataStyle.KEY_UI_MODE, SafsataStyle.MODE_AUTO);
            if (SafsataStyle.MODE_AUTO.equals(mode) || SafsataStyle.MODE_LIGHT.equals(mode) || SafsataStyle.MODE_DARK.equals(mode)) {
                SafsataStyle.setMode(app, mode);
                restored++;
            }
        }

        // Tabs
        JSONArray tabs = root.optJSONArray("tabs_hidden");
        if (tabs != null) {
            Set<String> set = new HashSet<>();
            for (int i = 0; i < tabs.length(); i++) {
                String s = tabs.optString(i, "");
                if (!s.isEmpty()) set.add(s);
            }
            app.getSharedPreferences("ifl_tabs", Context.MODE_PRIVATE).edit().putStringSet("hidden", set).apply();
            restored++;
        }

        // Chat lock list
        JSONArray locks = root.optJSONArray("chat_lock");
        if (locks != null) {
            Set<String> set = new HashSet<>();
            for (int i = 0; i < locks.length(); i++) {
                String s = locks.optString(i, "").trim().toLowerCase(Locale.ROOT);
                if (!s.isEmpty()) set.add(s);
            }
            app.getSharedPreferences("ifl_chat_lock", Context.MODE_PRIVATE).edit().putStringSet("chats", set).apply();
            restored++;
        }

        restored += restorePrimitives(app.getSharedPreferences(ChatNotifyRules.PREFS, Context.MODE_PRIVATE), root.optJSONObject("chat_notify"));
        restored += restorePrimitives(app.getSharedPreferences("ifl_chat_bg", Context.MODE_PRIVATE), root.optJSONObject("chat_bg"));
        restored += restorePrimitives(app.getSharedPreferences("ifl_text_shortcuts", Context.MODE_PRIVATE), root.optJSONObject("text_shortcuts"));
        restored += restorePrimitives(app.getSharedPreferences("ifl_translate", Context.MODE_PRIVATE), root.optJSONObject("translate"));

        return restored;
    }

    private static JSONObject dumpPrimitives(SharedPreferences p) {
        JSONObject out = new JSONObject();
        try {
            Map<String, ?> all = p.getAll();
            for (Map.Entry<String, ?> e : all.entrySet()) {
                Object v = e.getValue();
                if (v instanceof Boolean || v instanceof Integer || v instanceof Long || v instanceof String) {
                    out.put(e.getKey(), v);
                } else if (v instanceof Float) {
                    out.put(e.getKey(), ((Float) v).doubleValue());
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static int restorePrimitives(SharedPreferences p, JSONObject obj) {
        if (p == null || obj == null) return 0;
        int n = 0;
        try {
            SharedPreferences.Editor ed = p.edit();
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = obj.opt(k);
                if (v instanceof Boolean) { ed.putBoolean(k, (Boolean) v); n++; }
                else if (v instanceof Integer) { ed.putInt(k, (Integer) v); n++; }
                else if (v instanceof Long) { ed.putLong(k, (Long) v); n++; }
                else if (v instanceof String) { ed.putString(k, (String) v); n++; }
                else if (v instanceof Double) { ed.putFloat(k, ((Double) v).floatValue()); n++; }
            }
            ed.apply();
        } catch (Throwable ignored) { }
        return n;
    }
}
