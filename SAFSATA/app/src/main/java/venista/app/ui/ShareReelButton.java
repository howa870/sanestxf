package venista.app.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.features.Features;
import venista.app.media.DownloadProgress;
import venista.app.media.MediaGrab;

/**
 * Displays a luxury "تنزيل الريلز" / "Download Reel" button in Instagram's Reel share sheet
 * bottom action bar (replacing the Meta AI slot when located, or cleanly docked at the bottom
 * of the share sheet as a fail-soft fallback).
 *
 * Strictly gated by {@link Features#REEL_SHARE_DOWNLOAD} (default OFF).
 * Restores any temporarily hidden Meta AI view as soon as the sheet closes or the toggle is OFF.
 */
final class ShareReelButton {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Rect RECT = new Rect();
    private static final Rect ANCHOR_RECT = new Rect();
    private static final Map<View, Integer> HIDDEN_META_AI = new WeakHashMap<>();

    private static final String[] META_AI_IDS = {
            "meta_ai", "metaai", "ai_agent", "ask_meta_ai", "imagine_with_ai"
    };
    private static final String[] SHARE_SHEET_IDS = {
            "direct_share_sheet", "share_sheet", "direct_private_story_recipients",
            "recipient_picker", "direct_recipient", "clips_share_sheet", "direct_reshare"
    };

    private static PopupWindow popup;
    private static int lastX = Integer.MIN_VALUE;
    private static int lastY = Integer.MIN_VALUE;
    private static int lastW = -1;
    private static int lastH = -1;
    private static boolean listenerActive;
    private static DownloadProgress.StatusListener activeListener;
    private static Runnable resetLabel;

    private ShareReelButton() {}

    static void look(Activity a, List<View> roots) {
        if (a == null || roots == null || roots.isEmpty()) {
            dismiss();
            return;
        }
        if (!Features.get(a, Features.REEL_SHARE_DOWNLOAD)) {
            dismiss();
            return;
        }
        // Only activate while viewing Reels/Clips.
        boolean inReel = findVisible(a, roots, "clips_video_container") != null
                || findVisible(a, roots, "clips_viewer_view_pager") != null;
        if (!inReel) {
            dismiss();
            return;
        }
        // Skip comment sheets and the "..." action sheet (handled by SheetExtras).
        if (findVisible(a, roots, "layout_comment_thread_edittext_multiline") != null
                || findVisible(a, roots, "action_sheet_container") != null
                || findVisible(a, roots, "mimicry_menu_bottom_sheet_list") != null) {
            dismiss();
            return;
        }

        View sheet = findVisible(a, roots, "layout_container_bottom_sheet");
        if (sheet == null) {
            dismiss();
            return;
        }
        sheet.getGlobalVisibleRect(RECT);
        if (RECT.width() <= 0 || RECT.height() < dp(a, 180)) {
            dismiss();
            return;
        }

        View metaSlot = findMetaAiSlot(a, sheet, RECT);
        boolean isShareSheet = metaSlot != null || looksLikeShareSheet(sheet);
        if (!isShareSheet) {
            dismiss();
            return;
        }

        // Hide the Meta AI button temporarily while our Download Reel button occupies its slot.
        if (metaSlot != null) {
            if (!HIDDEN_META_AI.containsKey(metaSlot)) {
                HIDDEN_META_AI.put(metaSlot, metaSlot.getVisibility());
            }
            if (metaSlot.getVisibility() != View.INVISIBLE) {
                metaSlot.setVisibility(View.INVISIBLE);
            }
            metaSlot.getGlobalVisibleRect(ANCHOR_RECT);
            showOverRect(a, ANCHOR_RECT, true);
        } else {
            restoreHiddenViews();
            // Fail-soft fallback: compact pill docked at the bottom center of the share sheet.
            int pillW = dp(a, 148);
            int pillH = dp(a, 42);
            int x = RECT.left + Math.max(dp(a, 8), (RECT.width() - pillW) / 2);
            int bottomInset = Math.max(dp(a, 16), safeBottomGap(a));
            int y = Math.max(RECT.top + dp(a, 8), RECT.bottom - pillH - bottomInset);
            ANCHOR_RECT.set(x, y, x + pillW, y + pillH);
            showOverRect(a, ANCHOR_RECT, false);
        }
    }

    static void dismiss() {
        restoreHiddenViews();
        if (resetLabel != null) {
            MAIN.removeCallbacks(resetLabel);
            resetLabel = null;
        }
        if (listenerActive && activeListener != null) {
            try {
                DownloadProgress.removeListener(activeListener);
            } catch (Throwable ignored) { }
        }
        listenerActive = false;
        activeListener = null;
        PopupWindow p = popup;
        popup = null;
        lastX = Integer.MIN_VALUE;
        lastY = Integer.MIN_VALUE;
        lastW = -1;
        lastH = -1;
        if (p != null) {
            try {
                p.dismiss();
            } catch (Throwable ignored) { }
        }
    }

