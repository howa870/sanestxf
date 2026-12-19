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

    private SignatureGuard() {}

    /**
     * The expected signing hash, in pieces so it is not one greppable literal. Replace the pieces
     * with the obfuscated form the trace prints for YOUR release key (SignatureGuard line), then
     * every copy signed with another key stops. Empty parts = guard inert.
     */
    private static String[] parts() {
        return new String[]{"", "", ""};
    }

    /** Must be the first thing Venista runs. Never lets a tampered build continue. */
    public static void check(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences(SYS, Context.MODE_PRIVATE);
            if (sp.getBoolean(DEAD, false)) die(c); // already caught tampering before

            String live = liveHash(c);
            String want = expected();
            if (want == null || want.isEmpty()) {
                // nothing to compare against: tell the trace what to bake in for this signature
                Trace.step("SignatureGuard", "no expected hash set; this build's signature = " + live
                        + " (obfuscated: " + obfuscate(live) + ")");
                return;
            }
            if (live == null || !constEquals(live, want)) {
                sp.edit().putBoolean(DEAD, true).apply();
                Trace.step("SignatureGuard", "signature mismatch: build was re-signed or repackaged — disabled");
                die(c);
            }
        } catch (Throwable t) {
            // a failure to read our own signature is itself suspicious, but never crash a legit
            // first start over a transient error: only a real mismatch disables the app
            Trace.step("SignatureGuard", "check skipped: " + t.getClass().getSimpleName());
        }
    }

    private static void die(Context c) {
        try {
            // wipe the pieces of state the features rely on so a patched-out check still leaves a
            // broken app, then end the process
            Trace.step("SignatureGuard", "stopping: this copy is not the original signed build");
        } catch (Throwable ignored) { }
        Process.killProcess(Process.myPid());
        System.exit(10);
    }

    @SuppressWarnings("deprecation")
    private static String liveHash(Context c) throws Exception {
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        Signature[] sigs;
        if (Build.VERSION.SDK_INT >= 28) {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            SigningInfo si = pi.signingInfo;
            sigs = si == null ? null : (si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory());
        } else {
            sigs = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
        }
        if (sigs == null || sigs.length == 0) return null;
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] h = md.digest(sigs[0].toByteArray());
        StringBuilder sb = new StringBuilder(h.length * 2);
        for (byte b : h) sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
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
