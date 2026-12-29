package venista.app.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

import java.security.MessageDigest;

import venista.app.trace.Trace;

/**
 * Keeps this build from being re-signed and passed off as someone else's. At startup the app's own
 * signing certificate is hashed (SHA-256) and checked against the expected hash baked into the
 * build. If they differ — the APK was re-signed, repackaged, or its certificate stripped — the app
 * disables itself for good: a flag is written and every later start stops at once.
 *
 * The expected hash is not stored in the clear: it is de-obfuscated at runtime from several pieces
 * (see {@link #expected}). When no hash is set (debug / CI test key) the guard stays inert and only
 * writes the live hash and its obfuscated form to the trace, so a release signed with the real key
 * can read it once and paste it in.
 *
 * This is one honest layer. It cannot by itself stop someone who rewrites the check out of the DEX;
 * it does break casual re-signing, which is what theft of a fork usually is.
 */
public final class SignatureGuard {
    private static final String SYS = "ifl_sys", DEAD = "x";
    // obfuscation key: the expected hash is XORed byte-by-byte with this before being stored
    private static final int MASK = 0x3C;

    private static final int[] DEV_PKG_OBF = {
        0x4A, 0x59, 0x52, 0x55, 0x4F, 0x48, 0x5D, 0x12, 0x5D, 0x4C, 0x4C
    }; // "venista.app" XOR MASK

    public enum VerifyResult {
        AUTHENTIC,
        UNKNOWN,
        TAMPERED
    }

    private static final long RECHECK_INTERVAL_MS = 60_000L;
    private static final long UNKNOWN_RETRY_INTERVAL_MS = 15_000L;
    private static final int MAX_CONSECUTIVE_UNKNOWN = 3;
    private static volatile VerifyResult lastResult = VerifyResult.UNKNOWN;
    private static volatile boolean lastVerified;
    private static volatile long lastCheckElapsedMs;
    private static volatile int consecutiveUnknown;
    private static volatile String lastTamperReason = "unknown";

    private SignatureGuard() {}

    static String getLastTamperReason() {
        return lastTamperReason;
    }

    /**
     * The expected signing certificate SHA-256, split and reversed-XOR encoded so it is not a
     * single greppable literal. Matches the current release signing certificate:
     * a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc
     */
    private static String[] parts() {
        return new String[]{
            "5f58095a5e0d0b5d5e09080b585f590",
            "c080a5e04580504050a0e5e050f5d0b085",
            "80809085f040d5f090d5a5f0c09055d5d",
            "5f0c0b0d5805095d0c045d580c085d"
        };
    }

    /** Must be the first thing INSTAVION runs. Never lets a re-signed copy continue. */
    public static void check(Context c) {
        if (c == null) return;
        VerifyResult result = evaluate(c);
        if (result == VerifyResult.TAMPERED) {
            die(c);
        }
    }

