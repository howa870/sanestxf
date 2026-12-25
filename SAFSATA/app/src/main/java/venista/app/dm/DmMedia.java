package venista.app.dm;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import venista.app.features.Features;
import venista.app.trace.Trace;

/**
 * Keeps a copy of the pictures, videos and voice notes of recent chat messages, fetched from the
 * address Instagram already has for them, so that when a message is unsent (or vanishes in vanish
 * mode) its media is not lost: it goes to the gallery (Venista/Deleted) and the chat's trash bin
 * says so. Copies older than a week are removed.
 */
public final class DmMedia {
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static final Pattern URL = Pattern.compile("https?:(?:\\\\/|/){2}[^\"\\s]+?\\.(mp4|m4a|aac|jpg|jpeg|webp|heic)[^\"\\s]*");
    private static final long MAX_BYTES = 40L * 1024 * 1024;
    private static long prunedAt;

    private DmMedia() {}

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "ifl_dm_media");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    private static String safe(String id) {
        return id.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    /** The saved copy of a message's media, or null. */
    public static File cached(Context c, String id) {
        if (id == null) return null;
        File[] fs = dir(c).listFiles((d, n) -> n.startsWith(safe(id) + "."));
        return fs == null || fs.length == 0 ? null : fs[0];
    }

    /** Called for every newly seen message: keeps its media when it is recent. */
    static void remember(Context c, String id, String json, long tsMicros) {
        if (json == null || id == null || !Features.get(c, Features.DM_MEDIA_SAVE)) return;
        long ms = tsMicros > 100_000_000_000_000L ? tsMicros / 1000 : tsMicros;
        if (System.currentTimeMillis() - ms > 3 * 86_400_000L) return; // only recent ones
        String best = null, bestExt = null;
        Matcher m = URL.matcher(json);
        while (m.find()) {
            String ext = m.group(1).toLowerCase();
            String u = m.group().replace("\\/", "/").replace("\\u0026", "&");
            // the video or the voice note itself before its preview picture
            if (best == null || (!isMovie(bestExt) && isMovie(ext))) { best = u; bestExt = ext; }
        }
        if (best == null || cached(c, id) != null) return;
        final String url = best, ext = bestExt.equals("jpeg") ? "jpg" : bestExt;
        final Context app = c.getApplicationContext();
        POOL.execute(() -> fetch(app, id, url, ext));
    }

    private static boolean isMovie(String ext) {
        return "mp4".equals(ext) || "m4a".equals(ext) || "aac".equals(ext);
    }

    private static void fetch(Context c, String id, String url, String ext) {
        File tmp = new File(dir(c), safe(id) + ".part"), out = new File(dir(c), safe(id) + "." + ext);
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            long total = 0;
            try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new IllegalStateException("larger than 40 MB");
                    o.write(buf, 0, n);
                }
            } finally {
                h.disconnect();
            }
            if (!tmp.renameTo(out)) throw new IllegalStateException("rename failed");
            Trace.step("dm.media", "kept a copy of a message's " + ext + " (" + total / 1024 + " KB)");
        } catch (Throwable t) {
            tmp.delete();
            Trace.step("dm.media", "could not keep a message's media: " + t.getClass().getSimpleName());
        }
        prune(c);
    }

    /** A deleted message's media into the gallery (Venista/Deleted); returns where, or null. */
    static String publishDeleted(Context c, String id) {
        File f = cached(c, id);
        if (f == null || Build.VERSION.SDK_INT < 29) return null;
        try {
            String name = f.getName();
            String ext = name.substring(name.lastIndexOf('.') + 1);
            boolean video = ext.equals("mp4"), audio = ext.equals("m4a") || ext.equals("aac");
            String root = video ? "Movies" : audio ? "Music" : "Pictures";
            Uri col = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : audio ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, "INSTAVION_deleted_" + name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, video ? "video/mp4" : audio ? "audio/mp4" : ext.equals("webp") ? "image/webp" : ext.equals("heic") ? "image/heic" : "image/jpeg");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, root + "/INSTAVION/Deleted");
            Uri uri = c.getContentResolver().insert(col, v);
            try (OutputStream o = c.getContentResolver().openOutputStream(uri); InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            }
            Trace.step("dm.media", "deleted message's media saved to " + root + "/INSTAVION/Deleted");
            return root + "/INSTAVION/Deleted/INSTAVION_deleted_" + name;
        } catch (Throwable t) {
            Trace.step("dm.media", "saving deleted media failed: " + t);
            return null;
        }
    }

    private static void prune(Context c) {
        long now = System.currentTimeMillis();
        if (now - prunedAt < 3_600_000L) return;
        prunedAt = now;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) if (now - f.lastModified() > 7 * 86_400_000L) f.delete();
    }
}
