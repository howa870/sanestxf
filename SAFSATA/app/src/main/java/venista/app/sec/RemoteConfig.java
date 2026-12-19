package venista.app.sec;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import venista.app.trace.Trace;

/**
 * Server-side control from our own repo, decoupled from Instagram. A small JSON (its URL kept
 * encrypted in {@link Vt}) lets us, without shipping a new APK:
 *   - kill a feature that a new Instagram version broke ({@code features});
 *   - stop everything at once in an emergency ({@code panic});
 *   - show a message/announcement ({@code message});
 *   - tune values like scan intervals and caps ({@code values});
 *   - hand reflective hooks the new obfuscated names per Instagram version ({@code signatures});
 *   - override an endpoint such as the Telegram link ({@code endpoints}).
 *
 * Safety first: everything has a built-in default, the last good config is cached, and if the fetch
 * fails the app runs exactly as a config-less build would. Nothing here can brick the app.
 */
public final class RemoteConfig {
    private RemoteConfig() {}

    private static final String PREFS = "ifl_remote";
    private static final String KEY_JSON = "cfg_json";
    private static final long MAX_AGE_MS = 6 * 60 * 60 * 1000L; // refetch at most a few times a day
    private static final String KEY_AT = "cfg_at";

    private static volatile JSONObject cfg;      // current config, or null until loaded
    private static Application app;

    public static void start(Application application) {
        if (application == null) return;
        app = application;
        // load the cached copy immediately (so flags are live from the first moment), then refresh
        try {
            String cached = prefs().getString(KEY_JSON, null);
            if (cached != null) cfg = new JSONObject(cached);
        } catch (Throwable ignored) { }
        long age = System.currentTimeMillis() - prefs().getLong(KEY_AT, 0);
        if (age > MAX_AGE_MS || cfg == null) refreshAsync();
    }

    private static void refreshAsync() {
        new Thread(() -> {
            try {
                String body = fetch(Vt.g(9));
                if (body == null || body.length() < 2) return;
                JSONObject parsed = new JSONObject(body); // reject anything that isn't valid JSON
                cfg = parsed;
                prefs().edit().putString(KEY_JSON, body).putLong(KEY_AT, System.currentTimeMillis()).apply();
                Trace.step("remote.config", "refreshed: " + parsed.length() + " keys");
            } catch (Throwable t) {
                Trace.step("remote.config", "refresh failed (using cache/defaults): " + t);
            }
        }, "ifl-remote-config").start();
    }

    // ---- public API (all safe when no config is present) ------------------------------------

    /** Global emergency stop: when true, every Venista feature is treated as off. */
    public static boolean panic() {
        JSONObject c = cfg;
        return c != null && c.optBoolean("panic", false);
    }

    /**
     * Whether a feature may run. Default true (so a config-less build behaves normally); false only
     * when panic is on, or the server explicitly lists the feature as disabled.
     */
    public static boolean featureEnabled(Context context, String key) {
        try {
            JSONObject c = cfg;
            if (c == null) return true;
            if (c.optBoolean("panic", false)) return false;
            JSONObject f = c.optJSONObject("features");
            return f == null || f.optBoolean(key, true);
        } catch (Throwable t) { return true; }
    }

    /** A tunable number, with the caller's built-in default when the server says nothing. */
    public static long value(String key, long def) {
        try {
            JSONObject c = cfg;
            JSONObject v = c == null ? null : c.optJSONObject("values");
            return v == null ? def : v.optLong(key, def);
        } catch (Throwable t) { return def; }
    }

    /** A reflective-hook hint for the given Instagram version (e.g. an obfuscated method name). */
    public static String signature(String igVersion, String key) {
        try {
            JSONObject c = cfg;
            JSONObject s = c == null ? null : c.optJSONObject("signatures");
            JSONObject perVer = s == null ? null : s.optJSONObject(igVersion);
            return perVer == null ? null : perVer.optString(key, null);
        } catch (Throwable t) { return null; }
    }

    /** An endpoint override (e.g. "telegram"); null when the server doesn't override it. */
    public static String endpoint(String key) {
        try {
            JSONObject c = cfg;
            JSONObject e = c == null ? null : c.optJSONObject("endpoints");
            String v = e == null ? null : e.optString(key, null);
            return v == null || v.isEmpty() ? null : v;
        } catch (Throwable t) { return null; }
    }

    /** The announcement to show, or null. Fields: title, body, link, id (so it shows once). */
    public static JSONObject message() {
        try {
            JSONObject c = cfg;
            JSONObject m = c == null ? null : c.optJSONObject("message");
            return (m != null && m.optBoolean("show", false)) ? m : null;
        } catch (Throwable t) { return null; }
    }

    // ---- helpers ----------------------------------------------------------------------------

    private static SharedPreferences prefs() {
        return app.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String fetch(String url) {
        if (url == null || url.isEmpty()) return null;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Cache-Control", "no-cache");
            if (c.getResponseCode() != 200) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
