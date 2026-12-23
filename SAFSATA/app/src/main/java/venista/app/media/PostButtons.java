package venista.app.media;

import android.app.Application;
import android.view.View;
import android.widget.ImageView;

import java.util.List;
import java.util.Locale;

import venista.app.ui.Overlay;

/**
 * Overlay buttons beside post Share/Comment/Save icons and on Reels columns are disabled by design.
 *
 * <p>Per user request, download and copy-link actions are no longer placed as fixed buttons next to
 * Instagram's action icons or as floating buttons on screen — they are accessed per item from each
 * post's or reel's own {@code ...} options menu (see {@code venista.app.ui.SheetExtras}).</p>
 *
 * <p>{@link #tag(String)} is retained because {@code UrlCatalog}, {@code MediaGrab}, and
 * {@code ReelInfo} use it to inspect media stream metadata.</p>
 */
public final class PostButtons extends Overlay {
    private static final PostButtons INSTANCE = new PostButtons();

    private PostButtons() {}

    public static void start(Application application) {
        // Intentionally disabled: no fixed or floating download buttons on feed/reels.
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        // Intentionally empty.
    }

    @Override protected ImageView create(Screen screen, View anchor) {
        return new ImageView(screen.activity);
    }

    @Override protected boolean place(Screen screen, View anchor, int size, int[] out) {
        return false;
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
}
