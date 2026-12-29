package venista.app.features;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import venista.app.diag.Diag;

/**
 * Local per-chat custom notification sounds and incoming call notification alerts.
 * Runs exclusively inside {@link HiddenChats#notify} AFTER hidden-chat privacy muting/masking,
 * so hidden chats stay strictly protected and no extra Smali hooks are needed.
 */
public final class ChatNotifyRules {
    public static final String PREFS = "ifl_chat_notify";
    private static final String KEY_SOUNDS = "sounds_json";
    private static final String KEY_CALL_CHATS = "call_chats_json";
    private static final String CALL_CHANNEL = "instavion_call_alerts";

    private ChatNotifyRules() {}

    public static final class SoundRule {
        public final String username;
        public final String uri;
        public final String label;

        public SoundRule(String username, String uri, String label) {
            this.username = username;
            this.uri = uri;
            this.label = label;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String norm(String user) {
        if (user == null) return "";
        String s = user.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("@")) s = s.substring(1);
        return s;
    }

    public static List<SoundRule> allSounds(Context c) {
        List<SoundRule> out = new ArrayList<>();
        if (c == null) return out;
        try {
            String raw = prefs(c).getString(KEY_SOUNDS, "{}");
            JSONObject obj = new JSONObject(raw == null ? "{}" : raw);
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject v = obj.optJSONObject(k);
                if (v == null) continue;
                String uri = v.optString("uri", "");
                if (!uri.isEmpty()) {
                    out.add(new SoundRule(k, uri, v.optString("label", "")));
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public static void setSound(Context c, String username, String uriString, String label) {
        if (c == null) return;
        String u = norm(username);
        if (u.isEmpty()) return;
        try {
            SharedPreferences p = prefs(c);
            JSONObject obj = new JSONObject(p.getString(KEY_SOUNDS, "{}"));
            if (uriString == null || uriString.trim().isEmpty()) {
                obj.remove(u);
            } else {
                JSONObject v = new JSONObject();
                v.put("uri", uriString.trim());
                v.put("label", label == null ? "" : label.trim());
                obj.put(u, v);
            }
            p.edit().putString(KEY_SOUNDS, obj.toString()).apply();
        } catch (Throwable t) {
            Diag.fail("chat.notify.save", t);
        }
    }

    public static void removeSound(Context c, String username) {
        setSound(c, username, null, null);
    }

    public static void setCallHighlight(Context c, String username, boolean on) {
        if (c == null) return;
        String u = norm(username);
        if (u.isEmpty()) return;
        try {
            SharedPreferences p = prefs(c);
            JSONObject obj = new JSONObject(p.getString(KEY_CALL_CHATS, "{}"));
            if (on) obj.put(u, true);
            else obj.remove(u);
            p.edit().putString(KEY_CALL_CHATS, obj.toString()).apply();
        } catch (Throwable ignored) { }
    }

    /** Called by HiddenChats.notify() ONLY after hidden-chat muting/masking succeeds. */
    public static Notification apply(Context c, NotificationManager nm, Notification n, String describedText) {
        if (c == null || nm == null || n == null) return n;
        try {
            String hay = describedText == null ? "" : describedText.toLowerCase(Locale.ROOT);
            boolean callEnabled = Features.get(c, Features.CALL_ALERTS);
            boolean soundEnabled = Features.get(c, Features.CUSTOM_CHAT_SOUNDS);
            if (!callEnabled && !soundEnabled) return n;

            // 1) Incoming call notification alert highlighting (uses Android's CATEGORY_CALL)
            if (callEnabled && isCallNotification(n, hay)) {
                return applyCallAlert(c, nm, n);
            }

            // 2) Per-chat custom sound (matched by username/display name in notification text)
            if (soundEnabled && !hay.isEmpty()) {
                List<SoundRule> rules = allSounds(c);
                for (SoundRule r : rules) {
                    if (r.username.isEmpty()) continue;
                    if (containsToken(hay, r.username)) {
                        return applySound(c, nm, n, r);
                    }
                }
            }
        } catch (Throwable t) {
            Diag.fail("chat.notify.apply", t);
        }
        return n;
    }

    private static boolean containsToken(String text, String user) {
        int idx = text.indexOf(user);
        while (idx >= 0) {
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            int end = idx + user.length();
            boolean rightOk = end >= text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (leftOk && rightOk) return true;
            idx = text.indexOf(user, idx + 1);
        }
        return false;
    }

    private static boolean isCallNotification(Notification n, String hay) {
        if (Build.VERSION.SDK_INT >= 21 && Notification.CATEGORY_CALL.equals(n.category)) return true;
        return hay.contains("incoming video call")
                || hay.contains("incoming audio call")
                || hay.contains("is calling")
                || hay.contains("مكالمة فيديو واردة")
                || hay.contains("مكالمة صوتية واردة")
                || hay.contains("يتصل بك");
    }

    private static Notification applyCallAlert(Context c, NotificationManager nm, Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = nm.getNotificationChannel(CALL_CHANNEL);
                if (ch == null) {
                    ch = new NotificationChannel(CALL_CHANNEL,
                            "INSTAVION Call Alerts",
                            NotificationManager.IMPORTANCE_HIGH);
                    ch.enableVibration(true);
                    ch.enableLights(true);
                    nm.createNotificationChannel(ch);
                }
                Notification.Builder b = Notification.Builder.recoverBuilder(c, n);
                b.setChannelId(CALL_CHANNEL);
                return b.build();
            } else {
                Notification.Builder b = Notification.Builder.recoverBuilder(c, n);
                b.setPriority(Notification.PRIORITY_HIGH);
                b.setDefaults(Notification.DEFAULT_ALL);
                return b.build();
            }
        } catch (Throwable ignored) {
            return n;
        }
    }

    private static Notification applySound(Context c, NotificationManager nm, Notification n, SoundRule rule) {
        try {
            Uri uri = Uri.parse(rule.uri);
            if (Build.VERSION.SDK_INT >= 26) {
                String chId = "ifl_chat_snd_" + Integer.toHexString(rule.uri.hashCode());
                NotificationChannel existing = nm.getNotificationChannel(chId);
                if (existing == null) {
                    String name = rule.label == null || rule.label.isEmpty()
                            ? ("Chat: @" + rule.username)
                            : ("Chat: " + rule.label);
                    NotificationChannel ch = new NotificationChannel(chId, name, NotificationManager.IMPORTANCE_HIGH);
                    AudioAttributes aa = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    ch.setSound(uri, aa);
                    ch.enableVibration(true);
                    nm.createNotificationChannel(ch);
                }
                Notification.Builder b = Notification.Builder.recoverBuilder(c, n);
                b.setChannelId(chId);
                return b.build();
            } else {
                Notification.Builder b = Notification.Builder.recoverBuilder(c, n);
                b.setSound(uri);
                return b.build();
            }
        } catch (Throwable ignored) {
            return n;
        }
    }
}
