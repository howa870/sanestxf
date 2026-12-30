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
        public long id;
        public long at;
        public String title, kind, url, saved, details, result;
        public long size;
        public String owner, ext, status, error, uri, kindCode;
        public long takenAt;
        public boolean favorite;
    }

    public static final class StoryMention {
        public String mediaId, owner;
        public long at, expire;
        public List<String> mentions = new ArrayList<>();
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
        super(c.getApplicationContext(), "ifl_archive.db", null, 4);
    }

    public static synchronized Archive get(Context c) {
        if (instance == null) instance = new Archive(c);
        return instance;
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE downloads (id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER, title TEXT, kind TEXT, url TEXT, saved TEXT, size INTEGER, details TEXT, result TEXT)");
        downloadV4Columns(db);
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

    private static void downloadV4Columns(SQLiteDatabase db) {
        String[] alters = {
                "ALTER TABLE downloads ADD COLUMN owner TEXT",
                "ALTER TABLE downloads ADD COLUMN ext TEXT",
                "ALTER TABLE downloads ADD COLUMN taken_at INTEGER",
                "ALTER TABLE downloads ADD COLUMN status TEXT",
                "ALTER TABLE downloads ADD COLUMN error TEXT",
                "ALTER TABLE downloads ADD COLUMN uri TEXT",
                "ALTER TABLE downloads ADD COLUMN favorite INTEGER DEFAULT 0",
                "ALTER TABLE downloads ADD COLUMN kind_code TEXT"
        };
        for (String sql : alters) {
            try { db.execSQL(sql); } catch (Throwable ignored) { }
        }
    }

    @Override public void onUpgrade(SQLiteDatabase db, int o, int n) {
        if (o < 2) visitsTable(db);
        if (o < 3) mediaTables(db);
        if (o < 4) downloadV4Columns(db);
    }

    private final java.util.concurrent.atomic.AtomicInteger storyWrites = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger liveWrites = new java.util.concurrent.atomic.AtomicInteger();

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
            SQLiteDatabase db = getWritableDatabase();
            db.insertWithOnConflict("stories", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            if ((storyWrites.incrementAndGet() % 200) == 0) {
                db.execSQL("DELETE FROM stories WHERE rowid NOT IN (SELECT rowid FROM stories ORDER BY at DESC LIMIT 1500)");
            }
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
            SQLiteDatabase db = getWritableDatabase();
            db.insertWithOnConflict("lives", null, v, SQLiteDatabase.CONFLICT_REPLACE);
            if ((liveWrites.incrementAndGet() % 200) == 0) {
                db.execSQL("DELETE FROM lives WHERE rowid NOT IN (SELECT rowid FROM lives ORDER BY at DESC LIMIT 300)");
            }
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

    /** Recent captured stories that contain at least one mention, newest first. */
    public List<StoryMention> storiesWithMentions() {
        List<StoryMention> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT media_id, username, expire, json, at FROM stories ORDER BY at DESC LIMIT 300", null)) {
            while (c.moveToNext()) {
                String json = c.getString(3);
                List<String> mentions = venista.app.features.MediaCapture.mentionsIn(json);
                if (mentions == null || mentions.isEmpty()) continue;
                StoryMention sm = new StoryMention();
                sm.mediaId = c.getString(0);
                sm.owner = c.getString(1);
                sm.expire = c.getLong(2);
                sm.at = c.getLong(4);
                sm.mentions = mentions;
                out.add(sm);
            }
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
        addDownloadV2(d);
    }

    public long addDownloadV2(Download d) {
        if (d == null) return -1;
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
            v.put("owner", d.owner);
            v.put("ext", d.ext);
            v.put("taken_at", d.takenAt);
            v.put("status", d.status != null ? d.status : ("saved".equals(d.result) ? "ok" : "failed"));
            v.put("error", d.error);
            v.put("uri", d.uri);
            v.put("favorite", d.favorite ? 1 : 0);
            v.put("kind_code", d.kindCode);
            return getWritableDatabase().insert("downloads", null, v);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public List<Download> downloads() {
        return downloadsFiltered("all");
    }

    /** mode: "all", "ok", "favorite", or "failed". */
    public List<Download> downloadsFiltered(String mode) {
        List<Download> out = new ArrayList<>();
        String where = "";
        if ("favorite".equals(mode)) {
            where = " WHERE favorite=1";
        } else if ("failed".equals(mode)) {
            where = " WHERE status='failed' OR (status IS NULL AND (result LIKE 'failed%' OR result='cancelled'))";
        } else if ("ok".equals(mode)) {
            where = " WHERE status='ok' OR (status IS NULL AND result='saved')";
        }
        String sql = "SELECT id, at, title, kind, url, saved, size, details, result, owner, ext, taken_at, status, error, uri, favorite, kind_code FROM downloads"
                + where + " ORDER BY at DESC LIMIT 1000";
        try (Cursor c = getReadableDatabase().rawQuery(sql, null)) {
            while (c.moveToNext()) {
                Download d = new Download();
                d.id = c.getLong(0);
                d.at = c.getLong(1);
                d.title = c.getString(2);
                d.kind = c.getString(3);
                d.url = c.getString(4);
                d.saved = c.getString(5);
                d.size = c.getLong(6);
                d.details = c.getString(7);
                d.result = c.getString(8);
                d.owner = c.getString(9);
                d.ext = c.getString(10);
                d.takenAt = c.getLong(11);
                d.status = c.getString(12);
                if (d.status == null) d.status = "saved".equals(d.result) ? "ok" : "failed";
                d.error = c.getString(13);
                d.uri = c.getString(14);
                d.favorite = c.getInt(15) != 0;
                d.kindCode = c.getString(16);
                out.add(d);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public void setDownloadFavorite(long id, boolean fav) {
        if (id <= 0) return;
        try {
            ContentValues v = new ContentValues();
            v.put("favorite", fav ? 1 : 0);
            getWritableDatabase().update("downloads", v, "id=?", new String[]{String.valueOf(id)});
        } catch (Throwable ignored) { }
    }

    public void deleteDownload(long id) {
        if (id <= 0) return;
        try {
            getWritableDatabase().delete("downloads", "id=?", new String[]{String.valueOf(id)});
        } catch (Throwable ignored) { }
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
