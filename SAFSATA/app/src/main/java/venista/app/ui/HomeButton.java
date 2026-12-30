package venista.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.WeakHashMap;

import venista.app.R;
import venista.app.utils.AppInit;
import venista.app.utils.IntegrityGuard;
import venista.app.utils.SignatureGuard;

/**
 * Adaptive geometric "S" badge anchored at the physical top-right/left of Instagram's home top bar.
 * Colors, border, sheen, and letter contrast adapt automatically to light mode and dark mode via
 * {@link SafsataStyle}. Tapping ONLY the S badge opens a compact 3-button quick panel:
 * Settings, Appearance (Light/Dark via the unified engine), and an unimplemented placeholder slot.
 */
public final class HomeButton extends Overlay {
    private static final HomeButton INSTANCE = new HomeButton();
    private static final String ICON_SETTINGS_SVG =
            "M12 15A3 3 0 1 0 12 9A3 3 0 1 0 12 15Z "
                    + "M19.4 15A1.7 1.7 0 0 0 19.7 16.8L19.8 16.9A2 2 0 1 1 17 19.7L16.9 19.6A1.7 1.7 0 0 0 15.1 19.3"
                    + "A1.7 1.7 0 0 0 14 20.8V21A2 2 0 1 1 10 21V20.9A1.7 1.7 0 0 0 8.9 19.4A1.7 1.7 0 0 0 7.1 19.7"
                    + "L7 19.8A2 2 0 1 1 4.2 17L4.3 16.9A1.7 1.7 0 0 0 4.6 15.1A1.7 1.7 0 0 0 3.1 14H3A2 2 0 1 1 3 10"
                    + "H3.1A1.7 1.7 0 0 0 4.6 8.9A1.7 1.7 0 0 0 4.3 7.1L4.2 7A2 2 0 1 1 7 4.2L7.1 4.3A1.7 1.7 0 0 0 8.9 4.6"
                    + "H9A1.7 1.7 0 0 0 10 3.1V3A2 2 0 1 1 14 3V3.1A1.7 1.7 0 0 0 15 4.6A1.7 1.7 0 0 0 16.8 4.3L16.9 4.2"
                    + "A2 2 0 1 1 19.7 7L19.6 7.1A1.7 1.7 0 0 0 19.3 8.9V9A1.7 1.7 0 0 0 20.8 10H21A2 2 0 1 1 21 14H20.9"
                    + "A1.7 1.7 0 0 0 19.4 15Z";
    private static final String ICON_SUN_SVG =
            "M12 16A4 4 0 1 0 12 8A4 4 0 1 0 12 16Z "
                    + "M12 2V4 M12 20V22 M4.9 4.9L6.3 6.3 M17.7 17.7L19.1 19.1 "
                    + "M2 12H4 M20 12H22 M4.9 19.1L6.3 17.7 M17.7 6.3L19.1 4.9";
    private static final String ICON_MOON_SVG =
            "M20.4 14.8A8.5 8.5 0 0 1 9.2 3.6A8.5 8.5 0 1 0 20.4 14.8Z";
    private static final String ICON_GHOST_SVG =
            "M12 2.5C7.9 2.5 5 5.6 5 9.8V20.5L7.8 18.4L10.3 20.5L12 18.8L13.7 20.5L16.2 18.4L19 20.5V9.8C19 5.6 16.1 2.5 12 2.5Z"
                    + "M9.2 10.6A0.9 0.9 0 1 0 9.2 10.59Z M14.8 10.6A0.9 0.9 0 1 0 14.8 10.59Z";

