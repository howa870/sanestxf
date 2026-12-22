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
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.trace.Trace;

/**
 * Non-invasive runtime layout and identity layer for Instagram's HOME screen ONLY
 * ({@code com.instagram.mainactivity.InstagramMainActivity}).
 *
 * <p>Uses the same {@link Application.ActivityLifecycleCallbacks} +
 * {@link ViewTreeObserver.OnPreDrawListener} pattern as {@link FeedHider} and
 * {@link InstagramThemeEngine}, leaving Instagram's original APK files, login flow,
 * messaging logic, click listeners, and long-press listeners completely untouched.</p>
 *
 * <p>Responsibilities:
 * <ul>
 *   <li>Replaces the visible "Instagram" top-bar wordmark with a crisp theme-adaptive "SAFSATA" mark.</li>
 *   <li>Reserves a balanced physical top-right slot for {@link HomeButton}'s adaptive "S" badge so it
 *       never covers right-side action bar icons on RTL or LTR devices.</li>
 *   <li>Unifies bottom navigation bar tab heights, icon sizes, vertical alignment, and subtle active
 *       pill indicators across dark, light, and all custom {@link SafsataThemes} palettes.</li>
 *   <li>Evenly redistributes remaining visible tabs whenever {@link FeedHider} hides tabs.</li>
 * </ul>
 * </p>
 */
public final class InstagramChromeLayout {
    private static final int TAG_WATCHER = 0x7f0f1f15;
    private static final long THROTTLE_MS = 140L;
    private static final String WORDMARK_TEXT = "SAFSATA";
    private static final String S_GLYPH_PATH =
            "M15.8 8.2C14.8 6.9 13.4 6.2 11.7 6.2C9.1 6.2 7.5 7.5 7.5 9.3C7.5 11.3 9.4 11.9 12.1 12.5"
                    + "C14.9 13.1 16.8 13.9 16.8 16C16.8 18 14.9 19.3 12 19.3C9.9 19.3 8.2 18.4 7.2 16.9";
    private static final String S_ARC_PATH = "M5.5 12.7A6.5 6.5 0 0 1 12 6.2";

    private static boolean installed;
    private static final List<WeakReference<Watcher>> WATCHERS = new ArrayList<>();

