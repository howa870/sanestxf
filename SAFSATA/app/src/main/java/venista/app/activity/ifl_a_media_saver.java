package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import venista.app.R;
import venista.app.media.UrlCatalog;
import venista.app.media.UrlDownloader;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Lists the media links Instagram requested while you browsed and saves the one you tap.
 * Redesigned with SAFSATA ULTRA LUXURY dual-mode Light/Dark tokens while keeping thumbnails,
 * caching, and UrlDownloader saving 100% intact.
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
    private TextView folderValue;
    private View emptyBox;
    private ListView list;
    private Adapter adapter;
    private final TextView[] filterChips = new TextView[4];
    private final UrlCatalog.Kind[] filterKinds = {
            null, UrlCatalog.Kind.VIDEO, UrlCatalog.Kind.IMAGE, UrlCatalog.Kind.AUDIO
    };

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

        boolean comments = getIntent().getLongExtra("comments_since", 0) > 0;
        root.addView(SafsataStyle.header(
                this,
                Txt.s(comments ? R.string.ifl_comment_media_title : R.string.ifl_media_title),
                Txt.s(R.string.ifl_media_hint),
                dark));

        // Save folder card
        LinearLayout folderCard = SafsataStyle.card(this, dark);
        folderCard.setOrientation(LinearLayout.HORIZONTAL);
        folderCard.setGravity(Gravity.CENTER_VERTICAL);
        folderCard.setPadding(dp(14), dp(12), dp(12), dp(12));

        LinearLayout fTexts = new LinearLayout(this);
        fTexts.setOrientation(LinearLayout.VERTICAL);
        fTexts.addView(SafsataStyle.text(this, isArabic() ? "مجلد الحفظ" : "Save folder", 11.5f, p.sub, false));
        folderValue = SafsataStyle.text(this, "", 13.5f, p.text, true);
        folderValue.setSingleLine(true);
        folderValue.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams fvlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fvlp.topMargin = dp(2);
        fTexts.addView(folderValue, fvlp);
        folderCard.addView(fTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView changeBtn = SafsataStyle.secondaryButton(
                this, isArabic() ? "تغيير" : "Change", dark, v -> chooseSaveFolder());
        changeBtn.setMinHeight(dp(34));
        changeBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
        changeBtn.setTextSize(12f);
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cblp.setMarginStart(dp(10));
        folderCard.addView(changeBtn, cblp);

        LinearLayout.LayoutParams fclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fclp.bottomMargin = dp(12);
        root.addView(folderCard, fclp);
        refreshFolderBtn();

        // Filter chips + refresh row
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);

        int[] labels = {
                R.string.ifl_media_all, R.string.ifl_media_video,
                R.string.ifl_media_image, R.string.ifl_media_audio
        };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView ch = SafsataStyle.chip(this, Txt.s(labels[i]), i == 0, dark, v -> {
                filter = filterKinds[idx];
                updateChips();
                reload();
            });
            filterChips[i] = ch;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            chipsRow.addView(ch, lp);
        }

        TextView refreshBtn = SafsataStyle.secondaryButton(
                this, Txt.s(R.string.ifl_media_refresh), dark, v -> reload());
        refreshBtn.setMinHeight(dp(SafsataStyle.H_BTN_SECONDARY));
        refreshBtn.setTextSize(12.5f);
        chipsRow.addView(refreshBtn);

        hsv.addView(chipsRow);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = dp(10);
        root.addView(hsv, hlp);

        count = SafsataStyle.text(this, "", 12f, p.sub, false);
        count.setPadding(dp(4), 0, dp(4), dp(8));
        root.addView(count);

        emptyBox = SafsataStyle.emptyState(
                this,
                Txt.s(R.string.ifl_media_empty),
                Txt.s(R.string.ifl_media_hint),
                dark);
        emptyBox.setVisibility(View.GONE);
        root.addView(emptyBox);

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, pos, id) -> save(items.get(pos)));
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
            return;
        }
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

    private void updateChips() {
        for (int i = 0; i < filterChips.length; i++) {
            boolean active = filterKinds[i] == filter;
            TextView tv = filterChips[i];
            tv.setTextColor(active ? Color.WHITE : p.text);
            tv.setTypeface(SafsataStyle.typeface(active));
            GradientDrawable bg = active
                    ? SafsataStyle.roundedBg(p.accent, SafsataStyle.dpF(this, SafsataStyle.R_BTN_SM), 0, 0)
                    : SafsataStyle.roundedBg(p.surface, SafsataStyle.dpF(this, SafsataStyle.R_BTN_SM), p.stroke, SafsataStyle.hairlinePx(this));
            tv.setBackground(SafsataStyle.ripple(this, bg, SafsataStyle.R_BTN_SM, dark));
        }
    }

    private boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void refreshFolderBtn() {
        if (folderValue != null) {
            folderValue.setText(UrlDownloader.saveFolder(this));
        }
    }

    private void chooseSaveFolder() {
        boolean ar = isArabic();
        int dialogTheme = dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        final String[] presets = {"SAFSATA", "SAFSATA/Posts", "SAFSATA/Reels", "Instagram Downloads"};
        String[] labels = new String[presets.length + 1];
        System.arraycopy(presets, 0, labels, 0, presets.length);
        labels[presets.length] = ar ? "مجلد مخصص…" : "Custom folder…";
        String cur = UrlDownloader.saveFolder(this);
        int checked = -1;
        for (int i = 0; i < presets.length; i++) if (presets[i].equals(cur)) checked = i;
        new AlertDialog.Builder(this, dialogTheme)
                .setTitle(ar ? "اختر مجلد الحفظ" : "Choose Save Folder")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    if (which < presets.length) {
                        UrlDownloader.setSaveFolder(this, presets[which]);
                        refreshFolderBtn();
                    } else {
                        final EditText input = new EditText(this);
                        input.setSingleLine(true);
                        input.setText(cur);
                        new AlertDialog.Builder(this, dialogTheme)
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
        boolean empty = items.isEmpty();
        count.setText(Txt.s(empty ? Txt.s(R.string.ifl_media_empty) : Txt.s(R.string.ifl_media_count, items.size())));
        count.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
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
            LinearLayout wrapper;
            ImageView thumb;
            TextView line1;
            TextView line2;
            TextView kindBadge;
            if (convert == null) {
                wrapper = new LinearLayout(ifl_a_media_saver.this);
                wrapper.setOrientation(LinearLayout.VERTICAL);
                wrapper.setPadding(0, 0, 0, dp(10));

                LinearLayout card = SafsataStyle.card(ifl_a_media_saver.this, dark);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(dp(12), dp(12), dp(14), dp(12));

                FrameLayout thumbWrap = new FrameLayout(ifl_a_media_saver.this);
                thumbWrap.setBackground(SafsataStyle.surfaceBg(ifl_a_media_saver.this, dark, 12));
                if (Build.VERSION.SDK_INT >= 21) thumbWrap.setClipToOutline(true);

                thumb = new ImageView(ifl_a_media_saver.this);
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumbWrap.addView(thumb, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                card.addView(thumbWrap, new LinearLayout.LayoutParams(dp(58), dp(58)));

                LinearLayout col = new LinearLayout(ifl_a_media_saver.this);
                col.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                clp.setMarginStart(dp(12));

                line1 = SafsataStyle.text(ifl_a_media_saver.this, "", 14f, p.text, true);
                line2 = SafsataStyle.text(ifl_a_media_saver.this, "", 11.5f, p.sub, false);
                LinearLayout.LayoutParams l2lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                l2lp.topMargin = dp(3);
                col.addView(line1);
                col.addView(line2, l2lp);
                card.addView(col, clp);

                kindBadge = SafsataStyle.text(ifl_a_media_saver.this, isArabic() ? "حفظ" : "Save", 11.5f, p.accent, true);
                kindBadge.setPadding(dp(12), dp(6), dp(12), dp(6));
                kindBadge.setBackground(SafsataStyle.roundedBg(p.accentSoft, SafsataStyle.dpF(ifl_a_media_saver.this, 10), 0, 0));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.setMarginStart(dp(8));
                card.addView(kindBadge, blp);

                wrapper.addView(card, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                wrapper.setTag(new TextView[]{line1, line2, kindBadge});
                thumb.setId(View.generateViewId());
                wrapper.setTag(R.id.ifl_tile_menu_misc, thumb);
                convert = wrapper;
            }
            wrapper = (LinearLayout) convert;
            thumb = (ImageView) wrapper.getTag(R.id.ifl_tile_menu_misc);
            TextView[] lines = (TextView[]) wrapper.getTag();
            UrlCatalog.Entry e = items.get(position);
            String kind = e.kind == UrlCatalog.Kind.IMAGE ? Txt.s(R.string.ifl_media_image)
                    : e.kind == UrlCatalog.Kind.VIDEO ? Txt.s(R.string.ifl_media_video) : Txt.s(R.string.ifl_media_audio);
            lines[0].setText(Txt.s(kind + " · " + e.ext.toUpperCase()));
            lines[1].setText(Txt.s(age(e.time) + (e.chunked ? " · stream" : "")));
            thumb.setTag(e.url);
            if (e.kind == UrlCatalog.Kind.IMAGE) loadThumb(e, thumb);
            else thumb.setImageBitmap(null);
            return wrapper;
        }
    }

    private String age(long time) {
        long s = Math.max(0, (System.currentTimeMillis() - time) / 1000);
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min";
        return (s / 3600) + " h";
    }

    private int dp(int v) {
        return SafsataStyle.dp(this, v);
    }
}
