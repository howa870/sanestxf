package venista.app.media;

import venista.app.ui.Txt;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.ui.Icons;
import venista.app.ui.Overlay;

/** A small button on every comment: copy its text, or save it as a picture exactly as shown. */
public final class CommentTools extends Overlay {
    private static final CommentTools INSTANCE = new CommentTools();

    private CommentTools() {}

    public static void start(Application application) {
        INSTANCE.install(application);
    }

    @Override protected int sizeDp() {
        return 22;
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        View list = screen.first("comment_list_view");
        if (list instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) list;
            for (int i = 0; i < g.getChildCount(); i++) {
                View row = g.getChildAt(i);
                if (row.isShown() && row.getHeight() >= screen.dp(40) && row.getHeight() <= screen.dp(600)) out.add(row);
            }
        }
        if (out.isEmpty()) {
            List<View> texts = new ArrayList<>();
            screen.collect(screen.decor, texts, "row_comment_textview_comment");
            for (View t : texts) if (t.getParent() instanceof View) out.add((View) t.getParent());
        }
    }

    @Override protected ImageView create(Screen screen, View row) {
        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(Icons.more());
        b.setAlpha(0.85f);
        b.setOnClickListener(v -> menu(screen, row));
        return b;
    }

    @Override protected boolean place(Screen screen, View row, int size, int[] out) {
        Rect visible = new Rect();
        if (!row.getGlobalVisibleRect(visible)) return false;
        boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        screen.locate(row, out);
        // under the avatar, where comment rows are empty
        int y = Math.min(screen.dp(48), row.getHeight() - size);
        if (y + size > visible.height() && visible.height() < row.getHeight()) return false;
        out[0] += rtl ? row.getWidth() - size - screen.dp(18) : screen.dp(18);
        out[1] += Math.max(0, y);
        return true;
    }

    private void menu(Screen screen, View row) {
        Context c = screen.activity;
        String copyLabel = venista.app.ui.SafsataStyle.isArabic() ? "نسخ التعليق" : "Copy comment";
        String[] items = {copyLabel, Txt.s(R.string.ifl_comment_image)};
        new AlertDialog.Builder(c, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) copy(screen, row);
                    else capture(screen, row);
                })
                .show();
    }

    private void copy(Screen screen, View row) {
        List<View> body = new ArrayList<>();
        screen.collect(row, body, "row_comment_textview_comment", "comment_textview");
        String text = venista.app.ui.ViewText.of(body.isEmpty() ? row : body.get(0));
        if (text.length() == 0) {
            toast(screen, R.string.ifl_comment_no_text);
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) screen.activity.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("comment", text));
        toast(screen, R.string.ifl_comment_copied);
    }

    /** Copies the comment's pixels from the screen, so fonts, avatar and layout are exact. */
    private void capture(Screen screen, View row) {
        Rect area = new Rect();
        if (!row.getGlobalVisibleRect(area) || area.height() < row.getHeight()) {
            toast(screen, R.string.ifl_comment_scroll);
            return;
        }
        Handler handler = new Handler(Looper.getMainLooper());
        screen.layer.setVisibility(View.INVISIBLE);
        // give the screen a moment to redraw without the buttons and the dialog
        handler.postDelayed(() -> {
            try {
                Rect r = new Rect();
                row.getGlobalVisibleRect(r);
                Bitmap shot = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888);
                PixelCopy.request(screen.activity.getWindow(), r, shot, result -> {
                    screen.layer.setVisibility(View.VISIBLE);
                    if (result != PixelCopy.SUCCESS) {
                        toast(screen, R.string.ifl_comment_failed);
                        return;
                    }
                    save(screen, frame(shot, screen.dp(16)));
                }, handler);
            } catch (Throwable t) {
                screen.layer.setVisibility(View.VISIBLE);
                Diag.fail("comment.error", t);
                toast(screen, R.string.ifl_comment_failed);
            }
        }, 350);
    }

    /** Adds a margin in the comment's own background colour. */
    private Bitmap frame(Bitmap shot, int margin) {
        Bitmap out = Bitmap.createBitmap(shot.getWidth() + 2 * margin, shot.getHeight() + 2 * margin, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(shot.getPixel(1, 1));
        canvas.drawBitmap(shot, margin, margin, null);
        return out;
    }

    private void save(Screen screen, Bitmap image) {
        Context app = screen.activity.getApplicationContext();
        new Thread(() -> {
            int message = R.string.ifl_comment_saved;
            try {
                UrlDownloader.savePng(app, image);
            } catch (Throwable t) {
                Diag.fail("comment.error", t);
                message = R.string.ifl_comment_failed;
            }
            final int shown = message;
            new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app, Txt.s(shown), Toast.LENGTH_SHORT).show());
        }, "IflCommentSave").start();
    }

    private void toast(Screen screen, int res) {
        Toast.makeText(screen.activity, Txt.s(res), Toast.LENGTH_SHORT).show();
    }
}
