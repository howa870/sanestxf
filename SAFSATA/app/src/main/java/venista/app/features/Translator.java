package venista.app.features;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Translates with Google Translate's public web endpoint into the language chosen in the settings.
 * The text is sent to Google, and only when the user taps Translate.
 */
public final class Translator {
    private static final String PREFS = "ifl_translate";
    public static final String[] CODES = {"ar", "en", "fa", "tr", "ku", "ur", "fr", "de", "es", "ru", "hi", "zh-CN", "ja", "ko"};
    public static final String[] NAMES = {"العربية", "English", "فارسی", "Türkçe", "Kurdî", "اردو", "Français", "Deutsch", "Español", "Русский", "हिन्दी", "中文", "日本語", "한국어"};

    public interface Result {
        void done(String text);
    }

    private Translator() {}

    // small bounded cache so re-opening the same text doesn't hit the network (and dodges rate limits)
    private static final java.util.LinkedHashMap<String, String> CACHE =
            new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) { return size() > 200; }
            };

    public static int selected(Context c) {
        String code = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("to", "ar");
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i;
        return 0;
    }

    public static void select(Context c, int index) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("to", CODES[index]).apply();
    }

    /** Calls back on the main thread; null means it failed. */
    public static void translate(Context c, String text, Result result) {
        final String to = CODES[selected(c)];
        final Handler main = new Handler(Looper.getMainLooper());
        venista.app.trace.Trace.step("translate.start", "to=" + to + " chars=" + (text == null ? -1 : text.length())
                + " text=\"" + venista.app.trace.Trace.cut(text) + "\"");
        final String key = to + "|" + text;
        synchronized (CACHE) {
            String hit = CACHE.get(key);
            if (hit != null) { main.post(() -> result.done(hit)); return; }
        }
        new Thread(() -> {
            String out = null;
            try {
                out = request(text, to);
                venista.app.trace.Trace.step("translate.ok", "google chars=" + (out == null ? -1 : out.length()));
            } catch (Throwable t) {
                venista.app.trace.Trace.step("translate.FAIL", "google " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
            if (out == null || out.isEmpty()) {
                try {
                    out = requestFallback(text, to); // lingva, only when Google failed
                    venista.app.trace.Trace.step("translate.ok", "fallback chars=" + (out == null ? -1 : out.length()));
                } catch (Throwable t) {
                    venista.app.trace.Trace.step("translate.FAIL", "fallback " + t.getClass().getSimpleName() + ": " + t.getMessage());
                }
            }
            final String shown = out;
            if (shown != null && !shown.isEmpty()) synchronized (CACHE) { CACHE.put(key, shown); }
            main.post(() -> result.done(shown));
        }, "IflTranslate").start();
    }

    /** Fallback engine (Lingva) used only when Google returns nothing. */
    private static String requestFallback(String text, String to) throws Exception {
        String url = venista.app.sec.Vt.g(10) + to + "/" + URLEncoder.encode(text, "UTF-8");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = in.read(buffer)) > 0) bytes.write(buffer, 0, n);
            }
            return new org.json.JSONObject(bytes.toString("UTF-8")).optString("translation", null);
        } finally {
            c.disconnect();
        }
    }

    private static String request(String text, String to) throws Exception {
        // Google's gtx endpoint is most reliable as a GET with the text in the q= query parameter;
        // the old POST form often came back as a non-JSON error page and the parse failed.
        String url = venista.app.sec.Vt.g(8)
                + "&tl=" + URLEncoder.encode(to, "UTF-8")
                + "&q=" + URLEncoder.encode(text, "UTF-8");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = in.read(buffer)) > 0) bytes.write(buffer, 0, n);
            }
            JSONArray parts = new JSONArray(bytes.toString("UTF-8")).getJSONArray(0);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONArray seg = parts.optJSONArray(i);
                if (seg != null && seg.length() > 0 && !seg.isNull(0)) out.append(seg.getString(0));
            }
            return out.toString();
        } finally {
            c.disconnect();
        }
    }
}