    private static boolean panelLifecycleInstalled;
    private static final WeakHashMap<Activity, PopupWindow> OPEN_PANELS = new WeakHashMap<>();
    /** Screens where the logo was found at least once. */
    private final WeakHashMap<Activity, Boolean> sawLogo = new WeakHashMap<>();
    /** Live badge drawables keyed by Activity so theme changes update without recreating Views. */
    private final WeakHashMap<Activity, InstagramChromeLayout.SBadgeDrawable> badges = new WeakHashMap<>();
    /** WeakReference breaks the Activity -> ImageView -> Activity(mContext) cycle so GC can reclaim Activity. */
    private final WeakHashMap<Activity, WeakReference<ImageView>> buttons = new WeakHashMap<>();
    private final WeakHashMap<Activity, Integer> lastRipple = new WeakHashMap<>();
    private final WeakHashMap<Activity, Long> lastThemeCheck = new WeakHashMap<>();
    private final WeakHashMap<Activity, Integer> lastThemeGen = new WeakHashMap<>();

    private HomeButton() {}

    public static void start(Application application) {
        INSTANCE.install(application);
        if (!panelLifecycleInstalled && application != null) {
            panelLifecycleInstalled = true;
            application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityPaused(Activity a) { dismissPanel(a); }
                @Override public void onActivityDestroyed(Activity a) { dismissPanel(a); }
                @Override public void onActivityCreated(Activity a, Bundle b) { }
                @Override public void onActivityStarted(Activity a) { }
                @Override public void onActivityResumed(Activity a) { }
                @Override public void onActivityStopped(Activity a) { }
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            });
        }
    }

    @Override protected int sizeDp() {
        return 36;
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        if (!InstagramChromeLayout.isMainActivity(screen.activity)) return;
        View logo = screen.first("title_logo", "title_logo_chevron_container");
        if (logo != null) {
            sawLogo.put(screen.activity, true);
            out.add(logo);
        } else if (!sawLogo.containsKey(screen.activity)) {
            // fallback for builds without title_logo ids: keep settings reachable from home tab
            View tab = screen.first("feed_tab");
            if (tab != null && tab.isSelected()) out.add(tab);
        }
    }

    @Override protected ImageView create(Screen screen, View anchor) {
        View topBar = InstagramChromeLayout.findTopBarContainer(screen.decor, anchor, screen.activity);
        InstagramChromeLayout.Palette palette = InstagramChromeLayout.resolvePalette(
                screen.activity, topBar != null ? topBar : screen.decor);
        float density = screen.activity.getResources().getDisplayMetrics().density;
        InstagramChromeLayout.SBadgeDrawable badge = new InstagramChromeLayout.SBadgeDrawable(density, palette);

        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(badge);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setContentDescription(Txt.s(R.string.ifl_home_button));
        applyRipple(b, palette, density);
        b.setOnClickListener(v -> {
            Icons.pop(v);
            toggleQuickPanel(screen.activity, v);
        });

        badges.put(screen.activity, badge);
        buttons.put(screen.activity, new WeakReference<>(b));
        lastRipple.put(screen.activity, palette.badgeRipple);
        lastThemeGen.put(screen.activity, SafsataThemes.generation());
        lastThemeCheck.put(screen.activity, android.os.SystemClock.uptimeMillis());
        return b;
    }

    @Override protected boolean place(Screen screen, View anchor, int size, int[] out) {
        View topBar = InstagramChromeLayout.findTopBarContainer(screen.decor, anchor, screen.activity);
        refreshBadgeTheme(screen, topBar != null ? topBar : screen.decor);

        // Fallback when anchored directly to feed_tab
        if (anchor.getId() == screen.id("feed_tab")) {
            screen.locate(anchor, out);
            int maxX = Math.max(0, screen.layer.getWidth() - size - screen.dp(10));
            out[0] = Math.min(maxX, Math.max(screen.dp(10), screen.layer.getWidth() - size - screen.dp(10)));
            out[1] = Math.max(statusBarTop(screen) + screen.dp(8), out[1] - size - screen.dp(8));
            return true;
        }

        // Hide together with the logo when scrolling down hides the top bar
        Rect visible = new Rect();
        if (!anchor.getGlobalVisibleRect(visible) || visible.height() < anchor.getHeight() * 3 / 4) {
            return false;
        }

        int[] barPos = new int[2];
        int barLeft;
        int barTop;
        int barHeight;
        int barRight;
        if (topBar != null && topBar.getWidth() > 0 && topBar.getHeight() > 0) {
            screen.locate(topBar, barPos);
            barLeft = barPos[0];
            barTop = barPos[1];
            barHeight = topBar.getHeight();
            barRight = barPos[0] + topBar.getWidth();
        } else {
            screen.locate(anchor, barPos);
            barLeft = 0;
            barTop = barPos[1];
            barHeight = anchor.getHeight();
            barRight = screen.layer.getWidth() > 0
                    ? screen.layer.getWidth()
                    : screen.activity.getResources().getDisplayMetrics().widthPixels;
        }

        int minTop = statusBarTop(screen) + screen.dp(2);
        int targetY = Math.max(minTop, barTop + (barHeight - size) / 2);

        // Compute horizontal bounds of the wordmark anchor so S never overlaps it.
        int[] anchorPos = new int[2];
        screen.locate(anchor, anchorPos);
        int anchorLeft = anchorPos[0];
        int anchorRight = anchorPos[0] + anchor.getWidth();
        boolean anchorOnLeft = (anchorLeft + anchorRight) / 2 < (barLeft + barRight) / 2;

        // Collect horizontal bounds of native IG top-bar action buttons (e.g. +, heart, DM)
        // so the S badge never crowds or overlaps the Create (+) button.
        int gap = screen.dp(10);
        int edgePad = screen.dp(8);
        int minClearX = barLeft + edgePad;
        int maxClearX = barRight - size - edgePad;

        java.util.List<int[]> occupied = new java.util.ArrayList<>();
        if (topBar instanceof android.view.ViewGroup) {
            collectActionButtons((android.view.ViewGroup) topBar, anchor, screen, barTop, barTop + barHeight, occupied);
        }

        int targetX;
        if (anchorOnLeft) {
            // Place S calmly to the right of the wordmark, clearly separated from far-right icons (+ / heart / DM).
            int preferred = anchorRight + gap;
            int rightClusterLeft = barRight - edgePad;
            for (int[] box : occupied) {
                if (box[0] >= anchorRight - screen.dp(4) && box[0] < rightClusterLeft) {
                    rightClusterLeft = box[0];
                }
            }
            if (preferred + size + gap <= rightClusterLeft) {
                targetX = preferred;
            } else {
                // Fall back to the left side of the far-right action cluster with clear separation from +.
                int beforeCluster = rightClusterLeft - size - gap;
                targetX = Math.max(anchorRight + screen.dp(6), Math.min(maxClearX, beforeCluster));
            }
        } else {
            // RTL layout: wordmark sits on the right, action icons (+ / heart / DM) sit on the left.
            int preferred = anchorLeft - size - gap;
            int leftClusterRight = barLeft + edgePad;
            for (int[] box : occupied) {
                if (box[1] <= anchorLeft + screen.dp(4) && box[1] > leftClusterRight) {
                    leftClusterRight = box[1];
                }
            }
            if (preferred - gap >= leftClusterRight) {
                targetX = preferred;
            } else {
                int afterCluster = leftClusterRight + gap;
                targetX = Math.min(anchorLeft - size - screen.dp(6), Math.max(minClearX, afterCluster));
            }
        }

        // Extra nudge if the chosen slot still touches any visible action button (especially Create +).
        for (int pass = 0; pass < 4; pass++) {
            int hitIdx = -1;
            for (int i = 0; i < occupied.size(); i++) {
                int[] box = occupied.get(i);
                if (targetX + size + screen.dp(6) > box[0] && targetX - screen.dp(6) < box[1]) {
                    hitIdx = i;
                    break;
                }
            }
            if (hitIdx < 0) break;
            int[] hit = occupied.get(hitIdx);
            if (anchorOnLeft) {
                targetX = Math.max(anchorRight + screen.dp(6), hit[0] - size - gap);
            } else {
                targetX = Math.min(anchorLeft - size - screen.dp(6), hit[1] + gap);
            }
        }

        targetX = Math.max(minClearX, Math.min(maxClearX, targetX));
        out[0] = Math.max(0, targetX);
        out[1] = Math.max(0, targetY);
        return true;
    }

    private static void collectActionButtons(android.view.ViewGroup group, View anchor, Screen screen,
                                             int barTop, int barBottom, java.util.List<int[]> out) {
        int barH = Math.max(1, barBottom - barTop);
        int maxBtnW = screen.dp(72);
        int minBtnW = screen.dp(18);
        int[] loc = new int[2];
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == null || !child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            if (child == anchor || isAncestorOrDescendant(child, anchor)) continue;
            int w = child.getWidth();
            int h = child.getHeight();
            boolean looksLikeButton = w >= minBtnW && w <= maxBtnW && h >= minBtnW && h <= barH + screen.dp(8)
                    && (child.isClickable() || child instanceof ImageView);
            if (looksLikeButton) {
                screen.locate(child, loc);
                out.add(new int[]{loc[0], loc[0] + w});
            } else if (child instanceof android.view.ViewGroup) {
                collectActionButtons((android.view.ViewGroup) child, anchor, screen, barTop, barBottom, out);
            }
        }
    }

    private static boolean isAncestorOrDescendant(View a, View b) {
        for (Object p = b.getParent(); p instanceof View; p = ((View) p).getParent()) {
            if (p == a) return true;
        }
        for (Object p = a.getParent(); p instanceof View; p = ((View) p).getParent()) {
            if (p == b) return true;
        }
        return false;
    }

    private void refreshBadgeTheme(Screen screen, View surfaceHint) {
        InstagramChromeLayout.SBadgeDrawable badge = badges.get(screen.activity);
        if (badge == null) return;
        int gen = SafsataThemes.generation();
        long now = android.os.SystemClock.uptimeMillis();
        Integer prevGen = lastThemeGen.get(screen.activity);
        Long prevCheck = lastThemeCheck.get(screen.activity);
        if (prevGen != null && prevGen == gen && prevCheck != null && now - prevCheck < 200L) {
            return;
        }
        lastThemeGen.put(screen.activity, gen);
        lastThemeCheck.put(screen.activity, now);

        InstagramChromeLayout.Palette palette = InstagramChromeLayout.resolvePalette(screen.activity, surfaceHint);
        if (!palette.matches(badge.getPalette())) {
            badge.setPalette(palette);
            WeakReference<ImageView> ref = buttons.get(screen.activity);
            ImageView b = ref != null ? ref.get() : null;
            Integer prevRipple = lastRipple.get(screen.activity);
            if (b != null && (prevRipple == null || prevRipple != palette.badgeRipple)) {
                float density = screen.activity.getResources().getDisplayMetrics().density;
                applyRipple(b, palette, density);
                lastRipple.put(screen.activity, palette.badgeRipple);
            }
        }
    }

    private static void applyRipple(ImageView view, InstagramChromeLayout.Palette palette, float density) {
        if (Build.VERSION.SDK_INT >= 21) {
            GradientDrawable mask = new GradientDrawable();
            mask.setShape(GradientDrawable.RECTANGLE);
            mask.setCornerRadius(Math.max(8f, 11f * density));
            mask.setColor(Color.WHITE);
            view.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.badgeRipple), null, mask));
        } else {
            view.setBackground(null);
        }
    }

    private static int statusBarTop(Screen screen) {
        try {
            if (screen == null || screen.decor == null) return 0;
            android.view.WindowInsets insets = Build.VERSION.SDK_INT >= 23 ? screen.decor.getRootWindowInsets() : null;
            if (insets == null) return 0;
            if (Build.VERSION.SDK_INT >= 30) {
                return insets.getInsets(android.view.WindowInsets.Type.statusBars()).top;
            }
            return insets.getSystemWindowInsetTop();
        } catch (Throwable ignored) { }
        return 0;
    }

    private static void dismissPanel(Activity a) {
        if (a == null) return;
        PopupWindow pw = OPEN_PANELS.remove(a);
        if (pw != null) {
            try {
                if (pw.isShowing()) pw.dismiss();
            } catch (Throwable ignored) { }
        }
    }

    private static void toggleQuickPanel(final Activity a, final View anchor) {
        if (a == null || a.isFinishing() || a.isDestroyed() || anchor == null
                || !anchor.isAttachedToWindow() || a.getWindow() == null || a.getWindow().getDecorView() == null) return;
        PopupWindow existing = OPEN_PANELS.get(a);
        if (existing != null && existing.isShowing()) {
            dismissPanel(a);
            return;
        }
        dismissPanel(a);

        final boolean dark = SafsataStyle.isDark(a);
        final boolean ar = SafsataStyle.isArabic();
        final SafsataStyle.Palette p = SafsataStyle.palette(dark);

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        int pad = SafsataStyle.dp(a, 6);
        panel.setPadding(pad, pad, pad, pad);
        panel.setBackground(SafsataStyle.roundedBg(
                p.card,
                SafsataStyle.dpF(a, 16),
                p.stroke,
                SafsataStyle.strokePx(a)));
        panel.setElevation(SafsataStyle.dpF(a, 10));

        final PopupWindow pw = new PopupWindow(
                panel,
                SafsataStyle.dp(a, 188),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setOutsideTouchable(true);
        pw.setElevation(SafsataStyle.dpF(a, 10));
        pw.setOnDismissListener(() -> {
            if (OPEN_PANELS.get(a) == pw) OPEN_PANELS.remove(a);
        });

        // Button 1: Settings
        panel.addView(makePanelRow(
                a, p, dark,
                ICON_SETTINGS_SVG,
                ar ? "الإعدادات" : "Settings",
                p.text,
                1f,
                v -> {
                    dismissPanel(a);
                    if (!SignatureGuard.verifyOrDie(a, "home_button")
                            || !IntegrityGuard.verifyOrDie(a, "home_button")) {
                        Toast.makeText(
                                a.getApplicationContext(),
                                ar ? "تعذّر التحقق من سلامة التطبيق" : "App integrity check failed",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    AppInit.startVenista(a);
                }));

        panel.addView(makeDivider(a, p));

        // Button 2: Appearance (opens small Light / Dark chooser using unified engine)
        panel.addView(makePanelRow(
                a, p, dark,
                dark ? ICON_MOON_SVG : ICON_SUN_SVG,
                ar ? "المظهر" : "Appearance",
                p.text,
                1f,
                v -> {
                    dismissPanel(a);
                    showAppearancePicker(a);
                }));

        panel.addView(makeDivider(a, p));

        // Button 3: Ghost Mode (opens independent Ghost Mode privacy controls)
        boolean ghostActive = GhostModeSheet.anyActive(a);
        panel.addView(makePanelRow(
                a, p, dark,
                ICON_GHOST_SVG,
                ar ? "وضع الشبح 👻" : "Ghost Mode 👻",
                ghostActive ? (dark ? 0xFFE8C458 : 0xFF9A6F14) : p.text,
                1f,
                v -> {
                    dismissPanel(a);
                    GhostModeSheet.show(a);
                }));

        OPEN_PANELS.put(a, pw);

        // Position neatly below the S button without clipping off screen edges.
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int panelW = SafsataStyle.dp(a, 188);
        int margin = SafsataStyle.dp(a, 10);
        int desiredX = ar ? (loc[0] + anchor.getWidth() - panelW) : loc[0];
        desiredX = Math.max(margin, Math.min(screenW - panelW - margin, desiredX));
        int desiredY = loc[1] + anchor.getHeight() + SafsataStyle.dp(a, 8);

        try {
            View root = a.getWindow() != null ? a.getWindow().getDecorView() : anchor.getRootView();
            if (root != null && root.isAttachedToWindow()) {
                pw.showAtLocation(root, Gravity.NO_GRAVITY, desiredX, desiredY);
            } else {
                OPEN_PANELS.remove(a);
            }
        } catch (Throwable ignored) {
            OPEN_PANELS.remove(a);
        }
    }

    private static View makeDivider(Activity a, SafsataStyle.Palette p) {
        View d = new View(a);
        d.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.hairlinePx(a));
        lp.leftMargin = SafsataStyle.dp(a, 10);
        lp.rightMargin = SafsataStyle.dp(a, 10);
        d.setLayoutParams(lp);
        return d;
    }

    private static LinearLayout makePanelRow(Activity a, SafsataStyle.Palette p, boolean dark,
                                             String svgPath, String label, int color, float alpha,
                                             View.OnClickListener click) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setAlpha(alpha);
        int hPad = SafsataStyle.dp(a, 12);
        row.setPadding(hPad, 0, hPad, 0);
        row.setMinimumHeight(SafsataStyle.dp(a, 42));
        GradientDrawable base = SafsataStyle.roundedBg(Color.TRANSPARENT, SafsataStyle.dpF(a, 11), Color.TRANSPARENT, 0);
        row.setBackground(SafsataStyle.ripple(a, base, 11, dark));
        SafsataStyle.applyPressScale(row);

        ImageView icon = new ImageView(a);
        icon.setImageDrawable(new PanelIconDrawable(svgPath, color));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(SafsataStyle.dp(a, 18), SafsataStyle.dp(a, 18));
        ilp.setMarginEnd(SafsataStyle.dp(a, 10));
        row.addView(icon, ilp);

        TextView tv = SafsataStyle.text(a, label, 13.5f, color, true);
        tv.setSingleLine(true);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.dp(a, 42)));
        row.setOnClickListener(click);
        return row;
    }

    /** Small Light / Dark chooser wired directly to the existing unified theme engine. */
    private static void showAppearancePicker(final Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        final boolean ar = SafsataStyle.isArabic();
        final String[] keys = {SafsataStyle.MODE_LIGHT, SafsataStyle.MODE_DARK};
        final String[] labels = {
                ar ? "الوضع النهاري" : "Light Mode",
                ar ? "الوضع الليلي" : "Dark Mode"
        };
        int checked = SafsataStyle.isDark(a) ? 1 : 0;
        try {
            new AlertDialog.Builder(a, SafsataStyle.dialogTheme(a))
                    .setTitle(ar ? "المظهر" : "Appearance")
                    .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                        String selected = keys[which];
                        try { dialog.dismiss(); } catch (Throwable ignored) { }
                        if (a.isFinishing() || a.isDestroyed()) return;
                        SafsataStyle.setMode(a, selected);
                        Toast.makeText(
                                a.getApplicationContext(),
                                SafsataStyle.MODE_LIGHT.equals(selected)
                                        ? (ar ? "تم تفعيل الوضع النهاري" : "Light mode enabled")
                                        : (ar ? "تم تفعيل الوضع الليلي" : "Dark mode enabled"),
                                Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                    .show();
        } catch (Throwable ignored) { }
    }

    private static final class PanelIconDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path;

        PanelIconDrawable(String svg, int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.9f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            Path parsed = SvgPath.parse(svg);
            path = parsed != null ? parsed : new Path();
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            canvas.save();
            float scale = Math.min(b.width(), b.height()) / 24f;
            canvas.translate(b.centerX() - 12f * scale, b.centerY() - 12f * scale);
            canvas.scale(scale, scale);
            canvas.drawPath(path, paint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

