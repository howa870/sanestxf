package venista.app.media;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import venista.app.R;
import venista.app.features.UserData;
import venista.app.trace.Trace;
import venista.app.ui.InfoSheet;
import venista.app.ui.Txt;

/**
 * A feed post's details without opening it: from its ⋯ menu, everything the post's rows carry
 * on screen (author, what the picture shows, place, counts, time, caption, labels written only for
 * screen readers) and what Instagram knows about the author.
 */
public final class PostInfo {
    private PostInfo() {}

    /** The author of the post whose ⋯ was tapped, or null. */
    public static String author(Activity a, float tapY) {
        if (a == null || a.getWindow() == null) return null;
        View decor = a.getWindow().getDecorView();
        if (decor == null) return null;
        int menuId = a.getResources().getIdentifier("media_option_button", "id", a.getPackageName());
        List<Rect> heads = new ArrayList<>();
        collectHeads(decor, menuId, heads, 0);
        Rect head = null;
        for (Rect r : heads) if (r.top <= tapY + 20 && (head == null || r.top > head.top)) head = r;
        if (head == null && !heads.isEmpty()) head = heads.get(0);
        if (head == null) return null;
        int from = head.top - 40, to = Integer.MAX_VALUE;
        for (Rect r : heads) if (r.top > head.top + 40 && r.top < to) to = r.top - 10;
        List<String[]> found = new ArrayList<>();
        collect(decor, from, to, found, new LinkedHashSet<>(), 0);
        Matcher m = Pattern.compile("(?:صورة ملف|profile picture of|Profile picture of)\\s+(\\S+)").matcher("");
        for (String[] f : found) if ((m = m.reset(f[1])).find()) return m.group(1);
        return null;
    }

    public static void show(Activity a, float tapY) {
        if (a == null || a.getWindow() == null) return;
        View decor = a.getWindow().getDecorView();
        if (decor == null) return;
        int menuId = a.getResources().getIdentifier("media_option_button", "id", a.getPackageName());
        List<Rect> heads = new ArrayList<>();
        collectHeads(decor, menuId, heads, 0);
        // the post whose ⋯ was tapped: the header the tap was in, else the nearest one above it
        Rect head = null;
        for (Rect r : heads) if (r.top <= tapY + 20 && (head == null || r.top > head.top)) head = r;
        if (head == null && !heads.isEmpty()) head = heads.get(0);
        if (head == null) { MediaGrab.toast(a, R.string.ifl_story_none); return; }
        int from = head.top - 40, to = Integer.MAX_VALUE;
        for (Rect r : heads) if (r.top > head.top + 40 && r.top < to) to = r.top - 10;
        List<String[]> found = new ArrayList<>();
        collect(decor, from, to, found, new LinkedHashSet<>(), 0);

        List<InfoSheet.Row> rows = new ArrayList<>();
        String author = null;
        Matcher m = Pattern.compile("(?:صورة ملف|profile picture of|Profile picture of)\\s+(\\S+)").matcher("");
        for (String[] f : found) {
            String v = f[1];
            if (author == null && (m = m.reset(v)).find()) author = m.group(1);
        }
        for (String[] f : found) rows.add(new InfoSheet.Row(label(f[0]), f[1], f[1].length() > 50));
        if (venista.app.features.Features.get(a, venista.app.features.Features.EXACT_DATES)) {
            long takenAt = 0L;
            try {
                UrlCatalog.Entry e = UrlCatalog.playingNow("FEED", 12_000);
                if (e != null) takenAt = MediaIndex.takenAtForStream(e.url);
            } catch (Throwable ignored) { }
            if (takenAt > 0L) {
                String exact = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.US)
                        .format(new java.util.Date(takenAt * 1000L));
                rows.add(0, new InfoSheet.Row("📅", exact, false));
            }
        }
        String json = author == null ? null : UserData.json(author);
        if (json != null) {
            rows.add(new InfoSheet.Row("—", Txt.s(R.string.ifl_account_hidden), false));
            InfoSheet.addJson(json, rows);
        }
        StringBuilder all = new StringBuilder();
        for (InfoSheet.Row r : rows) all.append(r.label).append(": ").append(r.copy).append('\n');
        Trace.step("post.info", found.size() + " details, author " + (author != null) + ", hidden data " + (json != null));
        InfoSheet.show(a, null, Txt.s(R.string.ifl_post_info), author, rows, all.toString().trim());
    }

    private static String label(String id) {
        switch (id) {
            case "row_feed_photo_imageview": return Txt.s(R.string.ifl_post_media);
            case "secondary_label": return Txt.s(R.string.ifl_post_place);
            case "row_feed_photo_profile_imageview": return Txt.s(R.string.ifl_post_author);
            case "row_feed_button_share": return "📤";
            case "row_feed_button_like": return "❤";
            case "row_feed_button_comment": return "💬";
            case "row_feed_button_save": return "🔖";
            default: return id.equals("-") ? "•" : id;
        }
    }

    private static void collectHeads(View v, int menuId, List<Rect> out, int depth) {
        if (depth > 90 || v.getVisibility() != View.VISIBLE) return;
        if (v.getId() == menuId) {
            Rect r = new Rect();
            if (v.getGlobalVisibleRect(r) && r.left >= 0 && r.left < v.getResources().getDisplayMetrics().widthPixels) out.add(r);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectHeads(g.getChildAt(i), menuId, out, depth + 1);
        }
    }

    private static void collect(View v, int from, int to, List<String[]> out, LinkedHashSet<String> seen, int depth) {
        if (depth > 90 || v.getVisibility() != View.VISIBLE) return;
        Rect r = new Rect();
        if (!v.getGlobalVisibleRect(r) || r.bottom < from || r.top > to) return;
        int w = v.getResources().getDisplayMetrics().widthPixels;
        if (r.left >= 0 && r.left < w) {
            String id = "-";
            try { if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId()); } catch (Throwable ignored) { }
            if (v instanceof TextView && ((TextView) v).length() > 0) add(out, seen, id, ((TextView) v).getText().toString());
            if (v.getContentDescription() != null && v.getContentDescription().length() > 0) add(out, seen, id, v.getContentDescription().toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), from, to, out, seen, depth + 1);
        }
    }

    private static void add(List<String[]> out, LinkedHashSet<String> seen, String id, String value) {
        String v = value.trim();
        if (v.isEmpty() || !seen.add(v)) return;
        // buttons' own names say nothing ("Like", "Comment")
        if (v.length() < 3) return;
        out.add(new String[]{id, v});
    }
}
