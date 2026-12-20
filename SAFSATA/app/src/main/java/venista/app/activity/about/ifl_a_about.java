package venista.app.activity.about;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import venista.app.R;
import venista.app.ui.Txt;

/** Venista's About page — clean and minimal: the app, and where to find it. */
public class ifl_a_about extends Activity {
    private static final int BG = 0xFF000000, CARD = 0xFF1C1C1E, LABEL = 0xFF98989F;

    @Override protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(16), dp(20), dp(16), dp(28));
        sv.addView(col);
        setContentView(sv);

        col.addView(hero());
        col.addView(telegramCard());
        col.addView(instagramCard());

        TextView salawat = text("اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَآلِ مُحَمَّد", 16, 0xFFC4B5FD, true);
        salawat.setGravity(Gravity.CENTER);
        salawat.setPadding(0, dp(24), 0, dp(6));
        try {
            Typeface mapped = venista.app.font.FontManager.map(salawat.getTypeface());
            if (mapped != null) salawat.setTypeface(mapped);
        } catch (Throwable ignored) { }
        col.addView(salawat);

        TextView heart = text("❤", 20, 0xFFE1306C, false);
        heart.setGravity(Gravity.CENTER);
        heart.setPadding(0, 0, 0, dp(10));
        col.addView(heart);
    }

    /** Tidy banner: the real app icon, the name, a one-line tagline — nothing else. */
    private View hero() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(22), dp(36), dp(22), dp(32));
        content.setBackground(new venista.app.ui.GradientHeaderDrawable(dp(28)));
        content.setClipToOutline(true);

        ImageView logo = new ImageView(this);
        try { logo.setImageDrawable(getDrawable(R.mipmap.ifl_ic_launcher_round)); } catch (Throwable ignored) { }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(84), dp(84));
        lp.bottomMargin = dp(12);
        content.addView(logo, lp);

        TextView name = text("SAFSATA", 34, Color.WHITE, true);
        name.setGravity(Gravity.CENTER);
        content.addView(name);

        TextView tag = text(Txt.s(R.string.ifl_about_tagline), 14, 0xEEFFFFFF, false);
        tag.setGravity(Gravity.CENTER);
        tag.setPadding(0, dp(6), 0, 0);
        content.addView(tag);

        return content;
    }

    private interface Tap { void run(View v); }

    private View linkRow(Drawable icon, String title, String sub, Tap tap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(13), dp(6), dp(13));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x338B5CF6), null, null));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        row.addView(iv, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(14), 0, dp(10), 0);
        t.addView(text(title, 15.5f, Color.WHITE, true));
        t.addView(text(sub, 12.5f, LABEL, false));
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = text("›", 22, LABEL, false);
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) arrow.setText("‹");
        row.addView(arrow);
        row.setOnClickListener(v -> tap.run(v));
        return row;
    }

    private void openExternal(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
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

    /** SAFSATA-styled dark blue Telegram channel card with crisp icon and Join button. */
    private View telegramCard() {
        boolean ar;
        try {
            ar = "ar".equals(java.util.Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            ar = true;
        }

        Typeface reg = Typeface.create("sans-serif", Typeface.NORMAL);
        Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        try {
            Typeface mr = venista.app.font.FontManager.map(reg);
            if (mr != null) reg = mr;
        } catch (Throwable ignored) { }
        try {
            Typeface mm = venista.app.font.FontManager.map(med);
            if (mm != null) med = mm;
        } catch (Throwable ignored) { }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{0xFF0E1D31, 0xFF0A1424});
        bg.setCornerRadius(dp(20));
        bg.setStroke(Math.max(1, dp(1)), 0x552AABEE);
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.setOnClickListener(v -> openTelegram());

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(telegramIcon());
        top.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, -2, 1f);
        mlp.setMarginStart(dp(13));
        meta.setLayoutParams(mlp);

        TextView title = text(ar ? "قناة Telegram الرسمية" : "Official Telegram Channel", 16, Color.WHITE, true);
        title.setTypeface(med, Typeface.BOLD);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        meta.addView(title);

        TextView handle = text("@llllllz0", 12.5f, 0xFF58C4FF, false);
        handle.setTypeface(reg);
        handle.setTextDirection(View.TEXT_DIRECTION_LTR);
        handle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = dp(2);
        meta.addView(handle, hlp);

        top.addView(meta);
        card.addView(top);

        TextView desc = text(
                ar ? "تابع آخر التحديثات والإصدارات الجديدة مباشرة" : "Follow the latest updates and releases directly",
                12.5f, 0xFFB8CDE0, false);
        desc.setTypeface(reg);
        desc.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = dp(10);
        card.addView(desc, dlp);

        TextView btn = text(
                ar ? "انضم إلى قناتنا على Telegram" : "Join our Telegram Channel",
                14, Color.WHITE, true);
        btn.setTypeface(med, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable btnBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF2AABEE, 0xFF007AFF});
        btnBg.setCornerRadius(dp(14));
        btn.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), btnBg, btnBg));
        btn.setOnClickListener(v -> openTelegram());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(14);
        card.addView(btn, blp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = dp(16);
        card.setLayoutParams(clp);
        return card;
    }

    /** SAFSATA-styled dark Instagram card matching telegramCard() dimensions, radius, and SF-style font. */
    private View instagramCard() {
        boolean ar;
        try {
            ar = "ar".equals(java.util.Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            ar = true;
        }

        Typeface reg = Typeface.create("sans-serif", Typeface.NORMAL);
        Typeface med = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        try {
            Typeface mr = venista.app.font.FontManager.map(reg);
            if (mr != null) reg = mr;
        } catch (Throwable ignored) { }
        try {
            Typeface mm = venista.app.font.FontManager.map(med);
            if (mm != null) med = mm;
        } catch (Throwable ignored) { }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{0xFF231326, 0xFF140D1B});
        bg.setCornerRadius(dp(20));
        bg.setStroke(Math.max(1, dp(1)), 0x55DD2A7B);
        card.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x26DD2A7B), bg, bg));
        card.setClipToOutline(true);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> openInstagram());

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageDrawable(instaIcon());
        top.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, -2, 1f);
        mlp.setMarginStart(dp(13));
        meta.setLayoutParams(mlp);

        TextView title = text("Instagram", 16, Color.WHITE, true);
        title.setTypeface(med, Typeface.BOLD);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        meta.addView(title);

        TextView handle = text("@_eufx", 12.5f, 0xFFFF8BB3, false);
        handle.setTypeface(reg);
        handle.setTextDirection(View.TEXT_DIRECTION_LTR);
        handle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = dp(2);
        meta.addView(handle, hlp);

        top.addView(meta);
        card.addView(top);

        TextView desc = text(
                ar ? "تواصل وتابع حسابنا الرسمي على Instagram" : "Follow our official Instagram account",
                12.5f, 0xFFD9C0CE, false);
        desc.setTypeface(reg);
        desc.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = dp(10);
        card.addView(desc, dlp);

        TextView btn = text(
                ar ? "تابعنا على Instagram" : "Follow on Instagram",
                14, Color.WHITE, true);
        btn.setTypeface(med, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable btnBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFFF58529, 0xFFDD2A7B, 0xFF8134AF});
        btnBg.setCornerRadius(dp(14));
        btn.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), btnBg, btnBg));
        btn.setOnClickListener(v -> openInstagram());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(14);
        card.addView(btn, blp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = dp(16);
        card.setLayoutParams(clp);
        return card;
    }

    /** Opens the Instagram profile directly via Vt.g(1) (strips query only for username fallback). */
    private void openInstagram() {
        String url = venista.app.sec.Vt.g(1); // https://www.instagram.com/_eufx?jplx=YTB5NXE2bGppMmQ=
        String pkg = getPackageName();
        // 1) hand the full profile URL to this very app so it opens in-app
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) { }
        // 2) Instagram's own deep link, still inside this app (username without query string)
        try {
            String path = url;
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            String user = path.substring(path.lastIndexOf('/') + 1);
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("instagram://user?username=" + user)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) { }
        // 3) last resort: full URL externally
        openExternal(url);
    }

    // ---- real-looking brand icons, drawn as vectors ----

    /** Telegram: white paper-plane on its blue circle. */
    private Drawable telegramIcon() {
        return new Drawable() {
            final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), fg = new Paint(Paint.ANTI_ALIAS_FLAG);
            { fg.setColor(Color.WHITE); }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h), cx = w / 2f, cy = h / 2f, r = s / 2f;
                android.graphics.LinearGradient g = new android.graphics.LinearGradient(0, 0, 0, h,
                        0xFF37BBFE, 0xFF007DBB, android.graphics.Shader.TileMode.CLAMP);
                bg.setShader(g);
                c.drawCircle(cx, cy, r, bg);
                // paper plane
                Path p = new Path();
                float L = s * 0.22f, T = s * 0.34f, R = s * 0.78f;
                p.moveTo(R, T);
                p.lineTo(s * 0.40f, s * 0.60f);
                p.lineTo(s * 0.40f, s * 0.74f);
                p.lineTo(s * 0.50f, s * 0.66f);
                p.lineTo(s * 0.64f, s * 0.74f);
                p.lineTo(R, T);
                p.close();
                c.drawPath(p, fg);
                // under-wing shadow
                Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
                sh.setColor(0x33000000);
                Path p2 = new Path();
                p2.moveTo(R, T); p2.lineTo(s * 0.40f, s * 0.60f); p2.lineTo(s * 0.50f, s * 0.66f); p2.close();
                c.drawPath(p2, sh);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** Instagram: the camera mark in its signature gradient rounded square. */
    private Drawable instaIcon() {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            { stroke.setStyle(Paint.Style.STROKE); stroke.setColor(Color.WHITE); }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h);
                android.graphics.RadialGradient g = new android.graphics.RadialGradient(
                        w * 0.3f, h * 0.82f, s * 0.95f,
                        new int[]{0xFFFEDA77, 0xFFF58529, 0xFFDD2A7B, 0xFF8134AF, 0xFF515BD4},
                        new float[]{0f, 0.25f, 0.5f, 0.75f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                p.setShader(g);
                RectF box = new RectF(w * 0.08f, h * 0.08f, w * 0.92f, h * 0.92f);
                c.drawRoundRect(box, s * 0.3f, s * 0.3f, p);
                stroke.setStrokeWidth(s * 0.075f);
                c.drawRoundRect(new RectF(w * 0.26f, h * 0.26f, w * 0.74f, h * 0.74f), s * 0.16f, s * 0.16f, stroke);
                c.drawCircle(w / 2f, h / 2f, s * 0.145f, stroke);
                Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG); dot.setColor(Color.WHITE);
                c.drawCircle(w * 0.70f, h * 0.30f, s * 0.045f, dot);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    // ---- helpers ----

    private LinearLayout card(LinearLayout parent, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(18));
        c.setBackground(g);
        TextView t = text(title, 12.5f, 0xFF8B5CF6, true);
        t.setPadding(0, 0, 0, dp(6));
        c.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        parent.addView(c, lp);
        return c;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0x14FFFFFF);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2)));
        return v;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
