package venista.app.media;

import android.app.Activity;
import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Picture;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.inspector.WindowInspector;
import android.widget.AbsListView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

import venista.app.diag.Diag;
import venista.app.ui.ComposeNodes;
import venista.app.ui.MenuExtras;
import venista.app.ui.SafsataStyle;
import venista.app.ui.SvgPath;

/**
 * Always-visible inline copy icon button placed directly beside each comment's Like (heart) button.
 *
 * <p>Supports ALL Instagram 459/460 comment sheet architectures:</p>
 * <ol>
 *   <li>Classic Android Views ({@code TextView} / custom {@code Layout} views): inserts directly
 *       inside safe horizontal {@code LinearLayout} rows beside the heart button, or falls back to
 *       an elevated overlay layer on the active comment window.</li>
 *   <li>Litho {@code ComponentHost} rows: reads exact drawn text from {@code Layout} fields inside
 *       attached {@code Drawable}s as well as direct view fields.</li>
 *   <li>Per-row {@code AndroidComposeView} inside a {@code RecyclerView} (Instagram 459 pattern):
 *       reads each row's own Compose semantics tree individually.</li>
 *   <li>Single-host pure Jetpack Compose bottom sheet (no legacy XML comment IDs): detects the
 *       sheet via visible comment markers ("التعليقات" / "Comments" / composer / replies) and pairs
 *       every heart node (including non-clickable Icon nodes inside clickable wrappers and Arabic
 *       descriptions) with its exact comment body text.</li>
 * </ol>
 */
public final class CommentTools {
    private static final String TAG_LAYER = "ifl_comment_tools_layer";
    private static final String TAG_CHIP = "ifl_comment_chip";
    private static final long SCAN_MS = 150L;
    private static final long HEARTBEAT_MS = 200L;
    private static final long COMPOSE_SCAN_MS = 220L;
    private static final int MIN_IMAGE_DP = 48;
    private static final int BTN_DP = 28;
    private static final int ICON_DP = 15;

    private static final String COPY_SVG =
            "M9 9H19A2 2 0 0 1 21 11V19A2 2 0 0 1 19 21H11A2 2 0 0 1 9 19V11A2 2 0 0 1 11 9Z "
                    + "M5 15H4A2 2 0 0 1 2 13V4A2 2 0 0 1 4 2H13A2 2 0 0 1 15 4V5";
    private static final String SAVE_SVG =
            "M12 4V14.5 M7.8 10.7L12 15L16.2 10.7 M5 19H19";

    // Covers ASCII 0-9, Arabic-Indic \u0660-\u0669 (٠-٩), and Extended Arabic-Indic \u06F0-\u06F9 (۰-۹).
    private static final String D = "[0-9\\u0660-\\u0669\\u06F0-\\u06F9]";

