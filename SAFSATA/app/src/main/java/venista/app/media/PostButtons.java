package venista.app.media;

import venista.app.ui.TextActions;
import venista.app.R;
import android.graphics.drawable.GradientDrawable;
import android.app.AlertDialog;
import venista.app.ui.Txt;
import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import venista.app.diag.Diag;
import venista.app.features.Features;
import venista.app.ui.Icons;
import venista.app.ui.Overlay;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Download buttons that sit in the action bar of every post and on reels, and scroll with them.
 * Instagram keeps readable view id names, so posts are found by name.
 */
public final class PostButtons extends Overlay {
    private static final PostButtons INSTANCE = new PostButtons();

    private PostButtons() {}

    public static void start(Application application) {
        INSTANCE.install(application);
    }

    @Override protected boolean enabled(Activity a) {
        return Features.get(a, Features.POST_BUTTONS);
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        // an open comment sheet covers the feed, so no post buttons on top of it
        if (screen.first("comment_composer_edit_text", "layout_comment_thread_edittext", "comment_list_view") != null) return;
        // Only suppress feed post buttons when a fullscreen reel viewer is actually open.
        // Checking clips_video_container hid every feed post button whenever an inline reel appeared.
        if (screen.first("reel_viewer_root") != null) return;
        screen.collect(screen.decor, out, "row_feed_button_save");
        // every page of a carousel gets its own button, so each photo or video can be saved
        screen.collect(screen.decor, out, "carousel_image", "carousel_video_image");
    }

    @Override protected ImageView create(Screen screen, View anchor) {
        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(Icons.download());
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0x99000000);
        b.setBackground(circle);
        int pad = screen.dp(6);
        b.setPadding(pad, pad, pad, pad);
        b.setOnClickListener(v -> {
            int aid = anchor.getId();
            if (aid != 0 && (aid == screen.id("carousel_image") || aid == screen.id("carousel_video_image"))) {
                Icons.pop(v);
                MediaGrab.saveCarouselPage(screen.activity, anchor, aid == screen.id("carousel_video_image"));
                return;
            }
            if (anchor.getId() == screen.id("clips_video_container")) {
                new Saver(screen).onTap((ImageView) v, anchor);
                return;
            }
            String[] items = {Txt.s(R.string.ifl_post_save), Txt.s(R.string.ifl_post_caption)};
            new AlertDialog.Builder(screen.activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setItems(items, (d, which) -> {
                        if (which == 0) new Saver(screen).onTap((ImageView) v, anchor);
                        else TextActions.show(screen.activity, CaptionTools.caption(screen, anchor));
                    })
                    .show();
        });
        return b;
    }

    @Override protected boolean place(Screen screen, View anchor, int size, int[] out) {
        boolean rtl = anchor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        if (anchor.getId() == screen.id("clips_video_container")) {
            // the start side, high up: the reel's own buttons run down the other side
            out[0] = rtl ? screen.layer.getWidth() - size - screen.dp(14) : screen.dp(14);
            out[1] = (int) (screen.layer.getHeight() * 0.14f);
            return true;
        }
        int aid = anchor.getId();
        boolean page = aid != 0 && (aid == screen.id("carousel_image") || aid == screen.id("carousel_video_image"));
        // on a top corner of the picture, where no Instagram button sits
        View media = page ? anchor : new Saver(screen).mediaAbove(anchor);
        if (media == null) return false;
        // a carousel's pages carry their own buttons; the post's button would sit on top of them
        if (!page) {
            int mid = media.getId();
            if (mid != 0 && (mid == screen.id("carousel_image") || mid == screen.id("carousel_video_image"))) return false;
        }
        Rect visible = new Rect();
        if (!media.getGlobalVisibleRect(visible) || visible.width() < size + screen.dp(16) || visible.height() < size + screen.dp(20)) {
            return false;
        }
        int[] at = new int[2];
        screen.locate(media, at);
        int[] layerScreen = new int[2];
        screen.layer.getLocationOnScreen(layerScreen);
        int visTopInLayer = visible.top - layerScreen[1];
        int visBottomInLayer = visible.bottom - layerScreen[1];
        // Keep button inside the visible portion of the media even after scrolling past the top edge
        int desiredY = Math.max(at[1] + screen.dp(10), visTopInLayer + screen.dp(10));
        if (desiredY + size + screen.dp(6) > visBottomInLayer) return false;
        out[0] = rtl ? at[0] + media.getWidth() - size - screen.dp(10) : at[0] + screen.dp(10);
        out[1] = Math.max(0, desiredY);
        return true;
    }

    public static String tag(String url) {
        try {
            int i = url.indexOf("efg=");
            if (i < 0) return "";
            int end = url.indexOf('&', i);
            String raw = java.net.URLDecoder.decode(end < 0 ? url.substring(i + 4) : url.substring(i + 4, end), "UTF-8");
            byte[] bytes = android.util.Base64.decode(raw, android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP);
            return new String(bytes, "UTF-8").toUpperCase(Locale.US);
        } catch (Throwable t) {
            return "";
        }
    }

    /** Saves the photo or video of the post whose button was tapped. */
    private static final class Saver {
        private final Activity activity;
        private final Screen screen;
        private final Handler handler = new Handler(Looper.getMainLooper());

        Saver(Screen screen) {
            this.screen = screen;
            this.activity = screen.activity;
        }

        void onTap(ImageView b, View anchor) {
            Icons.pop(b);
            boolean reel = anchor.getId() == screen.id("clips_video_container");
            View media = reel ? null : mediaAbove(anchor);
            if (reel || (media != null && isVideoView(media))) MediaGrab.chooseVideo(activity, reel ? "CLIPS" : "FEED");
            else if (media != null) MediaGrab.savePhoto(activity, media);
            else toast("لم أجد المنشور");
        }

        int dp(int v) {
            return screen.dp(v);
        }

        boolean isVideoView(View v) {
            int i = v.getId();
            return i != 0 && (i == screen.id("carousel_video_image") || i == screen.id("video_container"));
        }

        /** The photo or video view of the same post: the closest one above the action bar. */
        View mediaAbove(View anchor) {
            List<View> found = new ArrayList<>();
            screen.collect(screen.decor, found, "row_feed_photo_imageview", "carousel_image", "carousel_video_image", "video_container");
            Rect ar = new Rect();
            anchor.getGlobalVisibleRect(ar);
            View best = null;
            int bestGap = Integer.MAX_VALUE;
            for (View m : found) {
                Rect r = new Rect();
                if (!m.getGlobalVisibleRect(r)) continue;
                int gap = ar.top - r.bottom;
                if (gap < -dp(40)) continue;           // below the action bar: another post
                int score = gap - r.width() * 4; // same height: the widest visible page wins
                if (score < bestGap) { bestGap = score; best = m; }
            }
            return best;
        }

        void toast(final String text) {
            handler.post(() -> Toast.makeText(activity, Txt.s(text), Toast.LENGTH_SHORT).show());
        }
    }
}
