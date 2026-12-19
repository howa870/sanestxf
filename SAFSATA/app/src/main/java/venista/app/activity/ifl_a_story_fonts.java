package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import venista.app.R;
import venista.app.story.StoryFonts;
import venista.app.ui.Txt;

/**
 * Adds and removes story fonts. Any number of files can be picked at once, or a whole folder.
 * The list recycles its rows and each preview opens its font in the background, so the screen
 * scrolls freely with thousands of fonts.
 */
public class ifl_a_story_fonts extends Activity {
    private static final int REQ_FILES = 5101;
    private static final int REQ_FOLDER = 5102;

    private List<File> fonts = Collections.emptyList();
    private TextView status;
    private ProgressBar progress;
    private Button addFiles, addFolder, deleteAll;
    private Adapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Instagram's own theme lacks attributes plain views need, so use a framework theme.
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#000000"));
        root.setPadding(dp(12), dp(36), dp(12), dp(8));

        root.addView(text(Txt.s(R.string.ifl_sf_title), 22, Color.WHITE, true));
        root.addView(text(Txt.s(R.string.ifl_sf_hint), 12, Color.parseColor("#98989F"), false));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        addFiles = button(R.string.ifl_sf_add_files, v -> pickFiles());
        addFolder = button(R.string.ifl_sf_add_folder, v -> pickFolder());
        deleteAll = button(R.string.ifl_sf_delete_all, v -> confirmDeleteAll());
        buttons.addView(addFiles, new LinearLayout.LayoutParams(0, -2, 1f));
        buttons.addView(addFolder, new LinearLayout.LayoutParams(0, -2, 1f));
        buttons.addView(deleteAll, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(buttons);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(-1, -2));

        status = text("", 13, Color.parseColor("#F2F2F7"), false);
        root.addView(status);

