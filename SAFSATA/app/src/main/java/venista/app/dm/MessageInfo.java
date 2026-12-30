package venista.app.dm;

import android.app.Activity;
import android.app.AlertDialog;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import venista.app.R;
import venista.app.trace.Trace;
import venista.app.ui.InfoSheet;
import venista.app.ui.Txt;

/**
 * Everything Instagram stores about one chat message, read from its own chat database (direct.db)
 * and laid out in an account-card style sheet: type, exact time, sender, ids, the reply it
 * answers, reactions, and every other field of the message, also the ones the chat never shows.
 */
public final class MessageInfo {
    private MessageInfo() {}

    static final class Msg {
        String id, clientId, thread, type, text, sender, json;
        long ts;
    }

    /**
     * @param words   the long-pressed text, or null
     * @param length  the long-pressed voice's m:ss label, or null
     * @param newer   voices of the same length below it
     */
    public static void show(Activity a, String words, String length, int newer) {
        show(a, words, length, newer, -1);
    }

    /** @param mediaNewer for a picture or video: how many media messages the chat shows below it, else -1 */
    public static void show(Activity a, String words, String length, int newer, int mediaNewer) {
        String chatName = venista.app.ui.ChatLayer.currentChat();
        if (a == null) return;
        new Thread(() -> {
            try {
                ChatList.Chat chat = chatName == null || chatName.isEmpty() ? null : ChatList.named(a, chatName);
                List<Msg> recent = load(a, chat == null ? null : chat.id);
                Msg pick = null;
                if (words != null) {
                    String w = words.trim();
                    for (Msg m : recent) if (m.text != null && m.text.trim().equals(w)) { pick = m; break; }
                    if (pick == null) for (Msg m : recent) if (m.text != null && !w.isEmpty() && (m.text.contains(w) || w.contains(m.text.trim()) && m.text.trim().length() > 3)) { pick = m; break; }
                } else if (length != null) {
                    Matcher mm = Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(length);
                    long sec = mm.find() ? Long.parseLong(mm.group(1)) * 60 + Long.parseLong(mm.group(2)) : -1;
                    List<Msg> same = new ArrayList<>();
                    long best = Long.MAX_VALUE;
                    for (Msg m : recent) {
                        if (m.type == null || !m.type.contains("voice")) continue;
                        long d = Math.abs(Math.round(duration(m.json) / 1000.0) - sec);
                        if (d < best) { best = d; same.clear(); }
                        if (d == best) same.add(m);
                    }
                    if (!same.isEmpty()) pick = same.get(Math.min(newer, same.size() - 1));
                } else if (mediaNewer >= 0) {
                    int seen = 0;
                    for (Msg m : recent) {
                        if (!isMedia(m.type)) continue;
                        if (seen++ == mediaNewer) { pick = m; break; }
                    }
                }
                Trace.step("message.info", "chat " + (chat != null ? "known" : "unknown") + ", words=" + (words != null) + " voice=" + (length != null)
                        + " media#" + mediaNewer + " rows=" + recent.size() + " found=" + (pick != null) + (pick != null ? " type=" + pick.type : ""));
                final Msg found = pick;
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (found != null) sheet(a, found);
                    else choose(a, recent);
                });
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("message.info", t);
            }
        }, "IflMessageInfo").start();
    }

    /** The newest messages, newest first, from the open chat when its thread is known. */
    static boolean isMedia(String type) {
        if (type == null) return false;
        String t = type.toLowerCase(java.util.Locale.ROOT);
        return t.equals("media") || t.contains("raven") || t.contains("media_share") || t.contains("clip") || t.contains("animated")
                || t.contains("photo") || t.contains("video") && !t.contains("call");
    }

    private static List<Msg> load(Activity a, String thread) {
        List<Msg> out = new ArrayList<>();
        SQLiteDatabase db = null;
        try {
            File src = a.getDatabasePath("direct.db");
            db = SQLiteDatabase.openDatabase(src.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            String where = thread == null ? "" : " WHERE thread_id=?";
            String[] args = thread == null ? null : new String[]{thread};
            try (Cursor c = db.rawQuery("SELECT server_item_id, client_item_id, thread_id, timestamp, message_type, text, message, user_id FROM messages" + where + " ORDER BY timestamp DESC LIMIT 400", args)) {
                while (c.moveToNext()) out.add(row(c, true));
            } catch (Throwable noUserColumn) {
                try (Cursor c = db.rawQuery("SELECT server_item_id, client_item_id, thread_id, timestamp, message_type, text, message FROM messages" + where + " ORDER BY timestamp DESC LIMIT 400", args)) {
                    while (c.moveToNext()) out.add(row(c, false));
                }
            }
        } catch (Throwable t) {
            Trace.step("message.info", "read failed: " + t);
        } finally {
            if (db != null) try { db.close(); } catch (Throwable ignored) { }
        }
        return out;
    }

    private static Msg row(Cursor c, boolean user) {
        Msg m = new Msg();
        m.id = c.getString(0);
        m.clientId = c.getString(1);
        m.thread = c.getString(2);
        m.ts = c.getLong(3);
        m.type = c.getString(4);
        m.text = c.getString(5);
        m.json = c.getType(6) == Cursor.FIELD_TYPE_BLOB ? new String(c.getBlob(6), StandardCharsets.UTF_8) : c.getString(6);
        if (user) m.sender = c.getString(7);
        return m;
    }

    private static long duration(String json) {
        if (json == null) return 0;
        Matcher m = Pattern.compile("\"duration(?:_ms)?\"\\s*:\\s*(\\d+)").matcher(json);
        long best = 0;
        while (m.find()) best = Math.max(best, Long.parseLong(m.group(1)));
        return best;
    }

    private static String when(long ts) {
        long ms = ts > 100_000_000_000_000L ? ts / 1000 : ts > 100_000_000_000L ? ts : ts * 1000;
        return new SimpleDateFormat("yyyy/MM/dd  HH:mm:ss.SSS", Locale.US).format(new Date(ms));
    }

    private static void choose(Activity a, List<Msg> recent) {
        List<Msg> list = recent.subList(0, Math.min(25, recent.size()));
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Msg m = list.get(i);
            String what = m.text != null && !m.text.isEmpty() ? m.text : "[" + m.type + "]";
            if (what.length() > 50) what = what.substring(0, 48) + "…";
            labels[i] = when(m.ts).substring(11, 19) + "  " + what;
        }
        new AlertDialog.Builder(a)
                .setTitle(Txt.s(R.string.ifl_msg_info_pick))
                .setItems(labels, (d, i) -> sheet(a, list.get(i)))
                .setNegativeButton(Txt.s(android.R.string.cancel), null)
                .show();
    }

    private static void sheet(Activity a, Msg m) {
        List<InfoSheet.Row> rows = new ArrayList<>();
        rows.add(new InfoSheet.Row(Txt.s(R.string.ifl_msg_info_type), String.valueOf(m.type), false));
        rows.add(new InfoSheet.Row(Txt.s(R.string.ifl_msg_info_time), when(m.ts), false));
        if (m.text != null && !m.text.isEmpty()) rows.add(new InfoSheet.Row(Txt.s(R.string.ifl_msg_info_text), m.text, true));
        if (m.sender != null) rows.add(new InfoSheet.Row(Txt.s(R.string.ifl_msg_info_sender), m.sender, false));
        rows.add(new InfoSheet.Row("message id", String.valueOf(m.id), false));
        if (m.clientId != null) rows.add(new InfoSheet.Row("client id", m.clientId, false));
        rows.add(new InfoSheet.Row("thread id", String.valueOf(m.thread), false));
        StringBuilder all = new StringBuilder();
        try {
            if (m.json != null && m.json.startsWith("{")) InfoSheet.addJson(m.json, rows);
        } catch (Throwable t) {
            rows.add(new InfoSheet.Row("json", m.json == null ? "-" : m.json, true));
        }
        for (InfoSheet.Row r : rows) all.append(r.label).append(": ").append(r.copy).append('\n');
        Trace.step("message.info", "shown " + rows.size() + " rows for " + m.type);
        InfoSheet.show(a, null, Txt.s(R.string.ifl_msg_info), null, rows, all.toString().trim());
    }


    /** Everything Instagram stores about one chat (its row in direct.db), and its account's data. */
    public static void showChat(Activity a, String name) {
        if (a == null) return;
        new Thread(() -> {
            try {
                ChatList.Chat c = ChatList.named(a, name);
                Trace.step("chat.info", "chat found=" + (c != null));
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    List<InfoSheet.Row> rows = new ArrayList<>();
                    rows.add(new InfoSheet.Row(Txt.s(R.string.ifl_chat_info_name), name, false));
                    if (c != null) {
                        if (c.id != null) rows.add(new InfoSheet.Row("thread id", c.id, false));
                        InfoSheet.addJson(c.json, rows);
                    }
                    String user = c != null && c.usernames.size() == 1 ? c.usernames.get(0) : null;
                    String extra = user == null ? null : venista.app.features.UserData.json(user);
                    if (extra != null) InfoSheet.addJson(extra, rows);
                    StringBuilder all = new StringBuilder();
                    for (InfoSheet.Row r : rows) all.append(r.label).append(": ").append(r.copy).append('\n');
                    InfoSheet.show(a, null, Txt.s(R.string.ifl_chat_info), user, rows, all.toString().trim());
                });
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("chat.info", t);
            }
        }, "IflChatInfo").start();
    }
}
