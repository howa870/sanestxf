package venista.app.features;

import java.lang.reflect.Field;

import venista.app.diag.Diag;

/**
 * Shows the blue verified badge on your own account, only on this phone (the local_badge patch).
 *
 * Instagram keeps each account in one user object whose "is_verified" field every screen reads.
 * The patch calls {@link #forObject} right before any code reads that field; for your own
 * account (matched by its ID) the field is set to true. Your ID comes from Instagram's own
 * logged-in-user data ({@link #self}). Nothing is sent anywhere: other people see nothing.
 *
 * The two field names below are written in by the patch for this Instagram version.
 */
public final class LocalBadge {
    static String ID_FIELD = "__IFL_BADGE_ID_FIELD__";
    static String VERIFIED_FIELD = "__IFL_BADGE_VERIFIED_FIELD__";
    static String USERNAME_FIELD = "__IFL_BADGE_USERNAME_FIELD__";
    static String BLUE_FIELD = "__IFL_BADGE_BLUE_FIELD__";
    /** Usernames from verified_users.txt in the repository, joined with commas at patch time. */
    static String USERS = "__IFL_BADGE_USERS__";
    /** Instagram's user class (dotted name), written by the patch. */
    static String USER_CLASS = "__IFL_BADGE_USER_CLASS__";
    /** UserSession backing String field name for the numeric logged-in user ID, written by FollowGateHooks. */
    static String SESSION_USER_ID_FIELD = "__IFL_SESSION_USER_ID_FIELD__";
    private static volatile Field nameOnly;
    private static volatile android.app.Application cachedApp;

    /** True for Instagram's user objects. */
    public static boolean isUser(Object o) {
        return o != null && o.getClass().getName().equals(USER_CLASS);
    }

    /** The username of one of Instagram's user objects, or null. Never throws. */
    public static String usernameOf(Object user) {
        if (!isUser(user)) return null;
        try {
            Field f = nameOnly;
            if (f == null) {
                f = user.getClass().getDeclaredField(USERNAME_FIELD);
                f.setAccessible(true);
                nameOnly = f;
            }
            Object v = f.get(user);
            return v instanceof String ? (String) v : null;
        } catch (Throwable t) {
            return null;
        }
    }
    private static volatile java.util.Set<String> listed;
    private static volatile Field usernameField, blueField;

    /** Accounts that get the badge: listed usernames (from the repository file). */
    /**
     * Runs first when Venista starts: the listed accounts and the own username (kept from the
     * last run) are ready before Instagram shows anything, so badges are right from the first screen.
     */
    public static void warm(android.content.Context c) {
        try {
            if (c != null && cachedApp == null && c.getApplicationContext() instanceof android.app.Application) {
                cachedApp = (android.app.Application) c.getApplicationContext();
            }
            String s = c.getSharedPreferences("ifl_badge", 0).getString("self", null);
            if (s != null && selfName == null) selfName = s;
            listed("-");
            Diag.note("badge.warm", "ready at start: own name " + (selfName != null) + ", listed " + (listed == null ? 0 : listed.size()));
        } catch (Throwable t) {
            Diag.fail("badge.warm", t);
        }
    }

    /** The signed-in account's username, once one of its user objects was seen. */
    public static volatile String selfName;

    /** Whether this username shows the badge on this phone: the own account or a listed one. */
    public static boolean shows(String username) {
        if (username == null || !Features.localBadge()) return false;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[A-Za-z0-9._]{1,30}").matcher(username);
        if (!m.find()) return false;
        String u = m.group();
        return (selfName != null && selfName.equalsIgnoreCase(u)) || listed(u);
    }