        ListView list = new ListView(this);
        list.setDividerHeight(0);
        list.setFastScrollEnabled(true);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            confirmDelete(fonts.get(pos));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        status.setText("…");
        StoryFonts.refresh(this, this::reload);
        if (StoryFonts.isImporting()) busy(true);
    }

    private void reload() {
        if (isFinishing() || isDestroyed()) return;
        fonts = StoryFonts.cached();
        status.setText(fonts.isEmpty() ? Txt.s(R.string.ifl_sf_empty) : Txt.s(R.string.ifl_sf_count, fonts.size()));
        deleteAll.setEnabled(!fonts.isEmpty() && !StoryFonts.isImporting());
        adapter.notifyDataSetChanged();
    }

    private void busy(boolean on) {
        addFiles.setEnabled(!on);
        addFolder.setEnabled(!on);
        deleteAll.setEnabled(!on && !fonts.isEmpty());
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    // ---- adding ----------------------------------------------------------------------------------

    private void pickFiles() {
        if (StoryFonts.isImporting()) {
            Toast.makeText(this, Txt.s(R.string.ifl_sf_busy), Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        // many file managers label fonts as octet-stream, so take any file and check it ourselves
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, REQ_FILES);
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void pickFolder() {
        if (StoryFonts.isImporting()) {
            Toast.makeText(this, Txt.s(R.string.ifl_sf_busy), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_FOLDER);
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        List<Uri> files = new ArrayList<>();
        Uri tree = null;
        if (requestCode == REQ_FILES) {
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) files.add(u);
                }
            } else if (data.getData() != null) {
                files.add(data.getData());
            }
        } else if (requestCode == REQ_FOLDER) {
            tree = data.getData();
        }
        if (files.isEmpty() && tree == null) return;
        startImport(files, tree);
    }

    private void startImport(List<Uri> files, Uri tree) {
        busy(true);
        progress.setIndeterminate(true);
        boolean started = StoryFonts.importAll(this, files, tree, new StoryFonts.Progress() {
            @Override public void update(int done, int total, int scanned) {
                if (isFinishing() || isDestroyed()) return;
                if (scanned >= 0) {
                    progress.setIndeterminate(true);
                    status.setText(Txt.s(R.string.ifl_sf_scanning, scanned));
                } else {
                    progress.setIndeterminate(false);
                    progress.setMax(Math.max(1, total));
                    progress.setProgress(done);
                    status.setText(Txt.s(R.string.ifl_sf_progress, done, total));
                }
            }

            @Override public void finished(int added, int existing, int rejected) {
                String msg = Txt.s(R.string.ifl_sf_done, added, existing, rejected);
                Context c = getApplicationContext();
                Toast.makeText(c, msg, Toast.LENGTH_LONG).show();
                if (isFinishing() || isDestroyed()) return;
                busy(false);
                reload();
                if (rejected > 0) status.setText(status.getText() + "\n" + msg + "\n" + Txt.s(R.string.ifl_sf_only));
                else status.setText(status.getText() + "\n" + msg);
            }
        });
        if (!started) {
            Toast.makeText(this, Txt.s(R.string.ifl_sf_busy), Toast.LENGTH_SHORT).show();
        }
    }

    // ---- removing --------------------------------------------------------------------------------

    private void confirmDelete(final File f) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(StoryFonts.label(f))
                .setMessage(Txt.s(R.string.ifl_sf_delete_one))
                .setPositiveButton(Txt.s(R.string.ifl_sf_yes_delete), (d, w) ->
                        StoryFonts.delete(this, Collections.singletonList(f), this::reload))
                .setNegativeButton(Txt.s(R.string.ifl_sf_cancel), null)
                .show();
    }

    private void confirmDeleteAll() {
        final List<File> all = new ArrayList<>(fonts);
        if (all.isEmpty()) return;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage(Txt.s(R.string.ifl_sf_delete_all_q, all.size()))
                .setPositiveButton(Txt.s(R.string.ifl_sf_yes_delete), (d, w) -> {
                    busy(true);
                    progress.setIndeterminate(true);
                    StoryFonts.delete(this, all, () -> {
                        if (isFinishing() || isDestroyed()) return;
                        busy(false);
                        reload();
                    });
                })
                .setNegativeButton(Txt.s(R.string.ifl_sf_cancel), null)
                .show();
    }

    // ---- the list --------------------------------------------------------------------------------

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return fonts.size(); }
        @Override public Object getItem(int position) { return fonts.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            Row row = convert instanceof Row ? (Row) convert : new Row(ifl_a_story_fonts.this);
            row.bind(fonts.get(position), position + 1);
            return row;
        }
    }

    /** One font: its preview drawn in the font itself, and its name under it. */
    private final class Row extends LinearLayout {
        final Preview preview;
        final TextView name;

        Row(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setPadding(dp(4), dp(6), dp(4), dp(6));
            preview = new Preview(c);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(Color.parseColor("#1C1C1E"));
            shape.setCornerRadius(dp(14));
            preview.setBackground(shape);
            addView(preview, new LayoutParams(-1, dp(64)));
            name = text("", 11, Color.parseColor("#98989F"), false);
            name.setSingleLine(true);
            name.setPadding(dp(8), dp(2), dp(8), 0);
            addView(name);
        }

        void bind(File f, int number) {
            preview.bind(f);
            name.setText(number + ". " + StoryFonts.label(f));
        }
    }

    /** Draws the preview itself, so it can never be restyled and costs nothing until the font is open. */
    private final class Preview extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private File font;
        private final Runnable ready = this::invalidate;

        Preview(Context c) {
            super(c);
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void bind(File f) {
            if (f.equals(font)) return;
            font = f;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            File f = font;
            if (f == null) return;
            StoryFonts.Loaded l = StoryFonts.peek(f);
            String s;
            if (l != null) {
                paint.setTypeface(l.typeface);
                paint.setColor(Color.WHITE);
                paint.setTextSize(dp(26));
                s = l.preview;
            } else {
                boolean bad = StoryFonts.isBad(f);
                if (!bad) StoryFonts.request(f, ready);
                paint.setTypeface(Typeface.DEFAULT);
                paint.setColor(bad ? Color.parseColor("#F87171") : Color.parseColor("#55606B"));
                paint.setTextSize(dp(14));
                s = bad ? "✕" : "…";
            }
            float room = getWidth() - dp(24);
            float w = paint.measureText(s);
            if (w > room && w > 0) paint.setTextSize(paint.getTextSize() * room / w);
            Paint.FontMetrics fm = paint.getFontMetrics();
            canvas.drawText(s, getWidth() / 2f, getHeight() / 2f - (fm.ascent + fm.descent) / 2f, paint);
        }
    }

    // ---- small helpers ---------------------------------------------------------------------------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        t.setGravity(Gravity.START);
        return t;
    }

    private Button button(int label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(Txt.s(label));
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setOnClickListener(click);
        return b;
    }
}
