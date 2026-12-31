package venista.app.archive;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Venista's own archive on the phone (ifl_archive.db): every download with all its steps, and
 * the accounts whose full data was read (visible and hidden fields, first and last seen).
 * Deleted and edited messages stay in DmHistory's store; the archive page shows all three.
 */
public final class Archive extends SQLiteOpenHelper {
    private static Archive instance;

    public static final class Download {
        public long at;
        public String title, kind, url, saved, details, result;
        public long size;
    }

    public static final class Person {
        public String username, json;
        public long first, last;
    }

    /** A profile that was opened, or a search that was typed. */
    public static final class Visit {
        public long id, at, left;
        public String kind, username, query, source, json;
    }

    private Archive(Context c) {
        super(c.getApplicationContext(), "ifl_archive.db", null, 3);
    }

    public static synchronized Archive get(Context c) {
        if (instance == null) instance = new Archive(c);
        return instance;
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE downloads (id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER, title TEXT, kind TEXT, url TEXT, saved TEXT, size INTEGER, details TEXT, result TEXT)");
        db.execSQL("CREATE TABLE people (username TEXT PRIMARY KEY, first_seen INTEGER, last_seen INTEGER, json TEXT)");
        visitsTable(db);
        mediaTables(db);
    }

    private static void visitsTable(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS visits (id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER, left_at INTEGER, kind TEXT, username TEXT, query TEXT, source TEXT, json TEXT)");
    }

    // Raw-JSON caches of stories and live broadcasts as they stream past, the same approach that
    // keeps mention/tappable resolution working across Instagram versions: we parse our stored JSON
    // instead of Instagram's live model classes, whose shapes change every release.
    private static void mediaTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS stories (media_id TEXT PRIMARY KEY, username TEXT, expire INTEGER, json TEXT, at INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS lives (broadcast_id TEXT PRIMARY KEY, username TEXT, status TEXT, viewers INTEGER, json TEXT, at INTEGER)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) {
        if (o < 2) visitsTable(db);
        if (o < 3) mediaTables(db);
    }

