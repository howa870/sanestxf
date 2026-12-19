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
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import venista.app.utils.types.PreferenceKeys;
import venista.app.utils.types.Types;

public class AdminUser {

    private static final String PREFS_NAME = "ifl_prefs";
    private static final String KEY_ALIAS = "ifl_admin_cred_aes_key";
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String ENC_PREFIX = "enc:v1:";
    private static final int GCM_TAG_BITS = 128;

    private static SharedPreferences prefs(Activity activity) {
        return activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static synchronized SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
        ks.load(null);
        KeyStore.Entry entry = ks.getEntry(KEY_ALIAS, null);
        if (entry instanceof KeyStore.SecretKeyEntry) {
            return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();
        kg.init(spec);
        return kg.generateKey();
    }

    private static String encrypt(String plaintext) throws Exception {
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        return ENC_PREFIX
                + Base64.encodeToString(iv, Base64.NO_WRAP)
                + ":"
                + Base64.encodeToString(ct, Base64.NO_WRAP);
    }

    private static String decrypt(String stored) throws Exception {
        if (stored == null || !stored.startsWith(ENC_PREFIX)) {
            return stored;
        }
        String payload = stored.substring(ENC_PREFIX.length());
        int sep = payload.indexOf(':');
        if (sep <= 0 || sep >= payload.length() - 1) {
            throw new IllegalArgumentException("Malformed encrypted value");
        }
        byte[] iv = Base64.decode(payload.substring(0, sep), Base64.NO_WRAP);
        byte[] ct = Base64.decode(payload.substring(sep + 1), Base64.NO_WRAP);
        SecretKey key = getOrCreateKey();
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] plain = cipher.doFinal(ct);
        return new String(plain, StandardCharsets.UTF_8);
    }

    private static String readAndMigrate(SharedPreferences sp, String key) {
        String raw = sp.getString(key, "def");
        if (raw == null || raw.equals("def")) {
            return "def";
        }
        if (raw.startsWith(ENC_PREFIX)) {
            try {
                return decrypt(raw);
            } catch (Exception e) {
                return "def";
            }
        }
        // Safe migration of legacy Base64 value: verify round-trip before keeping overwrite.
        try {
            String encrypted = encrypt(raw);
            boolean committed = sp.edit().putString(key, encrypted).commit();
            if (committed) {
                String checkRaw = sp.getString(key, null);
                if (checkRaw != null && checkRaw.startsWith(ENC_PREFIX) && raw.equals(decrypt(checkRaw))) {
                    return raw;
                }
                // Roll back to legacy value immediately if verification did not match.
                sp.edit().putString(key, raw).commit();
            }
        } catch (Exception ignored) {
            // Keep legacy value intact when Keystore is unavailable so credentials are never lost.
        }
        return raw;
    }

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
        SharedPreferences sp = prefs(activity);
        String encUser = GeneralFn.encodeString(username);
        String encPass = GeneralFn.encodeString(password);
        try {
            String cipherUser = encrypt(encUser);
            String cipherPass = encrypt(encPass);
            sp.edit()
                    .putString(PreferenceKeys.ifl_admin_username, cipherUser)
                    .putString(PreferenceKeys.ifl_admin_password, cipherPass)
                    .commit();
        } catch (Exception ignored) {
            // Do not crash login on broken Keystore; keep session usable.
            sp.edit()
                    .putString(PreferenceKeys.ifl_admin_username, encUser)
                    .putString(PreferenceKeys.ifl_admin_password, encPass)
                    .commit();
        }
    }

    public static void logout(Activity activity) {
        prefs(activity).edit()
                .putString(PreferenceKeys.ifl_admin_username, "def")
                .putString(PreferenceKeys.ifl_admin_password, "def")
                .commit();
    }

    public static boolean isUserLogged(Activity activity) {
        SharedPreferences sp = prefs(activity);
        String rawUser = readAndMigrate(sp, PreferenceKeys.ifl_admin_username);
        return rawUser != null && !rawUser.equals("def");
    }

    public static Types.AdminUserData getCurrentUserData(Activity activity) {
        SharedPreferences sp = prefs(activity);
        String rawUser = readAndMigrate(sp, PreferenceKeys.ifl_admin_username);
        String rawPass = readAndMigrate(sp, PreferenceKeys.ifl_admin_password);
        if (rawUser != null && !rawUser.equals("def") && rawPass != null && !rawPass.equals("def")) {
            return new Types.AdminUserData(rawUser, rawPass);
        } else {
            return null;
        }
    }
}
