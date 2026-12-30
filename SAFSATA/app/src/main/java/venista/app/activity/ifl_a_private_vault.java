package venista.app.activity;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import venista.app.features.Features;
import venista.app.sec.PrivateVault;
import venista.app.ui.AppLock;
import venista.app.ui.SafsataStyle;

/**
 * Luxury local Private Vault UI (encrypted inside internal app storage via Android Keystore).
 * Protected by FLAG_SECURE and BiometricPrompt/device lock when available.
 */
public class ifl_a_private_vault extends Activity {
    private static final int REQ_PICK = 4401;
    private LinearLayout listBox;
    private boolean dark;
    private boolean ar;
    private boolean unlocked;

    @Override protected void onCreate(Bundle savedInstanceState) {
        setTheme(SafsataStyle.activityTheme(this));
        dark = SafsataStyle.isDark(this);
        ar = SafsataStyle.isArabic();
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        SafsataStyle.applySystemBars(this);

        if (!venista.app.features.FeatureVisibility.PRIVATE_VAULT_ENABLED) {
            finish();
            return;
        }
        if (!Features.get(this, Features.PRIVATE_VAULT)) {
            Toast.makeText(this,
                    ar ? "فعّل الخزنة الخاصة من إعدادات INSTAVION أولاً" : "Enable Private Vault in INSTAVION settings first",
                    Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        buildLockedScreen();
        promptUnlock();
    }

    @Override protected void onDestroy() {
        PrivateVault.wipeTemp(this);
        super.onDestroy();
    }

    private void buildLockedScreen() {
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, SafsataStyle.dp(this, 16), SafsataStyle.dp(this, 16), SafsataStyle.dp(this, 24));
        root.addView(SafsataStyle.header(this, ar ? "الخزنة الخاصة" : "Private Vault",
                ar ? "تشفير محلي عبر Android Keystore" : "Local AES-256-GCM encryption", dark));
        root.addView(SafsataStyle.emptyState(this,
                ar ? "الخزنة مقفلة" : "Vault Locked",
                ar ? "تأكيد الهوية للوصول إلى ملفاتك المشفرة" : "Authenticate to access your encrypted files",
                dark));
        TextView btn = SafsataStyle.primaryButton(this, ar ? "فتح الخزنة" : "Unlock Vault", dark, v -> promptUnlock());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = SafsataStyle.dp(this, 16);
        root.addView(btn, lp);
        setContentView(root);
    }

    private void promptUnlock() {
        if (unlocked) {
            buildContent();
            return;
        }
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isDeviceSecure() || Build.VERSION.SDK_INT < 28) {
            unlocked = true;
            buildContent();
            return;
        }
        try {
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(this)
                    .setTitle(ar ? "الخزنة الخاصة" : "Private Vault")
                    .setSubtitle(ar ? "تحقق لفتح ملفاتك المشفرة" : "Verify to open encrypted media");
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else if (Build.VERSION.SDK_INT == 29) {
                b.setDeviceCredentialAllowed(true);
            } else {
                b.setNegativeButton(ar ? "إلغاء" : "Cancel", getMainExecutor(), (d, w) -> finish());
            }
            b.build().authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    if (isFinishing() || isDestroyed()) return;
                    unlocked = true;
                    buildContent();
                }

                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(ifl_a_private_vault.this,
                            ar ? "لم يتم التحقق" : "Authentication cancelled", Toast.LENGTH_SHORT).show();
                }
            });
        } catch (Throwable t) {
            Toast.makeText(this, ar ? "تعذر فتح التحقق الحيوي" : "Biometric prompt failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void buildContent() {
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, SafsataStyle.dp(this, 16), SafsataStyle.dp(this, 14), SafsataStyle.dp(this, 24));

        root.addView(SafsataStyle.header(this,
                ar ? "الخزنة الخاصة" : "Private Vault",
                ar ? "ملفات مشفرة محلياً ومخفية عن المعرض" : "Encrypted locally & hidden from gallery",
                dark));

        TextView addBtn = SafsataStyle.primaryButton(this,
                ar ? "＋ إضافة ملف إلى الخزنة" : "＋ Import Media to Vault",
                dark, v -> pickMedia());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.bottomMargin = SafsataStyle.dp(this, 14);
        root.addView(addBtn, alp);

        ScrollView sv = new ScrollView(this);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        renderItems();
    }

    private void pickMedia() {
        try {
            AppLock.suppressNextLock();
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*", "audio/*"});
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable t) {
            Toast.makeText(this, ar ? "لا يمكن فتح منتقي الملفات" : "Cannot open file picker", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        Toast.makeText(this, ar ? "جاري التشفير…" : "Encrypting…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                PrivateVault.importUri(getApplicationContext(), uri);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, ar ? "تم الحفظ في الخزنة" : "Saved to vault", Toast.LENGTH_SHORT).show();
                    renderItems();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this,
                            (ar ? "فشل التشفير: " : "Encryption failed: ") + t.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "ifl-vault-import").start();
    }

    private void renderItems() {
        if (listBox == null) return;
        listBox.removeAllViews();
        List<PrivateVault.Item> items = PrivateVault.list(this);
        if (items.isEmpty()) {
            listBox.addView(SafsataStyle.emptyState(this,
                    ar ? "الخزنة فارغة" : "Vault is empty",
                    ar ? "أضف صوراً أو فيديوهات لحفظها مشفرة محلياً" : "Import photos or videos to store them encrypted",
                    dark));
            return;
        }
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US);
        for (PrivateVault.Item it : items) {
            LinearLayout card = SafsataStyle.card(this, dark);
            int pad = SafsataStyle.dp(this, 14);
            card.setPadding(pad, pad, pad, pad);

            TextView title = SafsataStyle.text(this, it.name, 14f, p.text, true);
            card.addView(title);

            String meta = fmt.format(new Date(it.addedAt)) + "  ·  " + formatBytes(it.size) + "  ·  " + it.mime;
            TextView sub = SafsataStyle.text(this, meta, 11.5f, p.sub, false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = SafsataStyle.dp(this, 4);
            card.addView(sub, slp);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = SafsataStyle.dp(this, 10);

            TextView restore = SafsataStyle.secondaryButton(this, ar ? "استعادة للمعرض" : "Restore", dark, v -> restore(it));
            LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            blp1.setMarginEnd(SafsataStyle.dp(this, 8));
            actions.addView(restore, blp1);

            TextView del = SafsataStyle.dangerButton(this, ar ? "حذف نهائي" : "Delete", dark, v ->
                    SafsataStyle.confirm(this,
                            ar ? "حذف الملف نهائياً؟" : "Delete permanently?",
                            it.name,
                            ar ? "حذف" : "Delete",
                            true,
                            () -> {
                                PrivateVault.delete(this, it.id);
                                renderItems();
                            }));
            actions.addView(del, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(actions, rlp);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = SafsataStyle.dp(this, 10);
            listBox.addView(card, clp);
        }
    }

    private void restore(PrivateVault.Item it) {
        Toast.makeText(this, ar ? "جاري فك التشفير والاستعادة…" : "Decrypting & restoring…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String path = PrivateVault.restoreToGallery(getApplicationContext(), it);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this,
                            (ar ? "تمت الاستعادة: " : "Restored: ") + path, Toast.LENGTH_LONG).show();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this,
                            (ar ? "فشلت الاستعادة: " : "Restore failed: ") + t.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "ifl-vault-restore").start();
    }

    private static String formatBytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }
}
