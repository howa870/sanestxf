package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

import venista.app.features.Features;
import venista.app.trace.Trace;

/**
 * Optional whole-app biometric / device-credential lock for INSTAVION.
 * Strictly OFF by default ({@link Features#APP_LOCK}). Locks on cold start and whenever
 * the app returns from background (started activity count drops to 0 and rises again).
 * If the device has no secure lock screen configured, it never locks the user out.
 */
public final class AppLock {
    private static final String COVER_TAG = "instavion_app_lock_cover";
    private static volatile boolean installed;
    private static volatile boolean unlocked = false;
    private static volatile boolean asking = false;
    private static int startedCount = 0;
    private static WeakReference<Activity> currentActivity = new WeakReference<>(null);
    private static boolean suppressNextBgLock = false;

    private AppLock() {}

    public static void start(Application app) {
        if (installed || app == null) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity a) {
                if (startedCount == 0 && !suppressNextBgLock) {
                    unlocked = false;
                }
                suppressNextBgLock = false;
                startedCount++;
            }

            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing()) return;
                currentActivity = new WeakReference<>(a);
                if (!Features.get(a, Features.APP_LOCK)) {
                    removeCover(a);
                    return;
                }
                if (!isDeviceSecure(a)) {
                    removeCover(a);
                    return;
                }
                if (unlocked) {
                    removeCover(a);
                } else {
                    showCover(a, true);
                }
            }

            @Override public void onActivityPaused(Activity a) { }

            @Override public void onActivityStopped(Activity a) {
                startedCount = Math.max(0, startedCount - 1);
                if (startedCount == 0 && !suppressNextBgLock) {
                    unlocked = false;
                }
            }

            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    /** Prevents a system picker (e.g. file chooser or ringtone picker) from immediately relocking. */
    public static void suppressNextLock() {
        suppressNextBgLock = true;
    }

    /** Marks the current session unlocked (called when user enables APP_LOCK from settings). */
    public static void markUnlockedNow() {
        unlocked = true;
    }

    public static boolean isDeviceSecure(Context c) {
        if (c == null) return false;
        try {
            KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static ViewGroup decorOf(Activity a) {
        if (a == null || a.getWindow() == null) return null;
        View d = a.getWindow().getDecorView();
        return d instanceof ViewGroup ? (ViewGroup) d : null;
    }

    private static void removeCover(Activity a) {
        try {
            ViewGroup decor = decorOf(a);
            if (decor == null) return;
            View v = decor.findViewWithTag(COVER_TAG);
            if (v != null) decor.removeView(v);
        } catch (Throwable ignored) { }
    }

    private static void showCover(Activity a, boolean autoPrompt) {
        try {
            ViewGroup decor = decorOf(a);
            if (decor == null) return;
            View existing = decor.findViewWithTag(COVER_TAG);
            if (existing == null) {
                boolean dark = SafsataStyle.isDark(a);
                boolean ar = SafsataStyle.isArabic();
                SafsataStyle.Palette p = SafsataStyle.palette(dark);

                FrameLayout root = new FrameLayout(a);
                root.setTag(COVER_TAG);
                root.setBackgroundColor(p.bg);
                root.setClickable(true);
                root.setFocusable(true);
                if (Build.VERSION.SDK_INT >= 21) root.setElevation(200f);

                LinearLayout card = SafsataStyle.card(a, dark);
                card.setGravity(Gravity.CENTER_HORIZONTAL);
                card.setPadding(SafsataStyle.dp(a, 24), SafsataStyle.dp(a, 28), SafsataStyle.dp(a, 24), SafsataStyle.dp(a, 24));

                TextView icon = SafsataStyle.text(a, "🔒", 36f, p.accent, true);
                icon.setGravity(Gravity.CENTER);
                icon.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                card.addView(icon);

                TextView title = SafsataStyle.text(a, ar ? "INSTAVION مقفل" : "INSTAVION Locked", 20f, p.text, true);
                title.setGravity(Gravity.CENTER);
                title.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.topMargin = SafsataStyle.dp(a, 12);
                card.addView(title, tlp);

                TextView sub = SafsataStyle.text(a,
                        ar ? "تحقق ببصمة الإصبع أو قفل الجهاز للمتابعة" : "Verify with biometrics or device lock to continue",
                        13f, p.sub, false);
                sub.setGravity(Gravity.CENTER);
                sub.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.topMargin = SafsataStyle.dp(a, 8);
                card.addView(sub, slp);

                TextView btn = SafsataStyle.primaryButton(a, ar ? "فتح القفل" : "Unlock", dark, v -> prompt(a));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = SafsataStyle.dp(a, 20);
                card.addView(btn, blp);

                FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
                clp.setMarginStart(SafsataStyle.dp(a, 28));
                clp.setMarginEnd(SafsataStyle.dp(a, 28));
                root.addView(card, clp);

                decor.addView(root, new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            if (autoPrompt) {
                decor.post(() -> prompt(a));
            }
        } catch (Throwable t) {
            Trace.step("app.lock", "cover failed: " + t);
        }
    }

    private static void prompt(Activity a) {
        if (asking || a == null || a.isFinishing() || a.isDestroyed()) return;
        if (!Features.get(a, Features.APP_LOCK) || !isDeviceSecure(a)) {
            unlocked = true;
            removeCover(a);
            return;
        }
        boolean ar = SafsataStyle.isArabic();
        if (Build.VERSION.SDK_INT < 28) {
            try {
                android.widget.Toast.makeText(a,
                        ar ? "قفل التطبيق يتطلب أندرويد 9 أو أحدث" : "App lock requires Android 9 or newer",
                        android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) { }
            unlocked = true;
            removeCover(a);
            return;
        }
        try {
            asking = true;
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(a)
                    .setTitle(ar ? "قفل INSTAVION" : "INSTAVION Lock")
                    .setSubtitle(ar ? "تأكيد الهوية للدخول" : "Confirm your identity to enter");
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else if (Build.VERSION.SDK_INT == 29) {
                b.setDeviceCredentialAllowed(true);
            } else {
                b.setNegativeButton(ar ? "إلغاء" : "Cancel", a.getMainExecutor(), (d, w) -> {
                    asking = false;
                    try { a.moveTaskToBack(true); } catch (Throwable ignored) { }
                });
            }
            b.build().authenticate(new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    asking = false;
                    unlocked = true;
                    removeCover(a);
                    Activity cur = currentActivity.get();
                    if (cur != null && cur != a) removeCover(cur);
                }

                @Override public void onAuthenticationError(int errorCode, CharSequence errString) {
                    asking = false;
                    Trace.step("app.lock", "auth error " + errorCode + ": " + errString);
                }
            });
        } catch (Throwable t) {
            asking = false;
            Trace.step("app.lock", "prompt failed: " + t);
        }
    }
}
