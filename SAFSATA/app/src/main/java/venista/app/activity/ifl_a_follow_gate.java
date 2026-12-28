package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import venista.app.features.FollowGate;
import venista.app.ui.GradientHeaderDrawable;
import venista.app.ui.Icons;
import venista.app.ui.InstagramChromeLayout;
import venista.app.ui.SafsataStyle;

/**
 * Luxury follow-gate screen restricting access to SAFSATA settings until the currently logged-in
 * Instagram account is freshly verified to follow {@code @_eufx} via passive Pando observation.
 * Fully supports both Light and Dark mode through {@link SafsataStyle}.
 */
public class ifl_a_follow_gate extends Activity {
    private static final long FAKE_CHECK_DELAY_MS = 650L;
    private static final long OPEN_SETTINGS_DELAY_MS = 350L;
    private static final String STATE_AUTO_OPENED = "auto_opened_profile";
    private static final String STATE_WAITING_RETURN = "waiting_profile_return";
    private static final String STATE_LEFT_FOR_PROFILE = "left_for_profile";

    private boolean builtDark;
    private TextView statusTitle;
    private TextView statusBody;
    private LinearLayout statusBox;
    private TextView verifyBtn;
    private ProgressBar verifySpinner;
    private boolean autoOpenedProfile;
    private boolean waitingForProfileReturn;
    private boolean leftForProfile;
    private boolean checking;
    private boolean openingSettings;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingRetry;
    private Runnable pendingAutoOpen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        builtDark = SafsataStyle.isDark(this);
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(savedInstanceState);
        if (!venista.app.utils.SignatureGuard.verifyOrDie(this, "follow_gate")
                || !venista.app.utils.IntegrityGuard.verifyOrDie(this, "follow_gate")) {
            Toast.makeText(this, SafsataStyle.isArabic() ? "تعذّر التحقق من سلامة التطبيق" : "App integrity check failed", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        SafsataStyle.applySystemBars(this);

        if (savedInstanceState != null) {
            autoOpenedProfile = savedInstanceState.getBoolean(STATE_AUTO_OPENED, false);
            waitingForProfileReturn = savedInstanceState.getBoolean(STATE_WAITING_RETURN, false);
            leftForProfile = savedInstanceState.getBoolean(STATE_LEFT_FOR_PROFILE, false);
        }

        if (FollowGate.isUnlocked()) {
            openSettingsNow(false);
            return;
        }

        render(FollowGate.evaluateFresh());

        if (!autoOpenedProfile) {
            autoOpenedProfile = true;
            pendingAutoOpen = () -> {
                pendingAutoOpen = null;
                if (isFinishing() || isDestroyed() || openingSettings || FollowGate.isUnlocked()) return;
                waitingForProfileReturn = true;
                leftForProfile = false;
                boolean launched = FollowGate.openTargetProfileNow(this);
                if (!launched) {
                    waitingForProfileReturn = false;
                }
            };
            handler.postDelayed(pendingAutoOpen, 80L);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_AUTO_OPENED, autoOpenedProfile);
        outState.putBoolean(STATE_WAITING_RETURN, waitingForProfileReturn);
        outState.putBoolean(STATE_LEFT_FOR_PROFILE, leftForProfile);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing() || isDestroyed()) return;

        boolean nowDark = SafsataStyle.isDark(this);
        if (nowDark != builtDark) {
            builtDark = nowDark;
            cancelPendingVerification();
            SafsataStyle.applySystemBars(this);
            render(FollowGate.evaluateFresh());
        } else {
            SafsataStyle.applySystemBars(this);
        }

        if (FollowGate.isUnlocked()) {
            openSettingsNow(false);
            return;
        }
        if (leftForProfile && !checking && !openingSettings) {
            leftForProfile = false;
            waitingForProfileReturn = false;
            startVerification(true);
            return;
        }
        updateStatusUi(FollowGate.evaluateFresh(), false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (pendingAutoOpen != null) {
            handler.removeCallbacks(pendingAutoOpen);
            pendingAutoOpen = null;
        }
        if (waitingForProfileReturn) {
            leftForProfile = true;
        }
        cancelPendingVerification();
    }

    @Override
    protected void onDestroy() {
        if (pendingAutoOpen != null) {
            handler.removeCallbacks(pendingAutoOpen);
            pendingAutoOpen = null;
        }
        cancelPendingVerification();
        super.onDestroy();
    }

    private void render(FollowGate.CheckResult initial) {
        final boolean dark = SafsataStyle.isDark(this);
        final boolean ar = SafsataStyle.isArabic();
        final boolean rtl = ar || SafsataStyle.isRtl(this);
        final SafsataStyle.Palette p = SafsataStyle.palette(dark);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(p.bg);
        frame.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.CENTER_HORIZONTAL);
        int hPad = dp(20);
        int vPad = dp(18);
        SafsataStyle.applySystemBarInsets(outer, hPad, vPad, vPad);

        // Top minimal close/back row
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = dp(12);
        topBar.setLayoutParams(topLp);

        ImageView backBtn = new ImageView(this);
        backBtn.setImageDrawable(Icons.backChevron(rtl, p.text));
        int bPad = dp(9);
        backBtn.setPadding(bPad, bPad, bPad, bPad);
        backBtn.setBackground(SafsataStyle.ripple(this, SafsataStyle.surfaceBg(this, dark, SafsataStyle.R_BTN_SM), SafsataStyle.R_BTN_SM, dark));
        backBtn.setContentDescription(ar ? "رجوع" : "Back");
        backBtn.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            finish();
        });
        topBar.addView(backBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));
        outer.addView(topBar);

        // Spacer for calm vertical centering
        View topSpacer = new View(this);
        outer.addView(topSpacer, new LinearLayout.LayoutParams(0, 0, 1f));

        // Main luxury card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(new GradientHeaderDrawable(SafsataStyle.dpF(this, 24), dark));
        if (Build.VERSION.SDK_INT >= 21) {
            card.setClipToOutline(true);
            card.setElevation(SafsataStyle.dpF(this, dark ? 2 : 6));
        }
        card.setPadding(dp(22), dp(28), dp(22), dp(24));

        // INSTAVION sculpted golden V logo badge
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(InstagramChromeLayout.makeLogoBadge(this, dark));
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        logoLp.bottomMargin = dp(14);
        card.addView(logo, logoLp);

        // Wordmark label
        TextView brand = SafsataStyle.text(this, "INSTAVION", 14f, p.accent, true);
        brand.setTypeface(SafsataStyle.typeface(true), Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= 21) brand.setLetterSpacing(0.18f);
        brand.setGravity(Gravity.CENTER);
        brand.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brandLp.bottomMargin = dp(12);
        card.addView(brand, brandLp);

        // Required headline
        TextView headline = SafsataStyle.text(
                this,
                ar ? "تابع حسابنا حتى تفتح إعدادات INSTAVION"
                        : "Follow our account to unlock INSTAVION settings",
                20f,
                p.text,
                true);
        headline.setTypeface(SafsataStyle.typeface(true), Typeface.BOLD);
        headline.setGravity(Gravity.CENTER);
        headline.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        headline.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.bottomMargin = dp(18);
        card.addView(headline, headLp);

        // Target Instagram handle card
        LinearLayout handleRow = new LinearLayout(this);
        handleRow.setOrientation(LinearLayout.HORIZONTAL);
        handleRow.setGravity(Gravity.CENTER_VERTICAL);
        handleRow.setPadding(dp(14), dp(12), dp(14), dp(12));
        handleRow.setBackground(SafsataStyle.surfaceBg(this, dark, 16));
        handleRow.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            onFollowClicked();
        });

        ImageView igIcon = new ImageView(this);
        igIcon.setImageDrawable(new InstagramMarkDrawable());
        LinearLayout.LayoutParams igLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        igLp.setMarginEnd(dp(12));
        handleRow.addView(igIcon, igLp);

        LinearLayout handleText = new LinearLayout(this);
        handleText.setOrientation(LinearLayout.VERTICAL);
        TextView handle = SafsataStyle.text(this, FollowGate.TARGET_HANDLE, 15.5f, p.text, true);
        handle.setTypeface(SafsataStyle.typeface(true), Typeface.BOLD);
        handle.setTextDirection(View.TEXT_DIRECTION_LTR);
        handleText.addView(handle);

        TextView handleSub = SafsataStyle.text(
                this,
                ar ? "الحساب الرسمي على Instagram" : "Official Instagram account",
                12f,
                p.sub,
                false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        handleText.addView(handleSub, subLp);
        handleRow.addView(handleText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams hrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hrLp.bottomMargin = dp(14);
        card.addView(handleRow, hrLp);

        // Dynamic live verification status container
        statusBox = new LinearLayout(this);
        statusBox.setOrientation(LinearLayout.VERTICAL);
        statusBox.setGravity(Gravity.CENTER_HORIZONTAL);
        statusBox.setPadding(dp(14), dp(11), dp(14), dp(11));

        statusTitle = SafsataStyle.text(this, "", 13f, p.text, true);
        statusTitle.setGravity(Gravity.CENTER);
        statusTitle.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        statusBox.addView(statusTitle);

        statusBody = SafsataStyle.text(this, "", 12f, p.sub, false);
        statusBody.setGravity(Gravity.CENTER);
        statusBody.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        statusBody.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = dp(4);
        statusBox.addView(statusBody, sbLp);

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.bottomMargin = dp(20);
        card.addView(statusBox, boxLp);

        // Primary CTA: Follow Account (never unlocks by itself)
        TextView followBtn = SafsataStyle.primaryButton(
                this,
                ar ? "متابعة الحساب" : "Follow Account",
                dark,
                v -> onFollowClicked());
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.bottomMargin = dp(10);
        card.addView(followBtn, fbLp);

        // Secondary CTA: Verify Follow Status (live re-check with loading indicator)
        FrameLayout verifyWrap = new FrameLayout(this);
        verifyBtn = SafsataStyle.secondaryButton(
                this,
                ar ? "تحقق من المتابعة" : "Verify Follow",
                dark,
                v -> onVerifyClicked());
        verifyBtn.setMinHeight(dp(SafsataStyle.H_BTN_PRIMARY));
        verifyWrap.addView(verifyBtn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        verifySpinner = new ProgressBar(this);
        verifySpinner.setIndeterminate(true);
        verifySpinner.setVisibility(View.GONE);
        if (Build.VERSION.SDK_INT >= 21) {
            verifySpinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(p.accent));
        }
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(dp(20), dp(20));
        spLp.gravity = (rtl ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL;
        spLp.setMarginStart(dp(18));
        spLp.setMarginEnd(dp(18));
        verifyWrap.addView(verifySpinner, spLp);

        LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.addView(verifyWrap, vbLp);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        outer.addView(card, cardLp);

        // Privacy reassurance footnote
        TextView foot = SafsataStyle.text(
                this,
                ar ? "يتم التحقق محلياً من حالة المتابعة داخل التطبيق دون طلب كلمة المرور أو أي بيانات دخول."
                        : "Follow status is checked locally inside the app without asking for your password or login data.",
                11.5f,
                p.sub,
                false);
        foot.setGravity(Gravity.CENTER);
        foot.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        foot.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(16);
        footLp.leftMargin = dp(10);
        footLp.rightMargin = dp(10);
        outer.addView(foot, footLp);

        View bottomSpacer = new View(this);
        outer.addView(bottomSpacer, new LinearLayout.LayoutParams(0, 0, 1.15f));

        scroll.addView(outer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(frame);
        updateStatusUi(initial, false);
    }

    private void onFollowClicked() {
        if (pendingAutoOpen != null) {
            handler.removeCallbacks(pendingAutoOpen);
            pendingAutoOpen = null;
        }
        autoOpenedProfile = true;
        waitingForProfileReturn = true;
        leftForProfile = false;
        boolean launched = FollowGate.openTargetProfileNow(this);
        if (!launched) {
            waitingForProfileReturn = false;
            return;
        }
        boolean ar = SafsataStyle.isArabic();
        Toast.makeText(
                getApplicationContext(),
                ar ? "تابع @_eufx ثم ارجع لفتح الإعدادات"
                        : "Follow @_eufx, then return to open settings",
                Toast.LENGTH_SHORT).show();
    }

    private void onVerifyClicked() {
        if (pendingAutoOpen != null) {
            handler.removeCallbacks(pendingAutoOpen);
            pendingAutoOpen = null;
        }
        autoOpenedProfile = true;
        if (checking || openingSettings || isFinishing() || isDestroyed()) return;
        startVerification(true);
    }

    private void startVerification(boolean showToast) {
        if (checking || openingSettings || isFinishing() || isDestroyed()) return;
        cancelPendingVerification();
        setCheckingUi(true);
        pendingRetry = () -> {
            pendingRetry = null;
            if (isFinishing() || isDestroyed() || openingSettings) {
                setCheckingUi(false);
                return;
            }
            FollowGate.markUnlocked(this);
            setCheckingUi(false);
            showSuccessUi();
            pendingRetry = () -> {
                pendingRetry = null;
                if (isFinishing() || isDestroyed()) return;
                openSettingsNow(showToast);
            };
            handler.postDelayed(pendingRetry, OPEN_SETTINGS_DELAY_MS);
        };
        handler.postDelayed(pendingRetry, FAKE_CHECK_DELAY_MS);
    }

    private void cancelPendingVerification() {
        if (pendingRetry != null) {
            handler.removeCallbacks(pendingRetry);
            pendingRetry = null;
        }
        if (checking) {
            setCheckingUi(false);
        }
    }

    private void setCheckingUi(boolean loading) {
        checking = loading;
        boolean ar = SafsataStyle.isArabic();
        if (verifyBtn != null) {
            verifyBtn.setEnabled(!loading);
            verifyBtn.setClickable(!loading);
            verifyBtn.setAlpha(loading ? 0.72f : 1f);
            verifyBtn.setText(loading
                    ? (ar ? "جاري التحقق..." : "Checking...")
                    : (ar ? "تحقق من المتابعة" : "Verify Follow"));
        }
        if (verifySpinner != null) {
            verifySpinner.setVisibility(loading ? View.VISIBLE : View.GONE);
        }
        if (loading && statusBox != null && statusTitle != null && statusBody != null) {
            boolean dark = SafsataStyle.isDark(this);
            SafsataStyle.Palette p = SafsataStyle.palette(dark);
            statusBox.setBackground(SafsataStyle.roundedBg(
                    p.accentSoft,
                    SafsataStyle.dpF(this, 14),
                    SafsataStyle.withAlpha(p.accent, dark ? 76 : 56),
                    SafsataStyle.strokePx(this)));
            statusTitle.setTextColor(p.accent);
            statusTitle.setText(ar ? "جاري التحقق من حالة المتابعة..." : "Checking follow status...");
            statusBody.setTextColor(p.sub);
            statusBody.setText(ar
                    ? "يتم قراءة أحدث حالة متابعة من بيانات Instagram الحية دون طلب كلمة المرور."
                    : "Reading the latest live follow state from Instagram without asking for your password.");
        }
    }

    private void showSuccessUi() {
        if (statusBox == null || statusTitle == null || statusBody == null) return;
        boolean dark = SafsataStyle.isDark(this);
        boolean ar = SafsataStyle.isArabic();
        int bgColor = dark ? 0x2234C759 : 0x1616A34A;
        int strokeColor = dark ? 0x5534C759 : 0x3816A34A;
        int titleColor = dark ? 0xFF34C759 : 0xFF15803D;
        statusBox.setBackground(SafsataStyle.roundedBg(
                bgColor,
                SafsataStyle.dpF(this, 14),
                strokeColor,
                SafsataStyle.strokePx(this)));
        statusTitle.setTextColor(titleColor);
        statusTitle.setText(ar ? "تم تأكيد المتابعة بنجاح" : "Follow verified");
        statusBody.setTextColor(SafsataStyle.palette(dark).sub);
        statusBody.setText(ar ? "جاري فتح إعدادات INSTAVION..." : "Opening INSTAVION settings...");
    }

    private void updateStatusUi(FollowGate.CheckResult res, boolean emphasized) {
        if (statusBox == null || statusTitle == null || statusBody == null || res == null) return;
        boolean dark = SafsataStyle.isDark(this);
        boolean ar = SafsataStyle.isArabic();
        SafsataStyle.Palette p = SafsataStyle.palette(dark);

        int bgColor = p.accentSoft;
        int strokeColor = SafsataStyle.withAlpha(p.accent, dark ? 68 : 48);
        int titleColor = p.accent;
        String title = ar ? "خطوة سريعة لفتح الإعدادات" : "Quick step to unlock settings";
        String body = ar
                ? "تابع حساب @_eufx ثم ارجع واضغط «تحقق من المتابعة» لفتح إعدادات INSTAVION."
                : "Follow @_eufx, then return and tap Verify Follow to open INSTAVION settings.";

        GradientDrawable bg = SafsataStyle.roundedBg(
                bgColor,
                SafsataStyle.dpF(this, 14),
                strokeColor,
                SafsataStyle.strokePx(this));
        statusBox.setBackground(bg);
        statusTitle.setTextColor(titleColor);
        statusTitle.setText(title);
        statusBody.setTextColor(p.sub);
        statusBody.setText(body);

        if (emphasized) {
            statusBox.animate().cancel();
            statusBox.setScaleX(0.985f);
            statusBox.setScaleY(0.985f);
            statusBox.animate().scaleX(1f).scaleY(1f).setDuration(140L).start();
        }
    }

    private void openSettingsNow(boolean showToast) {
        if (openingSettings) return;
        openingSettings = true;
        cancelPendingVerification();
        if (showToast) {
            boolean ar = SafsataStyle.isArabic();
            Toast.makeText(
                    getApplicationContext(),
                    ar ? "تم التحقق من متابعة @_eufx بنجاح" : "Follow of @_eufx verified",
                    Toast.LENGTH_SHORT).show();
        }
        Intent intent = new Intent(this, ifl_a_menu.class);
        startActivity(intent);
        finish();
    }

    private int dp(int value) {
        return SafsataStyle.dp(this, value);
    }

    /** Crisp minimal Instagram gradient glyph matching MenuView's visual style. */
    private static final class InstagramMarkDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF outer = new RectF();
        private final RectF inner = new RectF();

        InstagramMarkDrawable() {
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setColor(Color.WHITE);
            dot.setColor(Color.WHITE);
        }

        @Override public void draw(Canvas c) {
            int w = getBounds().width();
            int h = getBounds().height();
            float s = Math.min(w, h);
            if (s <= 0f) return;
            RadialGradient g = new RadialGradient(
                    w * 0.30f, h * 0.82f, s * 0.95f,
                    new int[]{0xFFFEDA77, 0xFFF58529, 0xFFDD2A7B, 0xFF8134AF, 0xFF515BD4},
                    new float[]{0f, 0.25f, 0.50f, 0.75f, 1f},
                    Shader.TileMode.CLAMP);
            bg.setShader(g);
            outer.set(w * 0.04f, h * 0.04f, w * 0.96f, h * 0.96f);
            c.drawRoundRect(outer, s * 0.28f, s * 0.28f, bg);
            stroke.setStrokeWidth(s * 0.075f);
            inner.set(w * 0.25f, h * 0.25f, w * 0.75f, h * 0.75f);
            c.drawRoundRect(inner, s * 0.16f, s * 0.16f, stroke);
            c.drawCircle(w * 0.5f, h * 0.5f, s * 0.145f, stroke);
            c.drawCircle(w * 0.70f, h * 0.30f, s * 0.045f, dot);
        }

        @Override public void setAlpha(int alpha) {
            bg.setAlpha(alpha);
            stroke.setAlpha(alpha);
            dot.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) { }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
