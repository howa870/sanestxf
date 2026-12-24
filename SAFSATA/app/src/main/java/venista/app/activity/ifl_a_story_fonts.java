package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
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
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Adds and removes story fonts. Any number of files can be picked at once, or a whole folder.
 * Styled with SAFSATA ULTRA LUXURY dual-mode Light/Dark tokens while keeping the background
 * recycling list and async font preview engine intact.
 */
public class ifl_a_story_fonts extends Activity {
    private static final int REQ_FILES = 5101;
    private static final int REQ_FOLDER = 5102;

    private List<File> fonts = Collections.emptyList();
    private TextView status;
    private ProgressBar progress;
    private TextView addFiles, addFolder, deleteAll;
    private View emptyBox;
    private ListView list;
    private Adapter adapter;

    private boolean dark;
    private SafsataStyle.Palette p;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);

        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        int pad = dp(SafsataStyle.PAD_SCREEN);
        SafsataStyle.applySystemBarInsets(root, pad, dp(12), dp(12));

        // Unified header
        root.addView(SafsataStyle.header(
                this,
                Txt.s(R.string.ifl_sf_title),
                Txt.s(R.string.ifl_sf_hint),
                dark));

        // Action bar card (Add files / Add folder / Remove all)
        LinearLayout actionsCard = SafsataStyle.card(this, dark);
        actionsCard.setPadding(dp(12), dp(12), dp(12), dp(12));

        LinearLayout topBtns = new LinearLayout(this);
        topBtns.setOrientation(LinearLayout.HORIZONTAL);
        addFiles = SafsataStyle.primaryButton(this, Txt.s(R.string.ifl_sf_add_files), dark, v -> pickFiles());
        addFiles.setMinHeight(dp(42));
        addFiles.setTextSize(13f);
        addFolder = SafsataStyle.secondaryButton(this, Txt.s(R.string.ifl_sf_add_folder), dark, v -> pickFolder());
        addFolder.setMinHeight(dp(42));

        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.setMarginEnd(dp(8));
        topBtns.addView(addFiles, b1);
        topBtns.addView(addFolder, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actionsCard.addView(topBtns);

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brlp.topMargin = dp(10);

        status = SafsataStyle.text(this, "…", 12f, p.sub, false);
        status.setLineSpacing(0f, 1.25f);
        bottomRow.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        deleteAll = SafsataStyle.dangerButton(this, Txt.s(R.string.ifl_sf_delete_all), dark, v -> confirmDeleteAll());
        deleteAll.setMinHeight(dp(34));
        deleteAll.setPadding(dp(12), dp(6), dp(12), dp(6));
        deleteAll.setTextSize(12f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.setMarginStart(dp(10));
        bottomRow.addView(deleteAll, dlp);
        actionsCard.addView(bottomRow, brlp);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setVisibility(View.GONE);
        if (Build.VERSION.SDK_INT >= 21) {
            progress.setProgressTintList(ColorStateList.valueOf(p.accent));
            progress.setIndeterminateTintList(ColorStateList.valueOf(p.accent));
            progress.setProgressBackgroundTintList(ColorStateList.valueOf(p.surface));
        }
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        plp.topMargin = dp(10);
        actionsCard.addView(progress, plp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(12);
        root.addView(actionsCard, clp);

        // Empty state card
        emptyBox = SafsataStyle.emptyState(
                this,
                Txt.s(R.string.ifl_sf_empty),
                Txt.s(R.string.ifl_sf_hint),
                dark);
        emptyBox.setVisibility(View.GONE);
        root.addView(emptyBox);

        // Recycled list of fonts
        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setFastScrollEnabled(true);
        list.setVerticalScrollBarEnabled(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemLongClickListener((parent, v, pos, id) -> {
            confirmDelete(fonts.get(pos));
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        StoryFonts.refresh(this, this::reload);
        if (StoryFonts.isImporting()) busy(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private void reload() {
        if (isFinishing() || isDestroyed()) return;
        fonts = StoryFonts.cached();
        boolean empty = fonts.isEmpty();
        status.setText(empty ? Txt.s(R.string.ifl_sf_empty) : Txt.s(R.string.ifl_sf_count, fonts.size()));
        setActionEnabled(deleteAll, !empty && !StoryFonts.isImporting());
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void busy(boolean on) {
        setActionEnabled(addFiles, !on);
        setActionEnabled(addFolder, !on);
        setActionEnabled(deleteAll, !on && !fonts.isEmpty());
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void setActionEnabled(View v, boolean enabled) {
        v.setEnabled(enabled);
        v.setAlpha(enabled ? 1f : 0.45f);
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
        int dialogTheme = dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        new AlertDialog.Builder(this, dialogTheme)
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
        int dialogTheme = dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        new AlertDialog.Builder(this, dialogTheme)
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

    /** One font card: its live specimen preview drawn in the font itself, and its name under it. */
    private final class Row extends LinearLayout {
        final Preview preview;
        final TextView name;

        Row(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setPadding(0, dp(0), 0, dp(10));

            LinearLayout card = SafsataStyle.card(c, dark);
            card.setPadding(dp(12), dp(12), dp(12), dp(10));

            preview = new Preview(c);
            GradientDrawable shape = SafsataStyle.surfaceBg(c, dark, 12);
            preview.setBackground(shape);
            card.addView(preview, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

            name = SafsataStyle.text(c, "", 11.5f, p.sub, false);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(dp(4), dp(8), dp(4), dp(2));
            card.addView(name);

            addView(card, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
                paint.setColor(p.text);
                paint.setTextSize(dp(24));
                s = l.preview;
            } else {
                boolean bad = StoryFonts.isBad(f);
                if (!bad) StoryFonts.request(f, ready);
                paint.setTypeface(Typeface.DEFAULT);
                paint.setColor(bad ? p.danger : p.sub);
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

    private int dp(int v) {
        return SafsataStyle.dp(this, v);
    }
}
