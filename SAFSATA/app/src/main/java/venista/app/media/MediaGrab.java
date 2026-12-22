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
    private static String addressOf(View view) {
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
    private static String imageExtension(String url) {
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
        AlertDialog dialog = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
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
                    a.runOnUiThread(() -> target.setImageBitmap(frame));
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

    static void saveEntry(Activity a, UrlCatalog.Entry e) {
        if (e == null) {
            toast(a, R.string.ifl_story_none);
            return;
        }
        toast(a, R.string.ifl_story_downloading);
        new Thread(() -> {
            try {
                UrlDownloader.save(a.getApplicationContext(), e);
                toast(a, R.string.ifl_comment_saved);
            } catch (Throwable t) {
                Diag.fail("grab.error", t);
                toast(a, R.string.ifl_story_failed);
            }
        }, "IflGrab").start();
    }

    public static void toast(Activity a, int res) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(a.getApplicationContext(), Txt.s(res), Toast.LENGTH_SHORT).show());
    }
}
