package venista.app.features;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import venista.app.diag.Diag;
import venista.app.sec.LocalCrypto;
import venista.app.utils.AppInit;

/**
 * Hidden chats, kept on this phone only: the chats' names (encrypted at rest via Android Keystore
 * AES-256-GCM with non-destructive migration and explicit decrypt-failure lock), the user-chosen
 * secret code (PBKDF2-HMAC-SHA256 with random 16-byte salt and 120,000 iterations — NO hardcoded
 * default code), and whether their notifications are muted or shown without name and text.
 * Also the target of the hidden_chats patch, which routes Instagram's notifications through
 * {@link #notify} so a hidden chat never shows its name or words there.
 */
public final class HiddenChats {
    private static final String PREFS = "ifl_hidden_chats";
    private static final String KEY_LEGACY_CODE = "code";
    private static final String KEY_CODE_HASH = "code_hash";
    private static final String KEY_CODE_SALT = "code_salt";
    private static final String KEY_CODE_ITERS = "code_iters";
    private static final String KEY_CODE_VER = "code_ver";
    private static final String KEY_LEGACY_NAMES = "names";
    private static final String KEY_NAMES_ENC = "names_enc";
    private static final String KEY_FAIL_COUNT = "lock_fails";
    private static final String KEY_LOCK_ELAPSED = "lock_until_elapsed";
    private static final String KEY_LOCK_WALL = "lock_until_wall";
    private static final String KEY_LOCK_REF_ELAPSED = "lock_ref_elapsed";
    private static final String KEY_LOCK_REF_WALL = "lock_ref_wall";
    private static final String KEY_LOCK_BOOT_COUNT = "lock_boot_count";
    private static final String KEY_LOCK_STRIKES = "lock_strikes";
    private static final String KEY_LOCK_DURATION = "lock_duration_ms";
    private static final String NAMES_KEY_ALIAS = "ifl_hidden_chats_names_aes_key";

    private static final int CODE_VER_PBKDF2 = 1;
    private static final int PBKDF2_ITERS = 120000;
    private static final int PBKDF2_KEY_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final String PBKDF2_ALGO = "PBKDF2WithHmacSHA256";
    public static final int MIN_NEW_CODE_LENGTH = 4;
    private static final int MIN_LEGACY_VERIFY_LENGTH = 3;
    public static final String MASKED_CODE = "••••";

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final long LOCKOUT_MS = 15_000L;
    private static final long MAX_LOCKOUT_MS = 15L * 60L * 1000L;

    public enum NamesState {
        UNLOADED,
        READY,
        LEGACY_ONLY,
        DECRYPT_FAILED_LOCKED
    }

    private interface NamesMutator {
        void apply(Set<String> mutable);
    }