    private static VerifyResult evaluate(Context c) {
        if (c == null) return VerifyResult.UNKNOWN;
        long now = SystemClock.elapsedRealtime();
        try {
            if (isStandaloneDevDebug(c)) {
                lastResult = VerifyResult.AUTHENTIC;
                lastVerified = true;
                lastCheckElapsedMs = now;
                Trace.step("SignatureGuard", "dev standalone debug build — check skipped");
                return VerifyResult.AUTHENTIC;
            }
            SharedPreferences sp = c.getSharedPreferences(SYS, Context.MODE_PRIVATE);
            String want = expected();
            if (want == null || want.isEmpty()) {
                if (sp.getBoolean(DEAD, false)) {
                    lastTamperReason = "persisted DEAD flag with empty expected hash";
                    lastResult = VerifyResult.TAMPERED;
                    lastVerified = false;
                    lastCheckElapsedMs = now;
                    return VerifyResult.TAMPERED;
                }
                String live = liveHash(c);
                lastResult = VerifyResult.UNKNOWN;
                lastVerified = false;
                lastCheckElapsedMs = now;
                consecutiveUnknown++;
                Trace.step("SignatureGuard", "no expected hash set; signature=" + live);
                return VerifyResult.UNKNOWN;
            }

            SigState state = inspectSignatures(c);
            if (state == null) {
                // Transient PackageManager failure: do not brick a legitimate install on an unreadable state.
                // Still respect a previously confirmed tamper flag.
                if (sp.getBoolean(DEAD, false)) {
                    lastTamperReason = "persisted DEAD flag while signature unreadable";
                    lastResult = VerifyResult.TAMPERED;
                    lastVerified = false;
                    lastCheckElapsedMs = now;
                    return VerifyResult.TAMPERED;
                }
                lastResult = VerifyResult.UNKNOWN;
                lastVerified = false;
                lastCheckElapsedMs = now;
                consecutiveUnknown++;
                Trace.step("SignatureGuard", "signature unreadable (transient) — count=" + consecutiveUnknown);
                return VerifyResult.UNKNOWN;
            }
            if (state.multipleSigners) {
                sp.edit().putBoolean(DEAD, true).commit();
                lastTamperReason = "unauthorized multiple signers detected";
                lastResult = VerifyResult.TAMPERED;
                lastVerified = false;
                lastCheckElapsedMs = now;
                Trace.step("SignatureGuard", lastTamperReason);
                return VerifyResult.TAMPERED;
            }
            if (!isValidHexSha256(state.activeSha256)) {
                if (sp.getBoolean(DEAD, false)) {
                    lastTamperReason = "persisted DEAD flag with invalid digest shape";
                    lastResult = VerifyResult.TAMPERED;
                    lastVerified = false;
                    lastCheckElapsedMs = now;
                    return VerifyResult.TAMPERED;
                }
                lastResult = VerifyResult.UNKNOWN;
                lastVerified = false;
                lastCheckElapsedMs = now;
                consecutiveUnknown++;
                Trace.step("SignatureGuard", "invalid digest shape — count=" + consecutiveUnknown);
                return VerifyResult.UNKNOWN;
            }
            if (!constEquals(state.activeSha256, want)) {
                sp.edit().putBoolean(DEAD, true).commit();
                lastTamperReason = "signature mismatch: got=" + state.activeSha256.substring(0, 12)
                        + "... want=" + want.substring(0, Math.min(12, want.length())) + "...";
                lastResult = VerifyResult.TAMPERED;
                lastVerified = false;
                lastCheckElapsedMs = now;
                Trace.step("SignatureGuard", lastTamperReason);
                return VerifyResult.TAMPERED;
            }
            // Genuine match verified right now: clear any stale flag to prevent false-positive lockouts.
            lastResult = VerifyResult.AUTHENTIC;
            lastVerified = true;
            lastCheckElapsedMs = now;
            consecutiveUnknown = 0;
            if (sp.getBoolean(DEAD, false)) {
                sp.edit().remove(DEAD).commit();
            }
            return VerifyResult.AUTHENTIC;
        } catch (Throwable t) {
            try {
                SharedPreferences sp = c.getSharedPreferences(SYS, Context.MODE_PRIVATE);
                if (sp.getBoolean(DEAD, false)) {
                    lastResult = VerifyResult.TAMPERED;
                    lastVerified = false;
                    lastCheckElapsedMs = now;
                    return VerifyResult.TAMPERED;
                }
            } catch (Throwable ignoredDead) { }
            lastResult = VerifyResult.UNKNOWN;
            lastVerified = false;
            lastCheckElapsedMs = now;
            consecutiveUnknown++;
            Trace.step("SignatureGuard", "check skipped: " + t.getClass().getSimpleName());
            return VerifyResult.UNKNOWN;
        }
    }

    /**
     * Returns cached signing verification state within cooldown windows:
     * {@link #RECHECK_INTERVAL_MS} for {@link VerifyResult#AUTHENTIC},
     * {@link #UNKNOWN_RETRY_INTERVAL_MS} for transient {@link VerifyResult#UNKNOWN}.
     * Confirmed {@link VerifyResult#TAMPERED} is never bypassed.
     */
    public static VerifyResult verifyState(Context c) {
        if (c == null) return VerifyResult.UNKNOWN;
        long now = SystemClock.elapsedRealtime();
        long elapsed = now - lastCheckElapsedMs;
        if (elapsed >= 0L && lastCheckElapsedMs > 0L) {
            if (lastResult == VerifyResult.AUTHENTIC && elapsed < RECHECK_INTERVAL_MS) {
                return VerifyResult.AUTHENTIC;
            }
            if (lastResult == VerifyResult.UNKNOWN && elapsed < UNKNOWN_RETRY_INTERVAL_MS) {
                return VerifyResult.UNKNOWN;
            }
        }
        return evaluate(c);
    }

    /**
     * Multi-point verification gate called from INSTAVION entry screens.
     * Allows brief transient {@link VerifyResult#UNKNOWN} results (up to {@link #MAX_CONSECUTIVE_UNKNOWN})
     * so a single OS error does not brick a legitimate install, then fails closed if unreadable state
     * persists. Always calls {@link #die(Context)} on confirmed {@link VerifyResult#TAMPERED}.
     */
    public static boolean verifyOrDie(Context c, String site) {
        if (c == null) return false;
        VerifyResult result = verifyState(c);
        if (result == VerifyResult.TAMPERED) {
            Trace.step("SignatureGuard", "secondary verification TAMPERED at " + site);
            die(c);
            return false;
        }
        if (result == VerifyResult.UNKNOWN) {
            Trace.step("SignatureGuard", "secondary verification UNKNOWN at " + site + " (count=" + consecutiveUnknown + ")");
            if (consecutiveUnknown >= MAX_CONSECUTIVE_UNKNOWN) {
                return false;
            }
        }
        return true;
    }

