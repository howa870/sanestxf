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
    private static final int BG = 0xFF0C1014, CARD = 0xFF1A1F24, LABEL = 0xFFA8B0B8;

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

        LinearLayout links = card(col, Txt.s(R.string.ifl_about_find));
        links.addView(linkRow(telegramIcon(), "Telegram", "@Venista", v -> openExternal(venista.app.sec.Vt.g(0))));
        links.addView(divider());
        links.addView(linkRow(instaIcon(), "Instagram", "@ni_7u", v -> openInstagram()));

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

        TextView name = text("Venista", 34, Color.WHITE, true);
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

    /** Opens the Instagram profile inside this same app, not a web browser. */
    private void openInstagram() {
        String url = venista.app.sec.Vt.g(1); // https://instagram.com/ni_7u
        String pkg = getPackageName();
        // 1) hand the profile URL to this very app so it opens in-app
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) { }
        // 2) Instagram's own deep link, still inside this app
        try {
            String user = url.substring(url.lastIndexOf('/') + 1);
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("instagram://user?username=" + user)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Throwable ignored) { }
        // 3) last resort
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