    private static final Object LOCK_MONITOR = new Object();
    private static final Object CODE_MONITOR = new Object();
    private static final Object NAMES_MONITOR = new Object();
    private static final AtomicBoolean WARM_IN_FLIGHT = new AtomicBoolean(false);
    private static final AtomicBoolean CODE_MIGRATION_IN_FLIGHT = new AtomicBoolean(false);
    private static final ExecutorService WARM_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "InstavionHiddenWarm");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static volatile Set<String> names;
    private static volatile NamesState namesState = NamesState.UNLOADED;
    private static volatile Boolean cachedHasCustomCode;

    private static int failedAttempts;
    private static int lockStrikes;
    private static long activeLockoutDurationMs = LOCKOUT_MS;
    private static long lockoutUntilElapsedMs;
    private static long lockoutUntilWallMs;
    private static long lockRefElapsedMs;
    private static long lockRefWallMs;
    private static int lockBootCount = -1;
    private static boolean lockLoaded;

    private HiddenChats() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Context app() {
        if (AppInit.ctx != null) {
            return AppInit.ctx.getApplicationContext();
        }
        try {
            Object inst = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication")
                    .invoke(null);
            return inst instanceof Application ? (Application) inst : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static volatile int namesVersion;

    public static int namesVersion() {
        return namesVersion;
    }

    public static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** Without spaces, direction marks and zero-width characters; Arabic and Latin dots alike. */
    public static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\s\\u200b-\\u200f\\u061c\\u2066-\\u2069\\ufeff]", "")
                .replace('\u06d4', '.').replace('\u3002', '.').replace('\u066b', '.').replace('\u066c', '.')
                .replace('\u2024', '.').replace('\u00b7', '.').replace('\u2022', '.').replace('\uff0e', '.')
                .replace('\u06cc', '\u064a').replace('\u0649', '\u064a').replace('\u06a9', '\u0643')
                .toLowerCase(Locale.ROOT).replace("\u0640", "");
    }

    private static boolean containsRtlChar(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            byte dir = Character.getDirectionality(s.charAt(i));
            if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING
                    || dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE) {
                return true;
            }
        }
        return false;
    }

    private static boolean isRtlUi(Context c) {
        try {
            if ("ar".equals(Locale.getDefault().getLanguage())) return true;
            if (c != null && c.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
                return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static boolean hasEnoughCoreChars(String s) {
        int alnum = 0;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isLetterOrDigit(s.charAt(i))) {
                alnum++;
                if (alnum >= MIN_LEGACY_VERIFY_LENGTH) return true;
            }
        }
        return false;
    }

    /**
     * In a right-to-left field prefix and suffix punctuation can look identical, so punctuation
     * moved to the opposite end is also accepted during RTL lookups only.
     */
    public static String swapEnds(String code) {
        if (code == null || code.isEmpty()) return "";
        int i = 0;
        while (i < code.length() && !Character.isLetterOrDigit(code.charAt(i))) i++;
        if (i > 0) return code.substring(i) + code.substring(0, i);
        int j = code.length();
        while (j > 0 && !Character.isLetterOrDigit(code.charAt(j - 1))) j--;
        return code.substring(j) + code.substring(0, j);
    }

    private static byte[] deriveHash(String normalized, byte[] salt, int iters) throws Exception {
        char[] chars = normalized.toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iters, PBKDF2_KEY_BITS);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance(PBKDF2_ALGO);
            return skf.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
            LocalCrypto.wipe(chars);
        }
    }

    private static boolean hasValidHashedCode(SharedPreferences p) {
        int ver = p.getInt(KEY_CODE_VER, 0);
        String hashB64 = p.getString(KEY_CODE_HASH, null);
        String saltB64 = p.getString(KEY_CODE_SALT, null);
        int iters = p.getInt(KEY_CODE_ITERS, 0);
        return ver == CODE_VER_PBKDF2
                && hashB64 != null && !hashB64.isEmpty()
                && saltB64 != null && !saltB64.isEmpty()
                && iters > 0;
    }

    private static boolean verifyStored(SharedPreferences p, String candidate) {
        if (candidate == null || candidate.isEmpty()) return false;
        if (!hasValidHashedCode(p)) return false;
        String hashB64 = p.getString(KEY_CODE_HASH, null);
        String saltB64 = p.getString(KEY_CODE_SALT, null);
        int iters = p.getInt(KEY_CODE_ITERS, 0);
        byte[] expected = null;
        byte[] salt = null;
        byte[] actual = null;
        try {
            expected = Base64.decode(hashB64, Base64.NO_WRAP);
            salt = Base64.decode(saltB64, Base64.NO_WRAP);
            actual = deriveHash(candidate, salt, iters);
            return MessageDigest.isEqual(expected, actual);
        } catch (Throwable t) {
            return false;
        } finally {
            LocalCrypto.wipe(expected);
            LocalCrypto.wipe(salt);
            LocalCrypto.wipe(actual);
        }
    }

    private static boolean persistHashedCode(SharedPreferences p, String normalized) {
        if (normalized == null || normalized.isEmpty()) return false;
        byte[] salt = null;
        byte[] hash = null;
        try {
            salt = LocalCrypto.randomBytes(SALT_BYTES);
            hash = deriveHash(normalized, salt, PBKDF2_ITERS);
            String hashB64 = Base64.encodeToString(hash, Base64.NO_WRAP);
            String saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP);
            boolean saved = p.edit()
                    .putString(KEY_CODE_HASH, hashB64)
                    .putString(KEY_CODE_SALT, saltB64)
                    .putInt(KEY_CODE_ITERS, PBKDF2_ITERS)
                    .putInt(KEY_CODE_VER, CODE_VER_PBKDF2)
                    .commit();
            if (!saved) return false;
            // Verify the persisted copy exactly once using in-memory derived bytes (no duplicate PBKDF2).
            String storedHash = p.getString(KEY_CODE_HASH, null);
            String storedSalt = p.getString(KEY_CODE_SALT, null);
            int storedIters = p.getInt(KEY_CODE_ITERS, 0);
            int storedVer = p.getInt(KEY_CODE_VER, 0);
            boolean ok = storedVer == CODE_VER_PBKDF2
                    && storedIters == PBKDF2_ITERS
                    && hashB64.equals(storedHash)
                    && saltB64.equals(storedSalt);
            if (ok) cachedHasCustomCode = Boolean.TRUE;
            return ok;
        } catch (Throwable t) {
            Diag.note("hidden.code", "persist failed: " + t.getClass().getSimpleName());
            return false;
        } finally {
            LocalCrypto.wipe(hash);
            LocalCrypto.wipe(salt);
        }
    }

    /**
     * Safely migrates a legacy plaintext code only when no valid hashed code exists yet.
     * If a valid {@code KEY_CODE_HASH} is already present, NEVER overwrite it with stale legacy data;
     * simply drop the obsolete legacy key without running PBKDF2.
     */
    private static void migrateLegacyCodeIfNeeded(SharedPreferences p) {
        if (p == null || !p.contains(KEY_LEGACY_CODE)) return;
        synchronized (CODE_MONITOR) {
            if (!p.contains(KEY_LEGACY_CODE)) return;
            if (hasValidHashedCode(p)) {
                p.edit().remove(KEY_LEGACY_CODE).commit();
                cachedHasCustomCode = Boolean.TRUE;
                return;
            }
            String legacy = p.getString(KEY_LEGACY_CODE, null);
            if (legacy == null || legacy.trim().isEmpty()) {
                p.edit().remove(KEY_LEGACY_CODE).commit();
                return;
            }
            String normalized = clean(legacy);
            if (normalized.isEmpty()) {
                p.edit().remove(KEY_LEGACY_CODE).commit();
                return;
            }
            if (persistHashedCode(p, normalized)) {
                p.edit().remove(KEY_LEGACY_CODE).commit();
            }
        }
    }

    /** Schedules any legacy plaintext-code PBKDF2 migration off the main thread. */
    public static void warmCodeMigrationAsync(final Context c) {
        if (c == null) return;
        final SharedPreferences p = prefs(c);
        if (!p.contains(KEY_LEGACY_CODE)) return;
        if (!CODE_MIGRATION_IN_FLIGHT.compareAndSet(false, true)) return;
        WARM_EXEC.execute(() -> {
            try {
                migrateLegacyCodeIfNeeded(p);
            } catch (Throwable t) {
                Diag.note("hidden.code", "async migration deferred: " + t.getClass().getSimpleName());
            } finally {
                CODE_MIGRATION_IN_FLIGHT.set(false);
            }
        });
    }

    // ---- encrypted hidden-chat list storage --------------------------------------------------------

    private static Set<String> decodeNamesJson(String json) throws JSONException {
        if (json == null || json.trim().isEmpty()) {
            throw new JSONException("Empty hidden-chats JSON payload");
        }
        Set<String> out = new HashSet<>();
        JSONArray arr = new JSONArray(json);
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "").trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static String encodeNamesJson(Set<String> set) {
        JSONArray arr = new JSONArray();
        for (String s : set) {
            if (s != null && !s.trim().isEmpty()) arr.put(s.trim());
        }
        return arr.toString();
    }

    public static NamesState getNamesState() {
        return namesState;
    }

    public static boolean isDecryptLocked() {
        return namesState == NamesState.DECRYPT_FAILED_LOCKED;
    }

    /** Attempts to recover and decrypt {@code KEY_NAMES_ENC} if Keystore became available again. */
    public static boolean retryDecryptNames(Context c) {
        if (c == null) return false;
        synchronized (NAMES_MONITOR) {
            names = loadNamesLocked(prefs(c));
            return namesState != NamesState.DECRYPT_FAILED_LOCKED;
        }
    }

    private static Set<String> loadNamesLocked(SharedPreferences p) {
        String enc = p.getString(KEY_NAMES_ENC, null);
        Set<String> legacyCopy = new HashSet<>(p.getStringSet(KEY_LEGACY_NAMES, Collections.<String>emptySet()));

        if (enc != null && !enc.isEmpty()) {
            if (!LocalCrypto.isEncrypted(enc)) {
                // Unknown/corrupted ciphertext format: lock writes so data is never destroyed.
                namesState = NamesState.DECRYPT_FAILED_LOCKED;
                Diag.note("hidden.names", "unrecognized encrypted format; locked to preserve data");
                return Collections.unmodifiableSet(legacyCopy);
            }
            try {
                String json = LocalCrypto.decrypt(NAMES_KEY_ALIAS, enc);
                Set<String> decoded = decodeNamesJson(json);
                // Safe upgrade from enc:v2: -> enc:v3: (AAD bound) with commit & read-back verification.
                if (!LocalCrypto.isEncryptedV3(enc)) {
                    try {
                        String upgraded = LocalCrypto.encrypt(NAMES_KEY_ALIAS, json);
                        if (json.equals(LocalCrypto.decrypt(NAMES_KEY_ALIAS, upgraded))) {
                            boolean committed = p.edit().putString(KEY_NAMES_ENC, upgraded).commit();
                            if (committed) {
                                String verify = p.getString(KEY_NAMES_ENC, null);
                                if (verify == null
                                        || !LocalCrypto.isEncryptedV3(verify)
                                        || !json.equals(LocalCrypto.decrypt(NAMES_KEY_ALIAS, verify))) {
                                    p.edit().putString(KEY_NAMES_ENC, enc).commit();
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                        // Roll back / keep existing enc:v2: entry untouched if upgrade cannot be verified.
                        try {
                            String cur = p.getString(KEY_NAMES_ENC, null);
                            if (cur != null && !cur.equals(enc)) {
                                p.edit().putString(KEY_NAMES_ENC, enc).commit();
                            }
                        } catch (Throwable ignoredRollback) { }
                    }
                }
                namesState = NamesState.READY;
                return Collections.unmodifiableSet(decoded);
            } catch (Throwable t) {
                // Critical: DO NOT treat list as empty and DO NOT regenerate key or overwrite KEY_NAMES_ENC.
                namesState = NamesState.DECRYPT_FAILED_LOCKED;
                Diag.note("hidden.names", "decrypt failed (" + t.getClass().getSimpleName() + "); locked to preserve existing data");
                return Collections.unmodifiableSet(legacyCopy);
            }
        }

        if (!legacyCopy.isEmpty()) {
            // Safe verified migration to Android Keystore AES-256-GCM; keep legacy if Keystore fails.
            try {
                String json = encodeNamesJson(legacyCopy);
                String cipher = LocalCrypto.encrypt(NAMES_KEY_ALIAS, json);
                if (json.equals(LocalCrypto.decrypt(NAMES_KEY_ALIAS, cipher))) {
                    boolean ok = p.edit().putString(KEY_NAMES_ENC, cipher).commit();
                    if (ok) {
                        String roundTrip = LocalCrypto.decrypt(NAMES_KEY_ALIAS, p.getString(KEY_NAMES_ENC, null));
                        if (json.equals(roundTrip)) {
                            p.edit().remove(KEY_LEGACY_NAMES).commit();
                            namesState = NamesState.READY;
                            return Collections.unmodifiableSet(legacyCopy);
                        }
                    }
                }
            } catch (Throwable t) {
                Diag.note("hidden.names", "legacy migration deferred: " + t.getClass().getSimpleName());
            }
            namesState = NamesState.LEGACY_ONLY;
            return Collections.unmodifiableSet(legacyCopy);
        }

        namesState = NamesState.READY;
        return Collections.unmodifiableSet(new HashSet<String>());
    }

    private static boolean mutateNames(Context c, NamesMutator mutator) {
        if (c == null || mutator == null) return false;
        synchronized (NAMES_MONITOR) {
            SharedPreferences p = prefs(c);
            // Always ensure disk state is loaded first so we never clobber an unreadable KEY_NAMES_ENC.
            if (names == null || namesState == NamesState.UNLOADED) {
                names = loadNamesLocked(p);
            }
            if (namesState == NamesState.DECRYPT_FAILED_LOCKED) {
                // One retry in case Keystore recovered transiently.
                names = loadNamesLocked(p);
                if (namesState == NamesState.DECRYPT_FAILED_LOCKED) {
                    Diag.note("hidden.names", "save refused: locked due to decrypt failure");
                    return false;
                }
            }
            // Build the mutated set STRICTLY AFTER verifying/recovering the live disk list.
            Set<String> updated = new HashSet<>(names != null ? names : Collections.<String>emptySet());
            mutator.apply(updated);
            return saveNamesLocked(p, updated);
        }
    }

    private static boolean saveNamesLocked(SharedPreferences p, Set<String> set) {
        // Refuse to overwrite an existing encrypted blob if key is invalidated or missing.
        if (p.contains(KEY_NAMES_ENC)) {
            LocalCrypto.KeyStatus ks = LocalCrypto.inspectKeyStatus(NAMES_KEY_ALIAS);
            if (ks != LocalCrypto.KeyStatus.VALID) {
                namesState = NamesState.DECRYPT_FAILED_LOCKED;
                Diag.note("hidden.names", "save refused: keystore key state=" + ks);
                return false;
            }
        }
        String prevEnc = p.getString(KEY_NAMES_ENC, null);
        boolean wroteNewEnc = false;
        try {
            String json = encodeNamesJson(set);
            String cipher = LocalCrypto.encryptVerified(NAMES_KEY_ALIAS, json);
            boolean ok = p.edit()
                    .putString(KEY_NAMES_ENC, cipher)
                    .commit();
            if (!ok) {
                throw new IllegalStateException("commit failed");
            }
            wroteNewEnc = true;
            String persisted = p.getString(KEY_NAMES_ENC, null);
            if (persisted == null
                    || !LocalCrypto.isEncryptedV3(persisted)
                    || !json.equals(LocalCrypto.decrypt(NAMES_KEY_ALIAS, persisted))) {
                throw new IllegalStateException("persisted round-trip mismatch");
            }
            if (p.contains(KEY_LEGACY_NAMES)) {
                p.edit().remove(KEY_LEGACY_NAMES).commit();
            }
            names = Collections.unmodifiableSet(new HashSet<>(set));
            namesVersion++;
            namesState = NamesState.READY;
            return true;
        } catch (Throwable t) {
            if (wroteNewEnc) {
                // Immediately roll back KEY_NAMES_ENC so a failed persisted verification never leaves unreadable data.
                try {
                    SharedPreferences.Editor rb = p.edit();
                    if (prevEnc != null) rb.putString(KEY_NAMES_ENC, prevEnc);
                    else rb.remove(KEY_NAMES_ENC);
                    rb.commit();
                } catch (Throwable ignoredRollback) { }
            }
            // Do NOT mutate in-memory cache or destroy persisted data when save fails.
            Diag.note("hidden.names", "encrypted save failed: " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** Returns the already-loaded cache without ever triggering Keystore I/O on the calling thread. */
    public static Set<String> namesIfLoaded() {
        return names;
    }

    public static Set<String> names() {
        Set<String> n = names;
        if (n != null) return n;
        Context c = app();
        if (c == null) return Collections.emptySet();
        synchronized (NAMES_MONITOR) {
            if (names == null) {
                names = loadNamesLocked(prefs(c));
            }
            return names;
        }
    }

    public static void warmNamesAsync(final Context c) {
        if (c == null || names != null) return;
        if (!WARM_IN_FLIGHT.compareAndSet(false, true)) return;
        final Context appCtx = c.getApplicationContext();
        WARM_EXEC.execute(() -> {
            try {
                synchronized (NAMES_MONITOR) {
                    if (names == null) {
                        names = loadNamesLocked(prefs(appCtx));
                    }
                }
            } catch (Throwable t) {
                Diag.note("hidden.names", "async warm failed: " + t.getClass().getSimpleName());
            } finally {
                WARM_IN_FLIGHT.set(false);
            }
        });
    }

    private static boolean hasPersistedNamesHint(Context c) {
        try {
            SharedPreferences p = prefs(c);
            String enc = p.getString(KEY_NAMES_ENC, null);
            if (enc != null && !enc.isEmpty()) return true;
            Set<String> legacy = p.getStringSet(KEY_LEGACY_NAMES, Collections.<String>emptySet());
            return legacy != null && !legacy.isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Exact normalized match against a single chat title/username node. */
    public static String matchExact(String text) {
        Set<String> n = namesIfLoaded();
        if (n == null || n.isEmpty() || text == null || text.isEmpty()) return null;
        String t = norm(text);
        if (t.isEmpty()) return null;
        if (t.startsWith("@")) t = t.substring(1).trim();
        for (String name : n) {
            String k = norm(name);
            if (k.startsWith("@")) k = k.substring(1).trim();
            if (!k.isEmpty() && t.equals(k)) return name;
        }
        return null;
    }

    /** The hidden chat's name found in this text (a row's description, a notification), or null. */
    public static String match(String text) {
        Set<String> n = names();
        if (n.isEmpty() || text == null || text.isEmpty()) return null;
        String[] lines = text.split("\\r?\\n");
        for (String rawLine : lines) {
            String line = norm(rawLine);
            if (line.isEmpty()) continue;
            for (String name : n) {
                String k = norm(name);
                if (k.length() < 2) continue;
                if (line.equals(k) || line.equals("@" + k)) return name;
                // Leading segment match for accessibility descriptions like "Name, Sent 2m ago" or "Name: hi"
                if (line.startsWith(k)) {
                    char next = line.charAt(k.length());
                    if (isBoundary(next)) return name;
                }
                if (line.startsWith("@" + k)) {
                    int idx = k.length() + 1;
                    if (idx < line.length() && isBoundary(line.charAt(idx))) return name;
                }
                // Comma/bullet/colon-separated segments (e.g. notification or grouped summary)
                if (k.length() >= 3) {
                    int pos = line.indexOf(k);
                    while (pos >= 0) {
                        boolean leftOk = pos == 0 || isBoundary(line.charAt(pos - 1));
                        int end = pos + k.length();
                        boolean rightOk = end == line.length() || isBoundary(line.charAt(end));
                        if (leftOk && rightOk) return name;
                        pos = line.indexOf(k, pos + 1);
                    }
                }
            }
        }
        return null;
    }

    private static boolean isBoundary(char c) {
        return !Character.isLetterOrDigit(c) && c != '_' && c != '.';
    }

    public static boolean isHidden(String name) {
        if (name == null) return false;
        String k = norm(name);
        for (String n : names()) if (norm(n).equals(k)) return true;
        return false;
    }

    /** Returns true ONLY when the updated hidden-chat list was encrypted and persisted to disk. */
    public static boolean hide(Context c, String name) {
        if (c == null || name == null || name.trim().isEmpty()) return false;
        final String trimmed = name.trim();
        boolean saved = mutateNames(c, updated -> updated.add(trimmed));
        java.util.Set<String> cur = names;
        if (saved && cur != null) Diag.note("hidden.chats", "count=" + cur.size());
        return saved;
    }

    /** Returns true ONLY when the updated hidden-chat list was encrypted and persisted to disk. */
    public static boolean unhide(Context c, String name) {
        if (c == null || name == null) return false;
        final String target = norm(name);
        return mutateNames(c, updated -> {
            Set<String> keep = new HashSet<>();
            for (String x : updated) {
                if (!norm(x).equals(target)) keep.add(x);
            }
            updated.clear();
            updated.addAll(keep);
        });
    }

    /** Returns true ONLY when the cleared hidden-chat list was encrypted and persisted to disk. */
    public static boolean unhideAll(Context c) {
        if (c == null) return false;
        return mutateNames(c, Set::clear);
    }

    /** Fast non-PBKDF2 check suitable for UI gating and search debouncing. */
    public static boolean hasCustomCodeFast(Context c) {
        Boolean cached = cachedHasCustomCode;
        if (cached != null) return cached;
        if (c == null) return false;
        SharedPreferences p = prefs(c);
        boolean has = hasValidHashedCode(p);
        if (!has) {
            String legacy = p.getString(KEY_LEGACY_CODE, null);
            has = legacy != null && !legacy.trim().isEmpty();
        }
        cachedHasCustomCode = has;
        return has;
    }

    /** True only after a user has configured a custom secret code (or holds a legacy saved code). */
    public static boolean hasCustomCode(Context c) {
        if (c == null) return false;
        SharedPreferences p = prefs(c);
        warmCodeMigrationAsync(c);
        boolean has = hasValidHashedCode(p);
        if (!has) {
            String legacy = p.getString(KEY_LEGACY_CODE, null);
            has = legacy != null && !legacy.trim().isEmpty();
        }
        cachedHasCustomCode = has;
        return has;
    }

    /** Returns masked placeholder so the secret code is never exposed to UI or logs. */
    public static String code(Context c) {
        if (c != null) warmCodeMigrationAsync(c);
        return MASKED_CODE;
    }

    // ---- persistent, clock-skew-clamped lockout ---------------------------------------------------

    private static int currentBootCount(Context c) {
        if (c == null) return -1;
        try {
            return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static long computeLockoutDurationMs(int strikes) {
        int clamped = Math.max(0, Math.min(strikes, 4));
        long dur = LOCKOUT_MS;
        for (int i = 0; i < clamped; i++) {
            dur = Math.min(dur * 4L, MAX_LOCKOUT_MS);
        }
        return dur;
    }

    private static void loadLockStateLocked(Context c) {
        if (lockLoaded || c == null) return;
        SharedPreferences p = prefs(c);
        failedAttempts = Math.max(0, p.getInt(KEY_FAIL_COUNT, 0));
        lockStrikes = Math.max(0, p.getInt(KEY_LOCK_STRIKES, 0));
        long savedDur = p.getLong(KEY_LOCK_DURATION, LOCKOUT_MS);
        activeLockoutDurationMs = (savedDur >= LOCKOUT_MS && savedDur <= MAX_LOCKOUT_MS) ? savedDur : LOCKOUT_MS;
        lockoutUntilElapsedMs = p.getLong(KEY_LOCK_ELAPSED, 0L);
        lockoutUntilWallMs = p.getLong(KEY_LOCK_WALL, 0L);
        lockRefElapsedMs = p.getLong(KEY_LOCK_REF_ELAPSED, 0L);
        lockRefWallMs = p.getLong(KEY_LOCK_REF_WALL, 0L);
        lockBootCount = p.getInt(KEY_LOCK_BOOT_COUNT, -1);
        lockLoaded = true;
    }

    private static void saveLockStateLocked(Context c) {
        if (c == null) return;
        prefs(c).edit()
                .putInt(KEY_FAIL_COUNT, failedAttempts)
                .putInt(KEY_LOCK_STRIKES, lockStrikes)
                .putLong(KEY_LOCK_DURATION, activeLockoutDurationMs)
                .putLong(KEY_LOCK_ELAPSED, lockoutUntilElapsedMs)
                .putLong(KEY_LOCK_WALL, lockoutUntilWallMs)
                .putLong(KEY_LOCK_REF_ELAPSED, lockRefElapsedMs)
                .putLong(KEY_LOCK_REF_WALL, lockRefWallMs)
                .putInt(KEY_LOCK_BOOT_COUNT, lockBootCount)
                .commit();
    }

    private static long remainingLockoutMsLocked(Context c) {
        loadLockStateLocked(c);
        if (lockoutUntilElapsedMs == 0L && lockoutUntilWallMs == 0L) return 0L;

        long nowElapsed = SystemClock.elapsedRealtime();
        long nowWall = System.currentTimeMillis();
        int curBoot = currentBootCount(c);
        boolean sameBoot;
        if (lockBootCount >= 0 && curBoot >= 0) {
            sameBoot = (curBoot == lockBootCount) && nowElapsed >= lockRefElapsedMs;
        } else {
            sameBoot = lockRefElapsedMs > 0L && nowElapsed >= lockRefElapsedMs;
        }
        long capMs = Math.max(LOCKOUT_MS, Math.min(activeLockoutDurationMs, MAX_LOCKOUT_MS));
        long remaining = 0L;

        if (sameBoot && lockoutUntilElapsedMs > 0L) {
            // Monotonic clock immune to user changing device date/time within the same boot.
            remaining = lockoutUntilElapsedMs - nowElapsed;
        } else if (lockoutUntilWallMs > 0L) {
            // After reboot, fall back to wall-clock difference clamped strictly to capMs.
            long delta = lockoutUntilWallMs - nowWall;
            if (lockRefWallMs > 0L && nowWall < lockRefWallMs) {
                // Clock rolled backward after lockout was recorded: hold full active window.
                remaining = capMs;
            } else {
                remaining = Math.min(delta, capMs);
            }
        }

        if (remaining <= 0L) {
            lockoutUntilElapsedMs = 0L;
            lockoutUntilWallMs = 0L;
            lockRefElapsedMs = 0L;
            lockRefWallMs = 0L;
            lockBootCount = -1;
            saveLockStateLocked(c);
            return 0L;
        }
        return Math.min(remaining, capMs);
    }

    public static boolean isTemporarilyLockedOut() {
        return remainingLockoutMs(app()) > 0L;
    }

    public static boolean isTemporarilyLockedOut(Context c) {
        return remainingLockoutMs(c) > 0L;
    }

    public static long remainingLockoutMs(Context c) {
        synchronized (LOCK_MONITOR) {
            return remainingLockoutMsLocked(c);
        }
    }

    private static void recordFailureLocked(Context c) {
        loadLockStateLocked(c);
        int fails = ++failedAttempts;
        if (fails >= MAX_FAILED_ATTEMPTS) {
            long dur = computeLockoutDurationMs(lockStrikes);
            long nowElapsed = SystemClock.elapsedRealtime();
            long nowWall = System.currentTimeMillis();
            activeLockoutDurationMs = dur;
            lockStrikes = Math.min(lockStrikes + 1, 10);
            lockRefElapsedMs = nowElapsed;
            lockRefWallMs = nowWall;
            lockBootCount = currentBootCount(c);
            lockoutUntilElapsedMs = nowElapsed + dur;
            lockoutUntilWallMs = nowWall + dur;
            failedAttempts = 0;
        }
        saveLockStateLocked(c);
    }

    private static void resetFailuresLocked(Context c) {
        loadLockStateLocked(c);
        if (failedAttempts == 0 && lockStrikes == 0 && lockoutUntilElapsedMs == 0L && lockoutUntilWallMs == 0L) {
            return;
        }
        failedAttempts = 0;
        lockStrikes = 0;
        activeLockoutDurationMs = LOCKOUT_MS;
        lockoutUntilElapsedMs = 0L;
        lockoutUntilWallMs = 0L;
        lockRefElapsedMs = 0L;
        lockRefWallMs = 0L;
        lockBootCount = -1;
        saveLockStateLocked(c);
    }

    /** Dedicated prompt verification: enforces lockout and increments failed attempts on mismatch. */
    public static boolean matchesCode(Context c, String input) {
        return matchesCodeInternal(c, input, true);
    }

    /**
     * Read-only verification for background debounced search matching:
     * NEVER increments failed attempts or triggers lockout on normal Instagram searches.
     */
    public static boolean matchesCodeForSearch(Context c, String input) {
        return matchesCodeInternal(c, input, false);
    }

    private static boolean matchesCodeInternal(Context c, String input, boolean countAttempt) {
        if (c == null || input == null) return false;
        String typed = clean(input);
        if (typed.length() < MIN_LEGACY_VERIFY_LENGTH) return false;
        SharedPreferences p = prefs(c);
        // Perform any legacy code migration before acquiring LOCK_MONITOR to preserve strict lock order.
        migrateLegacyCodeIfNeeded(p);

        String swapped = swapEnds(typed);
        boolean trySwap = !swapped.equals(typed)
                && hasEnoughCoreChars(typed)
                && (containsRtlChar(typed) || isRtlUi(c));

        synchronized (LOCK_MONITOR) {
            if (remainingLockoutMsLocked(c) > 0L) return false;

            if (hasValidHashedCode(p)) {
                boolean ok = verifyStored(p, typed) || (trySwap && verifyStored(p, swapped));
                if (countAttempt) {
                    if (ok) resetFailuresLocked(c); else recordFailureLocked(c);
                } else if (ok) {
                    resetFailuresLocked(c);
                }
                return ok;
            }

            // Preserve access only for users migrating from a previously saved legacy code whose hash migration failed.
            if (p.contains(KEY_LEGACY_CODE)) {
                String rawLegacy = p.getString(KEY_LEGACY_CODE, null);
                if (rawLegacy == null || rawLegacy.trim().isEmpty()) return false;
                String legacy = clean(rawLegacy);
                byte[] typedBytes = typed.getBytes(StandardCharsets.UTF_8);
                byte[] legacyBytes = legacy.getBytes(StandardCharsets.UTF_8);
                byte[] swappedBytes = trySwap ? swapped.getBytes(StandardCharsets.UTF_8) : null;
                try {
                    boolean ok = MessageDigest.isEqual(typedBytes, legacyBytes)
                            || (swappedBytes != null && MessageDigest.isEqual(swappedBytes, legacyBytes));
                    if (countAttempt) {
                        if (ok) resetFailuresLocked(c); else recordFailureLocked(c);
                    } else if (ok) {
                        resetFailuresLocked(c);
                    }
                    return ok;
                } finally {
                    LocalCrypto.wipe(typedBytes);
                    LocalCrypto.wipe(legacyBytes);
                    LocalCrypto.wipe(swappedBytes);
                }
            }

            // No hardcoded default code is ever accepted for new activations.
            return false;
        }
    }

    /** Enforces unified minimum length ({@link #MIN_NEW_CODE_LENGTH}) for all new or changed codes. */
    public static boolean setCode(Context c, String code) {
        if (c == null || code == null) return false;
        String normalized = clean(code.trim());
        if (normalized.length() < MIN_NEW_CODE_LENGTH) return false;
        SharedPreferences p = prefs(c);
        boolean ok;
        synchronized (CODE_MONITOR) {
            ok = persistHashedCode(p, normalized);
            if (ok) {
                p.edit().remove(KEY_LEGACY_CODE).commit();
            }
        }
        if (ok) {
            synchronized (LOCK_MONITOR) {
                resetFailuresLocked(c);
            }
            return true;
        }
        return false;
    }

    /** True: hidden chats' notifications are dropped. False: shown without name and text. */
    public static boolean mute(Context c) {
        return prefs(c).getBoolean("mute", false);
    }

    public static void setMute(Context c, boolean on) {
        prefs(c).edit().putBoolean("mute", on).apply();
    }

    // ---- notifications (called by the patched Instagram code) -------------------------------------

    public static void notify(NotificationManager nm, int id, Notification n) {
        notify(nm, null, id, n);
    }

    public static void notify(NotificationManager nm, String tag, int id, Notification n) {
        if (nm == null) return;
        Notification out = n;
        Context c = null;
        Set<String> cached = null;
        NamesState st = NamesState.UNLOADED;
        boolean maskedOrLocked = false;
        try {
            if (n != null) {
                c = app();
                if (!FeatureVisibility.HIDDEN_CHATS_ENABLED) {
                    if (c != null) {
                        try {
                            out = ChatNotifyRules.apply(c, nm, out, describe(out));
                        } catch (Throwable ignored) { }
                    }
                    nm.notify(tag, id, out);
                    return;
                }
                cached = names;
                st = namesState;

                if (cached == null) {
                    // Never run heavy Android Keystore decryption on the notification thread.
                    if (c != null) {
                        warmNamesAsync(c);
                        if (hasPersistedNamesHint(c)) {
                            out = anonymous(c, n);
                            maskedOrLocked = true;
                            Diag.hit("hidden.notification_masked_warming");
                        }
                    }
                } else if (st == NamesState.DECRYPT_FAILED_LOCKED) {
                    // Fail-safe privacy: encrypted hidden list exists but cannot be read right now.
                    if (c != null) {
                        out = anonymous(c, n);
                        maskedOrLocked = true;
                        Diag.hit("hidden.notification_masked_locked");
                    } else {
                        return;
                    }
                } else if (!cached.isEmpty()) {
                    String who = match(describe(n));
                    if (who != null) {
                        if (c != null && mute(c)) {
                            Diag.hit("hidden.notification_muted");
                            return;
                        }
                        out = anonymous(c, n);
                        maskedOrLocked = true;
                        Diag.hit("hidden.notification_masked");
                    }
                }
            }
        } catch (Throwable t) {
            Diag.fail("hidden.error", t);
            // Fail-closed privacy: never leak an unmasked notification when hidden chats may exist.
            boolean maybeHidden = (st == NamesState.DECRYPT_FAILED_LOCKED)
                    || (cached != null && !cached.isEmpty())
                    || (cached == null && c != null && hasPersistedNamesHint(c));
            if (n != null && maybeHidden) {
                if (c != null) {
                    try {
                        out = anonymous(c, n);
                        maskedOrLocked = true;
                    } catch (Throwable ignoredMask) {
                        return;
                    }
                } else {
                    return;
                }
            } else {
                out = n;
            }
        }
        if (!maskedOrLocked && out != null && c != null) {
            try {
                out = ChatNotifyRules.apply(c, nm, out, describe(out));
            } catch (Throwable ignored) { }
        }
        nm.notify(tag, id, out);
    }

    /** Everything a notification says: titles, text, conversation name and each message's sender. */
    private static String describe(Notification n) {
        StringBuilder sb = new StringBuilder();
        Bundle e = n.extras;
        if (e != null) {
            for (String k : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT,
                    Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_CONVERSATION_TITLE,
                    Notification.EXTRA_SUMMARY_TEXT}) {
                CharSequence v = e.getCharSequence(k);
                if (v != null) sb.append(v).append('\n');
            }
            Parcelable[] msgs = e.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (msgs != null) {
                for (Parcelable p : msgs) {
                    if (p instanceof Bundle) {
                        CharSequence s = ((Bundle) p).getCharSequence("sender");
                        if (s != null) sb.append(s).append('\n');
                    }
                }
            }
        }
        if (n.tickerText != null) sb.append(n.tickerText);
        return sb.toString();
    }

    /** The same notification with no name, no words, no picture and no conversation shortcut. */
    private static Notification anonymous(Context c, Notification n) {
        if (c == null) return n;
        Notification.Builder b = Notification.Builder.recoverBuilder(c, n);
        b.setStyle(null);
        b.setContentTitle("Instagram");
        b.setContentText("لديك رسالة جديدة");
        b.setSubText(null);
        b.setTicker(null);
        b.setLargeIcon((android.graphics.drawable.Icon) null);
        b.setPublicVersion(null);
        if (Build.VERSION.SDK_INT >= 30) b.setShortcutId(null);
        if (Build.VERSION.SDK_INT >= 29) b.setLocusId(null);
        Notification out = b.build();
        if (out.extras != null) {
            out.extras.remove(Notification.EXTRA_MESSAGES);
            out.extras.remove(Notification.EXTRA_HISTORIC_MESSAGES);
            out.extras.remove(Notification.EXTRA_CONVERSATION_TITLE);
            out.extras.remove(Notification.EXTRA_PEOPLE_LIST);
        }
        return out;
    }
}
