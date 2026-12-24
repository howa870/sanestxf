package venista.app.ui;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.features.Features;
import venista.app.media.MediaGrab;
import venista.app.media.StoryTools;

/**
 * Adds SAFSATA's per-item actions to Instagram's own "..." options menus (without altering or
 * crowding Instagram's native action bar buttons):
 *  - POST: Download post, Download all carousel pages, Copy post link, Post info
 *  - REEL: Download reel, Save sound, Copy reel link, Reel info
 *  - STORY: Save story, Copy link, Mentions, Save all stories
 *  - AUDIO: Save sound
 */
final class SheetExtras {
    private static final int DEFAULT_TINT = 0xFF0A84FF;

    private enum Kind { STORY, REEL, AUDIO, POST }

    private static PopupWindow popup;
    private static Kind shownFor;
    private static int shownY = Integer.MIN_VALUE;
    private static final Rect RECT = new Rect();

    private SheetExtras() {}

    /** Called on every MenuExtras tick with the current windows. */
    static void look(Activity a, List<View> roots) {
        View sheet = find(a, roots, "layout_container_bottom_sheet");
        Kind kind = null;
        if (sheet != null && find(a, roots, "layout_comment_thread_edittext_multiline") == null) {
            if (find(a, roots, "mimicry_menu_bottom_sheet_list") != null && find(a, roots, "reel_viewer_root") != null) {
                kind = Kind.STORY;
            } else if (find(a, roots, "action_sheet_container") != null) {
                if (find(a, roots, "clips_pivot_page_fragment") != null) kind = Kind.AUDIO;
                else if (find(a, roots, "clips_video_container") != null) kind = Kind.REEL;
                else if (find(a, roots, "row_feed_photo_imageview") != null || find(a, roots, "media_option_button") != null) kind = Kind.POST;
            }
        }
        if (kind == null) {
            dismiss();
            return;
        }
        sheet.getGlobalVisibleRect(RECT);
        show(a, roots, kind, RECT.top);
    }

    private static View find(Activity a, List<View> roots, String name) {
        int id = MenuExtras.id(a, name);
        if (id == 0) return null;
        for (View root : roots) {
            View v = root.findViewById(id);
            if (v != null && v.isShown() && v.getWidth() > 0 && v.getGlobalVisibleRect(RECT)) return v;
        }
        return null;
    }