    private static final Pattern TIMESTAMP_PAT = Pattern.compile(
            "^" + D + "+\\s*(s|m|h|d|w|y|mo|min|hr|ث|د|س|ي|أ|ش|ثا|دق|أسبوع|اسبوع|شهر|سنة)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PURE_COUNT_PAT = Pattern.compile(
            "^" + D + "[" + D.substring(1, D.length() - 1) + ".,kKmM\\u066B\\u066C]*$");
    private static final Pattern COUNT_ACTION_PAT = Pattern.compile(
            "^(" + D + "+[.,kKmM\\s]*(likes?|replies?|إعجاب|إعجاباً|إعجابات|رد|ردود)?"
                    + "|view\\s+" + D + ".*"
                    + "|view\\s+all\\s+" + D + ".*"
                    + "|view\\s+replies?"
                    + "|view\\s+more\\s+replies?"
                    + "|عرض\\s+" + D + ".*"
                    + "|عرض\\s+(الردود|المزيد|المزيد\\s+من\\s+الردود|رد\\s+إضافي|ردود\\s+إضافية).*"
                    + "|see\\s+translation|عرض\\s+الترجمة"
                    + "|see\\s+more|عرض\\s+المزيد"
                    + "|hide\\s+replies|إخفاء\\s+الردود"
                    + "|reply|رد|ردّ"
                    + "|like|unlike|إعجاب|الإعجاب|أعجبني|إلغاء\\s+الإعجاب|إزالة\\s+الإعجاب"
                    + "|pinned|مثبّت|مثبت|edited|معدّل|معدل|author|المؤلف|creator|المنشئ|send|إرسال"
                    + "|التعليقات|comments|ما\\s+رأيك\\s+في\\s+هذا[؟?]?|إضافة\\s+تعليق.*|add\\s+a\\s+comment.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UI_LABEL_PAT = Pattern.compile(
            "^(نسخ التعليق|نسخ|تم النسخ|تم نسخ التعليق|حفظ الصورة|حفظ الصور(\\s*\\(" + D + "+\\))?|حفظ|copy|copied|comment copied|save(\\s*\\(" + D + "+\\))?|safsata|instavion|انستا فيون)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LIKE_DESC_PAT = Pattern.compile(
            ".*(like\\s+comment|unlike\\s+comment|double\\s+tap\\s+to\\s+like|\\blike\\b|\\bunlike\\b|\\bheart\\b|إعجاب|الإعجاب|اعجاب|أعجبني|اعجبني|لايك|إزالة\\s+الإعجاب|تسجيل\\s+الإعجاب).*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COMMENT_SHEET_MARKER_PAT = Pattern.compile(
            "^(التعليقات|comments|ما\\s+رأيك\\s+في\\s+هذا[؟?]?|إضافة\\s+تعليق.*|add\\s+a\\s+comment.*|عرض\\s+" + D + "+.*رد.*|view\\s+" + D + "+.*repl.*|لا\\s+توجد\\s+تعليقات.*|no\\s+comments\\s+yet.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HANDLE_PAT = Pattern.compile("^@?[A-Za-z0-9._]{2,32}$");
    private static final Pattern PROFILE_DESC_PAT = Pattern.compile(
            ".*(profile\\s+picture|avatar|صورة\\s+الملف|الصورة\\s+الشخصية|ملف\\s+شخصي).*",
            Pattern.CASE_INSENSITIVE);

    private static final String[] COMMENT_BODY_IDS = {
            "row_comment_textview_comment",
            "comment_textview",
            "row_comment_textview_content",
            "comment_body"
    };

    private static final String[] COMMENT_LIKE_IDS = {
            "row_comment_imageview_like",
            "comment_like_button",
            "row_comment_like_button",
            "like_button",
            "comment_row_like",
            "like_icon",
            "row_comment_like_icon",
            "comment_like_icon",
            "row_comment_like_container",
            "comment_like_imageview"
    };

    private static final String[] COMMENT_SCREEN_IDS = {
            "comment_list_view",
            "comments_recycler_view",
            "comment_row_view_container",
            "layout_comment_thread_edittext",
            "layout_comment_thread_edittext_multiline",
            "comment_composer_text_view",
            "comment_composer_edit_text"
    };

    private static final String[] BOTTOM_SHEET_IDS = {
            "layout_container_bottom_sheet",
            "bottom_sheet_container",
            "igds_bottom_sheet",
            "modal_container"
    };

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, Screen> ACTIVE = new WeakHashMap<>();
    private static boolean installed;

    private CommentTools() {}

    public static void start(Application application) {
        if (installed || application == null) return;
        installed = true;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { attach(a); }
            @Override public void onActivityPaused(Activity a) { detach(a); }
            @Override public void onActivityDestroyed(Activity a) { detach(a); }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    private static void attach(Activity a) {
        if (a == null || a.getClass().getName().startsWith("venista.") || ACTIVE.containsKey(a)) return;
        try {
            Screen s = new Screen(a);
            ACTIVE.put(a, s);
            s.begin();
        } catch (Throwable t) {
            Diag.note("comment.attach", t.toString());
        }
    }

    private static void detach(Activity a) {
        Screen s = ACTIVE.remove(a);
        if (s != null) s.end();
    }

    /** Extracted content descriptor for a single comment or reply row. */
    private static final class Content {
        final String text;
        final List<ImageView> images;
        final WeakReference<View> likeViewRef;
        final boolean fromComposeRow;
        final View composeHost;
        final Rect composeHeartBounds;

        Content(String text, List<ImageView> images, View likeView,
                boolean fromComposeRow, View composeHost, Rect composeHeartBounds) {
            this.text = text == null ? "" : text.trim();
            this.images = images;
            this.likeViewRef = likeView == null ? null : new WeakReference<>(likeView);
            this.fromComposeRow = fromComposeRow;
            this.composeHost = composeHost;
            this.composeHeartBounds = composeHeartBounds;
        }

        boolean hasText() { return !text.isEmpty(); }
        boolean hasImage() { return !images.isEmpty(); }
        boolean isEmpty() { return !hasText() && !hasImage(); }
    }

    /** Descriptor for a safe inline insertion slot inside a classic horizontal LinearLayout row. */
    private static final class InlineSlot {
        final LinearLayout parent;
        final int index;
        final boolean isVerticalLikeColumn;
        final int heartTopOffsetPx;

        InlineSlot(LinearLayout parent, int index, boolean isVerticalLikeColumn, int heartTopOffsetPx) {
            this.parent = parent;
            this.index = index;
            this.isVerticalLikeColumn = isVerticalLikeColumn;
            this.heartTopOffsetPx = heartTopOffsetPx;
        }
    }

    /** Icon-only copy/save button group bound strictly to one comment row. */
    private static final class RowBar {
        final View row;
        final ViewGroup layer;
        final LinearLayout container;
        final FrameLayout copyBtn;
        final FrameLayout saveBtn;
        final ImageView copyIcon;
        final ImageView saveIcon;
        WeakReference<View> likeRef;
        WeakReference<LinearLayout> inlineParentRef;
        WeakReference<View> composeHostRef;
        Rect composeHeartBounds;
        boolean fromComposeRow;
        String boundText = "";
        int boundImageCount = -1;
        boolean lastDark;
        boolean lastLikeOnRight = true;
        boolean isInline;

        RowBar(Activity a, View row, ViewGroup layer, boolean dark, boolean ar) {
            this.row = row;
            this.layer = layer;
            this.lastDark = dark;

            container = new LinearLayout(a);
            container.setTag(TAG_CHIP);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            container.setVisibility(View.VISIBLE);

            copyIcon = makeIconView(a);
            copyBtn = makeIconButton(a, copyIcon, ar ? "نسخ" : "Copy");

            saveIcon = makeIconView(a);
            saveBtn = makeIconButton(a, saveIcon, ar ? "حفظ" : "Save");

            int size = dp(a, BTN_DP);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(size, size);
            clp.setMarginEnd(dp(a, 2));
            container.addView(copyBtn, clp);

            container.addView(saveBtn, new LinearLayout.LayoutParams(size, size));

            copyBtn.setOnClickListener(v -> {
                if (this.fromComposeRow) {
                    View ch = this.composeHostRef == null ? null : this.composeHostRef.get();
                    copyLiveFromComposeRow(a, ch != null ? ch : this.row, SafsataStyle.isArabic());
                } else {
                    copyLiveFromRow(a, this.row, this.layer, SafsataStyle.isArabic());
                }
            });
            saveBtn.setOnClickListener(v -> saveLiveFromRow(a, this.row, this.layer, SafsataStyle.isArabic()));

            applyTheme(a, dark);
        }

        void applyTheme(Activity a, boolean dark) {
            this.lastDark = dark;
            int iconColor = dark ? 0xE0F5F5F7 : 0xCC262626;
            copyBtn.setBackground(SafsataStyle.ripple(a, new ColorDrawable(Color.TRANSPARENT), BTN_DP / 2, dark));
            saveBtn.setBackground(SafsataStyle.ripple(a, new ColorDrawable(Color.TRANSPARENT), BTN_DP / 2, dark));
            copyIcon.setImageDrawable(new TinySvgDrawable(COPY_SVG, iconColor));
            saveIcon.setImageDrawable(new TinySvgDrawable(SAVE_SVG, iconColor));
        }

        void setSide(boolean likeOnRight) {
            if (lastLikeOnRight != likeOnRight) {
                lastLikeOnRight = likeOnRight;
                container.setLayoutDirection(likeOnRight ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            }
        }

        void bind(Activity a, Content content, boolean dark, boolean ar) {
            this.boundText = content.text;
            this.boundImageCount = content.images.size();
            this.likeRef = content.likeViewRef;
            this.fromComposeRow = content.fromComposeRow;
            this.composeHostRef = content.composeHost == null ? null : new WeakReference<>(content.composeHost);
            this.composeHeartBounds = content.composeHeartBounds == null ? null : new Rect(content.composeHeartBounds);
            if (dark != lastDark) applyTheme(a, dark);

            copyBtn.setVisibility(content.hasText() ? View.VISIBLE : View.GONE);
            saveBtn.setVisibility(content.hasImage() ? View.VISIBLE : View.GONE);

            if (content.hasText()) {
                copyBtn.setContentDescription(ar ? "نسخ" : "Copy");
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) copyBtn.getLayoutParams();
                lp.setMarginEnd(content.hasImage() ? dp(a, 2) : 0);
                copyBtn.setLayoutParams(lp);
            }
            if (content.hasImage()) {
                saveBtn.setContentDescription(ar ? "حفظ" : "Save");
            }
        }

        void detachFromParent() {
            ViewParent p = container.getParent();
            if (p instanceof ViewGroup) {
                try {
                    ((ViewGroup) p).removeView(container);
                } catch (Throwable ignored) { }
            }
            inlineParentRef = null;
            isInline = false;
        }
    }

    /** Icon-only copy button bound to one live Jetpack Compose heart node inside a shared host. */
    private static final class ComposeBar {
        final View host;
        final int heartId;
        final FrameLayout copyBtn;
        final ImageView copyIcon;
        final Rect lastHeartBounds = new Rect();
        String boundText = "";
        boolean lastDark;

        ComposeBar(Activity a, View host, int heartId, boolean dark, boolean ar) {
            this.host = host;
            this.heartId = heartId;
            this.lastDark = dark;

            copyIcon = makeIconView(a);
            copyBtn = makeIconButton(a, copyIcon, ar ? "نسخ" : "Copy");
            copyBtn.setVisibility(View.VISIBLE);
            copyBtn.setOnClickListener(v -> copyLiveFromSharedCompose(a, this.host, this.heartId, this.lastHeartBounds, SafsataStyle.isArabic()));
            applyTheme(a, dark);
        }

        void applyTheme(Activity a, boolean dark) {
            this.lastDark = dark;
            int iconColor = dark ? 0xE0F5F5F7 : 0xCC262626;
            copyBtn.setBackground(SafsataStyle.ripple(a, new ColorDrawable(Color.TRANSPARENT), BTN_DP / 2, dark));
            copyIcon.setImageDrawable(new TinySvgDrawable(COPY_SVG, iconColor));
        }
    }

    private static ImageView makeIconView(Activity a) {
        ImageView iv = new ImageView(a);
        iv.setTag(TAG_CHIP);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return iv;
    }

    private static FrameLayout makeIconButton(Activity a, ImageView icon, String contentDesc) {
        FrameLayout btn = new FrameLayout(a);
        btn.setTag(TAG_CHIP);
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setVisibility(View.VISIBLE);
        btn.setContentDescription(contentDesc);
        int ic = dp(a, ICON_DP);
        btn.addView(icon, new FrameLayout.LayoutParams(ic, ic, Gravity.CENTER));
        SafsataStyle.applyPressScale(btn);
        return btn;
    }

    private static final class TinySvgDrawable extends Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path;

        TinySvgDrawable(String svg, int color) {
            paint.setColor(color);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(2.0f);
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            android.graphics.Path parsed = SvgPath.parse(svg);
            path = parsed != null ? parsed : new android.graphics.Path();
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            canvas.save();
            float scale = Math.min(b.width(), b.height()) / 24f;
            canvas.translate(b.centerX() - 12f * scale, b.centerY() - 12f * scale);
            canvas.scale(scale, scale);
            canvas.drawPath(path, paint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static final class Screen implements ViewTreeObserver.OnPreDrawListener {
        private final Activity activity;
        private final ViewGroup decor;
        private final FrameLayout layer;
        private ViewGroup targetRoot;
        private ViewTreeObserver observedVto;
        private final Map<View, RowBar> bars = new HashMap<>();
        private final Map<String, ComposeBar> composeBars = new HashMap<>();
        private final int[] origin = new int[2];
        private final int[] rowPos = new int[2];
        private final int[] likePos = new int[2];
        private final Rect listClip = new Rect();
        private final Rect rowVis = new Rect();
        private final Rect composeRect = new Rect();
        private final Rect hostRect = new Rect();
        private final List<View> foundRows = new ArrayList<>();
        private View commentList;
        private View composeSheetRoot;
        private long lastScan;
        private long lastComposeScan;
        private String lastDiag = "";
        private boolean active;

        private final Runnable heartbeat = new Runnable() {
            @Override public void run() {
                if (!active) return;
                try {
                    long now = SystemClock.uptimeMillis();
                    scan(now);
                    positionOverlayBars();
                } catch (Throwable t) {
                    layer.setVisibility(View.GONE);
                    Diag.note("comment.heartbeat", t.toString());
                }
                if (active) MAIN.postDelayed(this, HEARTBEAT_MS);
            }
        };

        Screen(Activity a) {
            activity = a;
            decor = (ViewGroup) a.getWindow().getDecorView();
            targetRoot = decor;
            layer = new FrameLayout(a);
            layer.setTag(TAG_LAYER);
            layer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            layer.setClipChildren(true);
            layer.setClickable(false);
            layer.setFocusable(false);
            layer.setElevation(dp(a, 18));
        }

        void begin() {
            active = true;
            attachLayerTo(decor);
            MAIN.post(heartbeat);
        }

        void end() {
            active = false;
            MAIN.removeCallbacks(heartbeat);
            detachPreDraw();
            clearClassicBars();
            clearComposeBars();
            ViewParent p = layer.getParent();
            if (p instanceof ViewGroup) {
                try {
                    ((ViewGroup) p).removeView(layer);
                } catch (Throwable ignored) { }
            }
            targetRoot = decor;
        }

        private void attachLayerTo(ViewGroup root) {
            if (root == null) root = decor;
            if (layer.getParent() != root) {
                ViewParent prev = layer.getParent();
                if (prev instanceof ViewGroup) {
                    try {
                        ((ViewGroup) prev).removeView(layer);
                    } catch (Throwable ignored) { }
                }
                detachPreDraw();
                try {
                    root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
                    layer.setElevation(dp(activity, 18));
                    layer.bringToFront();
                    targetRoot = root;
                } catch (Throwable t) {
                    Diag.note("comment.attach_layer", t.toString());
                    targetRoot = decor;
                }
                attachPreDraw(targetRoot);
            } else if (root.getChildCount() > 0 && root.getChildAt(root.getChildCount() - 1) != layer) {
                layer.bringToFront();
            }
        }

        private void attachPreDraw(View root) {
            try {
                ViewTreeObserver vto = root.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.addOnPreDrawListener(this);
                    observedVto = vto;
                }
            } catch (Throwable ignored) { }
        }

        private void detachPreDraw() {
            if (observedVto != null && observedVto.isAlive()) {
                try {
                    observedVto.removeOnPreDrawListener(this);
                } catch (Throwable ignored) { }
            }
            observedVto = null;
        }

        @Override public boolean onPreDraw() {
            if (!active) return true;
            try {
                long now = SystemClock.uptimeMillis();
                if (now - lastScan >= SCAN_MS) {
                    lastScan = now;
                    scan(now);
                }
                positionOverlayBars();
            } catch (Throwable t) {
                layer.setVisibility(View.GONE);
                Diag.note("comment.frame", t.toString());
            }
            return true;
        }

        private ViewGroup findActiveCommentRoot() {
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    List<View> roots = WindowInspector.getGlobalWindowViews();
                    if (roots != null) {
                        for (int i = roots.size() - 1; i >= 0; i--) {
                            View r = roots.get(i);
                            if (!(r instanceof ViewGroup) || !r.isShown()) continue;
                            if (TAG_LAYER.equals(r.getTag()) || TAG_CHIP.equals(r.getTag())) continue;
                            if (hasLegacyCommentAnchor(r)) {
                                return (ViewGroup) r;
                            }
                        }
                        // Second pass: secondary dialog/sheet windows or bottom sheets without legacy XML IDs.
                        for (int i = roots.size() - 1; i >= 0; i--) {
                            View r = roots.get(i);
                            if (!(r instanceof ViewGroup) || !r.isShown()) continue;
                            if (TAG_LAYER.equals(r.getTag()) || TAG_CHIP.equals(r.getTag())) continue;
                            if (r != decor && findFirstShown(r, BOTTOM_SHEET_IDS) != null) {
                                return (ViewGroup) r;
                            }
                            if (r != decor && hasComposeHost(r)) {
                                return (ViewGroup) r;
                            }
                        }
                    }
                } catch (Throwable ignored) { }
            }
            return decor;
        }

        private boolean hasLegacyCommentAnchor(View root) {
            for (String n : COMMENT_SCREEN_IDS) {
                int id = MenuExtras.id(activity, n);
                if (id == 0) continue;
                View v = root.findViewById(id);
                if (v != null && v.isShown() && !isOverlayView(v, layer)) return true;
            }
            return false;
        }

        private boolean hasComposeHost(View root) {
            if (root == null || root.getVisibility() != View.VISIBLE || isOverlayView(root, layer)) return false;
            if (root.getClass().getName().endsWith("AndroidComposeView") && root.getHeight() >= dp(activity, 100)) {
                return true;
            }
            if (root instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) root;
                for (int i = 0; i < g.getChildCount(); i++) {
                    if (hasComposeHost(g.getChildAt(i))) return true;
                }
            }
            return false;
        }

        private void scan(long now) {
            lastScan = now;
            if (!venista.app.features.Features.get(activity, venista.app.features.Features.COPY_TOOLS)
                    && !venista.app.features.Features.get(activity, venista.app.features.Features.COMMENT_GIF_INFO)) {
                clearClassicBars();
                clearComposeBars();
                layer.setVisibility(View.GONE);
                return;
            }
            ViewGroup activeRoot = findActiveCommentRoot();
            boolean hasLegacy = hasLegacyCommentAnchor(activeRoot);
            View bottomSheet = findFirstShown(activeRoot, BOTTOM_SHEET_IDS);
            boolean maybeCommentSheet = hasLegacy || bottomSheet != null || activeRoot != decor;

            if (activeRoot != targetRoot || (layer.getParent() == activeRoot
                    && activeRoot.getChildAt(activeRoot.getChildCount() - 1) != layer
                    && hasOverlayBars())) {
                attachLayerTo(activeRoot);
            }

            if (!maybeCommentSheet) {
                clearClassicBars();
                clearComposeBars();
                layer.setVisibility(View.GONE);
                return;
            }

            // 1. Classic View / Litho / per-row ComposeView rows inside comment_list_view or comment_row_view_container.
            foundRows.clear();
            commentList = findFirstShown(activeRoot, "comment_list_view", "comments_recycler_view");
            if (commentList instanceof ViewGroup) {
                collectLeafCommentRows((ViewGroup) commentList, foundRows, new HashSet<View>(), 0);
            }
            if (foundRows.isEmpty()) {
                Set<View> seen = new HashSet<>();
                List<View> anchors = new ArrayList<>();
                collectShown(activeRoot, anchors, "comment_row_view_container");
                if (!anchors.isEmpty()) {
                    for (View v : anchors) {
                        if (seen.add(v) && isCandidateRow(v) && countCommentAnchors(activity, v, layer) <= 1) {
                            foundRows.add(v);
                        }
                    }
                } else if (hasLegacy) {
                    List<View> inner = new ArrayList<>();
                    collectShown(activeRoot, inner, "row_comment_textview_comment", "comment_textview",
                            "row_comment_textview_content", "row_comment_imageview");
                    for (View v : inner) {
                        View row = promoteToSingleCommentRow(v, activeRoot);
                        if (row != null && seen.add(row) && isCandidateRow(row)) foundRows.add(row);
                    }
                }
            }

            if (!foundRows.isEmpty()) {
                boolean dark = detectCommentDark(commentList != null ? commentList : foundRows.get(0));
                boolean ar = SafsataStyle.isArabic();
                int builtBars = 0;
                int overlayCount = 0;
                Set<View> keepRows = new HashSet<>();

                for (View row : foundRows) {
                    Content content = inspect(activity, row, layer);
                    if (content.isEmpty()) {
                        RowBar old = bars.remove(row);
                        if (old != null) old.detachFromParent();
                        continue;
                    }
                    keepRows.add(row);
                    RowBar bar = bars.get(row);
                    if (bar == null) {
                        bar = new RowBar(activity, row, layer, dark, ar);
                        bars.put(row, bar);
                    }
                    if (!content.text.equals(bar.boundText)
                            || content.images.size() != bar.boundImageCount
                            || bar.lastDark != dark
                            || bar.fromComposeRow != content.fromComposeRow) {
                        bar.bind(activity, content, dark, ar);
                    } else {
                        if (content.likeViewRef != null) bar.likeRef = content.likeViewRef;
                        if (content.composeHeartBounds != null) {
                            bar.composeHeartBounds = new Rect(content.composeHeartBounds);
                        }
                        if (content.composeHost != null) {
                            bar.composeHostRef = new WeakReference<>(content.composeHost);
                        }
                    }

                    View likeView = bar.likeRef == null ? null : bar.likeRef.get();
                    if (!isValidLikeView(activity, likeView, row, layer)) {
                        likeView = findLikeButton(activity, row, layer);
                        bar.likeRef = likeView == null ? null : new WeakReference<>(likeView);
                    }

                    if (!content.fromComposeRow && tryAttachInline(bar, likeView, row)) {
                        bar.container.setVisibility(View.VISIBLE);
                    } else {
                        attachToOverlay(bar);
                        overlayCount++;
                        positionSingleOverlayBar(bar, hasListClip());
                    }
                    builtBars++;
                }

                Iterator<Map.Entry<View, RowBar>> it = bars.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<View, RowBar> e = it.next();
                    if (!keepRows.contains(e.getKey())) {
                        e.getValue().detachFromParent();
                        it.remove();
                    }
                }

                if (builtBars > 0) {
                    clearComposeBars();
                    if (overlayCount > 0) {
                        layer.setVisibility(View.VISIBLE);
                        bringLayerToFront();
                    } else {
                        layer.setVisibility(View.GONE);
                    }
                    diagOnce("rows=" + foundRows.size() + " bars=" + builtBars + " overlay=" + overlayCount
                            + " root=" + activeRoot.getClass().getSimpleName());
                    return;
                }
                // IMPORTANT: foundRows existed (e.g. Litho/Compose wrapper children), but NONE yielded text.
                // Do NOT return early — fall through to Compose sheet scanning below!
            }

            // 2. Fallback: single-host or multi-host Jetpack Compose comment sheet.
            clearClassicBars();
            if (now - lastComposeScan < COMPOSE_SCAN_MS && !composeBars.isEmpty()) {
                layer.setVisibility(View.VISIBLE);
                return;
            }
            lastComposeScan = now;

            View searchRoot = commentList != null ? commentList
                    : (bottomSheet != null ? bottomSheet : activeRoot);
            scanComposeComments(searchRoot, hasLegacy);
            if (!composeBars.isEmpty()) {
                layer.setVisibility(View.VISIBLE);
                bringLayerToFront();
                positionOverlayBars();
            } else {
                layer.setVisibility(View.GONE);
            }
        }