    /** The listed accounts are kept only as salted SHA-256 hashes (written by the patch). */
    static String hash(String username) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("ifl-badge\u0000" + username.toLowerCase(java.util.Locale.ROOT)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(java.util.Locale.US, "%02x", b));
            return sb.substring(0, 24);
        } catch (Throwable t) {
            return "";
        }
    }

    private static final java.util.Map<String, Boolean> LISTED_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    static boolean listed(String username) {
        if (username == null) return false;
        Boolean c = LISTED_CACHE.get(username);
        if (c != null) return c;
        boolean r = listedNow(username);
        if (LISTED_CACHE.size() < 5000) LISTED_CACHE.put(username, r);
        return r;
    }

    private static boolean listedNow(String username) {
        if (username == null) return false;
        java.util.Set<String> l = listed;
        if (l == null) {
            l = new java.util.HashSet<>();
            if (!USERS.startsWith("__IFL")) for (String u : USERS.split(",")) if (!u.trim().isEmpty()) l.add(u.trim());
            listed = l;
            Diag.note("badge.list", l.size() + " username(s) from the repository file");
        }
        return !l.isEmpty() && l.contains(hash(username));
    }

    private static volatile String selfId;
    private static volatile Class<?> cls;
    private static volatile Field idField, verifiedField;
    private static volatile boolean broken;

    private LocalBadge() {}

    /** Currently known logged-in Instagram account ID, or null if not yet observed. */
    public static String currentSelfId() {
        return selfId;
    }

    /** Called by the patch when Instagram reads the logged-in account. Never throws. */
    public static void self(String id) {
        if (id != null && !id.isEmpty()) {
            FollowGate.onSelfAccount(id);
            if (!id.equals(selfId)) {
                boolean switched = selfId != null;
                selfId = id;
                if (switched) {
                    selfName = null;
                }
                Diag.note("badge.self", "own account id known");
            }
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, java.lang.reflect.Method> STRING_GETTER = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.lang.reflect.Method NO_METHOD;
    static {
        java.lang.reflect.Method sentinel = null;
        try {
            sentinel = LocalBadge.class.getDeclaredMethod("noMethodSentinel");
        } catch (Throwable ignored) { }
        NO_METHOD = sentinel;
    }
    private static void noMethodSentinel() {}
    // String.hashCode of the keys a user's ID is stored under in Instagram's GraphQL ("Pando") trees
    private static final int[] ID_KEYS = {"id".hashCode(), "pk".hashCode(), "strong_id__".hashCode(), "pk_id".hashCode()};

    /**
     * Called by the patch where a GraphQL ("Pando") user tree answers "is verified": true for your
     * own account. Comment authors, reel authors and most lists use these trees. Never throws.
     */
    public static Boolean pando(Object tree, Boolean value) {
        Boolean b = pandoAnswer(tree, value);
        return OWN_DRAWING ? value : b;
    }

    private static Boolean pandoAnswer(Object tree, Boolean value) {
        if (tree == null || broken || !Features.localBadge()) return value;
        try {
            java.lang.reflect.Method m = stringGetterFor(tree.getClass());
            if (m == null) return value;
            try {
                Object u = m.invoke(tree, USERNAME_KEY);
                if (u instanceof String && listed((String) u)) { Diag.hit("badge.listed_pando"); return Boolean.TRUE; }
            } catch (Throwable ignored) { }
            if (selfId == null) return value;
            for (int key : ID_KEYS) {
                Object id;
                try {
                    id = m.invoke(tree, key);
                } catch (Throwable t) {
                    continue;
                }
                if (selfId.equals(id)) {
                    Diag.hit("badge.pando");
                    return Boolean.TRUE;
                }
            }
        } catch (Throwable t) {
            Diag.fail("badge.pando_error", t);
        }
        return value;
    }

    /**
     * Instagram's own answers are left exactly as they are: the badge is drawn by Venista itself
     * (BadgePainter, VerifiedMark) next to the names of your account and the listed ones. Changing
     * Instagram's values made its own badge show up broken or empty in places.
     */
    public static final boolean OWN_DRAWING = true;

    private static final int IS_VERIFIED = "is_verified".hashCode(); // 1565553213
    private static final int SHOW_BLUE = "show_blue_badge_on_main_profile".hashCode();
    private static final int USERNAME_KEY = "username".hashCode();
    private static final int FOLLOWING_KEY = "following".hashCode();
    private static final int IS_FOLLOWING_KEY = "is_following".hashCode();
    private static final int IS_FOLLOWING_CAMEL_KEY = "isFollowing".hashCode();
    private static final int FOLLOWED_BY_KEY = "followed_by".hashCode();
    private static final int OUTGOING_REQUEST_KEY = "outgoing_request".hashCode();
    private static final int IS_PRIVATE_KEY = "is_private".hashCode();

    private static java.lang.reflect.Method stringGetterFor(Class<?> c) {
        if (c == null) return null;
        java.lang.reflect.Method cached = STRING_GETTER.get(c);
        if (cached != null) return cached == NO_METHOD ? null : cached;
        java.lang.reflect.Method found = null;
        for (String name : new String[]{"getOptionalStringValueByHashCode", "getStringValueByHashCode"}) {
            try {
                found = c.getMethod(name, int.class);
                break;
            } catch (NoSuchMethodException ignored) { }
        }
        if (found != null) {
            STRING_GETTER.putIfAbsent(c, found);
            return found;
        }
        if (NO_METHOD != null) STRING_GETTER.putIfAbsent(c, NO_METHOD);
        return null;
    }

    private static boolean isFollowGateKey(int hash) {
        return hash == FOLLOWING_KEY
                || hash == IS_FOLLOWING_KEY
                || hash == IS_FOLLOWING_CAMEL_KEY
                || hash == FOLLOWED_BY_KEY
                || hash == OUTGOING_REQUEST_KEY
                || hash == IS_PRIVATE_KEY;
    }

    private static void rememberUsernameIfPresent(Object tree) {
        try {
            java.lang.reflect.Method g = stringGetterFor(tree.getClass());
            Object name = g == null ? null : g.invoke(tree, USERNAME_KEY);
            if (name instanceof String) UserData.remember((String) name, tree);
        } catch (Throwable ignored) { }
    }

    /**
     * Called by the patch at the end of every GraphQL tree's boolean lookup (TreeJNI / LiveTreeJNI).
     * Costs one int comparison for every other key; for "is_verified" on your own account: true.
     */
    public static Boolean tree(Object tree, int hash, Boolean value) {
        try {
            MediaCapture.consider(tree); // capture stories/lives streaming past (deduped per tree)
            return treeInternal(tree, hash, value);
        } catch (Throwable ignored) {
            return value;
        }
    }

    private static Boolean treeInternal(Object tree, int hash, Boolean value) {
        if (isFollowGateKey(hash)) {
            rememberUsernameIfPresent(tree);
            FollowGate.observeTreeBoolean(tree, hash, value);
            return value;
        }
        if (hash != IS_VERIFIED && hash != SHOW_BLUE) return value;
        FollowGate.observeTree(tree);
        Diag.hit("badge.tree_asks");
        Boolean out = pandoAnswer(tree, value);
        rememberUsernameIfPresent(tree);
        if (venista.app.trace.Trace.deepFast()) {
            try {
                java.lang.reflect.Method m = stringGetterFor(tree.getClass());
                Object u = m == null ? null : m.invoke(tree, USERNAME_KEY);
                String key = u + "=" + out + "/" + hash;
                // only the accounts that should carry the badge: the rest is noise
                if (u != null && shows(String.valueOf(u)) && LOGGED.add(key) && LOGGED.size() < 300)
                    venista.app.trace.Trace.step("badge", "graph asks " + (hash == SHOW_BLUE ? "show-badge" : "is_verified") + " of @" + u + " -> " + out
                            + (shows(String.valueOf(u)) ? " (should be verified)" : ""));
            } catch (Throwable ignored) { }
        }
        if (asks.getAndIncrement() < 2) Diag.note("badge.tree", "asked, ids=" + idsOf(tree) + " self=…" + (selfId == null ? "?" : selfId.substring(Math.max(0, selfId.length() - 4))) + " -> " + out);
        return OWN_DRAWING ? value : out;
    }

    /** Primitive version for the trees' non-optional boolean lookups. */
    public static boolean treeZ(Object tree, int hash, boolean value) {
        try {
            MediaCapture.consider(tree); // capture stories/lives streaming past (deduped per tree)
            if (isFollowGateKey(hash)) {
                rememberUsernameIfPresent(tree);
                FollowGate.observeTreeBoolean(tree, hash, Boolean.valueOf(value));
                return value;
            }
            if (hash != IS_VERIFIED && hash != SHOW_BLUE) return value;
            Boolean b = treeInternal(tree, hash, value);
            return b != null && b;
        } catch (Throwable ignored) {
            return value;
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger asks = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.Set<String> LOGGED = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private static String idsOf(Object tree) {
        StringBuilder sb = new StringBuilder();
        try {
            java.lang.reflect.Method m = stringGetterFor(tree.getClass());
            if (m == null) return "no-getter";
            for (int key : ID_KEYS) {
                Object v;
                try { v = m.invoke(tree, key); } catch (Throwable t) { v = "!" + t.getClass().getSimpleName(); }
                if (v != null) sb.append(v.toString().length() > 4 ? "…" + v.toString().substring(v.toString().length() - 4) : v).append(',');
            }
        } catch (Throwable ignored) { }
        return sb.toString();
    }

    /** Called by the patch right before a user object's is_verified is read. Never throws. */
    public static void forObject(Object user) {
        if (user == null || broken || !Features.localBadge()) return;
        try {
            Class<?> c = user.getClass();
            if (c != cls) {
                synchronized (LocalBadge.class) {
                    idField = c.getDeclaredField(ID_FIELD);
                    verifiedField = c.getDeclaredField(VERIFIED_FIELD);
                    idField.setAccessible(true);
                    verifiedField.setAccessible(true);
                    try { usernameField = c.getDeclaredField(USERNAME_FIELD); usernameField.setAccessible(true); } catch (Throwable t) { usernameField = null; }
                    try { blueField = c.getDeclaredField(BLUE_FIELD); blueField.setAccessible(true); } catch (Throwable t) { blueField = null; }
                    cls = c;
                }
            }
            boolean mine = selfId != null && selfId.equals(idField.get(user));
            boolean onList = !mine && usernameField != null && listed((String) usernameField.get(user));
            if (!mine && !onList) return;
            if (mine && selfName == null && usernameField != null) {
                Object n = usernameField.get(user);
                if (n instanceof String) {
                    selfName = (String) n;
                    Diag.note("badge.self_name", "known");
                    try {
                        android.app.Application app = cachedApp;
                        if (app == null) {
                            app = (android.app.Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
                            if (app != null) cachedApp = app;
                        }
                        if (app != null) app.getSharedPreferences("ifl_badge", 0).edit().putString("self", selfName).apply();
                    } catch (Throwable ignored) { }
                }
            }
            if (OWN_DRAWING) return; // Instagram's values untouched: Venista draws the badge itself
            if (!Boolean.TRUE.equals(verifiedField.get(user))) {
                verifiedField.set(user, Boolean.TRUE);
                Diag.hit(mine ? "badge.applied" : "badge.listed_applied");
            }
            // own profile page: Instagram also asks whether to show the badge there
            if (blueField != null && !Boolean.TRUE.equals(blueField.get(user))) blueField.set(user, Boolean.TRUE);
        } catch (Throwable t) {
            broken = true;
            Diag.fail("badge.error", t);
        }
    }
}
