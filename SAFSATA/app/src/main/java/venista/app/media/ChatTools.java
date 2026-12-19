package venista.app.media;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.widget.ImageView;

import java.util.List;

import venista.app.R;
import venista.app.ui.Icons;
import venista.app.ui.Overlay;
import venista.app.ui.ViewText;

/** Download buttons in chats: beside voice and photo bubbles, and inside the photo/video viewer. */
public final class ChatTools extends Overlay {
    private static final ChatTools INSTANCE = new ChatTools();
    private static final String[] VIEWERS = {"direct_visual_message_viewer_root_container", "media_viewer_container"};
    private static final String VOICE = "message_content_voice_bubble_container";

    private ChatTools() {}

    public static void start(Application application) {
        INSTANCE.install(application);
    }

    @Override protected int sizeDp() {
        return 32;
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        if (screen.first("reel_viewer_media_container", "reel_viewer_media_layout") != null) return;
        View viewer = screen.first(VIEWERS);
        // the container can sit there empty, so it only counts while it shows a photo or video
        if (viewer != null && (MediaGrab.largestImage(viewer) != null || MediaGrab.playsVideo(viewer))) {
            out.add(viewer);
            return;
        }
        screen.collect(screen.decor, out, VOICE, "message_content_visual_bubble_container",
                "message_content_visual_thumbnail_bubble_container", "message_content_multi_media_container");
    }

    private static boolean is(Screen screen, View v, String name) {
        return v.getId() == screen.id(name);
    }

    private static boolean isViewer(Screen screen, View v) {
        return is(screen, v, VIEWERS[0]) || is(screen, v, VIEWERS[1]);
    }

    @Override protected ImageView create(Screen screen, View anchor) {
        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(Icons.download());
        b.setOnClickListener(v -> {
            Icons.pop(v);
            Activity a = screen.activity;
            if (is(screen, anchor, VOICE)) DmMedia.saveVoiceLike(a, ViewText.of(anchor), 0);
            else if (isViewer(screen, anchor) && MediaGrab.playsVideo(anchor)) MediaGrab.saveEntry(a, newestVideo());
            else MediaGrab.savePicture(a, MediaGrab.largestImage(anchor));
        });
        return b;
    }

    @Override protected boolean place(Screen screen, View anchor, int size, int[] out) {
        screen.locate(anchor, out);
        if (isViewer(screen, anchor)) {
            out[0] = screen.dp(12);
            out[1] = (int) (screen.layer.getHeight() * 0.20f);
            return true;
        }
        // beside the bubble, on whichever side has room
        int right = out[0] + anchor.getWidth() + screen.dp(6);
        out[0] = right + size <= screen.layer.getWidth() ? right : out[0] - size - screen.dp(6);
        out[1] += (anchor.getHeight() - size) / 2;
        return out[0] >= 0;
    }

    private static UrlCatalog.Entry newestVideo() {
        List<UrlCatalog.Entry> videos = UrlCatalog.snapshot(UrlCatalog.Kind.VIDEO);
        return videos.isEmpty() ? null : videos.get(0);
    }
}