        private void bringLayerToFront() {
            if (layer.getParent() == targetRoot && targetRoot.getChildCount() > 0
                    && targetRoot.getChildAt(targetRoot.getChildCount() - 1) != layer) {
                layer.bringToFront();
            }
        }

        private boolean hasOverlayBars() {
            if (!composeBars.isEmpty()) return true;
            for (RowBar b : bars.values()) {
                if (!b.isInline) return true;
            }
            return false;
        }

        private boolean hasListClip() {
            if (commentList != null && commentList.isShown() && commentList.getGlobalVisibleRect(listClip)) {
                layer.getLocationOnScreen(origin);
                listClip.offset(-origin[0], -origin[1]);
                return true;
            }
            return false;
        }

        private boolean tryAttachInline(RowBar bar, View likeView, View row) {
            InlineSlot slot = findInlineSlot(likeView, row);
            if (slot == null) return false;

            LinearLayout curParent = bar.inlineParentRef == null ? null : bar.inlineParentRef.get();
            if (bar.isInline && curParent == slot.parent && bar.container.getParent() == slot.parent) {
                return true;
            }

            bar.detachFromParent();
            bar.container.setTranslationX(0f);
            bar.container.setTranslationY(0f);

            int h = dp(activity, BTN_DP);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, h);
            lp.gravity = slot.isVerticalLikeColumn ? Gravity.TOP : Gravity.CENTER_VERTICAL;
            if (slot.isVerticalLikeColumn && slot.heartTopOffsetPx > 0) {
                lp.topMargin = slot.heartTopOffsetPx;
            }
            int sideGap = dp(activity, 3);
            lp.setMarginEnd(sideGap);
            lp.setMarginStart(sideGap);

