package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.WeakHashMap;

import venista.app.R;
import venista.app.utils.AppInit;

/**
 * Adaptive geometric "S" badge anchored at the physical top-right of Instagram's home top bar.
 * Colors, border, sheen, and letter contrast adapt automatically to light mode, dark mode, and
 * all custom {@link SafsataThemes} palettes. Keeps {@link AppInit#startVenista()} intact.
 */
public final class HomeButton extends Overlay {
    private static final HomeButton INSTANCE = new HomeButton();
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
            AppInit.startVenista();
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
            if (Build.VERSION.SDK_INT >= 30 && screen.decor.getRootWindowInsets() != null) {
                return screen.decor.getRootWindowInsets()
                        .getInsets(android.view.WindowInsets.Type.statusBars()).top;
            }
            if (Build.VERSION.SDK_INT >= 23 && screen.decor.getRootWindowInsets() != null) {
                return screen.decor.getRootWindowInsets().getSystemWindowInsetTop();
            }
        } catch (Throwable ignored) { }
        return 0;
    }
}