    private static void restoreHiddenViews() {
        if (HIDDEN_META_AI.isEmpty()) return;
        for (Map.Entry<View, Integer> entry : HIDDEN_META_AI.entrySet()) {
            View v = entry.getKey();
            Integer vis = entry.getValue();
            if (v != null && vis != null) {
                try {
                    v.setVisibility(vis);
                } catch (Throwable ignored) { }
            }
        }
        HIDDEN_META_AI.clear();
    }

    private static void showOverRect(final Activity a, Rect target, boolean slotMatched) {
        int h = Math.max(dp(a, 40), Math.min(dp(a, 54), target.height() > 0 ? target.height() : dp(a, 42)));
        int w = slotMatched
                ? Math.max(dp(a, 108), Math.min(dp(a, 168), Math.max(target.width(), dp(a, 128))))
                : Math.max(dp(a, 140), target.width());
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int x = target.centerX() - (w / 2);
        x = Math.max(dp(a, 8), Math.min(x, screenW - w - dp(a, 8)));
        int y = target.centerY() - (h / 2);

        if (popup != null && popup.isShowing()) {
            if (Math.abs(x - lastX) > 2 || Math.abs(y - lastY) > 2
                    || Math.abs(w - lastW) > 2 || Math.abs(h - lastH) > 2) {
                lastX = x;
                lastY = y;
                lastW = w;
                lastH = h;
                try {
                    popup.update(x, y, w, h);
                } catch (Throwable ignored) { }
            }
            return;
        }

        boolean ar = isArabic(a);
        boolean dark = SafsataStyle.isDark(a);
        View content = buildButton(a, ar, dark);
        PopupWindow pw = new PopupWindow(content, w, h, false);
        pw.setClippingEnabled(false);
        pw.setOutsideTouchable(false);
        try {
            pw.showAtLocation(a.getWindow().getDecorView(), Gravity.TOP | Gravity.START, x, y);
            popup = pw;
            lastX = x;
            lastY = y;
            lastW = w;
            lastH = h;
            Diag.note("share.reel_btn", slotMatched ? "shown in meta_ai slot" : "shown in share sheet bar");
        } catch (Throwable t) {
            Diag.note("share.reel_btn", "failed: " + t);
            restoreHiddenViews();
        }
    }

