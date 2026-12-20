package venista.app.trace;

import venista.app.ui.Txt;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import venista.app.R;

/**
 * The floating red "REC" dot. It is added straight to the window and uses none of the overlay
 * machinery, so it still works when other buttons do not.
 */
final class RecorderButton {
    private static float savedX = -1, savedY = -1;

    static final class Bubble extends TextView {
        Bubble(Context c) { super(c); }
    }

    private RecorderButton() {}

    static void attach(Activity a) {
        try {
            if (a.getClass().getName().startsWith("venista.")) return;
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            View old = decor.findViewWithTag("ifl_rec");
            if (old != null) decor.removeView(old);
            if (!Trace.enabled()) return;
            float d = a.getResources().getDisplayMetrics().density;
            int size = Math.round(44 * d);
            Bubble b = new Bubble(a);
            b.setTag("ifl_rec");
            b.setText("REC");
            b.setTextSize(11);
            b.setTextColor(0xFFFFFFFF);
            b.setGravity(Gravity.CENTER);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(0xCCE11D48);
            b.setBackground(circle);
            b.setElevation(12 * d);
            decor.addView(b, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT));
            b.setTranslationX(savedX >= 0 ? savedX : 6 * d);
            b.setTranslationY(savedY >= 0 ? savedY : a.getResources().getDisplayMetrics().heightPixels * 0.45f);
            b.setOnTouchListener(new View.OnTouchListener() {
                private float x, y, startX, startY;
                private boolean moved;
                private long downAt;

                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        x = e.getRawX(); y = e.getRawY();
                        startX = v.getTranslationX(); startY = v.getTranslationY();
                        moved = false;
                        downAt = android.os.SystemClock.uptimeMillis();
                    } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                        if (Math.hypot(e.getRawX() - x, e.getRawY() - y) > 12 * d) moved = true;
                        if (moved) {
                            savedX = startX + e.getRawX() - x; savedY = startY + e.getRawY() - y;
                            v.setTranslationX(savedX); v.setTranslationY(savedY);
                        }
                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP && !moved) {
                        // a long hold sends the report straight away (saved in Download/Venista too)
                        if (android.os.SystemClock.uptimeMillis() - downAt > 600) {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                            Screens.snapshot(a, true);
                            share(a);
                        } else menu(a);
                    }
                    return true;
                }
            });
        } catch (Throwable t) {
            Trace.event("ERROR", "recorder button " + t);
        }
    }

    private static void menu(Activity a) {
        Screens.snapshot(a, true); // the screen as it was when the dot was tapped
        String[] items = {Txt.s(R.string.ifl_rec_problem), Txt.s(R.string.ifl_rec_share),
                Txt.s(R.string.ifl_rec_clear), Txt.s(R.string.ifl_rec_stop)};
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Txt.s(R.string.ifl_rec_title))
                .setItems(items, (dialog, which) -> {
                    if (which == 0) problem(a);
                    else if (which == 1) share(a);
                    else if (which == 2) Trace.clear();
                    else {
                        a.getSharedPreferences(Trace.PREFS, Context.MODE_PRIVATE).edit().putBoolean(Trace.KEY_TRACE, false).apply();
                        attach(a);
                    }
                })
                .show();
    }

    private static void problem(Activity a) {
        EditText input = new EditText(a);
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Txt.s(R.string.ifl_rec_problem))
                .setView(input)
                .setPositiveButton(Txt.s(android.R.string.ok), (d, w) -> Trace.note(input.getText().toString()))
                .setNeutralButton(Txt.s(R.string.ifl_rec_note_send), (d, w) -> { Trace.note(input.getText().toString()); share(a); })
                .setNegativeButton(Txt.s(android.R.string.cancel), null)
                .show();
    }

    private static void share(Activity a) {
        Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                String name = "venista_report_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt";
                byte[] bytes = Trace.report(app).getBytes(StandardCharsets.UTF_8);
                if (Build.VERSION.SDK_INT < 29) throw new IllegalStateException("Android 10+ needed");
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SAFSATA");
                Uri uri = app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                try (OutputStream out = app.getContentResolver().openOutputStream(uri)) {
                    out.write(bytes);
                }
                a.runOnUiThread(() -> {
                    Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    a.startActivity(Intent.createChooser(send, name));
                });
            } catch (Throwable t) {
                Trace.event("ERROR", "share " + t);
                a.runOnUiThread(() -> Toast.makeText(app, Txt.s(R.string.ifl_trace_failed), Toast.LENGTH_LONG).show());
            }
        }, "IflReport").start();
    }
}