    /** Stores (or refreshes) one story's raw JSON, keyed by media id. */
    public void putStory(String mediaId, String username, long expire, String json) {
        if (mediaId == null || json == null) return;
        try {
            ContentValues v = new ContentValues();
            v.put("media_id", mediaId);
            if (username != null) v.put("username", username.toLowerCase(java.util.Locale.ROOT));
            v.put("expire", expire);
            v.put("json", json);
            v.put("at", System.currentTimeMillis());
            getWritableDatabase().insertWithOnConflict("stories", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        } catch (Throwable ignored) { }
    }

    /** Stores (or refreshes) one live broadcast's raw JSON, keyed by broadcast id. */
    public void putLive(String broadcastId, String username, String status, long viewers, String json) {
        if (broadcastId == null || json == null) return;
        try {
            ContentValues v = new ContentValues();
            v.put("broadcast_id", broadcastId);
            if (username != null) v.put("username", username.toLowerCase(java.util.Locale.ROOT));
            v.put("status", status);
            v.put("viewers", viewers);
            v.put("json", json);
            v.put("at", System.currentTimeMillis());
            getWritableDatabase().insertWithOnConflict("lives", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        } catch (Throwable ignored) { }
    }

    /** Stored story JSON blobs for a username (most recent first), for mention resolution. */
    public List<String> storiesOf(String username) {
        List<String> out = new ArrayList<>();
        if (username == null) return out;
        try (android.database.Cursor c = getReadableDatabase().rawQuery(
                "SELECT json FROM stories WHERE username=? ORDER BY at DESC LIMIT 50",
                new String[]{username.toLowerCase(java.util.Locale.ROOT)})) {
            while (c.moveToNext()) out.add(c.getString(0));
        } catch (Throwable ignored) { }
        return out;
    }

    /** Usernames currently cached as live (status not ended), most recent first. */
    public java.util.Set<String> liveUsernames() {
        java.util.Set<String> out = new java.util.HashSet<>();
        try (android.database.Cursor c = getReadableDatabase().rawQuery(
                "SELECT DISTINCT username FROM lives WHERE username IS NOT NULL AND (status IS NULL OR status NOT IN ('ended','post_live','hard_delete'))", null)) {
            while (c.moveToNext()) { String u = c.getString(0); if (u != null) out.add(u); }
        } catch (Throwable ignored) { }
        return out;
    }

    public int storyCount() { return count("stories"); }
    public int liveCount() { return count("lives"); }

    private int count(String table) {
        try (android.database.Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM " + table, null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } catch (Throwable ignored) { return 0; }
    }

    /** Adds a visit or search; returns its row id (-1 on failure). */
    public long addVisit(Visit v) {
        try {
            ContentValues c = new ContentValues();
            c.put("at", v.at);
            c.put("left_at", v.left);
            c.put("kind", v.kind);
            c.put("username", v.username);
            c.put("query", v.query);
            c.put("source", v.source);
            c.put("json", v.json);
            return getWritableDatabase().insert("visits", null, c);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Changes some fields of a visit (null values are left as they are). */
    public void updateVisit(long id, Long left, String query, String json) {
        if (id < 0) return;
        try {
            ContentValues c = new ContentValues();
            if (left != null) c.put("left_at", left);
            if (query != null) c.put("query", query);
            if (json != null) c.put("json", json);
            if (c.size() > 0) getWritableDatabase().update("visits", c, "id=?", new String[]{String.valueOf(id)});
        } catch (Throwable ignored) { }
    }

    public List<Visit> visits() {
        List<Visit> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id, at, left_at, kind, username, query, source, json FROM visits ORDER BY at DESC LIMIT 3000", null)) {
            while (c.moveToNext()) {
                Visit v = new Visit();
                v.id = c.getLong(0); v.at = c.getLong(1); v.left = c.getLong(2); v.kind = c.getString(3);
                v.username = c.getString(4); v.query = c.getString(5); v.source = c.getString(6); v.json = c.getString(7);
                out.add(v);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** How many times this account's profile was opened. */
    public int visitCount(String username) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM visits WHERE kind='profile' AND username=?", new String[]{username})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    public void addDownload(Download d) {
        try {
            ContentValues v = new ContentValues();
            v.put("at", d.at);
            v.put("title", d.title);
            v.put("kind", d.kind);
            v.put("url", d.url);
            v.put("saved", d.saved);
            v.put("size", d.size);
            v.put("details", d.details);
            v.put("result", d.result);
            getWritableDatabase().insert("downloads", null, v);
        } catch (Throwable ignored) { }
    }

    public List<Download> downloads() {
        List<Download> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT at, title, kind, url, saved, size, details, result FROM downloads ORDER BY at DESC LIMIT 1000", null)) {
            while (c.moveToNext()) {
                Download d = new Download();
                d.at = c.getLong(0); d.title = c.getString(1); d.kind = c.getString(2); d.url = c.getString(3);
                d.saved = c.getString(4); d.size = c.getLong(5); d.details = c.getString(6); d.result = c.getString(7);
                out.add(d);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public void savePerson(String username, String json) {
        if (username == null || json == null) return;
        try {
            long now = System.currentTimeMillis();
            SQLiteDatabase db = getWritableDatabase();
            ContentValues v = new ContentValues();
            v.put("last_seen", now);
            v.put("json", json);
            if (db.update("people", v, "username=?", new String[]{username}) == 0) {
                v.put("username", username);
                v.put("first_seen", now);
                db.insert("people", null, v);
            }
        } catch (Throwable ignored) { }
    }

    public List<Person> people() {
        List<Person> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT username, first_seen, last_seen, json FROM people ORDER BY last_seen DESC LIMIT 2000", null)) {
            while (c.moveToNext()) {
                Person p = new Person();
                p.username = c.getString(0); p.first = c.getLong(1); p.last = c.getLong(2); p.json = c.getString(3);
                out.add(p);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public void clear(String table) {
        try { getWritableDatabase().delete(table, null, null); } catch (Throwable ignored) { }
    }
}
