package venista.app.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Makes copy / translate / save work by long-pressing non-comment text in Instagram (such as bios
 * and captions). Comments are intentionally excluded here — comment copying uses ONLY the visible
 * inline copy icon button beside each comment's heart button (CommentTools).
 *
 * It only acts when real text is under the finger (so taps on buttons or images fall through to
 * Instagram), and it never consumes the gesture.
 */
public final class TextLongPress {
    private static final String PREFS = "ifl_features";
    private static final String KEY = "text_longpress";
    private static long lastShownAt;

    private TextLongPress() {}

    public static boolean enabled(Context c) {
        try {
            // on by default; can be turned off from the menu
            return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true);
        } catch (Throwable t) {
            return true;
        }
    }

    /** Called from the touch pipeline when a long press is detected at screen point (x,y). */
    public static void onLongPress(Activity activity, float x, float y) {
        try {
            if (activity == null) return;
            if (!enabled(activity)) { venista.app.trace.Trace.step("longpress.off", "text long-press disabled"); return; }
            if (TextActions.isShowing() || InfoSheet.isShowing()) return; // don't stack a second dialog over our own
            long now = System.currentTimeMillis();
            if (now - lastShownAt < 700) return; // debounce repeats
            if (isCommentScreen(activity)) {
                venista.app.trace.Trace.step("longpress.skip_comment", "comments use inline copy icon button only");
                return;
            }
            if (isDirectOrMenuActive(activity)) {
                venista.app.trace.Trace.step("longpress.skip_dm_or_menu", "DM/context menu handles its own actions");
                return;
            }
            View hit = deepest(roots(activity), (int) x, (int) y);
            if (hit == null) { venista.app.trace.Trace.step("longpress.none", "no view at " + (int) x + "," + (int) y); return; }

            String text = textFromView(hit);
            String how = "view";
            if (isEmpty(text)) { text = textFromCompose(hit, (int) x, (int) y); how = "compose"; }
            if (isEmpty(text)) {
                venista.app.trace.Trace.step("longpress.notext", "hit=" + hit.getClass().getSimpleName()
                        + " composeHost=" + (ComposeNodes.host(hit) != null) + " at " + (int) x + "," + (int) y);
                return;
            }

            lastShownAt = now;
            venista.app.trace.Trace.step("longpress.show", "via " + how + " on " + hit.getClass().getSimpleName()
                    + " text=\"" + venista.app.trace.Trace.cut(text) + "\"");
            TextActions.show(activity, text.trim());
        } catch (Throwable t) {
            venista.app.trace.Trace.step("longpress.err", t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static boolean isCommentScreen(Activity a) {
        try {
            View decor = a.getWindow().getDecorView();
            for (String idName : new String[]{
                    "comment_row_view_container",
                    "layout_comment_thread_edittext",
                    "layout_comment_thread_edittext_multiline",
                    "comment_composer_text_view",
                    "comment_composer_edit_text",
                    "comment_list_view",
                    "comments_recycler_view",
                    "row_comment_textview_comment",
                    "comment_textview",
                    "row_comment_textview_content"
            }) {
                int vid = MenuExtras.id(a, idName);
                if (vid == 0) continue;
                View v = decor.findViewById(vid);
                if (v != null && v.isShown()) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /** Skip DM inbox/threads and any open Instagram context menu or bottom sheet. */
    private static boolean isDirectOrMenuActive(Activity a) {
        try {
            List<View> allRoots = roots(a);
            String[] blockedIds = new String[]{
                    "direct_thread_lazy_column_host",
                    "direct_inbox_action_bar",
                    "message_actions_container",
                    "message_composer_bar",
                    "row_thread_composer_edittext",
                    "context_menu_options_list",
                    "emoji_reaction_row",
                    "bottom_sheet_container_view",
                    "action_sheet_container"
            };
            for (String idName : blockedIds) {
                int vid = MenuExtras.id(a, idName);
                if (vid == 0) continue;
                for (View root : allRoots) {
                    if (root == null) continue;
                    View v = root.findViewById(vid);
                    if (v != null && v.isShown()) return true;
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    // ---- hit testing ----

    private static List<View> roots(Activity activity) {
        List<View> roots = new ArrayList<>();
        try {
            if (Build.VERSION.SDK_INT >= 29) roots.addAll(android.view.inspector.WindowInspector.getGlobalWindowViews());
        } catch (Throwable ignored) { }
        if (roots.isEmpty()) roots.add(activity.getWindow().getDecorView());
        return roots;
    }

    private static View deepest(List<View> roots, int x, int y) {
        // top-most window first
        for (int i = roots.size() - 1; i >= 0; i--) {
            View r = roots.get(i);
            if (r == null || !r.isShown()) continue;
            View hit = deepest(r, x, y, 0);
            if (hit != null) return hit;
        }
        return null;
    }

    private static View deepest(View v, int x, int y, int level) {
        if (v == null || v.getVisibility() != View.VISIBLE || level > 120) return null;
        Object tag = v.getTag();
        if ("ifl_layer".equals(tag) || "ifl_rec".equals(tag)
                || "ifl_comment_tools_layer".equals(tag) || "ifl_comment_chip".equals(tag)) return null; // our own overlay
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        Rect r = new Rect(loc[0], loc[1], loc[0] + v.getWidth(), loc[1] + v.getHeight());
        if (!r.contains(x, y)) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View hit = deepest(g.getChildAt(i), x, y, level + 1);
                if (hit != null) return hit;
            }
        }
        return v;
    }

    // ---- text extraction ----

    /** The text of a classic TextView (or the longest TextView just below the hit view). */
    private static String textFromView(View hit) {
        if (hit instanceof TextView) {
            CharSequence t = ((TextView) hit).getText();
            if (!isEmpty(t)) return t.toString();
        }
        // sometimes the finger lands on a wrapper around the text: look just inside it
        String longest = longestTextIn(hit, 0);
        return longest;
    }

    private static String longestTextIn(View v, int depth) {
        if (v == null || depth > 4 || v.getVisibility() != View.VISIBLE) return "";
        String best = "";
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.length() > best.length()) best = t.toString();
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String c = longestTextIn(g.getChildAt(i), depth + 1);
                if (c.length() > best.length()) best = c;
            }
        }
        return best;
    }

    /** The smallest Compose node under (x,y) that actually has words. */
    private static String textFromCompose(View hit, int x, int y) {
        View host = ComposeNodes.host(hit);
        if (host == null) return "";
        ComposeNodes.Node best = null;
        long bestArea = Long.MAX_VALUE;
        for (ComposeNodes.Node n : ComposeNodes.read(host)) {
            if (!n.bounds.contains(x, y)) continue;
            String words = !isEmpty(n.text) ? n.text : n.desc;
            if (isEmpty(words)) continue;
            long area = (long) n.bounds.width() * n.bounds.height();
            if (area < bestArea) { bestArea = area; best = n; }
        }
        if (best == null) return "";
        return isEmpty(best.text) ? best.desc : best.text;
    }

    private static boolean isEmpty(CharSequence s) {
        return s == null || s.toString().trim().length() < 2;
    }
}
