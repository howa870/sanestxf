package venista.app.media;

import android.app.Application;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;

import venista.app.ui.Icons;
import venista.app.ui.Overlay;
import venista.app.ui.TextActions;
import venista.app.ui.ViewText;

/** A button in each post's action row that copies or translates that post's caption. */
public final class CaptionTools extends Overlay {
    private static final CaptionTools INSTANCE = new CaptionTools();

    private CaptionTools() {}

    public static void start(Application application) {
        INSTANCE.install(application);
    }

    @Override protected int sizeDp() {
        return 30;
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        if (screen.first("comment_composer_edit_text", "layout_comment_thread_edittext", "comment_list_view") != null) return;
        screen.collect(screen.decor, out, "row_feed_button_save");
    }

    @Override protected ImageView create(Screen screen, View save) {
        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(Icons.text());
        b.setOnClickListener(v -> {
            Icons.pop(v);
            TextActions.show(screen.activity, caption(screen, save));
        });
        return b;
    }

    @Override protected ViewGroup host(View save) {
        return save.getParent() instanceof ViewGroup ? (ViewGroup) save.getParent() : null;
    }

    @Override protected boolean placeInHost(Screen screen, View save, int size, int[] out) {
        boolean rtl = save.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int skip = screen.dp(8 + 34 + 8); // past the download button
        out[0] = rtl ? save.getRight() + skip : save.getLeft() - skip - size;
        out[1] = save.getTop() + (save.getHeight() - size) / 2;
        return true;
    }

    @Override protected boolean place(Screen screen, View save, int size, int[] out) {
        Rect visible = new Rect();
        if (!save.getGlobalVisibleRect(visible) || visible.height() < save.getHeight()) return false;
        boolean rtl = save.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        screen.locate(save, out);
        int skip = screen.dp(10 + 34 + 8); // past the download button
        out[0] = rtl ? out[0] + save.getWidth() + skip : out[0] - skip - size;
        out[1] += (save.getHeight() - size) / 2;
        return true;
    }

    /** The caption belonging to the post of this action row: the first one below it. */
    static String caption(Screen screen, View save) {
        List<View> found = new ArrayList<>();
        screen.collect(screen.decor, found, "row_feed_comment_textview_layout");
        Rect from = new Rect();
        save.getGlobalVisibleRect(from);
        View best = null;
        int bestTop = Integer.MAX_VALUE;
        for (View v : found) {
            Rect r = new Rect();
            if (v.getGlobalVisibleRect(r) && r.top >= from.top && r.top < bestTop && r.top - from.bottom < screen.dp(160)) {
                best = v;
                bestTop = r.top;
            }
        }
        return best == null ? "" : ViewText.of(best);
    }
}
