package venista.app.sec;

import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Obfuscated table of non-secret public URLs and short UI constants (Telegram/Instagram links, etc.).
 *
 * SECURITY CLASSIFICATION: OBFUSCATION ONLY — NOT cryptographic secrecy.
 * Because the key derivation table is embedded inside the compiled DEX, a reverse engineer can
 * extract the values directly. Never store private keys, passwords, or real secrets here; use
 * {@link LocalCrypto} (Android Keystore AES-256-GCM) for sensitive local data.
 */
public final class Vt {
    private static final int[] M = {0x5A, 0x3C, 0x71, 0x2E, 0x6B};
    private static final int[] K = {20,126,91,93,91,57,110,6,23,35,104,111,2,26,41,53,26,90,118,89,23,74,1,106,31,20,78,50,25,33,45,91,16,91,57,9,108,85,107,43,24,75,49,27,51,112,81,66,5,41,20,68,91,100,13,32,102,36,19,10,5,86,40,66,26,34,69,55,27,31,98,123,41,76,51,61,72,43,13,0,47,104,23,119,94,34,119,82,112,86,121,12,0,110,6,51,69,59,111,24};
    private static final String[] D = {
        "laswTKKhw9h6Mt0+vPk3d1y40F2nMcx05OKlcFzygA6CYUVDMSHw6zP2nokAAhbjwA==",
        "poyFI9g0JYYcFV01eQ5oT2XTfzgSEQxqScXhqtQEoTbSYGU0D5GbJgSmM0ElwDfDAuEsVN358sfTvsl4RtWPIfiRt0/Q7CG1QYzd9cSFmHc0",
        "9QmC1K6g2N1QPmSYAHjNUUCqcysR7TmI+hpS5rYx7k5NlzUk0PNebQ1qvjiy3GkyAV72JKD2i+52qs+320F8POnpZaLh/lAuFD5+agYgK1cfcQzO2K32gsMmt/GJRTEhw0BG/bI1v+k=",
        "LNJKswpnsSEn7gsiUGd9qOZVcDekjnlMan7GHEsS3Pdb5HyKp6kTLx+ntmCY9sztehEMmav1cNmZeUghJtnN",
        "K4eabsrp2Z3csIp6GfFFQOUbRwbPDOrZEOTKeJXlThb8UMZQArQXjZ33zds=",
        "YLUv+m/EWE+K5mqazQvgJWGp9wVFXw0hdU6sDy8cUyZCTS4WT8bvZ++kDSUYWrmFLpSRh9pXciQjq2jk7ALqnvHXTK3Us9Osb+2yGbsrVROYxkMICeIhBY0jQxUr45E9dD5u9L3JYEI=",
        "9UX2xphesOlxPbmWkbKxyBAhJMnfNQqCL19RfC0bERKRts/l8m/aeI4=",
        "NdovdwGoxgG5x4sJPvF3AVGiLc9t7aMKo7OneQSLFsDlQVM8gXv8HgHCrjGwcPO0YjherlUY",
        "vWPBwvIn1Gt1k/k3uSHnbRoHn0ZvgtlOuUlAhafcBjyELmP9fkLmRiQ3fJGF/NmIK+Td324PM/GmiVda6TGuzxgN1wYg5/SDSX8+IKZzjRG/9JZ8xyBbfnptDB5n32cnIjHYKhfKRQ==",
        "DCdko3so7FK5D4qS4TvGitRyD2tdwoCaGev+JEGxsrJkADpObiU2tTpwatMFjimMYeuTb/s7hY8DHJO5xKe8x2sNaYJ7URAuC9NogfSM6HgewnOWQXZzhtc+FrDArrMlv5f7Xy1aQw==",
        "PmACs/46tkeBfDvmte4niElLpPWAPrPieDeslXqA2UolHnMLrrkZCrXMh++8K9JbRP6sxgg2yYBYzA=="
        // g(3) ig direct, g(4) ig.me, g(5) fonts manifest, g(6) t.me/, g(7) www.instagram.com/, g(8) translate, g(9) remote config, g(10) translate fallback (lingva)
    };

    private static final String[] cache = new String[D.length];

    /** Returns constant {@code i}, decrypting it once and caching the result. */
    public static String g(int i) {
        if (i < 0 || i >= D.length) return "";
        if (cache[i] != null) return cache[i];
        try {
            byte[] raw = Base64.decode(D[i], Base64.DEFAULT);
            byte[] nonce = new byte[12];
            System.arraycopy(raw, 0, nonce, 0, 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(sk(), "AES"), new GCMParameterSpec(128, nonce));
            byte[] out = c.doFinal(raw, 12, raw.length - 12);
            String s = new String(out, StandardCharsets.UTF_8);
            cache[i] = s;
            return s;
        } catch (Throwable t) {
            return "";
        }
    }

    private static byte[] sk() throws Exception {
        char[] seed = new char[K.length];
        for (int j = 0; j < K.length; j++) seed[j] = (char) (K[j] ^ M[j % M.length]);
        byte[] seedBytes = new String(seed).getBytes(StandardCharsets.UTF_8);
        try {
            return MessageDigest.getInstance("SHA-256").digest(seedBytes);
        } finally {
            LocalCrypto.wipe(seed);
            LocalCrypto.wipe(seedBytes);
        }
    }

    private Vt() {}
}