    private InstagramChromeLayout() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (!isMainActivity(a)) return;
                attach(a);
            }
            @Override public void onActivityStarted(Activity a) {
                if (!isMainActivity(a)) return;
                attach(a);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                try {
                    Window win = a.getWindow();
                    if (win != null && win.getDecorView() != null) {
                        View decor = win.getDecorView();
                        Object tag = decor.getTag(TAG_WATCHER);
                        if (tag instanceof Watcher) {
                            Watcher dead = (Watcher) tag;
                            if (dead.activeReservedTopBar != null) {
                                dead.restoreTopBarPadding(dead.activeReservedTopBar);
                                dead.activeReservedTopBar = null;
                            }
                            ViewTreeObserver vto = decor.getViewTreeObserver();
                            if (vto != null && vto.isAlive()) {
                                vto.removeOnPreDrawListener(dead);
                            }
                            decor.setTag(TAG_WATCHER, null);
                        }
                    }
                } catch (Throwable ignored) { }
                synchronized (WATCHERS) {
                    for (int i = WATCHERS.size() - 1; i >= 0; i--) {
                        Watcher w = WATCHERS.get(i).get();
                        if (w == null || w.activity == a) WATCHERS.remove(i);
                    }
                }
            }
        });
    }

    /** Forces immediate re-evaluation of logo, top bar, and bottom dock on attached activities. */
    public static void requestRefresh() {
        synchronized (WATCHERS) {
            for (int i = WATCHERS.size() - 1; i >= 0; i--) {
                Watcher w = WATCHERS.get(i).get();
                if (w == null) {
                    WATCHERS.remove(i);
                    continue;
                }
                w.forceNext = true;
            }
        }
    }

    static boolean isMainActivity(Activity a) {
        if (a == null) return false;
        String name = a.getClass().getName();
        return name.endsWith(".InstagramMainActivity") || name.equals("com.instagram.mainactivity.InstagramMainActivity");
    }

    /** Computes a responsive physical right-edge width (px) for the adaptive S badge. */
    static int badgeSlotPx(Context c) {
        int widthDp = c.getResources().getConfiguration().screenWidthDp;
        if (widthDp > 0 && widthDp < 340) return dp(c, 40);
        if (widthDp > 0 && widthDp < 400) return dp(c, 44);
        return dp(c, 48);
    }

    /** Finds the top bar container bounding the home logo, or null if not found. */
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

    /**
     * Resolves an adaptive, WCAG-contrast-verified color palette from the active
     * {@link SafsataThemes.ThemeSpec} and actual sampled surface luminance (no fixed purple).
     */
    static Palette resolvePalette(Context c, View surfaceHint) {
        SafsataThemes.ThemeSpec theme = SafsataThemes.current(c);
        int nightFlags = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean sysNight = nightFlags == Configuration.UI_MODE_NIGHT_YES;
        int sampledBg = sampleOpaqueBackground(surfaceHint, c);
        boolean hasSampled = sampledBg != Color.TRANSPARENT;

        boolean light;
        if (!theme.isDefault) {
            light = relLuminance(theme.bg) >= 0.45;
        } else if (hasSampled) {
            light = relLuminance(sampledBg) >= 0.45;
        } else {
            light = !sysNight;
        }

        int barBg = !theme.isDefault
                ? opaque(theme.card)
                : (hasSampled ? opaque(sampledBg) : (light ? 0xFFFFFFFF : 0xFF000000));

        int wordmarkColor = pickReadableText(
                light ? 0xFF0F172A : (theme.isDefault ? 0xFFFFFFFF : opaque(theme.text)),
                barBg,
                light
        );

        int badgeStart;
        int badgeEnd;
        int badgeBorder;
        int badgeSheen;
        int sColor;
        int sArcColor;
        int badgeRipple;
        int tabActiveBg;
        int tabActiveBorder;
        int tabIconActive;
        int tabIconInactive;
        int barDivider;

        if (theme.isDefault) {
            if (light) {
                badgeStart = 0xFFFFFFFF;
                badgeEnd = 0xFFEEF2F6;
                badgeBorder = 0x2E0F172A;
                badgeSheen = 0x66FFFFFF;
                sColor = 0xFF0F172A;
                sArcColor = 0xFF475569;
                badgeRipple = 0x1F0F172A;
                tabActiveBg = 0x100F172A;
                tabActiveBorder = 0x160F172A;
                tabIconActive = 0xFF0F172A;
                tabIconInactive = 0xFF64748B;
                barDivider = 0x1A0F172A;
            } else {
                badgeStart = 0xFF20232B;
                badgeEnd = 0xFF14161C;
                badgeBorder = 0x38FFFFFF;
                badgeSheen = 0x26FFFFFF;
                sColor = 0xFFFFFFFF;
                sArcColor = 0xFFCBD5E1;
                badgeRipple = 0x33FFFFFF;
                tabActiveBg = 0x16FFFFFF;
                tabActiveBorder = 0x1EFFFFFF;
                tabIconActive = 0xFFFFFFFF;
                tabIconInactive = 0xFFA1A1AA;
                barDivider = 0x22FFFFFF;
            }
        } else if (light) {
            // Automatic support for any future light custom ThemeSpec
            int card = opaque(theme.card);
            int accent = opaque(theme.accent);
            int accent2 = opaque(theme.accent2);
            badgeStart = blend(card, accent, 0.10f);
            badgeEnd = blend(opaque(theme.surface), accent2, 0.12f);
            badgeBorder = withAlpha(blend(accent, 0xFF0F172A, 0.25f), 0x66);
            badgeSheen = 0x55FFFFFF;
            sColor = ensureContrast(blend(accent, 0xFF0F172A, 0.35f), badgeStart, badgeEnd, 4.8, 0xFF0F172A);
            sArcColor = ensureContrast(accent, badgeStart, badgeEnd, 2.8, blend(sColor, badgeStart, 0.35f));
            badgeRipple = withAlpha(accent, 0x2E);
            tabActiveBg = withAlpha(accent, 0x1C);
            tabActiveBorder = withAlpha(accent, 0x33);
            tabIconActive = ensureContrast(accent, barBg, barBg, 4.5, 0xFF0F172A);
            tabIconInactive = ensureContrast(opaque(theme.sub), barBg, barBg, 3.0, 0xFF475569);
            barDivider = withAlpha(blend(accent, 0xFF0F172A, 0.30f), 0x22);
        } else {
            // Custom dark / AMOLED / colorful / minimal themes: harmonious gem-glass badge (no forced purple)
            int card = opaque(theme.card);
            int surface = opaque(theme.surface);
            int accent = opaque(theme.accent);
            int accent2 = opaque(theme.accent2);
            int text = opaque(theme.text);
            int sub = opaque(theme.sub);

            badgeStart = blend(surface, accent, theme.isAmoled ? 0.16f : 0.18f);
            badgeEnd = blend(card, accent2, theme.isAmoled ? 0.10f : 0.14f);
            int rimBase = blend(accent, text, 0.32f);
            badgeBorder = withAlpha(rimBase, theme.isAmoled ? 0x7A : 0x66);
            badgeSheen = 0x2BFFFFFF;

            // Keep letter S crisp & refined with strong contrast (>= 4.8:1) against both gradient ends
            int preferredS = blend(text, accent, 0.12f);
            sColor = ensureContrast(preferredS, badgeStart, badgeEnd, 4.8, 0xFFFFFFFF);
            sArcColor = ensureContrast(accent, badgeStart, badgeEnd, 3.0, blend(sColor, badgeStart, 0.35f));
            badgeRipple = withAlpha(accent, 0x42);

            tabActiveBg = withAlpha(accent, theme.isAmoled ? 0x28 : 0x24);
            tabActiveBorder = withAlpha(rimBase, 0x38);
            tabIconActive = ensureContrast(accent, barBg, barBg, 4.5, text);
            tabIconInactive = ensureContrast(sub, barBg, barBg, 3.0, blend(text, barBg, 0.35f));
            barDivider = withAlpha(rimBase, 0x26);
        }

        return new Palette(
                theme.id, SafsataThemes.generation(), sampledBg, light, theme.isDefault,
                barBg, barDivider, wordmarkColor,
                badgeStart, badgeEnd, badgeBorder, badgeSheen,
                sColor, sArcColor, badgeRipple,
                tabActiveBg, tabActiveBorder, tabIconActive, tabIconInactive
        );
    }

    static final class Palette {
        final String themeId;
        final int generation;
        final int sampledBg;
        final boolean light;
        final boolean isDefault;
        final int barBg;
        final int barDivider;
        final int wordmarkColor;
        final int badgeStart;
        final int badgeEnd;
        final int badgeBorder;
        final int badgeSheen;
        final int sColor;
        final int sArcColor;
        final int badgeRipple;
        final int tabActiveBg;
        final int tabActiveBorder;
        final int tabIconActive;
        final int tabIconInactive;

        Palette(String themeId, int generation, int sampledBg, boolean light, boolean isDefault,
                int barBg, int barDivider, int wordmarkColor,
                int badgeStart, int badgeEnd, int badgeBorder, int badgeSheen,
                int sColor, int sArcColor, int badgeRipple,
                int tabActiveBg, int tabActiveBorder, int tabIconActive, int tabIconInactive) {
            this.themeId = themeId;
            this.generation = generation;
            this.sampledBg = sampledBg;
            this.light = light;
            this.isDefault = isDefault;
            this.barBg = barBg;
            this.barDivider = barDivider;
            this.wordmarkColor = wordmarkColor;
            this.badgeStart = badgeStart;
            this.badgeEnd = badgeEnd;
            this.badgeBorder = badgeBorder;
            this.badgeSheen = badgeSheen;
            this.sColor = sColor;
            this.sArcColor = sArcColor;
            this.badgeRipple = badgeRipple;
            this.tabActiveBg = tabActiveBg;
            this.tabActiveBorder = tabActiveBorder;
            this.tabIconActive = tabIconActive;
            this.tabIconInactive = tabIconInactive;
        }

        boolean matches(Palette other) {
            return other != null
                    && themeId.equals(other.themeId)
                    && generation == other.generation
                    && sampledBg == other.sampledBg
                    && light == other.light
                    && isDefault == other.isDefault;
        }
    }

    /** Crisp geometric S badge drawable that adapts automatically to any {@link Palette}. */
    static final class SBadgeDrawable extends Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowArc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path sPath;
        private final Path arcPath;
        private final RectF cardRect = new RectF();
        private final RectF borderRect = new RectF();
        private final float density;

        private Palette palette;
        private float lastW = -1f, lastH = -1f;
        private int lastBgStart, lastBgEnd, lastSheen;

        SBadgeDrawable(float density, Palette initial) {
            this.density = density > 0f ? density : 2.75f;
            border.setStyle(Paint.Style.STROKE);

            sPaint.setStyle(Paint.Style.STROKE);
            sPaint.setStrokeWidth(2.55f);
            sPaint.setStrokeCap(Paint.Cap.ROUND);
            sPaint.setStrokeJoin(Paint.Join.ROUND);

            glowArc.setStyle(Paint.Style.STROKE);
            glowArc.setStrokeWidth(1.9f);
            glowArc.setStrokeCap(Paint.Cap.ROUND);

            Path p1 = SvgPath.parse(S_GLYPH_PATH);
            sPath = p1 != null ? p1 : new Path();
            Path p2 = SvgPath.parse(S_ARC_PATH);
            arcPath = p2 != null ? p2 : new Path();

            setPalette(initial);
        }

        void setPalette(Palette p) {
            if (p == null) return;
            if (p.matches(this.palette)) return;
            this.palette = p;
            border.setColor(p.badgeBorder);
            sPaint.setColor(p.sColor);
            glowArc.setColor(withAlpha(p.sArcColor, p.light ? 0xC2 : 0xD4));
            lastW = -1f; // rebuild gradient shaders on next draw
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

            float pad = Math.min(w, h) * 0.045f;
            cardRect.set(b.left + pad, b.top + pad, b.right - pad, b.bottom - pad);
            float cw = cardRect.width();
            float ch = cardRect.height();
            if (cw <= 0f || ch <= 0f) return;

            if (w != lastW || h != lastH
                    || lastBgStart != palette.badgeStart
                    || lastBgEnd != palette.badgeEnd
                    || lastSheen != palette.badgeSheen) {
                lastW = w;
                lastH = h;
                lastBgStart = palette.badgeStart;
                lastBgEnd = palette.badgeEnd;
                lastSheen = palette.badgeSheen;
                bg.setShader(new LinearGradient(
                        cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
                        palette.badgeStart, palette.badgeEnd, Shader.TileMode.CLAMP));
                sheen.setShader(new LinearGradient(
                        cardRect.left, cardRect.top, cardRect.right, cardRect.top + ch * 0.68f,
                        palette.badgeSheen, 0x00FFFFFF, Shader.TileMode.CLAMP));
            }

            float radius = Math.min(cw, ch) * 0.30f;
            canvas.drawRoundRect(cardRect, radius, radius, bg);
            canvas.drawRoundRect(cardRect, radius, radius, sheen);

            float sw = Math.max(1f, density * 0.9f);
            border.setStrokeWidth(sw);
            float half = sw * 0.5f;
            borderRect.set(cardRect.left + half, cardRect.top + half,
                    cardRect.right - half, cardRect.bottom - half);
            canvas.drawRoundRect(borderRect, Math.max(0f, radius - half), Math.max(0f, radius - half), border);

            canvas.save();
            float inset = Math.min(cw, ch) * 0.17f;
            float inner = Math.min(cw, ch) - 2f * inset;
            float scale = inner / 24f;
            float offsetX = cardRect.centerX() - inner * 0.5f;
            float offsetY = cardRect.centerY() - inner * 0.5f;
            canvas.translate(offsetX, offsetY);
            canvas.scale(scale, scale);
            canvas.drawPath(arcPath, glowArc);
            canvas.drawPath(sPath, sPaint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
            bg.setAlpha(alpha);
            sheen.setAlpha(alpha);
            border.setAlpha(alpha);
            glowArc.setAlpha(alpha);
            sPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            sPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Clean vector-rendered "SAFSATA" wordmark replacing Instagram's top-bar logo drawable. */
    static final class SafsataWordmarkDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final float spBasePx;
        private boolean rtl;
        private int color;
        private final Rect boundsMeasure = new Rect();

        SafsataWordmarkDrawable(Context c, int color, boolean rtl) {
            this.density = c.getResources().getDisplayMetrics().density;
            this.spBasePx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 19.5f, c.getResources().getDisplayMetrics());
            this.color = color;
            this.rtl = rtl;
            paint.setColor(color);
            paint.setSubpixelText(true);
            Typeface tf;
            try {
                tf = Typeface.create("sans-serif-black", Typeface.NORMAL);
            } catch (Throwable ignored) {
                tf = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
            }
            paint.setTypeface(tf != null ? tf : Typeface.DEFAULT_BOLD);
            paint.setFakeBoldText(false);
            if (Build.VERSION.SDK_INT >= 21) {
                paint.setLetterSpacing(0.08f);
            }
            paint.setTextSize(defaultTextSizePx());
        }

        private float defaultTextSizePx() {
            return Math.max(17f * density, Math.min(22f * density, spBasePx));
        }

        void update(int color, boolean rtl) {
            if (this.color == color && this.rtl == rtl) return;
            this.color = color;
            this.rtl = rtl;
            paint.setColor(color);
            invalidateSelf();
        }

        @Override public int getIntrinsicWidth() {
            paint.setTextSize(defaultTextSizePx());
            return Math.round(paint.measureText(WORDMARK_TEXT) + 8f * density);
        }

        @Override public int getIntrinsicHeight() {
            return Math.round(28f * density);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0f || h <= 0f) return;

            float textSize = Math.min(defaultTextSizePx(), Math.max(14f * density, h * 0.72f));
            paint.setTextSize(textSize);
            float measuredW = paint.measureText(WORDMARK_TEXT);
            float maxW = w - 2f * density;
            if (maxW > 0f && measuredW > maxW) {
                textSize *= (maxW / measuredW);
                paint.setTextSize(Math.max(12f * density, textSize));
                measuredW = paint.measureText(WORDMARK_TEXT);
            }

            paint.getTextBounds(WORDMARK_TEXT, 0, WORDMARK_TEXT.length(), boundsMeasure);
            float x = rtl ? (b.right - measuredW - density) : (b.left + density);
            float y = b.exactCenterY() - boundsMeasure.exactCenterY();
            canvas.drawText(WORDMARK_TEXT, x, y, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { /* keep theme-adaptive wordmark contrast */ }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static void attach(Activity a) {
        try {
            Window win = a.getWindow();
            if (win == null) return;
            View decor = win.getDecorView();
            if (decor == null) return;
            Watcher w = (Watcher) decor.getTag(TAG_WATCHER);
            if (w == null) {
                w = new Watcher(a);
                decor.setTag(TAG_WATCHER, w);
                decor.getViewTreeObserver().addOnPreDrawListener(w);
                synchronized (WATCHERS) {
                    WATCHERS.add(new WeakReference<>(w));
                }
            }
            w.forceNext = true;
            w.apply();
        } catch (Throwable t) {
            Diag.fail("ig.chrome.attach", t);
        }
    }

    private static final class BarPaddingSnap {
        final int left, top, right, bottom;
        final int minHeight;
        final int gravity;
        final int screenW;
        final int orientation;
        final Drawable origBg;

        BarPaddingSnap(View v, int screenW, int orientation) {
            this(v, screenW, orientation, v.getBackground());
        }

        BarPaddingSnap(View v, int screenW, int orientation, Drawable origBg) {
            left = v.getPaddingLeft();
            top = v.getPaddingTop();
            right = v.getPaddingRight();
            bottom = v.getPaddingBottom();
            minHeight = v.getMinimumHeight();
            gravity = (v instanceof LinearLayout) ? ((LinearLayout) v).getGravity() : -1;
            this.screenW = screenW;
            this.orientation = orientation;
            this.origBg = origBg;
        }
    }

    private static final class TabState {
        final int origMinW, origMinH;
        final int origPadL, origPadT, origPadR, origPadB;
        boolean pillApplied;
        boolean selected;
        int pillBg, pillBorder;
        int iconSize;

        TabState(View v) {
            origMinW = v.getMinimumWidth();
            origMinH = v.getMinimumHeight();
            origPadL = v.getPaddingLeft();
            origPadT = v.getPaddingTop();
            origPadR = v.getPaddingRight();
            origPadB = v.getPaddingBottom();
        }
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity activity;
        final WeakHashMap<View, BarPaddingSnap> topBarSnaps = new WeakHashMap<>();
        final WeakHashMap<View, BarPaddingSnap> tabBarSnaps = new WeakHashMap<>();
        final WeakHashMap<View, TabState> tabStates = new WeakHashMap<>();
        final WeakHashMap<View, SafsataWordmarkDrawable> wordmarks = new WeakHashMap<>();

        long lastRun;
        boolean forceNext = true;
        boolean loggedLogo;
        boolean loggedTabBar;
        int lastVisibleTabCount = -1;
        int lastScreenWidthPx = -1;
        Palette lastTopPalette;
        Palette lastTabPalette;
        View activeReservedTopBar;

        Watcher(Activity activity) {
            this.activity = activity;
        }

        int id(String name) {
            return activity.getResources().getIdentifier(name, "id", activity.getPackageName());
        }

        @Override public boolean onPreDraw() {
            long now = SystemClock.uptimeMillis();
            if (!forceNext && now - lastRun < THROTTLE_MS) return true;
            lastRun = now;
            forceNext = false;
            apply();
            return true;
        }

        void apply() {
            try {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                Window win = activity.getWindow();
                if (win == null) return;
                View decor = win.getDecorView();
                if (decor == null) return;

                // Only reserve top-bar space and swap wordmark when Instagram's home logo is
                // actually visible (prevents leaking paddingRight onto nested sub-pages like
                // comments, posts, or profiles opened inside the Home tab stack).
                View logo = firstVisible(decor, "title_logo", "title_logo_chevron_container");
                View feedTab = findById(decor, "feed_tab");
                boolean hasVisibleLogo = logo != null && logo.isShown();

                if (hasVisibleLogo) {
                    View topBar = findTopBarContainer(decor, logo, activity);
                    Palette topPalette = resolvePalette(activity, topBar != null ? topBar : decor);
                    lastTopPalette = topPalette;
                    applyWordmark(logo, topPalette);
                    if (topBar != null) {
                        applyTopBarReserve(topBar);
                    }
                } else if (activeReservedTopBar != null) {
                    restoreTopBarPadding(activeReservedTopBar);
                    activeReservedTopBar = null;
                }

                // Unify & rebalance Bottom Navigation Bar using its OWN sampled surface palette
                // so it never conflicts with InstagramThemeEngine or top-bar translucency.
                ViewGroup tabBar = findTabBar(decor, feedTab);
                if (tabBar != null && tabBar.isShown()) {
                    Palette tabPalette = resolvePalette(activity, tabBar);
                    boolean tabPaletteChanged = !tabPalette.matches(lastTabPalette);
                    lastTabPalette = tabPalette;
                    applyTabBar(tabBar, tabPalette, tabPaletteChanged);
                }
            } catch (Throwable t) {
                Diag.fail("ig.chrome.apply", t);
            }
        }

        private void applyWordmark(View anchor, Palette palette) {
            boolean rtl = anchor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

            // Search inside container if title_logo_chevron_container wraps an ImageView/TextView
            ImageView img = null;
            TextView tv = null;
            if (anchor instanceof ImageView) {
                img = (ImageView) anchor;
            } else if (anchor instanceof TextView) {
                tv = (TextView) anchor;
            } else if (anchor instanceof ViewGroup) {
                View innerLogo = findById(anchor, "title_logo");
                if (innerLogo instanceof ImageView) {
                    img = (ImageView) innerLogo;
                } else if (innerLogo instanceof TextView) {
                    tv = (TextView) innerLogo;
                } else {
                    img = findFirstLogoImage((ViewGroup) anchor);
                    if (img == null) tv = findFirstInstagramText((ViewGroup) anchor);
                }
            }

            if (img != null) {
                SafsataWordmarkDrawable wm = wordmarks.get(img);
                if (wm == null) {
                    wm = new SafsataWordmarkDrawable(activity, palette.wordmarkColor, rtl);
                    wordmarks.put(img, wm);
                } else {
                    wm.update(palette.wordmarkColor, rtl);
                }
                if (img.getDrawable() != wm) {
                    img.setImageDrawable(wm);
                    img.setScaleType(rtl ? ImageView.ScaleType.FIT_END : ImageView.ScaleType.FIT_START);
                    img.setAdjustViewBounds(true);
                    int minW = activity.getResources().getConfiguration().screenWidthDp < 340 ? 84 : 96;
                    img.setMinimumWidth(dp(activity, minW));
                    if (Build.VERSION.SDK_INT >= 21) {
                        img.setImageTintList(null);
                    }
                    img.clearColorFilter();
                    img.setContentDescription(WORDMARK_TEXT);
                    if (!loggedLogo) {
                        loggedLogo = true;
                        Trace.step("ig.chrome", "replaced title_logo ImageView with SAFSATA wordmark");
                    }
                } else {
                    ImageView.ScaleType wantScale = rtl ? ImageView.ScaleType.FIT_END : ImageView.ScaleType.FIT_START;
                    if (img.getScaleType() != wantScale) img.setScaleType(wantScale);
                    if (Build.VERSION.SDK_INT >= 21 && img.getImageTintList() != null) {
                        img.setImageTintList(null);
                    }
                    img.clearColorFilter();
                }
                suppressLogoDropdown(anchor, img);
            } else if (tv != null) {
                CharSequence current = tv.getText();
                if (current == null || !WORDMARK_TEXT.equals(current.toString())) {
                    String s = current == null ? "" : current.toString().toLowerCase(Locale.ROOT);
                    if (s.contains("instagram") || s.isEmpty()) {
                        tv.setText(WORDMARK_TEXT);
                        tv.setContentDescription(WORDMARK_TEXT);
                    }
                }
                if (tv.getCurrentTextColor() != palette.wordmarkColor) {
                    tv.setTextColor(palette.wordmarkColor);
                }
                tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                if (Build.VERSION.SDK_INT >= 21) {
                    tv.setLetterSpacing(0.06f);
                }
                if (!loggedLogo) {
                    loggedLogo = true;
                    Trace.step("ig.chrome", "replaced title_logo TextView with SAFSATA");
                }
                suppressLogoDropdown(anchor, tv);
            }
        }

        /**
         * Removes Instagram's unwanted Following/Favorites dropdown menu from the top-bar
         * SAFSATA wordmark and hides its chevron arrow, without affecting HomeButton's "S" badge
         * or the Home tab long-press (AppHomeSheet).
         */
        private void suppressLogoDropdown(View anchor, View logoLeaf) {
            if (logoLeaf != null) {
                disableClickIfLogo(logoLeaf);
            }
            if (anchor != null) {
                disableClickIfLogo(anchor);
                if (anchor instanceof ViewGroup) {
                    hideDropdownChevrons((ViewGroup) anchor);
                }
                Object parentObj = anchor.getParent();
                if (parentObj instanceof View) {
                    View parent = (View) parentObj;
                    String pName = safeIdName(parent);
                    if (pName.contains("title_logo") || pName.contains("logo_chevron") || pName.contains("title_logo_chevron")) {
                        disableClickIfLogo(parent);
                        if (parent instanceof ViewGroup) {
                            hideDropdownChevrons((ViewGroup) parent);
                        }
                    }
                }
            }
            if (logoLeaf != null && logoLeaf.getParent() instanceof View) {
                View p = (View) logoLeaf.getParent();
                String pName = safeIdName(p);
                if (pName.contains("title_logo") || pName.contains("logo_chevron")) {
                    disableClickIfLogo(p);
                    if (p instanceof ViewGroup) {
                        hideDropdownChevrons((ViewGroup) p);
                    }
                }
            }
        }

        private void disableClickIfLogo(View v) {
            if (v == null) return;
            v.setOnClickListener(null);
            v.setClickable(false);
            v.setFocusable(false);
            v.setLongClickable(false);
            v.setOnLongClickListener(null);
            if (Build.VERSION.SDK_INT >= 21) {
                v.setBackground(null);
            }
        }

        private void hideDropdownChevrons(ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View ch = g.getChildAt(i);
                String n = safeIdName(ch);
                if (n.contains("chevron") || n.contains("arrow") || n.contains("dropdown")) {
                    if (ch.getVisibility() != View.GONE) {
                        ch.setVisibility(View.GONE);
                    }
                    disableClickIfLogo(ch);
                } else if (ch instanceof ViewGroup && (n.contains("title_logo") || n.contains("logo_chevron"))) {
                    hideDropdownChevrons((ViewGroup) ch);
                }
            }
        }

        private ImageView findFirstLogoImage(ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View ch = g.getChildAt(i);
                if (ch instanceof ImageView && ch.getVisibility() == View.VISIBLE) {
                    String n = safeIdName(ch);
                    if (n.contains("chevron") || n.contains("arrow") || n.contains("dropdown")) continue;
                    return (ImageView) ch;
                }
            }
            return null;
        }

        private TextView findFirstInstagramText(ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View ch = g.getChildAt(i);
                if (ch instanceof TextView && ch.getVisibility() == View.VISIBLE) {
                    CharSequence t = ((TextView) ch).getText();
                    if (t != null && t.toString().toLowerCase(Locale.ROOT).contains("instagram")) {
                        return (TextView) ch;
                    }
                }
            }
            return null;
        }

        private void applyTopBarReserve(View topBar) {
            if (activeReservedTopBar != null && activeReservedTopBar != topBar) {
                restoreTopBarPadding(activeReservedTopBar);
            }
            activeReservedTopBar = topBar;

            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            int orientation = activity.getResources().getConfiguration().orientation;
            BarPaddingSnap snap = topBarSnaps.get(topBar);
            if (snap == null || snap.screenW != screenW || snap.orientation != orientation) {
                // If we already reserved padding before a rotation/resize, subtract the previous reserve cleanly
                int prevReserve = (snap != null) ? prevBadgeSlotPx(snap.screenW) : 0;
                if (snap != null && prevReserve > 0 && topBar.getPaddingRight() == snap.right + prevReserve) {
                    topBar.setPadding(snap.left, snap.top, snap.right, snap.bottom);
                }
                snap = new BarPaddingSnap(topBar, screenW, orientation);
                topBarSnaps.put(topBar, snap);
            }

            // Use physical right padding so the S badge sits cleanly at physical top-right
            // in both RTL (Arabic) and LTR (English) without covering Instagram's icons.
            int reserve = badgeSlotPx(activity);
            int targetRight = snap.right + reserve;
            if (topBar.getPaddingRight() != targetRight
                    || topBar.getPaddingLeft() != snap.left
                    || topBar.getPaddingTop() != snap.top
                    || topBar.getPaddingBottom() != snap.bottom) {
                topBar.setPadding(snap.left, snap.top, targetRight, snap.bottom);
            }
            int minBarH = dp(activity, 52);
            if (topBar.getMinimumHeight() < minBarH) {
                topBar.setMinimumHeight(minBarH);
            }
            if (topBar instanceof LinearLayout) {
                LinearLayout ll = (LinearLayout) topBar;
                if (ll.getOrientation() == LinearLayout.HORIZONTAL
                        && (ll.getGravity() & Gravity.VERTICAL_GRAVITY_MASK) != Gravity.CENTER_VERTICAL) {
                    ll.setGravity((ll.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK) | Gravity.CENTER_VERTICAL);
                }
            }
        }

        private int prevBadgeSlotPx(int screenWidthPx) {
            float density = activity.getResources().getDisplayMetrics().density;
            int widthDp = density > 0f ? Math.round(screenWidthPx / density) : 360;
            if (widthDp < 340) return dp(activity, 40);
            if (widthDp < 400) return dp(activity, 44);
            return dp(activity, 48);
        }

        private void restoreTopBarPadding(View topBar) {
            BarPaddingSnap snap = topBarSnaps.get(topBar);
            if (snap == null) return;
            topBar.setPadding(snap.left, snap.top, snap.right, snap.bottom);
            topBar.setMinimumHeight(snap.minHeight);
            if (topBar instanceof LinearLayout && snap.gravity >= 0) {
                ((LinearLayout) topBar).setGravity(snap.gravity);
            }
        }

        private ViewGroup findTabBar(View decor, View feedTab) {
            if (feedTab != null && feedTab.getParent() instanceof ViewGroup) {
                ViewGroup parent = (ViewGroup) feedTab.getParent();
                if (parent.getChildCount() >= 2) return parent;
            }
            String[] names = {"tab_bar", "main_tab_bar", "tab_bar_container"};
            for (String n : names) {
                View v = findById(decor, n);
                if (v instanceof ViewGroup) return (ViewGroup) v;
            }
            return null;
        }

        private void applyTabBar(ViewGroup tabBar, Palette palette, boolean paletteChanged) {
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            int orientation = activity.getResources().getConfiguration().orientation;
            BarPaddingSnap snap = tabBarSnaps.get(tabBar);
            if (snap == null || snap.screenW != screenW || snap.orientation != orientation) {
                Drawable preservedOrig = (snap != null && "ifl_tab_hairline".equals(tabBar.getTag(0x7f0f1f16)))
                        ? snap.origBg
                        : tabBar.getBackground();
                snap = new BarPaddingSnap(tabBar, screenW, orientation, preservedOrig);
                tabBarSnaps.put(tabBar, snap);
            }

            int minBarH = dp(activity, 54);
            if (tabBar.getMinimumHeight() < minBarH) {
                tabBar.setMinimumHeight(minBarH);
            }

            // Responsive horizontal centering on tablets / foldables so tabs stay balanced
            int maxBarContentW = dp(activity, 560);
            int extraSidePad = screenW > maxBarContentW ? (screenW - maxBarContentW) / 2 : 0;
            int baseSidePad = dp(activity, 8);
            int wantPadL = Math.max(snap.left, baseSidePad + extraSidePad);
            int wantPadR = Math.max(snap.right, baseSidePad + extraSidePad);
            int wantPadT = Math.max(snap.top, dp(activity, 4));
            int wantPadB = Math.max(snap.bottom, dp(activity, 4));
            if (tabBar.getPaddingLeft() != wantPadL
                    || tabBar.getPaddingRight() != wantPadR
                    || tabBar.getPaddingTop() != wantPadT
                    || tabBar.getPaddingBottom() != wantPadB) {
                tabBar.setPadding(wantPadL, wantPadT, wantPadR, wantPadB);
            }

            // Coordinate cleanly with InstagramThemeEngine so we never force a wrong solid color
            // onto Instagram Default's native tabBar background.
            if (paletteChanged || (tabBar.getBackground() == null && !palette.isDefault)) {
                applyTabBarHairlineIfSafe(tabBar, palette, snap);
            }

            List<View> visibleTabs = new ArrayList<>();
            for (int i = 0; i < tabBar.getChildCount(); i++) {
                View ch = tabBar.getChildAt(i);
                if (ch.getVisibility() == View.GONE) continue;
                if (!isLikelyTabView(ch)) continue;
                visibleTabs.add(ch);
            }
            if (visibleTabs.isEmpty()) return;

            int visibleCount = visibleTabs.size();
            boolean layoutNeedsUpdate = paletteChanged
                    || visibleCount != lastVisibleTabCount
                    || screenW != lastScreenWidthPx;
            lastVisibleTabCount = visibleCount;
            lastScreenWidthPx = screenW;

            int innerW = Math.max(0, (tabBar.getWidth() > 0 ? tabBar.getWidth() : screenW) - wantPadL - wantPadR);
            int slotGapH = dp(activity, visibleCount >= 5 ? 2 : 4);
            int tabIconDp = visibleCount >= 6 ? 22 : 24;
            int tabAvatarDp = tabIconDp + 2;

            if (tabBar instanceof LinearLayout) {
                LinearLayout ll = (LinearLayout) tabBar;
                if (ll.getOrientation() == LinearLayout.HORIZONTAL) {
                    if (Math.abs(ll.getWeightSum() - visibleCount) > 0.01f) {
                        ll.setWeightSum(visibleCount);
                    }
                    if ((ll.getGravity() & Gravity.VERTICAL_GRAVITY_MASK) != Gravity.CENTER_VERTICAL) {
                        ll.setGravity((ll.getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK) | Gravity.CENTER_VERTICAL);
                    }
                    for (View tab : visibleTabs) {
                        LinearLayout.LayoutParams lp;
                        if (tab.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                            lp = (LinearLayout.LayoutParams) tab.getLayoutParams();
                        } else {
                            lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                        }
                        boolean changedLp = false;
                        if (lp.width != 0) { lp.width = 0; changedLp = true; }
                        if (Math.abs(lp.weight - 1f) > 0.01f) { lp.weight = 1f; changedLp = true; }
                        if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT && lp.height < dp(activity, 48)) {
                            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                            changedLp = true;
                        }
                        if (lp.getMarginStart() != slotGapH || lp.getMarginEnd() != slotGapH) {
                            lp.setMarginStart(slotGapH);
                            lp.setMarginEnd(slotGapH);
                            changedLp = true;
                        }
                        if (lp.gravity != Gravity.CENTER) {
                            lp.gravity = Gravity.CENTER;
                            changedLp = true;
                        }
                        if (changedLp) {
                            tab.setLayoutParams(lp);
                        }
                    }
                }
            } else if (innerW > 0 && visibleCount >= 2 && tabBar instanceof FrameLayout) {
                // RTL/LTR-safe redistribution fallback using marginStart + Gravity.START
                int eachW = Math.max(dp(activity, 44), innerW / visibleCount);
                for (int i = 0; i < visibleTabs.size(); i++) {
                    View tab = visibleTabs.get(i);
                    ViewGroup.LayoutParams raw = tab.getLayoutParams();
                    if (!(raw instanceof FrameLayout.LayoutParams)) continue;
                    FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) raw;
                    int wantW = Math.max(dp(activity, 44), eachW - slotGapH * 2);
                    int wantStart = i * eachW + slotGapH;
                    int wantGravity = Gravity.START | Gravity.CENTER_VERTICAL;
                    if (flp.width != wantW
                            || flp.getMarginStart() != wantStart
                            || flp.leftMargin != 0
                            || flp.rightMargin != 0
                            || flp.gravity != wantGravity) {
                        flp.width = wantW;
                        flp.leftMargin = 0;
                        flp.rightMargin = 0;
                        flp.setMarginStart(wantStart);
                        flp.setMarginEnd(0);
                        flp.gravity = wantGravity;
                        tab.setLayoutParams(flp);
                    }
                }
            }

            // Unify heights, padding, icon sizes, and subtle theme-matched active pill per tab
            for (View tab : visibleTabs) {
                applyTabPolish(tab, palette, tabIconDp, tabAvatarDp, layoutNeedsUpdate);
            }

            if (!loggedTabBar) {
                loggedTabBar = true;
                Trace.step("ig.chrome", "unified bottom tab bar (" + visibleCount + " visible tabs)");
            }
        }

        private boolean isLikelyTabView(View ch) {
            String n = safeIdName(ch);
            if (n.contains("shadow") || n.contains("divider") || n.contains("spacer") || n.contains("indicator")) {
                return false;
            }
            if (n.endsWith("_tab") || n.contains("feed_tab") || n.contains("profile_tab")
                    || n.contains("search_tab") || n.contains("clips_tab")
                    || n.contains("direct_tab") || n.contains("creation_tab")
                    || n.contains("camera_tab")) {
                return true;
            }
            return ch.isClickable() || ch instanceof ViewGroup;
        }

        private void applyTabBarHairlineIfSafe(ViewGroup tabBar, Palette palette, BarPaddingSnap snap) {
            Drawable existing = tabBar.getBackground();
            boolean isOurLayer = existing instanceof LayerDrawable
                    && "ifl_tab_hairline".equals(tabBar.getTag(0x7f0f1f16));

            if (palette.isDefault) {
                // On Instagram Default: restore original non-color background if we previously wrapped it,
                // or keep Instagram's real ColorDrawable color untouched beneath a crisp hairline.
                if (isOurLayer) {
                    if (snap.origBg instanceof ColorDrawable) {
                        LayerDrawable ld = (LayerDrawable) existing;
                        if (ld.getNumberOfLayers() >= 2) {
                            Drawable base = ld.getDrawable(0);
                            Drawable line = ld.getDrawable(1);
                            if (base instanceof ColorDrawable) {
                                ((ColorDrawable) base).setColor(((ColorDrawable) snap.origBg).getColor());
                            }
                            if (line instanceof ColorDrawable) {
                                ((ColorDrawable) line).setColor(palette.barDivider);
                            }
                        }
                    } else {
                        tabBar.setBackground(snap.origBg);
                        tabBar.setTag(0x7f0f1f16, null);
                    }
                }
                return;
            }

            // On custom themes: keep LayerDrawable aligned with theme.card (matches InstagramThemeEngine)
            if (isOurLayer) {
                LayerDrawable ld = (LayerDrawable) existing;
                if (ld.getNumberOfLayers() >= 2) {
                    Drawable base = ld.getDrawable(0);
                    Drawable line = ld.getDrawable(1);
                    if (base instanceof ColorDrawable) {
                        ((ColorDrawable) base).setColor(palette.barBg);
                    }
                    if (line instanceof ColorDrawable) {
                        ((ColorDrawable) line).setColor(palette.barDivider);
                    }
                }
                return;
            }
            if (existing == null || existing instanceof ColorDrawable) {
                ColorDrawable base = new ColorDrawable(palette.barBg);
                ColorDrawable line = new ColorDrawable(palette.barDivider);
                LayerDrawable ld = new LayerDrawable(new Drawable[]{base, line});
                int linePx = Math.max(1, dp(activity, 1));
                ld.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
                ld.setLayerHeight(1, linePx);
                tabBar.setBackground(ld);
                tabBar.setTag(0x7f0f1f16, "ifl_tab_hairline");
            }
        }

        private void applyTabPolish(View tab, Palette palette, int iconDp, int avatarDp, boolean force) {
            TabState st = tabStates.get(tab);
            if (st == null) {
                st = new TabState(tab);
                tabStates.put(tab, st);
            }

            int minTouch = dp(activity, 48);
            if (tab.getMinimumWidth() < minTouch) tab.setMinimumWidth(minTouch);
            if (tab.getMinimumHeight() < minTouch) tab.setMinimumHeight(minTouch);

            int padV = dp(activity, 6);
            int padH = dp(activity, 4);
            if (tab.getPaddingTop() != padV || tab.getPaddingBottom() != padV
                    || tab.getPaddingLeft() != padH || tab.getPaddingRight() != padH) {
                tab.setPadding(padH, padV, padH, padV);
            }

            // Subtle active pill background (translucent so InstagramThemeEngine never overwrites it)
            boolean isSelected = tab.isSelected();
            if (force || !st.pillApplied || st.selected != isSelected
                    || st.pillBg != palette.tabActiveBg || st.pillBorder != palette.tabActiveBorder) {
                st.pillApplied = true;
                st.selected = isSelected;
                st.pillBg = palette.tabActiveBg;
                st.pillBorder = palette.tabActiveBorder;
                tab.setBackground(buildTabPillDrawable(palette, dp(activity, 16)));
            }

            // Center and normalize icon size inside each tab (leave profile avatar slightly larger & circular)
            boolean isProfileTab = safeIdName(tab).contains("profile");
            int targetPx = dp(activity, isProfileTab ? avatarDp : iconDp);
            if (force || st.iconSize != targetPx) {
                st.iconSize = targetPx;
                normalizeTabIcons(tab, targetPx, isProfileTab);
            }
        }

        private Drawable buildTabPillDrawable(Palette p, int radiusPx) {
            GradientDrawable active = new GradientDrawable();
            active.setShape(GradientDrawable.RECTANGLE);
            active.setCornerRadius(radiusPx);
            active.setColor(p.tabActiveBg);
            active.setStroke(Math.max(1, dp(activity, 1) / 2), p.tabActiveBorder);

            GradientDrawable idle = new GradientDrawable();
            idle.setShape(GradientDrawable.RECTANGLE);
            idle.setCornerRadius(radiusPx);
            idle.setColor(Color.TRANSPARENT);

            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{android.R.attr.state_selected}, active);
            states.addState(new int[]{android.R.attr.state_activated}, active);
            states.addState(new int[]{android.R.attr.state_pressed}, active);
            states.addState(new int[]{}, idle);

            if (Build.VERSION.SDK_INT >= 21) {
                GradientDrawable mask = new GradientDrawable();
                mask.setShape(GradientDrawable.RECTANGLE);
                mask.setCornerRadius(radiusPx);
                mask.setColor(Color.WHITE);
                return new RippleDrawable(ColorStateList.valueOf(p.badgeRipple), states, mask);
            }
            return states;
        }

        private void normalizeTabIcons(View v, int targetPx, boolean isProfileTab) {
            if (v instanceof ImageView) {
                ImageView iv = (ImageView) v;
                String name = safeIdName(iv);
                // Never resize notification red dots / small count badges
                if (name.contains("badge") || name.contains("dot") || name.contains("led") || name.contains("count")) {
                    return;
                }
                ViewGroup.LayoutParams lp = iv.getLayoutParams();
                if (lp != null && lp.width > 0 && lp.height > 0) {
                    int maxCur = Math.max(lp.width, lp.height);
                    // Only adjust primary tab icons (16dp..44dp), leave overlays alone
                    if (maxCur >= dp(activity, 16) && maxCur <= dp(activity, 44)) {
                        if (lp.width != targetPx || lp.height != targetPx) {
                            lp.width = targetPx;
                            lp.height = targetPx;
                            if (lp instanceof FrameLayout.LayoutParams) {
                                ((FrameLayout.LayoutParams) lp).gravity = Gravity.CENTER;
                            } else if (lp instanceof LinearLayout.LayoutParams) {
                                ((LinearLayout.LayoutParams) lp).gravity = Gravity.CENTER;
                            }
                            iv.setLayoutParams(lp);
                        }
                    }
                }
                if (!isProfileTab && !name.contains("avatar") && !name.contains("profile_pic")) {
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                }
                return;
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                if (g instanceof LinearLayout) {
                    ((LinearLayout) g).setGravity(Gravity.CENTER);
                }
                for (int i = 0; i < g.getChildCount(); i++) {
                    normalizeTabIcons(g.getChildAt(i), targetPx, isProfileTab);
                }
            }
        }

        private View findById(View root, String name) {
            int i = id(name);
            return i == 0 ? null : root.findViewById(i);
        }

        private View firstVisible(View root, String... names) {
            for (String n : names) {
                View v = findById(root, n);
                if (v != null && v.isShown()) return v;
            }
            return null;
        }
    }

    // ---- Color harmony & WCAG 2.1 contrast helpers ----

    private static int sampleOpaqueBackground(View v, Context c) {
        if (v != null) {
            for (View cur = v; cur != null; ) {
                int col = extractSolidColor(cur.getBackground());
                if (col != Color.TRANSPARENT && Color.alpha(col) >= 220) {
                    return opaque(col);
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
                    if (col != Color.TRANSPARENT && Color.alpha(col) >= 220) return opaque(col);
                }
            }
            TypedValue tv = new TypedValue();
            if (c.getTheme() != null && c.getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true)) {
                if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                    return opaque(tv.data);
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

    private static int opaque(int color) {
        return Color.rgb(Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int withAlpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int blend(int c1, int c2, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        float inv = 1f - t;
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * t);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * t);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * t);
        return Color.rgb(r, g, b);
    }

    private static int pickReadableText(int preferred, int bg, boolean light) {
        if (contrastRatio(preferred, bg) >= 4.5) return preferred;
        return light ? 0xFF0F172A : 0xFFFFFFFF;
    }

    private static int ensureContrast(int candidate, int bg1, int bg2, double minRatio, int fallback) {
        double worst = Math.min(contrastRatio(candidate, bg1), contrastRatio(candidate, bg2));
        if (worst >= minRatio) return opaque(candidate);
        boolean pushLight = relLuminance(blend(bg1, bg2, 0.5f)) < 0.45;
        int target = pushLight ? 0xFFFFFFFF : 0xFF0F172A;
        for (int step = 1; step <= 10; step++) {
            int adjusted = blend(candidate, target, step * 0.1f);
            if (Math.min(contrastRatio(adjusted, bg1), contrastRatio(adjusted, bg2)) >= minRatio) {
                return adjusted;
            }
        }
        return opaque(fallback);
    }

    static double contrastRatio(int c1, int c2) {
        double l1 = relLuminance(c1);
        double l2 = relLuminance(c2);
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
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
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }
}
