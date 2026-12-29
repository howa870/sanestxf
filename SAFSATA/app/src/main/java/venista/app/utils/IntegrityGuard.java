package venista.app.utils;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import venista.app.trace.Trace;

/**
 * Runtime anti-tamper & APK structure guard paired with {@link SignatureGuard}.
 *
 * Verifies:
 *  1. The running package ID belongs to the authorized INSTAVION / Instagram / dev payload allowlist
 *     (blocks repackaged forks renamed to another package ID).
 *  2. Cross-checks {@link SignatureGuard#verifyState(Context)} so bypassing only one guard is caught
 *     without bricking legitimate installs on transient PackageManager errors.
 *  3. Core protection classes are still loadable (catches partial DEX stripping).
 *  4. Off-main-thread single-pass APK archive scan (`AndroidManifest.xml`, `resources.arsc`,
 *     root `classes*.dex`, zero bundled keystore/signing artifacts) using a single {@link ZipFile}.
 *  5. Optional build-time reference SHA-256 digests from {@code assets/instavion_integrity.json}
 *     when present (rejects self-references and {@code META-INF/*} entries).
 *  6. Informational-only runtime signals ({@code TracerPid}, debugger flags, hooking library names
 *     in {@code /proc/self/maps}) — strictly telemetry/logging only; NEVER kills the app or logs
 *     users out.
 *
 * Note: Java/Smali checks raise the bar against casual repackaging and tampering; they cannot
 * provide absolute protection against a determined attacker with full root/reverse-engineering access.
 */
public final class IntegrityGuard {
    public enum IntegrityState {
        HEALTHY,
        UNKNOWN,
        TAMPERED
    }

    private static final int MASK = 0x53;
    private static final long RECHECK_INTERVAL_MS = 60_000L;
    private static final long UNKNOWN_RETRY_INTERVAL_MS = 15_000L;
    private static final String REF_ASSET = "instavion_integrity.json";
    private static final String REF_ASSET_ENTRY = "assets/" + REF_ASSET;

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

