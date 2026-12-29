package venista.app.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;

import venista.app.R;
import venista.app.trace.Trace;

/**
 * Chats locked with the fingerprint (or the phone's screen lock). When a locked chat opens, a
 * cover hides it until the lock is passed; leaving the chat locks it again. Turned on and off from
 * the chat's info page.
 */
public final class ChatLock {
    private static final String PREFS = "ifl_chat_lock", KEY = "chats";
    private static String openFor; // the chat unlocked right now
    private static boolean asking;

    private ChatLock() {}

    public static Set<String> locked(Context c) {
        return new HashSet<>(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, new HashSet<>()));
    }

    public static boolean isLocked(Context c, String chat) {
        return chat != null && !chat.isEmpty() && locked(c).contains(chat.toLowerCase());
    }

    public static void set(Context c, String chat, boolean on) {
        Set<String> s = locked(c);
        if (on) s.add(chat.toLowerCase()); else s.remove(chat.toLowerCase());
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, s).apply();
        if (on) openFor = chat; // the one setting it is already inside
        Trace.step("chat.lock", (on ? "locked" : "unlocked") + " a chat, " + s.size() + " locked");
    }

    /** Leaving every chat locks them again. */
    public static void left() {
        openFor = null;
    }

    /**
     * Called on every chat screen tick: covers a locked chat and asks for the lock.
     * @return true while the chat is covered
     */
    public static boolean guard(Activity a, FrameLayout layer, String chat) {
        View cover = layer.findViewWithTag("ifl_lock_cover");
        boolean need = isLocked(a, chat) && !chat.equalsIgnoreCase(openFor);
        if (!need) {
            if (cover != null) layer.removeView(cover);
            return false;
        }
        if (cover == null) {
            TextView t = new TextView(a);
            t.setTag("ifl_lock_cover");
            t.setText("🔒\n" + Txt.s(R.string.ifl_lock_cover));
            SafsataStyle.Palette p = SafsataStyle.palette(SafsataStyle.isDark(a));
            t.setTextColor(p.text);
            t.setTextSize(18);
            t.setGravity(Gravity.CENTER);
            t.setBackgroundColor(p.bg);
            t.setClickable(true);
            t.setElevation(100);
            t.setOnClickListener(v -> ask(a, layer, chat));
            layer.addView(t, new FrameLayout.LayoutParams(-1, -1));
            ask(a, layer, chat);
        }
        return true;
    }

    private static void ask(Activity a, FrameLayout layer, String chat) {
        if (asking) return;
        KeyguardManager km = (KeyguardManager) a.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isDeviceSecure()) { // no screen lock on the phone: nothing to check against
            open(layer, chat);
            return;
        }
        if (Build.VERSION.SDK_INT < 28) {
            try {
                android.widget.Toast.makeText(a,
                        SafsataStyle.isArabic()
                                ? "قفل البصمة يتطلب أندرويد 9 أو أحدث"
                                : "Biometric chat lock requires Android 9 or newer",
                        android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) { }
            return;
        }
        try {
            asking = true;
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(a).setTitle(Txt.s(R.string.ifl_lock_title)).setSubtitle(chat);
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else b.setDeviceCredentialAllowed(true);
            b.build().authenticate(new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                    asking = false;
                    open(layer, chat);
                }
                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    asking = false;
                    Trace.step("chat.lock", "lock not passed: " + msg);
                    try { a.onBackPressed(); } catch (Throwable ignored) { }
                }
            });
        } catch (Throwable t) {
            asking = false;
            Trace.step("chat.lock", "lock check failed: " + t);
        }
    }

    private static void open(FrameLayout layer, String chat) {
        openFor = chat;
        View cover = layer.findViewWithTag("ifl_lock_cover");
        if (cover != null) layer.removeView(cover);
    }
}
