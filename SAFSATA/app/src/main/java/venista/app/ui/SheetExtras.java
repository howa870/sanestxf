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

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.media.MediaGrab;
import venista.app.media.StoryTools;

/**
 * Adds Venista's actions to Instagram's own "..." menus, as a row of buttons on the top edge of
 * the menu: save / copy link in a story's or highlight's menu, save video / save sound in a
 * reel's menu, and save sound in an audio page's menu. Comment sheets and every other sheet are
 * left alone. Driven by MenuExtras' tick, so it costs nothing extra.
 */
final class SheetExtras {
    private static final int TINT = 0xFF7B5CFA;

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

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private static void show(Activity a, List<View> roots, Kind kind, int sheetTop) {
        int height = dp(a, 44);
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
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        switch (kind) {
            case STORY:
                row.addView(pill(a, R.string.ifl_story_save, () -> {
                    View media = find(a, roots, "reel_viewer_media_container");
                    if (media == null) media = find(a, roots, "reel_viewer_media_layout");
                    StoryTools.save(a, media);
                }));
                row.addView(pill(a, R.string.ifl_story_link, () -> StoryTools.link(a)));
                row.addView(pill(a, R.string.ifl_story_mentions, () -> StoryTools.mentions(a, find(a, roots, "reel_sticker_accessibility_container"))));
                row.addView(pill(a, R.string.ifl_bulk_all_stories, () -> venista.app.media.BulkDownload.stories(a, venista.app.media.StoryMentionBadge.CURRENT_OWNER)));
                break;
            case REEL:
                row.addView(pill(a, R.string.ifl_reel_save, () -> MediaGrab.chooseVideo(a, "CLIPS")));
                row.addView(pill(a, R.string.ifl_audio_save, () -> MediaGrab.saveReelAudio(a)));
                row.addView(pill(a, R.string.ifl_reel_info, () -> venista.app.media.ReelInfo.show(a, name -> find(a, roots, name))));
                break;
            case AUDIO:
                row.addView(pill(a, R.string.ifl_audio_save, () -> MediaGrab.saveLatestAudio(a)));
                break;
            case POST: {
                final float tapY = venista.app.trace.Trace.lastDownY();
                row.addView(pill(a, R.string.ifl_post_info, () -> venista.app.media.PostInfo.show(a, tapY)));
                row.addView(pill(a, R.string.ifl_bulk_all_pages, () -> venista.app.media.BulkDownload.carousel(a, venista.app.media.PostInfo.author(a, tapY))));
                break;
            }
        }
        // more buttons than fit: the row scrolls sideways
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

    private static TextView pill(Activity a, int label, Runnable action) {
        TextView b = new TextView(a);
        b.setText(Txt.s(label));
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(14);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(a, 18), 0, dp(a, 18), 0);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(TINT);
        shape.setCornerRadius(dp(a, 22));
        b.setBackground(shape);
        b.setElevation(dp(a, 6));
        b.setOnClickListener(v -> {
            venista.app.trace.Trace.event("ACT", "SAFSATA button: " + Txt.s(label));
            Icons.pop(v);
            try {
                action.run();
            } catch (Throwable t) {
                Diag.note("sheet.error", android.util.Log.getStackTraceString(t));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
        lp.setMargins(dp(a, 6), 0, dp(a, 6), 0);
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
