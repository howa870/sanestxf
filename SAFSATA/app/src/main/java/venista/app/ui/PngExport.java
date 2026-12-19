package venista.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.widget.Toast;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.font.FontManager;
import venista.app.media.UrlDownloader;

/** A message or comment as a see-through PNG, drawn with the chosen font and emoji. */
public final class PngExport {
    private static final int TEXT_SIZE = 56, MAX_WIDTH = 1000, PAD = 40;

    private PngExport() {}

    public static void show(Activity a, String text) {
        String[] items = {Txt.s(R.string.ifl_png_white), Txt.s(R.string.ifl_png_black),
                Txt.s(R.string.ifl_png_bubble), Txt.s(R.string.ifl_text_copy)};
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Txt.s(R.string.ifl_png_title))
                .setItems(items, (d, which) -> {
                    if (which == 3) TextActions.copy(a, text);
                    else save(a, text, which);
                })
                .show();
    }

    private static void save(Activity a, String text, int style) {
        try {
            Bitmap image = draw(text, style);
            Context app = a.getApplicationContext();
            new Thread(() -> {
                int message = R.string.ifl_comment_saved;
                try {
                    UrlDownloader.savePng(app, image);
                } catch (Throwable t) {
                    Diag.fail("png.error", t);
                    message = R.string.ifl_comment_failed;
                }
                int shown = message;
                a.runOnUiThread(() -> Toast.makeText(app, Txt.s(shown), Toast.LENGTH_SHORT).show());
            }, "IflPng").start();
        } catch (Throwable t) {
            Diag.fail("png.error", t);
            Toast.makeText(a, Txt.s(R.string.ifl_comment_failed), Toast.LENGTH_SHORT).show();
        }
    }

    /** style: 0 white text, 1 black text, 2 white text in a bubble. */
    private static Bitmap draw(String text, int style) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(TEXT_SIZE);
        paint.setTypeface(FontManager.map(Typeface.DEFAULT));
        paint.setColor(style == 1 ? 0xFF000000 : 0xFFFFFFFF);
        int width = Math.min(MAX_WIDTH, (int) Math.ceil(Layout.getDesiredWidth(text, paint)) + 1);
        StaticLayout layout = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setIncludePad(true).build();
        Bitmap out = Bitmap.createBitmap(width + 2 * PAD, layout.getHeight() + 2 * PAD, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        if (style == 2) {
            Paint bubble = new Paint(Paint.ANTI_ALIAS_FLAG);
            bubble.setColor(0xFF3797F0);
            canvas.drawRoundRect(new RectF(0, 0, out.getWidth(), out.getHeight()), 56, 56, bubble);
        }
        canvas.translate(PAD, PAD);
        layout.draw(canvas);
        return out;
    }
}
