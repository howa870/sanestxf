package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import venista.app.R;
import venista.app.media.UrlCatalog;
import venista.app.media.UrlDownloader;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;
import venista.app.utils.AppFileProvider;

/**
 * SAFSATA Reel-to-Story studio preview inspired by iPhone 17 Pro Max framing:
 * balanced safe margins, hairline glass frame, aspect-ratio-preserving video playback,
 * subtle backdrop presets, and an explicit separation note from Instagram's external Story editor.
 */
public class ifl_a_reel_story extends Activity {
    public static final String EXTRA_VIDEO_URL = "video_url";
    private static final String TEMP_FILE_NAME = "safsata_reel_story.mp4";

    private static final int[] BACKDROPS = {
            0xFF0A0A0D, // Obsidian
            0xFF181920, // Titanium
            0xFF101522, // Midnight
            0xFF1F1B18, // Warm Slate
            0xFFECECF1  // Soft Light
    };

    private String videoUrl;
    private File tempFile;
    private boolean dark;
    private SafsataStyle.Palette p;
    private int backdropIdx = 0;

    private FrameLayout stageCanvas;
    private FrameLayout videoHolder;
    private TextureView textureView;
    private MediaPlayer player;
    private ProgressBar loader;
    private TextView statusText;
    private TextView metaBadge;
    private TextView muteBtn;
    private TextView shareBtn;
    private TextView saveBtn;
    private boolean muted = false;
    private boolean videoReady = false;
    private int videoW = 0;
    private int videoH = 0;
    private volatile boolean destroyed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);

        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        backdropIdx = dark ? 0 : 4;
        SafsataStyle.applySystemBars(this);

        videoUrl = getIntent() != null ? getIntent().getStringExtra(EXTRA_VIDEO_URL) : null;
        if (videoUrl == null || !videoUrl.startsWith("http")) {
            Toast.makeText(this, Txt.s(R.string.ifl_story_none), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        boolean ar = SafsataStyle.isArabic();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, dp(16), dp(10), dp(14));

        // 1. Unified header with back button
        root.addView(SafsataStyle.header(
                this,
                ar ? "مشاركة الريل إلى الستوري" : "Share Reel to Story",
                ar ? "معاينة SAFSATA (منفصلة عن محرر Instagram الخارجي)" : "SAFSATA preview (separate from Instagram editor)",
                dark));

        // 2. Centered iPhone 17 Pro Max–inspired 9:19.5 frameless preview canvas
        FrameLayout stageWrap = new FrameLayout(this);
        stageWrap.setClipChildren(false);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        swLp.topMargin = dp(4);
        swLp.bottomMargin = dp(10);
        root.addView(stageWrap, swLp);

        stageCanvas = new FrameLayout(this);
        stageCanvas.setClipToOutline(true);
        stageCanvas.setElevation(dp(8));
        applyBackdrop();
        FrameLayout.LayoutParams canvasLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        stageWrap.addView(stageCanvas, canvasLp);

        // Maintain balanced ~9:19.5 studio ratio inside the available height & width
        stageWrap.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int availW = r - l - dp(24);
            int availH = b - t - dp(8);
            if (availW <= 0 || availH <= 0) return;
            float ratio = 9f / 19.5f;
            int targetH = availH;
            int targetW = Math.round(targetH * ratio);
            if (targetW > availW) {
                targetW = availW;
                targetH = Math.round(targetW / ratio);
            }
            ViewGroup.LayoutParams lp = stageCanvas.getLayoutParams();
            if (lp.width != targetW || lp.height != targetH) {
                lp.width = targetW;
                lp.height = targetH;
                stageCanvas.setLayoutParams(lp);
            }
            stageCanvas.post(this::fitVideoAspect);
        });

        // Inner video container preserving real video aspect ratio
        videoHolder = new FrameLayout(this);
        stageCanvas.addView(videoHolder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        textureView = new TextureView(this);
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                if (videoReady && tempFile != null && tempFile.isFile()) startPlayback(st);
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
                fitVideoAspect();
            }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                releasePlayer();
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
        videoHolder.addView(textureView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        // Subtle top safe-area studio label & real resolution/duration pill
        LinearLayout topOverlay = new LinearLayout(this);
        topOverlay.setOrientation(LinearLayout.HORIZONTAL);
        topOverlay.setGravity(Gravity.CENTER_VERTICAL);
        topOverlay.setPadding(dp(12), dp(12), dp(12), dp(8));

        TextView tag = SafsataStyle.text(this, ar ? "معاينة SAFSATA" : "SAFSATA PREVIEW", 10f, Color.WHITE, true);
        tag.setPadding(dp(9), dp(4), dp(9), dp(4));
        tag.setBackground(SafsataStyle.roundedBg(0x66000000, dpF(10), 0x33FFFFFF, SafsataStyle.hairlinePx(this)));
        topOverlay.addView(tag);

        View spacer = new View(this);
        topOverlay.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        metaBadge = SafsataStyle.text(this, "", 10f, Color.WHITE, false);
        metaBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
        metaBadge.setBackground(SafsataStyle.roundedBg(0x66000000, dpF(10), 0x33FFFFFF, SafsataStyle.hairlinePx(this)));
        metaBadge.setVisibility(View.GONE);
        topOverlay.addView(metaBadge);

        stageCanvas.addView(topOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Center loader & status
        LinearLayout centerState = new LinearLayout(this);
        centerState.setOrientation(LinearLayout.VERTICAL);
        centerState.setGravity(Gravity.CENTER);
        centerState.setPadding(dp(18), dp(18), dp(18), dp(18));

        loader = new ProgressBar(this);
        centerState.addView(loader, new LinearLayout.LayoutParams(dp(34), dp(34)));

        statusText = SafsataStyle.text(this,
                ar ? "جارٍ تجهيز الريل للمعاينة…" : "Preparing Reel preview…",
                12f, 0xFFE6E6EC, false);
        statusText.setGravity(Gravity.CENTER);
        statusText.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(10);
        centerState.addView(statusText, stLp);
        stageCanvas.addView(centerState, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Subtle mute toggle inside bottom-end corner of preview
        muteBtn = SafsataStyle.text(this, ar ? "كتم" : "Mute", 11f, Color.WHITE, true);
        muteBtn.setPadding(dp(11), dp(6), dp(11), dp(6));
        muteBtn.setBackground(SafsataStyle.roundedBg(0x77000000, dpF(12), 0x33FFFFFF, SafsataStyle.hairlinePx(this)));
        muteBtn.setVisibility(View.GONE);
        muteBtn.setOnClickListener(v -> {
            muted = !muted;
            applyVolume();
            muteBtn.setText(muted ? (ar ? "تشغيل الصوت" : "Unmute") : (ar ? "كتم" : "Mute"));
        });
        FrameLayout.LayoutParams mLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        mLp.setMargins(dp(12), dp(12), dp(12), dp(12));
        stageCanvas.addView(muteBtn, mLp);

        // 3. Calm backdrop selector strip
        LinearLayout controlsCard = SafsataStyle.card(this, dark);
        controlsCard.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout bgRow = new LinearLayout(this);
        bgRow.setOrientation(LinearLayout.HORIZONTAL);
        bgRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView bgLbl = SafsataStyle.text(this, ar ? "خلفية المعاينة" : "Backdrop", 12.5f, p.sub, true);
        bgRow.addView(bgLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        for (int i = 0; i < BACKDROPS.length; i++) {
            final int idx = i;
            View swatch = new View(this);
            GradientDrawable sg = new GradientDrawable();
            sg.setShape(GradientDrawable.OVAL);
            sg.setColor(BACKDROPS[i]);
            sg.setStroke(dp(idx == backdropIdx ? 2 : 1), idx == backdropIdx ? p.accent : p.stroke);
            swatch.setBackground(sg);
            swatch.setOnClickListener(v -> {
                backdropIdx = idx;
                applyBackdrop();
                updateSwatches(bgRow);
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(26), dp(26));
            slp.setMarginStart(dp(8));
            bgRow.addView(swatch, slp);
        }
        controlsCard.addView(bgRow);

        TextView note = SafsataStyle.text(
                this,
                ar
                        ? "ملاحظة: يتم إرسال ملف الفيديو الفعلي إلى محرر ستوري Instagram عند الضغط على المشاركة، وتعديل الستوري داخل Instagram يتم بواسطة المحرر الأصلي."
                        : "Note: The actual video file is handed off to Instagram's native Story editor when sharing.",
                11f, p.sub, false);
        note.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(8);
        controlsCard.addView(note, nlp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = dp(10);
        root.addView(controlsCard, cLp);

        // 4. Primary & secondary actions
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        shareBtn = SafsataStyle.primaryButton(
                this,
                ar ? "مشاركة إلى ستوري Instagram" : "Share to Instagram Story",
                dark,
                v -> shareToStory());
        shareBtn.setEnabled(false);
        shareBtn.setAlpha(0.55f);
        actions.addView(shareBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));

        saveBtn = SafsataStyle.secondaryButton(
                this,
                ar ? "حفظ" : "Save",
                dark,
                v -> saveVideo());
        saveBtn.setMinHeight(dp(SafsataStyle.H_BTN_PRIMARY));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f);
        svLp.setMarginStart(dp(8));
        actions.addView(saveBtn, svLp);

        root.addView(actions);
        setContentView(root);

        downloadPreviewVideo();
    }

    private void updateSwatches(LinearLayout bgRow) {
        int swatchIdx = 0;
        for (int i = 0; i < bgRow.getChildCount(); i++) {
            View child = bgRow.getChildAt(i);
            if (child instanceof TextView) continue;
            GradientDrawable sg = new GradientDrawable();
            sg.setShape(GradientDrawable.OVAL);
            sg.setColor(BACKDROPS[swatchIdx]);
            boolean selected = swatchIdx == backdropIdx;
            sg.setStroke(dp(selected ? 2 : 1), selected ? p.accent : p.stroke);
            child.setBackground(sg);
            swatchIdx++;
        }
    }

    private void applyBackdrop() {
        int color = BACKDROPS[backdropIdx];
        boolean lightCanvas = backdropIdx == 4;
        int border = lightCanvas ? 0x22000000 : 0x33FFFFFF;
        stageCanvas.setBackground(SafsataStyle.roundedBg(color, dpF(28), border, Math.max(1, dp(1))));
        if (statusText != null && !videoReady) {
            statusText.setTextColor(lightCanvas ? 0xFF23232A : 0xFFE6E6EC);
        }
    }

    private void downloadPreviewVideo() {
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                File ext = getExternalFilesDir(null);
                if (ext == null) throw new IllegalStateException("External files directory unavailable");
                File dir = new File(ext, "venista_files");
                if (!dir.exists()) dir.mkdirs();
                File out = new File(dir, TEMP_FILE_NAME);
                if (out.exists()) out.delete();

                URL url = new URL(videoUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    throw new IllegalStateException("HTTP " + code);
                }

                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream fos = new FileOutputStream(out)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        if (destroyed) return;
                        fos.write(buf, 0, n);
                    }
                    fos.flush();
                }

                if (!out.isFile() || out.length() < 1024) {
                    throw new IllegalStateException("Empty video file");
                }
                tempFile = out;
                videoReady = true;

                runOnUiThread(() -> {
                    if (destroyed) return;
                    loader.setVisibility(View.GONE);
                    statusText.setVisibility(View.GONE);
                    muteBtn.setVisibility(View.VISIBLE);
                    shareBtn.setEnabled(true);
                    shareBtn.setAlpha(1f);
                    if (textureView.isAvailable()) {
                        startPlayback(textureView.getSurfaceTexture());
                    }
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    if (destroyed) return;
                    loader.setVisibility(View.GONE);
                    boolean ar = SafsataStyle.isArabic();
                    statusText.setText(ar
                            ? "تعذّر تحميل الفيديو للمعاينة.\nيمكنك المحاولة مجدداً أو حفظه مباشرة."
                            : "Could not load Reel preview.\nTry again or save directly.");
                    statusText.setVisibility(View.VISIBLE);
                });
            } finally {
                if (conn != null) {
                    try { conn.disconnect(); } catch (Throwable ignored) { }
                }
            }
        }, "SafsataReelStory").start();
    }

    private void startPlayback(SurfaceTexture st) {
        if (tempFile == null || !tempFile.isFile() || st == null) return;
        releasePlayer();
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setSurface(new Surface(st));
            mp.setDataSource(tempFile.getAbsolutePath());
            mp.setLooping(true);
            mp.setOnVideoSizeChangedListener((p, w, h) -> {
                videoW = w;
                videoH = h;
                fitVideoAspect();
            });
            mp.setOnPreparedListener(p -> {
                videoW = p.getVideoWidth();
                videoH = p.getVideoHeight();
                fitVideoAspect();
                int sec = Math.max(0, Math.round(p.getDuration() / 1000f));
                if (videoW > 0 && videoH > 0) {
                    metaBadge.setText(videoW + "×" + videoH + (sec > 0 ? " · " + sec + "s" : ""));
                    metaBadge.setVisibility(View.VISIBLE);
                }
                applyVolume();
                p.start();
            });
            mp.prepareAsync();
            player = mp;
        } catch (Throwable ignored) { }
    }

    private void fitVideoAspect() {
        if (videoW <= 0 || videoH <= 0 || stageCanvas == null || textureView == null) return;
        int boxW = stageCanvas.getWidth() - dp(16);
        int boxH = stageCanvas.getHeight() - dp(16);
        if (boxW <= 0 || boxH <= 0) return;

        float vRatio = (float) videoW / (float) videoH;
        float bRatio = (float) boxW / (float) boxH;
        int drawW;
        int drawH;
        if (vRatio > bRatio) {
            drawW = boxW;
            drawH = Math.round(boxW / vRatio);
        } else {
            drawH = boxH;
            drawW = Math.round(boxH * vRatio);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(drawW, drawH, Gravity.CENTER);
        textureView.setLayoutParams(lp);
    }

    private void applyVolume() {
        if (player == null) return;
        try {
            float vol = muted ? 0f : 1f;
            player.setVolume(vol, vol);
        } catch (Throwable ignored) { }
    }

    private void shareToStory() {
        if (!videoReady || tempFile == null || !tempFile.isFile()) {
            Toast.makeText(this, SafsataStyle.isArabic() ? "انتظر اكتمال تجهيز الفيديو" : "Please wait for video", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri contentUri = AppFileProvider.getFileUri(TEMP_FILE_NAME);
        try {
            Intent storyIntent = new Intent("com.instagram.share.ADD_TO_STORY");
            storyIntent.setDataAndType(contentUri, "video/mp4");
            storyIntent.setPackage(getPackageName());
            storyIntent.putExtra("source_application", getPackageName());
            storyIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (storyIntent.resolveActivity(getPackageManager()) != null) {
                startActivity(storyIntent);
                return;
            }
        } catch (Throwable ignored) { }

        // Honest fallback: standard Android share sheet with video/mp4 MIME type.
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("video/mp4");
            send.putExtra(Intent.EXTRA_STREAM, contentUri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, SafsataStyle.isArabic() ? "مشاركة الريل" : "Share Reel"));
        } catch (Throwable t) {
            Toast.makeText(this, SafsataStyle.isArabic() ? "تعذّر فتح المشاركة" : "Could not open share", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveVideo() {
        Toast.makeText(this, Txt.s(R.string.ifl_story_downloading), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                UrlCatalog.Entry entry = UrlCatalog.Entry.of(UrlCatalog.Kind.VIDEO, videoUrl, "mp4");
                UrlDownloader.save(getApplicationContext(), entry);
                runOnUiThread(() -> Toast.makeText(getApplicationContext(), Txt.s(R.string.ifl_comment_saved), Toast.LENGTH_SHORT).show());
            } catch (Throwable t) {
                runOnUiThread(() -> Toast.makeText(getApplicationContext(), Txt.s(R.string.ifl_story_failed), Toast.LENGTH_SHORT).show());
            }
        }, "SafsataReelSave").start();
    }

    private void releasePlayer() {
        MediaPlayer mp = player;
        player = null;
        if (mp != null) {
            try { mp.stop(); } catch (Throwable ignored) { }
            try { mp.release(); } catch (Throwable ignored) { }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            if (player != null && player.isPlaying()) player.pause();
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
            return;
        }
        try {
            if (player != null && videoReady) player.start();
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        releasePlayer();
        super.onDestroy();
    }

    private int dp(int v) {
        return SafsataStyle.dp(this, v);
    }

    private float dpF(float v) {
        return SafsataStyle.dpF(this, v);
    }
}