            bar.setSide(isLikeOnRightSide(likeView, row));
            int insertIdx = Math.max(0, Math.min(slot.index, slot.parent.getChildCount()));
            try {
                slot.parent.addView(bar.container, insertIdx, lp);
                bar.inlineParentRef = new WeakReference<>(slot.parent);
                bar.isInline = true;
                bar.container.setVisibility(View.VISIBLE);
                return true;
            } catch (Throwable t) {
                Diag.note("comment.inline_err", t.toString());
                bar.inlineParentRef = null;
                bar.isInline = false;
                return false;
            }
        }

        private void attachToOverlay(RowBar bar) {
            if (!bar.isInline && bar.container.getParent() == layer) return;
            bar.detachFromParent();
            layer.addView(bar.container, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            bar.isInline = false;
        }

        private InlineSlot findInlineSlot(View likeView, View row) {
            if (likeView == null || row == null) return null;
            ViewParent p1 = likeView.getParent();
            if (!(p1 instanceof ViewGroup)) return null;
            ViewGroup g1 = (ViewGroup) p1;
            if (isUnsafeInlineParent(g1) || !isInsideRow(g1, row)) return null;

            if (g1 instanceof LinearLayout && ((LinearLayout) g1).getOrientation() == LinearLayout.HORIZONTAL) {
                int idx = g1.indexOfChild(likeView);
                if (idx >= 0) return new InlineSlot((LinearLayout) g1, idx, false, 0);
            }
            if (g1 instanceof LinearLayout && ((LinearLayout) g1).getOrientation() == LinearLayout.VERTICAL) {
                ViewParent p2 = g1.getParent();
                if (p2 instanceof LinearLayout && !isUnsafeInlineParent((ViewGroup) p2) && isInsideRow((View) p2, row)) {
                    LinearLayout rowLinear = (LinearLayout) p2;
                    if (rowLinear.getOrientation() == LinearLayout.HORIZONTAL) {
                        int colIdx = rowLinear.indexOfChild(g1);
                        if (colIdx >= 0) {
                            int topOff = Math.max(0, likeView.getTop() + (likeView.getHeight() - dp(activity, BTN_DP)) / 2);
                            return new InlineSlot(rowLinear, colIdx, true, topOff);
                        }
                    }
                }
            }
            return null;
        }

        private boolean isUnsafeInlineParent(ViewGroup g) {
            String cn = g.getClass().getName();
            return cn.contains("Litho") || cn.contains("ComponentHost") || cn.contains("Compose");
        }

        private boolean isInsideRow(View v, View row) {
            Object cur = v;
            while (cur instanceof View) {
                if (cur == row) return true;
                cur = ((View) cur).getParent();
            }
            return false;
        }

        private boolean isLikeOnRightSide(View likeView, View row) {
            likeView.getLocationOnScreen(likePos);
            row.getLocationOnScreen(rowPos);
            return (likePos[0] + likeView.getWidth() / 2f) >= (rowPos[0] + row.getWidth() / 2f);
        }

        private void scanComposeComments(View searchRoot, boolean confirmedLegacyComment) {
            List<View> hosts = new ArrayList<>();
            collectComposeHosts(searchRoot, hosts);
            if (hosts.isEmpty()) {
                clearComposeBars();
                diagOnce("compose_hosts=0 legacy=" + confirmedLegacyComment + " foundRows=" + foundRows.size());
                return;
            }
            composeSheetRoot = searchRoot;
            boolean dark = detectCommentDark(hosts.get(0));
            boolean ar = SafsataStyle.isArabic();
            Set<String> keepKeys = new HashSet<>();
            int totalHearts = 0;

            for (int hi = 0; hi < hosts.size(); hi++) {
                View host = hosts.get(hi);
                if (!host.isShown()) continue;
                List<ComposeNodes.Node> nodes = ComposeNodes.read(host);
                if (nodes.isEmpty()) continue;

                // When legacy comment IDs aren't present, confirm this sheet truly IS a comments sheet
                // before ever placing copy icons (prevents false positives on Feed/Reels/Profile/DM).
                if (!confirmedLegacyComment && !hasCommentSheetMarker(nodes)) {
                    continue;
                }

                List<ComposeNodes.Node> hearts = findComposeHearts(activity, nodes, host);
                totalHearts += hearts.size();
                for (ComposeNodes.Node heart : hearts) {
                    String rowText = extractComposeTextForHeart(activity, nodes, heart, hearts);
                    if (rowText.isEmpty()) continue;
                    String key = System.identityHashCode(host) + ":" + heart.id;
                    keepKeys.add(key);
                    ComposeBar bar = composeBars.get(key);
                    if (bar == null) {
                        bar = new ComposeBar(activity, host, heart.id, dark, ar);
                        int size = dp(activity, BTN_DP);
                        layer.addView(bar.copyBtn, new FrameLayout.LayoutParams(size, size));
                        composeBars.put(key, bar);
                    } else if (bar.lastDark != dark) {
                        bar.applyTheme(activity, dark);
                    }
                    bar.boundText = rowText;
                    bar.lastHeartBounds.set(heart.bounds);
                }
            }

            Iterator<Map.Entry<String, ComposeBar>> it = composeBars.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, ComposeBar> e = it.next();
                if (!keepKeys.contains(e.getKey())) {
                    layer.removeView(e.getValue().copyBtn);
                    it.remove();
                }
            }
            diagOnce("compose hosts=" + hosts.size() + " hearts=" + totalHearts
                    + " bars=" + composeBars.size() + " legacy=" + confirmedLegacyComment);
        }

        private void collectComposeHosts(View root, List<View> out) {
            if (root == null || root.getVisibility() != View.VISIBLE || isOverlayView(root, layer)) return;
            String idName = safeIdName(root);
            if (idName.contains("composer") || idName.contains("edittext")
                    || idName.contains("emoji_bar") || idName.contains("toolbar")) {
                return;
            }
            if (root.getClass().getName().endsWith("AndroidComposeView") && root.getWidth() >= dp(activity, 120)
                    && root.getHeight() >= dp(activity, 32)) {
                out.add(root);
                return;
            }
            if (root instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) root;
                for (int i = 0; i < g.getChildCount(); i++) {
                    collectComposeHosts(g.getChildAt(i), out);
                }
            }
        }

        private void positionOverlayBars() {
            if (!hasOverlayBars()) return;
            layer.getLocationOnScreen(origin);
            boolean hasClip = commentList != null && commentList.isShown() && commentList.getGlobalVisibleRect(listClip);
            if (hasClip) {
                listClip.offset(-origin[0], -origin[1]);
            }

            for (RowBar bar : bars.values()) {
                if (bar.isInline) continue;
                positionSingleOverlayBar(bar, hasClip);
            }

            if (!composeBars.isEmpty()) {
                int size = dp(activity, BTN_DP);
                int gap = dp(activity, 4);
                boolean hasSheetClip = composeSheetRoot != null && composeSheetRoot.isShown()
                        && composeSheetRoot.getGlobalVisibleRect(hostRect);
                if (hasSheetClip) {
                    hostRect.offset(-origin[0], -origin[1]);
                }
                for (ComposeBar bar : composeBars.values()) {
                    if (!bar.host.isAttachedToWindow() || !bar.host.isShown()) {
                        bar.copyBtn.setVisibility(View.INVISIBLE);
                        continue;
                    }
                    if (ComposeNodes.boundsOf(bar.host, bar.heartId, composeRect)) {
                        bar.lastHeartBounds.set(composeRect);
                    } else if (!bar.lastHeartBounds.isEmpty()) {
                        composeRect.set(bar.lastHeartBounds);
                        lastComposeScan = 0L;
                    } else {
                        lastComposeScan = 0L;
                        bar.copyBtn.setVisibility(View.INVISIBLE);
                        continue;
                    }
                    int lx = composeRect.left - origin[0];
                    int ly = composeRect.top - origin[1];
                    int lw = composeRect.width();
                    int lh = composeRect.height();
                    int leftBound = hasSheetClip ? hostRect.left : 0;
                    int rightBound = hasSheetClip ? hostRect.right : layer.getWidth();
                    boolean likeOnRight = (lx + lw / 2f) >= ((leftBound + rightBound) / 2f);
                    int x = likeOnRight ? (lx - gap - size) : (lx + lw + gap);
                    // When heart bounds also include the count below (e.g. ♡ + ٢٨٨), align level with the heart icon itself.
                    int y = lh > dp(activity, 42)
                            ? (ly + dp(activity, 2))
                            : (ly + (lh - size) / 2);

                    if (hasSheetClip && (y < hostRect.top - dp(activity, 2) || y + size > hostRect.bottom + dp(activity, 2))) {
                        bar.copyBtn.setVisibility(View.INVISIBLE);
                        continue;
                    }
                    bar.copyBtn.setTranslationX(x);
                    bar.copyBtn.setTranslationY(y);
                    bar.copyBtn.setVisibility(View.VISIBLE);
                }
            }
        }

        private void positionSingleOverlayBar(RowBar bar, boolean hasClip) {
            View row = bar.row;
            if (!row.isAttachedToWindow() || !row.isShown() || !row.getGlobalVisibleRect(rowVis)) {
                bar.container.setVisibility(View.INVISIBLE);
                return;
            }
            layer.getLocationOnScreen(origin);
            row.getLocationOnScreen(rowPos);
            int rx = rowPos[0] - origin[0];
            int ry = rowPos[1] - origin[1];
            int rw = row.getWidth();
            int rh = row.getHeight();
            if (rw < dp(activity, 120) || rh < dp(activity, 32)) {
                bar.container.setVisibility(View.INVISIBLE);
                return;
            }

            int h = dp(activity, BTN_DP);
            int gap = dp(activity, 4);
            if (bar.container.getMeasuredWidth() <= 0 || bar.container.isLayoutRequested()) {
                bar.container.measure(
                        View.MeasureSpec.makeMeasureSpec(Math.max(rw, dp(activity, 64)), View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            }
            int bw = bar.container.getMeasuredWidth();
            int bh = Math.max(h, bar.container.getMeasuredHeight());

            int x;
            int y;
            View likeView = bar.likeRef == null ? null : bar.likeRef.get();
            if (bar.fromComposeRow && bar.composeHeartBounds != null && !bar.composeHeartBounds.isEmpty()) {
                int lx = bar.composeHeartBounds.left - origin[0];
                int ly = bar.composeHeartBounds.top - origin[1];
                int lw = bar.composeHeartBounds.width();
                int lh = bar.composeHeartBounds.height();
                boolean likeOnRight = (lx + lw / 2f) >= (rx + rw / 2f);
                bar.setSide(likeOnRight);
                x = likeOnRight ? (lx - gap - bw) : (lx + lw + gap);
                y = lh > dp(activity, 42) ? (ly + dp(activity, 2)) : (ly + (lh - bh) / 2);
            } else if (isValidLikeView(activity, likeView, row, layer)) {
                likeView.getLocationOnScreen(likePos);
                int lx = likePos[0] - origin[0];
                int ly = likePos[1] - origin[1];
                int lw = likeView.getWidth();
                int lh = likeView.getHeight();
                boolean likeOnRight = (lx + lw / 2f) >= (rx + rw / 2f);
                bar.setSide(likeOnRight);
                x = likeOnRight ? (lx - gap - bw) : (lx + lw + gap);
                y = ly + (lh - bh) / 2;
            } else {
                likeView = findLikeButton(activity, row, layer);
                if (likeView != null) {
                    bar.likeRef = new WeakReference<>(likeView);
                    likeView.getLocationOnScreen(likePos);
                    int lx = likePos[0] - origin[0];
                    int ly = likePos[1] - origin[1];
                    int lw = likeView.getWidth();
                    int lh = likeView.getHeight();
                    boolean likeOnRight = (lx + lw / 2f) >= (rx + rw / 2f);
                    bar.setSide(likeOnRight);
                    x = likeOnRight ? (lx - gap - bw) : (lx + lw + gap);
                    y = ly + (lh - bh) / 2;
                } else {
                    boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                            || SafsataStyle.isRtl(activity);
                    bar.setSide(!rtl);
                    int heartReserve = dp(activity, 48);
                    x = rtl ? (rx + heartReserve) : (rx + rw - heartReserve - bw);
                    y = ry + Math.min(dp(activity, 20), Math.max(dp(activity, 4), (rh - bh) / 2));
                }
            }

            int minX = rx + dp(activity, 4);
            int maxX = rx + rw - bw - dp(activity, 4);
            if (maxX >= minX) {
                x = Math.max(minX, Math.min(maxX, x));
            }

            int visTop = rowVis.top - origin[1];
            int visBot = rowVis.bottom - origin[1];
            if (hasClip) {
                visTop = Math.max(visTop, listClip.top);
                visBot = Math.min(visBot, listClip.bottom);
            }
            if (y < visTop - dp(activity, 4) || y + bh > visBot + dp(activity, 4)) {
                bar.container.setVisibility(View.INVISIBLE);
                return;
            }

            bar.container.setTranslationX(x);
            bar.container.setTranslationY(y);
            bar.container.setVisibility(View.VISIBLE);
        }

        private void clearClassicBars() {
            for (RowBar b : bars.values()) b.detachFromParent();
            bars.clear();
        }

        private void clearComposeBars() {
            for (ComposeBar b : composeBars.values()) layer.removeView(b.copyBtn);
            composeBars.clear();
            composeSheetRoot = null;
        }

        private void collectLeafCommentRows(ViewGroup parent, List<View> out, Set<View> seen, int depth) {
            if (parent == null || depth > 4) return;
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == null || !child.isShown() || isOverlayView(child, layer)) continue;
                int anchors = countCommentAnchors(activity, child, layer);
                if (anchors > 1 && child instanceof ViewGroup) {
                    collectLeafCommentRows((ViewGroup) child, out, seen, depth + 1);
                } else if (isCandidateRow(child) && seen.add(child)) {
                    out.add(child);
                }
            }
        }

        private boolean detectCommentDark(View anchor) {
            if (anchor != null) {
                for (View cur = anchor; cur != null; ) {
                    Drawable bg = cur.getBackground();
                    if (bg instanceof ColorDrawable) {
                        int col = ((ColorDrawable) bg).getColor();
                        if (Color.alpha(col) >= 220) {
                            SafsataStyle.reportInstagramSurface(activity, col);
                            return SafsataStyle.isDarkColor(col);
                        }
                    }
                    Object p = cur.getParent();
                    cur = p instanceof View ? (View) p : null;
                }
            }
            return SafsataStyle.isDark(activity);
        }

        private boolean isCandidateRow(View v) {
            if (v == null || !v.isShown() || isOverlayView(v, layer)) return false;
            if (isListContainer(v)) return false;
            int h = v.getHeight();
            int w = v.getWidth();
            return w >= dp(activity, 120) && h >= dp(activity, 32) && h <= dp(activity, 760);
        }

        private View promoteToSingleCommentRow(View inner, ViewGroup root) {
            View best = inner;
            Object cur = inner.getParent();
            int depth = 0;
            while (cur instanceof View && depth < 4) {
                View v = (View) cur;
                if (isOverlayView(v, layer) || v == commentList || isListContainer(v)) break;
                if (countCommentAnchors(activity, v, layer) > 1) break;
                String name = safeIdName(v);
                if (name.contains("comment_row") || name.contains("row_comment_container")) return v;
                if (v.getWidth() >= root.getWidth() * 0.72f && v.getHeight() <= dp(activity, 420)) {
                    best = v;
                }
                cur = v.getParent();
                depth++;
            }
            return best;
        }

        private View findFirstShown(View root, String... names) {
            for (String n : names) {
                int id = MenuExtras.id(activity, n);
                if (id == 0) continue;
                View v = root.findViewById(id);
                if (v != null && v.isShown() && !isOverlayView(v, layer)) return v;
            }
            return null;
        }

        private void collectShown(View root, List<View> out, String... names) {
            if (root == null || root.getVisibility() != View.VISIBLE || isOverlayView(root, layer)) return;
            int vid = root.getId();
            if (vid != View.NO_ID && vid > 0) {
                for (String n : names) {
                    int id = MenuExtras.id(activity, n);
                    if (id != 0 && vid == id && root.isShown()) {
                        out.add(root);
                        break;
                    }
                }
            }
            if (root instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) root;
                for (int i = 0; i < g.getChildCount(); i++) {
                    collectShown(g.getChildAt(i), out, names);
                }
            }
        }

        private void diagOnce(String msg) {
            if (!msg.equals(lastDiag)) {
                lastDiag = msg;
                Diag.note("comment.scan", msg);
            }
        }
    }

    /** Counts distinct comment body/row anchors beneath {@code v} (stops early at 2). */
    private static int countCommentAnchors(Activity a, View v, ViewGroup layer) {
        int[] count = {0};
        countAnchorsWalk(a, v, layer, count);
        return count[0];
    }

    private static void countAnchorsWalk(Activity a, View v, ViewGroup layer, int[] count) {
        if (v == null || v.getVisibility() != View.VISIBLE || isOverlayView(v, layer) || count[0] >= 2) return;
        String id = safeIdName(v);
        if (id.equals("row_comment_textview_comment") || id.equals("comment_textview")
                || id.equals("row_comment_textview_content") || id.equals("comment_body")
                || id.equals("comment_row_view_container")) {
            count[0]++;
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount() && count[0] < 2; i++) {
                countAnchorsWalk(a, g.getChildAt(i), layer, count);
            }
        }
    }

    private static boolean isOverlayView(View v, ViewGroup layer) {
        if (v == null || v == layer) return true;
        Object tag = v.getTag();
        return TAG_LAYER.equals(tag) || TAG_CHIP.equals(tag);
    }

    private static boolean isListContainer(View v) {
        if (v == null) return false;
        if (v instanceof AbsListView || v instanceof ScrollView) return true;
        String cn = v.getClass().getName();
        return cn.contains("RecyclerView") || cn.contains("ListView") || cn.contains("ViewPager");
    }

    private static boolean isSafsataUiLabel(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.isEmpty() || UI_LABEL_PAT.matcher(t).matches();
    }

    /** Locates the Like (heart) button inside a single comment/reply row. */
    private static View findLikeButton(Activity a, View row, ViewGroup layer) {
        if (row == null || isOverlayView(row, layer)) return null;
        for (String name : COMMENT_LIKE_IDS) {
            int id = MenuExtras.id(a, name);
            if (id == 0) continue;
            View v = row.findViewById(id);
            if (isValidLikeView(a, v, row, layer)) return v;
        }
        return searchLikeButton(a, row, row, layer);
    }

    private static View searchLikeButton(Activity a, View rootRow, View v, ViewGroup layer) {
        if (v == null || v.getVisibility() != View.VISIBLE || isOverlayView(v, layer)) return null;
        if (v != rootRow && isListContainer(v)) return null;
        if (v != rootRow && safeIdName(v).equals("comment_row_view_container")) return null;

        if (v != rootRow && isValidLikeView(a, v, rootRow, layer)) {
            String id = safeIdName(v);
            boolean idHit = (id.contains("like") || id.contains("heart"))
                    && !id.contains("count") && !id.contains("num") && !id.contains("text")
                    && !id.contains("label") && !id.contains("summary") && !id.contains("caption")
                    && !id.contains("badge") && !id.contains("bar");
            if (idHit) return v;

            CharSequence cd = v.getContentDescription();
            if (cd != null && (v instanceof ImageView || v.isClickable())) {
                String desc = cd.toString().trim();
                if (!desc.isEmpty() && LIKE_DESC_PAT.matcher(desc).matches() && !PURE_COUNT_PAT.matcher(desc).matches()) {
                    return v;
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = searchLikeButton(a, rootRow, g.getChildAt(i), layer);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isValidLikeView(Activity a, View v, View row, ViewGroup layer) {
        if (v == null || row == null || !v.isAttachedToWindow() || !v.isShown() || isOverlayView(v, layer)) {
            return false;
        }
        int maxPx = dp(a, 60);
        int w = v.getWidth();
        int h = v.getHeight();
        if (w <= 0 || h <= 0 || w > maxPx || h > maxPx) return false;
        Object cur = v;
        while (cur instanceof View) {
            if (cur == row) return true;
            cur = ((View) cur).getParent();
        }
        return false;
    }

    /** Extracts exact comment text, images, and heart anchor (supports Classic, Litho, and per-row Compose). */
    private static Content inspect(Activity a, View row, ViewGroup layer) {
        String text = extractCommentText(a, row, layer);
        List<ImageView> images = extractCommentImages(a, row, layer);
        if (!text.isEmpty() || !images.isEmpty()) {
            View likeView = findLikeButton(a, row, layer);
            return new Content(text, images, likeView, false, null, null);
        }

        // Instagram 459 per-row AndroidComposeView fallback inside a RecyclerView row!
        View host = ComposeNodes.host(row);
        if (host != null && host.isShown()) {
            List<ComposeNodes.Node> nodes = ComposeNodes.read(host);
            String cText = extractComposeTextInSingleRow(a, nodes);
            if (!cText.isEmpty()) {
                List<ComposeNodes.Node> hearts = findComposeHearts(a, nodes, host);
                Rect hb = hearts.isEmpty() ? null : new Rect(hearts.get(0).bounds);
                return new Content(cText, images, null, true, host, hb);
            }
        }
        return new Content("", images, null, false, null, null);
    }

    private static String extractCommentText(Activity a, View row, ViewGroup layer) {
        if (row == null || isOverlayView(row, layer)) return "";

        for (String name : COMMENT_BODY_IDS) {
            int id = MenuExtras.id(a, name);
            if (id == 0) continue;
            View v = row.findViewById(id);
            if (v != null && v.isShown() && !isOverlayView(v, layer)) {
                String t = cleanCommentText(readDirectText(v));
                if (!t.isEmpty()) return t;
            }
        }

        if (row instanceof TextView) {
            return cleanCommentText(readDirectText(row));
        }

        List<TextCandidate> candidates = new ArrayList<>();
        collectTextCandidates(row, row, layer, candidates);
        if (candidates.isEmpty()) return "";
        if (candidates.size() == 1) return candidates.get(0).text;

        int[] loc = new int[2];
        int minTop = Integer.MAX_VALUE;
        for (TextCandidate c : candidates) {
            c.view.getLocationOnScreen(loc);
            c.top = loc[1];
            if (c.top < minTop) minTop = c.top;
        }
        return pickBodyCandidate(a, candidates, minTop);
    }

    private static String pickBodyCandidate(Activity a, List<TextCandidate> candidates, int minTop) {
        int lineGap = dp(a, 6);
        TextCandidate best = null;
        for (TextCandidate c : candidates) {
            boolean looksLikeTopUsername = (c.top <= minTop + lineGap)
                    && HANDLE_PAT.matcher(c.text).matches()
                    && hasBodyBelow(candidates, c.top + lineGap);
            if (looksLikeTopUsername) continue;
            if (best == null || c.text.length() > best.text.length()) {
                best = c;
            }
        }
        return best != null ? best.text : candidates.get(0).text;
    }

    private static boolean hasBodyBelow(List<TextCandidate> candidates, int afterY) {
        for (TextCandidate c : candidates) {
            if (c.top > afterY && !c.text.isEmpty()) return true;
        }
        return false;
    }

    private static final class TextCandidate {
        final String text;
        final View view;
        int top;
        TextCandidate(String text, View view) {
            this.text = text;
            this.view = view;
        }
    }

    /** Reads exact text drawn by a classic TextView, custom Layout view, or Litho TextDrawable. */
    private static String readDirectText(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return "";
        if (v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            return cs == null ? "" : cs.toString();
        }
        // Inspect direct Layout fields on the view.
        String layoutStr = readLayoutField(v, 0);
        if (!layoutStr.isEmpty()) return layoutStr;
        // Litho ComponentHost often stores Layout inside its Drawable(s).
        if (v.getClass().getName().contains("ComponentHost") || v.getClass().getName().contains("Litho")) {
            Drawable bg = v.getBackground();
            if (bg != null) {
                String dStr = readLayoutField(bg, 0);
                if (!dStr.isEmpty()) return dStr;
            }
        }
        return "";
    }

    private static String readLayoutField(Object obj, int depth) {
        if (obj == null || depth > 1) return "";
        for (Class<?> c = obj.getClass(); c != null && c != Object.class && c != View.class && c != ViewGroup.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                Class<?> ft = f.getType();
                if (Layout.class.isAssignableFrom(ft)) {
                    try {
                        f.setAccessible(true);
                        Layout layout = (Layout) f.get(obj);
                        if (layout != null && layout.getText() != null) {
                            String s = layout.getText().toString();
                            if (!s.trim().isEmpty()) return s;
                        }
                    } catch (Throwable ignored) { }
                } else if (depth == 0 && Drawable.class.isAssignableFrom(ft)) {
                    try {
                        f.setAccessible(true);
                        Object d = f.get(obj);
                        String s = readLayoutField(d, depth + 1);
                        if (!s.isEmpty()) return s;
                    } catch (Throwable ignored) { }
                }
            }
        }
        return "";
    }

    private static void collectTextCandidates(View rootRow, View v, ViewGroup layer, List<TextCandidate> out) {
        if (v == null || v.getVisibility() != View.VISIBLE || isOverlayView(v, layer)) return;
        if (v != rootRow && isListContainer(v)) return;
        if (v instanceof Button || v instanceof CompoundButton || v instanceof EditText) return;

        String id = safeIdName(v);
        if (v != rootRow && id.equals("comment_row_view_container")) return;
        if (id.contains("username") || id.contains("author") || id.contains("time")
                || id.contains("like") || id.contains("reply") || id.contains("count")
                || id.contains("translation") || id.contains("badge") || id.contains("action")
                || id.contains("button") || id.contains("chip") || id.contains("composer")
                || id.contains("header") || id.contains("footer")) {
            return;
        }
        if (v instanceof TextView) {
            String cleaned = cleanCommentText(readDirectText(v));
            if (!cleaned.isEmpty()) out.add(new TextCandidate(cleaned, v));
            return;
        }
        String drawn = cleanCommentText(readDirectText(v));
        if (!drawn.isEmpty()) {
            out.add(new TextCandidate(drawn, v));
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectTextCandidates(rootRow, g.getChildAt(i), layer, out);
            }
        }
    }

    // ---- Jetpack Compose comment-row helpers ----

    private static boolean hasCommentSheetMarker(List<ComposeNodes.Node> nodes) {
        for (ComposeNodes.Node n : nodes) {
            String t = n.text == null ? "" : n.text.trim();
            String d = n.desc == null ? "" : n.desc.trim();
            if (!t.isEmpty() && COMMENT_SHEET_MARKER_PAT.matcher(t).matches()) return true;
            if (!d.isEmpty() && COMMENT_SHEET_MARKER_PAT.matcher(d).matches()) return true;
        }
        return false;
    }

    private static List<ComposeNodes.Node> findComposeHearts(Activity a, List<ComposeNodes.Node> nodes, View host) {
        List<ComposeNodes.Node> hearts = new ArrayList<>();
        Rect hostBounds = new Rect();
        host.getGlobalVisibleRect(hostBounds);
        int maxW = dp(a, 64);
        int maxH = dp(a, 72);
        int edgeZone = dp(a, 82);
        Set<String> seenPos = new HashSet<>();

        // Pass 1: Explicit Like/Heart semantic description (does NOT require clickable==true on the desc node itself!).
        for (ComposeNodes.Node n : nodes) {
            int w = n.bounds.width();
            int h = n.bounds.height();
            if (w <= 0 || h <= 0 || w > maxW || h > maxH) continue;
            String label = !n.desc.isEmpty() ? n.desc : n.text;
            if (label == null || label.trim().isEmpty()) continue;
            String t = label.trim();
            if (PURE_COUNT_PAT.matcher(t).matches() || PROFILE_DESC_PAT.matcher(t).matches()) continue;
            if (!LIKE_DESC_PAT.matcher(t).matches()) continue;
            boolean nearRight = hostBounds.right - n.bounds.right <= edgeZone;
            boolean nearLeft = n.bounds.left - hostBounds.left <= edgeZone;
            if (nearRight || nearLeft) {
                String bucket = (n.bounds.centerY() / Math.max(1, dp(a, 18))) + ":" + (nearLeft ? "L" : "R");
                if (seenPos.add(bucket)) {
                    hearts.add(n);
                }
            }
        }
        if (!hearts.isEmpty()) return hearts;

        // Pass 2: Small textless clickable icon on the far outer edge OPPOSITE to the avatar/text side.
        // Handles Arabic builds where heart semantics have obfuscated/empty descriptions.
        int minIcon = dp(a, 14);
        int maxIcon = dp(a, 52);
        boolean rtlHost = host.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL || SafsataStyle.isRtl(a);
        for (ComposeNodes.Node n : nodes) {
            if (!n.clickable) continue;
            if (!n.text.trim().isEmpty()) continue;
            if (PROFILE_DESC_PAT.matcher(n.desc).matches()) continue;
            int w = n.bounds.width();
            int h = n.bounds.height();
            if (w < minIcon || h < minIcon || w > maxIcon || h > maxIcon) continue;
            boolean nearLeft = n.bounds.left - hostBounds.left <= dp(a, 54);
            boolean nearRight = hostBounds.right - n.bounds.right <= dp(a, 54);
            // In RTL comments (Arabic), heart is on the far LEFT; in LTR, heart is on the far RIGHT.
            if (rtlHost ? !nearLeft : !nearRight) continue;
            String bucket = (n.bounds.centerY() / Math.max(1, dp(a, 24))) + ":" + (rtlHost ? "L" : "R");
            if (seenPos.add(bucket)) {
                hearts.add(n);
            }
        }
        return hearts;
    }

    private static String extractComposeTextInSingleRow(Activity a, List<ComposeNodes.Node> nodes) {
        List<ComposeNodes.Node> cands = new ArrayList<>();
        int minTop = Integer.MAX_VALUE;
        for (ComposeNodes.Node n : nodes) {
            if (n.text == null || n.text.trim().isEmpty()) continue;
            String cleaned = cleanCommentText(n.text);
            if (cleaned.isEmpty() || LIKE_DESC_PAT.matcher(cleaned).matches()) continue;
            cands.add(n);
            if (n.bounds.top < minTop) minTop = n.bounds.top;
        }
        return pickComposeBody(a, cands, minTop);
    }

    private static String extractComposeTextForHeart(Activity a, List<ComposeNodes.Node> nodes,
                                                     ComposeNodes.Node heart, List<ComposeNodes.Node> allHearts) {
        int bandTop = heart.bounds.top - dp(a, 24);
        int bandBot = heart.bounds.bottom + dp(a, 54);
        for (ComposeNodes.Node other : allHearts) {
            if (other.id == heart.id) continue;
            if (other.bounds.centerY() < heart.bounds.centerY()) {
                bandTop = Math.max(bandTop, (other.bounds.bottom + heart.bounds.top) / 2);
            } else if (other.bounds.centerY() > heart.bounds.centerY()) {
                bandBot = Math.min(bandBot, (heart.bounds.bottom + other.bounds.top) / 2);
            }
        }

        List<ComposeNodes.Node> bodyCandidates = new ArrayList<>();
        int minTop = Integer.MAX_VALUE;
        for (ComposeNodes.Node n : nodes) {
            if (n.id == heart.id) continue;
            if (n.bounds.centerY() < bandTop || n.bounds.centerY() > bandBot) continue;
            if (n.text == null || n.text.trim().isEmpty()) continue;
            String cleaned = cleanCommentText(n.text);
            if (cleaned.isEmpty() || LIKE_DESC_PAT.matcher(cleaned).matches()) continue;
            bodyCandidates.add(n);
            if (n.bounds.top < minTop) minTop = n.bounds.top;
        }
        return pickComposeBody(a, bodyCandidates, minTop);
    }

    private static String pickComposeBody(Activity a, List<ComposeNodes.Node> bodyCandidates, int minTop) {
        if (bodyCandidates.isEmpty()) return "";
        if (bodyCandidates.size() == 1) return cleanCommentText(bodyCandidates.get(0).text);

        int lineGap = dp(a, 6);
        String bestText = "";
        for (ComposeNodes.Node n : bodyCandidates) {
            String t = cleanCommentText(n.text);
            boolean hasLower = false;
            for (ComposeNodes.Node m : bodyCandidates) {
                if (m.bounds.top > n.bounds.top + lineGap) {
                    hasLower = true;
                    break;
                }
            }
            if (n.bounds.top <= minTop + lineGap && HANDLE_PAT.matcher(t).matches() && hasLower) {
                continue;
            }
            if (t.length() > bestText.length()) {
                bestText = t;
            }
        }
        return bestText;
    }

    private static void copyLiveFromComposeRow(Activity a, View rowOrHost, boolean ar) {
        View host = ComposeNodes.host(rowOrHost);
        if (host == null || !host.isAttachedToWindow() || !host.isShown()) {
            toast(a, ar ? "تعذر تحديد التعليق، أعد المحاولة" : "Could not locate comment");
            return;
        }
        String liveText = extractComposeTextInSingleRow(a, ComposeNodes.read(host));
        copyText(a, liveText, ar);
    }

    private static void copyLiveFromSharedCompose(Activity a, View host, int heartId, Rect lastBounds, boolean ar) {
        if (host == null || !host.isAttachedToWindow() || !host.isShown()) {
            toast(a, ar ? "تعذر تحديد التعليق، أعد المحاولة" : "Could not locate comment");
            return;
        }
        List<ComposeNodes.Node> nodes = ComposeNodes.read(host);
        List<ComposeNodes.Node> hearts = findComposeHearts(a, nodes, host);
        ComposeNodes.Node target = null;
        for (ComposeNodes.Node h : hearts) {
            if (h.id == heartId) {
                target = h;
                break;
            }
        }
        if (target == null && lastBounds != null && !lastBounds.isEmpty()) {
            int bestDist = dp(a, 24);
            for (ComposeNodes.Node h : hearts) {
                int dist = Math.abs(h.bounds.centerY() - lastBounds.centerY());
                if (dist < bestDist) {
                    bestDist = dist;
                    target = h;
                }
            }
        }
        if (target == null) {
            toast(a, ar ? "تعذر استخراج نص التعليق" : "Could not extract comment text");
            return;
        }
        copyText(a, extractComposeTextForHeart(a, nodes, target, hearts), ar);
    }

    // ---- Shared text/image helpers ----

    private static String cleanCommentText(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        if (isSafsataUiLabel(t)) return "";
        if (TIMESTAMP_PAT.matcher(t).matches()) return "";
        if (COUNT_ACTION_PAT.matcher(t).matches()) return "";
        if (PURE_COUNT_PAT.matcher(t).matches()) return "";
        return t;
    }

    private static List<ImageView> extractCommentImages(Activity a, View row, ViewGroup layer) {
        List<ImageView> out = new ArrayList<>();
        Set<Object> seenDrawables = new HashSet<>();
        int minPx = dp(a, MIN_IMAGE_DP);
        collectImages(row, row, layer, minPx, out, seenDrawables);
        return out;
    }

    private static void collectImages(View rootRow, View v, ViewGroup layer, int minPx,
                                      List<ImageView> out, Set<Object> seen) {
        if (v == null || v.getVisibility() != View.VISIBLE || isOverlayView(v, layer)) return;
        if (v != rootRow && isListContainer(v)) return;
        if (v != rootRow && safeIdName(v).equals("comment_row_view_container")) return;
        if (v instanceof ImageView) {
            ImageView iv = (ImageView) v;
            if (isCommentContentImage(iv, minPx)) {
                Drawable d = iv.getDrawable();
                if (d != null && seen.add(d)) {
                    out.add(iv);
                }
            }
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectImages(rootRow, g.getChildAt(i), layer, minPx, out, seen);
            }
        }
    }

    private static boolean isCommentContentImage(ImageView iv, int minPx) {
        if (iv.getDrawable() == null) return false;
        int w = iv.getWidth();
        int h = iv.getHeight();
        if (w < minPx || h < minPx) return false;
        String id = safeIdName(iv);
        if (id.contains("avatar") || id.contains("profile") || id.contains("like")
                || id.contains("heart") || id.contains("icon") || id.contains("badge")
                || id.contains("verified") || id.contains("chevron") || id.contains("menu")
                || id.contains("overflow") || id.contains("reply") || id.contains("button")) {
            return false;
        }
        CharSequence cd = iv.getContentDescription();
        if (cd != null) {
            String desc = cd.toString().toLowerCase(Locale.ROOT);
            if (desc.contains("profile picture") || desc.contains("صورة الملف")
                    || desc.contains("avatar") || desc.contains("like") || desc.contains("إعجاب")) {
                return false;
            }
        }
        return true;
    }

    private static void copyLiveFromRow(Activity a, View row, ViewGroup layer, boolean ar) {
        if (row == null || !row.isAttachedToWindow() || !row.isShown()) {
            toast(a, ar ? "تعذر تحديد التعليق، أعد المحاولة" : "Could not locate comment");
            return;
        }
        String text = extractCommentText(a, row, layer);
        if ((text == null || text.trim().isEmpty())
                && venista.app.features.Features.get(a, venista.app.features.Features.COMMENT_GIF_INFO)) {
            text = extractGifInfo(row);
        }
        copyText(a, text, ar);
    }

    /** Extracts a real GIF label or Giphy ID when present on the comment view or recent catalog; never invents names. */
    private static String extractGifInfo(View row) {
        if (row == null) return "";
        try {
            String desc = findGifDescription(row, 0);
            if (!desc.isEmpty()) return desc;
            java.util.List<UrlCatalog.Entry> recent = UrlCatalog.commentMedia(System.currentTimeMillis() - 120_000L);
            for (UrlCatalog.Entry e : recent) {
                if (e != null && e.url != null && e.url.contains("giphy.com")) {
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("giphy\\.com/media/(?:v\\d+\\.[^/]+/)?([A-Za-z0-9]+)/").matcher(e.url);
                    if (m.find()) return "GIF ID: " + m.group(1);
                }
            }
        } catch (Throwable ignored) { }
        return "";
    }

    private static String findGifDescription(View v, int depth) {
        if (v == null || depth > 12 || v.getVisibility() != View.VISIBLE) return "";
        CharSequence cd = v.getContentDescription();
        if (cd != null) {
            String s = cd.toString().trim();
            String low = s.toLowerCase(Locale.ROOT);
            if ((low.contains("gif") || low.contains("giphy") || low.contains("sticker") || low.contains("ملصق"))
                    && !s.isEmpty()) {
                return s;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String found = findGifDescription(g.getChildAt(i), depth + 1);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static void copyText(Activity a, String text, boolean ar) {
        String clean = text == null ? "" : text.trim();
        if (clean.isEmpty() || isSafsataUiLabel(clean)) {
            toast(a, ar ? "تعذر استخراج نص التعليق" : "Could not extract comment text");
            return;
        }
        try {
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("comment", clean));
                toast(a, ar ? "تم النسخ" : "Copied");
            } else {
                toast(a, ar ? "تعذر نسخ التعليق" : "Failed to copy comment");
            }
        } catch (Throwable t) {
            Diag.note("comment.copy_err", t.toString());
            toast(a, ar ? "تعذر نسخ التعليق" : "Failed to copy comment");
        }
    }

    private static void saveLiveFromRow(Activity a, View row, ViewGroup layer, boolean ar) {
        if (row == null || !row.isAttachedToWindow() || !row.isShown()) {
            toast(a, ar ? "تعذر تحديد الصورة" : "Could not locate image");
            return;
        }
        saveImages(a, extractCommentImages(a, row, layer), ar);
    }

    private static void saveImages(Activity a, List<ImageView> views, boolean ar) {
        if (views == null || views.isEmpty()) {
            toast(a, ar ? "لا توجد صورة قابلة للحفظ" : "No image available to save");
            return;
        }
        final List<SavedTarget> targets = new ArrayList<>();
        for (ImageView iv : views) {
            if (iv == null || iv.getDrawable() == null) continue;
            String url = MediaGrab.addressOf(iv);
            Bitmap bmp = renderDrawable(iv);
            if (url != null || bmp != null) {
                targets.add(new SavedTarget(url, bmp));
            }
        }
        if (targets.isEmpty()) {
            toast(a, ar ? "تعذر قراءة الصورة" : "Could not read image");
            return;
        }

        final Context app = a.getApplicationContext();
        new Thread(() -> {
            int saved = 0;
            for (SavedTarget t : targets) {
                try {
                    if (t.url != null && t.url.startsWith("http")) {
                        String ext = guessImageExt(t.url);
                        UrlDownloader.save(app, new UrlCatalog.Entry(
                                UrlCatalog.Kind.IMAGE, t.url, System.currentTimeMillis(), false, ext));
                        saved++;
                        continue;
                    }
                } catch (Throwable ignored) { }
                try {
                    if (t.bitmap != null) {
                        UrlDownloader.saveBitmap(app, t.bitmap);
                        saved++;
                    }
                } catch (Throwable e) {
                    Diag.note("comment.save_img_err", e.toString());
                }
            }
            final int okCount = saved;
            MAIN.post(() -> {
                if (okCount <= 0) {
                    toast(app, ar ? "تعذر حفظ الصورة" : "Failed to save image");
                } else if (okCount == 1) {
                    toast(app, ar ? "تم حفظ الصورة" : "Image saved");
                } else {
                    toast(app, ar ? "تم حفظ " + okCount + " صور" : "Saved " + okCount + " images");
                }
            });
        }, "IflCommentImgSave").start();
    }

    private static final class SavedTarget {
        final String url;
        final Bitmap bitmap;
        SavedTarget(String url, Bitmap bitmap) {
            this.url = url;
            this.bitmap = bitmap;
        }
    }

    private static Bitmap renderDrawable(ImageView iv) {
        try {
            Drawable d = iv.getDrawable();
            if (d == null) return null;
            int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : iv.getWidth();
            int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : iv.getHeight();
            if (w <= 0 || h <= 0) return null;
            Rect old = d.copyBounds();
            Bitmap out;
            if (Build.VERSION.SDK_INT >= 28) {
                Picture pic = new Picture();
                Canvas c = pic.beginRecording(w, h);
                d.setBounds(0, 0, w, h);
                d.draw(c);
                pic.endRecording();
                d.setBounds(old);
                out = Bitmap.createBitmap(pic, w, h, Bitmap.Config.ARGB_8888);
            } else {
                out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(out);
                d.setBounds(0, 0, w, h);
                d.draw(c);
                d.setBounds(old);
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String guessImageExt(String url) {
        int q = url.indexOf('?');
        String path = q < 0 ? url : url.substring(0, q);
        int dot = path.lastIndexOf('.');
        if (dot < 0) return "jpg";
        String ext = path.substring(dot + 1).toLowerCase(Locale.US);
        if ("jpeg".equals(ext) || "jpg".equals(ext) || "png".equals(ext) || "webp".equals(ext) || "gif".equals(ext)) {
            return ext;
        }
        return "jpg";
    }

    private static String safeIdName(View v) {
        if (v == null) return "";
        int id = v.getId();
        if (id == View.NO_ID || id <= 0) return "";
        try {
            Resources r = v.getResources();
            if (r == null) return "";
            String n = r.getResourceEntryName(id);
            return n == null ? "" : n.toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
