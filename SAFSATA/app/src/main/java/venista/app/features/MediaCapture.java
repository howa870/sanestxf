package venista.app.features;

import android.app.Application;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.regex.Pattern;

import venista.app.archive.Archive;
import venista.app.trace.Trace;

/**
 * Captures stories and live broadcasts as raw JSON while Instagram's GraphQL trees stream past the
 * badge hook, and keeps them in {@link Archive}. The point (learned from a 0BSD-licensed mod that
 * does the same): resolve mentions, live state, expiry and download URLs from JSON we stored, not
 * from Instagram's live model classes, whose shapes change every release and keep breaking the
 * class-shape finders. JSON field names stay stable even when the classes are renamed.
 */
public final class MediaCapture {
    private MediaCapture() {}

    // keys we probe on a passing tree, hashed the way Instagram's trees look them up
    private static final int ID = "id".hashCode();
    private static final int BROADCAST_ID = "broadcast_id".hashCode();
    private static final int DASH_ABR = "dash_abr_playback_url".hashCode();
    private static final int DASH_PLAYBACK = "dash_playback_url".hashCode();

    private static final Pattern MEDIA_ID_PATTERN = Pattern.compile("\\d+_\\d+");
    private static final int SEEN_MASK = 511;
    // Lock-free identity ring using WeakReference: never acquires a global lock and never calls
    // native Pando TreeJNI.hashCode()/equals() (which can crash on partially initialized/freed trees).
    private static final AtomicReferenceArray<WeakReference<Object>> SEEN = new AtomicReferenceArray<>(SEEN_MASK + 1);
    private static final ConcurrentHashMap<Class<?>, Method> STRING_GETTER = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> JSON_WRITER = new ConcurrentHashMap<>();
    private static final Method NO_METHOD;
    static {
        Method sentinel = null;
        try {
            sentinel = MediaCapture.class.getDeclaredMethod("noMethodSentinel");
        } catch (Throwable ignored) { }
        NO_METHOD = sentinel;
    }
    private static void noMethodSentinel() {}

    // Bounded daemon executor for JSON parsing and SQLite persistence off the UI/Pando hot path.
    private static final ThreadPoolExecutor IO_EXEC = new ThreadPoolExecutor(
            1, 1, 30L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>(64),
            r -> {
                Thread t = new Thread(r, "IflMediaCapture");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            },
            new ThreadPoolExecutor.DiscardOldestPolicy());

    private static volatile Application cachedApp;
    private static final AtomicInteger stories = new AtomicInteger();
    private static final AtomicInteger lives = new AtomicInteger();
    // Instagram looks up many keys on the same tree back-to-back; a per-thread WeakReference
    // collapses that run to a reference compare without pinning old trees in memory.
    private static final ThreadLocal<WeakReference<Object>> LAST = new ThreadLocal<>();

    private static boolean markSeen(Object tree) {
        int idx = System.identityHashCode(tree) & SEEN_MASK;
        WeakReference<Object> existing = SEEN.get(idx);
        if (existing != null && existing.get() == tree) return false;
        SEEN.set(idx, new WeakReference<>(tree));
        return true;
    }

    /**
     * Cheap per-tree gate, then capture. Called for every GraphQL boolean lookup via the badge hook,
     * so it must stay cheap: a reference compare, then for new trees one map check and — only for
     * the few media trees — a couple of string probes.
     */
    public static void consider(Object tree) {
        if (tree == null) return;
        try {
            WeakReference<Object> lastRef = LAST.get();
            if (lastRef != null && lastRef.get() == tree) return;
            LAST.set(new WeakReference<>(tree));
            if (!markSeen(tree)) return;
            Method g = stringGetter(tree.getClass());
            if (g == null) return;
            String bcast = str(g, tree, BROADCAST_ID);
            String dash = bcast != null ? null : str(g, tree, DASH_ABR);
            if (dash == null && bcast == null) dash = str(g, tree, DASH_PLAYBACK);
            if (bcast != null || dash != null) { captureLive(tree); return; }

            String id = str(g, tree, ID);
            // a media id is strictly "<mediaPk>_<userPk>" (both numeric) — this rejects junk like
            // "control_center" or sticker ids that merely contain an underscore
            if (id != null && MEDIA_ID_PATTERN.matcher(id).matches()) captureStory(tree, id);
        } catch (Throwable ignored) { }
    }

