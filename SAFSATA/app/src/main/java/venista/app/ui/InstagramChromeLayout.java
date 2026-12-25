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
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.WeakHashMap;

/**
 * Home top-bar SAFSATA branding &amp; SAFSATA ULTRA LUXURY "S" badge renderer.
 *
 * <p>Replaces Instagram's top-bar brand wordmark with the calm "SAFSATA" identity, hides the
 * header dropdown chevron, and permanently disables the popup menu attached to clicking the
 * brand header. Does NOT modify Instagram's bottom tab bar, tab heights, icons, or feed/profile
 * headers (never touches {@code action_bar_title} outside the home logo container).</p>
 */
public final class InstagramChromeLayout {
    private static final String S_GLYPH_PATH =
            "M15.8 8.2C14.8 6.9 13.4 6.2 11.7 6.2C9.1 6.2 7.5 7.5 7.5 9.3C7.5 11.3 9.4 11.9 12.1 12.5"
                    + "C14.9 13.1 16.8 13.9 16.8 16C16.8 18 14.9 19.3 12 19.3C9.9 19.3 8.2 18.4 7.2 16.9";
    private static final String S_ARC_PATH = "M5.5 12.7A6.5 6.5 0 0 1 12 6.2";

    private static final String[] LOGO_IDS = {"title_logo"};
    private static final String[] LOGO_CONTAINER_IDS = {"title_logo_chevron_container"};
    private static final String[] CHEVRON_IDS = {"title_logo_chevron", "chevron", "title_chevron"};

    private static final WeakHashMap<Activity, HeaderWatcher> WATCHERS = new WeakHashMap<>();
    private static final View.OnClickListener NO_OP_CLICK = v -> {};
    private static final View.OnLongClickListener NO_OP_LONG_CLICK = v -> true;
    private static boolean started;
    private static volatile int refreshVersion = 1;

    private InstagramChromeLayout() {}

