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
import android.graphics.drawable.GradientDrawable;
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
import venista.app.ui.MenuExtras;
import venista.app.ui.SafsataStyle;
import venista.app.ui.SvgPath;

/**
 * Tiny inline SAFSATA buttons placed cleanly beside each Instagram comment row:
 * <ul>
 *   <li>Text only: shows ONLY «نسخ التعليق» / "Copy".</li>
 *   <li>Image/sticker only: shows ONLY «حفظ الصورة» / "Save".</li>
 *   <li>Text + image: shows BOTH tiny buttons side-by-side.</li>
 *   <li>Neither: shows nothing.</li>
 * </ul>
 *
 * <p>Copy ALWAYS re-extracts the exact comment body text live from the bound comment row at tap
 * time (never from a stale closure or a recycled container), skips every SAFSATA overlay/chip view,
 * and refuses to copy UI button labels such as «نسخ التعليق» or «حفظ الصورة». Preserves Arabic,
 * English, emojis, and line breaks verbatim.</p>
 */
public final class CommentTools {
    private static final String TAG_LAYER = "ifl_comment_tools_layer";
    private static final String TAG_CHIP = "ifl_comment_chip";
    private static final long SCAN_MS = 120L;
    private static final int MIN_IMAGE_DP = 48;

    private static final String COPY_SVG =
            "M9 9H19A2 2 0 0 1 21 11V19A2 2 0 0 1 19 21H11A2 2 0 0 1 9 19V11A2 2 0 0 1 11 9Z "
                    + "M5 15H4A2 2 0 0 1 2 13V4A2 2 0 0 1 4 2H13A2 2 0 0 1 15 4V5";
    private static final String SAVE_SVG =
            "M12 4V14.5 M7.8 10.7L12 15L16.2 10.7 M5 19H19";

    private static final Pattern TIMESTAMP_PAT = Pattern.compile(
            "^\\d+\\s*(s|m|h|d|w|y|mo|min|hr|ث|د|س|ي|أ|ش|ثا|دق)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNT_ACTION_PAT = Pattern.compile(
            "^(\\d[\\d.,kKmM\\s]*(likes?|replies?|إعجاب|رد|ردود)|view\\s+\\d.*|عرض\\s+\\d.*|see\\s+translation|عرض\\s+الترجمة|hide\\s+replies|إخفاء\\s+الردود|reply|رد|like|إعجاب|pinned|مثبّت|edited|معدّل)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UI_LABEL_PAT = Pattern.compile(
            "^(نسخ التعليق|نسخ|تم نسخ التعليق|حفظ الصورة|حفظ الصور(\\s*\\(\\d+\\))?|copy|comment copied|save(\\s*\\(\\d+\\))?|safsata)$",
            Pattern.CASE_INSENSITIVE);

    private static final String[] COMMENT_BODY_IDS = {
            "row_comment_textview_comment",
            "comment_textview",
            "row_comment_textview_content",
            "comment_body"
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

    /** Extracted content descriptor for a single comment row. */
    private static final class Content {
        final String text;
        final List<ImageView> images;
        final WeakReference<View> bodyViewRef;

        Content(String text, View bodyView, List<ImageView> images) {
            this.text = text == null ? "" : text.trim();
            this.bodyViewRef = bodyView == null ? null : new WeakReference<>(bodyView);
            this.images = images;
        }

        boolean hasText() { return !text.isEmpty(); }
        boolean hasImage() { return !images.isEmpty(); }
        boolean isEmpty() { return !hasText() && !hasImage(); }
    }

    private static final class RowBar {
        final View row;
        final ViewGroup layer;
        final LinearLayout container;
        final LinearLayout copyBtn;
        final LinearLayout saveBtn;
        final TextView copyLabel;
        final TextView saveLabel;
        final ImageView copyIcon;
        final ImageView saveIcon;
        String boundText = "";
        int boundImageCount = -1;
        boolean lastDark;

        RowBar(Activity a, View row, ViewGroup layer, boolean dark, boolean ar) {
            this.row = row;
            this.layer = layer;
            this.lastDark = dark;

            container = new LinearLayout(a);
            container.setTag(TAG_CHIP);
            container.setOrientation(LinearLayout.HORIZONTAL);
            container.setGravity(Gravity.CENTER_VERTICAL);
            container.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

            copyIcon = new ImageView(a);
            copyIcon.setTag(TAG_CHIP);
            copyLabel = SafsataStyle.text(a, ar ? "نسخ التعليق" : "Copy", 10.5f, 0, true);
            copyLabel.setTag(TAG_CHIP);
            copyLabel.setSingleLine(true);
            copyBtn = makeChip(a, copyIcon, copyLabel);

            saveIcon = new ImageView(a);
            saveIcon.setTag(TAG_CHIP);
            saveLabel = SafsataStyle.text(a, ar ? "حفظ الصورة" : "Save", 10.5f, 0, true);
            saveLabel.setTag(TAG_CHIP);
            saveLabel.setSingleLine(true);
            saveBtn = makeChip(a, saveIcon, saveLabel);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 24));
            clp.setMarginEnd(dp(a, 6));
            container.addView(copyBtn, clp);

            container.addView(saveBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(a, 24)));

