package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import java.util.Locale;

/**
 * Read-only home top-bar anchor &amp; SAFSATA ULTRA LUXURY "S" badge renderer.
 *
 * <p>Does NOT modify Instagram's native "Instagram" wordmark, top-bar padding, bottom tab bar,
 * tab heights, icons, or colors. Provides only read-only lookup for {@link HomeButton} and the
 * refined adaptive S badge drawable synced automatically to Light/Dark mode.</p>
 */
public final class InstagramChromeLayout {
    private static final String S_GLYPH_PATH =
            "M15.8 8.2C14.8 6.9 13.4 6.2 11.7 6.2C9.1 6.2 7.5 7.5 7.5 9.3C7.5 11.3 9.4 11.9 12.1 12.5"
                    + "C14.9 13.1 16.8 13.9 16.8 16C16.8 18 14.9 19.3 12 19.3C9.9 19.3 8.2 18.4 7.2 16.9";
    private static final String S_ARC_PATH = "M5.5 12.7A6.5 6.5 0 0 1 12 6.2";

    private InstagramChromeLayout() {}

    public static void start(Application app) {
        // Intentionally inert: Instagram's native wordmark and bottom navigation bar stay untouched.
    }

    public static void requestRefresh() {
        // No-op: HomeButton polls SafsataStyle.generation() lazily on its next frame.
    }

    static boolean isMainActivity(Activity a) {
        if (a == null) return false;
        String name = a.getClass().getName();
        return name.endsWith(".InstagramMainActivity")
                || name.equals("com.instagram.mainactivity.InstagramMainActivity");
    }

    /** Read-only lookup for the home top bar container bounding the logo. */
    static View findTopBarContainer(View decor, View logo, Context c) {
        if (decor == null) return null;
        int screenW = c.getResources().getDisplayMetrics().widthPixels;
        int maxBarH = dp(c, 96);

        if (logo != null) {
            View best = null;
            for (Object p = logo.getParent(); p instanceof ViewGroup; p = ((ViewGroup) p).getParent()) {
                ViewGroup g = (ViewGroup) p;
                if (g == decor) break;
                int w = g.getWidth();
                int h = g.getHeight();
                if (h <= 0 || h > maxBarH) continue;
                String name = safeIdName(g);
                if (name.equals("action_bar_container")
                        || name.equals("action_bar")
                        || name.equals("toolbar")
                        || name.equals("header_container")
                        || name.contains("action_bar_wrapper")) {
                    best = g;
                    if (name.equals("action_bar") || name.equals("action_bar_container")) break;
                } else if (w >= screenW * 0.72f) {
                    best = g;
                }
            }
            if (best != null) return best;
        }

        String[] names = {"action_bar", "action_bar_container", "toolbar", "header_container"};
        for (String n : names) {
            int id = c.getResources().getIdentifier(n, "id", c.getPackageName());
            if (id == 0) continue;
            View v = decor.findViewById(id);
            if (v != null && v.isShown() && v.getHeight() > 0 && v.getHeight() <= maxBarH) {
                return v;
            }
        }
        return null;
    }

    /** Resolves calm SAFSATA ULTRA LUXURY S-badge colors synced to Light/Dark automatically. */
    static Palette resolvePalette(Context c, View surfaceHint) {
        String mode = SafsataStyle.getMode(c);
        int sampledBg = sampleOpaqueBackground(surfaceHint, c);
        boolean hasSampled = sampledBg != Color.TRANSPARENT;

        boolean light;
        if (SafsataStyle.MODE_LIGHT.equals(mode)) {
            light = true;
        } else if (SafsataStyle.MODE_DARK.equals(mode)) {
            light = false;
        } else if (hasSampled) {
            light = relLuminance(sampledBg) >= 0.45;
        } else {
            int nightFlags = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            light = nightFlags == Configuration.UI_MODE_NIGHT_NO;
        }

        SafsataStyle.Palette sp = SafsataStyle.palette(!light);
        return new Palette(
                mode,
                SafsataStyle.generation(),
                sampledBg,
                light,
                sp.card,
                sp.stroke,
                sp.text,
                sp.accent,
                sp.ripple
        );
    }

    static final class Palette {
        final String mode;
        final int generation;
        final int sampledBg;
        final boolean light;
        final int badgeBg;
        final int badgeBorder;
        final int sColor;
        final int sArcColor;
        final int badgeRipple;

        Palette(String mode, int generation, int sampledBg, boolean light,
                int badgeBg, int badgeBorder, int sColor, int sArcColor, int badgeRipple) {
            this.mode = mode;
            this.generation = generation;
            this.sampledBg = sampledBg;
            this.light = light;
            this.badgeBg = badgeBg;
            this.badgeBorder = badgeBorder;
            this.sColor = sColor;
            this.sArcColor = sArcColor;
            this.badgeRipple = badgeRipple;
        }

        boolean matches(Palette other) {
            return other != null
                    && mode.equals(other.mode)
                    && generation == other.generation
                    && sampledBg == other.sampledBg
                    && light == other.light;
        }
    }