    private static void captureStory(Object tree, final String id) {
        // Extract JSON on the owning thread so native Pando trees are never touched off-thread,
        // then parse JSON and write SQLite on the bounded background executor.
        final String json = toJson(tree);
        if (json == null || json.length() < 4) return;
        try {
            IO_EXEC.execute(() -> {
                try {
                    JSONObject o = new JSONObject(json);
                    String user = findUsername(o);
                    long expire = o.optLong("expiring_at", o.optLong("expiring_at_seconds", 0));
                    Application app = app();
                    if (app != null) Archive.get(app).putStory(id, user, expire, json);
                    int n = stories.incrementAndGet();
                    if (n <= 3 || n % 25 == 0)
                        Trace.step("cache.story", "stored #" + n + " media=" + id + " @" + user + " mentions=" + mentionsIn(json).size());
                    if (n <= 2) dumpStructure("story", o, json);
                } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    private static void captureLive(Object tree) {
        final String json = toJson(tree);
        if (json == null || json.length() < 4) return;
        try {
            IO_EXEC.execute(() -> {
                try {
                    JSONObject o = new JSONObject(json);
                    String bid = o.optString("broadcast_id", o.optString("id", null));
                    String user = findUsername(o);
                    String status = o.optString("broadcast_status", o.optString("status", null));
                    long viewers = o.optLong("viewer_count", o.optLong("view_count", 0));
                    Application app = app();
                    if (app != null && bid != null) Archive.get(app).putLive(bid, user, status, viewers, json);
                    int n = lives.incrementAndGet();
                    if (n <= 3 || n % 10 == 0)
                        Trace.step("cache.live", "stored #" + n + " bid=" + bid + " @" + user + " status=" + status + " viewers=" + viewers);
                } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    /**
     * Persist the mentions a story showed on screen, so they survive the viewer and build a
     * who-mentioned-whom history resolvable later from JSON — the same store the capture path uses.
     */
    public static void rememberStoryMentions(String owner, List<String> names, long ageSeconds) {
        if (owner == null || names == null || names.isEmpty()) return;
        Application app = app();
        if (app == null) return;
        try {
            JSONObject o = new JSONObject();
            o.put("username", owner);
            JSONArray arr = new JSONArray();
            for (String n : names) {
                JSONObject u = new JSONObject().put("username", n);
                arr.put(new JSONObject().put("mention", new JSONObject().put("user", u)));
            }
            o.put("tappable_objects", arr);
            long taken = ageSeconds >= 0 ? System.currentTimeMillis() / 1000 - ageSeconds : 0;
            // one row per owner per hour-bucket, so re-reads of the same open story overwrite
            String key = owner.toLowerCase(Locale.ROOT) + "|" + (taken / 3600);
            Archive.get(app).putStory(key, owner, taken + 86400, o.toString());
        } catch (Throwable ignored) { }
    }

    private static final AtomicInteger reels = new AtomicInteger();

    /**
     * Called by the reel_cache_capture patch with Instagram's own list of reel items (one per user's
     * story tray entry) as it caches them. Each item is a Pando tree carrying the owner, the story
     * media with its tappable mentions, expiry, and a broadcast object when the user is live.
     */
    public static void considerReels(java.util.List<?> items) {
        if (items == null) return;
        for (Object item : items) {
            try { considerReel(item); } catch (Throwable ignored) { }
        }
    }

    private static void considerReel(Object item) {
        if (item == null) return;
        if (!markSeen(item)) return; // same reel reached via another hook/frame
        final String json = toJson(item);
        if (json == null || json.length() < 4) return;
        try {
            IO_EXEC.execute(() -> {
                try {
                    JSONObject o = new JSONObject(json);
                    String owner = findUsername(o);
                    Application app = app();
                    if (app == null) return;
                    // store the whole reel JSON per owner (mentions/expiry resolved from it later)
                    if (owner != null) {
                        long expire = o.optLong("expiring_at", o.optLong("latest_reel_media", 0));
                        Archive.get(app).putStory("reel|" + owner, owner, expire, json);
                    }
                    // a live user has a broadcast object somewhere in the reel
                    JSONObject b = findBroadcast(o);
                    if (b != null) {
                        String bid = b.optString("id", b.optString("broadcast_id", null));
                        String status = b.optString("broadcast_status", b.optString("dash_playback_url", null) != null ? "active" : null);
                        long viewers = b.optLong("viewer_count", 0);
                        String bUser = findUsername(b);
                        Archive.get(app).putLive(bid != null ? bid : "reel|" + owner, bUser != null ? bUser : owner, status, viewers, b.toString());
                        int ln = lives.incrementAndGet();
                        if (ln <= 5 || ln % 10 == 0)
                            Trace.step("cache.live", "live @" + (bUser != null ? bUser : owner) + " bid=" + bid + " status=" + status);
                    }
                    int rn = reels.incrementAndGet();
                    if (rn <= 5 || rn % 25 == 0)
                        Trace.step("cache.reel", "reel #" + rn + " @" + owner + " mentions=" + mentionsIn(json).size() + (b != null ? " LIVE" : ""));
                } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    // One-time diagnostic: reveal the real JSON shape so owner/mention extraction can be fixed.
    private static void dumpStructure(String tag, JSONObject o, String json) {
        try {
            StringBuilder keys = new StringBuilder();
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                if (keys.length() > 0) keys.append(',');
                keys.append(it.next());
            }
            Trace.step("cache.keys", tag + " top-level keys: " + keys);
            String sample = json.length() > 1200 ? json.substring(0, 1200) + "…" : json;
            Trace.step("cache.sample", tag + " " + sample);
        } catch (Throwable ignored) { }
    }

    // Finds a nested broadcast object (has broadcast_id / dash url) anywhere in the reel JSON.
    private static JSONObject findBroadcast(Object node) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            if (o.has("broadcast_id") || o.has("dash_abr_playback_url") || o.has("dash_playback_url")
                    || (o.has("broadcast_status") && o.has("id"))) return o;
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                JSONObject r = findBroadcast(o.opt(it.next()));
                if (r != null) return r;
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = findBroadcast(a.opt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    /** Usernames (lowercase) that Instagram showed us are live, for badging search results. */
    public static Set<String> liveUsernames() {
        Application app = app();
        return app == null ? Collections.emptySet() : Archive.get(app).liveUsernames();
    }

    /** Usernames mentioned across a user's stored stories, resolved from the JSON we kept. */
    public static List<String> mentionsOf(String username) {
        Application app = app();
        if (app == null) return Collections.emptyList();
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        for (String json : Archive.get(app).storiesOf(username)) all.addAll(mentionsIn(json));
        return new ArrayList<>(all);
    }

    /** Pulls mentioned usernames out of one story's JSON (tappable mention stickers / reshares). */
    public static List<String> mentionsIn(String json) {
        List<String> out = new ArrayList<>();
        if (json == null) return out;
        try { collectMentions(new JSONObject(json), out, false); } catch (Throwable ignored) { }
        return out;
    }

    // Walk the JSON; collect "username" values that sit inside a mention/tappable context.
    private static void collectMentions(Object node, List<String> out, boolean inMention) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            if (inMention) {
                String u = findUsername(o);
                if (u != null && !out.contains(u)) out.add(u);
            }
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                String lk = k.toLowerCase(Locale.ROOT);
                boolean m = inMention || lk.contains("mention") || lk.equals("tappable_objects")
                        || lk.contains("story_app_attribution");
                collectMentions(o.opt(k), out, m);
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) collectMentions(a.opt(i), out, inMention);
        }
    }

    // ---- helpers ----

    private static String findUsername(JSONObject o) {
        if (o == null) return null;
        String direct = o.optString("username", null);
        if (direct != null && !direct.isEmpty()) return direct.toLowerCase(Locale.ROOT);
        for (String key : new String[]{"user", "owner", "reel_owner"}) {
            JSONObject u = o.optJSONObject(key);
            if (u != null) {
                String un = u.optString("username", null);
                if (un != null && !un.isEmpty()) return un.toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    private static String str(Method g, Object tree, int keyHash) {
        try {
            Object v = g.invoke(tree, keyHash);
            return v instanceof String && !((String) v).isEmpty() ? (String) v : null;
        } catch (Throwable t) { return null; }
    }

    private static Method stringGetter(Class<?> c) {
        if (c == null) return null;
        Method cached = STRING_GETTER.get(c);
        if (cached != null) return cached == NO_METHOD ? null : cached;
        Method found = null;
        for (String name : new String[]{"getOptionalStringValueByHashCode", "getStringValueByHashCode"}) {
            try { found = c.getMethod(name, int.class); break; } catch (NoSuchMethodException ignored) { }
        }
        if (found != null) {
            STRING_GETTER.putIfAbsent(c, found);
            return found;
        }
        if (NO_METHOD != null) STRING_GETTER.putIfAbsent(c, NO_METHOD);
        return null;
    }

    /** Serialize an Instagram Pando/Tree object to JSON via its own json-returning method. */
    private static String toJson(Object tree) {
        try {
            Class<?> tc = tree.getClass();
            Method m = JSON_WRITER.get(tc);
            if (m == null) {
                Method found = null;
                for (Class<?> c = tc; c != null && found == null; c = c.getSuperclass()) {
                    for (Method x : c.getDeclaredMethods()) {
                        if (x.getReturnType() != String.class) continue;
                        if (!x.getName().toLowerCase(Locale.ROOT).contains("json")) continue;
                        boolean ok = true;
                        for (Class<?> p : x.getParameterTypes()) if (p != boolean.class) ok = false;
                        if (ok) { found = x; break; }
                    }
                }
                if (found != null) {
                    found.setAccessible(true);
                    JSON_WRITER.putIfAbsent(tc, found);
                    m = found;
                } else {
                    if (NO_METHOD != null) JSON_WRITER.putIfAbsent(tc, NO_METHOD);
                    return null;
                }
            }
            if (m == NO_METHOD) return null;
            Object[] args = new Object[m.getParameterCount()];
            for (int i = 0; i < args.length; i++) args[i] = Boolean.FALSE;
            Object out = m.invoke(tree, args);
            return out instanceof String ? (String) out : null;
        } catch (Throwable t) { return null; }
    }

    private static Application app() {
        Application a = cachedApp;
        if (a != null) return a;
        try {
            a = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (a != null) cachedApp = a;
            return a;
        } catch (Throwable t) { return null; }
    }
}
