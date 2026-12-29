package venista.app.media;

import android.app.Activity;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;

import venista.app.R;
import venista.app.features.LocalBadge;
import venista.app.trace.Trace;
import venista.app.ui.Txt;

/**
 * Saves many at once from Instagram's own media data (no extra requests to Instagram's servers
 * beyond fetching the files themselves):
 *  - every story of an account that Instagram has loaded (the open story's owner),
 *  - every page of a carousel post.
 * Videos are taken as Instagram's ready-made MP4 (picture and sound together); pictures in the
 * largest size Instagram lists.
 */
public final class BulkDownload {
    private BulkDownload() {}

    /** Every loaded story of this account, newest last. */
    public static void stories(Activity a, String owner) {
        if (owner == null || owner.isEmpty()) { MediaGrab.toast(a, R.string.ifl_story_none); return; }
        new Thread(() -> {
            long now = System.currentTimeMillis() / 1000;
            List<Object> pick = new ArrayList<>();
            LinkedHashSet<String> seen = new LinkedHashSet<>();
            for (Object m : MediaIndex.live()) {
                try {
                    if (!owner.equalsIgnoreCase(ownerOf(m))) continue;
                    long t = takenAt(m, now);
                    if (t == 0 || now - t > 26 * 3600) continue; // stories live a day
                    String u = best(m);
                    if (u != null && seen.add(StoryMentions.fileOf(u) == null ? u : StoryMentions.fileOf(u))) pick.add(m);
                } catch (Throwable ignored) { }
            }
            Trace.step("bulk.stories", "@" + owner + ": " + pick.size() + " stories found among " + MediaIndex.count() + " media");
            run(a, pick, Txt.s(R.string.ifl_bulk_stories, owner));
        }, "ifl-bulk").start();
    }

    /** Every page of the newest loaded carousel post of this account. */
    public static void carousel(Activity a, String owner) {
        if (owner == null || owner.isEmpty()) {
            a.runOnUiThread(() -> MediaGrab.toast(a, R.string.ifl_bulk_none));
            return;
        }
        new Thread(() -> {
            List<Object> pages = null;
            for (Object m : MediaIndex.live()) {
                try {
                    if (!owner.equalsIgnoreCase(ownerOf(m))) continue;
                    List<Object> kids = children(m);
                    if (kids != null && kids.size() > 1) { pages = kids; break; }
                } catch (Throwable ignored) { }
            }
            Trace.step("bulk.carousel", "@" + owner + ": " + (pages == null ? "no carousel found" : pages.size() + " pages"));
            if (pages == null) {
                a.runOnUiThread(() -> MediaGrab.toast(a, R.string.ifl_bulk_none));
                return;
            }
            run(a, pages, Txt.s(R.string.ifl_bulk_carousel));
        }, "ifl-bulk").start();
    }

    private static void run(Activity a, List<Object> media, String what) {
        if (media.isEmpty()) {
            a.runOnUiThread(() -> MediaGrab.toast(a, R.string.ifl_bulk_none));
            return;
        }
        a.runOnUiThread(() -> Toast.makeText(a, what + " (" + media.size() + ")", Toast.LENGTH_SHORT).show());
        int ok = 0;
        long nowSec = System.currentTimeMillis() / 1000L;
        for (Object m : media) {
            try {
                String u = best(m);
                if (u == null) continue;
                boolean video = u.contains(".mp4");
                String ext = video ? "mp4" : MediaGrab.imageExtension(u);
                String owner = null;
                long ts = 0L;
                try { owner = ownerOf(m); } catch (Throwable ignored) { }
                try { ts = takenAt(m, nowSec); } catch (Throwable ignored) { }
                UrlCatalog.Entry e = UrlCatalog.Entry.of(video ? UrlCatalog.Kind.VIDEO : UrlCatalog.Kind.IMAGE, u, ext);
                UrlDownloader.save(a, e, owner, ts);
                ok++;
            } catch (Throwable t) {
                Trace.step("bulk.error", String.valueOf(t));
            }
        }
        final int done = ok;
        a.runOnUiThread(() -> Toast.makeText(a, Txt.s(R.string.ifl_bulk_done, done + "/" + media.size()), Toast.LENGTH_LONG).show());
    }

    // ---- reading Instagram's media objects ------------------------------------------------------

    static String ownerOf(Object media) throws IllegalAccessException {
        for (Object v : MediaIndex.values(media)) {
            if (v == null) continue;
            if (LocalBadge.isUser(v)) return LocalBadge.usernameOf(v);
        }
        for (Object v : MediaIndex.values(media)) {
            if (v == null || v instanceof Collection || !v.getClass().getName().startsWith("X.")) continue;
            for (Object w : MediaIndex.values(v)) if (LocalBadge.isUser(w)) return LocalBadge.usernameOf(w);
        }
        return null;
    }

    static long takenAt(Object media, long now) throws IllegalAccessException {
        long best = 0;
        for (Object v : MediaIndex.values(media)) {
            if (v instanceof Long) {
                long l = (Long) v;
                if (l > 1_400_000_000L && l < now + 100_000 && (best == 0 || l < best)) best = l;
            }
        }
        return best;
    }

    /** The pages of a carousel: a list of media objects of the same kind inside this one. */
    static List<Object> children(Object media) throws IllegalAccessException {
        for (Object v : MediaIndex.values(media)) {
            if (!(v instanceof Collection) || ((Collection<?>) v).size() < 2) continue;
            Object first = ((Collection<?>) v).iterator().next();
            if (first != null && first.getClass() == media.getClass()) return new ArrayList<>((Collection<?>) v);
        }
        return null;
    }

    /** The ready-made video, else the largest picture. */
    static String best(Object media) throws IllegalAccessException {
        String v = MediaIndex.fullOf(media);
        if (v != null) return v;
        List<String> pics = new ArrayList<>();
        images(media, pics, 0, new IdentityHashMap<>());
        return pics.isEmpty() ? null : pics.get(0);
    }

    private static void images(Object o, List<String> out, int depth, IdentityHashMap<Object, Boolean> seen) throws IllegalAccessException {
        if (o == null || depth > 4 || out.size() > 3) return;
        if (o instanceof String) {
            String s = (String) o;
            if (s.startsWith("http") && (s.contains(".jpg") || s.contains(".webp") || s.contains(".heic"))) out.add(s);
            return;
        }
        if (seen.put(o, Boolean.TRUE) != null) return;
        if (o instanceof Collection) { for (Object e : (Collection<?>) o) images(e, out, depth + 1, seen); return; }
        if (!o.getClass().getName().startsWith("X.") || LocalBadge.isUser(o)) return;
        for (Object v : MediaIndex.values(o)) {
            if (v != null && v.getClass() == o.getClass() && depth == 0) continue; // a carousel page is not this picture
            images(v, out, depth + 1, seen);
        }
    }
}
