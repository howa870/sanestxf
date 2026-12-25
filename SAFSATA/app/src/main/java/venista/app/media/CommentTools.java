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
import android.view.ViewTreeObserver;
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
 * Visible inline copy icon button placed directly beside each comment's Like (heart) button.
 *
 * <ul>
 *   <li>Single tap only — NO long-press, NO popup menu, NO tap-to-reveal.</li>
 *   <li>Icon-only compact button (26dp target, 14.5dp crisp SVG) matching Light/Dark & RTL/LTR.</li>
 *   <li>Hidden automatically when a comment has no copyable text.</li>
 *   <li>Image/sticker comments also get a matching tiny save icon button adjacent to copy.</li>
 *   <li>Re-extracts live text strictly from the bound comment row (or live Compose row band) at
 *       tap time so RecyclerView/Compose recycling can never copy another comment or UI label.</li>
 * </ul>
 */
public final class CommentTools {
    private static final String TAG_LAYER = "ifl_comment_tools_layer";
    private static final String TAG_CHIP = "ifl_comment_chip";
    private static final long SCAN_MS = 120L;
    private static final long COMPOSE_SCAN_MS = 260L;
    private static final int MIN_IMAGE_DP = 48;
    private static final int BTN_DP = 26;
    private static final int ICON_DP = 14;

    private static final String COPY_SVG =
            "M9 9H19A2 2 0 0 1 21 11V19A2 2 0 0 1 19 21H11A2 2 0 0 1 9 19V11A2 2 0 0 1 11 9Z "
                    + "M5 15H4A2 2 0 0 1 2 13V4A2 2 0 0 1 4 2H13A2 2 0 0 1 15 4V5";
    private static final String SAVE_SVG =
            "M12 4V14.5 M7.8 10.7L12 15L16.2 10.7 M5 19H19";

