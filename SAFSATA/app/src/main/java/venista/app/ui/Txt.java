package venista.app.ui;

import android.content.Context;
import android.content.res.Resources;

import java.util.Locale;

/**
 * Looks up the app's own feature text. The words live in an encrypted in-app table (TxtTable),
 * NOT read through the host resource table — inside Instagram a plain resource lookup can answer
 * with Instagram's own string, which is what garbled the added texts. Here each value is decrypted
 * on demand, correct in every language, and never present as readable text in a dump.
 */
public final class Txt {
    private static Context app;

    private Txt() {}

    public static void attach(Context context) {
        app = context.getApplicationContext();
    }

    private static boolean arabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage());
        } catch (Throwable t) {
            return false;
        }
    }

    public static String s(int id) {
        try {
            if (TxtTable.has(id)) {
                String v = TxtTable.get(id, arabic());
                if (v != null && !v.isEmpty()) return v;
            }
        } catch (Throwable ignored) { }
        // fallback for ids not in the table (e.g. android.R.string.*)
        try {
            if ((id >>> 24) == 1) return Resources.getSystem().getString(id);
            return app == null ? "" : app.getString(id);
        } catch (Throwable t) {
            return "";
        }
    }

    public static String s(int id, Object... args) {
        try {
            return String.format(Locale.US, s(id), args);
        } catch (Throwable t) {
            return s(id);
        }
    }

    /** Lets callers wrap any label without caring whether it is already text. */
    public static CharSequence s(CharSequence text) {
        return text;
    }
}
