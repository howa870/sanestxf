package venista.app.trace;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.security.MessageDigest;

/**
 * Activity logging (the recorder and every trace step/export) stays locked until the right code is
 * entered. The code itself is never stored — only a salted SHA-256 of it, and even that hash is
 * kept obfuscated (XORed and reversed across three pieces), so nothing greppable in the build
 * reveals the code. Once unlocked, it stays unlocked for this install until the lock is cleared.
 */
public final class TraceLock {
    private static final String PREFS = "venista_sys", KEY = "tu";
    private static final String SALT = "venista\u0000trace";
    private static final int MASK = 0x3C;
    // obfuscated salted-hash of the code, in three pieces (see TraceLock build notes)
    private static final String A = "0e0505095a0d5e0b0a050f580a0a0b0a5a5d5805595a0a5e08090a0d0908";
    private static final String B = "0c055d585d0d5e0d5f5f5d0e0e0f5d5f0b0a5a580f0f5a585a085908595d";
    private static final String C = "04590d04";

    private static volatile Boolean cached;

    private TraceLock() {}

    public static boolean isUnlocked(Context c) {
        Boolean u = cached;
        if (u != null) return u;
        try {
            u = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false);
        } catch (Throwable t) {
            u = false;
        }
        cached = u;
        return u;
    }

    /** Asks for the code; on the right one, unlocks logging and runs onUnlocked. */
    public static void prompt(final Activity a, final Runnable onUnlocked) {
        final EditText in = new EditText(a);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        in.setHint("••••••••");
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(a);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(in);
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("🔒")
                .setView(box)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    if (matches(in.getText().toString().trim())) {
                        unlock(a);
                        if (onUnlocked != null) onUnlocked.run();
                    } else {
                        Toast.makeText(a, "✗", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void unlock(Context c) {
        cached = true;
        try { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, true).apply(); } catch (Throwable ignored) { }
    }

    /** Clears the unlock (logging goes back to locked). */
    public static void lock(Context c) {
        cached = false;
        try { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, false).apply(); } catch (Throwable ignored) { }
    }

    private static boolean matches(String entered) {
        try {
            if (entered == null || entered.isEmpty()) return false;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest((SALT + entered).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(h.length * 2);
            for (byte x : h) sb.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
            return constEquals(sb.toString(), expected());
        } catch (Throwable t) {
            return false;
        }
    }

    private static String expected() {
        String obf = A + B + C;
        int n = obf.length() / 2;
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) {
            int x = (Character.digit(obf.charAt(i * 2), 16) << 4) | Character.digit(obf.charAt(i * 2 + 1), 16);
            b[n - 1 - i] = (byte) ((x ^ MASK) & 0xFF);
        }
        return new String(b);
    }

    private static boolean constEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }
}
