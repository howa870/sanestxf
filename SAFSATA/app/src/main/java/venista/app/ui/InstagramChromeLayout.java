package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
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
        if (a == null || a.isFinishing() || a.isDestroyed() || !isMainActivity(a) || WATCHERS.containsKey(a)) return;
        Window w = a.getWindow();
        if (w == null || w.getDecorView() == null) return;
        ViewTreeObserver vto = w.getDecorView().getViewTreeObserver();
        if (vto == null || !vto.isAlive()) return;
        HeaderWatcher watcher = new HeaderWatcher(a);
        WATCHERS.put(a, watcher);
        try {
            vto.addOnPreDrawListener(watcher);
        } catch (Throwable ignored) {
            WATCHERS.remove(a);
        }
    }

    private static void detach(Activity a) {
        HeaderWatcher watcher = WATCHERS.remove(a);
        if (watcher == null || a == null) return;
        try {
            Window w = a.getWindow();
            if (w != null && w.getDecorView() != null) {
                ViewTreeObserver vto = w.getDecorView().getViewTreeObserver();
                if (vto != null && vto.isAlive()) vto.removeOnPreDrawListener(watcher);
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
            if (a == null || a.isFinishing() || a.isDestroyed()) return true;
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
                if (needsReplace && a.getResources() != null) {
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

    /**
     * Sculpted metallic-gold "V" emblem badge matching the approved INSTAVION black-and-gold
     * identity. Class name SBadgeDrawable is preserved for patcher/CI compatibility.
     */
    static final class SBadgeDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vLeft = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vRight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vHighlight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path leftLeg = new Path();
        private final Path rightLeg = new Path();
        private final Path bevelLine = new Path();
        private final Matrix matrix = new Matrix();
        private final Path drawPath = new Path();
        private final RectF cardRect = new RectF();
        private final RectF borderRect = new RectF();
        private final float density;
        private Palette palette;
        private float lastW = -1f;
        private boolean lastShaderLight;

        SBadgeDrawable(float density, Palette initial) {
            this.density = density > 0f ? density : 2.75f;
            border.setStyle(Paint.Style.STROKE);
            innerRim.setStyle(Paint.Style.STROKE);
            vHighlight.setStyle(Paint.Style.STROKE);
            vHighlight.setStrokeCap(Paint.Cap.ROUND);
            vHighlight.setStrokeWidth(0.45f);

            // Precision luxury serif "V" centered at (12, 12) on a 24x24 canvas.
            leftLeg.moveTo(4.6f, 5.6f);
            leftLeg.lineTo(9.85f, 5.6f);
            leftLeg.lineTo(9.85f, 6.4f);
            leftLeg.lineTo(8.65f, 6.55f);
            leftLeg.lineTo(12.2f, 15.1f);
            leftLeg.lineTo(12.2f, 18.4f);
            leftLeg.lineTo(11.45f, 18.4f);
            leftLeg.lineTo(5.95f, 6.55f);
            leftLeg.lineTo(4.6f, 6.4f);
            leftLeg.close();

            rightLeg.moveTo(14.7f, 5.6f);
            rightLeg.lineTo(19.4f, 5.6f);
            rightLeg.lineTo(19.4f, 6.4f);
            rightLeg.lineTo(18.05f, 6.55f);
            rightLeg.lineTo(12.55f, 18.4f);
            rightLeg.lineTo(11.9f, 18.4f);
            rightLeg.lineTo(11.9f, 15.1f);
            rightLeg.lineTo(16.35f, 6.55f);
            rightLeg.lineTo(14.7f, 6.4f);
            rightLeg.close();

            bevelLine.moveTo(6.75f, 6.45f);
            bevelLine.lineTo(11.75f, 17.35f);

            lastShaderLight = initial == null || !initial.light;
            setPalette(initial);
        }

        void setPalette(Palette p) {
            if (p == null || p.matches(this.palette)) return;
            this.palette = p;
            lastW = -1f;
            invalidateSelf();
        }

        Palette getPalette() {
            return palette;
        }

        private void ensureShaders(RectF r) {
            float w = r.width();
            boolean light = palette != null && palette.light;
            if (w == lastW && lastShaderLight == light) return;
            lastW = w;
            lastShaderLight = light;

            if (!light) {
                bg.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFF1A150D, 0xFF0B0907, 0xFF050403},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                sheen.setShader(new RadialGradient(
                        r.left + w * 0.34f, r.top + w * 0.24f,
                        Math.max(w * 0.72f, 1f),
                        new int[]{0x38F3D37A, 0x10D4AF37, 0x00000000},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
                border.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFFFEBAA, 0xFFD4AF37, 0xFF7D5A14, 0xFFEAC764},
                        new float[]{0f, 0.38f, 0.72f, 1f},
                        Shader.TileMode.CLAMP));
                innerRim.setColor(0x28FFF2C2);
                vShadow.setColor(0x88000000);
                vLeft.setShader(new LinearGradient(
                        4.6f, 5.6f, 12.2f, 18.4f,
                        new int[]{0xFFFFF2C2, 0xFFEAC458, 0xFFB8861E},
                        new float[]{0f, 0.46f, 1f},
                        Shader.TileMode.CLAMP));
                vRight.setShader(new LinearGradient(
                        11.9f, 18.4f, 19.4f, 5.6f,
                        new int[]{0xFFA57718, 0xFFDCBA52, 0xFFFFF0B8},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                vHighlight.setColor(0x88FFF6D4);
            } else {
                bg.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFFFFDF8, 0xFFF7EFE0, 0xFFEBDEC3},
                        new float[]{0f, 0.58f, 1f},
                        Shader.TileMode.CLAMP));
                sheen.setShader(new RadialGradient(
                        r.left + w * 0.34f, r.top + w * 0.24f,
                        Math.max(w * 0.72f, 1f),
                        new int[]{0x99FFFFFF, 0x22D4AF37, 0x00FFFFFF},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                border.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFD6AC46, 0xFF9C7218, 0xFFB88B28, 0xFFD8B04E},
                        new float[]{0f, 0.4f, 0.72f, 1f},
                        Shader.TileMode.CLAMP));
                innerRim.setColor(0x70FFFFFF);
                vShadow.setColor(0x287A5610);
                vLeft.setShader(new LinearGradient(
                        4.6f, 5.6f, 12.2f, 18.4f,
                        new int[]{0xFFD9AE44, 0xFFA37618, 0xFF6F4D09},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
                vRight.setShader(new LinearGradient(
                        11.9f, 18.4f, 19.4f, 5.6f,
                        new int[]{0xFF6B4A09, 0xFF9F7218, 0xFFD2A43A},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                vHighlight.setColor(0x66FFF1C4);
            }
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

            ensureShaders(cardRect);

            float radius = Math.min(11f * density, Math.min(cw, ch) * 0.28f);
            canvas.drawRoundRect(cardRect, radius, radius, bg);
            canvas.drawRoundRect(cardRect, radius, radius, sheen);

            float sw = Math.max(1.2f, Math.min(cw, ch) * 0.036f);
            border.setStrokeWidth(sw);
            float half = sw * 0.5f;
            borderRect.set(cardRect.left + half, cardRect.top + half,
                    cardRect.right - half, cardRect.bottom - half);
            canvas.drawRoundRect(borderRect, Math.max(0f, radius - half), Math.max(0f, radius - half), border);

            float innerInset = sw + Math.max(0.7f, Math.min(cw, ch) * 0.028f);
            innerRim.setStrokeWidth(Math.max(0.75f, Math.min(cw, ch) * 0.015f));
            borderRect.set(cardRect.left + innerInset, cardRect.top + innerInset,
                    cardRect.right - innerInset, cardRect.bottom - innerInset);
            canvas.drawRoundRect(borderRect, Math.max(0f, radius - innerInset), Math.max(0f, radius - innerInset), innerRim);

            float size = Math.min(cw, ch);
            float scale = (size * 0.80f) / 24f;
            float offsetX = cardRect.centerX() - 12f * scale;
            float offsetY = cardRect.centerY() - 12f * scale;

            canvas.save();
            canvas.translate(offsetX, offsetY);
            canvas.scale(scale, scale);

            matrix.setTranslate(0f, 0.6f);
            leftLeg.transform(matrix, drawPath);
            canvas.drawPath(drawPath, vShadow);
            rightLeg.transform(matrix, drawPath);
            canvas.drawPath(drawPath, vShadow);

            canvas.drawPath(leftLeg, vLeft);
            canvas.drawPath(rightLeg, vRight);
            canvas.drawPath(bevelLine, vHighlight);

            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
            bg.setAlpha(alpha);
            sheen.setAlpha(alpha);
            border.setAlpha(alpha);
            innerRim.setAlpha(alpha);
            vShadow.setAlpha(alpha);
            vLeft.setAlpha(alpha);
            vRight.setAlpha(alpha);
            vHighlight.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            bg.setColorFilter(cf);
            vLeft.setColorFilter(cf);
            vRight.setColorFilter(cf);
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
