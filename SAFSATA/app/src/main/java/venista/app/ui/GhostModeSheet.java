package venista.app.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import venista.app.AppEnv;
import venista.app.features.Features;
import venista.app.ghost.GhostMode;

/**
 * Minimal luxury dual-mode (Obsidian Black &amp; Gold / Ivory &amp; Antique Gold) Ghost Mode
 * window with a single master toggle wired strictly to real patched hooks and persisted locally.
 */
public final class GhostModeSheet {

    private static final String GHOST_SVG =
            "M12 2.5C7.9 2.5 5 5.6 5 9.8V20.5L7.8 18.4L10.3 20.5L12 18.8L13.7 20.5L16.2 18.4L19 20.5V9.8C19 5.6 16.1 2.5 12 2.5Z"
                    + "M9.2 10.6A0.9 0.9 0 1 0 9.2 10.59Z M14.8 10.6A0.9 0.9 0 1 0 14.8 10.59Z";

    private GhostModeSheet() {}

    /** Returns true if at least one real Ghost Mode privacy switch is currently enabled. */
    public static boolean anyActive(Context ctx) {
        if (ctx == null) return false;
        try {
            if (AppEnv.isPatchApplied("ghost_stories") && GhostMode.isStoryGhost()) return true;
            if (AppEnv.isPatchApplied("privacy_hooks") && Features.get(ctx, Features.HIDE_SEEN)) {
                return true;
            }
            if (AppEnv.isPatchApplied("screenshot_shield") && Features.get(ctx, Features.SCREENSHOT_SHIELD)) return true;
            if (AppEnv.isPatchApplied("view_once") && Features.get(ctx, Features.KEEP_VIEW_ONCE)) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    private static boolean hasAnyHookPatch() {
        try {
            return AppEnv.isPatchApplied("ghost_stories")
                    || AppEnv.isPatchApplied("privacy_hooks")
                    || AppEnv.isPatchApplied("screenshot_shield")
                    || AppEnv.isPatchApplied("view_once");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void applyMasterState(Context ctx, boolean enabled) {
        GhostMode.setMasterGhost(ctx, enabled);
        try {
            if (AppEnv.isPatchApplied("ghost_stories")) {
                GhostMode.setStoryGhost(ctx, enabled);
            }
        } catch (Throwable ignored) { }
        try {
            if (AppEnv.isPatchApplied("privacy_hooks")) {
                Features.set(ctx, Features.HIDE_SEEN, enabled);
            }
        } catch (Throwable ignored) { }
        try {
            if (AppEnv.isPatchApplied("screenshot_shield")) {
                Features.set(ctx, Features.SCREENSHOT_SHIELD, enabled);
            }
        } catch (Throwable ignored) { }
        try {
            if (AppEnv.isPatchApplied("view_once")) {
                Features.set(ctx, Features.KEEP_VIEW_ONCE, enabled);
            }
        } catch (Throwable ignored) { }
    }

    public static void show(final Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;

        final boolean dark = SafsataStyle.isDark(a);
        final boolean ar = SafsataStyle.isArabic();
        final boolean rtl = ar || SafsataStyle.isRtl(a);
        final SafsataStyle.Palette p = SafsataStyle.palette(dark);

        final int gold = p.accent;
        final int goldSoft = p.accentSoft;
        final int borderIdle = dark ? 0x52D9AD36 : 0x47C69214;
        final int borderActive = dark ? 0xCCF0C649 : 0xAAB8860B;
        final int cardFill = p.card;
        final int switchOffTrack = p.switchOff;
        final int switchOffThumb = dark ? 0xFFE5DED0 : Color.WHITE;
        final int switchOnThumb = dark ? 0xFF161108 : Color.WHITE;

        final boolean initialOn = hasAnyHookPatch() ? anyActive(a) : GhostMode.isMasterGhost(a);

        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        final LuxurySheetDrawable shellBg = new LuxurySheetDrawable(SafsataStyle.dpF(a, 26), dark, initialOn ? 1f : 0f);
        final LinearLayout shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setGravity(Gravity.CENTER_HORIZONTAL);
        shell.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        shell.setPadding(SafsataStyle.dp(a, 20), SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 20), SafsataStyle.dp(a, 22));
        shell.setBackground(shellBg);
        if (Build.VERSION.SDK_INT >= 21) {
            shell.setClipToOutline(true);
            shell.setElevation(SafsataStyle.dpF(a, dark ? 6 : 12));
        }

        // Top close row (minimal corner chevron)
        LinearLayout topRow = new LinearLayout(a);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topRow.setLayoutParams(topLp);

        ImageView closeBtn = new ImageView(a);
        closeBtn.setImageDrawable(Icons.backChevron(!rtl, gold));
        int cp = SafsataStyle.dp(a, 9);
        closeBtn.setPadding(cp, cp, cp, cp);
        closeBtn.setContentDescription(ar ? "إغلاق" : "Close");
        GradientDrawable closeBg = SafsataStyle.roundedBg(
                goldSoft, SafsataStyle.dpF(a, 12), borderIdle, SafsataStyle.hairlinePx(a));
        closeBtn.setBackground(SafsataStyle.ripple(a, closeBg, 12, dark));
        closeBtn.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            dialog.dismiss();
        });
        topRow.addView(closeBtn, new LinearLayout.LayoutParams(SafsataStyle.dp(a, 34), SafsataStyle.dp(a, 34)));
        shell.addView(topRow);

        // Centered luxury Ghost emblem
        final GhostBadgeDrawable badgeDrawable = new GhostBadgeDrawable(dark, initialOn ? 1f : 0f);
        final ImageView emblem = new ImageView(a);
        emblem.setImageDrawable(badgeDrawable);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(SafsataStyle.dp(a, 74), SafsataStyle.dp(a, 74));
        elp.topMargin = SafsataStyle.dp(a, 2);
        elp.bottomMargin = SafsataStyle.dp(a, 14);
        shell.addView(emblem, elp);

        // Title: وضع الشبح
        TextView title = SafsataStyle.text(a, ar ? "وضع الشبح" : "Ghost Mode", 21f, gold, true);
        title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        title.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        title.setShadowLayer(dark ? SafsataStyle.dp(a, 4) : 0f, 0f, dark ? 1f : 0f, dark ? 0x66000000 : Color.TRANSPARENT);
        shell.addView(title);

        // Short description: تحكم بخصوصيتك
        TextView desc = SafsataStyle.text(a, ar ? "تحكم بخصوصيتك" : "Control your privacy", 13.5f, p.sub, false);
        desc.setGravity(Gravity.CENTER);
        desc.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = SafsataStyle.dp(a, 6);
        dlp.bottomMargin = SafsataStyle.dp(a, 20);
        shell.addView(desc, dlp);

        // Hairline gold divider
        View rule = new View(a);
        rule.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                dark
                        ? new int[]{0x00D9AD36, 0x77F0C649, 0x00D9AD36}
                        : new int[]{0x00C69214, 0x66B8860B, 0x00C69214}));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.hairlinePx(a));
        rlp.bottomMargin = SafsataStyle.dp(a, 18);
        shell.addView(rule, rlp);

        // Single Master Switch Card: تشغيل وضع الشبح
        final GradientDrawable switchCardBg = new GradientDrawable();
        switchCardBg.setCornerRadius(SafsataStyle.dpF(a, 18));
        switchCardBg.setColor(initialOn ? SafsataStyle.blend(cardFill, gold, dark ? 0.12f : 0.08f) : cardFill);
        switchCardBg.setStroke(SafsataStyle.strokePx(a), initialOn ? borderActive : borderIdle);

        LinearLayout switchRow = new LinearLayout(a);
        switchRow.setOrientation(LinearLayout.HORIZONTAL);
        switchRow.setGravity(Gravity.CENTER_VERTICAL);
        switchRow.setPadding(SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 14), SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 14));
        switchRow.setBackground(SafsataStyle.ripple(a, switchCardBg, 18, dark));
        switchRow.setMinimumHeight(SafsataStyle.dp(a, 58));

        final TextView switchLabel = SafsataStyle.text(
                a,
                ar ? "تشغيل وضع الشبح" : "Enable Ghost Mode",
                15f,
                initialOn ? gold : p.text,
                true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.setMarginEnd(SafsataStyle.dp(a, 12));
        switchRow.addView(switchLabel, slp);

        final Switch masterSwitch = new Switch(a);
        masterSwitch.setSaveEnabled(false);
        masterSwitch.setShowText(false);
        masterSwitch.setSwitchMinWidth(SafsataStyle.dp(a, 50));
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] states = new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{-android.R.attr.state_checked}
            };
            masterSwitch.setThumbTintList(new ColorStateList(states, new int[]{switchOnThumb, switchOffThumb}));
            masterSwitch.setTrackTintList(new ColorStateList(states, new int[]{gold, switchOffTrack}));
        }
        masterSwitch.setChecked(initialOn);
        switchRow.addView(masterSwitch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final float[] animProgress = new float[]{initialOn ? 1f : 0f};
        final ValueAnimator[] activeAnim = new ValueAnimator[1];

        final Runnable[] playVisual = new Runnable[1];
        final boolean[] targetState = new boolean[]{initialOn};

        playVisual[0] = () -> {
            if (activeAnim[0] != null) {
                activeAnim[0].cancel();
            }
            final float start = animProgress[0];
            final float end = targetState[0] ? 1f : 0f;
            ValueAnimator va = ValueAnimator.ofFloat(start, end);
            va.setDuration(260L);
            va.setInterpolator(new DecelerateInterpolator());
            va.addUpdateListener(animation -> {
                float t = (float) animation.getAnimatedValue();
                animProgress[0] = t;
                shellBg.setGlowProgress(t);
                badgeDrawable.setGlowProgress(t);
                int rowFill = SafsataStyle.blend(cardFill, gold, t * (dark ? 0.12f : 0.08f));
                int rowStroke = blendArgb(borderIdle, borderActive, t);
                switchCardBg.setColor(rowFill);
                switchCardBg.setStroke(SafsataStyle.strokePx(a), rowStroke);
                switchLabel.setTextColor(blendArgb(p.text, gold, t));
            });
            activeAnim[0] = va;
            va.start();

            emblem.animate().cancel();
            emblem.animate()
                    .scaleX(targetState[0] ? 1.06f : 0.96f)
                    .scaleY(targetState[0] ? 1.06f : 0.96f)
                    .setDuration(140L)
                    .withEndAction(() -> emblem.animate().scaleX(1f).scaleY(1f).setDuration(180L).start())
                    .start();
        };

        masterSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            applyMasterState(a, isChecked);
            targetState[0] = isChecked;
            playVisual[0].run();
        });
        switchRow.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            masterSwitch.setChecked(!masterSwitch.isChecked());
        });

        shell.addView(switchRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Independent Hide Typing switch (moved from Privacy section — never alters other privacy toggles)
        if (AppEnv.isPatchApplied("privacy_hooks")) {
            final boolean typingInit = Features.get(a, Features.HIDE_TYPING);
            final GradientDrawable typingCardBg = new GradientDrawable();
            typingCardBg.setCornerRadius(SafsataStyle.dpF(a, 18));
            typingCardBg.setColor(typingInit ? SafsataStyle.blend(cardFill, gold, dark ? 0.10f : 0.06f) : cardFill);
            typingCardBg.setStroke(SafsataStyle.strokePx(a), typingInit ? borderActive : borderIdle);

            LinearLayout typingRow = new LinearLayout(a);
            typingRow.setOrientation(LinearLayout.HORIZONTAL);
            typingRow.setGravity(Gravity.CENTER_VERTICAL);
            typingRow.setPadding(SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 12), SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 12));
            typingRow.setBackground(SafsataStyle.ripple(a, typingCardBg, 18, dark));
            typingRow.setMinimumHeight(SafsataStyle.dp(a, 60));

            LinearLayout typingText = new LinearLayout(a);
            typingText.setOrientation(LinearLayout.VERTICAL);
            final TextView typingTitle = SafsataStyle.text(
                    a,
                    ar ? "إخفاء جاري الكتابة" : "Hide Typing Indicator",
                    14.5f,
                    typingInit ? gold : p.text,
                    true);
            TextView typingDesc = SafsataStyle.text(
                    a,
                    ar ? "مفتاح مستقل لا يعطّل بقية ميزات الخصوصية" : "Independent switch — keeps other privacy options unchanged",
                    11.5f,
                    p.sub,
                    false);
            typingText.addView(typingTitle);
            LinearLayout.LayoutParams tdlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tdlp.topMargin = SafsataStyle.dp(a, 2);
            typingText.addView(typingDesc, tdlp);

            LinearLayout.LayoutParams ttlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ttlp.setMarginEnd(SafsataStyle.dp(a, 12));
            typingRow.addView(typingText, ttlp);

            final Switch typingSwitch = new Switch(a);
            typingSwitch.setSaveEnabled(false);
            typingSwitch.setShowText(false);
            typingSwitch.setSwitchMinWidth(SafsataStyle.dp(a, 50));
            if (Build.VERSION.SDK_INT >= 23) {
                int[][] states = new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{-android.R.attr.state_checked}
                };
                typingSwitch.setThumbTintList(new ColorStateList(states, new int[]{switchOnThumb, switchOffThumb}));
                typingSwitch.setTrackTintList(new ColorStateList(states, new int[]{gold, switchOffTrack}));
            }
            typingSwitch.setChecked(typingInit);
            typingRow.addView(typingSwitch, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            typingSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                Features.set(a, Features.HIDE_TYPING, isChecked);
                typingCardBg.setColor(isChecked ? SafsataStyle.blend(cardFill, gold, dark ? 0.10f : 0.06f) : cardFill);
                typingCardBg.setStroke(SafsataStyle.strokePx(a), isChecked ? borderActive : borderIdle);
                typingTitle.setTextColor(isChecked ? gold : p.text);
            });
            typingRow.setOnClickListener(v -> {
                SafsataStyle.applyTapFeedback(v);
                typingSwitch.setChecked(!typingSwitch.isChecked());
            });

            LinearLayout.LayoutParams tWrapLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tWrapLp.topMargin = SafsataStyle.dp(a, 12);
            shell.addView(typingRow, tWrapLp);
        }

        dialog.setContentView(shell);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = a.getResources().getDisplayMetrics().widthPixels;
            int maxW = Math.min(screenW - SafsataStyle.dp(a, 32), SafsataStyle.dp(a, 390));
            w.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.dimAmount = dark ? 0.70f : 0.44f;
            attrs.windowAnimations = android.R.style.Animation_Dialog;
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setAttributes(attrs);
        }

        try {
            dialog.show();
        } catch (Throwable ignored) { }
    }

    private static int blendArgb(int from, int to, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - t;
        return Color.argb(
                Math.round(Color.alpha(from) * inv + Color.alpha(to) * t),
                Math.round(Color.red(from) * inv + Color.red(to) * t),
                Math.round(Color.green(from) * inv + Color.green(to) * t),
                Math.round(Color.blue(from) * inv + Color.blue(to) * t));
    }

    /** Dual-mode Obsidian & Gold / Ivory & Antique Gold sheet background with animated glow halo. */
    private static final class LuxurySheetDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private final float radius;
        private final boolean dark;
        private float glow;
        private float lastW = -1f;
        private float lastH = -1f;

        LuxurySheetDrawable(float radiusPx, boolean dark, float initialGlow) {
            this.radius = radiusPx;
            this.dark = dark;
            this.glow = initialGlow;
            border.setStyle(Paint.Style.STROKE);
            innerRim.setStyle(Paint.Style.STROKE);
        }

        void setGlowProgress(float g) {
            this.glow = Math.max(0f, Math.min(1f, g));
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width(), h = rect.height();
            if (w <= 0f || h <= 0f) return;
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                bg.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        dark
                                ? new int[]{0xFF171512, 0xFF0E0D0B, 0xFF070706}
                                : new int[]{0xFFFFFFFF, 0xFFFBF8F1, 0xFFF4EDE0},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                halo.setShader(new RadialGradient(
                        rect.centerX(), rect.top + h * 0.30f, Math.max(w * 0.65f, 1f),
                        dark
                                ? new int[]{0x48F0C649, 0x1AD9AD36, 0x00000000}
                                : new int[]{0x38D4A017, 0x12C69214, 0x00FFFFFF},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
                border.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        dark
                                ? new int[]{0xBBF8DB73, 0x66A87708, 0x99E6B630}
                                : new int[]{0xAAE6B630, 0x66B8860B, 0x99D4A017},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                innerRim.setColor(dark ? 0x20FFF2C2 : 0x66FFFFFF);
            }

            canvas.drawRoundRect(rect, radius, radius, bg);
            halo.setAlpha(Math.round(45 + 210 * glow));
            canvas.drawRoundRect(rect, radius, radius, halo);

            float sw = Math.max(1.4f, radius * 0.055f);
            border.setStrokeWidth(sw);
            float inset = sw * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, radius - inset), Math.max(0f, radius - inset), border);

            float innerInset = sw + 1.2f;
            innerRim.setStrokeWidth(1f);
            strokeRect.set(rect.left + innerInset, rect.top + innerInset, rect.right - innerInset, rect.bottom - innerInset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, radius - innerInset), Math.max(0f, radius - innerInset), innerRim);
        }

        @Override public void setAlpha(int alpha) { bg.setAlpha(alpha); border.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bg.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Sculpted gold Ghost emblem that smoothly illuminates when Ghost Mode is enabled. */
    private static final class GhostBadgeDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint aura = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ghost = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path;
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private final boolean dark;
        private float glow;
        private float lastW = -1f;

        GhostBadgeDrawable(boolean dark, float initialGlow) {
            this.dark = dark;
            this.glow = initialGlow;
            border.setStyle(Paint.Style.STROKE);
            ghost.setStyle(Paint.Style.STROKE);
            ghost.setStrokeWidth(2.15f);
            ghost.setStrokeCap(Paint.Cap.ROUND);
            ghost.setStrokeJoin(Paint.Join.ROUND);
            Path parsed = SvgPath.parse(GHOST_SVG);
            path = parsed == null ? new Path() : parsed;
        }

        void setGlowProgress(float g) {
            this.glow = Math.max(0f, Math.min(1f, g));
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width();
            if (w <= 0 || rect.height() <= 0) return;
            if (w != lastW) {
                lastW = w;
                bg.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        dark ? new int[]{0xFF201C15, 0xFF0D0B09} : new int[]{0xFFFFFFFF, 0xFFF1E8D5},
                        null, Shader.TileMode.CLAMP));
                aura.setShader(new RadialGradient(
                        rect.centerX(), rect.centerY(), Math.max(w * 0.65f, 1f),
                        dark
                                ? new int[]{0x58F0C649, 0x1CD9AD36, 0x00000000}
                                : new int[]{0x44D4A017, 0x14C69214, 0x00FFFFFF},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                border.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        dark ? new int[]{0xFFFFF0B8, 0xFFD9AD36} : new int[]{0xFFE6B630, 0xFFB8860B},
                        null, Shader.TileMode.CLAMP));
                ghost.setShader(new LinearGradient(
                        2f, 2f, 22f, 22f,
                        dark ? new int[]{0xFFFFF2C2, 0xFFF0C649} : new int[]{0xFFD4A017, 0xFF8C6200},
                        null, Shader.TileMode.CLAMP));
            }
            float rad = w * 0.28f;
            canvas.drawRoundRect(rect, rad, rad, bg);
            aura.setAlpha(Math.round(35 + 220 * glow));
            canvas.drawRoundRect(rect, rad, rad, aura);

            float sw = Math.max(1.4f, w * 0.036f);
            border.setStrokeWidth(sw);
            border.setAlpha(Math.round(135 + 120 * glow));
            float inset = sw * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, rad - inset), Math.max(0f, rad - inset), border);

            ghost.setAlpha(Math.round(160 + 95 * glow));
            float scale = Math.min(w, rect.height()) * 0.60f / 24f;
            canvas.save();
            canvas.translate(rect.centerX() - 12f * scale, rect.centerY() - 12f * scale);
            canvas.scale(scale, scale);
            canvas.drawPath(path, ghost);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { bg.setAlpha(alpha); border.setAlpha(alpha); ghost.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { ghost.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
