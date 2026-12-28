package venista.app.features;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import venista.app.activity.ifl_a_follow_gate;
import venista.app.activity.ifl_a_menu;
import venista.app.diag.Diag;
import venista.app.sec.LocalCrypto;
import venista.app.ui.SafsataStyle;
import venista.app.utils.AppInit;

/**
 * One-time passive Follow-Gate for SAFSATA settings (Option A: Pando / UserData observation ONLY).
 *
 * <p>Strictly zero HTTP requests, zero cookies, zero session tokens, and zero Authorization
 * headers. Reads {@code friendship_status.following} exclusively from Instagram's own live
 * GraphQL/Pando user tree for {@code @_eufx} as it passes through {@link LocalBadge#tree},
 * bound strictly to the currently logged-in {@code selfId}. Once live follow is confirmed for a
 * {@code selfId}, that account's hashed verification record is stored permanently in private
 * {@link SharedPreferences} encrypted with Android Keystore AES-256-GCM ({@link LocalCrypto}),
 * so subsequent opens go straight to settings without re-prompting or repeated checks.</p>
 */
public final class FollowGate {
    public static final String TARGET_USERNAME = "_eufx";
    public static final String TARGET_HANDLE = "@_eufx";
    public static final String TARGET_URL = "https://www.instagram.com/_eufx/";

    /** Live observation freshness window (5 minutes) used only before one-time verification is saved. */
    public static final long MAX_FRESH_MS = 5L * 60L * 1000L;

    /** Private SharedPreferences file (survives app restarts and normal cache clears). */
    private static final String PREFS_NAME = "ifl_follow_gate_state";
    private static final String PREFS_KEY_VERIFIED = "verified_v1";
    private static final String CRYPTO_ALIAS = "ifl_follow_gate_v1";
    private static final int MAX_STORED_ACCOUNTS = 64;

    /** "username".hashCode() used by Instagram Pando trees. */
    private static final int USERNAME_KEY = "username".hashCode();
    private static final int FRIENDSHIP_STATUS_KEY = "friendship_status".hashCode();
    private static final int FRIENDSHIP_STATUS_CAMEL_KEY = "friendshipStatus".hashCode();
    private static final int FOLLOWING_KEY = "following".hashCode();
    private static final int IS_FOLLOWING_KEY = "is_following".hashCode();
    private static final int IS_FOLLOWING_CAMEL_KEY = "isFollowing".hashCode();

    public enum Status {
        FOLLOWING,
        NOT_FOLLOWING,
        STALE_DATA,
        NO_DATA,
        NO_SELF_ACCOUNT
    }

    public static final class CheckResult {
        public final Status status;
        public final String selfId;
        public final long ageMs;

        CheckResult(Status status, String selfId, long ageMs) {
            this.status = status;
            this.selfId = selfId;
            this.ageMs = ageMs;
        }

        public boolean isAllowed() {
            return status == Status.FOLLOWING;
        }

        /** True when Instagram data was unavailable/outdated/unidentified rather than confirmed NOT_FOLLOWING. */
        public boolean isVerificationUnavailable() {
            return status == Status.NO_DATA
                    || status == Status.STALE_DATA
                    || status == Status.NO_SELF_ACCOUNT;
        }
    }

    private static final class Snapshot {
        final String selfId;
        final boolean following;
        final long capturedElapsedMs;
        final WeakReference<Object> treeRef;

        Snapshot(String selfId, boolean following, long capturedElapsedMs, Object tree) {
            this.selfId = selfId;
            this.following = following;
            this.capturedElapsedMs = capturedElapsedMs;
            this.treeRef = tree == null ? null : new WeakReference<>(tree);
        }
    }

    private static final Object LOCK = new Object();
    private static final Object PERSIST_LOCK = new Object();
    private static final ThreadLocal<Boolean> IN_OBSERVE = new ThreadLocal<>();
    private static final Map<Class<?>, Method> STRING_GETTERS = new HashMap<>();
    private static final Map<Class<?>, Method> STRING_BY_NAME_GETTERS = new HashMap<>();
    private static final Map<Class<?>, Method[]> TREE_GETTERS = new HashMap<>();
    private static final Map<Class<?>, Class<?>[]> TREE_BASE_CLASSES = new HashMap<>();
    private static final Map<Class<?>, Method[]> BOOL_GETTERS = new HashMap<>();
    private static final Map<Class<?>, Method[]> HAS_FIELD_GETTERS = new HashMap<>();
    private static final Set<String> VERIFIED_HASHES = new HashSet<>();
    private static volatile boolean persistedLoaded;
    private static volatile Context appContext;
    private static volatile Snapshot latest;
    private static volatile WeakReference<Object> lastTargetTree;
    private static volatile WeakReference<Object> lastTargetFsTree;
    private static volatile WeakReference<Object> pendingTargetTree;
    private static volatile String lastTargetSelfId;
    private static volatile String lastObservedSelfId;
    private static volatile long lastParsedElapsedMs;
    private static volatile int lastTreeIdentity;
    private static volatile boolean bypassRedirect;

    private FollowGate() {}

    /** Stores an application context reference and pre-loads persisted verified accounts. */
    public static void warm(Context context) {
        bindContext(context);
        loadPersistedIfNeeded();
    }

