package venista.app.activity.about;

import android.app.Activity;
import android.content.Intent;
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
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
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
import venista.app.ui.GradientHeaderDrawable;
import venista.app.ui.Icons;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * SAFSATA About screen — calm luxury dual-mode (Light / Dark) synced automatically with
 * Instagram/system theme. Preserves only existing logo, version, tagline, social links
 * (Telegram @llllllz0 via Vt.g(0), Instagram @_eufx via Vt.g(1)), and blessing line.
 */
public class ifl_a_about extends Activity {
    private boolean dark;
    private SafsataStyle.Palette p;
    private boolean ar;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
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
        SafsataStyle.applySystemBarInsets(col, dp(SafsataStyle.PAD_SCREEN), dp(14), dp(28));

        col.addView(topBar());
        col.addView(heroCard(), matchWrap(8, 0));

        LinearLayout linksLabel = new LinearLayout(this);
        linksLabel.setOrientation(LinearLayout.VERTICAL);
        linksLabel.setPadding(0, dp(22), 0, 0);
        linksLabel.addView(SafsataStyle.sectionLabel(this, Txt.s(R.string.ifl_about_find), dark));
        col.addView(linksLabel);

        LinearLayout linksCard = SafsataStyle.card(this, dark);
        linksCard.setPadding(0, 0, 0, 0);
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

        TextView salawat = SafsataStyle.text(this,
                "اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَآلِ مُحَمَّد",
                14f, p.sub, false);
        salawat.setTextDirection(View.TEXT_DIRECTION_RTL);
        salawat.setGravity(Gravity.CENTER);
        salawat.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams slp = matchWrap(28, 12);
        col.addView(salawat, slp);

        sv.addView(col, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
    }

    private View topBar() {
        return SafsataStyle.header(this, Txt.s(R.string.ifl_about_title), null, dark);
    }

    /** Calm luxury identity card: real launcher logo, name, version, and existing tagline. */
    private View heroCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(22), dp(28), dp(22), dp(26));
        card.setBackground(new GradientHeaderDrawable(SafsataStyle.dpF(this, SafsataStyle.R_CARD), dark));
        card.setClipToOutline(true);

        ImageView logo = new ImageView(this);
        try {
            logo.setImageDrawable(getDrawable(R.mipmap.ifl_ic_launcher_round));
        } catch (Throwable ignored) { }
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(76), dp(76));
        llp.bottomMargin = dp(14);
        card.addView(logo, llp);

        TextView name = SafsataStyle.text(this, "SAFSATA", 24f, p.text, true);
        name.setTypeface(SafsataStyle.typeface(true), Typeface.BOLD);
        name.setLetterSpacing(0.06f);
        name.setGravity(Gravity.CENTER);
        name.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        card.addView(name);

        String verText = versionLabel();
        if (!verText.isEmpty()) {
            TextView ver = SafsataStyle.text(this, verText, 12f, p.sub, false);
            ver.setTextDirection(View.TEXT_DIRECTION_LTR);
            ver.setGravity(Gravity.CENTER);
            ver.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.topMargin = dp(6);
            card.addView(ver, vlp);
        }

        View sep = SafsataStyle.divider(this, dark, 0);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(dp(48), SafsataStyle.hairlinePx(this));
        sepLp.topMargin = dp(16);
        sepLp.bottomMargin = dp(14);
        card.addView(sep, sepLp);

        TextView tag = SafsataStyle.text(this, Txt.s(R.string.ifl_about_tagline), 13.5f, p.sub, false);
        tag.setGravity(Gravity.CENTER);
        tag.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tag.setLineSpacing(0f, 1.3f);
        card.addView(tag);

        return card;
    }

    private View socialRow(Drawable icon, String title, String handle, String actionLabel, boolean accentAction, Runnable onClick) {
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

        TextView btn = SafsataStyle.text(this, actionLabel, 12f, accentAction ? p.accent : p.text, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(13), dp(7), dp(13), dp(7));
        if (accentAction) {
            btn.setBackground(SafsataStyle.roundedBg(
                    p.accentSoft,
                    SafsataStyle.dpF(this, 10),
                    SafsataStyle.withAlpha(p.accent, dark ? 0x45 : 0x28),
                    SafsataStyle.hairlinePx(this)));
        } else {
            btn.setBackground(SafsataStyle.surfaceBg(this, dark, 10));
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

    private Drawable telegramIcon() {
        return new Drawable() {
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path plane = new Path();
            private final Path wing = new Path();
            private float lastSize = -1f;

            {
                fg.setColor(Color.WHITE);
                shadow.setColor(0x30000000);
            }

            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h), cx = w / 2f, cy = h / 2f, r = s / 2f;
                if (s <= 0) return;
                if (s != lastSize) {
                    lastSize = s;
                    bg.setShader(new LinearGradient(0, 0, 0, h, 0xFF37BBFE, 0xFF0088CC, Shader.TileMode.CLAMP));
                    sheen.setShader(new LinearGradient(0, 0, 0, h * 0.55f,
                            new int[]{0x40FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                    plane.reset();
                    float R = s * 0.77f, T = s * 0.30f;
                    plane.moveTo(R, T);
                    plane.lineTo(s * 0.21f, s * 0.52f);
                    plane.lineTo(s * 0.39f, s * 0.59f);
                    plane.lineTo(s * 0.41f, s * 0.74f);
                    plane.lineTo(s * 0.50f, s * 0.65f);
                    plane.lineTo(s * 0.66f, s * 0.76f);
                    plane.close();
                    wing.reset();
                    wing.moveTo(R, T);
                    wing.lineTo(s * 0.39f, s * 0.59f);
                    wing.lineTo(s * 0.50f, s * 0.65f);
                    wing.close();
                }
                c.drawCircle(cx, cy, r, bg);
                c.drawCircle(cx, cy, r, sheen);
                c.drawPath(plane, fg);
                c.drawPath(wing, shadow);
            }

            @Override public void setAlpha(int a) { bg.setAlpha(a); sheen.setAlpha(a); fg.setAlpha(a); shadow.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter cf) { fg.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private Drawable instaIcon() {
        return new Drawable() {
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setColor(Color.WHITE);
                dot.setColor(Color.WHITE);
            }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h);
                RadialGradient g = new RadialGradient(
                        w * 0.30f, h * 0.82f, s * 0.95f,
                        new int[]{0xFFFEDA77, 0xFFF58529, 0xFFDD2A7B, 0xFF8134AF, 0xFF515BD4},
                        new float[]{0f, 0.25f, 0.50f, 0.75f, 1f}, Shader.TileMode.CLAMP);
                paint.setShader(g);
                c.drawRoundRect(new RectF(w * 0.04f, h * 0.04f, w * 0.96f, h * 0.96f),
                        s * 0.28f, s * 0.28f, paint);
                stroke.setStrokeWidth(s * 0.075f);
                c.drawRoundRect(new RectF(w * 0.25f, h * 0.25f, w * 0.75f, h * 0.75f),
                        s * 0.16f, s * 0.16f, stroke);
                c.drawCircle(w / 2f, h / 2f, s * 0.145f, stroke);
                c.drawCircle(w * 0.70f, h * 0.30f, s * 0.045f, dot);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(ColorFilter cf) { }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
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