    /** Returns true only when this installation passes signing verification (or is standalone dev debug). */
    public static boolean isAuthentic(Context c) {
        if (c == null) return false;
        try {
            if (isStandaloneDevDebug(c)) return true;
            String want = expected();
            if (want == null || want.isEmpty()) return false;
            SigState state = inspectSignatures(c);
            if (state == null || state.multipleSigners || !isValidHexSha256(state.activeSha256)) {
                return false;
            }
            boolean ok = constEquals(state.activeSha256, want);
            if (ok) {
                lastResult = VerifyResult.AUTHENTIC;
                lastVerified = true;
                lastCheckElapsedMs = SystemClock.elapsedRealtime();
                consecutiveUnknown = 0;
            }
            return ok;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isStandaloneDevDebug(Context c) {
        try {
            int flags = c.getApplicationInfo().flags;
            boolean debuggable = (flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
            return debuggable && constEquals(c.getPackageName(), decodeDevPkg());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String decodeDevPkg() {
        char[] out = new char[DEV_PKG_OBF.length];
        for (int i = 0; i < DEV_PKG_OBF.length; i++) {
            out[i] = (char) ((DEV_PKG_OBF[i] ^ MASK) & 0xFF);
        }
        return new String(out);
    }

    private static boolean isValidHexSha256(String s) {
        if (s == null || s.length() != 64) return false;
        for (int i = 0; i < 64; i++) {
            char ch = s.charAt(i);
            boolean ok = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!ok) return false;
        }
        return true;
    }

    private static final class SigState {
        final boolean multipleSigners;
        final String activeSha256;

        SigState(boolean multipleSigners, String activeSha256) {
            this.multipleSigners = multipleSigners;
            this.activeSha256 = activeSha256;
        }
    }

    private static void die(Context c) {
        String msg = "SignatureGuard STOP: " + lastTamperReason;
        try {
            android.util.Log.e("INSTAVION", msg);
        } catch (Throwable ignored) { }
        try {
            Trace.step("SignatureGuard", msg);
        } catch (Throwable ignored) { }
        try {
            if (c != null) {
                CrashExporter.exportText(c, "instavion_guard_sig_",
                        msg + "\nPackage: " + c.getPackageName()
                        + "\nSDK: " + Build.VERSION.SDK_INT + "\n");
            }
        } catch (Throwable ignored) { }
        Process.killProcess(Process.myPid());
        System.exit(10);
    }

    private static String liveHash(Context c) throws Exception {
        SigState st = inspectSignatures(c);
        return st == null ? null : st.activeSha256;
    }

    @SuppressWarnings("deprecation")
    private static SigState inspectSignatures(Context c) throws Exception {
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        if (Build.VERSION.SDK_INT >= 28) {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            SigningInfo si = pi.signingInfo;
            if (si == null) return null;
            if (si.hasMultipleSigners()) {
                return new SigState(true, null);
            }
            Signature[] hist = si.getSigningCertificateHistory();
            if (hist == null || hist.length == 0) return null;
            // In APK Signature Scheme v3 rotation history, the last element is the active signer.
            return new SigState(false, sha256Hex(hist[hist.length - 1].toByteArray()));
        } else {
            Signature[] sigs = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
            if (sigs == null || sigs.length == 0) return null;
            if (sigs.length > 1) return new SigState(true, null);
            return new SigState(false, sha256Hex(sigs[0].toByteArray()));
        }
    }

    private static String sha256Hex(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] h = md.digest(data);
        StringBuilder sb = new StringBuilder(h.length * 2);
        for (byte b : h) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16))
              .append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /** Puts the pieces back together and undoes the XOR mask. */
    private static String expected() {
        StringBuilder joined = new StringBuilder();
        for (String p : parts()) joined.append(p);
        String s = joined.toString();
        if (s.isEmpty()) return "";
        return deobfuscate(s);
    }

    /** hex( reverse( each-utf8-byte XOR MASK ) ) — what to paste into {@link #parts()}. */
    static String obfuscate(String hash) {
        byte[] b = hash.getBytes();
        StringBuilder sb = new StringBuilder();
        for (int i = b.length - 1; i >= 0; i--) {
            int x = (b[i] ^ MASK) & 0xFF;
            sb.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
        }
        return sb.toString();
    }

    private static String deobfuscate(String obf) {
        try {
            int n = obf.length() / 2;
            byte[] b = new byte[n];
            for (int i = 0; i < n; i++) {
                int x = (Character.digit(obf.charAt(i * 2), 16) << 4) | Character.digit(obf.charAt(i * 2 + 1), 16);
                b[n - 1 - i] = (byte) ((x ^ MASK) & 0xFF);
            }
            return new String(b);
        } catch (Throwable t) {
            return "";
        }
    }

    /** Length-constant compare, so timing does not leak the hash. */
    private static boolean constEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }
}
