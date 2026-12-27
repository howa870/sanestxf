package venista.app.ui;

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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import venista.app.AppEnv;
import venista.app.features.Features;
import venista.app.ghost.GhostMode;

/**
 * Luxury dual-mode (Black & Gold / Ivory & Gold) Ghost Mode settings sheet launched from the
 * home quick menu. Exposes ONLY real, independent, locally persisted switches backed by actual
 * smali hooks in the patcher, and transparently marks server-controlled or unhooked items as
 * informational (no fake toggles, no HTTP requests, no cookie/session access).
 */
public final class GhostModeSheet {

    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean on); }

    private static final String GHOST_SVG =
            "M12 2.5C7.9 2.5 5 5.6 5 9.8V20.5L7.8 18.4L10.3 20.5L12 18.8L13.7 20.5L16.2 18.4L19 20.5V9.8C19 5.6 16.1 2.5 12 2.5Z"
                    + "M9.2 10.6A0.9 0.9 0 1 0 9.2 10.59Z M14.8 10.6A0.9 0.9 0 1 0 14.8 10.59Z";
    private static final String EYE_OFF_SVG =
            "M17.9 17.9A10 10 0 0 1 12 20C7 20 2.7 16.4 1 12A18.5 18.5 0 0 1 5.1 6.1"
                    + " M9.9 5.1A9.1 9.1 0 0 1 12 4C17 4 21.3 7.6 23 12A18.5 18.5 0 0 1 19.6 16.6"
                    + " M3 3L21 21";
    private static final String MSG_SVG =
            "M4 5.5A2 2 0 0 1 6 3.5H18A2 2 0 0 1 20 5.5V14.5A2 2 0 0 1 18 16.5H9L4 20.5V5.5Z";
    private static final String SHIELD_SVG =
            "M12 2.6L4.5 5.8V11.6C4.5 16.4 7.7 20.1 12 21.5C16.3 20.1 19.5 16.4 19.5 11.6V5.8L12 2.6Z"
                    + " M9.1 12.1L11.1 14.1L15.1 10.1";
    private static final String LOCK_SVG =
            "M6 10.5H18A1.5 1.5 0 0 1 19.5 12V19A1.5 1.5 0 0 1 18 20.5H6A1.5 1.5 0 0 1 4.5 19V12A1.5 1.5 0 0 1 6 10.5Z"
                    + " M8 10.5V7.5A4 4 0 0 1 16 7.5V10.5";
    private static final String INFO_SVG =
            "M12 21A9 9 0 1 0 12 3A9 9 0 1 0 12 21Z M12 16V12 M12 8.2H12.01";

    private GhostModeSheet() {}

    /** Returns true if at least one real Ghost Mode privacy switch is currently enabled. */
    public static boolean anyActive(Context ctx) {
        if (ctx == null) return false;
        try {
            if (AppEnv.isPatchApplied("ghost_stories") && GhostMode.isStoryGhost()) return true;
            if (AppEnv.isPatchApplied("privacy_hooks")
                    && (Features.get(ctx, Features.HIDE_SEEN) || Features.get(ctx, Features.HIDE_TYPING))) {
                return true;
            }
            if (AppEnv.isPatchApplied("screenshot_shield") && Features.get(ctx, Features.SCREENSHOT_SHIELD)) return true;
            if (AppEnv.isPatchApplied("view_once") && Features.get(ctx, Features.KEEP_VIEW_ONCE)) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    public static void show(final Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;

        final boolean dark = SafsataStyle.isDark(a);
        final boolean ar = SafsataStyle.isArabic();
        final boolean rtl = ar || SafsataStyle.isRtl(a);

        // Dual-mode INSTAVION palette (Obsidian & Gold in Dark, Ivory & Antique Gold in Light).
        final int cardBg = dark ? 0xFF0D0B08 : 0xFFFFFCF4;
        final int cardEndBg = dark ? 0xFF070605 : 0xFFF4ECDA;
        final int surfaceBg = dark ? 0xFF17130D : 0xFFFFFFFF;
        final int borderGold = dark ? 0x66E4BF5A : 0x55B88924;
        final int gold = dark ? 0xFFE8C458 : 0xFF9A6F14;
        final int goldSoft = dark ? 0x22D4AF37 : 0x18B88924;
        final int textPrimary = dark ? 0xFFF5EFE0 : 0xFF231C11;
        final int textSub = dark ? 0xFFB8AF9B : 0xFF5D503C;
        final int dividerColor = dark ? 0x24E4BF5A : 0x22A87E24;
        final int mutedBadgeBg = dark ? 0x1AFFFFFF : 0x10000000;
        final int mutedBadgeText = dark ? 0xFFB0A793 : 0xFF6B5F4C;
        final int switchOffTrack = dark ? 0xFF332E24 : 0xFFD9CFBB;
        final int switchOffThumb = dark ? 0xFFD2C8B4 : 0xFFFFFFFF;

        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout shell = new LinearLayout(a);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        GradientDrawable shellBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{cardBg, cardEndBg});
        shellBg.setCornerRadius(SafsataStyle.dpF(a, 24));
        shellBg.setStroke(SafsataStyle.strokePx(a), borderGold);
        shell.setBackground(shellBg);
        shell.setClipToOutline(true);

        final List<BoolGetter> trackedGetters = new ArrayList<>();
        final TextView[] countRef = new TextView[1];
        final Runnable updateCounter = () -> {
            if (countRef[0] == null) return;
            int total = trackedGetters.size();
            int active = 0;
            for (BoolGetter g : trackedGetters) {
                try { if (g.get()) active++; } catch (Throwable ignored) { }
            }
            if (total == 0) {
                countRef[0].setText(ar ? "لا توجد مفاتيح مفعّلة في هذا البناء" : "No active hooks in this build");
            } else {
                countRef[0].setText(ar
                        ? ("مفعّل الآن: " + active + " من " + total)
                        : ("Active: " + active + " of " + total));
            }
        };

        // ── Header ──────────────────────────────────────────────────────────────
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 12));

        ImageView emblem = new ImageView(a);
        emblem.setImageDrawable(new GhostBadgeDrawable(dark));
        header.addView(emblem, new LinearLayout.LayoutParams(SafsataStyle.dp(a, 42), SafsataStyle.dp(a, 42)));

        LinearLayout titleWrap = new LinearLayout(a);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams twlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        twlp.setMarginStart(SafsataStyle.dp(a, 12));
        twlp.setMarginEnd(SafsataStyle.dp(a, 8));
        titleWrap.setLayoutParams(twlp);

        TextView title = SafsataStyle.text(a, ar ? "وضع الشبح" : "Ghost Mode", 17.5f, gold, true);
        title.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        title.setSingleLine(true);
        titleWrap.addView(title);

        TextView subtitle = SafsataStyle.text(
                a,
                ar ? "تحكم مستقل بكل ميزة — يُحفظ محلياً على جهازك" : "Independent local switches saved on your device",
                11.5f, textSub, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = SafsataStyle.dp(a, 2);
        titleWrap.addView(subtitle, subLp);
        header.addView(titleWrap);

        ImageView closeBtn = new ImageView(a);
        closeBtn.setImageDrawable(Icons.backChevron(rtl, gold));
        int cp = SafsataStyle.dp(a, 9);
        closeBtn.setPadding(cp, cp, cp, cp);
        closeBtn.setContentDescription(ar ? "رجوع" : "Back");
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setCornerRadius(SafsataStyle.dpF(a, 12));
        closeBg.setColor(goldSoft);
        closeBg.setStroke(SafsataStyle.strokePx(a), borderGold);
        closeBtn.setBackground(SafsataStyle.ripple(a, closeBg, 12, dark));
        closeBtn.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            dialog.dismiss();
        });
        header.addView(closeBtn, new LinearLayout.LayoutParams(SafsataStyle.dp(a, 36), SafsataStyle.dp(a, 36)));
        shell.addView(header);

        // Live active count strip
        TextView counter = SafsataStyle.text(a, "", 11.5f, gold, true);
        counter.setPadding(SafsataStyle.dp(a, 16), 0, SafsataStyle.dp(a, 16), SafsataStyle.dp(a, 10));
        countRef[0] = counter;
        shell.addView(counter);

        // Gold hairline divider
        View topRule = new View(a);
        topRule.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                dark
                        ? new int[]{0x00D4AF37, 0x66E4BF5A, 0x00D4AF37}
                        : new int[]{0x00B88924, 0x55A87E24, 0x00B88924}));
        shell.addView(topRule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.hairlinePx(a)));

        // ── Scrollable Body ─────────────────────────────────────────────────────
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(SafsataStyle.dp(a, 14), SafsataStyle.dp(a, 12), SafsataStyle.dp(a, 14), SafsataStyle.dp(a, 14));

        // 1) Stories section
        body.addView(sectionHeader(a, ar ? "القصص (Stories)" : "STORIES", gold));
        LinearLayout storiesCard = sectionCard(a, surfaceBg, borderGold);

        boolean hasStoryPatch = AppEnv.isPatchApplied("ghost_stories");
        addToggleRow(
                a, storiesCard, dark, ar,
                EYE_OFF_SVG,
                ar ? "إخفاء مشاهدة القصص" : "Hide Story Seen",
                ar ? "يمنع تسجيل أو إرسال مشاهدة القصص (يشمل القصص المميزة التي تمر عبر نفس المسار)."
                        : "Prevents recording story views (including highlights routed through the same helper).",
                hasStoryPatch,
                () -> GhostMode.isStoryGhost(),
                on -> GhostMode.setStoryGhost(a, on),
                trackedGetters, updateCounter,
                gold, goldSoft, textPrimary, textSub, mutedBadgeBg, mutedBadgeText, switchOffTrack, switchOffThumb);

        storiesCard.addView(rowDivider(a, dividerColor));

        addInfoRow(
                a, storiesCard,
                INFO_SVG,
                ar ? "إخفاء مشاهدة القصص المميزة بشكل مستقل" : "Separate Highlights Seen toggle",
                ar ? "غير قابل للفصل حالياً: نسخة Instagram تستخدم نفس دالة media/seen/ بدون تمييز مستقل للهايلايت."
                        : "Cannot be separated yet: Instagram routes highlights through the same media/seen/ helper.",
                ar ? "مرتبط بالقصص" : "Via Stories",
                textPrimary, textSub, mutedBadgeBg, mutedBadgeText);
        body.addView(storiesCard);

        // 2) Direct Messages section
        body.addView(sectionHeader(a, ar ? "الرسائل (Direct)" : "MESSAGES", gold));
        LinearLayout dmCard = sectionCard(a, surfaceBg, borderGold);

        boolean hasPrivacyPatch = AppEnv.isPatchApplied("privacy_hooks");
        addToggleRow(
                a, dmCard, dark, ar,
                MSG_SVG,
                ar ? "إخفاء علامة قراءة الرسائل (Seen)" : "Hide Read Receipts (Seen)",
                ar ? "يوقف إرسال mark_thread_seen عند فتح المحادثة حتى لا تظهر علامة القراءة للطرف الآخر."
                        : "Blocks mark_thread_seen when opening a chat so Seen is not sent.",
                hasPrivacyPatch,
                () -> Features.get(a, Features.HIDE_SEEN),
                on -> Features.set(a, Features.HIDE_SEEN, on),
                trackedGetters, updateCounter,
                gold, goldSoft, textPrimary, textSub, mutedBadgeBg, mutedBadgeText, switchOffTrack, switchOffThumb);

        dmCard.addView(rowDivider(a, dividerColor));

        addToggleRow(
                a, dmCard, dark, ar,
                GHOST_SVG,
                ar ? "إخفاء مؤشر الكتابة (Typing)" : "Hide Typing Indicator",
                ar ? "يوقف إرسال إشارة indicate_activity حتى لا يظهر للطرف الآخر أنك تكتب الآن."
                        : "Blocks indicate_activity so the other person does not see Typing.",
                hasPrivacyPatch,
                () -> Features.get(a, Features.HIDE_TYPING),
                on -> Features.set(a, Features.HIDE_TYPING, on),
                trackedGetters, updateCounter,
                gold, goldSoft, textPrimary, textSub, mutedBadgeBg, mutedBadgeText, switchOffTrack, switchOffThumb);

        dmCard.addView(rowDivider(a, dividerColor));

        addInfoRow(
                a, dmCard,
                INFO_SVG,
                ar ? "إخفاء قراءة الرسائل الصوتية" : "Hide Voice Note Played Status",
                ar ? "غير مدعوم حالياً: لا يوجد ربط (Hook) مخصص لحالة تشغيل الرسائل الصوتية في الباتشر."
                        : "Not supported yet: no patcher hook targets voice-note played reporting.",
                ar ? "غير مدعوم" : "Unsupported",
                textPrimary, textSub, mutedBadgeBg, mutedBadgeText);
        body.addView(dmCard);

        // 3) Extra verified interaction & privacy hooks
        body.addView(sectionHeader(a, ar ? "التفاعل والحماية" : "INTERACTION & PRIVACY", gold));
        LinearLayout extraCard = sectionCard(a, surfaceBg, borderGold);

        boolean hasShieldPatch = AppEnv.isPatchApplied("screenshot_shield");
        addToggleRow(
                a, extraCard, dark, ar,
                SHIELD_SVG,
                ar ? "إخفاء تنبيه لقطة الشاشة" : "Hide Screenshot Alerts",
                ar ? "يمنع إرسال إشعار للطرف الآخر عند التقاط صورة شاشة داخل المحادثة أو الصور المؤقتة."
                        : "Silences screenshot detectors so alerts are not sent to the other person.",
                hasShieldPatch,
                () -> Features.get(a, Features.SCREENSHOT_SHIELD),
                on -> Features.set(a, Features.SCREENSHOT_SHIELD, on),
                trackedGetters, updateCounter,
                gold, goldSoft, textPrimary, textSub, mutedBadgeBg, mutedBadgeText, switchOffTrack, switchOffThumb);

        extraCard.addView(rowDivider(a, dividerColor));

        boolean hasViewOncePatch = AppEnv.isPatchApplied("view_once");
        addToggleRow(
                a, extraCard, dark, ar,
                LOCK_SVG,
                ar ? "إبقاء وسائط «المشاهدة مرة واحدة»" : "Keep View-Once Media",
                ar ? "يجعل الصور والفيديوهات والرسائل الصوتية المؤقتة قابلة لإعادة الفتح دون استهلاكها."
                        : "Keeps view-once photos, videos, and voice notes replayable.",
                hasViewOncePatch,
                () -> Features.get(a, Features.KEEP_VIEW_ONCE),
                on -> Features.set(a, Features.KEEP_VIEW_ONCE, on),
                trackedGetters, updateCounter,
                gold, goldSoft, textPrimary, textSub, mutedBadgeBg, mutedBadgeText, switchOffTrack, switchOffThumb);

        extraCard.addView(rowDivider(a, dividerColor));

        addInfoRow(
                a, extraCard,
                INFO_SVG,
                ar ? "إخفاء مشاهدة البث المباشر" : "Hide Live Stream Viewer",
                ar ? "غير مدعوم حالياً: حضور البث المباشر يُدار عبر خوادم Instagram ولا يوجد له ربط في الباتشر."
                        : "Not supported yet: live viewer presence is server-managed with no hook in this patcher.",
                ar ? "غير مدعوم" : "Unsupported",
                textPrimary, textSub, mutedBadgeBg, mutedBadgeText);
        body.addView(extraCard);

        // 4) Activity & Presence (server-controlled)
        body.addView(sectionHeader(a, ar ? "النشاط والحضور" : "ACTIVITY & PRESENCE", gold));
        LinearLayout presenceCard = sectionCard(a, surfaceBg, borderGold);
        addInfoRow(
                a, presenceCard,
                INFO_SVG,
                ar ? "إخفاء حالة النشاط وآخر ظهور" : "Activity Status & Last Seen",
                ar ? "تتحكم بها خوادم Instagram مباشرةً — ويمكن إيقافها رسمياً من إعدادات Instagram ← حالة النشاط."
                        : "Server-controlled by Instagram — disable natively in Instagram Settings → Activity Status.",
                ar ? "إعداد أصلي" : "Server / Native",
                textPrimary, textSub, mutedBadgeBg, mutedBadgeText);
        body.addView(presenceCard);

        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        shell.addView(scroll, scrollLp);

        // ── Bottom Back Button ──────────────────────────────────────────────────
        View bottomRule = new View(a);
        bottomRule.setBackgroundColor(dividerColor);
        shell.addView(bottomRule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.hairlinePx(a)));

        LinearLayout footer = new LinearLayout(a);
        footer.setPadding(SafsataStyle.dp(a, 14), SafsataStyle.dp(a, 10), SafsataStyle.dp(a, 14), SafsataStyle.dp(a, 12));
        TextView backBtn = SafsataStyle.text(a, ar ? "رجوع إلى القائمة السابقة" : "Back to menu", 13.5f, gold, true);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        backBtn.setMinimumHeight(SafsataStyle.dp(a, 42));
        GradientDrawable backBg = new GradientDrawable();
        backBg.setCornerRadius(SafsataStyle.dpF(a, 14));
        backBg.setColor(goldSoft);
        backBg.setStroke(SafsataStyle.strokePx(a), borderGold);
        backBtn.setBackground(SafsataStyle.ripple(a, backBg, 14, dark));
        backBtn.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            dialog.dismiss();
        });
        footer.addView(backBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.dp(a, 42)));
        shell.addView(footer);

        updateCounter.run();

        dialog.setContentView(shell);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = a.getResources().getDisplayMetrics().widthPixels;
            int screenH = a.getResources().getDisplayMetrics().heightPixels;
            int maxW = Math.min(screenW - SafsataStyle.dp(a, 24), SafsataStyle.dp(a, 460));
            int maxH = Math.round(screenH * 0.84f);
            w.setLayout(maxW, maxH);
            w.setGravity(Gravity.CENTER);
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.dimAmount = dark ? 0.68f : 0.45f;
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setAttributes(attrs);
        }

        try {
            dialog.show();
        } catch (Throwable ignored) { }
    }

    private static TextView sectionHeader(Context ctx, String text, int color) {
        TextView tv = SafsataStyle.text(ctx, text, 11.5f, color, true);
        tv.setLetterSpacing(0.04f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = SafsataStyle.dp(ctx, 10);
        lp.bottomMargin = SafsataStyle.dp(ctx, 6);
        lp.setMarginStart(SafsataStyle.dp(ctx, 6));
        lp.setMarginEnd(SafsataStyle.dp(ctx, 6));
        tv.setLayoutParams(lp);
        return tv;
    }

    private static LinearLayout sectionCard(Context ctx, int fill, int stroke) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(SafsataStyle.dpF(ctx, 16));
        bg.setColor(fill);
        bg.setStroke(SafsataStyle.strokePx(ctx), stroke);
        card.setBackground(bg);
        card.setClipToOutline(true);
        return card;
    }

    private static View rowDivider(Context ctx, int color) {
        View v = new View(ctx);
        v.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.hairlinePx(ctx));
        lp.setMarginStart(SafsataStyle.dp(ctx, 50));
        lp.setMarginEnd(SafsataStyle.dp(ctx, 12));
        v.setLayoutParams(lp);
        return v;
    }

    private static void addToggleRow(
            final Context ctx,
            LinearLayout parent,
            boolean dark,
            final boolean ar,
            String svgIcon,
            String titleText,
            String descText,
            boolean patchApplied,
            final BoolGetter getter,
            final BoolSetter setter,
            List<BoolGetter> trackedGetters,
            final Runnable onStateChanged,
            final int gold,
            int goldSoft,
            int textPrimary,
            final int textSub,
            int mutedBadgeBg,
            int mutedBadgeText,
            int switchOffTrack,
            int switchOffThumb) {

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(SafsataStyle.dp(ctx, 12), SafsataStyle.dp(ctx, 12), SafsataStyle.dp(ctx, 12), SafsataStyle.dp(ctx, 12));
        row.setBackground(SafsataStyle.ripple(
                ctx,
                new ColorDrawable(Color.TRANSPARENT),
                12,
                dark));
        if (!patchApplied) {
            row.setAlpha(0.62f);
        }

        ImageView iconView = new ImageView(ctx);
        iconView.setImageDrawable(new IconTileDrawable(svgIcon, patchApplied ? gold : textSub, patchApplied ? goldSoft : mutedBadgeBg));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(SafsataStyle.dp(ctx, 32), SafsataStyle.dp(ctx, 32));
        ilp.setMarginEnd(SafsataStyle.dp(ctx, 10));
        row.addView(iconView, ilp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginEnd(SafsataStyle.dp(ctx, 8));
        textCol.setLayoutParams(tlp);

        TextView title = SafsataStyle.text(ctx, titleText, 13.5f, textPrimary, true);
        textCol.addView(title);

        TextView desc = SafsataStyle.text(ctx, descText, 11f, textSub, false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = SafsataStyle.dp(ctx, 2);
        textCol.addView(desc, dlp);

        final TextView stateLabel = SafsataStyle.text(ctx, "", 10.5f, textSub, true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = SafsataStyle.dp(ctx, 4);
        textCol.addView(stateLabel, slp);

        row.addView(textCol);

        final Switch sw = new Switch(ctx);
        sw.setSaveEnabled(false);
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] states = new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{-android.R.attr.state_checked}
            };
            sw.setThumbTintList(new ColorStateList(states, new int[]{dark ? 0xFF1A140B : Color.WHITE, switchOffThumb}));
            sw.setTrackTintList(new ColorStateList(states, new int[]{gold, switchOffTrack}));
        }

        if (patchApplied) {
            trackedGetters.add(getter);
            boolean initial = false;
            try { initial = getter.get(); } catch (Throwable ignored) { }
            sw.setChecked(initial);
            paintStateLabel(stateLabel, initial, ar, gold, textSub);

            sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
                try { setter.set(isChecked); } catch (Throwable ignored) { }
                paintStateLabel(stateLabel, isChecked, ar, gold, textSub);
                onStateChanged.run();
            });
            row.setOnClickListener(v -> {
                SafsataStyle.applyTapFeedback(v);
                sw.setChecked(!sw.isChecked());
            });
        } else {
            sw.setChecked(false);
            sw.setEnabled(false);
            stateLabel.setText(ar ? "○ غير مثبّت في هذا البناء" : "○ Patch not installed in this build");
            stateLabel.setTextColor(mutedBadgeText);
        }

        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row);
    }

    private static void paintStateLabel(TextView tv, boolean on, boolean ar, int gold, int sub) {
        if (on) {
            tv.setText(ar ? "● مفعّل" : "● ON");
            tv.setTextColor(gold);
        } else {
            tv.setText(ar ? "○ متوقف" : "○ OFF");
            tv.setTextColor(sub);
        }
    }

    private static void addInfoRow(
            Context ctx,
            LinearLayout parent,
            String svgIcon,
            String titleText,
            String descText,
            String badgeText,
            int textPrimary,
            int textSub,
            int badgeBg,
            int badgeTextColor) {

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(SafsataStyle.dp(ctx, 12), SafsataStyle.dp(ctx, 11), SafsataStyle.dp(ctx, 12), SafsataStyle.dp(ctx, 11));
        row.setAlpha(0.86f);

        ImageView iconView = new ImageView(ctx);
        iconView.setImageDrawable(new IconTileDrawable(svgIcon, badgeTextColor, badgeBg));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(SafsataStyle.dp(ctx, 32), SafsataStyle.dp(ctx, 32));
        ilp.setMarginEnd(SafsataStyle.dp(ctx, 10));
        row.addView(iconView, ilp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginEnd(SafsataStyle.dp(ctx, 8));
        textCol.setLayoutParams(tlp);

        TextView title = SafsataStyle.text(ctx, titleText, 13f, textPrimary, true);
        textCol.addView(title);

        TextView desc = SafsataStyle.text(ctx, descText, 11f, textSub, false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = SafsataStyle.dp(ctx, 2);
        textCol.addView(desc, dlp);
        row.addView(textCol);

        TextView badge = SafsataStyle.text(ctx, badgeText, 10f, badgeTextColor, true);
        badge.setPadding(SafsataStyle.dp(ctx, 8), SafsataStyle.dp(ctx, 4), SafsataStyle.dp(ctx, 8), SafsataStyle.dp(ctx, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(SafsataStyle.dpF(ctx, 8));
        bg.setColor(badgeBg);
        badge.setBackground(bg);
        row.addView(badge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        parent.addView(row);
    }

    private static final class IconTileDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path;
        private final RectF rect = new RectF();

        IconTileDrawable(String svg, int fg, int bgColor) {
            bg.setColor(bgColor);
            stroke.setColor(fg);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(1.85f);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            Path parsed = SvgPath.parse(svg);
            path = parsed == null ? new Path() : parsed;
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            if (rect.width() <= 0 || rect.height() <= 0) return;
            float rad = rect.width() * 0.28f;
            canvas.drawRoundRect(rect, rad, rad, bg);
            float scale = Math.min(rect.width(), rect.height()) * 0.56f / 24f;
            canvas.save();
            canvas.translate(rect.centerX() - 12f * scale, rect.centerY() - 12f * scale);
            canvas.scale(scale, scale);
            canvas.drawPath(path, stroke);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { bg.setAlpha(alpha); stroke.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class GhostBadgeDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ghost = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path;
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private final boolean dark;
        private float lastW = -1f;

        GhostBadgeDrawable(boolean dark) {
            this.dark = dark;
            border.setStyle(Paint.Style.STROKE);
            ghost.setStyle(Paint.Style.STROKE);
            ghost.setStrokeWidth(2.1f);
            ghost.setStrokeCap(Paint.Cap.ROUND);
            ghost.setStrokeJoin(Paint.Join.ROUND);
            Path parsed = SvgPath.parse(GHOST_SVG);
            path = parsed == null ? new Path() : parsed;
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width();
            if (w <= 0 || rect.height() <= 0) return;
            if (w != lastW) {
                lastW = w;
                bg.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        dark ? new int[]{0xFF1A150D, 0xFF0A0806} : new int[]{0xFFFFFDF6, 0xFFEDE2CA},
                        null, Shader.TileMode.CLAMP));
                border.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        dark ? new int[]{0xFFFFEBA8, 0xFFC6972C} : new int[]{0xFFD4AA42, 0xFF9A6F14},
                        null, Shader.TileMode.CLAMP));
                ghost.setShader(new LinearGradient(
                        2f, 2f, 22f, 22f,
                        dark ? new int[]{0xFFFFF0B8, 0xFFD4AF37} : new int[]{0xFFBA871C, 0xFF7D580B},
                        null, Shader.TileMode.CLAMP));
            }
            float rad = w * 0.28f;
            canvas.drawRoundRect(rect, rad, rad, bg);
            float sw = Math.max(1.3f, w * 0.036f);
            border.setStrokeWidth(sw);
            float inset = sw * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, rad - inset), Math.max(0f, rad - inset), border);

            float scale = Math.min(w, rect.height()) * 0.62f / 24f;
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