            // Bind click handlers once to pull LIVE content directly from this exact row at tap time.
            copyBtn.setOnClickListener(v -> copyLiveFromRow(a, this.row, this.layer, SafsataStyle.isArabic()));
            saveBtn.setOnClickListener(v -> saveLiveFromRow(a, this.row, this.layer, SafsataStyle.isArabic()));

            applyTheme(a, dark);
        }

        private LinearLayout makeChip(Activity a, ImageView icon, TextView label) {
            LinearLayout chip = new LinearLayout(a);
            chip.setTag(TAG_CHIP);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(a, 7), 0, dp(a, 8), 0);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(a, 12), dp(a, 12));
            ilp.setMarginEnd(dp(a, 4));
            chip.addView(icon, ilp);
            chip.addView(label);
            chip.setElevation(dp(a, 1));
            SafsataStyle.applyPressScale(chip);
            return chip;
        }

        void applyTheme(Activity a, boolean dark) {
            this.lastDark = dark;
            SafsataStyle.Palette p = SafsataStyle.palette(dark);
            int bgFill = dark ? 0xE61F1F26 : 0xF2F3F3F7;
            int stroke = dark ? 0x26FFFFFF : 0x1C0F172A;
            GradientDrawable bg1 = SafsataStyle.roundedBg(bgFill, SafsataStyle.dpF(a, 8), stroke, SafsataStyle.hairlinePx(a));
            GradientDrawable bg2 = SafsataStyle.roundedBg(bgFill, SafsataStyle.dpF(a, 8), stroke, SafsataStyle.hairlinePx(a));
            copyBtn.setBackground(SafsataStyle.ripple(a, bg1, 8, dark));
            saveBtn.setBackground(SafsataStyle.ripple(a, bg2, 8, dark));
            copyLabel.setTextColor(p.text);
            saveLabel.setTextColor(p.text);
            copyIcon.setImageDrawable(new TinySvgDrawable(COPY_SVG, p.text));
            saveIcon.setImageDrawable(new TinySvgDrawable(SAVE_SVG, p.text));
        }

        void bind(Activity a, Content content, boolean dark, boolean ar) {
            this.boundText = content.text;
            this.boundImageCount = content.images.size();
            if (dark != lastDark) applyTheme(a, dark);

            copyBtn.setVisibility(content.hasText() ? View.VISIBLE : View.GONE);
            saveBtn.setVisibility(content.hasImage() ? View.VISIBLE : View.GONE);

            if (content.hasText()) {
                copyLabel.setText(ar ? "نسخ التعليق" : "Copy");
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) copyBtn.getLayoutParams();
                lp.setMarginEnd(content.hasImage() ? dp(a, 6) : 0);
                copyBtn.setLayoutParams(lp);
            }
            if (content.hasImage()) {
                int n = content.images.size();
                if (n > 1) {
                    saveLabel.setText(ar ? "حفظ الصور (" + n + ")" : "Save (" + n + ")");
                } else {
                    saveLabel.setText(ar ? "حفظ الصورة" : "Save");
                }
            }
        }
    }

    private static final class TinySvgDrawable extends Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path;

        TinySvgDrawable(String svg, int color) {
            paint.setColor(color);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(2.1f);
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
        private final int[] origin = new int[2];
        private final int[] rowPos = new int[2];
        private final Rect listClip = new Rect();
        private final Rect rowVis = new Rect();
        private final List<View> foundRows = new ArrayList<>();
        private View commentList;
        private long lastScan;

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
        }

        @Override public boolean onPreDraw() {
            try {
                long now = SystemClock.uptimeMillis();
                if (now - lastScan >= SCAN_MS) {
                    lastScan = now;
                    scan();
                }
                position();
            } catch (Throwable t) {
                layer.setVisibility(View.GONE);
                Diag.note("comment.frame", t.toString());
            }
            return true;
        }

        private void scan() {
            foundRows.clear();
            commentList = findFirstShown(decor, "comment_list_view", "comments_recycler_view");
            if (commentList instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) commentList;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View row = g.getChildAt(i);
                    if (isCandidateRow(row)) foundRows.add(row);
                }
            }
            if (foundRows.isEmpty()) {
                Set<View> seen = new HashSet<>();
                List<View> anchors = new ArrayList<>();
                collectShown(decor, anchors, "comment_row_view_container");
                if (anchors.isEmpty()) {
                    List<View> inner = new ArrayList<>();
                    collectShown(decor, inner, "row_comment_textview_comment", "comment_textview", "row_comment_textview_content", "row_comment_imageview");
                    for (View v : inner) {
                        View row = promoteToSingleCommentRow(v);
                        if (row != null && seen.add(row) && isCandidateRow(row)) foundRows.add(row);
                    }
                } else {
                    for (View v : anchors) {
                        if (seen.add(v) && isCandidateRow(v)) foundRows.add(v);
                    }
                }
            }

            boolean dark = detectCommentDark(commentList != null ? commentList : (foundRows.isEmpty() ? null : foundRows.get(0)));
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
                // Compare exact text + image count (never rely on hashCode collisions).
                if (!content.text.equals(bar.boundText)
                        || content.images.size() != bar.boundImageCount
                        || bar.lastDark != dark) {
                    bar.bind(activity, content, dark, ar);
                }
            }
            layer.setVisibility(bars.isEmpty() ? View.GONE : View.VISIBLE);
        }

        private void position() {
            if (bars.isEmpty()) return;
            layer.getLocationOnScreen(origin);
            boolean hasListClip = commentList != null && commentList.isShown() && commentList.getGlobalVisibleRect(listClip);
            if (hasListClip) {
                listClip.offset(-origin[0], -origin[1]);
            }

            int h = dp(activity, 24);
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
                if (rw < dp(activity, 140) || rh < dp(activity, 44)) {
                    bar.container.setVisibility(View.INVISIBLE);
                    continue;
                }

                if (bar.container.getMeasuredWidth() <= 0 || bar.container.isLayoutRequested()) {
                    bar.container.measure(
                            View.MeasureSpec.makeMeasureSpec(Math.max(rw, dp(activity, 120)), View.MeasureSpec.AT_MOST),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                }
                int bw = bar.container.getMeasuredWidth();
                int bh = Math.max(h, bar.container.getMeasuredHeight());

                boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                        || SafsataStyle.isRtl(activity);
                int avatarPad = dp(activity, 56);
                int likePad = dp(activity, 48);
                int x;
                if (rtl) {
                    x = rx + rw - avatarPad - bw;
                    x = Math.max(rx + likePad, x);
                } else {
                    x = rx + avatarPad;
                    x = Math.min(rx + rw - likePad - bw, x);
                }
                int y = ry + rh - bh - dp(activity, 4);

                int visTop = rowVis.top - origin[1];
                int visBot = rowVis.bottom - origin[1];
                if (hasListClip) {
                    visTop = Math.max(visTop, listClip.top);
                    visBot = Math.min(visBot, listClip.bottom);
                }
                if (y < visTop || y + bh > visBot) {
                    bar.container.setVisibility(View.INVISIBLE);
                    continue;
                }

                bar.container.setTranslationX(x);
                bar.container.setTranslationY(y);
                bar.container.setVisibility(View.VISIBLE);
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
            return w >= dp(activity, 140) && h >= dp(activity, 44) && h <= dp(activity, 760);
        }

        /**
         * Walks up ONLY while the parent still represents a SINGLE comment row.
         * Stops immediately before any list container or any parent containing >= 2 comment bodies,
         * preventing multiple comments from ever merging into one row.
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

    /** Extracts exact comment text and real comment images/stickers while skipping SAFSATA overlays. */
    private static Content inspect(Activity a, View row, ViewGroup layer) {
        TextResult tr = extractCommentText(a, row, layer);
        List<ImageView> images = extractCommentImages(a, row, layer);
        return new Content(tr.text, tr.view, images);
    }

    private static final class TextResult {
        final String text;
        final View view;
        TextResult(String text, View view) {
            this.text = text;
            this.view = view;
        }
    }

    private static TextResult extractCommentText(Activity a, View row, ViewGroup layer) {
        if (row == null || isOverlayView(row, layer)) return new TextResult("", null);

        // 1. Prefer Instagram's dedicated comment body View IDs, reading ONLY direct written text
        // (never contentDescription wrappers and never recursing into unrelated children).
        for (String name : COMMENT_BODY_IDS) {
            int id = MenuExtras.id(a, name);
            if (id == 0) continue;
            View v = row.findViewById(id);
            if (v != null && v.isShown() && !isOverlayView(v, layer)) {
                String t = cleanCommentText(readDirectText(v));
                if (!t.isEmpty()) return new TextResult(t, v);
            }
        }

        // 2. If row itself is a single comment text/layout view, read it directly.
        if (row instanceof TextView) {
            String t = cleanCommentText(readDirectText(row));
            if (!t.isEmpty()) return new TextResult(t, row);
        }

        // 3. Safe fallback strictly scoped to THIS single comment row:
        // stop at nested list/row boundaries and skip all UI/action/overlay nodes.
        List<TextResult> candidates = new ArrayList<>();
        collectTextCandidates(row, row, layer, candidates);
        if (candidates.isEmpty()) return new TextResult("", null);

        // Prefer primary comment body candidate (first non-username candidate with text, or longest if tied).
        TextResult best = candidates.get(0);
        for (int i = 1; i < candidates.size(); i++) {
            TextResult c = candidates.get(i);
            if (c.text.length() > best.text.length()) {
                best = c;
            }
        }
        return best;
    }

    /** Reads exact text drawn by a single view (supports Arabic, English, emoji, and custom Layout views). */
    private static String readDirectText(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return "";
        if (v instanceof TextView) {
            CharSequence cs = ((TextView) v).getText();
            return cs == null ? "" : cs.toString();
        }
        // Custom Canvas/Litho text view: inspect only its own Layout field (NO contentDescription).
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

    private static void collectTextCandidates(View rootRow, View v, ViewGroup layer, List<TextResult> out) {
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
            if (!cleaned.isEmpty()) out.add(new TextResult(cleaned, v));
            return;
        }
        String drawn = cleanCommentText(readDirectText(v));
        if (!drawn.isEmpty()) {
            out.add(new TextResult(drawn, v));
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                collectTextCandidates(rootRow, g.getChildAt(i), layer, out);
            }
        }
    }

    private static String cleanCommentText(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        if (isSafsataUiLabel(t)) return "";
        if (TIMESTAMP_PAT.matcher(t).matches()) return "";
        if (COUNT_ACTION_PAT.matcher(t).matches()) return "";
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
        TextResult live = extractCommentText(a, row, layer);
        copyText(a, live.text, ar);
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
                toast(a, ar ? "تم نسخ التعليق" : "Comment copied");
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
        List<ImageView> liveImages = extractCommentImages(a, row, layer);
        saveImages(a, liveImages, ar);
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
