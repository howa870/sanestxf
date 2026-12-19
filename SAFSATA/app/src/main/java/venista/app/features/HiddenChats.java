package venista.app.features;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import venista.app.diag.Diag;

/**
 * Hidden chats, kept on this phone only: the chats' names, the secret code typed into the inbox
 * search to see them, and whether their notifications are muted or shown without name and text.
 * Also the target of the hidden_chats patch, which routes Instagram's notifications through
 * {@link #notify} so a hidden chat never shows its name or words there.
 */
public final class HiddenChats {
    private static final String PREFS = "ifl_hidden_chats";
    private static final String KEY_LEGACY_CODE = "code";
    private static final String KEY_CODE_HASH = "code_hash";
    private static final String KEY_CODE_SALT = "code_salt";
    private static final String KEY_CODE_ITERS = "code_iters";
    private static final String KEY_CODE_VER = "code_ver";
    private static final int CODE_VER_PBKDF2 = 1;
    private static final int PBKDF2_ITERS = 120000;
    private static final int PBKDF2_KEY_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final String PBKDF2_ALGO = "PBKDF2WithHmacSHA256";
    public static final String DEFAULT_CODE = "..سيف";
    public static final String MASKED_CODE = "••••";

    private static volatile Set<String> names;
    private static final SecureRandom RNG = new SecureRandom();

    private HiddenChats() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Context app() {
        try {
            return (Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        } catch (Throwable t) {
            return null;
        }
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** Without spaces, direction marks and zero-width characters; Arabic and Latin dots alike. */
    public static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\s\\u200b-\\u200f\\u061c\\u2066-\\u2069\\ufeff]", "")
                .replace('\u06d4', '.').replace('\u3002', '.').replace('\u066b', '.').replace('\u066c', '.')
                .replace('\u2024', '.').replace('\u00b7', '.').replace('\u2022', '.').replace('\uff0e', '.')
                .replace('\u06cc', '\u064a').replace('\u0649', '\u064a').replace('\u06a9', '\u0643')
                .toLowerCase(Locale.ROOT).replace("\u0640", "");
    }

    /**
     * In a right-to-left field "..سيف" and "سيف.." look the same, so dots typed after the word
     * count as well as dots typed before it.
     */
    public static String swapEnds(String code) {
        int i = 0;
        while (i < code.length() && !Character.isLetterOrDigit(code.charAt(i))) i++;
        if (i > 0) return code.substring(i) + code.substring(0, i);
        int j = code.length();
        while (j > 0 && !Character.isLetterOrDigit(code.charAt(j - 1))) j--;
        return code.substring(j) + code.substring(0, j);
    }

