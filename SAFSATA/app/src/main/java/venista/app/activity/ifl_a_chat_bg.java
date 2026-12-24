package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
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
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Local Chat Background picker & live preview screen (no server required).
 * Styled with SAFSATA ULTRA LUXURY dual-mode Light/Dark tokens while keeping built-in presets,
 * gallery selection, dimness slider, persistence, and restore-default behavior intact.
 */
public class ifl_a_chat_bg extends Activity {
    private static final int REQ_PICK = 101;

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
            new Preset("ليلي عميق", "Deep Night", 0xFF09090D, 0xFF141422, 0xFF1E1B3A),
            new Preset("عمق المحيط", "Ocean Depth", 0xFF06131C, 0xFF0D3547, 0xFF155E75),
            new Preset("نيلي هادئ", "Soft Indigo", 0xFF100C20, 0xFF231B4A, 0xFF3E2D7A),
            new Preset("زمرد هادئ", "Emerald", 0xFF071711, 0xFF0F3B2B, 0xFF145C56),
            new Preset("غروب دافئ", "Sunset", 0xFF1F0E15, 0xFF63213B, 0xFF8C3A1D),
            new Preset("رمادي أنيق", "Slate", 0xFF111827, 0xFF1F2937, 0xFF374151),
            new Preset("رملي ناعم", "Warm Sand", 0xFF271F17, 0xFF473729, 0xFF68513E),
            new Preset("فاتح نقي", "Soft Light", 0xFFF8F8FB, 0xFFEAEAF0, 0xFFD9DAE4)
    };

    private String chat = "";
    private boolean ar;
    private boolean dark;
    private SafsataStyle.Palette p;
    private Bitmap pendingBitmap;
    private int selectedPreset = -1;
    private int dimPercent = 20;

    private ImageView previewImg;
    private View previewDim;
    private TextView dimLabel;
    private View[] presetBorders;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(state);
        chat = getIntent().getStringExtra("chat");
        if (chat == null || chat.trim().isEmpty()) chat = ChatLayer.GLOBAL_CHAT_KEY;
        else chat = chat.trim();
        ar = "ar".equals(Locale.getDefault().getLanguage())
                || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        dimPercent = ChatLayer.resolveBackgroundDim(this, chat);

        File existing = ChatLayer.resolveBackgroundFile(this, chat);
        if (existing.isFile()) {
            try { pendingBitmap = BitmapFactory.decodeFile(existing.getAbsolutePath()); } catch (Throwable ignored) { }
        }
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            buildUi();
        }
    }

    private void buildUi() {
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(p.bg);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(28));

        // Unified header
        boolean isGlobal = ChatLayer.GLOBAL_CHAT_KEY.equals(chat);
        root.addView(SafsataStyle.header(
                this,
                ar ? "خلفيات المحادثات" : "Chat Wallpapers",
                isGlobal ? (ar ? "تُطبَّق على جميع المحادثات" : "Applies to all chats") : chat,
                dark));

        // Live preview card (18dp radius)
        root.addView(buildPreviewCard(), matchWrap(2, 0));

        // Dim control card
        LinearLayout dimCard = SafsataStyle.card(this, dark);
        dimCard.setPadding(dp(16), dp(14), dp(16), dp(12));

        LinearLayout dimHead = new LinearLayout(this);
        dimHead.setOrientation(LinearLayout.HORIZONTAL);
        dimHead.setGravity(Gravity.CENTER_VERTICAL);
        dimHead.addView(SafsataStyle.text(this, ar ? "تعتيم الخلفية لوضوح الرسائل" : "Background Dim", 13f, p.text, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dimLabel = SafsataStyle.text(this, dimPercent + "%", 13f, p.accent, true);
        dimHead.addView(dimLabel);
        dimCard.addView(dimHead);

        SeekBar seek = new SeekBar(this);
        seek.setMax(75);
        seek.setProgress(dimPercent);
        if (Build.VERSION.SDK_INT >= 21) {
            seek.setProgressTintList(ColorStateList.valueOf(p.accent));
            seek.setThumbTintList(ColorStateList.valueOf(p.accent));
            seek.setProgressBackgroundTintList(ColorStateList.valueOf(p.surface));
        }
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                dimPercent = progress;
                dimLabel.setText(progress + "%");
                updatePreviewOverlay();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        dimCard.addView(seek, matchWrap(10, 0));
        root.addView(dimCard, matchWrap(14, 0));

        // Built-in presets section
        LinearLayout pTitleWrap = new LinearLayout(this);
        pTitleWrap.setOrientation(LinearLayout.VERTICAL);
        pTitleWrap.setPadding(0, dp(18), 0, 0);
        pTitleWrap.addView(SafsataStyle.sectionLabel(this, ar ? "خلفيات جاهزة" : "BUILT-IN WALLPAPERS", dark));
        root.addView(pTitleWrap);

        root.addView(buildPresetStrip());

        // Gallery pick button
        TextView galleryBtn = SafsataStyle.secondaryButton(
                this,
                ar ? "اختيار صورة من المعرض" : "Choose Photo from Gallery",
                dark,
                v -> openGallery());
        galleryBtn.setMinHeight(dp(SafsataStyle.H_BTN_PRIMARY));
        root.addView(galleryBtn, matchWrap(18, 0));

        // Apply + Restore row
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView applyBtn = SafsataStyle.primaryButton(
                this,
                ar ? "تطبيق الخلفية" : "Apply Background",
                dark,
                v -> applyAndSave());
        actions.addView(applyBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView resetBtn = SafsataStyle.dangerButton(
                this,
                ar ? "الافتراضي" : "Default",
                dark,
                v -> restoreDefault());
        resetBtn.setMinHeight(dp(SafsataStyle.H_BTN_PRIMARY));
        resetBtn.setPadding(dp(18), dp(10), dp(18), dp(10));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginStart(dp(10));
        actions.addView(resetBtn, rlp);
        root.addView(actions, matchWrap(10, 0));

        scroll.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        refreshPreview();
    }

    private View buildPreviewCard() {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(SafsataStyle.cardBg(this, dark, SafsataStyle.R_CARD));
        if (Build.VERSION.SDK_INT >= 21) frame.setClipToOutline(true);

        previewImg = new ImageView(this);
        previewImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(previewImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));

        previewDim = new View(this);
        frame.addView(previewDim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));

        LinearLayout mock = new LinearLayout(this);
        mock.setOrientation(LinearLayout.VERTICAL);
        mock.setGravity(Gravity.CENTER_VERTICAL);
        mock.setPadding(dp(16), dp(14), dp(16), dp(14));

        int incomingBg = dark ? 0xE622222A : 0xF0FFFFFF;
        int incomingFg = dark ? 0xFFF4F4F6 : 0xFF111115;

        mock.addView(bubble(
                ar ? "أهلاً! معاينة الخلفية الجديدة" : "Hey! Previewing the new wallpaper",
                incomingBg, incomingFg, Gravity.START));

        LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        b2lp.topMargin = dp(8);
        b2lp.gravity = Gravity.END;
        mock.addView(bubble(
                ar ? "هادئة ومريحة للقراءة" : "Calm, clean & easy to read",
                p.accent, Color.WHITE, Gravity.END), b2lp);

        LinearLayout.LayoutParams b3lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        b3lp.topMargin = dp(8);
        b3lp.gravity = Gravity.START;
        boolean isGlobal = ChatLayer.GLOBAL_CHAT_KEY.equals(chat);
        mock.addView(bubble(
                isGlobal
                        ? (ar ? "تُحفظ وتُطبَّق على جميع المحادثات" : "Saved and applied to all chats")
                        : (ar ? "تُحفظ لهذه المحادثة فقط" : "Saved for this chat only"),
                incomingBg, incomingFg, Gravity.START), b3lp);

        frame.addView(mock, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        return frame;
    }

    private TextView bubble(String text, int bgColor, int fgColor, int gravity) {
        TextView tv = SafsataStyle.text(this, text, 12.5f, fgColor, false);
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        tv.setBackground(SafsataStyle.roundedBg(bgColor, dpF(14), 0, 0));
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
            Preset pr = PRESETS[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) ilp.setMarginStart(dp(10));

            View swatch = new View(this);
            GradientDrawable sg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, new int[]{pr.c1, pr.c2, pr.c3});
            sg.setCornerRadius(dpF(14));
            sg.setStroke(SafsataStyle.strokePx(this), p.stroke);
            swatch.setBackground(sg);
            presetBorders[i] = swatch;
            item.addView(swatch, new LinearLayout.LayoutParams(dp(70), dp(90)));

            TextView cap = SafsataStyle.text(this, ar ? pr.nameAr : pr.nameEn, 10.5f, p.sub, false);
            cap.setGravity(Gravity.CENTER);
            cap.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            cap.setSingleLine(true);
            item.addView(cap, matchWrap(6, 0));

            item.setOnClickListener(v -> {
                selectedPreset = idx;
                pendingBitmap = renderPresetBitmap(pr, 720, 1280);
                refreshPreview();
                updatePresetSelection();
            });
            SafsataStyle.applyPressScale(item);
            row.addView(item, ilp);
        }
        hsv.addView(row);
        return hsv;
    }

    private void updatePresetSelection() {
        for (int i = 0; i < PRESETS.length; i++) {
            Preset pr = PRESETS[i];
            GradientDrawable sg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, new int[]{pr.c1, pr.c2, pr.c3});
            sg.setCornerRadius(dpF(14));
            sg.setStroke(i == selectedPreset ? dp(2) : SafsataStyle.strokePx(this),
                    i == selectedPreset ? p.accent : p.stroke);
            presetBorders[i].setBackground(sg);
        }
    }

    private Bitmap renderPresetBitmap(Preset pr, int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, w, h,
                new int[]{pr.c1, pr.c2, pr.c3}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        paint.setColor(0x16FFFFFF);
        c.drawCircle(w * 0.82f, h * 0.22f, w * 0.42f, paint);
        paint.setColor(0x0EFFFFFF);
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
            previewImg.setBackgroundColor(p.surface);
        }
        updatePreviewOverlay();
    }

    private void updatePreviewOverlay() {
        int alpha = Math.round(dimPercent * 255f / 100f);
        previewDim.setBackgroundColor(Color.argb(alpha, 0, 0, 0));
    }

    private void applyAndSave() {
        if (pendingBitmap == null) {
            Toast.makeText(this, ar ? "اختر خلفية جاهزة أو صورة أولاً" : "Pick a preset or photo first", Toast.LENGTH_SHORT).show();
            return;
        }
        String key = (chat == null || chat.trim().isEmpty()) ? ChatLayer.GLOBAL_CHAT_KEY : chat.trim();
        File target = ChatLayer.backgroundFile(this, key);
        File temp = new File(target.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            pendingBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
            out.flush();
            if (target.exists()) target.delete();
            if (!temp.renameTo(target)) throw new java.io.IOException("rename failed");
            ChatLayer.setBackgroundDim(this, key, dimPercent);
            ChatLayer.invalidateBackgrounds();
            Diag.note("chatbg.save", "ok key=" + key + " " + target.length() + " bytes dim=" + dimPercent);
            boolean isGlobal = ChatLayer.GLOBAL_CHAT_KEY.equals(key);
            Toast.makeText(this,
                    isGlobal
                            ? (ar ? "تم حفظ وتطبيق الخلفية لجميع المحادثات" : "Wallpaper saved for all chats")
                            : (ar ? "تم حفظ وتطبيق خلفية المحادثة" : "Chat background saved"),
                    Toast.LENGTH_SHORT).show();
            finish();
        } catch (Throwable t) {
            temp.delete();
            Diag.note("chatbg.save", "failed: " + t);
            Toast.makeText(this, Txt.s(R.string.ifl_story_failed), Toast.LENGTH_SHORT).show();
        }
    }

    private void restoreDefault() {
        String key = (chat == null || chat.trim().isEmpty()) ? ChatLayer.GLOBAL_CHAT_KEY : chat.trim();
        ChatLayer.clearBackground(this, key);
        pendingBitmap = null;
        selectedPreset = -1;
        dimPercent = 20;
        refreshPreview();
        updatePresetSelection();
        Toast.makeText(this, ar ? "تمت استعادة خلفية المحادثة الافتراضية" : "Default chat background restored", Toast.LENGTH_SHORT).show();
        finish();
    }

    private LinearLayout.LayoutParams matchWrap(float topDp, float bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private float dpF(float v) {
        return SafsataStyle.dpF(this, v);
    }
}