    private static View buildButton(final Activity a, final boolean ar, final boolean dark) {
        final String idleText = ar ? "تنزيل الريلز" : "Download Reel";
        final int gold = dark ? 0xFFF2D070 : 0xFF7B550A;
        final int bgFill = dark ? 0xEE18140E : 0xF7FFFDF7;
        final int border = dark ? 0xAAF0C649 : 0x99B8860B;

        final LinearLayout btn = new LinearLayout(a);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        btn.setPadding(dp(a, 12), 0, dp(a, 12), 0);

        final GradientDrawable shape = SafsataStyle.roundedBg(bgFill, dp(a, 21), border, SafsataStyle.strokePx(a));
        btn.setBackground(SafsataStyle.ripple(a, shape, 21, dark));
        if (Build.VERSION.SDK_INT >= 21) {
            btn.setElevation(dp(a, 5));
        }
        SafsataStyle.applyPressScale(btn);

        final ImageView icon = new ImageView(a);
        Drawable dl = Icons.download();
        if (dl != null) {
            dl = dl.mutate();
            dl.setTint(gold);
            icon.setImageDrawable(dl);
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(a, 16), dp(a, 16));
        ilp.setMarginEnd(dp(a, 6));
        btn.addView(icon, ilp);

        final TextView label = SafsataStyle.text(a, idleText, 12f, gold, true);
        label.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        label.setSingleLine(true);
        label.setGravity(Gravity.CENTER);
        btn.addView(label, new LinearLayout.LayoutParams(-2, -2));

        final boolean[] busy = {false};
        final Runnable restoreIdle = () -> {
            busy[0] = false;
            label.setText(idleText);
            label.setTextColor(gold);
            shape.setColor(bgFill);
            shape.setStroke(SafsataStyle.strokePx(a), border);
            btn.setEnabled(true);
        };

        final DownloadProgress.StatusListener listener = new DownloadProgress.StatusListener() {
            @Override public void onStarted(String title) {
                MAIN.post(() -> {
                    if (resetLabel != null) { MAIN.removeCallbacks(resetLabel); resetLabel = null; }
                    busy[0] = true;
                    label.setText(ar ? "جاري التحميل…" : "Downloading…");
                    label.setTextColor(gold);
                });
            }

            @Override public void onProgress(long done, long total) {
                MAIN.post(() -> {
                    if (!busy[0]) return;
                    if (total > 0) {
                        int pct = (int) Math.max(0L, Math.min(100L, (done * 100L) / total));
                        label.setText(ar ? ("تحميل " + pct + "%") : ("Saving " + pct + "%"));
                    }
                });
            }

            @Override public void onFinished(boolean ok, boolean cancelled, String message) {
                MAIN.post(() -> {
                    busy[0] = false;
                    if (resetLabel != null) { MAIN.removeCallbacks(resetLabel); resetLabel = null; }
                    if (cancelled) {
                        restoreIdle.run();
                        return;
                    }
                    label.setText(ok ? (ar ? "تم الحفظ ✓" : "Saved ✓") : (ar ? "فشل التحميل" : "Failed"));
                    label.setTextColor(ok ? (dark ? 0xFF8BE28B : 0xFF1A7A3A) : (dark ? 0xFFFF8A80 : 0xFFC62828));
                    resetLabel = () -> {
                        if (popup != null && popup.isShowing()) restoreIdle.run();
                    };
                    MAIN.postDelayed(resetLabel, 2200L);
                });
            }
        };

        if (listenerActive && activeListener != null) {
            try { DownloadProgress.removeListener(activeListener); } catch (Throwable ignored) { }
        }
        activeListener = listener;
        listenerActive = true;
        DownloadProgress.addListener(listener);

        btn.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            try {
                MediaGrab.chooseVideo(a, "CLIPS");
            } catch (Throwable t) {
                Diag.note("share.reel_btn", "download trigger failed: " + t);
                android.widget.Toast.makeText(a,
                        ar ? "تعذّر بدء تحميل الريلز" : "Could not start Reel download",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        return btn;
    }

    private static View findVisible(Activity a, List<View> roots, String idName) {
        int id = MenuExtras.id(a, idName);
        if (id == 0) return null;
        for (View root : roots) {
            View v = root.findViewById(id);
            if (v != null && v.isShown() && v.getWidth() > 0 && v.getGlobalVisibleRect(RECT)) return v;
        }
        return null;
    }

    private static boolean looksLikeShareSheet(View sheet) {
        return hasShareIdOrText(sheet, 0);
    }

    private static boolean hasShareIdOrText(View v, int depth) {
        if (v == null || depth > 14 || v.getVisibility() != View.VISIBLE) return false;
        if (v.getId() != View.NO_ID) {
            try {
                String name = v.getResources().getResourceEntryName(v.getId()).toLowerCase(Locale.ROOT);
                for (String key : SHARE_SHEET_IDS) {
                    if (name.contains(key)) return true;
                }
            } catch (Throwable ignored) { }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (hasShareIdOrText(g.getChildAt(i), depth + 1)) return true;
            }
        }
        return false;
    }

    /**
     * Searches strictly inside the lower half (bottom action bar) of the open share sheet for
     * the Meta AI action button so we never touch Meta AI entries anywhere else in Instagram.
     */
    private static View findMetaAiSlot(Activity a, View sheet, Rect sheetBounds) {
        int minTop = sheetBounds.top + (sheetBounds.height() / 2);
        return scanMetaAi(a, sheet, minTop, 0);
    }

    private static View scanMetaAi(Activity a, View v, int minTop, int depth) {
        if (v == null || depth > 18 || v.getVisibility() != View.VISIBLE) return null;
        boolean matched = false;

        if (v.getId() != View.NO_ID) {
            try {
                String name = v.getResources().getResourceEntryName(v.getId()).toLowerCase(Locale.ROOT);
                for (String token : META_AI_IDS) {
                    if (name.contains(token)) {
                        matched = true;
                        break;
                    }
                }
            } catch (Throwable ignored) { }
        }
        if (!matched) {
            CharSequence desc = v.getContentDescription();
            if (desc != null && containsMetaAi(desc.toString())) matched = true;
        }
        if (!matched && v instanceof TextView) {
            CharSequence txt = ((TextView) v).getText();
            if (txt != null && containsMetaAi(txt.toString())) matched = true;
        }

        if (matched && v.getGlobalVisibleRect(ANCHOR_RECT) && ANCHOR_RECT.top >= minTop) {
            // Prefer the compact clickable slot container holding the icon+label when available.
            View candidate = v;
            View cur = v;
            for (int up = 0; up < 3 && cur.getParent() instanceof View; up++) {
                View p = (View) cur.getParent();
                if (p.getGlobalVisibleRect(ANCHOR_RECT)
                        && ANCHOR_RECT.width() <= dp(a, 180)
                        && ANCHOR_RECT.height() <= dp(a, 110)
                        && ANCHOR_RECT.top >= minTop) {
                    if (p.isClickable()) {
                        candidate = p;
                        break;
                    }
                    candidate = p;
                    cur = p;
                } else {
                    break;
                }
            }
            return candidate;
        }

        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View found = scanMetaAi(a, g.getChildAt(i), minTop, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean containsMetaAi(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        String s = raw.toLowerCase(Locale.ROOT).trim();
        return s.contains("meta ai") || s.contains("metaai") || s.contains("اسأل meta ai");
    }

    private static int safeBottomGap(Activity a) {
        try {
            int resId = a.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            if (resId > 0) return a.getResources().getDimensionPixelSize(resId);
        } catch (Throwable ignored) { }
        return dp(a, 16);
    }

    private static boolean isArabic(Activity a) {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || a.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static int dp(Activity a, int v) {
        return SafsataStyle.dp(a, v);
    }
}