    /** Refined soft-square geometric S badge (hairline border, calm fill, subtle accent arc). */
    static final class SBadgeDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path sPath;
        private final Path arcPath;
        private final RectF cardRect = new RectF();
        private final RectF borderRect = new RectF();
        private final float density;
        private Palette palette;

        SBadgeDrawable(float density, Palette initial) {
            this.density = density > 0f ? density : 2.75f;
            border.setStyle(Paint.Style.STROKE);

            sPaint.setStyle(Paint.Style.STROKE);
            sPaint.setStrokeWidth(2.4f);
            sPaint.setStrokeCap(Paint.Cap.ROUND);
            sPaint.setStrokeJoin(Paint.Join.ROUND);

            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeWidth(2.0f);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);

            Path p1 = SvgPath.parse(S_GLYPH_PATH);
            sPath = p1 != null ? p1 : new Path();
            Path p2 = SvgPath.parse(S_ARC_PATH);
            arcPath = p2 != null ? p2 : new Path();

            setPalette(initial);
        }

        void setPalette(Palette p) {
            if (p == null || p.matches(this.palette)) return;
            this.palette = p;
            bg.setColor(p.badgeBg);
            border.setColor(p.badgeBorder);
            sPaint.setColor(p.sColor);
            arcPaint.setColor(p.sArcColor);
            invalidateSelf();
        }

        Palette getPalette() {
            return palette;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0f || h <= 0f || palette == null) return;

            float pad = Math.min(w, h) * 0.04f;
            cardRect.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad);
            float cw = cardRect.width();
            float ch = cardRect.height();
            if (cw <= 0f || ch <= 0f) return;

            float radius = Math.min(11f * density, Math.min(cw, ch) * 0.305f);
            canvas.drawRoundRect(cardRect, radius, radius, bg);

            float sw = Math.max(1f, density * 0.75f);
            border.setStrokeWidth(sw);
            float half = sw * 0.5f;
            borderRect.set(cardRect.left + half, cardRect.top + half,
                    cardRect.right - half, cardRect.bottom - half);
            canvas.drawRoundRect(borderRect, Math.max(0f, radius - half), Math.max(0f, radius - half), border);

            canvas.save();
            float inset = Math.min(cw, ch) * 0.19f;
            float inner = Math.min(cw, ch) - 2f * inset;
            float scale = inner / 24f;
            float offsetX = cardRect.centerX() - inner * 0.5f;
            float offsetY = cardRect.centerY() - inner * 0.5f;
            canvas.translate(offsetX, offsetY);
            canvas.scale(scale, scale);
            canvas.drawPath(arcPath, arcPaint);
            canvas.drawPath(sPath, sPaint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
            bg.setAlpha(alpha);
            border.setAlpha(alpha);
            arcPaint.setAlpha(alpha);
            sPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            sPaint.setColorFilter(cf);
            arcPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static int sampleOpaqueBackground(View v, Context c) {
        if (v != null) {
            for (View cur = v; cur != null; ) {
                int col = extractSolidColor(cur.getBackground());
                if (col != Color.TRANSPARENT && Color.alpha(col) >= 220) {
                    return Color.rgb(Color.red(col), Color.green(col), Color.blue(col));
                }
                Object p = cur.getParent();
                cur = p instanceof View ? (View) p : null;
            }
        }
        try {
            if (c instanceof Activity) {
                Window w = ((Activity) c).getWindow();
                if (w != null && w.getDecorView() != null) {
                    int col = extractSolidColor(w.getDecorView().getBackground());
                    if (col != Color.TRANSPARENT && Color.alpha(col) >= 220) {
                        return Color.rgb(Color.red(col), Color.green(col), Color.blue(col));
                    }
                }
            }
            TypedValue tv = new TypedValue();
            if (c.getTheme() != null && c.getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true)) {
                if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                    return Color.rgb(Color.red(tv.data), Color.green(tv.data), Color.blue(tv.data));
                }
            }
        } catch (Throwable ignored) { }
        return Color.TRANSPARENT;
    }

    private static int extractSolidColor(Drawable d) {
        if (d == null) return Color.TRANSPARENT;
        if (d instanceof ColorDrawable) return ((ColorDrawable) d).getColor();
        if (d instanceof LayerDrawable) {
            LayerDrawable ld = (LayerDrawable) d;
            if (ld.getNumberOfLayers() > 0) return extractSolidColor(ld.getDrawable(0));
        }
        if (d instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24) {
            ColorStateList csl = ((GradientDrawable) d).getColor();
            if (csl != null) return csl.getDefaultColor();
        }
        return Color.TRANSPARENT;
    }

    static double relLuminance(int color) {
        double r = linearize(Color.red(color) / 255.0);
        double g = linearize(Color.green(color) / 255.0);
        double b = linearize(Color.blue(color) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearize(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static String safeIdName(View v) {
        if (v == null) return "";
        int id = v.getId();
        if (id == View.NO_ID || id <= 0x7f000000) return "";
        try {
            return v.getResources().getResourceEntryName(id).toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return "";
        }
    }

    static int dp(Context c, int value) {
        return SafsataStyle.dp(c, value);
    }
}