    private static boolean isArabic(Activity a) {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || a.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static int accentColor(Activity a) {
        return SafsataStyle.palette(a).accent;
    }

    private static int dp(Activity a, int v) {
        return SafsataStyle.dp(a, v);
    }

    private static void show(Activity a, List<View> roots, Kind kind, int sheetTop) {
        int height = dp(a, 42);
        int y = Math.max(dp(a, 40), sheetTop - height - dp(a, 8));
        if (popup != null && shownFor == kind) {
            if (Math.abs(y - shownY) > 2) {
                shownY = y;
                try {
                    popup.update(0, y, -1, -1);
                } catch (Throwable ignored) { }
            }
            return;
        }
        dismiss();
        boolean ar = isArabic(a);
        boolean dlEnabled = Features.get(a, Features.POST_BUTTONS);
        boolean dark = SafsataStyle.isDark(a);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(a, 10), 0, dp(a, 10), 0);
        switch (kind) {
            case STORY:
                row.addView(pill(a, Txt.s(R.string.ifl_story_save), dark, () -> {
                    View media = find(a, roots, "reel_viewer_media_container");
                    if (media == null) media = find(a, roots, "reel_viewer_media_layout");
                    StoryTools.save(a, media);
                }));
                row.addView(pill(a, Txt.s(R.string.ifl_story_link), dark, () -> StoryTools.link(a)));
                row.addView(pill(a, Txt.s(R.string.ifl_story_mentions), dark, () -> StoryTools.mentions(a, find(a, roots, "reel_sticker_accessibility_container"))));
                row.addView(pill(a, Txt.s(R.string.ifl_bulk_all_stories), dark, () -> venista.app.media.BulkDownload.stories(a, venista.app.media.StoryMentionBadge.CURRENT_OWNER)));
                break;
            case REEL:
                if (dlEnabled) {
                    row.addView(pill(a, ar ? "تحميل الريل" : "Download Reel", dark, () -> MediaGrab.chooseVideo(a, "CLIPS")));
                    row.addView(pill(a, Txt.s(R.string.ifl_audio_save), dark, () -> MediaGrab.saveReelAudio(a)));
                    row.addView(pill(a, ar ? "نسخ رابط الريل" : "Copy Reel Link", dark, () -> MediaGrab.copyReelLink(a)));
                }
                row.addView(pill(a, Txt.s(R.string.ifl_reel_info), dark, () -> venista.app.media.ReelInfo.show(a, name -> find(a, roots, name))));
                break;
            case AUDIO:
                row.addView(pill(a, Txt.s(R.string.ifl_audio_save), dark, () -> MediaGrab.saveLatestAudio(a)));
                break;
            case POST: {
                final float tapY = venista.app.trace.Trace.lastDownY();
                if (dlEnabled) {
                    row.addView(pill(a, ar ? "تحميل المنشور" : "Download Post", dark, () -> MediaGrab.downloadPostAt(a, tapY)));
                    row.addView(pill(a, ar ? "تحميل كل الكاروسيل" : "Save Carousel", dark, () -> venista.app.media.BulkDownload.carousel(a, venista.app.media.PostInfo.author(a, tapY))));
                    row.addView(pill(a, ar ? "نسخ رابط المنشور" : "Copy Link", dark, () -> MediaGrab.copyPostLink(a, tapY)));
                }
                row.addView(pill(a, Txt.s(R.string.ifl_post_info), dark, () -> venista.app.media.PostInfo.show(a, tapY)));
                break;
            }
        }
        android.widget.HorizontalScrollView wrap = new android.widget.HorizontalScrollView(a);
        wrap.setHorizontalScrollBarEnabled(false);
        wrap.setFillViewport(true);
        wrap.addView(row, new android.widget.FrameLayout.LayoutParams(-2, -1));
        popup = new PopupWindow(wrap, -1, height, false);
        popup.setClippingEnabled(false);
        shownFor = kind;
        shownY = y;
        try {
            popup.showAtLocation(a.getWindow().getDecorView(), Gravity.TOP | Gravity.START, 0, y);
            Diag.note("sheet.extras", "shown in " + kind + " menu");
        } catch (Throwable t) {
            popup = null;
            shownFor = null;
            Diag.note("sheet.extras", "failed: " + t);
        }
    }

    private static TextView pill(Activity a, String labelText, boolean dark, Runnable action) {
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        TextView b = SafsataStyle.text(a, labelText, 12.5f, p.text, true);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        b.setSingleLine(true);
        b.setPadding(dp(a, 15), 0, dp(a, 15), 0);
        GradientDrawable shape = SafsataStyle.roundedBg(
                p.card,
                SafsataStyle.dpF(a, SafsataStyle.R_BTN_SM),
                SafsataStyle.withAlpha(p.accent, dark ? 0x55 : 0x38),
                SafsataStyle.strokePx(a));
        b.setBackground(SafsataStyle.ripple(a, shape, SafsataStyle.R_BTN_SM, dark));
        b.setElevation(dp(a, 2));
        SafsataStyle.applyPressScale(b);
        b.setOnClickListener(v -> {
            venista.app.trace.Trace.event("ACT", "SAFSATA menu action: " + labelText);
            SafsataStyle.applyTapFeedback(v);
            try {
                action.run();
            } catch (Throwable t) {
                Diag.note("sheet.error", android.util.Log.getStackTraceString(t));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
        lp.setMargins(dp(a, 4), 0, dp(a, 4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    static void dismiss() {
        PopupWindow p = popup;
        popup = null;
        shownFor = null;
        shownY = Integer.MIN_VALUE;
        if (p != null) {
            try {
                p.dismiss();
            } catch (Throwable ignored) { }
        }
    }
}
