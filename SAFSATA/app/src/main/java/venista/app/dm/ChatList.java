package venista.app.dm;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The chats in Instagram's own chat database (direct.db): names and everything stored about them. */
public final class ChatList {
    public static final class Chat {
        public String id, title, json;
        public List<String> usernames = new ArrayList<>();
    }

    private ChatList() {}

    public static List<Chat> all(Context c) {
        List<Chat> out = new ArrayList<>();
        SQLiteDatabase db = null;
        try {
            File src = c.getDatabasePath("direct.db");
            db = SQLiteDatabase.openDatabase(src.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            try (Cursor cur = db.rawQuery("SELECT * FROM threads", null)) {
                int idCol = cur.getColumnIndex("thread_id");
                while (cur.moveToNext()) {
                    Chat ch = new Chat();
                    ch.id = idCol >= 0 ? cur.getString(idCol) : null;
                    for (int i = 0; i < cur.getColumnCount(); i++) {
                        String v;
                        if (cur.getType(i) == Cursor.FIELD_TYPE_STRING) v = cur.getString(i);
                        else if (cur.getType(i) == Cursor.FIELD_TYPE_BLOB) v = new String(cur.getBlob(i), java.nio.charset.StandardCharsets.UTF_8);
                        else continue;
                        if (v == null || !v.startsWith("{") || !v.contains("thread_title")) continue;
                        ch.json = v;
                        try {
                            JSONObject o = new JSONObject(v);
                            ch.title = o.optString("thread_title", null);
                            JSONArray users = o.optJSONArray("users");
                            if (users != null) for (int k = 0; k < users.length(); k++) {
                                JSONObject u = users.optJSONObject(k);
                                if (u != null && u.has("username")) ch.usernames.add(u.optString("username"));
                            }
                        } catch (Throwable ignored) { }
                        break;
                    }
                    if (ch.title != null && !ch.title.isEmpty()) out.add(ch);
                }
            }
        } catch (Throwable t) {
            venista.app.trace.Trace.step("chats", "read failed: " + t);
        } finally {
            if (db != null) try { db.close(); } catch (Throwable ignored) { }
        }
        return out;
    }

    public static Chat named(Context c, String name) {
        if (name == null) return null;
        String n = name.trim();
        for (Chat ch : all(c)) {
            if (n.equalsIgnoreCase(ch.title)) return ch;
            for (String u : ch.usernames) if (n.equalsIgnoreCase(u)) return ch;
        }
        return null;
    }
}
