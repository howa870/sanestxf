package venista.app.features;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import venista.app.activity.ifl_a_follow_gate;
import venista.app.activity.ifl_a_menu;
import venista.app.diag.Diag;
import venista.app.ui.SafsataStyle;

/**
 * Passive Follow-Gate for SAFSATA settings (Option A: Pando / UserData observation ONLY).
 *
 * <p>Strictly zero HTTP requests, zero cookies, zero session tokens, and zero Authorization
 * headers. Reads {@code friendship_status.following} exclusively from Instagram's own live
 * GraphQL/Pando user tree for {@code @_eufx} as it passes through {@link LocalBadge#tree},
 * bound strictly to the currently logged-in {@code selfId} with in-memory freshness tracking
 * and zero persistent disk/archive caching.</p>
 */
public final class FollowGate {
    public static final String TARGET_USERNAME = "_eufx";
    public static final String TARGET_HANDLE = "@_eufx";
    public static final String TARGET_URL = "https://www.instagram.com/_eufx/";

    /** Live observation freshness window (5 minutes). Never persists across process restarts. */
    public static final long MAX_FRESH_MS = 5L * 60L * 1000L;

    /** "username".hashCode() used by Instagram Pando trees. */
    private static final int USERNAME_KEY = "username".hashCode();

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
    private static final Map<Class<?>, Method> STRING_GETTERS = new HashMap<>();
    private static volatile Snapshot latest;
    private static volatile String lastObservedSelfId;
    private static volatile long lastParsedElapsedMs;
    private static volatile int lastTreeIdentity;
    private static volatile boolean bypassRedirect;

    private FollowGate() {}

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
        if (tree == null) return;
        try {
            Method getter = resolveStringGetter(tree.getClass());
            if (getter == null) return;
            Object rawName;
            try {
                rawName = getter.invoke(tree, USERNAME_KEY);
            } catch (Throwable ignored) {
                return;
            }
            if (!(rawName instanceof String)) return;
            if (!TARGET_USERNAME.equalsIgnoreCase(cleanUsername((String) rawName))) return;

            String selfId = currentSelfId();
            if (selfId == null || selfId.isEmpty()) {
                Diag.note("followgate.observe_skip", "target seen before selfId was known");
                return;
            }

            long now = SystemClock.elapsedRealtime();
            int identity = System.identityHashCode(tree);
            synchronized (LOCK) {
                // Avoid redundant JSON serialization bursts for the exact same object within 400ms.
                if (identity == lastTreeIdentity && latest != null
                        && selfId.equals(latest.selfId)
                        && (now - lastParsedElapsedMs) < 400L) {
                    return;
                }
            }

            String json = UserData.serializeTree(tree);
            if (json == null || json.isEmpty()) return;
            Boolean following = parseFollowing(json);
            if (following == null) {
                // Summary tree without friendship_status; never overwrite a valid recent observation.
                return;
            }

            synchronized (LOCK) {
                // Confirm account did not switch mid-serialization.
                String confirmSelf = currentSelfId();
                if (confirmSelf == null || !confirmSelf.equals(selfId)) return;
                latest = new Snapshot(selfId, following.booleanValue(), now, tree);
                lastParsedElapsedMs = now;
                lastTreeIdentity = identity;
            }
            Diag.note("followgate.observe", "live status for " + TARGET_HANDLE + ": following=" + following);
        } catch (Throwable ignored) {
            // Never disrupt Instagram rendering or networking.
        }
    }

    /**
     * Evaluates whether the currently logged-in account is freshly verified to follow {@code @_eufx}.
     * Always re-checks {@code selfId}, freshness window, and live in-memory Pando tree mutation.
     */
    public static CheckResult evaluate() {
        String selfId = currentSelfId();
        if (selfId == null || selfId.isEmpty()) {
            Diag.note("followgate.eval", "NO_SELF_ACCOUNT (selfId unavailable from UserSession/LocalUser)");
            return new CheckResult(Status.NO_SELF_ACCOUNT, null, -1L);
        }

        Snapshot snap;
        synchronized (LOCK) {
            snap = latest;
            // Account mismatch -> wipe stale snapshot immediately.
            if (snap != null && !selfId.equals(snap.selfId)) {
                latest = null;
                lastParsedElapsedMs = 0L;
                lastTreeIdentity = 0;
                snap = null;
                Diag.note("followgate.switch", "cleared mismatched snapshot in evaluate");
            }
        }

        if (snap == null) {
            Diag.note("followgate.eval", "NO_DATA (selfId present, awaiting @_eufx friendship_status.following)");
            return new CheckResult(Status.NO_DATA, selfId, -1L);
        }

        long now = SystemClock.elapsedRealtime();
        long ageMs = now - snap.capturedElapsedMs;
        if (ageMs < 0L || ageMs > MAX_FRESH_MS) {
            Diag.note("followgate.eval", "STALE_DATA (ageMs=" + ageMs + ")");
            return new CheckResult(Status.STALE_DATA, selfId, ageMs);
        }

        // If the original Pando tree is still alive in memory, re-read its live friendship_status
        // so an immediate follow/unfollow mutation is reflected without relying on stale state.
        boolean followingNow = snap.following;
        Object liveTree = snap.treeRef == null ? null : snap.treeRef.get();
        if (liveTree != null) {
            try {
                String liveJson = UserData.serializeTree(liveTree);
                if (liveJson != null && !liveJson.isEmpty()) {
                    Boolean liveFollowing = parseFollowing(liveJson);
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
            } catch (Throwable ignored) { }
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
     * Always re-verifies follow status live before launching {@link ifl_a_menu}.
     */
    public static void openSettings(Context context) {
        if (context == null) return;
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
     * Returns {@code true} only when live {@code friendship_status.following} is confirmed for the
     * current {@code selfId} within {@link #MAX_FRESH_MS}; otherwise redirects to
     * {@link ifl_a_follow_gate} and returns {@code false}.
     */
    public static boolean allowMenuOrRedirect(Activity menuActivity) {
        if (menuActivity == null) return false;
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
            inner.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(inner);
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
     * Strictly parses {@code friendship_status.following} from a serialized Pando user JSON.
     * Returns {@code null} when the JSON belongs to a different user or lacks a boolean
     * {@code friendship_status.following} field.
     */
    static Boolean parseFollowing(String json) {
        try {
            JSONObject obj = new JSONObject(json);
            String jsonUser = obj.optString("username", "");
            if (!jsonUser.isEmpty() && !TARGET_USERNAME.equalsIgnoreCase(cleanUsername(jsonUser))) {
                return null;
            }
            JSONObject fs = obj.optJSONObject("friendship_status");
            if (fs != null && fs.has("following")) {
                Object val = fs.opt("following");
                if (val instanceof Boolean) {
                    return (Boolean) val;
                }
            }
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String cleanUsername(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.startsWith("@")) s = s.substring(1).trim();
        return s.toLowerCase(Locale.ROOT);
    }

    private static Method resolveStringGetter(Class<?> cls) {
        synchronized (STRING_GETTERS) {
            if (STRING_GETTERS.containsKey(cls)) {
                return STRING_GETTERS.get(cls);
            }
            Method found = null;
            String[] names = {"getOptionalStringValueByHashCode", "getStringValueByHashCode"};
            for (int i = 0; i < names.length; i++) {
                try {
                    found = cls.getMethod(names[i], int.class);
                    break;
                } catch (NoSuchMethodException ignored) { }
            }
            if (found != null) {
                try { found.setAccessible(true); } catch (Throwable ignored) { }
            }
            STRING_GETTERS.put(cls, found);
            return found;
        }
    }
}
