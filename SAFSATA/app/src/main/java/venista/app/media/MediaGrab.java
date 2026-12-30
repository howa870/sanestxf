package venista.app.media;

import java.util.List;
import java.util.HashMap;
import java.util.ArrayList;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.media.MediaMetadataRetriever;
import android.graphics.Path;
import android.app.AlertDialog;
import venista.app.ui.Txt;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Picture;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.Toast;

import venista.app.R;
import venista.app.diag.Diag;

/** Saves the picture itself (not the screen around it) or the newest video Instagram loaded. */
public final class MediaGrab {
    private MediaGrab() {}

    /** True when something under this view is playing video. */
    static boolean playsVideo(View v) {
        if (!v.isShown()) return false;
        if (v instanceof TextureView || v instanceof SurfaceView) return v.getWidth() > 200;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (playsVideo(g.getChildAt(i))) return true;
        }
        return false;
    }

    /** The biggest shown picture under this view, or null. */
    static ImageView largestImage(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof ImageView) {
            return ((ImageView) v).getDrawable() != null && v.getWidth() > 200 && v.getHeight() > 200 && v.getGlobalVisibleRect(new Rect())
                    ? (ImageView) v : null;
        }
        ImageView best = null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ImageView found = largestImage(g.getChildAt(i));
                if (found != null && (best == null || (long) found.getWidth() * found.getHeight() > (long) best.getWidth() * best.getHeight())) best = found;
            }
        }
        return best;
    }

    static void savePicture(Activity a, ImageView view) {
        try {
            Drawable d = view == null ? null : view.getDrawable();
            if (d == null) {
                toast(a, R.string.ifl_grab_open_first);
                return;
            }
            int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : view.getWidth();
            int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : view.getHeight();
            if (w <= 0 || h <= 0) {
                toast(a, R.string.ifl_grab_open_first);
                return;
            }
            Rect old = d.copyBounds();
            Bitmap bitmap;
            if (Build.VERSION.SDK_INT >= 28) {
                Picture picture = new Picture();
                Canvas canvas = picture.beginRecording(w, h);
                d.setBounds(0, 0, w, h);
                d.draw(canvas);
                picture.endRecording();
                d.setBounds(old);
                bitmap = Bitmap.createBitmap(picture, w, h, Bitmap.Config.ARGB_8888);
            } else {
                bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                d.setBounds(0, 0, w, h);
                d.draw(canvas);
                d.setBounds(old);
            }
            new Thread(() -> {
                try {
                    UrlDownloader.saveBitmap(a.getApplicationContext(), bitmap);
                    toast(a, R.string.ifl_comment_saved);
                } catch (Throwable t) {
                    Diag.fail("grab.error", t);
                    toast(a, R.string.ifl_story_failed);
                }
            }, "IflGrab").start();
        } catch (Throwable t) {
            Diag.fail("grab.error", t);
            toast(a, R.string.ifl_story_failed);
        }
    }

    /** Draws just this view (the story's picture) into a file. */
    static void saveView(Activity a, View view) {
        try {
            if (view == null || view.getWidth() < 100 || view.getHeight() < 100) {
                toast(a, R.string.ifl_grab_open_first);
                return;
            }
            Bitmap bitmap;
            if (Build.VERSION.SDK_INT >= 28) {
                Picture picture = new Picture();
                view.draw(picture.beginRecording(view.getWidth(), view.getHeight()));
                picture.endRecording();
                bitmap = Bitmap.createBitmap(picture, view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            } else {
                bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                view.draw(new Canvas(bitmap));
            }
            new Thread(() -> {
                try {
                    UrlDownloader.saveBitmap(a.getApplicationContext(), bitmap);
                    toast(a, R.string.ifl_comment_saved);
                } catch (Throwable t) {
                    Diag.fail("grab.error", t);
                    toast(a, R.string.ifl_story_failed);
                }
            }, "IflGrab").start();
        } catch (Throwable t) {
            Diag.fail("grab.error", t);
            toast(a, R.string.ifl_story_failed);
        }
    }

    /** The address the image views under {@code view} were given, largest view first. */
    public static String addressOf(View view) {
        String best = null;
        int bestArea = 0;
        List<View> all = new ArrayList<>();
        walk(view, all);
        for (View v : all) {
            int area = v.getWidth() * v.getHeight();
            if (area <= bestArea || !v.getClass().getName().contains("Image")) continue;
            for (Class<?> c = v.getClass(); c != null && c != View.class; c = c.getSuperclass()) {
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (f.getType().isPrimitive() || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    try {
                        f.setAccessible(true);
                        Object value = f.get(v);
                        if (value == null) continue;
                        Object url = value.getClass().getMethod("getUrl").invoke(value);
                        if (url instanceof String && ((String) url).startsWith("http")) {
                            best = (String) url;
                            bestArea = area;
                        }
                    } catch (Throwable ignored) { }
                }
            }
        }
        return best;
    }

    /** Keeps the saved image's extension aligned with the original CDN resource. */
    static String imageExtension(String url) {
        if (url == null) return "jpg";
        int query = url.indexOf('?');
        String path = query < 0 ? url : url.substring(0, query);
        int dot = path.lastIndexOf('.');
        if (dot < 0) return "jpg";
        String ext = path.substring(dot + 1).toLowerCase(java.util.Locale.US);
        return java.util.Arrays.asList("jpg", "jpeg", "png", "webp", "heic", "gif").contains(ext) ? ext : "jpg";
    }

    private static void walk(View v, List<View> out) {
        out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), out);
        }
    }

    /** Saves the picture this view shows: its own original file when the view knows it. */
    public static void savePhoto(Activity a, View view) {
        String url = addressOf(view);
        Diag.note("grab.photo", url == null ? "drawn from the view" : "from its address");
        if (url != null) saveEntry(a, new UrlCatalog.Entry(UrlCatalog.Kind.IMAGE, url, System.currentTimeMillis(), false, imageExtension(url)));
        else savePicture(a, largestImage(view));
    }

    /** A view drawn as it looks, as a PNG with see-through rounded corners. */
    public static void saveCard(Activity a, View view, float radius) {
        try {
            if (view == null || view.getWidth() < 100 || view.getHeight() < 100) {
                toast(a, R.string.ifl_grab_open_first);
                return;
            }
            Bitmap bitmap;
            if (Build.VERSION.SDK_INT >= 28) {
                Picture picture = new Picture();
                Canvas canvas = picture.beginRecording(view.getWidth(), view.getHeight());
                Path round = new Path();
                round.addRoundRect(0, 0, view.getWidth(), view.getHeight(), radius, radius, Path.Direction.CW);
                canvas.clipPath(round);
                view.draw(canvas);
                picture.endRecording();
                bitmap = Bitmap.createBitmap(picture, view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            } else {
                bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                Path round = new Path();
                round.addRoundRect(0, 0, view.getWidth(), view.getHeight(), radius, radius, Path.Direction.CW);
                canvas.clipPath(round);
                view.draw(canvas);
            }
            new Thread(() -> {
                try {
                    UrlDownloader.savePng(a.getApplicationContext(), bitmap);
                    toast(a, R.string.ifl_comment_saved);
                } catch (Throwable t) {
                    Diag.fail("grab.error", t);
                    toast(a, R.string.ifl_comment_failed);
                }
            }, "IflCard").start();
        } catch (Throwable t) {
            Diag.fail("grab.error", t);
            toast(a, R.string.ifl_comment_failed);
        }
    }

    /**
     * Instagram asks for the next videos ahead of time, so the newest link is often another post.
     * Show a frame of each recent one and let the right one be chosen.
     */
    /** Opens SAFSATA's Reel-to-Story studio preview for the Reel playing right now. */
    public static void shareReelToStory(Activity a) {
        UrlCatalog.Entry target = UrlCatalog.playingNow("CLIPS", 6_000);
        if (target == null) target = UrlCatalog.busiest("CLIPS", 20_000);
        if (target == null) {
            long now = System.currentTimeMillis();
            for (UrlCatalog.Entry e : UrlCatalog.snapshot(UrlCatalog.Kind.VIDEO)) {
                if (now - e.time < 45_000 && PostButtons.tag(e.url).contains("CLIPS")) {
                    target = e;
                    break;
                }
            }
        }
        if (target == null || target.url == null || !target.url.startsWith("http")) {
            toast(a, R.string.ifl_story_none);
            return;
        }
        try {
            android.content.Intent i = new android.content.Intent();
            i.setClassName(a.getPackageName(), "venista.app.activity.ifl_a_reel_story");
            i.putExtra(venista.app.activity.ifl_a_reel_story.EXTRA_VIDEO_URL, target.url);
            a.startActivity(i);
        } catch (Throwable t) {
            Diag.fail("reel.story", t);
            toast(a, R.string.ifl_story_failed);
        }
    }

    public static void chooseVideo(Activity a, String kind) {
        // The video playing now is fetched piece by piece, so it is the one asked for most
        // recently and more than once; videos fetched ahead of time are asked for once.
        UrlCatalog.Entry playing = UrlCatalog.playingNow(kind, 6_000);
        if (playing != null) {
            Diag.note("grab.video", "picked the video playing now, hits=" + playing.hits);
            saveEntry(a, playing);
            return;
        }
        UrlCatalog.Entry sure = UrlCatalog.busiest(kind, 20_000);
        if (sure != null) {
            Diag.note("grab.video", "picked by request count, hits=" + sure.hits);
            saveEntry(a, sure);
            return;
        }
        List<UrlCatalog.Entry> found = new ArrayList<>();
        List<UrlCatalog.Entry> all = UrlCatalog.snapshot(UrlCatalog.Kind.VIDEO); // newest first
        long now = System.currentTimeMillis();
        // only what was on screen lately, newest first, so older posts are not offered
        for (UrlCatalog.Entry e : all) {
            if (found.size() < 4 && now - e.time < 45_000 && PostButtons.tag(e.url).contains(kind)) found.add(e);
        }
        if (found.isEmpty()) {
            Diag.note("grab.video", "no recent URL matched type " + kind + "; refusing an unrelated fallback");
            toast(a, R.string.ifl_story_none);
            return;
        }
        // Playback evidence was inconclusive; preview matched-type candidates instead of guessing.
        Diag.note("grab.video", "ambiguous, asking: " + found.size() + " candidates");
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(a, venista.app.ui.SafsataStyle.dialogTheme(a))
                .setTitle(Txt.s(R.string.ifl_pick_video))
                .setView(scroll)
                .setNegativeButton(Txt.s(android.R.string.cancel), null)
                .show();
        float density = a.getResources().getDisplayMetrics().density;
        LinearLayout row = null;
        List<ImageView> pictures = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(a);
                box.addView(row);
            }
            ImageView picture = new ImageView(a);
            picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
            picture.setBackgroundColor(0x33888888);
            UrlCatalog.Entry e = found.get(i);
            picture.setOnClickListener(v -> {
                dialog.dismiss();
                saveEntry(a, e);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(190 * density), 1f);
            int gap = Math.round(4 * density);
            lp.setMargins(gap, gap, gap, gap);
            row.addView(picture, lp);
            pictures.add(picture);
        }
        new Thread(() -> {
            for (int i = 0; i < found.size() && dialog.isShowing(); i++) {
                MediaMetadataRetriever reader = new MediaMetadataRetriever();
                try {
                    reader.setDataSource(found.get(i).url, new HashMap<>());
                    Bitmap frame = reader.getFrameAtTime(500_000);
                    ImageView target = pictures.get(i);
                    a.runOnUiThread(() -> {
                        if (a == null || a.isFinishing() || a.isDestroyed() || !dialog.isShowing()) return;
                        try { target.setImageBitmap(frame); } catch (Throwable ignored) { }
                    });
                } catch (Throwable t) {
                    Diag.fail("grab.frame", t);
                } finally {
                    try {
                        reader.release();
                    } catch (Throwable ignored) { }
                }
            }
        }, "IflFrames").start();
    }

    /**
     * Saves the sound of the reel playing now: Instagram streams a reel's sound as its own track,
     * so the audio track that came with the reel's video is saved as an .m4a file.
     */
    public static void saveReelAudio(Activity a) {
        UrlCatalog.Entry video = UrlCatalog.busiest("CLIPS", 20_000);
        if (video == null) {
            for (UrlCatalog.Entry e : UrlCatalog.snapshot(UrlCatalog.Kind.VIDEO)) {
                if (PostButtons.tag(e.url).contains("CLIPS")) { video = e; break; }
            }
        }
        UrlCatalog.Entry audio = video == null ? null : UrlCatalog.audioFor(video);
        if (audio == null && video != null) {
            // the sound was never played: its address from Instagram's own description of the reel
            MediaIndex.Video known = MediaIndex.forStream(video.url);
            if (known != null && known.sound != null) audio = UrlCatalog.Entry.of(UrlCatalog.Kind.AUDIO, known.sound, "m4a");
        }
        Diag.note("grab.audio", "reel video=" + (video != null) + " audio=" + (audio != null));
        if (audio == null) audio = newestAudio(60_000);
        saveEntry(a, audio);
    }

    /** Saves the newest sound Instagram played: on an audio page, that sound's preview. */
    public static void saveLatestAudio(Activity a) {
        UrlCatalog.Entry audio = newestAudio(120_000);
        Diag.note("grab.audio", "latest audio=" + (audio != null));
        saveEntry(a, audio);
    }

    private static UrlCatalog.Entry newestAudio(long withinMs) {
        long now = System.currentTimeMillis();
        UrlCatalog.Entry best = null;
        for (UrlCatalog.Entry e : UrlCatalog.snapshot(UrlCatalog.Kind.AUDIO)) {
            if (now - e.time > withinMs) continue;
            if (best == null || e.time > best.time) best = e;
        }
        return best;
    }

    /** The picture or video shown in this carousel page. */
    public static void saveCarouselPage(Activity a, View page, boolean video) {
        if (video) chooseVideo(a, "FEED");
        else savePhoto(a, page);
    }

    /** Downloads strictly the post whose {@code ...} options menu was tapped at {@code tapY}. */
    public static void downloadPostAt(Activity a, float tapY) {
        View media = findPostMediaAt(a, tapY);
        if (media == null) {
            toast(a, R.string.ifl_story_none);
            return;
        }
        int mid = media.getId();
        int carImg = id(a, "carousel_image");
        int carVid = id(a, "carousel_video_image");
        int vidCon = id(a, "video_container");
        boolean isVideo = mid != 0 && (mid == carVid || mid == vidCon);
        boolean isCarousel = mid != 0 && (mid == carImg || mid == carVid);
        if (isCarousel) {
            saveCarouselPage(a, media, isVideo);
        } else if (isVideo) {
            chooseVideo(a, "FEED");
        } else {
            savePhoto(a, media);
        }
    }

    /** Copies the direct media link of the post whose {@code ...} options menu was tapped. */
    public static void copyPostLink(Activity a, float tapY) {
        View media = findPostMediaAt(a, tapY);
        String url = null;
        if (media != null) {
            int mid = media.getId();
            int carVid = id(a, "carousel_video_image");
            int vidCon = id(a, "video_container");
            boolean isVideo = mid != 0 && (mid == carVid || mid == vidCon);
            if (!isVideo) {
                url = addressOf(media);
            } else {
                UrlCatalog.Entry v = UrlCatalog.playingNow("FEED", 8_000);
                if (v == null) v = UrlCatalog.busiest("FEED", 25_000);
                if (v != null) url = v.url;
            }
        }
        if (url == null || url.isEmpty()) {
            toast(a, R.string.ifl_story_none);
            return;
        }
        venista.app.ui.TextActions.copy(a, url);
    }

    /** Copies the direct video link of the currently playing reel. */
    public static void copyReelLink(Activity a) {
        UrlCatalog.Entry v = UrlCatalog.playingNow("CLIPS", 8_000);
        if (v == null) v = UrlCatalog.busiest("CLIPS", 25_000);
        if (v == null) {
            for (UrlCatalog.Entry e : UrlCatalog.snapshot(UrlCatalog.Kind.VIDEO)) {
                if (PostButtons.tag(e.url).contains("CLIPS")) { v = e; break; }
            }
        }
        if (v == null || v.url == null || v.url.isEmpty()) {
            toast(a, R.string.ifl_story_none);
            return;
        }
        venista.app.ui.TextActions.copy(a, v.url);
    }

    private static int id(Activity a, String name) {
        return venista.app.ui.MenuExtras.id(a, name);
    }

    private static View findPostMediaAt(Activity a, float tapY) {
        if (a == null || a.getWindow() == null) return null;
        View decor = a.getWindow().getDecorView();
        if (decor == null) return null;
        int menuId = id(a, "media_option_button");
        List<View> heads = new ArrayList<>();
        if (menuId != 0) collectById(decor, menuId, heads, 0);
        View tappedHead = null;
        int bestTop = Integer.MIN_VALUE;
        Rect hr = new Rect();
        for (View h : heads) {
            if (!h.isShown() || !h.getGlobalVisibleRect(hr)) continue;
            if (hr.top <= tapY + 40 && hr.top > bestTop) {
                bestTop = hr.top;
                tappedHead = h;
            }
        }
        if (tappedHead == null && !heads.isEmpty()) {
            tappedHead = heads.get(0);
        }
        if (tappedHead != null) {
            View postRoot = findEnclosingPost(tappedHead);
            if (postRoot != null) {
                View bestInPost = pickLargestMedia(a, postRoot);
                if (bestInPost != null) return bestInPost;
            }
            if (tappedHead.getGlobalVisibleRect(hr)) {
                int from = hr.top;
                int to = Integer.MAX_VALUE;
                Rect other = new Rect();
                for (View h : heads) {
                    if (h != tappedHead && h.isShown() && h.getGlobalVisibleRect(other) && other.top > hr.top + 40 && other.top < to) {
                        to = other.top;
                    }
                }
                List<View> all = collectPostMedia(a, decor);
                View best = null;
                int bestWidth = 0;
                Rect mr = new Rect();
                for (View m : all) {
                    if (!m.isShown() || !m.getGlobalVisibleRect(mr)) continue;
                    if (mr.bottom < from || mr.top > to) continue;
                    if (mr.width() > bestWidth && mr.height() > 60) {
                        bestWidth = mr.width();
                        best = m;
                    }
                }
                if (best != null) return best;
            }
        }
        return pickLargestMedia(a, decor);
    }

    private static View findEnclosingPost(View anchor) {
        View child = anchor;
        for (Object p = anchor.getParent(); p instanceof View; p = ((View) p).getParent()) {
            View pv = (View) p;
            String cls = pv.getClass().getName();
            if (cls.contains("RecyclerView") && !cls.contains("Carousel") && !cls.contains("Nestable")) {
                return child;
            }
            int vid = pv.getId();
            if (vid != View.NO_ID && vid > 0x7f000000) {
                try {
                    String n = pv.getResources().getResourceEntryName(vid);
                    if ("row_feed_view_group".equals(n) || "row_feed_item".equals(n)) return pv;
                } catch (Throwable ignored) { }
            }
            child = pv;
        }
        return null;
    }

    private static View pickLargestMedia(Activity a, View root) {
        List<View> list = collectPostMedia(a, root);
        View best = null;
        int bestWidth = 0;
        Rect r = new Rect();
        for (View m : list) {
            if (!m.isShown() || !m.getGlobalVisibleRect(r)) continue;
            if (r.width() > bestWidth && r.height() > 60) {
                bestWidth = r.width();
                best = m;
            }
        }
        return best;
    }

    private static List<View> collectPostMedia(Activity a, View root) {
        List<View> out = new ArrayList<>();
        int[] ids = {
                id(a, "carousel_image"),
                id(a, "carousel_video_image"),
                id(a, "row_feed_photo_imageview"),
                id(a, "video_container")
        };
        collectByIds(root, ids, out, 0);
        return out;
    }

    private static void collectById(View v, int target, List<View> out, int depth) {
        if (depth > 80 || v == null || v.getVisibility() != View.VISIBLE) return;
        if (v.getId() == target) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectById(g.getChildAt(i), target, out, depth + 1);
        }
    }

    private static void collectByIds(View v, int[] targets, List<View> out, int depth) {
        if (depth > 80 || v == null || v.getVisibility() != View.VISIBLE) return;
        int vid = v.getId();
        if (vid != View.NO_ID) {
            for (int t : targets) {
                if (t != 0 && vid == t) { out.add(v); break; }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectByIds(g.getChildAt(i), targets, out, depth + 1);
        }
    }

    static void saveEntry(Activity a, UrlCatalog.Entry e) {
        saveEntry(a, e, null, 0L);
    }

    static void saveEntry(Activity a, UrlCatalog.Entry e, String owner, long takenAt) {
        if (e == null) {
            toast(a, R.string.ifl_story_none);
            return;
        }
        toast(a, R.string.ifl_story_downloading);
        new Thread(() -> {
            try {
                String resolvedOwner = owner;
                long resolvedTime = takenAt;
                if (resolvedOwner == null || resolvedOwner.isEmpty()) {
                    resolvedOwner = MediaIndex.ownerForStream(e.url);
                }
                if (resolvedOwner == null || resolvedOwner.isEmpty()) {
                    resolvedOwner = venista.app.media.StoryMentionBadge.CURRENT_OWNER;
                }
                if (resolvedTime <= 0L) {
                    resolvedTime = MediaIndex.takenAtForStream(e.url);
                }
                UrlDownloader.save(a.getApplicationContext(), e, resolvedOwner, resolvedTime);
                toast(a, R.string.ifl_comment_saved);
            } catch (Throwable t) {
                Diag.fail("grab.error", t);
                String err = t.getMessage();
                String msg = Txt.s(R.string.ifl_story_failed) + (err != null && !err.isEmpty() ? ": " + err : "");
                toastText(a, msg, true);
            }
        }, "IflGrab").start();
    }

    public static void toast(Activity a, int res) {
        toastText(a, Txt.s(res), false);
    }

    private static void toastText(Activity a, String text, boolean longToast) {
        if (a == null) return;
        final android.content.Context ctx = a.getApplicationContext();
        if (ctx == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Toast.makeText(ctx, text, longToast ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) { }
        });
    }
}
