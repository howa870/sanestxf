package venista.app.ui;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.features.Features;
import venista.app.media.DownloadProgress;
import venista.app.media.MediaGrab;
import venista.app.media.StoryTools;

/**
 * Adds SAFSATA's per-item actions cleanly above Instagram's own "..." options menus:
 *  - POST: Download post, Copy post link (2 options only)
 *  - REEL: Luxury INSTAVION Download Reel button only
 *  - STORY: Save story, Copy link, Mentions, Save all stories
 *  - AUDIO: Save sound
 */
final class SheetExtras {
    private static final int DEFAULT_TINT = 0xFF0A84FF;

    private enum Kind { STORY, REEL, AUDIO, POST }

    private static PopupWindow popup;
    private static Kind shownFor;
    private static int shownY = Integer.MIN_VALUE;
    private static final Rect RECT = new Rect();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable resetReelBtn;
    private static boolean reelDownloadListenerActive;

    private SheetExtras() {}

    /** Called on every MenuExtras tick with the current windows. */
    static void look(Activity a, List<View> roots) {
        View sheet = find(a, roots, "layout_container_bottom_sheet");
        Kind kind = null;
        if (sheet != null && find(a, roots, "layout_comment_thread_edittext_multiline") == null) {
            if (find(a, roots, "mimicry_menu_bottom_sheet_list") != null && find(a, roots, "reel_viewer_root") != null) {
                kind = Kind.STORY;
            } else if (find(a, roots, "action_sheet_container") != null) {
                if (find(a, roots, "clips_pivot_page_fragment") != null) kind = Kind.AUDIO;
                else if (find(a, roots, "clips_video_container") != null) kind = Kind.REEL;
                else if (find(a, roots, "row_feed_photo_imageview") != null || find(a, roots, "media_option_button") != null) kind = Kind.POST;
            }
        }
        if (kind == null) {
            dismiss();
            return;
        }
        sheet.getGlobalVisibleRect(RECT);
        show(a, roots, kind, RECT.top);
    }

    private static View find(Activity a, List<View> roots, String name) {
        int id = MenuExtras.id(a, name);
        if (id == 0) return null;
        for (View root : roots) {
            View v = root.findViewById(id);
            if (v != null && v.isShown() && v.getWidth() > 0 && v.getGlobalVisibleRect(RECT)) return v;
        }
        return null;
    }

