package venista.app.utils;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Debug;
import android.os.Process;

import java.io.File;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import venista.app.trace.Trace;

/**
 * Lightweight runtime anti-tamper & APK structure guard paired with {@link SignatureGuard}.
 *
 * Verifies:
 *  1. The running package ID belongs to the authorized INSTAVION / Instagram / dev payload allowlist
 *     (blocks repackaged forks renamed to another package ID).
 *  2. Critical APK archive entries exist (`AndroidManifest.xml`, `resources.arsc`, `classes.dex`)
 *     and `resources.arsc` remains uncompressed (`STORED`) — central-directory only, zero inflation.
 *  3. No keystore / private signing material was accidentally bundled inside the APK.
 *  4. Core protection classes are still loadable (catches partial DEX stripping).
 *
 * Conservative by design: transient I/O errors, launcher label quirks, or passive debuggers only
 * log warnings and never brick a legitimate installation.
 */
public final class IntegrityGuard {
    private static final int MASK = 0x53;

    // XOR(MASK) encoded package allowlist so package checks are not trivial plaintext literals
    private static final int[] PKG_CLONE = {
        0x30, 0x3C, 0x3E, 0x7D, 0x20, 0x32, 0x35, 0x20, 0x32, 0x27, 0x32, 0x7D, 0x32, 0x23, 0x23
    }; // com.safsata.app
    private static final int[] PKG_IG = {
        0x30, 0x3C, 0x3E, 0x7D, 0x3A, 0x3D, 0x20, 0x27, 0x32, 0x34, 0x21, 0x32, 0x3E, 0x7D,
        0x32, 0x3D, 0x37, 0x21, 0x3C, 0x3A, 0x37
    }; // com.instagram.android
    private static final int[] PKG_DEV = {
        0x25, 0x36, 0x3D, 0x3A, 0x20, 0x27, 0x32, 0x7D, 0x32, 0x23, 0x23
    }; // venista.app

    private static volatile boolean healthy = true;

    private IntegrityGuard() {}

    public static void check(Context c) {
        if (c == null) return;
        try {
            String pkg = c.getPackageName();
            if (!isAllowedPackage(pkg)) {
                healthy = false;
                Trace.step("IntegrityGuard", "unauthorized package identity — disabled");
                stop();
                return;
            }

            if (!verifyCoreClasses()) {
                healthy = false;
                Trace.step("IntegrityGuard", "core protection class missing — disabled");
                stop();
                return;
            }

            boolean isClone = constEquals(pkg, decode(PKG_CLONE));
            if (isClone) {
                verifyCloneIdentityResource(c);
            }

            // Passive signal only: never kill legitimate users over OEM/profiling debugger flags.
            if (Debug.isDebuggerConnected()) {
                Trace.step("IntegrityGuard", "warn: debugger attached");
            }

            ApplicationInfo ai = c.getApplicationInfo();
            if (ai != null && ai.sourceDir != null) {
                checkApkStructure(new File(ai.sourceDir));
            }
        } catch (Throwable t) {
            // Never disrupt legitimate startup over transient platform or storage errors.
            Trace.step("IntegrityGuard", "check skipped: " + t.getClass().getSimpleName());
        }
    }

    public static boolean isHealthy() {
        return healthy;
    }

    private static boolean isAllowedPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return constEquals(pkg, decode(PKG_CLONE))
                || constEquals(pkg, decode(PKG_IG))
                || constEquals(pkg, decode(PKG_DEV));
    }

    private static boolean verifyCoreClasses() {
        try {
            Class.forName("venista.app.utils.SignatureGuard");
            Class.forName("venista.app.utils.AppInit");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static void verifyCloneIdentityResource(Context c) {
        try {
            int resId = c.getResources().getIdentifier("ifl_clone_name", "string", c.getPackageName());
            if (resId == 0) {
                Trace.step("IntegrityGuard", "warn: ifl_clone_name resource missing");
            }
        } catch (Throwable ignored) { }
    }

    private static void checkApkStructure(File apkFile) {
        if (!apkFile.isFile()) return;
        ZipFile zf = null;
        try {
            zf = new ZipFile(apkFile);
            ZipEntry manifest = zf.getEntry("AndroidManifest.xml");
            ZipEntry arsc = zf.getEntry("resources.arsc");
            ZipEntry dex = zf.getEntry("classes.dex");

            if (manifest == null || arsc == null || dex == null) {
                Trace.step("IntegrityGuard", "warn: missing core APK entry");
            } else if (arsc.getMethod() != ZipEntry.STORED) {
                Trace.step("IntegrityGuard", "warn: resources.arsc is not STORED");
            }

            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String name = e.getName();
                if (name == null) continue;
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.endsWith(".keystore")
                        || lower.endsWith(".jks")
                        || lower.endsWith(".p12")
                        || lower.endsWith(".pfx")
                        || lower.endsWith(".pk8")
                        || lower.endsWith("signer.jar")
                        || lower.endsWith("uber-apk-signer.jar")) {
                    healthy = false;
                    Trace.step("IntegrityGuard", "forbidden signing artifact inside APK — disabled");
                    stop();
                    return;
                }
            }
        } catch (Throwable t) {
            Trace.step("IntegrityGuard", "apk check skipped: " + t.getClass().getSimpleName());
        } finally {
            if (zf != null) {
                try { zf.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private static void stop() {
        Process.killProcess(Process.myPid());
        System.exit(11);
    }

    private static String decode(int[] enc) {
        char[] out = new char[enc.length];
        for (int i = 0; i < enc.length; i++) {
            out[i] = (char) ((enc[i] ^ MASK) & 0xFF);
        }
        return new String(out);
    }

    private static boolean constEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) {
            r |= a.charAt(i) ^ b.charAt(i);
        }
        return r == 0;
    }
}
