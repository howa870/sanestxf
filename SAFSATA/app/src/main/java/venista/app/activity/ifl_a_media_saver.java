package venista.app.activity;

import venista.app.ui.Txt;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import venista.app.R;
import venista.app.media.UrlCatalog;
import venista.app.media.UrlDownloader;

/**
 * Lists the media links Instagram requested while you browsed and saves the one you tap.
 * Light on memory: the list holds only addresses, rows are recycled, and the few thumbnails are
 * decoded small into a cache capped at 6 MB.
 */
public class ifl_a_media_saver extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService thumbs = Executors.newFixedThreadPool(2);
    private final ExecutorService saver = Executors.newSingleThreadExecutor();
    private final Set<String> busy = new HashSet<>();
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };

    private List<UrlCatalog.Entry> items = new ArrayList<>();
    private UrlCatalog.Kind filter;
    private TextView count;
    private Button folderBtn;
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

        boolean comments = getIntent().getLongExtra("comments_since", 0) > 0;
        TextView title = text(Txt.s(comments ? R.string.ifl_comment_media_title : R.string.ifl_media_title), 22, Color.WHITE, true);
        root.addView(title);
        root.addView(text(Txt.s(R.string.ifl_media_hint), 12, Color.parseColor("#98989F"), false));

        folderBtn = new Button(this);
        folderBtn.setAllCaps(false);
        folderBtn.setOnClickListener(v -> chooseSaveFolder());
        refreshFolderBtn();
        root.addView(folderBtn);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.addView(chip(R.string.ifl_media_all, null));
        chips.addView(chip(R.string.ifl_media_video, UrlCatalog.Kind.VIDEO));
        chips.addView(chip(R.string.ifl_media_image, UrlCatalog.Kind.IMAGE));
        chips.addView(chip(R.string.ifl_media_audio, UrlCatalog.Kind.AUDIO));
        Button refresh = new Button(this);
        refresh.setText(Txt.s(R.string.ifl_media_refresh));
        refresh.setOnClickListener(v -> reload());
        chips.addView(refresh);
        root.addView(chips);

        count = text("", 12, Color.parseColor("#98989F"), false);
        root.addView(count);

        ListView list = new ListView(this);
        list.setDividerHeight(0);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> save(items.get(pos)));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshFolderBtn();
        if (adapter != null) reload();
    }

    @Override
    protected void onDestroy() {
        thumbs.shutdownNow();
        saver.shutdown();
        cache.evictAll();
        super.onDestroy();
    }

    private Button chip(int label, final UrlCatalog.Kind kind) {
        Button b = new Button(this);
        b.setText(Txt.s(label));
        b.setAllCaps(false);
        b.setOnClickListener(v -> { filter = kind; reload(); });
        return b;
    }

    private boolean isArabic() {
        try {
            return "ar".equals(java.util.Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void refreshFolderBtn() {
        if (folderBtn != null) {
            String f = UrlDownloader.saveFolder(this);
            folderBtn.setText((isArabic() ? "مجلد الحفظ: " : "Save folder: ") + f);
        }
    }

    private void chooseSaveFolder() {
        boolean ar = isArabic();
        final String[] presets = {"SAFSATA", "SAFSATA/Posts", "SAFSATA/Reels", "Instagram Downloads"};
        String[] labels = new String[presets.length + 1];
        System.arraycopy(presets, 0, labels, 0, presets.length);
        labels[presets.length] = ar ? "مجلد مخصص…" : "Custom folder…";
        String cur = UrlDownloader.saveFolder(this);
        int checked = -1;
        for (int i = 0; i < presets.length; i++) if (presets[i].equals(cur)) checked = i;
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(ar ? "اختر مجلد الحفظ" : "Choose Save Folder")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    if (which < presets.length) {
                        UrlDownloader.setSaveFolder(this, presets[which]);
                        refreshFolderBtn();
                    } else {
                        final android.widget.EditText input = new android.widget.EditText(this);
                        input.setSingleLine(true);
                        input.setText(cur);
                        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle(ar ? "اسم المجلد المخصص" : "Custom Folder Name")
                                .setView(input)
                                .setPositiveButton(ar ? "حفظ" : "Save", (d2, w2) -> {
                                    UrlDownloader.setSaveFolder(this, input.getText().toString());
                                    refreshFolderBtn();
                                })
                                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                                .show();
                    }
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void reload() {
        long since = getIntent().getLongExtra("comments_since", 0);
        items = since > 0 ? UrlCatalog.commentMedia(since) : UrlCatalog.snapshot(filter);
        if (since > 0 && filter != null) {
            List<UrlCatalog.Entry> only = new ArrayList<>();
            for (UrlCatalog.Entry e : items) if (e.kind == filter) only.add(e);
            items = only;
        }
        count.setText(Txt.s(items.isEmpty() ? Txt.s(R.string.ifl_media_empty) : Txt.s(R.string.ifl_media_count, items.size())));
        adapter.notifyDataSetChanged();
    }

    private void save(final UrlCatalog.Entry entry) {
        synchronized (busy) {
            if (!busy.add(entry.url)) return;
        }
        Toast.makeText(this, Txt.s(R.string.ifl_media_downloading), Toast.LENGTH_SHORT).show();
        final android.content.Context app = getApplicationContext();
        saver.execute(() -> {
            String msg;
            try {
                msg = Txt.s(R.string.ifl_media_saved, UrlDownloader.save(app, entry));
            } catch (Throwable t) {
                msg = Txt.s(R.string.ifl_media_save_failed, String.valueOf(t.getMessage()));
            }
            final String shown = msg;
            main.post(() -> Toast.makeText(app, Txt.s(shown), Toast.LENGTH_LONG).show());
            synchronized (busy) { busy.remove(entry.url); }
        });
    }

    private void loadThumb(final UrlCatalog.Entry e, final ImageView view) {
        Bitmap hit = cache.get(e.url);
        if (hit != null) { view.setImageBitmap(hit); return; }
        view.setImageBitmap(null);
        try {
            thumbs.execute(() -> {
                final Bitmap b = fetchThumb(e.url);
                if (b == null) return;
                cache.put(e.url, b);
                main.post(() -> { if (e.url.equals(view.getTag())) view.setImageBitmap(b); });
            });
        } catch (Throwable ignored) { }
    }

    /** Reads at most 1.5 MB and decodes it to about 200 px. */
    private Bitmap fetchThumb(String address) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(address).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", "Instagram 459.0.0.0.41 Android");
            if (c.getResponseCode() != 200) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 1536 * 1024) return null;
                }
            }
            byte[] data = out.toByteArray();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= 200) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            LinearLayout row;
            ImageView thumb;
            TextView line1;
            TextView line2;
            if (convert == null) {
                row = new LinearLayout(ifl_a_media_saver.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(6), 0, dp(6));
                thumb = new ImageView(ifl_a_media_saver.this);
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.setBackgroundColor(Color.parseColor("#1C1C1E"));
                row.addView(thumb, new LinearLayout.LayoutParams(dp(64), dp(64)));
                LinearLayout col = new LinearLayout(ifl_a_media_saver.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(dp(12), 0, 0, 0);
                line1 = text("", 15, Color.WHITE, true);
                line2 = text("", 12, Color.parseColor("#98989F"), false);
                col.addView(line1);
                col.addView(line2);
                row.addView(col);
                row.setTag(new TextView[]{line1, line2});
                thumb.setId(View.generateViewId());
                row.setTag(R.id.ifl_tile_menu_misc, thumb);
                convert = row;
            }
            row = (LinearLayout) convert;
            thumb = (ImageView) row.getTag(R.id.ifl_tile_menu_misc);
            TextView[] lines = (TextView[]) row.getTag();
            UrlCatalog.Entry e = items.get(position);
            String kind = e.kind == UrlCatalog.Kind.IMAGE ? Txt.s(R.string.ifl_media_image)
                    : e.kind == UrlCatalog.Kind.VIDEO ? Txt.s(R.string.ifl_media_video) : Txt.s(R.string.ifl_media_audio);
            lines[0].setText(Txt.s(kind + " · " + e.ext.toUpperCase()));
            lines[1].setText(Txt.s(age(e.time) + (e.chunked ? " · stream" : "")));
            thumb.setTag(e.url);
            if (e.kind == UrlCatalog.Kind.IMAGE) loadThumb(e, thumb);
            else thumb.setImageBitmap(null);
            return row;
        }
    }

    private String age(long time) {
        long s = Math.max(0, (System.currentTimeMillis() - time) / 1000);
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min";
        return (s / 3600) + " h";
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(Txt.s(s));
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
