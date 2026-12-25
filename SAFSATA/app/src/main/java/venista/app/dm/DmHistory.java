package venista.app.dm;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.HandlerThread;

import venista.app.diag.Diag;
import venista.app.features.Features;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps a private copy of the chat messages that Instagram has stored on this phone, so messages
 * that the other person later deletes or edits can still be read here.
 *
 * It only reads Instagram's own local chat database (direct.db) from inside the app, compares it
 * with its own copy every few seconds, and never sends anything anywhere. A message counts as
 * deleted when it disappears from a conversation while newer-or-equal messages of that same
 * conversation are still stored (so messages that are simply trimmed from the cache are not
 * reported). Edits are recorded as the text before and after.
 */
public final class DmHistory {
    public static final int OK = 0, EDITED = 1, DELETED = 2;
    private static final long INTERVAL_MS = 10_000;
    private static final int MAX_ROWS = 60_000;

    private static volatile Application app;
    private static HandlerThread thread;
    private static Handler handler;
    private static Store store;

    private DmHistory() {}

    public static synchronized void start(Application application) {
        if (thread != null) return;
        app = application;
        thread = new HandlerThread("IflDmHistory");
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                try { if (Features.get(app, Features.DM_SAVE)) scan(app); }
                catch (Throwable t) { Diag.note("dm.history", "scan failed: " + t); }
                handler.postDelayed(this, INTERVAL_MS);
            }
        }, 6_000);
    }

    private static long pokedAt;

    /**
     * Called every few seconds while a chat is open: a quick extra scan, so messages that vanish
     * soon after being seen (vanish mode, unsent at once) are kept before they go.
     */
    public static void poke() {
        Handler h = handler;
        long now = android.os.SystemClock.uptimeMillis();
        if (h == null || now - pokedAt < 3000 || app == null) return;
        pokedAt = now;
        h.post(() -> {
            try { if (Features.get(app, Features.DM_SAVE)) scan(app); } catch (Throwable ignored) { }
        });
    }

    // ---- scanning ---------------------------------------------------------------------------------

    private static synchronized void scan(Context context) {
        File src = context.getDatabasePath("direct.db");
        if (!src.isFile()) { Diag.note("dm.history", "direct.db not found"); return; }
        if (store == null) store = new Store(context);
        SQLiteDatabase igdb = null;
        try {
            igdb = SQLiteDatabase.openDatabase(src.getAbsolutePath(), null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);

            // what Instagram holds right now
            Map<String, Row> now = new HashMap<>();
            Map<String, Long> oldestPerThread = new HashMap<>();
            Cursor c = igdb.rawQuery("SELECT server_item_id, client_item_id, thread_id, timestamp, message_type, text, message FROM messages", null);
            try {
                while (c.moveToNext()) {
                    String id = c.getString(0);
                    if (id == null || id.isEmpty()) id = c.getString(1);
                    if (id == null || id.isEmpty()) continue;
                    Row r = new Row();
                    r.id = id;
                    r.thread = c.getString(2);
                    r.ts = c.getLong(3);
                    r.type = c.getString(4);
                    r.text = c.getString(5);
                    if (c.getType(6) == Cursor.FIELD_TYPE_STRING) { r.json = c.getString(6); r.sender = senderOf(r.json); }
                    now.put(id, r);
                    Long old = oldestPerThread.get(r.thread);
                    if (old == null || r.ts < old) oldestPerThread.put(r.thread, r.ts);
                }
            } finally {
                c.close();
            }

            SQLiteDatabase db = store.getWritableDatabase();
            Map<String, Row> mine = new HashMap<>();
            Cursor h = db.rawQuery("SELECT id, thread, ts, type, text, status FROM msg WHERE status != 2", null);
            try {
                while (h.moveToNext()) {
                    Row r = new Row();
                    r.id = h.getString(0); r.thread = h.getString(1); r.ts = h.getLong(2);
                    r.type = h.getString(3); r.text = h.getString(4); r.status = h.getInt(5);
                    mine.put(r.id, r);
                }
            } finally {
                h.close();
            }

            int added = 0, edited = 0, deleted = 0;
            List<String[]> alerts = new ArrayList<>();
            long t = System.currentTimeMillis();
            db.beginTransaction();
            try {
                for (Row r : now.values()) {
                    Row old = mine.get(r.id);
                    if (old == null) {
                        ContentValues v = new ContentValues();
                        v.put("id", r.id); v.put("thread", r.thread); v.put("ts", r.ts); v.put("type", r.type);
                        v.put("text", r.text); v.put("sender", r.sender); v.put("first_seen", t); v.put("status", OK);
                        db.insertWithOnConflict("msg", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                        added++;
                        DmMedia.remember(context, r.id, r.json, r.ts);
                    } else if (goneInPlace(old, r)) {
                        // Instagram keeps the row but empties it ("placeholder"): the message was unsent
                        ContentValues v = new ContentValues();
                        v.put("status", DELETED); v.put("deleted_at", t);
                        db.update("msg", v, "id=?", new String[]{old.id});
                        deleted++;
                        alerts.add(new String[]{"d", old.thread, old.text, old.type, old.id});
                        venista.app.trace.Trace.step("dm.history", "message emptied in place: " + old.type + " -> " + r.type);
                    } else if (r.text != null && old.text != null && !r.text.equals(old.text)) {
                        ContentValues e = new ContentValues();
                        e.put("id", r.id); e.put("old_text", old.text); e.put("new_text", r.text); e.put("at", t);
                        db.insert("edit", null, e);
                        ContentValues v = new ContentValues();
                        v.put("text", r.text); v.put("status", EDITED);
                        db.update("msg", v, "id=?", new String[]{r.id});
                        edited++;
                        alerts.add(new String[]{"e", r.thread, old.text, r.text, r.id});
                    }
                }
                for (Row old : mine.values()) {
                    if (now.containsKey(old.id)) continue;
                    Long oldest = oldestPerThread.get(old.thread);
                    // Only a message that sits inside the part of the conversation that is still
                    // stored can have been deleted; older ones were just trimmed away.
                    if (oldest != null && old.ts >= oldest) {
                        ContentValues v = new ContentValues();
                        v.put("status", DELETED); v.put("deleted_at", t);
                        db.update("msg", v, "id=?", new String[]{old.id});
                        deleted++;
                        alerts.add(new String[]{"d", old.thread, old.text, old.type, old.id});
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            prune(db);
            // the media of messages just found deleted goes to the gallery
            for (String[] al : alerts) if ("d".equals(al[0])) DmMedia.publishDeleted(context, al[4]);
            Diag.note("dm.history", "scan ok: stored=" + now.size() + " new=" + added + " edited=" + edited + " deleted=" + deleted);
            if (deleted > 0) Diag.hit("dm.deleted_found");
            if (!alerts.isEmpty() && Features.get(context, Features.DM_ALERTS)) alert(context, igdb, alerts);
        } catch (Throwable t) {
            Diag.note("dm.history", "scan failed: " + t.getClass().getSimpleName() + " " + t.getMessage());
        } finally {
            if (igdb != null) try { igdb.close(); } catch (Throwable ignored) { }
        }
    }

    private static void prune(SQLiteDatabase db) {
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM msg", null);
        long n = 0;
        try { if (c.moveToFirst()) n = c.getLong(0); } finally { c.close(); }
        if (n > MAX_ROWS) {
            db.execSQL("DELETE FROM msg WHERE status=0 AND id IN (SELECT id FROM msg WHERE status=0 ORDER BY ts ASC LIMIT " + (n - MAX_ROWS) + ")");
        }
    }

    private static String senderOf(String json) {
        try {
            if (json == null || json.length() < 2 || json.charAt(0) != '{') return null;
            JSONObject o = new JSONObject(json);
            if (o.has("user_id")) return String.valueOf(o.get("user_id"));
        } catch (Throwable ignored) { }
        return null;
    }

    /** The same row now stands for an unsent message: its type became a placeholder, or its words went. */
    private static boolean goneInPlace(Row old, Row now) {
        String o = old.type == null ? "" : old.type, n = now.type == null ? "" : now.type;
        if (o.equals(n)) return old.text != null && !old.text.isEmpty() && (now.text == null || now.text.isEmpty()) && "text".equals(n);
        String l = n.toLowerCase(java.util.Locale.ROOT);
        return l.contains("placeholder") || l.contains("deleted") || l.contains("unsen") || l.contains("unavailable") || l.contains("tombstone");
    }

    // ---- notifications ----------------------------------------------------------------------------

    private static final String CHANNEL = "ifl_dm_changes";
    private static int nextId = 7700;

    /** One notification per deleted or edited message; tapping it opens that conversation's history. */
    private static void alert(Context context, SQLiteDatabase igdb, List<String[]> alerts) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                        venista.app.ui.Txt.s(venista.app.R.string.ifl_dmh_title), NotificationManager.IMPORTANCE_HIGH));
            }
            int shown = 0;
            for (String[] a : alerts) {
                if (shown++ >= 8) break; // a wiped conversation must not flood the shade
                boolean del = "d".equals(a[0]);
                String who = threadTitle(igdb, a[1]);
                if (who != null && venista.app.features.HiddenChats.isHidden(who)) continue;
                String title = (del ? "🗑 " + venista.app.ui.Txt.s(venista.app.R.string.ifl_dm_alert_deleted)
                                    : "✏️ " + venista.app.ui.Txt.s(venista.app.R.string.ifl_dm_alert_edited))
                        + (who != null ? " — " + who : "");
                String body = del ? (a[2] != null && !a[2].isEmpty() ? a[2] : "[" + (a[3] == null ? "media" : a[3]) + "]")
                                  : (a[2] + "\n⬇\n" + a[3]);
                Intent open = new Intent();
                open.setClassName(context.getPackageName(), "venista.app.activity.ifl_a_dm_thread");
                open.putExtra("thread", a[1]);
                open.putExtra("focus", a[4]);
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                int id = nextId++;
                PendingIntent pi = PendingIntent.getActivity(context, id, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(context, CHANNEL) : new Notification.Builder(context);
                b.setSmallIcon(context.getApplicationInfo().icon)
                        .setContentTitle(title)
                        .setContentText(body)
                        .setStyle(new Notification.BigTextStyle().bigText(body))
                        .setAutoCancel(true)
                        .setContentIntent(pi)
                        .setWhen(System.currentTimeMillis())
                        .setShowWhen(true);
                nm.notify("ifl_dm", id, b.build());
            }
            Diag.note("dm.alert", "posted " + Math.min(shown, alerts.size()) + " of " + alerts.size());
        } catch (Throwable t) {
            Diag.note("dm.alert", "failed: " + t);
        }
    }

    /** Conversation name as Instagram stored it, or null. */
    private static String threadTitle(SQLiteDatabase igdb, String thread) {
        if (thread == null) return null;
        // The threads table's layout differs between versions, so look through every text column
        // of the row for the JSON that carries the title.
        try (Cursor c = igdb.rawQuery("SELECT * FROM threads WHERE thread_id=? LIMIT 1", new String[]{thread})) {
            if (c.moveToFirst()) {
                for (int i = 0; i < c.getColumnCount(); i++) {
                    if (c.getType(i) != Cursor.FIELD_TYPE_STRING) continue;
                    String v = c.getString(i);
                    if (v == null || !v.contains("thread_title")) continue;
                    String t = new JSONObject(v).optString("thread_title", null);
                    if (t != null && !t.isEmpty()) return t;
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    // ---- reading for the screen -------------------------------------------------------------------

    public static final class Entry {
        public String id, thread, type, text, sender, oldText;
        public long ts, at;
        public int status;
    }

    /** @param filter 0 = deleted and edited, 1 = deleted only, 2 = edited only */
    public static synchronized List<Entry> load(Context context, int filter) {
        List<Entry> out = new ArrayList<>();
        try {
            if (store == null) store = new Store(context.getApplicationContext());
            SQLiteDatabase db = store.getReadableDatabase();
            String where = filter == 1 ? "status=2" : filter == 2 ? "status=1" : "status IN (1,2)";
            Cursor c = db.rawQuery("SELECT id, thread, ts, type, text, sender, status, COALESCE(deleted_at, first_seen) FROM msg WHERE " + where
                    + " ORDER BY COALESCE(deleted_at, first_seen) DESC LIMIT 500", null);
            try {
                while (c.moveToNext()) {
                    Entry e = new Entry();
                    e.id = c.getString(0); e.thread = c.getString(1); e.ts = c.getLong(2); e.type = c.getString(3);
                    e.text = c.getString(4); e.sender = c.getString(5); e.status = c.getInt(6); e.at = c.getLong(7);
                    if (e.status == EDITED) {
                        Cursor ed = db.rawQuery("SELECT old_text, at FROM edit WHERE id=? ORDER BY at ASC LIMIT 1", new String[]{e.id});
                        try { if (ed.moveToFirst()) { e.oldText = ed.getString(0); e.at = ed.getLong(1); } } finally { ed.close(); }
                    }
                    out.add(e);
                }
            } finally {
                c.close();
            }
        } catch (Throwable t) {
            Diag.note("dm.history", "load failed: " + t);
        }
        return out;
    }

    /** Normalizes Instagram microsecond timestamps to milliseconds safely. */
    public static long normalizeMs(long ts) {
        return ts > 100_000_000_000_000L ? ts / 1000L : ts;
    }

    /** Every stored message of one conversation, oldest first. */
    public static synchronized List<Entry> loadThread(Context context, String thread) {
        List<Entry> out = new ArrayList<>();
        try {
            if (store == null) store = new Store(context.getApplicationContext());
            SQLiteDatabase db = store.getReadableDatabase();
            Cursor c = db.rawQuery("SELECT id, thread, ts, type, text, sender, status, COALESCE(deleted_at, first_seen) FROM msg WHERE thread=? ORDER BY ts ASC LIMIT 3000",
                    new String[]{thread});
            try {
                while (c.moveToNext()) {
                    Entry e = new Entry();
                    e.id = c.getString(0); e.thread = c.getString(1); e.ts = c.getLong(2); e.type = c.getString(3);
                    e.text = c.getString(4); e.sender = c.getString(5); e.status = c.getInt(6); e.at = c.getLong(7);
                    if (e.status == EDITED) {
                        Cursor ed = db.rawQuery("SELECT old_text, at FROM edit WHERE id=? ORDER BY at ASC LIMIT 1", new String[]{e.id});
                        try {
                            if (ed.moveToFirst()) {
                                e.oldText = ed.getString(0);
                                e.at = ed.getLong(1);
                            }
                        } finally {
                            ed.close();
                        }
                    }
                    out.add(e);
                }
            } finally {
                c.close();
            }
        } catch (Throwable t) {
            Diag.note("dm.history", "thread load failed: " + t);
        }
        return out;
    }

    /** All earlier versions of one message, oldest first, each as {text before, time}. */
    public static synchronized List<String[]> edits(Context context, String messageId) {
        List<String[]> out = new ArrayList<>();
        try {
            if (store == null) store = new Store(context.getApplicationContext());
            SQLiteDatabase db = store.getReadableDatabase();
            Cursor c = db.rawQuery("SELECT old_text, new_text, at FROM edit WHERE id=? ORDER BY at ASC", new String[]{messageId});
            try {
                while (c.moveToNext()) out.add(new String[]{c.getString(0), c.getString(1), String.valueOf(c.getLong(2))});
            } finally {
                c.close();
            }
        } catch (Throwable t) {
            Diag.note("dm.history", "edits load failed: " + t);
        }
        return out;
    }

    public static synchronized void clear(Context context) {
        try {
            if (store == null) store = new Store(context.getApplicationContext());
            SQLiteDatabase db = store.getWritableDatabase();
            db.execSQL("DELETE FROM msg");
            db.execSQL("DELETE FROM edit");
        } catch (Throwable ignored) { }
    }

    // ---- storage ----------------------------------------------------------------------------------

    private static final class Row {
        String json;
        String id, thread, type, text, sender;
        long ts;
        int status;
    }

    private static final class Store extends SQLiteOpenHelper {
        Store(Context c) { super(c.getApplicationContext(), "ifl_dm_history.db", null, 1); }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE msg (id TEXT PRIMARY KEY, thread TEXT, ts INTEGER, type TEXT, text TEXT, sender TEXT,"
                    + " first_seen INTEGER, status INTEGER DEFAULT 0, deleted_at INTEGER)");
            db.execSQL("CREATE TABLE edit (id TEXT, old_text TEXT, new_text TEXT, at INTEGER)");
            db.execSQL("CREATE INDEX msg_status ON msg(status)");
        }

        @Override public void onUpgrade(SQLiteDatabase db, int o, int n) { }
    }
}
