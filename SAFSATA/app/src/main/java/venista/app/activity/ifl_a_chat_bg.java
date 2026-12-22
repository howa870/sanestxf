package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.ui.ChatLayer;
import venista.app.ui.Icons;
import venista.app.ui.Txt;

/**
 * Local Chat Background picker & live preview screen (no server required).
 * Supports built-in gradient presets, gallery images (API 21+ with BitmapFactory fallback),
 * dimming control for message readability, live chat bubble preview, apply, and restore default.
 */
public class ifl_a_chat_bg extends Activity {
    private static final int REQ_PICK = 101;
    private static final int BG = 0xFF000000;
    private static final int CARD = 0xFF141418;
    private static final int SURFACE = 0xFF202026;
    private static final int STROKE = 0x24FFFFFF;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int SUB = 0xFF98989F;
    private static final int ACCENT = 0xFF0A84FF;
    private static final int DANGER = 0xFFFF453A;

    private static final class Preset {
        final String nameAr, nameEn;
        final int c1, c2, c3;
        Preset(String nameAr, String nameEn, int c1, int c2, int c3) {
            this.nameAr = nameAr;
            this.nameEn = nameEn;
            this.c1 = c1;
            this.c2 = c2;
            this.c3 = c3;
        }
    }

    private static final Preset[] PRESETS = {
            new Preset("ليلي OLED", "OLED Night", 0xFF040407, 0xFF0F172A, 0xFF1E1B4B),
            new Preset("عمق المحيط", "Ocean Depth", 0xFF031018, 0xFF0C3547, 0xFF155E75),
            new Preset("نيلي ملكي", "Royal Indigo", 0xFF0C071B, 0xFF251A52, 0xFF4C1D95),
            new Preset("زمرد هادئ", "Emerald", 0xFF04140E, 0xFF0D3A2A, 0xFF115E59),
            new Preset("غروب دافئ", "Sunset", 0xFF1C0A12, 0xFF6B1D3B, 0xFF9A3412),
            new Preset("رمادي أنيق", "Slate", 0xFF0F172A, 0xFF1E293B, 0xFF334155),
            new Preset("رملي ناعم", "Warm Sand", 0xFF271E16, 0xFF4A3728, 0xFF6B4F3A),
            new Preset("فاتح نقي", "Soft Light", 0xFFF8FAFC, 0xFFE2E8F0, 0xFFCBD5E1)
    };

    private String chat = "";
    private boolean ar;
    private Bitmap pendingBitmap;
    private int selectedPreset = -1;
    private int dimPercent = 20;

    private ImageView previewImg;
    private View previewDim;
    private TextView dimLabel;
    private TextView applyBtn;
    private TextView resetBtn;
    private View[] presetBorders;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(state);
        chat = getIntent().getStringExtra("chat");
        if (chat == null) chat = "";
        ar = "ar".equals(Locale.getDefault().getLanguage())
                || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        dimPercent = ChatLayer.backgroundDim(this, chat);