    private static byte[] deriveHash(String normalized, byte[] salt, int iters) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(normalized.toCharArray(), salt, iters, PBKDF2_KEY_BITS);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance(PBKDF2_ALGO);
            return skf.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static boolean verifyStored(SharedPreferences p, String candidate) {
        if (candidate == null || candidate.isEmpty()) return false;
        int ver = p.getInt(KEY_CODE_VER, 0);
        String hashB64 = p.getString(KEY_CODE_HASH, null);
        String saltB64 = p.getString(KEY_CODE_SALT, null);
        int iters = p.getInt(KEY_CODE_ITERS, 0);
        if (ver != CODE_VER_PBKDF2 || hashB64 == null || saltB64 == null || iters <= 0) {
            return false;
        }
        try {
            byte[] expected = Base64.decode(hashB64, Base64.NO_WRAP);
            byte[] salt = Base64.decode(saltB64, Base64.NO_WRAP);
            byte[] actual = deriveHash(candidate, salt, iters);
            return MessageDigest.isEqual(expected, actual);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean persistHashedCode(SharedPreferences p, String normalized) {
        if (normalized == null || normalized.isEmpty()) return false;
        try {
            byte[] salt = new byte[SALT_BYTES];
            RNG.nextBytes(salt);
            byte[] hash = deriveHash(normalized, salt, PBKDF2_ITERS);
            String hashB64 = Base64.encodeToString(hash, Base64.NO_WRAP);
            String saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP);
            boolean saved = p.edit()
                    .putString(KEY_CODE_HASH, hashB64)
                    .putString(KEY_CODE_SALT, saltB64)
                    .putInt(KEY_CODE_ITERS, PBKDF2_ITERS)
                    .putInt(KEY_CODE_VER, CODE_VER_PBKDF2)
                    .commit();
            return saved && verifyStored(p, normalized);
        } catch (Throwable t) {
            return false;
        }
    }

    private static void migrateLegacyCodeIfNeeded(SharedPreferences p) {
        if (!p.contains(KEY_LEGACY_CODE)) return;
        String legacy = p.getString(KEY_LEGACY_CODE, null);
        if (legacy == null || legacy.trim().isEmpty()) {
            p.edit().remove(KEY_LEGACY_CODE).commit();
            return;
        }
        String normalized = clean(legacy);
        if (verifyStored(p, normalized) || persistHashedCode(p, normalized)) {
            if (verifyStored(p, normalized)) {
                p.edit().remove(KEY_LEGACY_CODE).commit();
            }
        }
    }

    public static Set<String> names() {
        Set<String> n = names;
        if (n == null) {
            Context c = app();
            n = c == null ? Collections.<String>emptySet()
                    : Collections.unmodifiableSet(new HashSet<>(prefs(c).getStringSet("names", Collections.<String>emptySet())));
            names = n;
        }
        return n;
    }

    /** The hidden chat's name found in this text (a row's description, a notification), or null. */
    public static String match(String text) {
        Set<String> n = names();
        if (n.isEmpty() || text == null || text.isEmpty()) return null;
        String t = norm(text);
        for (String name : n) {
            String k = norm(name);
            if (k.length() >= 2 && t.contains(k)) return name;
        }
        return null;
    }

    public static boolean isHidden(String name) {
        String k = norm(name);
        for (String n : names()) if (norm(n).equals(k)) return true;
        return false;
    }

    public static void hide(Context c, String name) {
        Set<String> n = new HashSet<>(names());
        n.add(name.trim());
        prefs(c).edit().putStringSet("names", n).apply();
        names = Collections.unmodifiableSet(n);
        Diag.note("hidden.chats", "count=" + n.size());
    }

    public static void unhide(Context c, String name) {
        Set<String> n = new HashSet<>();
        for (String x : names()) if (!norm(x).equals(norm(name))) n.add(x);
        prefs(c).edit().putStringSet("names", n).apply();
        names = Collections.unmodifiableSet(n);
    }

    public static void unhideAll(Context c) {
        prefs(c).edit().putStringSet("names", new HashSet<String>()).apply();
        names = Collections.emptySet();
    }

    /** Returns masked placeholder so the secret code is never exposed to UI or logs. */
    public static String code(Context c) {
        migrateLegacyCodeIfNeeded(prefs(c));
        return MASKED_CODE;
    }

    public static boolean matchesCode(Context c, String input) {
        String typed = clean(input);
        if (typed.length() < 3) return false;
        SharedPreferences p = prefs(c);
        migrateLegacyCodeIfNeeded(p);
        String swapped = swapEnds(typed);

        if (p.contains(KEY_CODE_HASH)) {
            if (verifyStored(p, typed)) return true;
            return !swapped.equals(typed) && verifyStored(p, swapped);
        }

        // If migration failed earlier and legacy plaintext is still preserved, keep matching safely.
        if (p.contains(KEY_LEGACY_CODE)) {
            String legacy = clean(p.getString(KEY_LEGACY_CODE, DEFAULT_CODE));
            if (MessageDigest.isEqual(typed.getBytes(StandardCharsets.UTF_8), legacy.getBytes(StandardCharsets.UTF_8))) {
                return true;
            }
            return !swapped.equals(typed) &&
                    MessageDigest.isEqual(swapped.getBytes(StandardCharsets.UTF_8), legacy.getBytes(StandardCharsets.UTF_8));
        }

        // Default fallback when no custom code has been set yet.
        String def = clean(DEFAULT_CODE);
        if (MessageDigest.isEqual(typed.getBytes(StandardCharsets.UTF_8), def.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        return !swapped.equals(typed) &&
                MessageDigest.isEqual(swapped.getBytes(StandardCharsets.UTF_8), def.getBytes(StandardCharsets.UTF_8));
    }

    public static void setCode(Context c, String code) {
        if (code == null) return;
        String normalized = clean(code.trim());
        if (normalized.length() < 3) return;
        SharedPreferences p = prefs(c);
        if (persistHashedCode(p, normalized) && verifyStored(p, normalized)) {
            p.edit().remove(KEY_LEGACY_CODE).commit();
        }
    }

    /** True: hidden chats' notifications are dropped. False: shown without name and text. */
    public static boolean mute(Context c) {
        return prefs(c).getBoolean("mute", false);
    }

    public static void setMute(Context c, boolean on) {
        prefs(c).edit().putBoolean("mute", on).apply();
    }

    // ---- notifications (called by the patched Instagram code) -------------------------------------

    public static void notify(NotificationManager nm, int id, Notification n) {
        notify(nm, null, id, n);
    }

    public static void notify(NotificationManager nm, String tag, int id, Notification n) {
        Notification out = n;
        try {
            if (n != null && !names().isEmpty()) {
                String who = match(describe(n));
                if (who != null) {
                    Context c = app();
                    if (c != null && mute(c)) {
                        Diag.hit("hidden.notification_muted");
                        return;
                    }
                    out = anonymous(c, n);
                    Diag.hit("hidden.notification_masked");
                }
            }
        } catch (Throwable t) {
            Diag.fail("hidden.error", t);
            out = n;
        }
        nm.notify(tag, id, out);
    }

    /** Everything a notification says: titles, text, conversation name and each message's sender. */
    private static String describe(Notification n) {
        StringBuilder sb = new StringBuilder();
        Bundle e = n.extras;
        if (e != null) {
            for (String k : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT,
                    Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_CONVERSATION_TITLE,
                    Notification.EXTRA_SUMMARY_TEXT}) {
                CharSequence v = e.getCharSequence(k);
                if (v != null) sb.append(v).append('\n');
            }
            Parcelable[] msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (msgs != null) {
                for (Parcelable p : msgs) {
                    if (p instanceof Bundle) {
                        CharSequence s = ((Bundle) p).getCharSequence("sender");
                        if (s != null) sb.append(s).append('\n');
                    }
                }
            }
        }
        if (n.tickerText != null) sb.append(n.tickerText);
        return sb.toString();
    }

    /** The same notification with no name, no words, no picture and no conversation shortcut. */
    private static Notification anonymous(Context c, Notification n) {
        if (c == null) return n;
        Notification.Builder b = Notification.Builder.recoverBuilder(c, n);
        b.setStyle(null);
        b.setContentTitle("Instagram");
        b.setContentText("لديك رسالة جديدة");
        b.setSubText(null);
        b.setTicker(null);
        b.setLargeIcon((android.graphics.drawable.Icon) null);
        b.setPublicVersion(null);
        if (Build.VERSION.SDK_INT >= 30) b.setShortcutId(null);
        if (Build.VERSION.SDK_INT >= 29) b.setLocusId(null);
        Notification out = b.build();
        if (out.extras != null) {
            out.extras.remove(Notification.EXTRA_MESSAGES);
            out.extras.remove(Notification.EXTRA_HISTORIC_MESSAGES);
            out.extras.remove(Notification.EXTRA_CONVERSATION_TITLE);
            out.extras.remove(Notification.EXTRA_PEOPLE_LIST);
        }
        return out;
    }
}