    private static boolean isArabic(Activity a) {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || a.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static int accentColor(Activity a) {
        return SafsataStyle.palette(a).accent;
    }

    private static int dp(Activity a, int v) {
        return SafsataStyle.dp(a, v);
    }

    private static void show(Activity a, List<View> roots, Kind kind, int sheetTop) {
        int height = dp(a, 42);
        int y = Math.max(dp(a, 40), sheetTop - height - dp(a, 8));
        if (popup != null && shownFor == kind) {
            if (Math.abs(y - shownY) > 2) {
                shownY = y;
                try {
                    popup.update(0, y, -1, -1);
                } catch (Throwable ignored) { }
            }
            return;
        }
        dismiss();
        boolean ar = isArabic(a);
        boolean dlEnabled = Features.get(a, Features.POST_BUTTONS);
        boolean dark = SafsataStyle.isDark(a);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(a, 10), 0, dp(a, 10), 0);
        switch (kind) {
            case STORY:
                row.addView(pill(a, Txt.s(R.string.ifl_story_save), dark, () -> {
                    View media = find(a, roots, "reel_viewer_media_container");
                    if (media == null) media = find(a, roots, "reel_viewer_media_layout");
                    StoryTools.save(a, media);
                }));
                row.addView(pill(a, Txt.s(R.string.ifl_story_link), dark, () -> StoryTools.link(a)));
                row.addView(pill(a, Txt.s(R.string.ifl_story_mentions), dark, () -> StoryTools.mentions(a, find(a, roots, "reel_sticker_accessibility_container"))));
                row.addView(pill(a, Txt.s(R.string.ifl_bulk_all_stories), dark, () -> venista.app.media.BulkDownload.stories(a, venista.app.media.StoryMentionBadge.CURRENT_OWNER)));
                break;
            case REEL:
                if (!dlEnabled) return;
                row.addView(reelDownloadButton(a, ar, dark));
                break;
            case AUDIO:
                row.addView(pill(a, Txt.s(R.string.ifl_audio_save), dark, () -> MediaGrab.saveLatestAudio(a)));
                break;
            case POST: {
                if (!dlEnabled) return;
                final float tapY = venista.app.trace.Trace.lastDownY();
                row.addView(pill(a, ar ? "تحميل المنشور" : "Download Post", dark, () -> MediaGrab.downloadPostAt(a, tapY)));
                row.addView(pill(a, ar ? "تحميل المجموعة كاملة" : "Download Carousel", dark, () -> {
                    String author = venista.app.media.PostInfo.author(a, tapY);
                    venista.app.media.BulkDownload.carousel(a, author);
                }));
                row.addView(pill(a, ar ? "نسخ رابط المنشور" : "Copy Link", dark, () -> MediaGrab.copyPostLink(a, tapY)));
                if (Features.get(a, Features.EXACT_DATES)) {
                    row.addView(pill(a, ar ? "التفاصيل والتاريخ" : "Info & Date", dark, () -> venista.app.media.PostInfo.show(a, tapY)));
                }
                break;
            }
        }
        android.widget.HorizontalScrollView wrap = new android.widget.HorizontalScrollView(a);
        wrap.setHorizontalScrollBarEnabled(false);
        wrap.setFillViewport(true);
        wrap.addView(row, new android.widget.FrameLayout.LayoutParams(-2, -1));
        popup = new PopupWindow(wrap, -1, height, false);
        popup.setClippingEnabled(false);
        shownFor = kind;
        shownY = y;
        try {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) {
                popup = null;
                shownFor = null;
                return;
            }
            View decor = a.getWindow().getDecorView();
            if (decor == null) {
                popup = null;
                shownFor = null;
                return;
            }
            popup.showAtLocation(decor, Gravity.TOP | Gravity.START, 0, y);
            Diag.note("sheet.extras", "shown in " + kind + " menu");
        } catch (Throwable t) {
            popup = null;
            shownFor = null;
            Diag.note("sheet.extras", "failed: " + t);
        }
    }

    private static TextView pill(Activity a, String labelText, boolean dark, Runnable action) {
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        TextView b = SafsataStyle.text(a, labelText, 12.5f, p.text, true);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        b.setSingleLine(true);
        b.setPadding(dp(a, 15), 0, dp(a, 15), 0);
        GradientDrawable shape = SafsataStyle.roundedBg(
                p.card,
                SafsataStyle.dpF(a, SafsataStyle.R_BTN_SM),
                SafsataStyle.withAlpha(p.accent, dark ? 0x55 : 0x38),
                SafsataStyle.strokePx(a));
        b.setBackground(SafsataStyle.ripple(a, shape, SafsataStyle.R_BTN_SM, dark));
        b.setElevation(dp(a, 2));
        SafsataStyle.applyPressScale(b);
        b.setOnClickListener(v -> {
            venista.app.trace.Trace.event("ACT", "SAFSATA menu action: " + labelText);
            SafsataStyle.applyTapFeedback(v);
            try {
                action.run();
            } catch (Throwable t) {
                Diag.note("sheet.error", android.util.Log.getStackTraceString(t));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
        lp.setMargins(dp(a, 4), 0, dp(a, 4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * Luxury dual-mode INSTAVION "Download Reel" button (Obsidian & Gold in Dark mode,
     * Ivory & Burnished Gold in Light mode) with crisp download icon, smooth press feedback,
     * and live download progress / success / error state bound to DownloadProgress.
     */
    private static View reelDownloadButton(final Activity a, final boolean ar, final boolean dark) {
        final String idleLabel = ar ? "تحميل الريل" : "Download Reel";
        final int goldText = dark ? 0xFFF2D070 : 0xFF7B550A;
        final int goldIcon = dark ? 0xFFEBC860 : 0xFF9A6F14;

        final LinearLayout btn = new LinearLayout(a);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        btn.setPadding(dp(a, 18), 0, dp(a, 18), 0);
        btn.setMinimumWidth(dp(a, 152));
        btn.setElevation(dp(a, 4));
        btn.setClipToOutline(true);

        final ReelDownloadBgDrawable bg = new ReelDownloadBgDrawable(dp(a, 21), dark);
        btn.setBackground(SafsataStyle.ripple(a, bg, 21, dark));

        final DownloadIconDrawable iconDrawable = new DownloadIconDrawable(goldIcon);
        final ImageView icon = new ImageView(a);
        icon.setImageDrawable(iconDrawable);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(a, 17), dp(a, 17));
        ilp.setMarginEnd(dp(a, 8));
        btn.addView(icon, ilp);

        final TextView label = SafsataStyle.text(a, idleLabel, 13f, goldText, true);
        label.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        label.setLetterSpacing(ar ? 0f : 0.03f);
        label.setSingleLine(true);
        label.setGravity(Gravity.CENTER);
        btn.addView(label, new LinearLayout.LayoutParams(-2, -2));

        final int[] dlState = new int[]{0}; // 0=idle, 1=downloading
        final Runnable applyIdle = () -> {
            dlState[0] = 0;
            bg.setState(0f, 0);
            iconDrawable.setState(0, goldIcon);
            label.setText(idleLabel);
            label.setTextColor(goldText);
            btn.setEnabled(true);
        };

        final DownloadProgress.StatusListener listener = new DownloadProgress.StatusListener() {
            @Override public void onStarted(String title) {
                MAIN.post(() -> {
                    if (!reelDownloadListenerActive || a.isFinishing() || a.isDestroyed() || !btn.isAttachedToWindow()) return;
                    if (resetReelBtn != null) {
                        MAIN.removeCallbacks(resetReelBtn);
                        resetReelBtn = null;
                    }
                    dlState[0] = 1;
                    bg.setState(0.08f, 1);
                    iconDrawable.setState(0, goldIcon);
                    label.setText(ar ? "جاري التحميل..." : "Downloading...");
                    label.setTextColor(goldText);
                });
            }

            @Override public void onProgress(final long done, final long total) {
                MAIN.post(() -> {
                    if (!reelDownloadListenerActive || dlState[0] != 1 || a.isFinishing() || a.isDestroyed() || !btn.isAttachedToWindow()) return;
                    if (total > 0) {
                        int pct = (int) Math.max(0L, Math.min(100L, (done * 100L) / total));
                        bg.setState(pct / 100f, 1);
                        label.setText(ar ? ("جاري التحميل " + pct + "%") : ("Downloading " + pct + "%"));
                    } else {
                        bg.setState(0.35f, 1);
                        label.setText(ar ? "جاري التحميل..." : "Downloading...");
                    }
                });
            }

            @Override public void onFinished(final boolean ok, final boolean cancelled, final String message) {
                MAIN.post(() -> {
                    if (!reelDownloadListenerActive || a.isFinishing() || a.isDestroyed() || !btn.isAttachedToWindow()) return;
                    dlState[0] = 0;
                    if (resetReelBtn != null) {
                        MAIN.removeCallbacks(resetReelBtn);
                        resetReelBtn = null;
                    }
                    if (cancelled) {
                        applyIdle.run();
                        return;
                    }
                    if (ok) {
                        int okColor = dark ? 0xFFA5E6B8 : 0xFF1F6E3D;
                        bg.setState(1f, 2);
                        iconDrawable.setState(1, okColor);
                        label.setText(ar ? "تم التحميل" : "Downloaded");
                        label.setTextColor(okColor);
                    } else {
                        int errColor = dark ? 0xFFF2A2A2 : 0xFF9F2A2A;
                        bg.setState(0f, 3);
                        iconDrawable.setState(2, errColor);
                        label.setText(ar ? "فشل التحميل" : "Download failed");
                        label.setTextColor(errColor);
                    }
                    resetReelBtn = () -> {
                        resetReelBtn = null;
                        if (a.isFinishing() || a.isDestroyed() || !btn.isAttachedToWindow()) return;
                        applyIdle.run();
                    };
                    MAIN.postDelayed(resetReelBtn, ok ? 2400L : 2800L);
                });
            }
        };

        reelDownloadListenerActive = true;
        DownloadProgress.setListener(listener);

        SafsataStyle.applyPressScale(btn);
        btn.setOnClickListener(v -> {
            if (dlState[0] == 1) return;
            venista.app.trace.Trace.event("ACT", "SAFSATA menu action: " + idleLabel);
            SafsataStyle.applyTapFeedback(v);
            try {
                MediaGrab.chooseVideo(a, "CLIPS");
            } catch (Throwable t) {
                Diag.note("sheet.error", android.util.Log.getStackTraceString(t));
                int errColor = dark ? 0xFFF2A2A2 : 0xFF9F2A2A;
                bg.setState(0f, 3);
                iconDrawable.setState(2, errColor);
                label.setText(ar ? "فشل التحميل" : "Download failed");
                label.setTextColor(errColor);
                if (resetReelBtn != null) MAIN.removeCallbacks(resetReelBtn);
                resetReelBtn = () -> {
                    resetReelBtn = null;
                    applyIdle.run();
                };
                MAIN.postDelayed(resetReelBtn, 2600L);
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
        lp.setMargins(dp(a, 6), 0, dp(a, 6), 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    private static final class ReelDownloadBgDrawable extends android.graphics.drawable.Drawable {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF fillRect = new RectF();
        private final RectF strokeRect = new RectF();
        private final float radius;
        private final boolean dark;
        private float progress;
        private int mode; // 0=idle, 1=downloading, 2=success, 3=error
        private float lastW = -1f;

        ReelDownloadBgDrawable(float radiusPx, boolean dark) {
            this.radius = radiusPx;
            this.dark = dark;
            border.setStyle(Paint.Style.STROKE);
        }

        void setState(float progress, int mode) {
            this.progress = Math.max(0f, Math.min(1f, progress));
            this.mode = mode;
            lastW = -1f;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width();
            float h = rect.height();
            if (w <= 0 || h <= 0) return;
            if (w != lastW) {
                lastW = w;
                if (dark) {
                    bg.setShader(new LinearGradient(
                            rect.left, rect.top, rect.right, rect.bottom,
                            new int[]{0xFF1A150C, 0xFF0A0907},
                            null, Shader.TileMode.CLAMP));
                } else {
                    bg.setShader(new LinearGradient(
                            rect.left, rect.top, rect.right, rect.bottom,
                            new int[]{0xFFFFFDF7, 0xFFF2E6CD},
                            null, Shader.TileMode.CLAMP));
                }
                if (mode == 2) {
                    border.setShader(null);
                    border.setColor(dark ? 0x997AD698 : 0x882E7D4A);
                    fill.setColor(dark ? 0x267AD698 : 0x222E7D4A);
                } else if (mode == 3) {
                    border.setShader(null);
                    border.setColor(dark ? 0x99E57373 : 0x88A33434);
                    fill.setColor(dark ? 0x22E57373 : 0x1CA33434);
                } else {
                    border.setShader(new LinearGradient(
                            rect.left, rect.top, rect.right, rect.bottom,
                            dark ? new int[]{0xFFFFEBA8, 0xFFD4AF37, 0xFF9C721A}
                                 : new int[]{0xFFD6AC46, 0xFF9E741B, 0xFFB88B28},
                            new float[]{0f, 0.55f, 1f},
                            Shader.TileMode.CLAMP));
                    fill.setColor(dark ? 0x30D4AF37 : 0x28C4962C);
                }
            }

            float r = Math.min(radius, h * 0.5f);
            canvas.drawRoundRect(rect, r, r, bg);

            if (mode == 1 && progress > 0f) {
                fillRect.set(rect.left, rect.top, rect.left + w * progress, rect.bottom);
                canvas.save();
                Path clip = new Path();
                clip.addRoundRect(rect, r, r, Path.Direction.CW);
                canvas.clipPath(clip);
                canvas.drawRect(fillRect, fill);
                canvas.restore();
            } else if (mode == 2) {
                canvas.drawRoundRect(rect, r, r, fill);
            }

            float sw = Math.max(1.5f, h * 0.036f);
            border.setStrokeWidth(sw);
            float inset = sw * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, r - inset), Math.max(0f, r - inset), border);
        }

        @Override public void setAlpha(int alpha) { bg.setAlpha(alpha); fill.setAlpha(alpha); border.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { bg.setColorFilter(cf); border.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class DownloadIconDrawable extends android.graphics.drawable.Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path downloadPath = new Path();
        private final Path checkPath = new Path();
        private final Path errorPath = new Path();
        private int state; // 0=download, 1=check, 2=error

        DownloadIconDrawable(int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);

            // Crisp arrow down into tray (24x24 viewBox)
            downloadPath.moveTo(12f, 4f);
            downloadPath.lineTo(12f, 14.5f);
            downloadPath.moveTo(7.5f, 10.5f);
            downloadPath.lineTo(12f, 15f);
            downloadPath.lineTo(16.5f, 10.5f);
            downloadPath.moveTo(5f, 16.5f);
            downloadPath.lineTo(5f, 18.5f);
            downloadPath.quadTo(5f, 20f, 6.5f, 20f);
            downloadPath.lineTo(17.5f, 20f);
            downloadPath.quadTo(19f, 20f, 19f, 18.5f);
            downloadPath.lineTo(19f, 16.5f);

            // Checkmark
            checkPath.moveTo(5.5f, 12.5f);
            checkPath.lineTo(10f, 17f);
            checkPath.lineTo(18.5f, 7.5f);

            // Alert exclamation mark inside circle hint
            errorPath.moveTo(12f, 5.5f);
            errorPath.lineTo(12f, 13.5f);
            errorPath.moveTo(12f, 17.5f);
            errorPath.lineTo(12f, 18f);
        }

        void setState(int state, int color) {
            this.state = state;
            paint.setColor(color);
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float scale = Math.min(b.width(), b.height()) / 24f;
            canvas.save();
            canvas.translate(b.centerX() - 12f * scale, b.centerY() - 12f * scale);
            canvas.scale(scale, scale);
            canvas.drawPath(state == 1 ? checkPath : state == 2 ? errorPath : downloadPath, paint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static void dismiss() {
        if (resetReelBtn != null) {
            MAIN.removeCallbacks(resetReelBtn);
            resetReelBtn = null;
        }
        if (reelDownloadListenerActive) {
            reelDownloadListenerActive = false;
            DownloadProgress.setListener(null);
        }
        PopupWindow p = popup;
        popup = null;
        shownFor = null;
        shownY = Integer.MIN_VALUE;
        if (p != null) {
            try {
                p.dismiss();
            } catch (Throwable ignored) { }
        }
    }
}
