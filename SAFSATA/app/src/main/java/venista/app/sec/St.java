package venista.app.sec;

import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Lightweight string obfuscation helper for the app's UI text table.
 *
 * SECURITY CLASSIFICATION: OBFUSCATION ONLY — NOT cryptographic secrecy.
 * Because the derivation tables live inside the compiled DEX, anyone with reverse-engineering
 * access can reconstruct the key material. Never store real secrets, passwords, API tokens,
 * or private keys using this class. Use {@link LocalCrypto} (Android Keystore AES-256-GCM)
 * for sensitive local data.
 */
public final class St {
    private static final int[] M = {0x5A,0x3C,0x71,0x2E,0x6B};
    private static final int[] A = {16,79,8,3,64,5,98,27,23,28,98,72,58,89,83,24,119,87,24,52,57,116,5,121,39,98,91,15,127,18,13,101,82,65,45,4,115,60,99,83,9,93,11,8,29,27,69,34,106,95,121,23,25,92,10,49,78,5,22,31,32,75,90,106,90,10,101,39,95,62,22,75,48,86,58,23,12,31,126,12,42,31,84,3,19,53,102,87,119,6,43,70,27,109,38,44,8,51,3,12};
    private static final int[] B = {255,95,95,87,101,242,59,103,214,98,82,63,194,154,141,150,141,14,17,102,77,97,23,18,24,156,18,225,8,62,33,129,200,112,183,85,84,232,148,176,92,245,242,182,141,24,232,172,249,246,55,242,92,116,153,171,251,74,79,14,88,135,28,169};
    private static volatile byte[] k1;
    private static volatile byte[] k2;

    private St() {}

    private static synchronized void keys() throws Exception {
        if (k1 != null && k2 != null) return;
        char[] s = new char[A.length];
        for (int i=0;i<A.length;i++) s[i]=(char)(A[i]^M[i%M.length]);
        byte[] sBytes = new String(s).getBytes(StandardCharsets.UTF_8);
        try {
            k1 = MessageDigest.getInstance("SHA-256").digest(sBytes);
        } finally {
            LocalCrypto.wipe(s);
            LocalCrypto.wipe(sBytes);
        }
        byte[] b = new byte[B.length];
        for (int i=0;i<B.length;i++) b[i]=(byte)(B[i]^M[i%M.length]);
        k2 = b;
    }

    public static String d(String blob) {
        if (blob == null || blob.isEmpty()) return blob;
        try {
            keys();
            byte[] x = Base64.decode(blob, Base64.DEFAULT);
            byte[] ct = new byte[x.length];
            for (int i=0;i<x.length;i++) ct[i]=(byte)(x[i]^k2[i%k2.length]);   // undo XOR
            byte[] nonce = new byte[12];
            System.arraycopy(ct,0,nonce,0,12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(k1,"AES"), new GCMParameterSpec(128,nonce));
            byte[] out = c.doFinal(ct,12,ct.length-12);
            return new String(out, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }
}