    public static void start(Application app) {
        if (app == null || started) return;
        started = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                attach(a);
            }
            @Override public void onActivityDestroyed(Activity a) {
                detach(a);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    public static void requestRefresh() {
        refreshVersion++;
    }

    /** Public factory returning the SAFSATA geometric S logo badge matched to Light/Dark mode. */
    public static Drawable makeLogoBadge(Context c, boolean dark) {
        float density = c == null ? 2.75f : c.getResources().getDisplayMetrics().density;
        SafsataStyle.Palette sp = SafsataStyle.palette(dark);
        Palette p = new Palette(
                SafsataStyle.getMode(c),
                SafsataStyle.generation(),
                sp.card,
                !dark,
                sp.surface,
                sp.stroke,
                sp.text,
                sp.accent,
                sp.ripple
        );
        return new SBadgeDrawable(density, p);
    }

    private static void attach(Activity a) {
        if (!isMainActivity(a) || WATCHERS.containsKey(a)) return;
        Window w = a.getWindow();
        if (w == null || w.getDecorView() == null) return;
        HeaderWatcher watcher = new HeaderWatcher(a);
        WATCHERS.put(a, watcher);
        try {
            w.getDecorView().getViewTreeObserver().addOnPreDrawListener(watcher);
        } catch (Throwable ignored) { }
    }

    private static void detach(Activity a) {
        HeaderWatcher watcher = WATCHERS.remove(a);
        if (watcher == null) return;
        try {
            Window w = a.getWindow();
            if (w != null && w.getDecorView() != null) {
                w.getDecorView().getViewTreeObserver().removeOnPreDrawListener(watcher);
            }
        } catch (Throwable ignored) { }
    }

    private static final class HeaderWatcher implements ViewTreeObserver.OnPreDrawListener {
        private final WeakReference<Activity> activityRef;
        private long lastApplyAt;
        private int lastRefreshVer;
        private int lastStyleGen;
        private int lastColor;
        private int logoId = -1;
        private int containerId = -1;
        private int[] chevronIds;

        HeaderWatcher(Activity a) {
            this.activityRef = new WeakReference<>(a);
        }

        @Override public boolean onPreDraw() {
            Activity a = activityRef.get();
            if (a == null || a.isFinishing()) return true;
            long now = SystemClock.uptimeMillis();
            int rv = refreshVersion;
            int sg = SafsataStyle.generation();
            if (rv == lastRefreshVer && sg == lastStyleGen && now - lastApplyAt < 220L) {
                return true;
            }
            lastApplyAt = now;
            lastRefreshVer = rv;
            lastStyleGen = sg;
            try {
                applyBrandHeader(a);
            } catch (Throwable ignored) { }
            return true;
        }

        private void applyBrandHeader(Activity a) {
            Window w = a.getWindow();
            if (w == null) return;
            View decor = w.getDecorView();
            if (decor == null) return;

            resolveIds(a);
            View logo = logoId != 0 ? decor.findViewById(logoId) : null;
            View container = containerId != 0 ? decor.findViewById(containerId) : null;
            if (logo == null && container == null) return;

            View anchor = logo != null ? logo : container;
            if (!anchor.isShown()) return;

            View topBar = findTopBarContainer(decor, anchor, a);
            Palette palette = resolvePalette(a, topBar != null ? topBar : anchor);
            int textColor = palette.sColor;
            int accentColor = palette.sArcColor;

            // 1. Replace Instagram logo with calm INSTAVION wordmark drawable / text.
            if (logo instanceof ImageView) {
                ImageView iv = (ImageView) logo;
                Drawable cur = iv.getDrawable();
                boolean needsReplace = !(cur instanceof SafsataWordmarkDrawable)
                        || lastColor != textColor;
                if (needsReplace) {
                    float density = a.getResources().getDisplayMetrics().density;
                    int h = iv.getHeight() > 0 ? iv.getHeight() : dp(a, 28);
                    SafsataWordmarkDrawable wm = new SafsataWordmarkDrawable(density, h, textColor, accentColor);
                    iv.setImageDrawable(wm);
                    iv.clearColorFilter();
                    iv.setImageTintList(null);
                    iv.setScaleType(ImageView.ScaleType.FIT_START);
                    iv.setContentDescription("INSTAVION");
                    lastColor = textColor;
                }
                neutralizeHeaderClick(iv);
            } else if (logo instanceof TextView) {
                TextView tv = (TextView) logo;
                if (!"INSTAVION".contentEquals(tv.getText())) {
                    tv.setText("INSTAVION");
                    tv.setTypeface(SafsataStyle.typeface(true), Typeface.BOLD);
                    tv.setLetterSpacing(0.06f);
                }
                tv.setTextColor(textColor);
                tv.setCompoundDrawablesRelative(null, null, null, null);
                tv.setContentDescription("INSTAVION");
                neutralizeHeaderClick(tv);
            }

            // 2. Hide header dropdown chevron inside title_logo_chevron_container & block brand popup.
            if (container != null) {
                neutralizeHeaderClick(container);
                container.setContentDescription("INSTAVION");
                if (container instanceof ViewGroup) {
                    ViewGroup cg = (ViewGroup) container;
                    for (int i = 0; i < cg.getChildCount(); i++) {
                        View child = cg.getChildAt(i);
                        if (child == null || child == logo) continue;
                        if (isChevronView(child, logo)) {
                            child.setVisibility(View.GONE);
                            child.setAlpha(0f);
                        }
                        neutralizeHeaderClick(child);
                    }
                }
            }

            if (chevronIds != null) {
                for (int cid : chevronIds) {
                    if (cid == 0) continue;
                    View cv = decor.findViewById(cid);
                    if (cv != null && cv != logo) {
                        cv.setVisibility(View.GONE);
                        cv.setAlpha(0f);
                        neutralizeHeaderClick(cv);
                    }
                }
            }

            // Also guard immediate parent wrapper if it exists strictly for title_logo.
            if (anchor.getParent() instanceof View) {
                View p = (View) anchor.getParent();
                String pn = safeIdName(p);
                if (pn.contains("title_logo") || pn.contains("brand_title") || pn.contains("logo_container")) {
                    neutralizeHeaderClick(p);
                }
            }
        }

        private void resolveIds(Activity a) {
            if (logoId == -1) {
                logoId = MenuExtras.id(a, LOGO_IDS[0]);
            }
            if (containerId == -1) {
                containerId = MenuExtras.id(a, LOGO_CONTAINER_IDS[0]);
            }
            if (chevronIds == null) {
                chevronIds = new int[CHEVRON_IDS.length];
                for (int i = 0; i < CHEVRON_IDS.length; i++) {
                    chevronIds[i] = MenuExtras.id(a, CHEVRON_IDS[i]);
                }
            }
        }

        private boolean isChevronView(View child, View logo) {
            String n = safeIdName(child);
            if (n.contains("chevron") || n.contains("arrow") || n.contains("dropdown") || n.contains("caret")) {
                return true;
            }
            CharSequence cd = child.getContentDescription();
            if (cd != null) {
                String s = cd.toString().toLowerCase(Locale.ROOT);
                if (s.contains("dropdown") || s.contains("menu") || s.contains("chevron")
                        || s.contains("more") || s.contains("قائمة")) {
                    return true;
                }
            }
            // Small sibling icon beside the wordmark inside title_logo_chevron_container.
            if (child instanceof ImageView && child != logo) {
                int max = dp(child.getContext(), 28);
                int w = child.getWidth();
                int h = child.getHeight();
                if (w > 0 && h > 0 && w <= max && h <= max) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Consumes/blocks clicks so the Instagram header dropdown popup cannot open. */
    private static void neutralizeHeaderClick(View v) {
        if (v == null) return;
        v.setClickable(false);
        v.setLongClickable(false);
        v.setFocusable(false);
        v.setOnClickListener(NO_OP_CLICK);
        v.setOnLongClickListener(NO_OP_LONG_CLICK);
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
        if (hasSampled) {
            // Always feed Instagram's real rendered surface luminance back to SafsataStyle (read-only).
            SafsataStyle.reportInstagramSurface(c, sampledBg);
        }
        if (SafsataStyle.MODE_LIGHT.equals(mode)) {
            light = true;
        } else if (SafsataStyle.MODE_DARK.equals(mode)) {
            light = false;
        } else if (hasSampled) {
            light = relLuminance(sampledBg) >= 0.45;
        } else {
            int nightFlags = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (nightFlags == Configuration.UI_MODE_NIGHT_NO) light = true;
            else if (nightFlags == Configuration.UI_MODE_NIGHT_YES) light = false;
            else light = !SafsataStyle.isSystemDark(c);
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

    /** Crisp minimal INSTAVION wordmark drawable with subtle accent dot matching Light/Dark mode. */
    private static final class SafsataWordmarkDrawable extends Drawable {
        private static final String WORD = "INSTAVION";
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final int intrinsicH;
        private final int intrinsicW;
        private final float dotRadius;

        SafsataWordmarkDrawable(float density, int viewHeight, int textColor, int accentColor) {
            this.density = density > 0f ? density : 2.75f;
            float textPx = Math.max(16f * this.density, Math.min(20.5f * this.density, viewHeight * 0.60f));
            textPaint.setColor(textColor);
            textPaint.setTextSize(textPx);
            textPaint.setTypeface(Typeface.create(SafsataStyle.typeface(true), Typeface.BOLD));
            textPaint.setLetterSpacing(0.06f);
            textPaint.setSubpixelText(true);

            dotPaint.setColor(accentColor);
            dotPaint.setStyle(Paint.Style.FILL);
            this.dotRadius = Math.max(2f, 2.35f * this.density);

            float textW = textPaint.measureText(WORD);
            this.intrinsicW = Math.ceil(textW + dotRadius * 4.5f) > 0
                    ? (int) Math.ceil(textW + dotRadius * 4.5f)
                    : Math.round(120 * this.density);
            this.intrinsicH = Math.max(viewHeight, Math.round(28 * this.density));
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = b.centerY() - (fm.ascent + fm.descent) * 0.5f;
            float x = b.left;
            canvas.drawText(WORD, x, baseline, textPaint);
            float tw = textPaint.measureText(WORD);
            canvas.drawCircle(x + tw + dotRadius * 2.1f, baseline - dotRadius * 0.55f, dotRadius, dotPaint);
        }

        @Override public int getIntrinsicWidth() { return intrinsicW; }
        @Override public int getIntrinsicHeight() { return intrinsicH; }
        @Override public void setAlpha(int alpha) {
            textPaint.setAlpha(alpha);
            dotPaint.setAlpha(alpha);
        }
        @Override public void setColorFilter(ColorFilter cf) {
            textPaint.setColorFilter(cf);
            dotPaint.setColorFilter(cf);
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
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