    private static final ExecutorService SCAN_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "InstavionIntegrity");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final AtomicBoolean scanInFlight = new AtomicBoolean(false);

    private enum DigestResult {
        OK,
        RETRYABLE_ERROR,
        TAMPERED
    }

    private static final int MAX_CONSECUTIVE_UNKNOWN = 4;
    private static final int MAX_SCAN_ERRORS = 3;

    private static volatile IntegrityState state = IntegrityState.UNKNOWN;
    private static volatile boolean apkScanCompleted;
    private static volatile boolean apkTampered;
    private static volatile boolean digestManifestPresent;
    private static volatile boolean digestVerificationActive;
    private static volatile boolean tamperDetected;
    private static volatile long lastCheckElapsedMs;
    private static volatile int consecutiveUnknown;
    private static volatile int scanErrors;
    private static volatile String lastTamperReason = "unknown";

    private IntegrityGuard() {}

    public static void check(Context c) {
        if (c == null) return;
        IntegrityState res = evaluateFast(c, true);
        if (res == IntegrityState.TAMPERED) {
            stop(c, "startup");
        }
    }

    private static IntegrityState evaluateFast(Context c, boolean scheduleScan) {
        long now = SystemClock.elapsedRealtime();
        try {
            String pkg = c.getPackageName();
            if (!isAllowedPackage(pkg)) {
                state = IntegrityState.TAMPERED;
                lastTamperReason = "unauthorized package identity: " + pkg;
                lastCheckElapsedMs = now;
                Trace.step("IntegrityGuard", lastTamperReason);
                return IntegrityState.TAMPERED;
            }

            if (!verifyCoreClasses()) {
                state = IntegrityState.TAMPERED;
                lastCheckElapsedMs = now;
                Trace.step("IntegrityGuard", lastTamperReason);
                return IntegrityState.TAMPERED;
            }

            if (apkTampered) {
                state = IntegrityState.TAMPERED;
                lastCheckElapsedMs = now;
                return IntegrityState.TAMPERED;
            }

            // Cross-check SignatureGuard using tri-state semantics so transient OS errors
            // stay UNKNOWN instead of falsely flagging the build as TAMPERED.
            SignatureGuard.VerifyResult sigState = SignatureGuard.verifyState(c);
            if (sigState == SignatureGuard.VerifyResult.TAMPERED) {
                state = IntegrityState.TAMPERED;
                lastTamperReason = "cross-check: SignatureGuard reported TAMPERED (" + SignatureGuard.getLastTamperReason() + ")";
                lastCheckElapsedMs = now;
                Trace.step("IntegrityGuard", lastTamperReason);
                return IntegrityState.TAMPERED;
            }

            boolean isClone = constEquals(pkg, decode(PKG_CLONE));
            if (isClone) {
                verifyCloneIdentityResource(c);
            }

            // Informational runtime telemetry only — never kills the app or logs users out.
            tamperDetected = checkRuntimeTamper();

            boolean requireManifest = isClone || constEquals(pkg, decode(PKG_IG));
            if (scheduleScan && !apkScanCompleted) {
                ApplicationInfo ai = c.getApplicationInfo();
                if (ai != null && ai.sourceDir != null) {
                    scheduleApkScan(c.getApplicationContext(), new File(ai.sourceDir), requireManifest);
                }
            }

            if (apkTampered) {
                state = IntegrityState.TAMPERED;
                lastCheckElapsedMs = now;
                return IntegrityState.TAMPERED;
            }
            // Only declare HEALTHY after SignatureGuard is AUTHENTIC AND the APK archive scan
            // (structure + required manifest digests) has actually completed cleanly.
            boolean digestReady = !requireManifest || digestVerificationActive;
            if (sigState == SignatureGuard.VerifyResult.AUTHENTIC && apkScanCompleted && digestReady) {
                state = IntegrityState.HEALTHY;
                consecutiveUnknown = 0;
            } else {
                state = IntegrityState.UNKNOWN;
                consecutiveUnknown++;
            }
            lastCheckElapsedMs = now;
            return state;
        } catch (Throwable t) {
            // Never disrupt legitimate startup or lose user data over transient platform/storage errors.
            state = IntegrityState.UNKNOWN;
            lastCheckElapsedMs = now;
            consecutiveUnknown++;
            Trace.step("IntegrityGuard", "check skipped: " + t.getClass().getSimpleName());
            return IntegrityState.UNKNOWN;
        }
    }

    /**
     * Multi-point cooldown-cached integrity gate called from INSTAVION entry screens.
     * Allows brief {@link IntegrityState#UNKNOWN} while the initial background APK scan is in flight
     * or on isolated OS glitches; fails closed if persistent unreadable/unverified state exceeds
     * {@link #MAX_CONSECUTIVE_UNKNOWN}. Calls {@link #stop()} immediately on {@link IntegrityState#TAMPERED}.
     */
    public static boolean verifyOrDie(Context c, String site) {
        if (c == null) return false;
        long now = SystemClock.elapsedRealtime();
        long elapsed = now - lastCheckElapsedMs;
        if (lastCheckElapsedMs > 0L && elapsed >= 0L) {
            if (state == IntegrityState.HEALTHY && elapsed < RECHECK_INTERVAL_MS) {
                return true;
            }
            if (state == IntegrityState.UNKNOWN && scanInFlight.get() && elapsed < UNKNOWN_RETRY_INTERVAL_MS) {
                return true;
            }
        }
        IntegrityState res = evaluateFast(c, true);
        if (res == IntegrityState.TAMPERED) {
            Trace.step("IntegrityGuard", "secondary verification TAMPERED at " + site + ": " + lastTamperReason);
            stop(c, site);
            return false;
        }
        if (res == IntegrityState.UNKNOWN) {
            Trace.step("IntegrityGuard", "secondary verification UNKNOWN at " + site
                    + " (scanInFlight=" + scanInFlight.get() + ", count=" + consecutiveUnknown + ")");
            if (!scanInFlight.get() && consecutiveUnknown >= MAX_CONSECUTIVE_UNKNOWN) {
                return false;
            }
        }
        return true;
    }

    public static IntegrityState getState() {
        return state;
    }

    public static boolean isHealthy() {
        return state == IntegrityState.HEALTHY;
    }

    public static boolean isDigestVerificationActive() {
        return digestManifestPresent && digestVerificationActive;
    }

    /**
     * Informational runtime telemetry signal only ({@code TracerPid}, debugger attached, or known
     * hooking framework names in {@code /proc/self/maps}). NEVER terminates the app or affects state.
     */
    public static boolean isRuntimeTamperSignalPresent() {
        return tamperDetected;
    }

    private static boolean isAllowedPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return constEquals(pkg, decode(PKG_CLONE))
                || constEquals(pkg, decode(PKG_IG))
                || constEquals(pkg, decode(PKG_DEV));
    }

    private static boolean verifyCoreClasses() {
        String[] required = {
            "venista.app.utils.SignatureGuard",
            "venista.app.utils.AppInit",
            "venista.app.features.FollowGate",
            "venista.app.sec.LocalCrypto"
        };
        for (String cls : required) {
            try {
                Class.forName(cls);
            } catch (ClassNotFoundException e) {
                lastTamperReason = "core protection class missing: " + cls;
                return false;
            }
        }
        return true;
    }

    private static void verifyCloneIdentityResource(Context c) {
        try {
            int resId = c.getResources().getIdentifier("ifl_clone_name", "string", c.getPackageName());
            if (resId == 0) {
                Trace.step("IntegrityGuard", "warn: ifl_clone_name resource missing");
            }
        } catch (Throwable ignored) { }
    }

    private static boolean checkRuntimeTamper() {
        boolean signal = false;
        try {
            if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
                Trace.step("IntegrityGuard", "info: debugger attached");
                signal = true;
            }
        } catch (Throwable ignored) { }

        if (hasTracerPid()) {
            Trace.step("IntegrityGuard", "info: TracerPid active");
            signal = true;
        }

        if (hasHookFrameworkInMaps()) {
            Trace.step("IntegrityGuard", "info: instrumentation library signal detected");
            signal = true;
        }
        return signal;
    }

    private static boolean hasTracerPid() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/status"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("TracerPid:")) {
                    String val = line.substring("TracerPid:".length()).trim();
                    int pid = Integer.parseInt(val);
                    return pid > 0;
                }
            }
        } catch (Throwable ignored) {
            // SELinux / restricted procfs is normal on modern Android; ignore safely.
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) { }
            }
        }
        return false;
    }

    private static boolean hasHookFrameworkInMaps() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/maps"));
            String line;
            while ((line = br.readLine()) != null) {
                String lower = line.toLowerCase(Locale.ROOT);
                if (lower.contains("frida-agent")
                        || lower.contains("frida-gadget")
                        || lower.contains("xposedbridge")
                        || lower.contains("libxposed")
                        || lower.contains("substrate")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            // Normal on restricted devices; never treat read error as tampering.
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) { }
            }
        }
        return false;
    }

    private static void scheduleApkScan(final Context appCtx, final File apkFile, final boolean requireManifest) {
        if (apkFile == null || !apkFile.isFile()) return;
        if (!scanInFlight.compareAndSet(false, true)) {
            return;
        }
        try {
            SCAN_EXEC.execute(() -> {
                try {
                    scanApkOnce(appCtx, apkFile, requireManifest);
                } finally {
                    scanInFlight.set(false);
                }
            });
        } catch (Throwable t) {
            scanInFlight.set(false);
            Trace.step("IntegrityGuard", "scan dispatch skipped: " + t.getClass().getSimpleName());
        }
    }

    /** Opens the APK archive exactly once off the main thread for structure + digest checks. */
    private static void scanApkOnce(Context appCtx, File apkFile, boolean requireManifest) {
        ZipFile zf = null;
        try {
            zf = new ZipFile(apkFile);
            boolean structureOk = checkApkStructure(zf, requireManifest);
            if (!structureOk) {
                apkTampered = true;
                state = IntegrityState.TAMPERED;
                apkScanCompleted = true;
                return;
            }
            DigestResult digestRes = verifyApkDigest(zf, requireManifest);
            if (digestRes == DigestResult.TAMPERED) {
                apkTampered = true;
                state = IntegrityState.TAMPERED;
                apkScanCompleted = true;
                return;
            }
            if (digestRes == DigestResult.RETRYABLE_ERROR) {
                scanErrors++;
                if (requireManifest && scanErrors >= MAX_SCAN_ERRORS) {
                    lastTamperReason = "digest check exceeded max retryable errors (" + scanErrors + ")";
                    apkTampered = true;
                    state = IntegrityState.TAMPERED;
                    apkScanCompleted = true;
                } else {
                    state = IntegrityState.UNKNOWN;
                }
                return;
            }
            scanErrors = 0;
            apkScanCompleted = true;
            if (appCtx != null && SignatureGuard.verifyState(appCtx) == SignatureGuard.VerifyResult.AUTHENTIC) {
                state = IntegrityState.HEALTHY;
                consecutiveUnknown = 0;
            }
        } catch (Throwable t) {
            scanErrors++;
            String errMsg = "apk scan error (" + scanErrors + "): " + t.getClass().getSimpleName() + ": " + t.getMessage();
            if (requireManifest && scanErrors >= MAX_SCAN_ERRORS) {
                lastTamperReason = errMsg;
                apkTampered = true;
                state = IntegrityState.TAMPERED;
                apkScanCompleted = true;
            } else {
                state = IntegrityState.UNKNOWN;
            }
            Trace.step("IntegrityGuard", errMsg);
        } finally {
            if (zf != null) {
                try { zf.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private static boolean checkApkStructure(ZipFile zf, boolean requireManifest) {
        ZipEntry manifest = zf.getEntry("AndroidManifest.xml");
        ZipEntry arsc = zf.getEntry("resources.arsc");

        int dexCount = 0;
        Enumeration<? extends ZipEntry> entries = zf.entries();
        while (entries.hasMoreElements()) {
            ZipEntry e = entries.nextElement();
            String name = e.getName();
            if (name == null) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            if (!name.contains("/") && lower.endsWith(".dex")) {
                dexCount++;
            }
            if (lower.endsWith(".keystore")
                    || lower.endsWith(".jks")
                    || lower.endsWith(".p12")
                    || lower.endsWith(".pfx")
                    || lower.endsWith(".pk8")
                    || lower.endsWith("signer.jar")
                    || lower.endsWith("uber-apk-signer.jar")) {
                lastTamperReason = "forbidden signing artifact inside APK: " + name;
                Trace.step("IntegrityGuard", lastTamperReason);
                return false;
            }
        }

        if (manifest == null || arsc == null || dexCount == 0) {
            lastTamperReason = "missing core APK entry (manifest=" + (manifest != null)
                    + ", arsc=" + (arsc != null) + ", dexCount=" + dexCount + ")";
            Trace.step("IntegrityGuard", lastTamperReason);
            return false;
        }
        if (requireManifest && arsc.getMethod() != ZipEntry.STORED) {
            lastTamperReason = "resources.arsc is not STORED (method=" + arsc.getMethod() + ")";
            Trace.step("IntegrityGuard", lastTamperReason);
            return false;
        }
        return true;
    }

    private static String normalizeEntryPath(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.startsWith("./")) s = s.substring(2);
        while (s.startsWith("/")) s = s.substring(1);
        return s;
    }

    /**
     * Verifies build-time reference SHA-256 digests from {@code assets/instavion_integrity.json}
     * (keys: entry names relative to APK root, values: lowercase 64-char SHA-256 hex).
     * Rejects self-reference ({@code assets/instavion_integrity.json}) and {@code META-INF/*}.
     * On patched Instagram / clone builds ({@code requireManifest=true}), stripping or corrupting
     * the integrity manifest is treated as tampering; standalone dev debug builds may omit it.
     */
    private static DigestResult verifyApkDigest(ZipFile zf, boolean requireManifest) {
        try {
            ZipEntry refEntry = zf.getEntry(REF_ASSET_ENTRY);
            if (refEntry == null) {
                digestManifestPresent = false;
                digestVerificationActive = false;
                if (requireManifest) {
                    lastTamperReason = "required integrity manifest missing: " + REF_ASSET_ENTRY;
                    Trace.step("IntegrityGuard", lastTamperReason);
                    return DigestResult.TAMPERED;
                }
                return DigestResult.OK;
            }
            digestManifestPresent = true;
            byte[] refBytes = readEntryLimited(zf, refEntry, 512 * 1024);
            if (refBytes == null) {
                digestVerificationActive = false;
                if (requireManifest) {
                    lastTamperReason = "integrity manifest unreadable or oversized (size=" + refEntry.getSize() + ")";
                    Trace.step("IntegrityGuard", lastTamperReason);
                    return DigestResult.TAMPERED;
                }
                return DigestResult.RETRYABLE_ERROR;
            }
            JSONObject obj = new JSONObject(new String(refBytes, StandardCharsets.UTF_8));
            if (obj.optInt("version", 0) != 1) {
                digestVerificationActive = false;
                if (requireManifest) {
                    lastTamperReason = "unexpected integrity manifest version: " + obj.optInt("version", 0);
                    Trace.step("IntegrityGuard", lastTamperReason);
                    return DigestResult.TAMPERED;
                }
                return DigestResult.RETRYABLE_ERROR;
            }
            JSONObject entries = obj.optJSONObject("sha256");
            if (entries == null || entries.length() == 0) {
                digestVerificationActive = false;
                if (requireManifest) {
                    lastTamperReason = "integrity manifest has no sha256 entries";
                    Trace.step("IntegrityGuard", lastTamperReason);
                    return DigestResult.TAMPERED;
                }
                return DigestResult.OK;
            }

            Iterator<String> keys = entries.keys();
            int checked = 0;
            int mismatches = 0;
            int readErrors = 0;
            String firstIssue = null;
            while (keys.hasNext()) {
                String rawName = keys.next();
                String entryName = normalizeEntryPath(rawName);
                String lower = entryName.toLowerCase(Locale.ROOT);
                if (entryName.isEmpty()
                        || lower.equals(REF_ASSET_ENTRY.toLowerCase(Locale.ROOT))
                        || lower.startsWith("meta-inf/")
                        || entryName.contains("..")) {
                    String msg = "disallowed reference entry in manifest: " + entryName;
                    if (firstIssue == null) firstIssue = msg;
                    Trace.step("IntegrityGuard", msg);
                    mismatches++;
                    continue;
                }
                String expectedHex = entries.optString(rawName, "").toLowerCase(Locale.ROOT).trim();
                if (!isValidHexSha256(expectedHex)) {
                    String msg = "invalid sha256 hex for " + entryName;
                    if (firstIssue == null) firstIssue = msg;
                    mismatches++;
                    continue;
                }
                ZipEntry target = zf.getEntry(entryName);
                if (target == null) {
                    String msg = "reference entry missing: " + entryName;
                    if (firstIssue == null) firstIssue = msg;
                    Trace.step("IntegrityGuard", msg);
                    mismatches++;
                    continue;
                }
                String actualHex = sha256Entry(zf, target);
                if (actualHex == null) {
                    Trace.step("IntegrityGuard", "reference entry read error: " + entryName);
                    readErrors++;
                    continue;
                }
                checked++;
                if (!constEquals(actualHex, expectedHex)) {
                    String msg = "digest mismatch for " + entryName;
                    if (firstIssue == null) firstIssue = msg;
                    Trace.step("IntegrityGuard", msg);
                    mismatches++;
                }
            }
            if (mismatches > 0) {
                digestVerificationActive = false;
                lastTamperReason = "reference digest check found " + mismatches + " mismatch(es); first=" + firstIssue;
                Trace.step("IntegrityGuard", lastTamperReason);
                return DigestResult.TAMPERED;
            }
            if (readErrors > 0) {
                digestVerificationActive = false;
                return DigestResult.RETRYABLE_ERROR;
            }
            digestVerificationActive = checked > 0;
            if (requireManifest && checked == 0) {
                lastTamperReason = "integrity manifest produced zero verified entries";
                Trace.step("IntegrityGuard", lastTamperReason);
                return DigestResult.TAMPERED;
            }
            return DigestResult.OK;
        } catch (Throwable t) {
            digestVerificationActive = false;
            lastTamperReason = "digest check failed: " + t.getClass().getSimpleName() + ": " + t.getMessage();
            Trace.step("IntegrityGuard", lastTamperReason);
            return requireManifest ? DigestResult.TAMPERED : DigestResult.RETRYABLE_ERROR;
        }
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

    private static byte[] readEntryLimited(ZipFile zf, ZipEntry entry, int maxBytes) {
        if (entry.getSize() > maxBytes) return null;
        InputStream in = null;
        try {
            in = zf.getInputStream(entry);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) return null;
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private static String sha256Entry(ZipFile zf, ZipEntry entry) {
        InputStream in = null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            in = zf.getInputStream(entry);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16))
                  .append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (Throwable ignored) { }
            }
        }
    }

    private static void stop(Context c, String site) {
        String msg = "IntegrityGuard STOP at " + site + ": " + lastTamperReason;
        try {
            android.util.Log.e("INSTAVION", msg);
        } catch (Throwable ignored) { }
        try {
            Trace.step("IntegrityGuard", msg);
        } catch (Throwable ignored) { }
        try {
            if (c != null) {
                CrashExporter.exportText(c, "instavion_guard_integrity_",
                        msg + "\nPackage: " + c.getPackageName()
                        + "\nSDK: " + android.os.Build.VERSION.SDK_INT + "\n");
            }
        } catch (Throwable ignored) { }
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
