package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.font.FontManager;
import venista.app.media.DmMedia;
import venista.app.media.MediaGrab;
import venista.app.trace.Trace;

/**
 * Puts the save actions inside what a long press opens: the message menu, the comment preview and
 * the enlarged profile picture. Also draws the chosen emoji on the quick reactions. It only looks
 * for named views, so it costs next to nothing while you scroll.
 */
public final class MenuExtras {
    private static final String ROW = "ifl_menu_row";
    private static final int TINT = 0xFF7B5CFA;
    static final Pattern EMOJI = Pattern.compile(
            "[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}][\\x{FE0F}\\x{200D}\\x{1F3FB}-\\x{1F3FF}\\x{2600}-\\x{27BF}\\x{1F000}-\\x{1FAFF}]*");
    private static final Pattern LENGTH = Pattern.compile("\\d{1,2}:\\d{2}");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Activity activity;
    private static PopupWindow popup;
    private static View popupFor;
    private static boolean running;

    private MenuExtras() {}

    public static void start(Application application) {
        if (Build.VERSION.SDK_INT < 29) return;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a.getClass().getName().startsWith("venista.")) return;
                activity = a;
                if (!running) {
                    running = true;
                    MAIN.post(tick);
                }
            }
            @Override public void onActivityPaused(Activity a) {
                if (activity != a) return;
                running = false;
                MAIN.removeCallbacks(tick);
                dismiss();
                SheetExtras.dismiss();
            }
            @Override public void onActivityDestroyed(Activity a) { if (activity == a) activity = null; }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    private static final Runnable tick = new Runnable() {
        @Override public void run() {
            long t0 = venista.app.diag.Perf.begin();
            try {
                look();
            } catch (Throwable t) {
                Diag.note("menu.error", android.util.Log.getStackTraceString(t));
            }
            venista.app.diag.Perf.end("menu.look", t0);
            if (running) MAIN.postDelayed(this, 300);
        }
    };

    // Resources.getIdentifier walks Instagram's huge resource table: about a millisecond a call.
    // It used to run five times every 300 ms, which alone cost ~7 ms of main thread per tick.
    private static final java.util.Map<String, Integer> IDS = new java.util.HashMap<>();
    private static final Rect RECT = new Rect();

    public static int id(Activity a, String name) {
        Integer cached = IDS.get(name);
        if (cached == null) {
            cached = a.getResources().getIdentifier(name, "id", a.getPackageName());
            IDS.put(name, cached);
        }
        return cached;
    }

    private static View find(List<View> roots, String name) {
        int id = id(activity, name);
        if (id == 0) return null;
        for (View root : roots) {
            View v = root.findViewById(id);
            if (v != null && v.isShown() && v.getWidth() > 0 && v.getGlobalVisibleRect(RECT)) return v;
        }
        return null;
    }

    private static void look() {
        if (activity == null) return;
        List<View> roots = new ArrayList<>(WindowInspector.getGlobalWindowViews());
        try {
            SheetExtras.look(activity, roots);
        } catch (Throwable t) {
            Diag.note("sheet.error", android.util.Log.getStackTraceString(t));
        }
        View comment = find(roots, "comment_row_view_container");
        boolean commentsOpen = comment != null || find(roots, "layout_comment_thread_edittext") != null
                || find(roots, "comment_composer_text_view") != null;
        if (commentsOpen && commentsSince == 0) commentsSince = System.currentTimeMillis();
        else if (!commentsOpen && commentsSince != 0 && System.currentTimeMillis() - lastCommentsSeen > 60_000) commentsSince = 0;
        if (commentsOpen) lastCommentsSeen = System.currentTimeMillis();
        View options = find(roots, "context_menu_options_list");
        View picture = find(roots, "expanded_profile_pic");
        View reactions = find(roots, "emoji_reaction_row");
        if (reactions instanceof ViewGroup) emoji((ViewGroup) reactions);

        if (options != null && options.getParent() instanceof LinearLayout) {
            LinearLayout menu = (LinearLayout) options.getParent();
            if (menu.findViewWithTag(ROW) == null) {
                boolean inReelOrClips = find(roots, "reel_viewer_root") != null
                        || find(roots, "clips_video_container") != null;
                if (comment != null) {
                    addRow(menu, options, R.string.ifl_comment_image, v -> saveComment(comment));
                    String copyLabel = SafsataStyle.isArabic() ? "نسخ التعليق" : "Copy comment";
                    addRowText(menu, options, copyLabel, v -> copyCommentDirect(activity, commentText(comment)));
                    addRow(menu, options, R.string.ifl_comment_media, v -> openCommentMedia(activity));
                } else if (find(roots, "message_actions_container") != null) {
                    int x = (int) Trace.lastDownX(), y = (int) Trace.lastDownY();
                    messageRows(menu, options, x, y);
                } else if (!inReelOrClips && HiddenChatsUi.inChatList(activity)) {
                    // Strictly scoped to DM chat list / inbox search with a verified chat row name.
                    final Activity a = activity;
                    final String name = HiddenChatsUi.nameAt(a, (int) Trace.lastDownY());
                    Diag.note("hidden.menu", "name found=" + !name.isEmpty());
                    if (!name.isEmpty()) {
                        addRow(menu, options, R.string.ifl_hidden_hide, v -> HiddenChatsUi.hideFromMenu(a, name));
                        addRow(menu, options, R.string.ifl_chat_info, v -> venista.app.dm.MessageInfo.showChat(a, name));
                    }
                }
            }
        }

        // where there is no menu to join, a button right under the thing itself
        if (picture != null) popup(picture, R.string.ifl_profile_save, v -> MediaGrab.savePhoto(activity, picture));
        else if (comment != null && options == null) popup(comment, R.string.ifl_comment_image, v -> saveComment(comment));
        else dismiss();
    }

    /** When the comments were opened (first seen); pictures loaded since then are theirs. */
    private static long commentsSince, lastCommentsSeen;

    /** The pictures and animated stickers of the open comments, to save one. */
    static void openCommentMedia(Activity a) {
        long since = commentsSince > 0 ? commentsSince : System.currentTimeMillis() - 10 * 60_000L;
        android.content.Intent i = new android.content.Intent();
        i.setClassName(a.getPackageName(), "venista.app.activity.ifl_a_media_saver");
        i.putExtra("comments_since", since - 2000);
        a.startActivity(i);
    }

    private static int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }

    /** First in the menu, styled calmly under SAFSATA ULTRA LUXURY and synced to Light/Dark. */
    private static void addRow(LinearLayout menu, View options, int label, View.OnClickListener click) {
        addRowText(menu, options, Txt.s(label), click);
    }

    private static void addRowText(LinearLayout menu, View options, String textLabel, View.OnClickListener click) {
        android.content.Context ctx = menu.getContext();
        boolean dark = SafsataStyle.isDark(ctx);
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        TextView row = SafsataStyle.text(ctx, textLabel, 14f, p.text, true);
        row.setTag(ROW);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable bg = SafsataStyle.roundedBg(
                p.surface,
                SafsataStyle.dpF(ctx, SafsataStyle.R_BTN_SM),
                SafsataStyle.withAlpha(p.accent, dark ? 0x55 : 0x3A),
                SafsataStyle.strokePx(ctx));
        row.setBackground(SafsataStyle.ripple(ctx, bg, SafsataStyle.R_BTN_SM, dark));
        SafsataStyle.applyPressScale(row);
        row.setOnClickListener(v -> {
            venista.app.trace.Trace.event("ACT", "SAFSATA menu row: " + textLabel);
            click.onClick(v);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(options.getWidth(), dp(160)), dp(42));
        lp.setMargins(dp(8), dp(4), dp(8), dp(4));
        menu.addView(row, 0, lp);
    }

    /** Copies the exact comment text preserving Arabic, emoji, and newlines directly to clipboard. */
    private static void copyCommentDirect(Activity a, String raw) {
        if (a == null) return;
        if (raw == null || raw.trim().isEmpty()) {
            android.widget.Toast.makeText(a, Txt.s(R.string.ifl_comment_no_text), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("comment", raw));
                String ok = SafsataStyle.isArabic() ? "تم نسخ التعليق" : Txt.s(R.string.ifl_comment_copied);
                android.widget.Toast.makeText(a, ok, android.widget.Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) { }
    }

    private static void popup(View anchor, int label, View.OnClickListener click) {
        if (popup != null && popupFor == anchor) return;
        dismiss();
        boolean dark = SafsataStyle.isDark(activity);
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        TextView b = SafsataStyle.text(activity, Txt.s(label), 13.5f, p.text, true);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        b.setPadding(dp(20), dp(10), dp(20), dp(10));
        GradientDrawable shape = SafsataStyle.roundedBg(
                p.card,
                SafsataStyle.dpF(activity, SafsataStyle.R_BTN),
                SafsataStyle.withAlpha(p.accent, dark ? 0x60 : 0x40),
                SafsataStyle.strokePx(activity));
        b.setBackground(SafsataStyle.ripple(activity, shape, SafsataStyle.R_BTN, dark));
        b.setElevation(dp(4));
        SafsataStyle.applyPressScale(b);
        b.setOnClickListener(v -> {
            venista.app.trace.Trace.event("ACT", "SAFSATA button: " + b.getText());
            click.onClick(v);
        });
        popup = new PopupWindow(b, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false);
        popupFor = anchor;
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        int screen = activity.getWindow().getDecorView().getHeight();
        int y = Math.min(at[1] + anchor.getHeight() + dp(12), screen - dp(96));
        popup.showAtLocation(activity.getWindow().getDecorView(), Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, y);
    }

    private static void dismiss() {
        PopupWindow p = popup;
        popup = null;
        popupFor = null;
        if (p != null) {
            try {
                p.dismiss();
            } catch (Throwable ignored) { }
        }
    }

    /** The comment's own words: its text view when it has one, else the longest text in the row. */
    private static String commentText(View row) {
        for (String name : new String[]{"row_comment_textview_comment", "comment_textview"}) {
            int id = id(activity, name);
            View v = id == 0 ? null : row.findViewById(id);
            if (v != null) {
                String t = ViewText.of(v);
                if (!t.isEmpty()) return t;
            }
        }
        return TextActions.longestText(row);
    }

    /** The comment exactly as Instagram shows it: picture, name, time and text. */
    private static void saveComment(View row) {
        MediaGrab.saveCard(activity, row, dp(12));
    }

    /**
     * Reads the pressed message once, when the menu opens, and puts its actions straight into
     * Instagram's menu: a voice message gets "Save voice message" and "Forward to another chat",
     * a photo or video "Save", a text "Copy / select text" and "Save as image".
     */
    private static void messageRows(LinearLayout menu, View options, int x, int y) {
        Activity a = activity;
        int id = id(a, "direct_thread_lazy_column_host");
        View list = id == 0 ? null : a.getWindow().getDecorView().findViewById(id);
        if (list == null) return;
        int width = a.getWindow().getDecorView().getWidth();
        ComposeNodes.Node voice = null, text = null, media = null;
        for (ComposeNodes.Node n : ComposeNodes.read(list)) {
            if (n.bounds.top > y || n.bounds.bottom < y) continue;
            if (!n.desc.isEmpty() && n.bounds.width() > dp(150) && n.bounds.height() < dp(110)) {
                voice = n; // checked for a length label below
            }
            if (n.bounds.width() >= width * 0.85f) continue; // whole rows
            if (!n.text.isEmpty() && !LENGTH.matcher(n.text).matches()
                    && (text == null || n.text.length() > text.text.length())) text = n;
            if (n.text.isEmpty() && n.bounds.width() > dp(120) && n.bounds.height() > dp(150)) media = n;
        }
        // a voice message is a short wide bubble holding a length label such as 0:12
        String length = null;
        if (voice != null) {
            for (ComposeNodes.Node t : ComposeNodes.read(list)) {
                if (LENGTH.matcher(t.text).matches() && voice.bounds.contains(t.bounds)) length = t.text;
            }
        }
        Diag.note("menu.message", "voice=" + (length != null) + " media=" + (media != null) + " text=" + (text != null));
        // rows are inserted at the top, so add them bottom-first
        {
            final String w = text != null && length == null ? text.text : null;
            final String l = length;
            int below0 = 0;
            if (length != null) for (ComposeNodes.Node t : ComposeNodes.read(list)) if (length.equals(t.text) && t.bounds.top > voice.bounds.bottom) below0++;
            final int nb = below0;
            int mediaBelow = -1;
            if (length == null && media != null) {
                mediaBelow = 0;
                for (ComposeNodes.Node t : ComposeNodes.read(list)) {
                    if (t.text.isEmpty() && t.bounds.width() > dp(120) && t.bounds.height() > dp(150) && t.bounds.top > media.bounds.bottom) mediaBelow++;
                }
            }
            final int mb = mediaBelow;
            addRow(menu, options, R.string.ifl_msg_info, v -> venista.app.dm.MessageInfo.show(a, w, l, nb, mb));
            if (w != null && !w.trim().isEmpty()) {
                // quick text tools for the pressed message: pick any part to copy, or translate it
                addRow(menu, options, R.string.ifl_msg_copy_part, v -> TextActions.show(a, w));
                addRow(menu, options, R.string.ifl_msg_translate, v -> TextActions.translate(a, w));
            }
        }
        if (length != null) {
            final String label = length;
            // voices of the same length further down the chat are newer: this one is the k-th newest
            int below = 0;
            for (ComposeNodes.Node t : ComposeNodes.read(list)) {
                if (label.equals(t.text) && t.bounds.top > voice.bounds.bottom) below++;
            }
            final int newer = below;
            addRow(menu, options, R.string.ifl_voice_forward, v -> DmMedia.forwardVoiceLike(a, label, newer));
            addRow(menu, options, R.string.ifl_voice_save_item, v -> DmMedia.saveVoiceLike(a, label, newer));
        } else if (media != null) {
            addRow(menu, options, R.string.ifl_menu_save, v -> DmMedia.chooseVisual(a));
        } else if (text != null) {
            final String words = text.text;
            addRow(menu, options, R.string.ifl_comment_image, v -> PngExport.show(a, words));
            addRow(menu, options, R.string.ifl_comment_copy, v -> TextActions.show(a, words));
        } else {
            addRow(menu, options, R.string.ifl_menu_save, v -> DmMedia.chooseVisual(a));
        }
    }

    /** Redraws the quick reaction pictures with the chosen emoji font, where the emoji is known. */
    private static void emoji(ViewGroup row) {
        if (!FontManager.hasEmoji()) return;
        StringBuilder seen = new StringBuilder();
        redraw(row, seen);
        if (seen.length() > 0) Diag.note("reaction.labels", seen.toString());
    }

    private static void redraw(ViewGroup group, StringBuilder seen) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View v = group.getChildAt(i);
            if (v instanceof ViewGroup) redraw((ViewGroup) v, seen);
            if (!(v instanceof ImageView) || v.getContentDescription() == null || v.getWidth() == 0) continue;
            String label = v.getContentDescription().toString();
            seen.append('[').append(label).append(']');
            Matcher m = EMOJI.matcher(label);
            if (!m.find()) continue;
            ImageView image = (ImageView) v;
            Object mine = image.getTag();
            if (mine != null && mine == image.getDrawable()) continue;
            BitmapDrawable drawn = new BitmapDrawable(activity.getResources(), draw(m.group(), v.getWidth()));
            image.setTag(drawn);
            image.setImageDrawable(drawn);
        }
    }

    static Bitmap draw(String emoji, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(FontManager.map(Typeface.DEFAULT));
        paint.setTextSize(size * 0.8f);
        paint.setTextAlign(Paint.Align.CENTER);
        new Canvas(out).drawText(emoji, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2f, paint);
        return out;
    }
}
