package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import venista.app.R;
import venista.app.archive.Archive;
import venista.app.features.Features;
import venista.app.media.UrlCatalog;
import venista.app.media.UrlDownloader;
import venista.app.sec.PrivateVault;
import venista.app.ui.AppLock;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Unified INSTAVION Media Center:
 *  - Tab 0: Captured live links (UrlCatalog) with Video/Image/Audio filter chips.
 *  - Tab 1: Downloaded media (Archive v4) with Share, Favorite, Move-to-Vault, Delete.
 *  - Tab 2: Favorite downloads.
 *  - Tab 3: Failed downloads with error details and Retry.
 */
public class ifl_a_media_saver extends Activity {
    private static final String AGENT = "Instagram 459.1.0.56.68 Android";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService thumbs = Executors.newFixedThreadPool(2);
    private final ExecutorService saver = Executors.newSingleThreadExecutor();
    private final Set<String> busy = new HashSet<>();
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };

    private int activeTab = 0; // 0=Captured, 1=Downloaded, 2=Favorites, 3=Failed
    private List<UrlCatalog.Entry> items = new ArrayList<>();
    private List<Archive.Download> archiveItems = new ArrayList<>();
    private UrlCatalog.Kind filter;
    private TextView count;
    private TextView folderValue;
    private View emptyBox;
    private View kindBar;
    private ListView list;
    private Adapter adapter;
    private ArchiveAdapter archiveAdapter;
    private final TextView[] tabChips = new TextView[4];
    private final TextView[] filterChips = new TextView[4];
    private final UrlCatalog.Kind[] filterKinds = {
            null, UrlCatalog.Kind.VIDEO, UrlCatalog.Kind.IMAGE, UrlCatalog.Kind.AUDIO
    };

    private boolean dark;
    private SafsataStyle.Palette p;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(savedInstanceState);
        if (!venista.app.features.FeatureVisibility.MEDIA_SAVER_ENABLED) {
            finish();
            return;
        }

        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        boolean ar = isArabic();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        int pad = dp(SafsataStyle.PAD_SCREEN);
        SafsataStyle.applySystemBarInsets(root, pad, dp(12), dp(12));

        boolean comments = getIntent().getLongExtra("comments_since", 0) > 0;
        root.addView(SafsataStyle.header(
                this,
                comments ? Txt.s(R.string.ifl_comment_media_title) : (ar ? "مركز الوسائط" : "Media Center"),
                ar ? "الملتقطة، المنزّلة، المفضلة، وإعادة المحاولة" : "Captured, downloaded, favorites & retry",
                dark));

        // Save folder + optional Vault shortcut card
        LinearLayout folderCard = SafsataStyle.card(this, dark);
        folderCard.setOrientation(LinearLayout.HORIZONTAL);
        folderCard.setGravity(Gravity.CENTER_VERTICAL);
        folderCard.setPadding(dp(14), dp(12), dp(12), dp(12));

        LinearLayout fTexts = new LinearLayout(this);
        fTexts.setOrientation(LinearLayout.VERTICAL);
        fTexts.addView(SafsataStyle.text(this, ar ? "مجلد الحفظ" : "Save folder", 11.5f, p.sub, false));
        folderValue = SafsataStyle.text(this, "", 13.5f, p.text, true);
        folderValue.setSingleLine(true);
        folderValue.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams fvlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fvlp.topMargin = dp(2);
        fTexts.addView(folderValue, fvlp);
        folderCard.addView(fTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (venista.app.features.FeatureVisibility.PRIVATE_VAULT_ENABLED
                && Features.get(this, Features.PRIVATE_VAULT)) {
            TextView vaultBtn = SafsataStyle.secondaryButton(
                    this, ar ? "الخزنة" : "Vault", dark,
                    v -> startActivity(new Intent(this, ifl_a_private_vault.class)));
            vaultBtn.setMinHeight(dp(34));
            vaultBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
            vaultBtn.setTextSize(12f);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.setMarginStart(dp(8));
            folderCard.addView(vaultBtn, vlp);
        }

        TextView changeBtn = SafsataStyle.secondaryButton(
                this, ar ? "تغيير" : "Change", dark, v -> chooseSaveFolder());
        changeBtn.setMinHeight(dp(34));
        changeBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
        changeBtn.setTextSize(12f);
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cblp.setMarginStart(dp(8));
        folderCard.addView(changeBtn, cblp);

        LinearLayout.LayoutParams fclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fclp.bottomMargin = dp(10);
        root.addView(folderCard, fclp);
        refreshFolderBtn();

        // Main 4 Media Center tabs
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] tabNames = ar
                ? new String[]{"الملتقطة", "المنزّلة", "المفضلة", "الفاشلة"}
                : new String[]{"Captured", "Downloaded", "Favorites", "Failed"};
        for (int i = 0; i < tabNames.length; i++) {
            final int t = i;
            TextView ch = SafsataStyle.chip(this, tabNames[i], i == activeTab, dark, v -> {
                activeTab = t;
                updateTabChips();
                reload();
            });
            tabChips[i] = ch;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            tabRow.addView(ch, lp);
        }
        tabScroll.addView(tabRow);
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.bottomMargin = dp(8);
        root.addView(tabScroll, tslp);

        // Kind filter chips + refresh (only for Captured tab)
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
        kindBar = hsv;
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
        archiveAdapter = new ArchiveAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, pos, id) -> {
            if (activeTab == 0 && pos < items.size()) {
                save(items.get(pos));
            }
        });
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
        reload();
    }

    @Override
    protected void onDestroy() {
        thumbs.shutdownNow();
        saver.shutdown();
        cache.evictAll();
        super.onDestroy();
    }

    private void styleChip(TextView tv, boolean active) {
        int selFg = dark ? 0xFF161108 : Color.WHITE;
        tv.setTextColor(active ? selFg : p.text);
        tv.setTypeface(SafsataStyle.typeface(active));
        GradientDrawable bg = active
                ? SafsataStyle.goldGradientBg(this, dark, SafsataStyle.R_BTN_SM, 0, 0)
                : SafsataStyle.roundedBg(p.surface, SafsataStyle.dpF(this, SafsataStyle.R_BTN_SM), p.stroke, SafsataStyle.hairlinePx(this));
        tv.setBackground(SafsataStyle.ripple(this, bg, SafsataStyle.R_BTN_SM, dark));
    }

    private void updateTabChips() {
        for (int i = 0; i < tabChips.length; i++) {
            styleChip(tabChips[i], i == activeTab);
        }
    }

    private void updateChips() {
        for (int i = 0; i < filterChips.length; i++) {
            styleChip(filterChips[i], filterKinds[i] == filter);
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
        final String[] presets = {"INSTAVION", "INSTAVION/Posts", "INSTAVION/Reels", "Instagram Downloads"};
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
        kindBar.setVisibility(activeTab == 0 ? View.VISIBLE : View.GONE);
        if (activeTab == 0) {
            long since = getIntent().getLongExtra("comments_since", 0);
            items = since > 0 ? UrlCatalog.commentMedia(since) : UrlCatalog.snapshot(filter);
            if (since > 0 && filter != null) {
                List<UrlCatalog.Entry> only = new ArrayList<>();
                for (UrlCatalog.Entry e : items) if (e.kind == filter) only.add(e);
                items = only;
            }
            boolean empty = items.isEmpty();
            count.setText(empty ? Txt.s(R.string.ifl_media_empty) : Txt.s(R.string.ifl_media_count, items.size()));
            count.setVisibility(empty ? View.GONE : View.VISIBLE);
            emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
            list.setVisibility(empty ? View.GONE : View.VISIBLE);
            list.setAdapter(adapter);
            adapter.notifyDataSetChanged();
        } else {
            String mode = activeTab == 1 ? "ok" : activeTab == 2 ? "favorite" : "failed";
            archiveItems = Archive.get(this).downloadsFiltered(mode);
            boolean empty = archiveItems.isEmpty();
            count.setText(archiveItems.size() + (isArabic() ? " عنصر" : " items"));
            count.setVisibility(empty ? View.GONE : View.VISIBLE);
            emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
            list.setVisibility(empty ? View.GONE : View.VISIBLE);
            list.setAdapter(archiveAdapter);
            archiveAdapter.notifyDataSetChanged();
        }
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
                msg = Txt.s(R.string.ifl_media_saved, UrlDownloader.save(app, entry, null, 0L));
            } catch (Throwable t) {
                msg = Txt.s(R.string.ifl_media_save_failed, String.valueOf(t.getMessage()));
            }
            final String shown = msg;
            main.post(() -> {
                Toast.makeText(app, shown, Toast.LENGTH_LONG).show();
                if (activeTab != 0) reload();
            });
            synchronized (busy) { busy.remove(entry.url); }
        });
    }

    private void retryDownload(final Archive.Download d) {
        if (d == null || d.url == null || d.url.trim().isEmpty()) {
            Toast.makeText(this, isArabic() ? "الرابط غير متوفر" : "Source URL unavailable", Toast.LENGTH_SHORT).show();
            return;
        }
        UrlCatalog.Kind kind = UrlCatalog.Kind.VIDEO;
        if ("IMAGE".equalsIgnoreCase(d.kindCode)) kind = UrlCatalog.Kind.IMAGE;
        else if ("AUDIO".equalsIgnoreCase(d.kindCode)) kind = UrlCatalog.Kind.AUDIO;
        String ext = d.ext != null && !d.ext.isEmpty() ? d.ext
                : (kind == UrlCatalog.Kind.IMAGE ? "jpg" : kind == UrlCatalog.Kind.AUDIO ? "m4a" : "mp4");
        UrlCatalog.Entry entry = UrlCatalog.Entry.of(kind, d.url, ext);
        save(entry);
    }

    private void shareDownload(Archive.Download d) {
        boolean ar = isArabic();
        if (d == null || d.uri == null || d.uri.trim().isEmpty()) {
            Toast.makeText(this, ar ? "لا يمكن مشاركة هذا الملف مباشرة" : "No shareable URI for this file", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            AppLock.suppressNextLock();
            Uri uri = Uri.parse(d.uri);
            String mime = "*/*";
            if ("IMAGE".equalsIgnoreCase(d.kindCode)) mime = "image/*";
            else if ("VIDEO".equalsIgnoreCase(d.kindCode)) mime = "video/*";
            else if ("AUDIO".equalsIgnoreCase(d.kindCode)) mime = "audio/*";
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, ar ? "مشاركة" : "Share"));
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t.getMessage()), Toast.LENGTH_SHORT).show();
        }
    }

    private void moveToVault(Archive.Download d) {
        boolean ar = isArabic();
        if (d == null || d.uri == null || d.uri.trim().isEmpty()) {
            Toast.makeText(this, ar ? "المسار غير متاح للنقل للخزنة" : "File URI unavailable for Vault", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, ar ? "جاري التشفير في الخزنة…" : "Encrypting into Vault…", Toast.LENGTH_SHORT).show();
        final Uri uri = Uri.parse(d.uri);
        saver.execute(() -> {
            try {
                PrivateVault.importUri(getApplicationContext(), uri);
                main.post(() -> Toast.makeText(this, ar ? "تم حفظ نسخة مشفرة في الخزنة" : "Encrypted copy saved to Vault", Toast.LENGTH_SHORT).show());
            } catch (Throwable t) {
                main.post(() -> Toast.makeText(this, (ar ? "فشل: " : "Failed: ") + t.getMessage(), Toast.LENGTH_LONG).show());
            }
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
            c.setRequestProperty("User-Agent", AGENT);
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
            TextView line1, line2, kindBadge;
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
            lines[0].setText(kind + " · " + e.ext.toUpperCase(Locale.US));
            lines[1].setText(age(e.time) + (e.chunked ? " · stream" : ""));
            thumb.setTag(e.url);
            if (e.kind == UrlCatalog.Kind.IMAGE) loadThumb(e, thumb);
            else thumb.setImageBitmap(null);
            return wrapper;
        }
    }

    private final class ArchiveAdapter extends BaseAdapter {
        private final SimpleDateFormat fmt = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US);
        @Override public int getCount() { return archiveItems.size(); }
        @Override public Object getItem(int i) { return archiveItems.get(i); }
        @Override public long getItemId(int i) { return archiveItems.get(i).id; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            boolean ar = isArabic();
            Archive.Download d = archiveItems.get(position);
            LinearLayout wrapper = new LinearLayout(ifl_a_media_saver.this);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(0, 0, 0, dp(10));

            LinearLayout card = SafsataStyle.card(ifl_a_media_saver.this, dark);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));

            String header = (d.owner != null && !d.owner.isEmpty() ? "@" + d.owner + " · " : "")
                    + (d.title != null ? d.title : "Media")
                    + (d.ext != null && !d.ext.isEmpty() ? " (" + d.ext.toUpperCase(Locale.US) + ")" : "");
            card.addView(SafsataStyle.text(ifl_a_media_saver.this, header, 13.5f, p.text, true));

            StringBuilder meta = new StringBuilder(fmt.format(new Date(d.at)));
            if (d.size > 0) meta.append(" · ").append(String.format(Locale.US, "%.1f MB", d.size / 1048576.0));
            if (d.takenAt > 0) meta.append(" · 📅 ").append(fmt.format(new Date(d.takenAt * 1000L)));
            if (d.saved != null && !d.saved.isEmpty()) meta.append('\n').append(d.saved);
            if ("failed".equals(d.status) && d.error != null && !d.error.isEmpty()) {
                meta.append('\n').append(ar ? "الخطأ: " : "Error: ").append(d.error);
            }
            TextView sub = SafsataStyle.text(ifl_a_media_saver.this, meta.toString(), 11.5f,
                    "failed".equals(d.status) ? p.danger : p.sub, false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(4);
            card.addView(sub, slp);

            LinearLayout row = new LinearLayout(ifl_a_media_saver.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(10);

            if ("failed".equals(d.status)) {
                TextView retry = SafsataStyle.primaryButton(ifl_a_media_saver.this,
                        ar ? "إعادة المحاولة" : "Retry", dark, v -> retryDownload(d));
                retry.setMinHeight(dp(34));
                retry.setTextSize(12f);
                LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                b1.setMarginEnd(dp(6));
                row.addView(retry, b1);
            } else {
                TextView share = SafsataStyle.secondaryButton(ifl_a_media_saver.this,
                        ar ? "مشاركة" : "Share", dark, v -> shareDownload(d));
                share.setMinHeight(dp(34));
                share.setTextSize(11.5f);
                LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                b1.setMarginEnd(dp(6));
                row.addView(share, b1);

                TextView fav = SafsataStyle.secondaryButton(ifl_a_media_saver.this,
                        d.favorite ? "★" : "☆", dark, v -> {
                            Archive.get(ifl_a_media_saver.this).setDownloadFavorite(d.id, !d.favorite);
                            reload();
                        });
                fav.setMinHeight(dp(34));
                fav.setTextSize(14f);
                LinearLayout.LayoutParams bf = new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT);
                bf.setMarginEnd(dp(6));
                row.addView(fav, bf);

                if (venista.app.features.FeatureVisibility.PRIVATE_VAULT_ENABLED
                        && Features.get(ifl_a_media_saver.this, Features.PRIVATE_VAULT)) {
                    TextView vault = SafsataStyle.secondaryButton(ifl_a_media_saver.this,
                            ar ? "خزنة" : "Vault", dark, v -> moveToVault(d));
                    vault.setMinHeight(dp(34));
                    vault.setTextSize(11.5f);
                    LinearLayout.LayoutParams bv = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    bv.setMarginEnd(dp(6));
                    row.addView(vault, bv);
                }
            }

            TextView del = SafsataStyle.dangerButton(ifl_a_media_saver.this,
                    ar ? "حذف" : "Delete", dark, v -> {
                        Archive.get(ifl_a_media_saver.this).deleteDownload(d.id);
                        reload();
                    });
            del.setMinHeight(dp(34));
            del.setTextSize(11.5f);
            row.addView(del, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            card.addView(row, rlp);
            wrapper.addView(card, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
