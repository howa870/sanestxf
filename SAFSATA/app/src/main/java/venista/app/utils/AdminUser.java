/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import venista.app.sec.LocalCrypto;
import venista.app.utils.types.PreferenceKeys;
import venista.app.utils.types.Types;

public class AdminUser {

    private static final String PREFS_NAME = "ifl_prefs";
    private static final String KEY_ALIAS = "ifl_admin_cred_aes_key";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String ENC_PREFIX_V1 = "enc:v1:";
    private static final String PREF_DISK_STALE = "ifl_admin_disk_stale";
    private static final int GCM_TAG_BITS = 128;

    private static SharedPreferences prefs(Activity activity) {
        return activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static String encrypt(String plaintext) throws Exception {
        return LocalCrypto.encrypt(KEY_ALIAS, plaintext);
    }

    /**
     * Decrypts {@code enc:v3:}, {@code enc:v2:} via {@link LocalCrypto}, and read-only legacy
     * {@code enc:v1:} format using an existing Keystore key only (never generates a new key).
     */
    private static String decrypt(String stored) throws Exception {
        if (stored == null) {
            throw new IllegalArgumentException("Null ciphertext");
        }
        if (LocalCrypto.isEncrypted(stored)) {
            return LocalCrypto.decrypt(KEY_ALIAS, stored);
        }
        if (stored.startsWith(ENC_PREFIX_V1)) {
            return decryptLegacyV1(stored);
        }
        return stored;
    }

    private static String decryptLegacyV1(String stored) throws Exception {
        String payload = stored.substring(ENC_PREFIX_V1.length());
        int sep = payload.indexOf(':');
        if (sep <= 0 || sep >= payload.length() - 1) {
            throw new IllegalArgumentException("Malformed legacy enc:v1 value");
        }
        byte[] iv = Base64.decode(payload.substring(0, sep), Base64.NO_WRAP);
        byte[] ct = Base64.decode(payload.substring(sep + 1), Base64.NO_WRAP);
        byte[] plain = null;
        try {
            SecretKey key = LocalCrypto.getExistingKey(KEY_ALIAS);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            plain = cipher.doFinal(ct);
            return new String(plain, StandardCharsets.UTF_8);
        } finally {
            LocalCrypto.wipe(iv);
            LocalCrypto.wipe(ct);
            LocalCrypto.wipe(plain);
        }
    }

    private static boolean isAnyEncryptedPrefix(String raw) {
        return raw != null && (LocalCrypto.isEncrypted(raw) || raw.startsWith(ENC_PREFIX_V1));
    }

    private static String readAndMigrate(SharedPreferences sp, String key) {
        String raw = sp.getString(key, "def");
        if (raw == null || raw.equals("def")) {
            return "def";
        }
        if (isAnyEncryptedPrefix(raw)) {
            final String plain;
            try {
                plain = decrypt(raw);
            } catch (Exception e) {
                // Keep encrypted bytes untouched on disk so data is never destroyed on transient/key failure.
                return "def";
            }
            if (!LocalCrypto.isEncryptedV3(raw)) {
                tryUpgradeToV3(sp, key, raw, plain);
            }
            return plain;
        }
        // Safe migration of legacy Base64 value: verify round-trip before keeping overwrite.
        try {
            String encrypted = encrypt(raw);
            if (raw.equals(decrypt(encrypted))) {
                boolean committed = sp.edit().putString(key, encrypted).commit();
                if (committed) {
                    String checkRaw = sp.getString(key, null);
                    if (checkRaw != null && LocalCrypto.isEncryptedV3(checkRaw) && raw.equals(decrypt(checkRaw))) {
                        return raw;
                    }
                    // Roll back to legacy value immediately if persisted verification did not match.
                    sp.edit().putString(key, raw).commit();
                }
            }
        } catch (Exception ignored) {
            // Keep legacy value intact when Keystore is unavailable so credentials are never lost.
        }
        return raw;
    }

    private static void tryUpgradeToV3(SharedPreferences sp, String key, String oldRaw, String plain) {
        try {
            if (LocalCrypto.inspectKeyStatus(KEY_ALIAS) != LocalCrypto.KeyStatus.VALID) {
                return;
            }
            String upgraded = encrypt(plain);
            if (!plain.equals(decrypt(upgraded))) {
                return;
            }
            boolean committed = sp.edit().putString(key, upgraded).commit();
            if (!committed) {
                return;
            }
            String verify = sp.getString(key, null);
            if (verify == null || !LocalCrypto.isEncryptedV3(verify) || !plain.equals(decrypt(verify))) {
                sp.edit().putString(key, oldRaw).commit();
            }
        } catch (Exception ignored) {
            // Best-effort upgrade; original encrypted value stays preserved.
        }
    }

    // In-memory-only session fallback used when Android Keystore fails; never written to disk unencrypted.
    private static volatile String memUser;
    private static volatile String memPass;
    private static volatile boolean persistedEncrypted;

    public static boolean isHttpsUrl(String rawUrl) {
        if (rawUrl == null) return false;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) return false;
        try {
            URL url = new URL(trimmed);
            return "https".equalsIgnoreCase(url.getProtocol())
                    && url.getHost() != null
                    && !url.getHost().isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    public static void login(Activity activity, String username, String password) {
        loginSecure(activity, username, password);
    }

    /**
     * Encrypts and persists credentials via {@link LocalCrypto} (Android Keystore AES-256-GCM
     * {@code enc:v3:} with alias-bound AAD).
     * If Keystore encryption or disk commit fails, credentials are kept ONLY in volatile memory
     * for the current process session, old encrypted bytes on disk are preserved untouched, and
     * a non-secret stale-disk flag prevents older disk credentials from resurrecting on restart.
     *
     * @return true if encrypted and persisted to disk; false if kept in memory only.
     */
    public static boolean loginSecure(Activity activity, String username, String password) {
        SharedPreferences sp = prefs(activity);
        String encUser = GeneralFn.encodeString(username);
        String encPass = GeneralFn.encodeString(password);
        try {
            String cipherUser = encrypt(encUser);
            String cipherPass = encrypt(encPass);
            // Round-trip verify before overwriting persisted values.
            if (!encUser.equals(decrypt(cipherUser)) || !encPass.equals(decrypt(cipherPass))) {
                throw new IllegalStateException("Keystore round-trip verification failed");
            }
            boolean committed = sp.edit()
                    .putString(PreferenceKeys.ifl_admin_username, cipherUser)
                    .putString(PreferenceKeys.ifl_admin_password, cipherPass)
                    .putBoolean(PREF_DISK_STALE, false)
                    .commit();
            if (!committed) {
                throw new IllegalStateException("SharedPreferences commit failed");
            }
            memUser = null;
            memPass = null;
            persistedEncrypted = true;
            return true;
        } catch (Exception ignored) {
            // Keep new credentials in volatile RAM only, preserve old encrypted disk blobs,
            // and mark disk session stale so older credentials cannot silently become active on restart.
            memUser = encUser;
            memPass = encPass;
            persistedEncrypted = false;
            try {
                sp.edit().putBoolean(PREF_DISK_STALE, true).commit();
            } catch (Exception ignoredFlag) { }
            return false;
        }
    }

    public static boolean isSessionPersistedEncrypted() {
        return persistedEncrypted;
    }

    public static void logout(Activity activity) {
        memUser = null;
        memPass = null;
        persistedEncrypted = false;
        SharedPreferences sp = prefs(activity);
        boolean committed = sp.edit()
                .putString(PreferenceKeys.ifl_admin_username, "def")
                .putString(PreferenceKeys.ifl_admin_password, "def")
                .putBoolean(PREF_DISK_STALE, false)
                .commit();
        if (!committed) {
            sp.edit()
                    .putString(PreferenceKeys.ifl_admin_username, "def")
                    .putString(PreferenceKeys.ifl_admin_password, "def")
                    .putBoolean(PREF_DISK_STALE, true)
                    .commit();
        }
    }

    public static boolean isUserLogged(Activity activity) {
        if (memUser != null && !memUser.equals("def") && memPass != null && !memPass.equals("def")) {
            return true;
        }
        SharedPreferences sp = prefs(activity);
        if (sp.getBoolean(PREF_DISK_STALE, false)) {
            return false;
        }
        String rawUser = readAndMigrate(sp, PreferenceKeys.ifl_admin_username);
        String rawPass = readAndMigrate(sp, PreferenceKeys.ifl_admin_password);
        return rawUser != null && !rawUser.equals("def")
                && rawPass != null && !rawPass.equals("def");
    }

    public static Types.AdminUserData getCurrentUserData(Activity activity) {
        if (memUser != null && !memUser.equals("def") && memPass != null && !memPass.equals("def")) {
            return new Types.AdminUserData(memUser, memPass);
        }
        SharedPreferences sp = prefs(activity);
        if (sp.getBoolean(PREF_DISK_STALE, false)) {
            return null;
        }
        String rawUser = readAndMigrate(sp, PreferenceKeys.ifl_admin_username);
        String rawPass = readAndMigrate(sp, PreferenceKeys.ifl_admin_password);
        if (rawUser != null && !rawUser.equals("def") && rawPass != null && !rawPass.equals("def")) {
            return new Types.AdminUserData(rawUser, rawPass);
        } else {
            return null;
        }
    }
}
