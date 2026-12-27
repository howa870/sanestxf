package venista.app.activity.about;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

import venista.app.AppEnv;
import venista.app.R;
import venista.app.ui.Icons;
import venista.app.ui.InstagramChromeLayout;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * INSTAVION About screen — luxury Obsidian Black &amp; Gold (Dark) / Warm Ivory &amp; Antique Gold
 * (Light), synced automatically with Instagram's active theme. Preserves exact social destinations
 * (Telegram @llllllz0 via Vt.g(0), Instagram @_eufx via Vt.g(1)) and displays the golden V emblem,
 * metallic-gold INSTAVION wordmark, version info, and the Quranic verse.
 */
public class ifl_a_about extends Activity {
    private boolean dark;
    private SafsataStyle.Palette p;
    private boolean ar;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(b);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            buildUi();
        }
    }

    private void buildUi() {
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        ar = isArabic();
        SafsataStyle.applySystemBars(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(p.bg);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(col, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(24));

        col.addView(topBar());
        col.addView(heroCard(), matchWrap(4, 0));
        col.addView(verseCard(), matchWrap(14, 0));

        LinearLayout linksLabel = new LinearLayout(this);
        linksLabel.setOrientation(LinearLayout.VERTICAL);
        linksLabel.setPadding(0, dp(16), 0, 0);
        TextView findLabel = SafsataStyle.text(this, Txt.s(R.string.ifl_about_find), 11.5f, p.accent, true);
        findLabel.setPadding(dp(6), 0, dp(6), dp(8));
        if (Build.VERSION.SDK_INT >= 21) findLabel.setLetterSpacing(0.05f);
        linksLabel.addView(findLabel);
        col.addView(linksLabel);

        LinearLayout linksCard = SafsataStyle.card(this, dark);
        if (Build.VERSION.SDK_INT >= 21) linksCard.setElevation(dp(dark ? 1 : 2));
        linksCard.addView(socialRow(
                telegramIcon(),
                ar ? "قناة Telegram الرسمية" : "Official Telegram",
                "@llllllz0",
                ar ? "انضمام" : "Join",
                true,
                this::openTelegram));
        linksCard.addView(SafsataStyle.divider(this, dark, 64));
        linksCard.addView(socialRow(
                instaIcon(),
                "Instagram",
                "@_eufx",
                ar ? "متابعة" : "Follow",
                false,
                this::openInstagram));
        col.addView(linksCard, matchWrap(0, 0));

        sv.addView(col, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
    }

    private View topBar() {
        return SafsataStyle.header(this, Txt.s(R.string.ifl_about_title), null, dark);
    }

    /** Centered luxury golden identity card matching MenuView's approved INSTAVION header card. */
    private View heroCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(22), dp(26), dp(22), dp(24));
        card.setBackground(new LuxuryGoldCardDrawable(dp(22), dark));
        if (Build.VERSION.SDK_INT >= 21) {
            card.setClipToOutline(true);
            card.setElevation(dp(dark ? 2 : 5));
        }

        // Sculpted metallic-gold V emblem (unified with top-bar badge and settings card).
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(InstagramChromeLayout.makeLogoBadge(this, dark));
        logo.setContentDescription("INSTAVION");
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(72), dp(72));
        llp.bottomMargin = dp(14);
        card.addView(logo, llp);

        // Metallic-gold serif INSTAVION wordmark.
        final TextView name = SafsataStyle.text(this, "INSTAVION", 24f, p.accent, true);
        name.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        if (Build.VERSION.SDK_INT >= 21) name.setLetterSpacing(0.11f);
        name.setGravity(Gravity.CENTER);
        name.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        name.setTextDirection(View.TEXT_DIRECTION_LTR);
        name.setShadowLayer(
                dp(dark ? 6 : 2),
                0f,
                dark ? dp(1) : 1f,
                dark ? 0x66000000 : 0x268A6212);
        name.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                applyTitleGoldShader(name);
            }
        });
        card.addView(name);

        // Clean formatted version badge.
        String verText = versionLabel();
        if (!verText.isEmpty()) {
            TextView ver = SafsataStyle.text(this, verText, 11.5f, dark ? 0xFFC8BFA8 : 0xFF524634, false);
            ver.setTextDirection(View.TEXT_DIRECTION_LTR);
            ver.setGravity(Gravity.CENTER);
            ver.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            if (Build.VERSION.SDK_INT >= 21) ver.setLetterSpacing(0.03f);
            int dotIdx = verText.indexOf('•');
            if (dotIdx >= 0) {
                SpannableString span = new SpannableString(verText);
                span.setSpan(new ForegroundColorSpan(dark ? 0xFFD9B450 : 0xFF9E741B),
                        dotIdx, dotIdx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ver.setText(span);
            }
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.topMargin = dp(8);
            ver.setPadding(dp(12), dp(5), dp(12), dp(5));
            ver.setBackground(SafsataStyle.roundedBg(
                    dark ? 0x1AD4AF37 : 0x14B88924,
                    dp(99),
                    dark ? 0x40D4AF37 : 0x33A87E24,
                    SafsataStyle.hairlinePx(this)));
            card.addView(ver, vlp);
        }

        return card;
    }

    /** Calm luxury centered Quranic verse card with delicate gold hairlines. */
    private View verseCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setBackground(SafsataStyle.roundedBg(
                p.card,
                dp(SafsataStyle.R_CARD),
                dark ? 0x48D4AF37 : 0x3EB88924,
                SafsataStyle.strokePx(this)));
        if (Build.VERSION.SDK_INT >= 21) {
            card.setElevation(dp(dark ? 1 : 2));
        }

        card.addView(goldRule(), ruleParams(0, 12));

        TextView verse = SafsataStyle.text(this, "﴿هَٰذَا مِن فَضْلِ رَبِّي﴾", 21f, p.accent, true);
        verse.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        verse.setTextDirection(View.TEXT_DIRECTION_RTL);
        verse.setGravity(Gravity.CENTER);
        verse.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        verse.setLineSpacing(dp(4), 1.15f);
        verse.setShadowLayer(
                dark ? dp(4) : 0f,
                0f,
                dark ? 1f : 0f,
                dark ? 0x55000000 : Color.TRANSPARENT);
        card.addView(verse);

        TextView ref = SafsataStyle.text(this, "سورة النمل – الآية 40", 12f, p.sub, false);
        ref.setTextDirection(View.TEXT_DIRECTION_RTL);
        ref.setGravity(Gravity.CENTER);
        ref.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams refLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        refLp.topMargin = dp(8);
        card.addView(ref, refLp);

        card.addView(goldRule(), ruleParams(12, 0));
        return card;
    }

    private View goldRule() {
        View line = new View(this);
        line.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                dark
                        ? new int[]{0x00D4AF37, 0x88E8C458, 0x00D4AF37}
                        : new int[]{0x00B88924, 0x779A6F14, 0x00B88924}));
        return line;
    }

    private LinearLayout.LayoutParams ruleParams(float topDp, float bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(110), SafsataStyle.hairlinePx(this));
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private void applyTitleGoldShader(TextView titleView) {
        if (titleView == null) return;
        int w = titleView.getWidth();
        int h = titleView.getHeight();
        if (w <= 0 || h <= 0) return;
        CharSequence cs = titleView.getText();
        float textW = cs == null ? w : Math.max(1f, titleView.getPaint().measureText(cs, 0, cs.length()));
        int[] colors = dark
                ? new int[]{0xFFFFF0B8, 0xFFE8C458, 0xFFC29327, 0xFFF2D478}
                : new int[]{0xFFBA871C, 0xFF835A09, 0xFF9F7113, 0xFFB88820};
        float[] stops = new float[]{0f, 0.38f, 0.72f, 1f};
        LinearGradient shader = new LinearGradient(0f, 0f, textW, h, colors, stops, Shader.TileMode.CLAMP);
        titleView.getPaint().setShader(shader);
        titleView.invalidate();
    }

    private View socialRow(Drawable icon, String title, String handle, String actionLabel, boolean primaryAction, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        row.setMinimumHeight(dp(64));
        row.setBackground(SafsataStyle.ripple(this, null, 0, dark));
        SafsataStyle.applyPressScale(row);

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        row.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.setMarginStart(dp(12));
        mlp.setMarginEnd(dp(10));
        meta.setLayoutParams(mlp);

        TextView tvTitle = SafsataStyle.text(this, title, 14.5f, p.text, true);
        meta.addView(tvTitle);

        TextView tvHandle = SafsataStyle.text(this, handle, 12f, p.sub, false);
        tvHandle.setTextDirection(View.TEXT_DIRECTION_LTR);
        tvHandle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(2);
        meta.addView(tvHandle, hlp);
        row.addView(meta);

        int btnTextColor = primaryAction ? (dark ? 0xFF1A140B : Color.WHITE) : p.accent;
        TextView btn = SafsataStyle.text(this, actionLabel, 12f, btnTextColor, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(13), dp(7), dp(13), dp(7));
        if (primaryAction) {
            btn.setBackground(SafsataStyle.roundedBg(p.accent, dp(10), 0, 0));
        } else {
            btn.setBackground(SafsataStyle.roundedBg(
                    p.accentSoft,
                    dp(10),
                    SafsataStyle.withAlpha(p.accent, dark ? 0x55 : 0x35),
                    SafsataStyle.hairlinePx(this)));
        }
        row.addView(btn);

        row.setOnClickListener(v -> {
            Icons.pop(iv);
            onClick.run();
        });
        return row;
    }

    private String versionLabel() {
        String ifl = AppEnv.IFL_VERSION == null ? "" : AppEnv.IFL_VERSION.trim();
        String ig = AppEnv.IG_VERSION == null ? "" : AppEnv.IG_VERSION.trim();
        boolean validIfl = !ifl.isEmpty() && !ifl.contains("_iflver_");
        boolean validIg = !ig.isEmpty() && !ig.contains("_igver_");
        if (validIfl && validIg) return "v" + ifl + "  •  Instagram " + ig;
        if (validIfl) return "v" + ifl;
        if (validIg) return "Instagram " + ig;
        return "";
    }

    private boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void openExternal(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) { }
    }

    /** Opens the Telegram channel directly in Telegram when installed, else via Vt.g(0). */
    private void openTelegram() {
        try {
            Intent tg = new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=llllllz0"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (tg.resolveActivity(getPackageManager()) != null) {
                startActivity(tg);
                return;
            }
        } catch (Throwable ignored) { }
        openExternal(venista.app.sec.Vt.g(0));
    }

    /** Opens the Instagram profile directly via Vt.g(1) (strips query only for username fallback). */
    private void openInstagram() {
        String url = venista.app.sec.Vt.g(1);
        String pkg = getPackageName();
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) { }
        try {
            String path = url;
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            String user = path.substring(path.lastIndexOf('/') + 1);
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("instagram://user?username=" + user))
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) { }
        openExternal(url);
    }

    /** Luxury gold-framed Telegram paper-plane icon matching INSTAVION identity. */
    private Drawable telegramIcon() {
        return new Drawable() {
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path plane = new Path();
            private final Path wing = new Path();
            private float lastSize = -1f;

            {
                border.setStyle(Paint.Style.STROKE);
            }

            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h), cx = w / 2f, cy = h / 2f, r = s / 2f;
                if (s <= 0) return;
                if (s != lastSize) {
                    lastSize = s;
                    bg.setShader(new LinearGradient(0, 0, w, h,
                            dark ? new int[]{0xFF231D12, 0xFF0E0C08} : new int[]{0xFFFFFCF3, 0xFFEDE1C5},
                            null, Shader.TileMode.CLAMP));
                    border.setColor(dark ? 0x80E8C458 : 0x66B88924);
                    border.setStrokeWidth(Math.max(1f, s * 0.038f));
                    fg.setColor(dark ? 0xFFE8C458 : 0xFF9A6F14);
                    shadow.setColor(dark ? 0x44000000 : 0x227A5810);
                    plane.reset();
                    float R = s * 0.75f, T = s * 0.30f;
                    plane.moveTo(R, T);
                    plane.lineTo(s * 0.22f, s * 0.51f);
                    plane.lineTo(s * 0.39f, s * 0.58f);
                    plane.lineTo(s * 0.41f, s * 0.73f);
                    plane.lineTo(s * 0.50f, s * 0.64f);
                    plane.lineTo(s * 0.65f, s * 0.74f);
                    plane.close();
                    wing.reset();
                    wing.moveTo(R, T);
                    wing.lineTo(s * 0.39f, s * 0.58f);
                    wing.lineTo(s * 0.50f, s * 0.64f);
                    wing.close();
                }
                float rad = r - border.getStrokeWidth() * 0.5f;
                c.drawCircle(cx, cy, rad, bg);
                c.drawCircle(cx, cy, rad, border);
                c.drawPath(plane, fg);
                c.drawPath(wing, shadow);
            }

            @Override public void setAlpha(int a) { bg.setAlpha(a); border.setAlpha(a); fg.setAlpha(a); shadow.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter cf) { fg.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /** Luxury gold-framed Instagram mark matching INSTAVION identity. */
    private Drawable instaIcon() {
        return new Drawable() {
            final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF outer = new RectF();
            final RectF inner = new RectF();
            {
                border.setStyle(Paint.Style.STROKE);
                stroke.setStyle(Paint.Style.STROKE);
            }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h);
                if (s <= 0f) return;
                bg.setShader(new LinearGradient(0, 0, w, h,
                        dark ? new int[]{0xFF1F1A11, 0xFF0E0C08} : new int[]{0xFFFFFCF3, 0xFFEDE1C5},
                        null, Shader.TileMode.CLAMP));
                border.setColor(dark ? 0x77E8C458 : 0x66B88924);
                border.setStrokeWidth(Math.max(1f, s * 0.038f));
                int fg = dark ? 0xFFE8C458 : 0xFF9A6F14;
                stroke.setColor(fg);
                dot.setColor(fg);
                float pad = s * 0.04f;
                outer.set(pad, pad, w - pad, h - pad);
                c.drawRoundRect(outer, s * 0.28f, s * 0.28f, bg);
                c.drawRoundRect(outer, s * 0.28f, s * 0.28f, border);
                stroke.setStrokeWidth(s * 0.068f);
                inner.set(w * 0.26f, h * 0.26f, w * 0.74f, h * 0.74f);
                c.drawRoundRect(inner, s * 0.15f, s * 0.15f, stroke);
                c.drawCircle(w / 2f, h / 2f, s * 0.135f, stroke);
                c.drawCircle(w * 0.68f, h * 0.32f, s * 0.042f, dot);
            }
            @Override public void setAlpha(int a) { bg.setAlpha(a); border.setAlpha(a); stroke.setAlpha(a); dot.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /** Dual-mode luxury obsidian-gold / ivory-gold card drawable matching MenuView. */
    private static final class LuxuryGoldCardDrawable extends Drawable {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint topSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private final float radius;
        private final boolean isDark;
        private float lastW = -1f;
        private float lastH = -1f;

        LuxuryGoldCardDrawable(float radiusPx, boolean dark) {
            this.radius = radiusPx;
            this.isDark = dark;
            borderPaint.setStyle(Paint.Style.STROKE);
            innerBorderPaint.setStyle(Paint.Style.STROKE);
        }

        private void ensureShaders(RectF r) {
            float w = r.width();
            float h = r.height();
            if (w == lastW && h == lastH) return;
            lastW = w;
            lastH = h;
            if (isDark) {
                bgPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFF15120C, 0xFF0A0907, 0xFF050504},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                glowPaint.setShader(new RadialGradient(
                        r.centerX(), r.top + h * 0.34f,
                        Math.max(w * 0.65f, 1f),
                        new int[]{0x2ED4AF37, 0x0EC9A227, 0x00000000},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP));
                topSheenPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.top,
                        new int[]{0x00FFF0B8, 0x45E8C458, 0x00FFF0B8},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0x99F3D37A, 0x558F6A1A, 0x80CFA53B},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                innerBorderPaint.setColor(0x18FFF0B8);
            } else {
                bgPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFFFFDF7, 0xFFFAF3E4, 0xFFF2E7D0},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                glowPaint.setShader(new RadialGradient(
                        r.centerX(), r.top + h * 0.34f,
                        Math.max(w * 0.65f, 1f),
                        new int[]{0x28C99E32, 0x0CB88924, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                topSheenPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.top,
                        new int[]{0x00FFFFFF, 0xB8FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0x99D4AA42, 0x669E741B, 0x8CC59A34},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                innerBorderPaint.setColor(0x45FFFFFF);
            }
        }

        @Override public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            if (rect.width() <= 0 || rect.height() <= 0) return;
            ensureShaders(rect);
            canvas.drawRoundRect(rect, radius, radius, bgPaint);
            canvas.drawRoundRect(rect, radius, radius, glowPaint);

            float sheenH = Math.max(2f, rect.height() * 0.02f);
            float sheenPad = Math.min(radius * 0.7f, rect.width() * 0.18f);
            canvas.drawRect(rect.left + sheenPad, rect.top + 1f, rect.right - sheenPad, rect.top + 1f + sheenH, topSheenPaint);

            float sw = Math.max(1.5f, radius * 0.06f);
            borderPaint.setStrokeWidth(sw);
            float inset = sw * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, radius - inset), Math.max(0f, radius - inset), borderPaint);

            float innerInset = sw + 1.2f;
            innerBorderPaint.setStrokeWidth(1f);
            strokeRect.set(rect.left + innerInset, rect.top + innerInset, rect.right - innerInset, rect.bottom - innerInset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, radius - innerInset), Math.max(0f, radius - innerInset), innerBorderPaint);
        }

        @Override public void setAlpha(int alpha) {
            bgPaint.setAlpha(alpha);
            glowPaint.setAlpha(alpha);
            topSheenPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            innerBorderPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            bgPaint.setColorFilter(cf);
            borderPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private LinearLayout.LayoutParams matchWrap(float topDp, float bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