    private static void bindContext(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        appContext = app != null ? app : context;
    }

    private static Context resolveAppContext() {
        Context c = appContext;
        if (c != null) return c;
        c = AppInit.ctx;
        if (c != null) {
            bindContext(c);
            return appContext;
        }
        try {
            Object app = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication")
                    .invoke(null);
            if (app instanceof Context) {
                bindContext((Context) app);
                return appContext;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static String hashSelfId(String selfId) {
        try {
            String material = "ifl-fg-v1\u0000" + selfId.trim() + "\u0000" + TARGET_USERNAME;
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(material.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void loadPersistedIfNeeded() {
        if (persistedLoaded) return;
        synchronized (PERSIST_LOCK) {
            if (persistedLoaded) return;
            Context ctx = resolveAppContext();
            if (ctx == null) return;
            try {
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                String stored = prefs.getString(PREFS_KEY_VERIFIED, null);
                if (stored == null || stored.isEmpty()) {
                    persistedLoaded = true;
                    return;
                }
                if (!LocalCrypto.isEncrypted(stored)) {
                    // Reject unencrypted/tampered values (fail closed).
                    Diag.note("followgate.persist", "ignored non-encrypted stored value");
                    persistedLoaded = true;
                    return;
                }
                String plain = LocalCrypto.decrypt(CRYPTO_ALIAS, stored);
                JSONObject root = new JSONObject(plain);
                if (!TARGET_USERNAME.equals(root.optString("target", ""))) {
                    Diag.note("followgate.persist", "ignored mismatched target payload");
                    persistedLoaded = true;
                    return;
                }
                JSONArray arr = root.optJSONArray("hashes");
                if (arr != null) {
                    for (int i = 0; i < arr.length() && i < MAX_STORED_ACCOUNTS; i++) {
                        String h = arr.optString(i, "");
                        if (h.length() == 64) {
                            VERIFIED_HASHES.add(h);
                        }
                    }
                }
                persistedLoaded = true;
                Diag.note("followgate.persist", "loaded verified count=" + VERIFIED_HASHES.size());
            } catch (LocalCrypto.KeystoreUnavailableException e) {
                // Transient Keystore failure: leave persistedLoaded=false so the next call retries.
                Diag.note("followgate.persist", "keystore temporarily unavailable");
            } catch (Throwable t) {
                // Tampered ciphertext, corrupted JSON, or invalidated key -> fail closed.
                VERIFIED_HASHES.clear();
                persistedLoaded = true;
                Diag.note("followgate.persist", "failed to load verified state: " + t.getClass().getSimpleName());
            }
        }
    }

    /** Returns true only when {@code selfId} has a permanently persisted encrypted Verified record. */
    public static boolean isVerified(String selfId) {
        if (selfId == null || selfId.trim().isEmpty()) return false;
        String clean = selfId.trim();
        if (clean.startsWith("__IFL")) return false;
        String hash = hashSelfId(clean);
        if (hash == null) return false;
        loadPersistedIfNeeded();
        synchronized (PERSIST_LOCK) {
            return VERIFIED_HASHES.contains(hash);
        }
    }

    /**
     * Persists a one-time Verified record strictly for {@code selfId} using Android Keystore
     * AES-256-GCM ({@link LocalCrypto#encryptVerified}) inside private {@link SharedPreferences}.
     * Only ever called after live {@code friendship_status.following == true} is confirmed.
     */
    private static void persistVerified(String selfId) {
        if (selfId == null || selfId.trim().isEmpty()) return;
        String clean = selfId.trim();
        if (clean.startsWith("__IFL")) return;
        String hash = hashSelfId(clean);
        if (hash == null) return;
        loadPersistedIfNeeded();
        synchronized (PERSIST_LOCK) {
            if (VERIFIED_HASHES.contains(hash)) return;
            Context ctx = resolveAppContext();
            if (ctx == null) {
                Diag.note("followgate.persist", "context unavailable; will retry on next verify");
                return;
            }
            try {
                Set<String> next = new HashSet<>(VERIFIED_HASHES);
                if (next.size() >= MAX_STORED_ACCOUNTS) {
                    // Preserve capacity for newly verified accounts without unbounded growth.
                    String first = next.iterator().next();
                    next.remove(first);
                }
                next.add(hash);

                JSONArray arr = new JSONArray();
                for (String h : next) {
                    arr.put(h);
                }
                JSONObject root = new JSONObject();
                root.put("v", 1);
                root.put("target", TARGET_USERNAME);
                root.put("hashes", arr);

                String cipher = LocalCrypto.encryptVerified(CRYPTO_ALIAS, root.toString());
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                boolean ok = prefs.edit().putString(PREFS_KEY_VERIFIED, cipher).commit();
                if (ok) {
                    VERIFIED_HASHES.clear();
                    VERIFIED_HASHES.addAll(next);
                    persistedLoaded = true;
                    Diag.note("followgate.persist", "saved one-time verified state for active account");
                } else {
                    Diag.note("followgate.persist", "SharedPreferences commit returned false");
                }
            } catch (Throwable t) {
                Diag.note("followgate.persist", "save failed: " + t.getClass().getSimpleName());
            }
        }
    }

    /**
     * Called by {@link LocalBadge#self(String)} whenever Instagram reports the logged-in account ID.
     * Immediately invalidates any previous account's follow verification on account switch.
     */
    public static void onSelfAccount(String id) {
        if (id == null || id.trim().isEmpty()) return;
        String clean = id.trim();
        synchronized (LOCK) {
            if (lastObservedSelfId != null && !lastObservedSelfId.equals(clean)) {
                latest = null;
                lastTargetTree = null;
                lastTargetFsTree = null;
                pendingTargetTree = null;
                lastTargetSelfId = null;
                lastParsedElapsedMs = 0L;
                lastTreeIdentity = 0;
                Diag.note("followgate.switch", "account switched; previous verification invalidated");
            }
            lastObservedSelfId = clean;
        }
    }

    /** Clears all in-memory follow verification state immediately. */
    public static void invalidate() {
        synchronized (LOCK) {
            latest = null;
            lastTargetTree = null;
            lastTargetFsTree = null;
            pendingTargetTree = null;
            lastTargetSelfId = null;
            lastParsedElapsedMs = 0L;
            lastTreeIdentity = 0;
        }
    }

    /** Returns the currently known logged-in Instagram account ID, or null if unknown. */
    public static String currentSelfId() {
        String id = LocalBadge.currentSelfId();
        if (id != null && !id.trim().isEmpty()) {
            return id.trim();
        }
        String fallback = readSessionUserId();
        if (fallback != null) {
            onSelfAccount(fallback);
            return fallback;
        }
        return lastObservedSelfId;
    }

    /**
     * Read-only fallback that inspects ONLY the numeric userId String field on the active
     * UserSession held by DevHolder (never reads cookies, auth headers, or session tokens).
     */
    private static String readSessionUserId() {
        try {
            Class<?> holder = Class.forName("venista.app.utils.DevHolder");
            Object session = holder.getMethod("getSession").invoke(null);
            if (session == null) return null;
            String fieldName = LocalBadge.SESSION_USER_ID_FIELD;
            if (fieldName == null || fieldName.isEmpty() || fieldName.startsWith("__IFL")) {
                fieldName = "userId";
            }
            Field f = session.getClass().getDeclaredField(fieldName);
            f.setAccessible(true);
            Object val = f.get(session);
            if (val instanceof String) {
                String clean = ((String) val).trim();
                if (clean.matches("\\d{1,24}")) {
                    Diag.note("followgate.self_source", "session userId fallback");
                    return clean;
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /**
     * Passively inspects an Instagram Pando user tree already passing through
     * {@link LocalBadge#tree}. Independent of {@code Features.localBadge()} so the gate works
     * even when the local blue badge feature is turned off. Never alters Instagram data.
     */
    public static void observeTree(Object tree) {
        observeTreeInternal(tree, false, -1, null);
    }

    /**
     * Passively observes a boolean lookup made by Instagram itself on a Pando tree.
     * Accepts the direct {@code value} ONLY when the tree is positively verified to belong to
     * {@code @_eufx} (either by its own {@code username} field or exact object-identity match
     * against the {@code friendship_status} child tree extracted from a verified {@code @_eufx}
     * user tree for the same {@code selfId}). Never accepts another account's follow state.
     */
    public static void observeTreeBoolean(Object tree, int hash, Boolean value) {
        if (tree == null || Boolean.TRUE.equals(IN_OBSERVE.get())) return;
        if (value != null && isDirectFollowingHash(hash)) {
            IN_OBSERVE.set(Boolean.TRUE);
            try {
                Object trackedFs;
                Object trackedUser;
                String trackedSelf;
                synchronized (LOCK) {
                    trackedFs = lastTargetFsTree == null ? null : lastTargetFsTree.get();
                    trackedUser = lastTargetTree == null ? null : lastTargetTree.get();
                    trackedSelf = lastTargetSelfId;
                }
                if (trackedSelf != null && (tree == trackedFs || tree == trackedUser)) {
                    String currentSelf = currentSelfId();
                    if (currentSelf != null && currentSelf.equals(trackedSelf)) {
                        long now = SystemClock.elapsedRealtime();
                        Object anchor = trackedUser != null ? trackedUser : tree;
                        boolean confirmed = false;
                        synchronized (LOCK) {
                            String confirmSelf = currentSelfId();
                            if (confirmSelf != null && confirmSelf.equals(trackedSelf)) {
                                latest = new Snapshot(trackedSelf, value.booleanValue(), now, anchor);
                                lastParsedElapsedMs = now;
                                lastTreeIdentity = System.identityHashCode(anchor);
                                confirmed = true;
                            }
                        }
                        if (confirmed && value.booleanValue()) {
                            persistVerified(trackedSelf);
                        }
                        Diag.note("followgate.observe_fs",
                                "direct following=" + value + " via " + (tree == trackedFs ? "fs_identity" : "user_identity"));
                        return;
                    }
                }
            } catch (Throwable ignored) {
                // Fall through to normal observation path safely.
            } finally {
                IN_OBSERVE.set(Boolean.FALSE);
            }
        }
        observeTreeInternal(tree, false, hash, value);
    }

    private static boolean isDirectFollowingHash(int hash) {
        return hash == FOLLOWING_KEY || hash == IS_FOLLOWING_KEY || hash == IS_FOLLOWING_CAMEL_KEY;
    }

    private static void observeTreeInternal(Object tree, boolean force, int directHash, Boolean directValue) {
        if (tree == null || Boolean.TRUE.equals(IN_OBSERVE.get())) return;
        IN_OBSERVE.set(Boolean.TRUE);
        try {
            String uname = readUsername(tree);
            if (!TARGET_USERNAME.equalsIgnoreCase(cleanUsername(uname))) return;

            String selfId = currentSelfId();
            if (selfId == null || selfId.isEmpty()) {
                synchronized (LOCK) {
                    pendingTargetTree = new WeakReference<>(tree);
                }
                Diag.note("followgate.observe_skip", "target saved pending selfId");
                return;
            }

            long now = SystemClock.elapsedRealtime();
            int identity = System.identityHashCode(tree);
            synchronized (LOCK) {
                lastTargetTree = new WeakReference<>(tree);
                lastTargetSelfId = selfId;
                pendingTargetTree = null;
                // Avoid redundant reads for the exact same object within 400ms on passive calls only.
                if (!force && identity == lastTreeIdentity && latest != null
                        && selfId.equals(latest.selfId)
                        && (now - lastParsedElapsedMs) < 400L) {
                    return;
                }
            }

            // Track the exact friendship_status child tree object for identity-bound observation.
            Object fsTree = findFriendshipStatusChild(tree);
            if (fsTree != null) {
                synchronized (LOCK) {
                    lastTargetFsTree = new WeakReference<>(fsTree);
                }
            }

            String[] sourceOut = new String[1];
            Boolean following = readFollowingFromTree(tree, fsTree, sourceOut);
            if (following == null && directValue != null && isDirectFollowingHash(directHash)) {
                following = directValue;
                sourceOut[0] = "direct_user_bool";
            }
            if (following == null) {
                Diag.note("followgate.seen_target",
                        "target " + TARGET_HANDLE + " seen on " + tree.getClass().getSimpleName() + " without following status");
                return;
            }

            boolean confirmed = false;
            synchronized (LOCK) {
                // Confirm account did not switch mid-read.
                String confirmSelf = currentSelfId();
                if (confirmSelf == null || !confirmSelf.equals(selfId)) return;
                latest = new Snapshot(selfId, following.booleanValue(), now, tree);
                lastParsedElapsedMs = now;
                lastTreeIdentity = identity;
                confirmed = true;
            }
            if (confirmed && following.booleanValue()) {
                persistVerified(selfId);
            }
            Diag.note("followgate.observe",
                    "live status for " + TARGET_HANDLE + ": following=" + following + " source=" + sourceOut[0]);
        } catch (Throwable ignored) {
            // Never disrupt Instagram rendering or networking.
        } finally {
            IN_OBSERVE.set(Boolean.FALSE);
        }
    }

    /**
     * Evaluates whether the currently logged-in account is freshly verified to follow {@code @_eufx}.
     * Always re-checks {@code selfId}, freshness window, and live in-memory Pando tree mutation.
     */
    public static CheckResult evaluate() {
        return evaluateInternal(false);
    }

    /**
     * Explicit live re-verification triggered by the user tapping «تحقق من المتابعة».
     * Bypasses the passive 400ms skip throttle and re-reads all live in-memory {@code @_eufx}
     * trees (including any tree seen before {@code selfId} arrived and {@link UserData#peekTree}).
     */
    public static CheckResult evaluateFresh() {
        return evaluateInternal(true);
    }

    private static CheckResult evaluateInternal(boolean forceLive) {
        String selfId = currentSelfId();
        if (selfId == null || selfId.isEmpty()) {
            Diag.note("followgate.eval", "NO_SELF_ACCOUNT (selfId unavailable from UserSession/LocalUser)");
            return new CheckResult(Status.NO_SELF_ACCOUNT, null, -1L);
        }

        // One-time verification fast path: once this selfId is permanently verified, open settings
        // directly without repeated Pando/tree checks or showing FollowGate again.
        if (isVerified(selfId)) {
            Diag.note("followgate.eval", "FOLLOWING (persisted one-time verification)");
            return new CheckResult(Status.FOLLOWING, selfId, 0L);
        }

        Snapshot snap;
        Object cachedTarget = null;
        Object pendingTarget = null;
        synchronized (LOCK) {
            snap = latest;
            // Account mismatch -> wipe stale snapshot immediately.
            if (snap != null && !selfId.equals(snap.selfId)) {
                latest = null;
                lastTargetTree = null;
                lastTargetFsTree = null;
                pendingTargetTree = null;
                lastTargetSelfId = null;
                lastParsedElapsedMs = 0L;
                lastTreeIdentity = 0;
                snap = null;
                Diag.note("followgate.switch", "cleared mismatched snapshot in evaluate");
            }
            if (lastTargetTree != null && selfId.equals(lastTargetSelfId)) {
                cachedTarget = lastTargetTree.get();
            }
            if (pendingTargetTree != null) {
                pendingTarget = pendingTargetTree.get();
            }
        }

        // Collect live in-memory candidates for @_eufx (strictly re-verified against username + selfId).
        Object userDataTree = UserData.peekTree(TARGET_USERNAME);
        if (snap == null || forceLive) {
            Object[] candidates = new Object[]{cachedTarget, userDataTree, pendingTarget};
            for (int i = 0; i < candidates.length; i++) {
                Object candidate = candidates[i];
                if (candidate == null) continue;
                boolean duplicate = false;
                for (int j = 0; j < i; j++) {
                    if (candidates[j] == candidate) {
                        duplicate = true;
                        break;
                    }
                }
                if (duplicate) continue;
                observeTreeInternal(candidate, forceLive, -1, null);
                synchronized (LOCK) {
                    Snapshot updated = latest;
                    if (updated != null && selfId.equals(updated.selfId)) {
                        snap = updated;
                        if (updated.following) {
                            break;
                        }
                    }
                }
            }
        }

        if (snap == null) {
            Diag.note("followgate.eval", "NO_DATA (selfId present, awaiting @_eufx friendship_status.following)");
            return new CheckResult(Status.NO_DATA, selfId, -1L);
        }

        long now = SystemClock.elapsedRealtime();
        long ageMs = now - snap.capturedElapsedMs;
        if (ageMs < 0L || ageMs > MAX_FRESH_MS) {
            // Re-check live in-memory tree before declaring stale if Instagram updated it in place.
            Object liveCandidate = snap.treeRef == null ? null : snap.treeRef.get();
            if (liveCandidate == null) {
                liveCandidate = cachedTarget != null ? cachedTarget : (userDataTree != null ? userDataTree : pendingTarget);
            }
            if (liveCandidate != null) {
                Boolean refreshed = readFollowingSafe(liveCandidate);
                if (refreshed != null) {
                    synchronized (LOCK) {
                        String confirmSelf = currentSelfId();
                        if (confirmSelf != null && confirmSelf.equals(selfId)) {
                            latest = new Snapshot(selfId, refreshed.booleanValue(), now, liveCandidate);
                            ageMs = 0L;
                            snap = latest;
                        }
                    }
                }
            }
            if (ageMs < 0L || ageMs > MAX_FRESH_MS) {
                Diag.note("followgate.eval", "STALE_DATA (ageMs=" + ageMs + ")");
                return new CheckResult(Status.STALE_DATA, selfId, ageMs);
            }
        }

        // If the original Pando tree is still alive in memory, re-read its live friendship_status
        // so an immediate follow/unfollow mutation is reflected without relying on stale state.
        boolean followingNow = snap.following;
        Object liveTree = snap.treeRef == null ? null : snap.treeRef.get();
        if (liveTree != null) {
            Boolean liveFollowing = readFollowingSafe(liveTree);
            if (liveFollowing != null) {
                followingNow = liveFollowing.booleanValue();
                if (followingNow != snap.following) {
                    synchronized (LOCK) {
                        String confirmSelf = currentSelfId();
                        if (confirmSelf != null && confirmSelf.equals(selfId)) {
                            latest = new Snapshot(selfId, followingNow, now, liveTree);
                            ageMs = 0L;
                        }
                    }
                }
            }
        }

        if (followingNow) {
            persistVerified(selfId);
        }
        Diag.note("followgate.eval", (followingNow ? "FOLLOWING" : "NOT_FOLLOWING") + " (ageMs=" + ageMs + ")");
        return new CheckResult(
                followingNow ? Status.FOLLOWING : Status.NOT_FOLLOWING,
                selfId,
                ageMs);
    }

    /**
     * Checks whether the account bound when {@link ifl_a_menu} opened is still the active account.
     * Used inside {@code ifl_a_menu.onResume()} so switching accounts immediately revokes access.
     */
    public static boolean isBoundAccountStillActive(String boundSelfId) {
        if (boundSelfId == null || boundSelfId.isEmpty()) return false;
        String current = currentSelfId();
        return current != null && boundSelfId.equals(current);
    }

    /**
     * Single entry point to open SAFSATA settings from anywhere in the app.
     * Opens {@link ifl_a_menu} directly when the active {@code selfId} is already verified.
     */
    public static void openSettings(Context context) {
        if (context == null) return;
        bindContext(context);
        try {
            CheckResult res = evaluate();
            Intent intent = new Intent(context, res.isAllowed() ? ifl_a_menu.class : ifl_a_follow_gate.class);
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            if (!res.isAllowed()) {
                intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            }
            context.startActivity(intent);
        } catch (Throwable t) {
            Diag.fail("followgate.open", t);
            showOpenError(context, t);
        }
    }

    /**
     * Hard guard called at the start of {@link ifl_a_menu#onCreate}.
     * Returns {@code true} when the active {@code selfId} has a persisted one-time Verified record
     * or live {@code friendship_status.following == true}; otherwise redirects to
     * {@link ifl_a_follow_gate} and returns {@code false}.
     */
    public static boolean allowMenuOrRedirect(Activity menuActivity) {
        if (menuActivity == null) return false;
        bindContext(menuActivity);
        CheckResult res = evaluate();
        if (res.isAllowed()) return true;
        redirectToGate(menuActivity);
        return false;
    }

    /** Redirects the caller to {@link ifl_a_follow_gate} without infinite loops. */
    public static void redirectToGate(Activity activity) {
        if (activity == null || bypassRedirect) return;
        try {
            bypassRedirect = true;
            Intent intent = new Intent(activity, ifl_a_follow_gate.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            activity.startActivity(intent);
        } catch (Throwable t) {
            Diag.fail("followgate.redirect", t);
            showOpenError(activity, t);
        } finally {
            bypassRedirect = false;
        }
    }

    private static void showOpenError(Context context, Throwable t) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        final boolean ar = SafsataStyle.isArabic();
        final String reason = t == null ? "" : t.getClass().getSimpleName();
        final String msg = ar
                ? ("تعذّر فتح إعدادات INSTAVION" + (reason.isEmpty() ? "" : " (" + reason + ")"))
                : ("Could not open INSTAVION settings" + (reason.isEmpty() ? "" : " (" + reason + ")"));
        Runnable show = () -> {
            try {
                Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) { }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            show.run();
        } else {
            try {
                new Handler(Looper.getMainLooper()).post(show);
            } catch (Throwable ignored) { }
        }
    }

    /**
     * Opens {@code https://www.instagram.com/_eufx/} inside THIS Instagram/SAFSATA app instance
     * first so Instagram itself fetches the live profile and feeds our passive Pando observer.
     * Falls back to a normal browser intent only if the host package cannot resolve the URL.
     */
    public static void openTargetProfile(Activity activity) {
        if (activity == null) return;
        boolean ar = SafsataStyle.isArabic();
        try {
            Intent inner = new Intent(Intent.ACTION_VIEW, Uri.parse(TARGET_URL));
            inner.setPackage(activity.getPackageName());
            if (inner.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(inner);
                return;
            }
        } catch (Throwable ignored) { }

        try {
            Intent innerNewTask = new Intent(Intent.ACTION_VIEW, Uri.parse(TARGET_URL));
            innerNewTask.setPackage(activity.getPackageName());
            innerNewTask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(innerNewTask);
            return;
        } catch (Throwable ignored) { }

        try {
            Intent fallback = new Intent(Intent.ACTION_VIEW, Uri.parse(TARGET_URL));
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(fallback);
        } catch (Throwable t) {
            Toast.makeText(
                    activity,
                    ar ? "تعذّر فتح صفحة الحساب" : "Could not open account page",
                    Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Strictly parses {@code friendship_status.following} (and camelCase / nested {@code user}
     * equivalents) from a serialized Pando user JSON. Returns {@code null} when the JSON belongs
     * to a different user or lacks a boolean following status.
     */
    static Boolean parseFollowing(String json) {
        try {
            JSONObject obj = new JSONObject(json);
            return extractFollowingFromUserJson(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Boolean extractFollowingFromUserJson(JSONObject obj) {
        if (obj == null) return null;
        // Handle wrapped GraphQL payloads (data.user / user / user_dict / node)
        if (!obj.has("username")) {
            JSONObject user = obj.optJSONObject("user");
            if (user == null) user = obj.optJSONObject("user_dict");
            if (user == null) user = obj.optJSONObject("node");
            if (user == null) {
                JSONObject data = obj.optJSONObject("data");
                if (data != null) {
                    user = data.optJSONObject("user");
                    if (user == null) user = data.optJSONObject("user_dict");
                }
            }
            if (user != null) {
                return extractFollowingFromUserJson(user);
            }
        }
        String jsonUser = obj.optString("username", "");
        if (!jsonUser.isEmpty() && !TARGET_USERNAME.equalsIgnoreCase(cleanUsername(jsonUser))) {
            return null;
        }
        JSONObject fs = obj.optJSONObject("friendship_status");
        if (fs == null) fs = obj.optJSONObject("friendshipStatus");
        Boolean fromFs = readBoolField(fs, "following", "is_following", "isFollowing", "viewer_is_following", "is_viewer_following");
        if (fromFs != null) return fromFs;
        // Top-level following boolean only when username was positively verified as @_eufx.
        if (TARGET_USERNAME.equalsIgnoreCase(cleanUsername(jsonUser))) {
            return readBoolField(obj, "following", "is_following", "isFollowing", "viewer_is_following", "is_viewer_following");
        }
        return null;
    }

    private static Boolean readBoolField(JSONObject obj, String... keys) {
        if (obj == null) return null;
        for (String k : keys) {
            if (obj.has(k)) {
                Object val = obj.opt(k);
                if (val instanceof Boolean) return (Boolean) val;
            }
        }
        return null;
    }

    private static Boolean readFollowingSafe(Object tree) {
        if (tree == null || Boolean.TRUE.equals(IN_OBSERVE.get())) return null;
        IN_OBSERVE.set(Boolean.TRUE);
        try {
            if (!TARGET_USERNAME.equalsIgnoreCase(cleanUsername(readUsername(tree)))) return null;
            Object fsTree = findFriendshipStatusChild(tree);
            return readFollowingFromTree(tree, fsTree, null);
        } catch (Throwable ignored) {
            return null;
        } finally {
            IN_OBSERVE.set(Boolean.FALSE);
        }
    }

    private static Object findFriendshipStatusChild(Object tree) {
        Object fsTree = readChildTree(tree, FRIENDSHIP_STATUS_KEY, "friendship_status");
        if (fsTree == null) {
            fsTree = readChildTree(tree, FRIENDSHIP_STATUS_CAMEL_KEY, "friendshipStatus");
        }
        return fsTree;
    }

    /**
     * Reads live following state from a confirmed @_eufx Pando tree using:
     * 1) direct child tree lookup (friendship_status / friendshipStatus),
     * 2) direct flattened boolean lookup on the verified @_eufx tree,
     * 3) in-memory JSON serialization fallback.
     */
    private static Boolean readFollowingFromTree(Object tree, Object fsTree, String[] sourceOut) {
        // 1. Direct child Pando tree lookup (snake_case & camelCase)
        if (fsTree == null) {
            fsTree = findFriendshipStatusChild(tree);
        }
        if (fsTree != null) {
            Boolean v = readBoolFromTree(fsTree, FOLLOWING_KEY, "following");
            if (v == null) v = readBoolFromTree(fsTree, IS_FOLLOWING_KEY, "is_following");
            if (v == null) v = readBoolFromTree(fsTree, IS_FOLLOWING_CAMEL_KEY, "isFollowing");
            if (v != null) {
                if (sourceOut != null && sourceOut.length > 0) sourceOut[0] = "tree_child";
                return v;
            }
        }

        // 2. Direct boolean lookup on the verified @_eufx user tree
        Boolean direct = readBoolFromTree(tree, FOLLOWING_KEY, "following");
        if (direct == null) direct = readBoolFromTree(tree, IS_FOLLOWING_KEY, "is_following");
        if (direct == null) direct = readBoolFromTree(tree, IS_FOLLOWING_CAMEL_KEY, "isFollowing");
        if (direct != null) {
            if (sourceOut != null && sourceOut.length > 0) sourceOut[0] = "tree_direct";
            return direct;
        }

        // 3. In-memory JSON fallback
        String json = UserData.serializeTree(tree);
        if (json != null && !json.isEmpty()) {
            Boolean parsed = parseFollowing(json);
            if (parsed != null) {
                if (sourceOut != null && sourceOut.length > 0) sourceOut[0] = "json";
                return parsed;
            }
        }
        return null;
    }

    private static String readUsername(Object tree) {
        if (tree == null) return null;
        Method byHash = resolveStringGetter(tree.getClass());
        if (byHash != null) {
            try {
                Object val = byHash.invoke(tree, USERNAME_KEY);
                if (val instanceof String) return (String) val;
            } catch (Throwable ignored) { }
        }
        Method byName = resolveStringByNameGetter(tree.getClass());
        if (byName != null) {
            try {
                Object val = byName.invoke(tree, "username");
                if (val instanceof String) return (String) val;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static Object readChildTree(Object tree, int hash, String keyName) {
        Method[] methods = resolveTreeGetters(tree.getClass());
        Class<?>[] targetClasses = resolveTreeBaseClasses(tree.getClass());
        for (Class<?> targetCls : targetClasses) {
            for (Method m : methods) {
                try {
                    Class<?>[] p = m.getParameterTypes();
                    Object res;
                    if (p.length == 3 && p[0] == int.class && p[1] == Class.class && p[2] == int.class) {
                        res = m.invoke(tree, hash, targetCls, 0);
                    } else if (p.length == 2 && p[0] == int.class && p[1] == Class.class) {
                        res = m.invoke(tree, hash, targetCls);
                    } else if (p.length == 2 && p[0] == String.class && p[1] == Class.class) {
                        res = m.invoke(tree, keyName, targetCls);
                    } else {
                        continue;
                    }
                    if (res != null) return res;
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    /**
     * Strictly fail-closed boolean read: only returns a non-null Boolean when the field is
     * confirmed present (via optional getter returning non-null, or primitive getter guarded by
     * {@code hasFieldValueByHashCode} / {@code hasFieldValue}). Never treats an absent key as false.
     */
    private static Boolean readBoolFromTree(Object tree, int hash, String keyName) {
        Method[] methods = resolveBoolGetters(tree.getClass());
        for (Method m : methods) {
            try {
                Class<?>[] p = m.getParameterTypes();
                boolean primitive = m.getReturnType() == boolean.class;
                if (primitive && !hasField(tree, hash, keyName)) {
                    continue;
                }
                Object res;
                if (p.length == 1 && p[0] == int.class) {
                    res = m.invoke(tree, hash);
                } else if (p.length == 1 && p[0] == String.class) {
                    res = m.invoke(tree, keyName);
                } else {
                    continue;
                }
                if (res instanceof Boolean) return (Boolean) res;
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static boolean hasField(Object tree, int hash, String keyName) {
        Method[] checkers = resolveHasFieldGetters(tree.getClass());
        for (Method m : checkers) {
            try {
                Class<?>[] p = m.getParameterTypes();
                Object res;
                if (p.length == 1 && p[0] == int.class) {
                    res = m.invoke(tree, hash);
                } else if (p.length == 1 && p[0] == String.class) {
                    res = m.invoke(tree, keyName);
                } else {
                    continue;
                }
                if (Boolean.TRUE.equals(res)) return true;
                if (Boolean.FALSE.equals(res)) return false;
            } catch (Throwable ignored) { }
        }
        return false;
    }

    private static String cleanUsername(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.startsWith("@")) s = s.substring(1).trim();
        return s.toLowerCase(Locale.ROOT);
    }

    private static Method findMethodHierarchy(Class<?> cls, String name, Class<?>... params) {
        try {
            Method m = cls.getMethod(name, params);
            try { m.setAccessible(true); } catch (Throwable ignored) { }
            return m;
        } catch (NoSuchMethodException ignored) { }
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                try { m.setAccessible(true); } catch (Throwable ignored) { }
                return m;
            } catch (NoSuchMethodException ignored) { }
        }
        return null;
    }

    private static Method resolveStringGetter(Class<?> cls) {
        synchronized (STRING_GETTERS) {
            if (STRING_GETTERS.containsKey(cls)) {
                return STRING_GETTERS.get(cls);
            }
            Method found = null;
            String[] names = {"getOptionalStringValueByHashCode", "getStringValueByHashCode"};
            for (String name : names) {
                found = findMethodHierarchy(cls, name, int.class);
                if (found != null) break;
            }
            STRING_GETTERS.put(cls, found);
            return found;
        }
    }

    private static Method resolveStringByNameGetter(Class<?> cls) {
        synchronized (STRING_BY_NAME_GETTERS) {
            if (STRING_BY_NAME_GETTERS.containsKey(cls)) {
                return STRING_BY_NAME_GETTERS.get(cls);
            }
            Method found = null;
            String[] names = {"getOptionalStringValue", "getStringValue"};
            for (String name : names) {
                found = findMethodHierarchy(cls, name, String.class);
                if (found != null) break;
            }
            STRING_BY_NAME_GETTERS.put(cls, found);
            return found;
        }
    }

    private static Method[] resolveTreeGetters(Class<?> cls) {
        synchronized (TREE_GETTERS) {
            Method[] cached = TREE_GETTERS.get(cls);
            if (cached != null) return cached;
            java.util.List<Method> found = new java.util.ArrayList<>();
            Object[][] sigs = {
                    {"getOptionalTreeValueByHashCode", new Class<?>[]{int.class, Class.class, int.class}},
                    {"getTreeValueByHashCode", new Class<?>[]{int.class, Class.class, int.class}},
                    {"getOptionalTreeValueByHashCode", new Class<?>[]{int.class, Class.class}},
                    {"getTreeValueByHashCode", new Class<?>[]{int.class, Class.class}},
                    {"getOptionalTreeValue", new Class<?>[]{String.class, Class.class}},
                    {"getTreeValue", new Class<?>[]{String.class, Class.class}},
            };
            for (Object[] sig : sigs) {
                Method m = findMethodHierarchy(cls, (String) sig[0], (Class<?>[]) sig[1]);
                if (m != null) found.add(m);
            }
            Method[] arr = found.toArray(new Method[0]);
            TREE_GETTERS.put(cls, arr);
            return arr;
        }
    }

    private static Class<?>[] resolveTreeBaseClasses(Class<?> cls) {
        synchronized (TREE_BASE_CLASSES) {
            Class<?>[] cached = TREE_BASE_CLASSES.get(cls);
            if (cached != null) return cached;
            java.util.List<Class<?>> candidates = new java.util.ArrayList<>();
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                String n = c.getName();
                if (n.equals("com.facebook.pando.TreeJNI")
                        || n.equals("com.instagram.pando.livetree.LiveTreeJNI")
                        || n.endsWith(".TreeJNI")) {
                    if (!candidates.contains(c)) candidates.add(c);
                }
            }
            if (!candidates.contains(cls)) {
                candidates.add(cls);
            }
            Class<?>[] arr = candidates.toArray(new Class<?>[0]);
            TREE_BASE_CLASSES.put(cls, arr);
            return arr;
        }
    }

    private static Method[] resolveBoolGetters(Class<?> cls) {
        synchronized (BOOL_GETTERS) {
            Method[] cached = BOOL_GETTERS.get(cls);
            if (cached != null) return cached;
            java.util.List<Method> found = new java.util.ArrayList<>();
            Object[][] sigs = {
                    {"getOptionalBooleanValueByHashCode", new Class<?>[]{int.class}},
                    {"getOptionalBooleanValue", new Class<?>[]{String.class}},
                    {"getBooleanValueByHashCode", new Class<?>[]{int.class}},
                    {"getBooleanValue", new Class<?>[]{String.class}},
            };
            for (Object[] sig : sigs) {
                Method m = findMethodHierarchy(cls, (String) sig[0], (Class<?>[]) sig[1]);
                if (m != null) found.add(m);
            }
            Method[] arr = found.toArray(new Method[0]);
            BOOL_GETTERS.put(cls, arr);
            return arr;
        }
    }

    private static Method[] resolveHasFieldGetters(Class<?> cls) {
        synchronized (HAS_FIELD_GETTERS) {
            Method[] cached = HAS_FIELD_GETTERS.get(cls);
            if (cached != null) return cached;
            java.util.List<Method> found = new java.util.ArrayList<>();
            Object[][] sigs = {
                    {"hasFieldValueByHashCode", new Class<?>[]{int.class}},
                    {"hasFieldValue", new Class<?>[]{String.class}},
            };
            for (Object[] sig : sigs) {
                Method m = findMethodHierarchy(cls, (String) sig[0], (Class<?>[]) sig[1]);
                if (m != null) found.add(m);
            }
            Method[] arr = found.toArray(new Method[0]);
            HAS_FIELD_GETTERS.put(cls, arr);
            return arr;
        }
    }
}
