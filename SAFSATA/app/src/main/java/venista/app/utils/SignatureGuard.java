package venista.app.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Process;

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

    private SignatureGuard() {}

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
        try {
            if (isStandaloneDevDebug(c)) {
                Trace.step("SignatureGuard", "dev standalone debug build — check skipped");
                return;
            }
            SharedPreferences sp = c.getSharedPreferences(SYS, Context.MODE_PRIVATE);
            String want = expected();
            if (want == null || want.isEmpty()) {
                String live = liveHash(c);
                Trace.step("SignatureGuard", "no expected hash set; signature=" + live);
                return;
            }

            SigState state = inspectSignatures(c);
            if (state == null) {
                // Transient PackageManager failure: do not brick a legitimate install on an unreadable state.
                // Still respect a previously confirmed tamper flag.
                if (sp.getBoolean(DEAD, false)) die(c);
                Trace.step("SignatureGuard", "signature unreadable (transient) — skipped");
                return;
            }
            if (state.multipleSigners) {
                sp.edit().putBoolean(DEAD, true).apply();
                Trace.step("SignatureGuard", "unauthorized multiple signers detected — disabled");
                die(c);
                return;
            }
            if (!isValidHexSha256(state.activeSha256)) {
                if (sp.getBoolean(DEAD, false)) die(c);
                Trace.step("SignatureGuard", "invalid digest shape — skipped");
                return;
            }
            if (!constEquals(state.activeSha256, want)) {
                sp.edit().putBoolean(DEAD, true).apply();
                Trace.step("SignatureGuard", "signature mismatch: build was re-signed or repackaged — disabled");
                die(c);
                return;
            }
            // Genuine match verified right now: clear any stale flag to prevent false-positive lockouts.
            if (sp.getBoolean(DEAD, false)) {
                sp.edit().remove(DEAD).apply();
            }
        } catch (Throwable t) {
            Trace.step("SignatureGuard", "check skipped: " + t.getClass().getSimpleName());
        }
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
            return constEquals(state.activeSha256, want);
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
        try {
            Trace.step("SignatureGuard", "stopping: this copy is not the original signed build");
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
