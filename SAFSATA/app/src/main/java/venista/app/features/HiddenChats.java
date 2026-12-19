package venista.app.features;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import venista.app.diag.Diag;

/**
 * Hidden chats, kept on this phone only: the chats' names, the secret code typed into the inbox
 * search to see them, and whether their notifications are muted or shown without name and text.
 * Also the target of the hidden_chats patch, which routes Instagram's notifications through
 * {@link #notify} so a hidden chat never shows its name or words there.
 */
public final class HiddenChats {
    private static final String PREFS = "ifl_hidden_chats";
    public static final String DEFAULT_CODE = "..سيف";

    private static volatile Set<String> names;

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

    public static String code(Context c) {
        return prefs(c).getString("code", DEFAULT_CODE);
    }

    public static void setCode(Context c, String code) {
        prefs(c).edit().putString("code", code.trim()).apply();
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