        File existing = ChatLayer.backgroundFile(this, chat);
        if (existing.isFile()) {
            try { pendingBitmap = BitmapFactory.decodeFile(existing.getAbsolutePath()); } catch (Throwable ignored) { }
        }
        buildUi();
    }

    private void buildUi() {
        if (Build.VERSION.SDK_INT >= 21) {
            try {
                getWindow().setStatusBarColor(BG);
                getWindow().setNavigationBarColor(BG);
            } catch (Throwable ignored) { }
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), statusBarHeight() + dp(12), dp(16), dp(28));

        // Header
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout back = new FrameLayout(this);
        GradientDrawable bbg = rounded(SURFACE, 999);
        bbg.setStroke(Math.max(1, dp(1) / 2), STROKE);
        back.setBackground(bbg);
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(Icons.backChevron(ar, TEXT));
        back.addView(arrow, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(12));
        titles.addView(label(ar ? "خلفية المحادثة" : "Chat Background", 18, TEXT, true));
        titles.addView(label(chat.isEmpty() ? (ar ? "معاينة" : "Preview") : chat, 12, SUB, false));
        top.addView(titles, tlp);
        root.addView(top);

        // Live preview card
        root.addView(buildPreviewCard(), matchWrap(16, 0));

        // Dim control
        LinearLayout dimCard = new LinearLayout(this);
        dimCard.setOrientation(LinearLayout.VERTICAL);
        dimCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable dbg = rounded(CARD, 18);
        dbg.setStroke(Math.max(1, dp(1) / 2), STROKE);
        dimCard.setBackground(dbg);

        LinearLayout dimHead = new LinearLayout(this);
        dimHead.setOrientation(LinearLayout.HORIZONTAL);
        dimHead.addView(label(ar ? "تعتيم الخلفية لوضوح الرسائل" : "Background Dim", 13, TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dimLabel = label(dimPercent + "%", 13, ACCENT, true);
        dimHead.addView(dimLabel);
        dimCard.addView(dimHead);

        SeekBar seek = new SeekBar(this);
        seek.setMax(75);
        seek.setProgress(dimPercent);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                dimPercent = progress;
                dimLabel.setText(progress + "%");
                updatePreviewOverlay();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        dimCard.addView(seek, matchWrap(8, 0));
        root.addView(dimCard, matchWrap(14, 0));

        // Built-in presets
        TextView pTitle = label(ar ? "خلفيات جاهزة" : "Built-in Wallpapers", 14, TEXT, true);
        root.addView(pTitle, matchWrap(16, 8));
        root.addView(buildPresetStrip());

        // Gallery pick button
        TextView galleryBtn = actionButton(
                ar ? "اختيار صورة من المعرض" : "Choose Photo from Gallery",
                SURFACE, TEXT, true);
        galleryBtn.setOnClickListener(v -> openGallery());
        root.addView(galleryBtn, matchWrap(16, 0));

        // Apply + Restore row
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        applyBtn = actionButton(ar ? "تطبيق الخلفية" : "Apply Background", ACCENT, Color.WHITE, false);
        applyBtn.setOnClickListener(v -> applyAndSave());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        actions.addView(applyBtn, alp);

        resetBtn = actionButton(ar ? "الافتراضي" : "Default", 0x22FF453A, DANGER, true);
        resetBtn.setOnClickListener(v -> restoreDefault());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        rlp.setMarginStart(dp(10));
        resetBtn.setPadding(dp(18), 0, dp(18), 0);
        actions.addView(resetBtn, rlp);
        root.addView(actions, matchWrap(12, 0));

        scroll.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        refreshPreview();
    }

    private View buildPreviewCard() {
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable border = rounded(CARD, 22);
        border.setStroke(Math.max(1, dp(1)), STROKE);
        frame.setBackground(border);
        frame.setClipToOutline(true);

        previewImg = new ImageView(this);
        previewImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(previewImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(230)));

        previewDim = new View(this);
        frame.addView(previewDim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(230)));

        LinearLayout mock = new LinearLayout(this);
        mock.setOrientation(LinearLayout.VERTICAL);
        mock.setGravity(Gravity.CENTER_VERTICAL);
        mock.setPadding(dp(14), dp(14), dp(14), dp(14));

        mock.addView(bubble(ar ? "أهلاً! شوف شكل الخلفية الجديدة ✨" : "Hey! Previewing the new wallpaper",
                0xE626262C, Color.WHITE, Gravity.START));
        LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        b2lp.topMargin = dp(8);
        b2lp.gravity = Gravity.END;
        mock.addView(bubble(ar ? "رهيبة ومريحة للقراءة" : "Looks super clean & readable",
                ACCENT, Color.WHITE, Gravity.END), b2lp);

        LinearLayout.LayoutParams b3lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        b3lp.topMargin = dp(8);
        b3lp.gravity = Gravity.START;
        mock.addView(bubble(ar ? "تُحفظ لهذه المحادثة فقط" : "Saved for this chat only",
                0xE626262C, Color.WHITE, Gravity.START), b3lp);

        frame.addView(mock, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(230)));
        return frame;
    }

    private TextView bubble(String text, int bgColor, int fgColor, int gravity) {
        TextView tv = label(text, 12.5f, fgColor, false);
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        tv.setBackground(rounded(bgColor, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = gravity;
        tv.setLayoutParams(lp);
        return tv;
    }

    private View buildPresetStrip() {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        presetBorders = new View[PRESETS.length];

        for (int i = 0; i < PRESETS.length; i++) {
            final int idx = i;
            Preset p = PRESETS[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) ilp.setMarginStart(dp(10));

            View swatch = new View(this);
            GradientDrawable sg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, new int[]{p.c1, p.c2, p.c3});
            sg.setCornerRadius(dp(14));
            sg.setStroke(Math.max(1, dp(1)), STROKE);
            swatch.setBackground(sg);
            presetBorders[i] = swatch;
            item.addView(swatch, new LinearLayout.LayoutParams(dp(70), dp(92)));

            TextView cap = label(ar ? p.nameAr : p.nameEn, 10.5f, SUB, false);
            cap.setGravity(Gravity.CENTER);
            cap.setSingleLine(true);
            item.addView(cap, matchWrap(5, 0));

            item.setOnClickListener(v -> {
                selectedPreset = idx;
                pendingBitmap = renderPresetBitmap(p, 720, 1280);
                refreshPreview();
                updatePresetSelection();
            });
            row.addView(item, ilp);
        }
        hsv.addView(row);
        return hsv;
    }

    private void updatePresetSelection() {
        for (int i = 0; i < PRESETS.length; i++) {
            Preset p = PRESETS[i];
            GradientDrawable sg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, new int[]{p.c1, p.c2, p.c3});
            sg.setCornerRadius(dp(14));
            sg.setStroke(i == selectedPreset ? dp(2) : Math.max(1, dp(1)),
                    i == selectedPreset ? ACCENT : STROKE);
            presetBorders[i].setBackground(sg);
        }
    }

    private Bitmap renderPresetBitmap(Preset p, int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{p.c1, p.c2, p.c3}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        // Subtle ambient glow circles for refined depth
        paint.setShader(null);
        paint.setColor(0x18FFFFFF);
        c.drawCircle(w * 0.82f, h * 0.22f, w * 0.42f, paint);
        paint.setColor(0x10FFFFFF);
        c.drawCircle(w * 0.16f, h * 0.78f, w * 0.36f, paint);
        return bmp;
    }

    private void openGallery() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("image/*");
        startActivityForResult(pick, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        Uri uri = data == null ? null : data.getData();
        if (request != REQ_PICK || result != RESULT_OK || uri == null) return;
        try {
            Bitmap b = decodeUri(uri);
            if (b != null) {
                selectedPreset = -1;
                pendingBitmap = b;
                refreshPreview();
                updatePresetSelection();
            } else {
                Toast.makeText(this, Txt.s(R.string.ifl_story_failed), Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Diag.note("chatbg.decode", "failed: " + t);
            Toast.makeText(this, Txt.s(R.string.ifl_story_failed), Toast.LENGTH_SHORT).show();
        }
    }

    private Bitmap decodeUri(Uri uri) throws Exception {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
                int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                if (longest > 2400) decoder.setTargetSampleSize((longest + 2399) / 2400);
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }
        // API < 28 fallback via BitmapFactory with safe downsampling
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (longest / sample > 2400) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, opts);
        }
    }

    private void refreshPreview() {
        if (pendingBitmap != null) {
            previewImg.setImageBitmap(pendingBitmap);
        } else {
            previewImg.setImageBitmap(null);
            previewImg.setBackgroundColor(0xFF101014);
        }
        updatePreviewOverlay();
    }

    private void updatePreviewOverlay() {
        int alpha = Math.round(dimPercent * 255f / 100f);
        previewDim.setBackgroundColor(Color.argb(alpha, 0, 0, 0));
    }

    private void applyAndSave() {
        if (chat.isEmpty()) {
            Toast.makeText(this, Txt.s(R.string.ifl_voice_not_ready), Toast.LENGTH_SHORT).show();
            return;
        }
        if (pendingBitmap == null) {
            Toast.makeText(this, ar ? "اختر خلفية جاهزة أو صورة أولاً" : "Pick a preset or photo first", Toast.LENGTH_SHORT).show();
            return;
        }
        File target = ChatLayer.backgroundFile(this, chat);
        File temp = new File(target.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            pendingBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
            out.flush();
            if (target.exists()) target.delete();
            if (!temp.renameTo(target)) throw new java.io.IOException("rename failed");
            ChatLayer.setBackgroundDim(this, chat, dimPercent);
            Diag.note("chatbg.save", "ok " + target.length() + " bytes dim=" + dimPercent);
            Toast.makeText(this, ar ? "تم حفظ خلفية المحادثة" : "Chat background saved", Toast.LENGTH_SHORT).show();
            finish();
        } catch (Throwable t) {
            temp.delete();
            Diag.note("chatbg.save", "failed: " + t);
            Toast.makeText(this, Txt.s(R.string.ifl_story_failed), Toast.LENGTH_SHORT).show();
        }
    }

    private void restoreDefault() {
        if (!chat.isEmpty()) {
            ChatLayer.clearBackground(this, chat);
        }
        pendingBitmap = null;
        selectedPreset = -1;
        dimPercent = 20;
        refreshPreview();
        updatePresetSelection();
        Toast.makeText(this, ar ? "تمت استعادة خلفية المحادثة الافتراضية" : "Default chat background restored", Toast.LENGTH_SHORT).show();
        finish();
    }

    private TextView actionButton(String text, int bg, int fg, boolean stroked) {
        TextView tv = label(text, 13.5f, fg, true);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(dp(46));
        GradientDrawable d = rounded(bg, 14);
        if (stroked) d.setStroke(Math.max(1, dp(1) / 2), STROKE);
        tv.setBackground(d);
        return tv;
    }

    private TextView label(String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(bold ? Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) : Typeface.SANS_SERIF);
        return tv;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private LinearLayout.LayoutParams matchWrap(float topDp, float bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private int statusBarHeight() {
        try {
            int resId = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) return getResources().getDimensionPixelSize(resId);
        } catch (Throwable ignored) { }
        return dp(24);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