    private static final Pattern TIMESTAMP_PAT = Pattern.compile(
            "^\\d+\\s*(s|m|h|d|w|y|mo|min|hr|ث|د|س|ي|أ|ش|ثا|دق)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNT_ACTION_PAT = Pattern.compile(
            "^(\\d[\\d.,kKmM\\s]*(likes?|replies?|إعجاب|إعجابات|رد|ردود)?|view\\s+\\d.*|view\\s+all\\s+\\d.*|view\\s+replies|عرض\\s+\\d.*|عرض\\s+الردود|see\\s+translation|عرض\\s+الترجمة|see\\s+more|عرض\\s+المزيد|hide\\s+replies|إخفاء\\s+الردود|reply|رد|like|unlike|إعجاب|أعجبني|إلغاء\\s+الإعجاب|pinned|مثبّت|مثبت|edited|معدّل|معدل|author|المؤلف|creator|المنشئ|send|إرسال)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UI_LABEL_PAT = Pattern.compile(
            "^(نسخ التعليق|نسخ|تم النسخ|تم نسخ التعليق|حفظ الصورة|حفظ الصور(\\s*\\(\\d+\\))?|حفظ|copy|copied|comment copied|save(\\s*\\(\\d+\\))?|safsata)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LIKE_DESC_PAT = Pattern.compile(
            ".*(like\\s+comment|unlike\\s+comment|^like$|^unlike$|إعجاب\\s+بالتعليق|إلغاء\\s+الإعجاب|أعجبني\\s+التعليق|^إعجاب$|^أعجبني$).*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HANDLE_PAT = Pattern.compile("^@?[A-Za-z0-9._]{2,32}$");
    private static final Pattern PURE_COUNT_PAT = Pattern.compile("^\\d[\\d.,kKmM]*$");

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

    /** Extracted content descriptor for a single classic View comment or reply row. */
    private static final class Content {
        final String text;
        final List<ImageView> images;
        final WeakReference<View> likeViewRef;

        Content(String text, List<ImageView> images, View likeView) {
            this.text = text == null ? "" : text.trim();
            this.images = images;
            this.likeViewRef = likeView == null ? null : new WeakReference<>(likeView);
        }

        boolean hasText() { return !text.isEmpty(); }
        boolean hasImage() { return !images.isEmpty(); }
        boolean isEmpty() { return !hasText() && !hasImage(); }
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
        String boundText = "";
        int boundImageCount = -1;
        boolean lastDark;
        boolean lastLikeOnRight = true;

        RowBar(Activity a, View row, ViewGroup layer, boolean dark, boolean ar) {
            this.row = row;
            this.layer = layer;
            this.lastDark = dark;

            container = new LinearLayout(a);
            container.setTag(TAG_CHIP);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

            copyIcon = makeIconView(a);
            copyBtn = makeIconButton(a, copyIcon, ar ? "نسخ" : "Copy");

            saveIcon = makeIconView(a);
            saveBtn = makeIconButton(a, saveIcon, ar ? "حفظ" : "Save");

            int size = dp(a, BTN_DP);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(size, size);
            clp.setMarginEnd(dp(a, 2));
            container.addView(copyBtn, clp);

            container.addView(saveBtn, new LinearLayout.LayoutParams(size, size));

            // Always pull live content strictly from THIS row at tap time.
            copyBtn.setOnClickListener(v -> copyLiveFromRow(a, this.row, this.layer, SafsataStyle.isArabic()));
            saveBtn.setOnClickListener(v -> saveLiveFromRow(a, this.row, this.layer, SafsataStyle.isArabic()));

            applyTheme(a, dark);
        }

        void applyTheme(Activity a, boolean dark) {
            this.lastDark = dark;
            int iconColor = dark ? 0xD8F4F4F6 : 0xB8222228;
            copyBtn.setBackground(SafsataStyle.ripple(a, new ColorDrawable(Color.TRANSPARENT), BTN_DP / 2, dark));
            saveBtn.setBackground(SafsataStyle.ripple(a, new ColorDrawable(Color.TRANSPARENT), BTN_DP / 2, dark));
            copyIcon.setImageDrawable(new TinySvgDrawable(COPY_SVG, iconColor));
            saveIcon.setImageDrawable(new TinySvgDrawable(SAVE_SVG, iconColor));
        }

        void setSide(boolean likeOnRight) {
            if (lastLikeOnRight != likeOnRight) {
                lastLikeOnRight = likeOnRight;
                // Keep copyBtn closest to the heart icon in both LTR and RTL.
                container.setLayoutDirection(likeOnRight ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            }
        }

        void bind(Activity a, Content content, boolean dark, boolean ar) {
            this.boundText = content.text;
            this.boundImageCount = content.images.size();
            this.likeRef = content.likeViewRef;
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
    }

    /** Icon-only copy button bound to one live Jetpack Compose comment heart node. */
    private static final class ComposeBar {
        final View host;
        final int heartId;
        final FrameLayout copyBtn;
        final ImageView copyIcon;
        final Rect lastHeartBounds = new Rect();
        boolean lastDark;

        ComposeBar(Activity a, View host, int heartId, boolean dark, boolean ar) {
            this.host = host;
            this.heartId = heartId;
            this.lastDark = dark;

            copyIcon = makeIconView(a);
            copyBtn = makeIconButton(a, copyIcon, ar ? "نسخ" : "Copy");
            copyBtn.setOnClickListener(v -> copyLiveFromCompose(a, this.host, this.heartId, SafsataStyle.isArabic()));
            applyTheme(a, dark);
        }

        void applyTheme(Activity a, boolean dark) {
            this.lastDark = dark;
            int iconColor = dark ? 0xD8F4F4F6 : 0xB8222228;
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
        btn.setContentDescription(contentDesc);
        int ic = dp(a, ICON_DP);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(ic, ic, Gravity.CENTER);
        btn.addView(icon, ilp);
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
        private final Map<View, RowBar> bars = new HashMap<>();
        private final Map<Integer, ComposeBar> composeBars = new HashMap<>();
        private final int[] origin = new int[2];
        private final int[] rowPos = new int[2];
        private final int[] likePos = new int[2];
        private final Rect listClip = new Rect();
        private final Rect rowVis = new Rect();
        private final Rect composeRect = new Rect();
        private final Rect hostRect = new Rect();
        private final List<View> foundRows = new ArrayList<>();
        private View commentList;
        private View composeHost;
        private long lastScan;
        private long lastComposeScan;

        Screen(Activity a) {
            activity = a;
            decor = (ViewGroup) a.getWindow().getDecorView();
            layer = new FrameLayout(a);
            layer.setTag(TAG_LAYER);
            layer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            layer.setClipChildren(true);
            layer.setClickable(false);
        }

        void begin() {
            decor.addView(layer, new FrameLayout.LayoutParams(-1, -1));
            decor.getViewTreeObserver().addOnPreDrawListener(this);
        }

        void end() {
            ViewTreeObserver vto = decor.getViewTreeObserver();
            if (vto != null && vto.isAlive()) vto.removeOnPreDrawListener(this);
            decor.removeView(layer);
            bars.clear();
            composeBars.clear();
        }

        @Override public boolean onPreDraw() {
            try {
                long now = SystemClock.uptimeMillis();
                if (now - lastScan >= SCAN_MS) {
                    lastScan = now;
                    scan(now);
                }
                position();
            } catch (Throwable t) {
                layer.setVisibility(View.GONE);
                Diag.note("comment.frame", t.toString());
            }
            return true;
        }

        private void scan(long now) {
            foundRows.clear();
            commentList = findFirstShown(decor, "comment_list_view", "comments_recycler_view");
            if (commentList instanceof ViewGroup) {
                collectLeafCommentRows((ViewGroup) commentList, foundRows, new HashSet<View>(), 0);
            }
            if (foundRows.isEmpty()) {
                Set<View> seen = new HashSet<>();
                List<View> anchors = new ArrayList<>();
                collectShown(decor, anchors, "comment_row_view_container");
                if (!anchors.isEmpty()) {
                    for (View v : anchors) {
                        if (seen.add(v) && isCandidateRow(v) && countCommentAnchors(activity, v, layer) <= 1) {
                            foundRows.add(v);
                        }
                    }
                } else {
                    List<View> inner = new ArrayList<>();
                    collectShown(decor, inner, "row_comment_textview_comment", "comment_textview",
                            "row_comment_textview_content", "row_comment_imageview");
                    for (View v : inner) {
                        View row = promoteToSingleCommentRow(v);
                        if (row != null && seen.add(row) && isCandidateRow(row)) foundRows.add(row);
                    }
                }
            }

            if (!foundRows.isEmpty()) {
                clearComposeBars();
                boolean dark = detectCommentDark(commentList != null ? commentList : foundRows.get(0));
                boolean ar = SafsataStyle.isArabic();

                Iterator<Map.Entry<View, RowBar>> it = bars.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<View, RowBar> e = it.next();
                    if (!foundRows.contains(e.getKey())) {
                        layer.removeView(e.getValue().container);
                        it.remove();
                    }
                }

                for (View row : foundRows) {
                    Content content = inspect(activity, row, layer);
                    RowBar bar = bars.get(row);
                    if (content.isEmpty()) {
                        if (bar != null) {
                            layer.removeView(bar.container);
                            bars.remove(row);
                        }
                        continue;
                    }
                    if (bar == null) {
                        bar = new RowBar(activity, row, layer, dark, ar);
                        bar.container.setVisibility(View.INVISIBLE);
                        layer.addView(bar.container, new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                        bars.put(row, bar);
                    }
                    if (!content.text.equals(bar.boundText)
                            || content.images.size() != bar.boundImageCount
                            || bar.lastDark != dark) {
                        bar.bind(activity, content, dark, ar);
                    } else if (content.likeViewRef != null) {
                        bar.likeRef = content.likeViewRef;
                    }
                }
                layer.setVisibility(bars.isEmpty() ? View.GONE : View.VISIBLE);
                return;
            }

            // No classic View comment rows found: clear classic bars and check Compose comment sheet.
            clearClassicBars();
            if (!isCommentScreenOpen()) {
                clearComposeBars();
                layer.setVisibility(View.GONE);
                return;
            }
            if (now - lastComposeScan < COMPOSE_SCAN_MS) {
                layer.setVisibility(composeBars.isEmpty() ? View.GONE : View.VISIBLE);
                return;
            }
            lastComposeScan = now;
            scanComposeComments();
            layer.setVisibility(composeBars.isEmpty() ? View.GONE : View.VISIBLE);
        }

        private void scanComposeComments() {
            View hostRoot = commentList != null ? commentList : decor;
            View host = findCommentComposeHost(hostRoot);
            if (host == null || !host.isShown()) {
                clearComposeBars();
                return;
            }
            if (composeHost != host) {
                clearComposeBars();
                composeHost = host;
            }

            boolean dark = detectCommentDark(host);
            boolean ar = SafsataStyle.isArabic();
            List<ComposeNodes.Node> nodes = ComposeNodes.read(host);
            List<ComposeNodes.Node> hearts = findComposeHearts(activity, nodes, host);

            Set<Integer> keepIds = new HashSet<>();
            for (ComposeNodes.Node heart : hearts) {
                String rowText = extractComposeTextForHeart(activity, nodes, heart, hearts);
                if (rowText.isEmpty()) continue;
                keepIds.add(heart.id);
                ComposeBar bar = composeBars.get(heart.id);
                if (bar == null) {
                    bar = new ComposeBar(activity, host, heart.id, dark, ar);
                    bar.copyBtn.setVisibility(View.INVISIBLE);
                    int size = dp(activity, BTN_DP);
                    layer.addView(bar.copyBtn, new FrameLayout.LayoutParams(size, size));
                    composeBars.put(heart.id, bar);
                } else if (bar.lastDark != dark) {
                    bar.applyTheme(activity, dark);
                }
                bar.lastHeartBounds.set(heart.bounds);
            }

            Iterator<Map.Entry<Integer, ComposeBar>> it = composeBars.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Integer, ComposeBar> e = it.next();
                if (!keepIds.contains(e.getKey())) {
                    layer.removeView(e.getValue().copyBtn);
                    it.remove();
                }
            }
        }

        private void position() {
            if (bars.isEmpty() && composeBars.isEmpty()) return;
            layer.getLocationOnScreen(origin);
            boolean hasListClip = commentList != null && commentList.isShown() && commentList.getGlobalVisibleRect(listClip);
            if (hasListClip) {
                listClip.offset(-origin[0], -origin[1]);
            }

            if (!bars.isEmpty()) {
                int h = dp(activity, BTN_DP);
                int gap = dp(activity, 2);
                for (RowBar bar : bars.values()) {
                    View row = bar.row;
                    if (!row.isAttachedToWindow() || !row.isShown() || !row.getGlobalVisibleRect(rowVis)) {
                        bar.container.setVisibility(View.INVISIBLE);
                        continue;
                    }
                    row.getLocationOnScreen(rowPos);
                    int rx = rowPos[0] - origin[0];
                    int ry = rowPos[1] - origin[1];
                    int rw = row.getWidth();
                    int rh = row.getHeight();
                    if (rw < dp(activity, 120) || rh < dp(activity, 36)) {
                        bar.container.setVisibility(View.INVISIBLE);
                        continue;
                    }

                    if (bar.container.getMeasuredWidth() <= 0 || bar.container.isLayoutRequested()) {
                        bar.container.measure(
                                View.MeasureSpec.makeMeasureSpec(Math.max(rw, dp(activity, 64)), View.MeasureSpec.AT_MOST),
                                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                    }
                    int bw = bar.container.getMeasuredWidth();
                    int bh = Math.max(h, bar.container.getMeasuredHeight());

                    View likeView = bar.likeRef == null ? null : bar.likeRef.get();
                    if (!isValidLikeView(activity, likeView, row, layer)) {
                        likeView = findLikeButton(activity, row, layer);
                        bar.likeRef = likeView == null ? null : new WeakReference<>(likeView);
                    }

                    int x;
                    int y;
                    if (likeView != null) {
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
                        int heartReserve = dp(activity, 42);
                        x = rtl ? (rx + heartReserve) : (rx + rw - heartReserve - bw);
                        y = ry + Math.min(dp(activity, 18), Math.max(dp(activity, 2), (rh - bh) / 2));
                    }

                    int minX = rx + dp(activity, 2);
                    int maxX = rx + rw - bw - dp(activity, 2);
                    if (maxX >= minX) {
                        x = Math.max(minX, Math.min(maxX, x));
                    }

                    int visTop = rowVis.top - origin[1];
                    int visBot = rowVis.bottom - origin[1];
                    if (hasListClip) {
                        visTop = Math.max(visTop, listClip.top);
                        visBot = Math.min(visBot, listClip.bottom);
                    }
                    if (y < visTop - dp(activity, 2) || y + bh > visBot + dp(activity, 2)) {
                        bar.container.setVisibility(View.INVISIBLE);
                        continue;
                    }

                    bar.container.setTranslationX(x);
                    bar.container.setTranslationY(y);
                    bar.container.setVisibility(View.VISIBLE);
                }
            }

            if (!composeBars.isEmpty()) {
                int size = dp(activity, BTN_DP);
                int gap = dp(activity, 2);
                boolean hasHostClip = composeHost != null && composeHost.isShown() && composeHost.getGlobalVisibleRect(hostRect);
                if (hasHostClip) {
                    hostRect.offset(-origin[0], -origin[1]);
                }
                for (ComposeBar bar : composeBars.values()) {
                    if (!bar.host.isAttachedToWindow() || !bar.host.isShown()) {
                        bar.copyBtn.setVisibility(View.INVISIBLE);
                        continue;
                    }
                    if (ComposeNodes.boundsOf(bar.host, bar.heartId, composeRect)) {
                        bar.lastHeartBounds.set(composeRect);
                    } else {
                        bar.copyBtn.setVisibility(View.INVISIBLE);
                        continue;
                    }
                    int lx = composeRect.left - origin[0];
                    int ly = composeRect.top - origin[1];
                    int lw = composeRect.width();
                    int lh = composeRect.height();
                    int hostLeft = hasHostClip ? hostRect.left : 0;
                    int hostRight = hasHostClip ? hostRect.right : layer.getWidth();
                    boolean likeOnRight = (lx + lw / 2f) >= ((hostLeft + hostRight) / 2f);
                    int x = likeOnRight ? (lx - gap - size) : (lx + lw + gap);
                    int y = ly + (lh - size) / 2;

                    if (hasHostClip && (y < hostRect.top || y + size > hostRect.bottom)) {
                        bar.copyBtn.setVisibility(View.INVISIBLE);
                        continue;
                    }
                    bar.copyBtn.setTranslationX(x);
                    bar.copyBtn.setTranslationY(y);
                    bar.copyBtn.setVisibility(View.VISIBLE);
                }
            }
        }

        private void clearClassicBars() {
            for (RowBar b : bars.values()) layer.removeView(b.container);
            bars.clear();
        }

        private void clearComposeBars() {
            for (ComposeBar b : composeBars.values()) layer.removeView(b.copyBtn);
            composeBars.clear();
            composeHost = null;
        }

        private boolean isCommentScreenOpen() {
            for (String n : COMMENT_SCREEN_IDS) {
                int id = MenuExtras.id(activity, n);
                if (id == 0) continue;
                View v = decor.findViewById(id);
                if (v != null && v.isShown() && !isOverlayView(v, layer)) return true;
            }
            return false;
        }

        private View findCommentComposeHost(View root) {
            if (root == null || root.getVisibility() != View.VISIBLE || isOverlayView(root, layer)) return null;
            String idName = safeIdName(root);
            if (idName.contains("composer") || idName.contains("edittext") || idName.contains("header") || idName.contains("toolbar")) {
                return null;
            }
            if (root.getClass().getName().endsWith("AndroidComposeView") && root.getHeight() >= dp(activity, 120)) {
                return root;
            }
            if (root instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) root;
                View best = null;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View found = findCommentComposeHost(g.getChildAt(i));
                    if (found != null && (best == null || found.getHeight() > best.getHeight())) {
                        best = found;
                    }
                }
                return best;
            }
            return null;
        }

        private void collectLeafCommentRows(ViewGroup parent, List<View> out, Set<View> seen, int depth) {
            if (parent == null || depth > 4) return;
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == null || !child.isShown() || isOverlayView(child, layer)) continue;
                int anchors = countCommentAnchors(activity, child, layer);
                if (anchors > 1 && child instanceof ViewGroup) {
                    // Expanded comment + replies wrapper: descend so every comment & reply gets its own button.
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
            return w >= dp(activity, 120) && h >= dp(activity, 36) && h <= dp(activity, 760);
        }

        /**
         * Walks up ONLY while the parent still represents a SINGLE comment row.
         * Stops immediately before any list container or any parent containing >= 2 comment bodies.
         */
        private View promoteToSingleCommentRow(View inner) {
            View best = inner;
            Object cur = inner.getParent();
            int depth = 0;
            while (cur instanceof View && depth < 4) {
                View v = (View) cur;
                if (isOverlayView(v, layer) || v == commentList || isListContainer(v)) {
                    break;
                }
                if (countCommentAnchors(activity, v, layer) > 1) {
                    break;
                }
                String name = safeIdName(v);
                if (name.contains("comment_row") || name.contains("row_comment_container")) {
                    return v;
                }
                if (v.getWidth() >= decor.getWidth() * 0.72f && v.getHeight() <= dp(activity, 420)) {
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
        if (v == null) return true;
        if (v == layer) return true;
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
        int maxPx = dp(a, 56);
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

    /** Extracts exact comment text, real comment images/stickers, and the Like button from one row. */
    private static Content inspect(Activity a, View row, ViewGroup layer) {
        String text = extractCommentText(a, row, layer);
        List<ImageView> images = extractCommentImages(a, row, layer);
        View likeView = (text.isEmpty() && images.isEmpty()) ? null : findLikeButton(a, row, layer);
        return new Content(text, images, likeView);
    }

    private static String extractCommentText(Activity a, View row, ViewGroup layer) {
        if (row == null || isOverlayView(row, layer)) return "";

        // 1. Prefer Instagram's dedicated comment body View IDs, reading ONLY direct written text.
        for (String name : COMMENT_BODY_IDS) {
            int id = MenuExtras.id(a, name);
            if (id == 0) continue;
            View v = row.findViewById(id);
            if (v != null && v.isShown() && !isOverlayView(v, layer)) {
                String t = cleanCommentText(readDirectText(v));
                if (!t.isEmpty()) return t;
            }
        }

        // 2. Direct TextView row.
        if (row instanceof TextView) {
            return cleanCommentText(readDirectText(row));
        }

        // 3. Fallback strictly scoped to THIS single comment row.
        List<TextCandidate> candidates = new ArrayList<>();
        collectTextCandidates(row, row, layer, candidates);
        if (candidates.isEmpty()) return "";
        if (candidates.size() == 1) return candidates.get(0).text;

        // Avoid picking a short @handle/username line perched above the real comment body
        // (e.g. "ahmed_99" above "حلو" or "تمام").
        int[] loc = new int[2];
        int minTop = Integer.MAX_VALUE;
        for (TextCandidate c : candidates) {
            c.view.getLocationOnScreen(loc);
            c.top = loc[1];
            if (c.top < minTop) minTop = c.top;
        }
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

    /** Reads exact text drawn by a single view (supports Arabic, English, emoji, and custom Layout views). */
    private static String readDirectText(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return "";
        if (v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            return cs == null ? "" : cs.toString();
        }
        for (Class<?> c = v.getClass(); c != null && c != View.class && c != ViewGroup.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Layout.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Layout layout = (Layout) f.get(v);
                    if (layout != null && layout.getText() != null) {
                        return layout.getText().toString();
                    }
                } catch (Throwable ignored) { }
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

    private static List<ComposeNodes.Node> findComposeHearts(Activity a, List<ComposeNodes.Node> nodes, View host) {
        List<ComposeNodes.Node> hearts = new ArrayList<>();
        Rect hostBounds = new Rect();
        host.getGlobalVisibleRect(hostBounds);
        int maxW = dp(a, 60);
        int maxH = dp(a, 60);
        int edgeZone = dp(a, 78);
        for (ComposeNodes.Node n : nodes) {
            if (!n.clickable) continue;
            int w = n.bounds.width();
            int h = n.bounds.height();
            if (w <= 0 || h <= 0 || w > maxW || h > maxH) continue;
            String label = !n.desc.isEmpty() ? n.desc : n.text;
            if (label == null || label.trim().isEmpty()) continue;
            String t = label.trim();
            if (PURE_COUNT_PAT.matcher(t).matches() || !LIKE_DESC_PAT.matcher(t).matches()) continue;
            // Hearts sit on either the far right (LTR) or far left (RTL) edge of the comment row.
            boolean nearRight = hostBounds.right - n.bounds.right <= edgeZone;
            boolean nearLeft = n.bounds.left - hostBounds.left <= edgeZone;
            if (nearRight || nearLeft) {
                hearts.add(n);
            }
        }
        return hearts;
    }

    private static String extractComposeTextForHeart(Activity a, List<ComposeNodes.Node> nodes,
                                                     ComposeNodes.Node heart, List<ComposeNodes.Node> allHearts) {
        int bandTop = heart.bounds.top - dp(a, 18);
        int bandBot = heart.bounds.bottom + dp(a, 44);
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
        if (bodyCandidates.isEmpty()) return "";
        if (bodyCandidates.size() == 1) return cleanCommentText(bodyCandidates.get(0).text);

        int lineGap = dp(a, 6);
        ComposeNodes.Node best = null;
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
            if (best == null || t.length() > bestText.length()) {
                best = n;
                bestText = t;
            }
        }
        return bestText;
    }

    private static void copyLiveFromCompose(Activity a, View host, int heartId, boolean ar) {
        if (host == null || !host.isAttachedToWindow() || !host.isShown()) {
            toast(a, ar ? "تعذر تحديد التعليق، أعد المحاولة" : "Could not locate comment");
            return;
        }
        Rect liveBounds = new Rect();
        if (!ComposeNodes.boundsOf(host, heartId, liveBounds)) {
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
        if (target == null) {
            toast(a, ar ? "تعذر استخراج نص التعليق" : "Could not extract comment text");
            return;
        }
        String liveText = extractComposeTextForHeart(a, nodes, target, hearts);
        copyText(a, liveText, ar);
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

    /** Strictly distinguishes real comment photos/stickers from avatars, hearts, and small icons. */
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

    /** Always pulls the live text from this exact comment row at the moment the user taps Copy. */
    private static void copyLiveFromRow(Activity a, View row, ViewGroup layer, boolean ar) {
        if (row == null || !row.isAttachedToWindow() || !row.isShown()) {
            toast(a, ar ? "تعذر تحديد التعليق، أعد المحاولة" : "Could not locate comment");
            return;
        }
        copyText(a, extractCommentText(a, row, layer), ar);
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

    /** Always pulls the live comment images/stickers from this exact row at tap time. */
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

    /** Renders ONLY the ImageView's own drawable (never the surrounding comment card or text). */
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
