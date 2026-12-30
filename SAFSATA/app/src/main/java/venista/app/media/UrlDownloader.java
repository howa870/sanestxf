package venista.app.media;

import venista.app.trace.Trace;
import venista.app.R;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

/** Downloads one catalog entry and files it in the gallery, music or movies folder. Call off the main thread. */
public final class UrlDownloader {

    public static final String DEFAULT_FOLDER = "INSTAVION";
    private static final String PREFS = "ifl_features";
    private static final String KEY_SAVE_FOLDER = "save_folder";
    private static final long MAX_BYTES = 600L * 1024 * 1024;
    private static final String AGENT = "Instagram 459.1.0.56.68 Android";

    private UrlDownloader() {}

    /** Returns the configured relative subfolder name (e.g. "SAFSATA" or "SAFSATA/Reels"). */
    public static String saveFolder(Context context) {
        if (context == null) return DEFAULT_FOLDER;
        try {
            String raw = context.getApplicationContext()
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_SAVE_FOLDER, DEFAULT_FOLDER);
            return sanitizeFolder(raw);
        } catch (Throwable ignored) {
            return DEFAULT_FOLDER;
        }
    }

    /** Persists a safe relative subfolder name under Pictures / Movies / Music. */
    public static String setSaveFolder(Context context, String raw) {
        String clean = sanitizeFolder(raw);
        if (context != null) {
            try {
                context.getApplicationContext()
                        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_SAVE_FOLDER, clean)
                        .apply();
            } catch (Throwable ignored) { }
        }
        return clean;
    }

    public static String sanitizeFolder(String raw) {
        if (raw == null) return DEFAULT_FOLDER;
        String[] parts = raw.trim().replace('\\', '/').split("/");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            String s = p.trim().replaceAll("[^\\p{L}\\p{N}_\\- ]", "");
            if (s.isEmpty() || ".".equals(s) || "..".equals(s)) continue;
            if (sb.length() > 0) sb.append('/');
            sb.append(s);
            if (sb.length() >= 48) break;
        }
        return sb.length() == 0 ? DEFAULT_FOLDER : sb.toString();
    }

    /** @return a readable place where the file was saved. */
    public static String save(Context context, UrlCatalog.Entry entry) throws IOException {
        return save(context, entry, null, 0L);
    }

    /** Downloads one entry with optional owner username and unix publish timestamp (seconds). */
    public static String save(Context context, UrlCatalog.Entry entry, String owner, long takenAt) throws IOException {
        String kindLabel = venista.app.ui.Txt.s(
                entry.kind == UrlCatalog.Kind.VIDEO ? R.string.ifl_dl_video : entry.kind == UrlCatalog.Kind.AUDIO ? R.string.ifl_dl_audio : R.string.ifl_dl_image);
        DownloadProgress.Job job = DownloadProgress.begin(context, kindLabel);
        String resolvedOwner = sanitizeOwner(owner);
        long resolvedTime = takenAt;
        try {
            if (resolvedOwner.isEmpty()) {
                resolvedOwner = sanitizeOwner(MediaIndex.ownerForStream(entry.url));
            }
            if (resolvedTime <= 0L) {
                resolvedTime = MediaIndex.takenAtForStream(entry.url);
            }
        } catch (Throwable ignored) { }
        DownloadProgress.source(entry.url);
        DownloadProgress.meta(resolvedOwner.isEmpty() ? null : resolvedOwner, entry.ext, resolvedTime, entry.kind.name());
        try {
            String r = saveInner(context, entry, resolvedOwner, resolvedTime);
            DownloadProgress.end(job, true, null);
            return r;
        } catch (IOException | RuntimeException e) {
            DownloadProgress.end(job, false, e.getMessage());
            throw e;
        }
    }

    private static String sanitizeOwner(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("@")) s = s.substring(1);
        s = s.replaceAll("[^A-Za-z0-9._]", "");
        if (s.length() > 30) s = s.substring(0, 30);
        return s;
    }

    private static String buildBaseName(Context app, String owner, long takenAt, String stamp) {
        boolean smart = venista.app.features.Features.get(app, venista.app.features.Features.DL_SMART_NAME);
        if (!smart) return "INSTAVION_" + stamp;
        Date when = takenAt > 0L ? new Date(takenAt * 1000L) : new Date();
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(when);
        String suffix = stamp.length() >= 8 ? stamp.substring(stamp.length() - 8) : stamp;
        if (owner != null && !owner.isEmpty()) {
            return owner + "_" + ts + "_" + suffix;
        }
        return "INSTAVION_" + ts + "_" + suffix;
    }

    private static String targetFolder(Context app, String owner) {
        String base = saveFolder(app);
        if (!venista.app.features.FeatureVisibility.DL_BY_ACCOUNT_ENABLED) return base;
        if (venista.app.features.Features.get(app, venista.app.features.Features.DL_BY_ACCOUNT)
                && owner != null && !owner.isEmpty()) {
            return sanitizeFolder(base + "/" + owner);
        }
        return base;
    }

    private static String saveInner(Context context, UrlCatalog.Entry entry, String owner, long takenAt) throws IOException {
        Context app = context.getApplicationContext();
        File cache = new File(app.getCacheDir(), "ifl_dl");
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IOException("No cache folder");
        String stamp = uniqueStamp(); // Keep cache files and gallery names distinct across concurrent downloads.
        String baseName = buildBaseName(app, owner, takenAt, stamp);
        String folder = targetFolder(app, owner);
        File main = new File(cache, "m_" + stamp + "." + entry.ext);
        File audio = null;
        File muxed = null;
        try {
            fetch(entry.url, main);
            switch (entry.kind) {
                case IMAGE:
                    return publish(app, main, baseName + "." + entry.ext, mime(entry.ext, "image"), "Pictures", MediaStore.Images.Media.EXTERNAL_CONTENT_URI, folder);
                case AUDIO:
                    return publishAudio(app, main, stamp, entry.ext, baseName, folder);
                default:
                    break;
            }
            // video: a track with no picture is really audio; a picture-only chunk needs its sound
            if (!hasTrack(main, "video/")) return publishAudio(app, main, stamp, "m4a", baseName, folder);
            if (!hasTrack(main, "audio/")) {
                grab("video without sound: " + main.length() + " bytes, " + describe(main));
                // first choice: Instagram's own ready-made MP4 of this video (picture and sound
                // together, H.264 that every player plays); joining the streams comes second
                MediaIndex.Video first = MediaIndex.forStream(entry.url);
                if (first != null && first.full != null) {
                    File whole = new File(cache, "f_" + stamp + ".mp4");
                    try {
                        fetch(first.full, whole);
                        float lvl = hasTrack(whole, "audio/") ? loudness(whole) : 0f;
                        grab("ready-made file: " + describe(whole) + ", sound level " + lvl);
                        if (lvl != 0f) {
                            return publish(app, whole, baseName + ".mp4", "video/mp4", "Movies", MediaStore.Video.Media.EXTERNAL_CONTENT_URI, folder);
                        }
                    } catch (IOException e) {
                        grab("ready-made file failed: " + e);
                    } finally {
                        whole.delete();
                    }
                }
                UrlCatalog.Entry sound = UrlCatalog.audioFor(entry);
                MediaIndex.Video known = null;
                String soundUrl = sound != null ? sound.url : null;
                if (soundUrl == null) {
                    // the sound was never played: take its address from Instagram's description
                    known = MediaIndex.forStream(entry.url);
                    if (known != null) soundUrl = known.sound;
                }
                if (soundUrl != null) {
                    audio = new File(cache, "a_" + stamp + ".m4a");
                    try {
                        fetch(soundUrl, audio);
                        muxed = new File(cache, "x_" + stamp + ".mp4");
                        grab("sound file: " + audio.length() + " bytes, " + describe(audio));
                        // Instagram's sound is xHE-AAC (USAC): the phone's own decoder plays it inside
                        // Instagram, but galleries, players and apps the video is shared to stay
                        // silent. It is turned into plain AAC-LC, which everything plays.
                        File plain = new File(cache, "l_" + stamp + ".m4a");
                        try {
                            long t0 = android.os.SystemClock.uptimeMillis();
                            toAacLc(audio, plain);
                            grab("sound made plain AAC-LC in " + (android.os.SystemClock.uptimeMillis() - t0) + " ms: " + describe(plain));
                            audio.delete();
                            audio = plain;
                        } catch (Throwable e) {
                            plain.delete();
                            grab("sound kept as it was (plain AAC failed: " + e + ")");
                        }
                        mux(main, audio, muxed);
                        float level = loudness(muxed);
                        venista.app.diag.Diag.note("grab.mux", "picture + sound joined, " + muxed.length() + " bytes, sound level " + level);
                        grab("joined: " + describe(muxed) + ", sound level " + level);
                        if (level <= 0f) { // no sound came out: use Instagram's ready-made file instead
                            muxed.delete();
                            muxed = null;
                        }
                    } catch (IOException | RuntimeException e) {
                        venista.app.diag.Diag.note("grab.mux", "join failed: " + e);
                        muxed = null; // fall back to the picture-only file
                    }
                } else {
                    venista.app.diag.Diag.note("grab.mux", "no sound stream found for this video");
                }
            }
            if (muxed == null && !hasTrack(main, "audio/")) {
                // Instagram's own MP4 of this video carries picture and sound together
                MediaIndex.Video v = MediaIndex.forStream(entry.url);
                String full = v == null ? null : v.full;
                grab("ready-made file with sound: " + (full != null));
                if (full != null) {
                    File whole = new File(cache, "f_" + stamp + ".mp4");
                    try {
                        fetch(full, whole);
                        if (hasTrack(whole, "audio/")) {
                            muxed = whole;
                            venista.app.diag.Diag.note("grab.mux", "saved Instagram's file with sound, " + describe(whole));
                        } else whole.delete();
                    } catch (IOException e) {
                        whole.delete();
                        grab("ready-made file failed: " + e);
                    }
                }
            }
            File out = muxed != null ? muxed : main;
            // AV1 / VP9 pictures: galleries and WhatsApp on many phones cannot play them
            if (venista.app.features.Features.get(app, venista.app.features.Features.CONVERT_H264) && needsH264(out)) {
                File h = new File(cache, "h_" + stamp + ".mp4");
                long t0 = android.os.SystemClock.uptimeMillis();
                DownloadProgress.note("converting the picture to H.264…");
                try {
                    toH264(out, h);
                    grab("picture converted to H.264 in " + (android.os.SystemClock.uptimeMillis() - t0) + " ms: " + describe(h));
                    if (muxed != null && muxed != main) muxed.delete();
                    muxed = h;
                    out = h;
                } catch (Throwable t) {
                    h.delete();
                    grab("H.264 conversion failed, original kept: " + t);
                }
            }
            grab("saving " + (out == main ? "picture only" : "with sound") + ": " + describe(out));
            return publish(app, out, baseName + ".mp4", "video/mp4", "Movies", MediaStore.Video.Media.EXTERNAL_CONTENT_URI, folder);
        } finally {
            main.delete();
            if (audio != null) audio.delete();
            if (muxed != null) muxed.delete();
        }
    }

    /** Saves a picture taken from the screen (the post that is being shown) to the gallery. */
    public static String saveBitmap(Context context, android.graphics.Bitmap bitmap) throws IOException {
        Context app = context.getApplicationContext();
        DownloadProgress.Job job = DownloadProgress.begin(app, venista.app.ui.Txt.s(R.string.ifl_dl_image));
        File cache = new File(app.getCacheDir(), "ifl_dl");
        if (!cache.isDirectory() && !cache.mkdirs()) {
            DownloadProgress.end(job, false, "No cache folder");
            throw new IOException("No cache folder");
        }
        String stamp = uniqueStamp(); // Avoid overwriting screenshots saved at the same time.
        File f = new File(cache, "s_" + stamp + ".jpg");
        try {
            try (FileOutputStream out = new FileOutputStream(f)) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 96, out);
            }
            String saved = publish(app, f, "INSTAVION_" + stamp + ".jpg", "image/jpeg", "Pictures", MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            DownloadProgress.end(job, true, null);
            return saved;
        } catch (IOException | RuntimeException e) {
            DownloadProgress.end(job, false, e.getMessage());
            throw e;
        } finally {
            f.delete();
        }
    }

    public static String savePng(Context context, android.graphics.Bitmap bitmap) throws IOException {
        Context app = context.getApplicationContext();
        DownloadProgress.Job job = DownloadProgress.begin(app, venista.app.ui.Txt.s(R.string.ifl_dl_image));
        File cache = new File(app.getCacheDir(), "ifl_dl");
        if (!cache.isDirectory() && !cache.mkdirs()) {
            DownloadProgress.end(job, false, "No cache folder");
            throw new IOException("No cache folder");
        }
        String stamp = uniqueStamp(); // Avoid overwriting PNG exports saved at the same time.
        File f = new File(cache, "s_" + stamp + ".png");
        try {
            try (FileOutputStream out = new FileOutputStream(f)) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            }
            String saved = publish(app, f, "INSTAVION_" + stamp + ".png", "image/png", "Pictures", MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            DownloadProgress.end(job, true, null);
            return saved;
        } catch (IOException | RuntimeException e) {
            DownloadProgress.end(job, false, e.getMessage());
            throw e;
        } finally {
            f.delete();
        }
    }

    private static String publishAudio(Context app, File file, String stamp, String ext, String baseName, String folder) throws IOException {
        String e = ext.equals("mp4") ? "m4a" : ext;
        if (e.equals("m4a")) {
            // xHE-AAC from Instagram plays nowhere else: made plain AAC-LC first
            File plain = new File(file.getParentFile(), "p_" + stamp + ".m4a");
            try {
                toAacLc(file, plain);
                grab("sound saved as plain AAC-LC: " + describe(plain));
                try {
                    return publish(app, plain, baseName + ".m4a", "audio/mp4", "Music", MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, folder);
                } finally {
                    plain.delete();
                }
            } catch (Throwable t) {
                plain.delete();
                grab("sound kept as it was: " + t);
            }
        }
        return publish(app, file, baseName + "." + e, e.equals("ogg") || e.equals("opus") ? "audio/ogg" : "audio/mp4", "Music",
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, folder);
    }

    private static String mime(String ext, String group) {
        if (ext.equals("jpg")) return "image/jpeg";
        return group + "/" + ext;
    }

    /** Creates readable, collision-resistant identifiers for cache and gallery files. */
    private static String uniqueStamp() {
        String time = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        return time + "_" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static void fetch(String address, File dest) throws IOException {
        DownloadProgress.source(address);
        DownloadProgress.note("fetch " + address.substring(0, Math.min(address.length(), 120)) + (address.length() > 120 ? "…" : ""));
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", AGENT);
        try {
            int code = c.getResponseCode();
            if (code != 200 && code != 206) throw new IOException("HTTP " + code);
            long total = 0;
            long size = c.getContentLengthLong();
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new IOException("File too large");
                    out.write(buf, 0, n);
                    DownloadProgress.step(total, size);
                }
            }
            if (total == 0) throw new IOException("Empty file");
        } finally {
            c.disconnect();
        }
    }

    private static boolean hasTrack(File f, String prefix) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                String m = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith(prefix)) return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        } finally {
            x.release();
        }
    }

    /**
     * Decodes a sound file and encodes it again as stereo AAC-LC in an m4a, with times from zero.
     */
    static void toAacLc(File in, File out) throws IOException {
        MediaExtractor x = new MediaExtractor();
        MediaCodec dec = null, enc = null;
        MediaMuxer mm = null;
        boolean started = false;
        try {
            x.setDataSource(in.getAbsolutePath());
            int track = firstTrack(x, "audio/");
            if (track < 0) throw new IOException("no sound track");
            MediaFormat inFmt = x.getTrackFormat(track);
            x.selectTrack(track);
            dec = MediaCodec.createDecoderByType(inFmt.getString(MediaFormat.KEY_MIME));
            dec.configure(inFmt, null, null, 0);
            dec.start();
            int rate = inFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? inFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int ch = inFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
            mm = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            MediaCodec.BufferInfo di = new MediaCodec.BufferInfo(), ei = new MediaCodec.BufferInfo();
            boolean inDone = false, decDone = false, encDone = false;
            int muxTrack = -1;
            long frames = 0; // PCM frames given to the encoder
            byte[] pending = null;
            int pendingPos = 0;
            long guard = 0;
            while (!encDone && guard++ < 2_000_000) {
                if (!inDone) {
                    int ib = dec.dequeueInputBuffer(2000);
                    if (ib >= 0) {
                        java.nio.ByteBuffer b = dec.getInputBuffer(ib);
                        int n = b == null ? -1 : x.readSampleData(b, 0);
                        if (n < 0) { dec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { dec.queueInputBuffer(ib, 0, n, Math.max(0, x.getSampleTime()), 0); x.advance(); }
                    }
                }
                // decoded PCM waiting to go into the encoder
                if (pending == null && !decDone) {
                    int ob = dec.dequeueOutputBuffer(di, 2000);
                    if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat f = dec.getOutputFormat();
                        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        if (f.containsKey("pcm-encoding") && f.getInteger("pcm-encoding") != 2)
                            throw new IOException("decoder gives pcm encoding " + f.getInteger("pcm-encoding"));
                    } else if (ob >= 0) {
                        java.nio.ByteBuffer o = dec.getOutputBuffer(ob);
                        if (o != null && di.size > 0) {
                            pending = new byte[di.size];
                            o.position(di.offset);
                            o.get(pending, 0, di.size);
                            pendingPos = 0;
                        }
                        if ((di.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) decDone = true;
                        dec.releaseOutputBuffer(ob, false);
                    }
                }
                if (enc == null && (pending != null || decDone)) {
                    MediaFormat ef = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, ch);
                    ef.setInteger(MediaFormat.KEY_AAC_PROFILE, android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                    ef.setInteger(MediaFormat.KEY_BIT_RATE, ch >= 2 ? 192_000 : 128_000);
                    ef.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 << 16);
                    enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                    enc.configure(ef, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                    enc.start();
                }
                if (enc != null && (pending != null || decDone)) {
                    int ib = enc.dequeueInputBuffer(2000);
                    if (ib >= 0) {
                        java.nio.ByteBuffer b = enc.getInputBuffer(ib);
                        long pts = frames * 1_000_000L / rate;
                        if (pending == null) {
                            enc.queueInputBuffer(ib, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        } else {
                            b.clear();
                            int frameBytes = 2 * ch;
                            int n = Math.min(b.remaining(), pending.length - pendingPos);
                            n -= n % frameBytes;
                            if (n <= 0) n = Math.min(b.remaining(), pending.length - pendingPos);
                            b.put(pending, pendingPos, n);
                            pendingPos += n;
                            frames += n / frameBytes;
                            enc.queueInputBuffer(ib, 0, n, pts, 0);
                            if (pendingPos >= pending.length) pending = null;
                        }
                    }
                }
                if (enc != null) {
                    int ob = enc.dequeueOutputBuffer(ei, 2000);
                    if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        muxTrack = mm.addTrack(enc.getOutputFormat());
                        mm.start();
                        started = true;
                    } else if (ob >= 0) {
                        java.nio.ByteBuffer o = enc.getOutputBuffer(ob);
                        if ((ei.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && ei.size > 0 && started && o != null) {
                            o.position(ei.offset);
                            o.limit(ei.offset + ei.size);
                            mm.writeSampleData(muxTrack, o, ei);
                        }
                        if ((ei.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encDone = true;
                        enc.releaseOutputBuffer(ob, false);
                    }
                }
            }
            if (!started || frames == 0) throw new IOException("nothing encoded");
        } finally {
            try { if (mm != null && started) mm.stop(); } catch (Throwable ignored) { }
            try { if (mm != null) mm.release(); } catch (Throwable ignored) { }
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable ignored) { }
            try { if (enc != null) { enc.stop(); enc.release(); } } catch (Throwable ignored) { }
            x.release();
        }
    }

    private static boolean needsH264(File f) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            int t = firstTrack(x, "video/");
            if (t < 0) return false;
            String m = x.getTrackFormat(t).getString(MediaFormat.KEY_MIME);
            return m != null && !m.equals(MediaFormat.MIMETYPE_VIDEO_AVC);
        } catch (Throwable e) {
            return false;
        } finally {
            x.release();
        }
    }

    /**
     * Re-encodes the picture of a video as H.264 (the decoder draws straight into the encoder's
     * surface, so it runs on the phone's video hardware) and copies the sound track over as it is.
     */
    static void toH264(File in, File out) throws IOException {
        MediaExtractor vx = new MediaExtractor(), ax = new MediaExtractor();
        MediaCodec dec = null, enc = null;
        MediaMuxer mm = null;
        android.view.Surface surface = null;
        boolean started = false;
        try {
            vx.setDataSource(in.getAbsolutePath());
            ax.setDataSource(in.getAbsolutePath());
            int vt = firstTrack(vx, "video/"), at = firstTrack(ax, "audio/");
            if (vt < 0) throw new IOException("no picture");
            MediaFormat vf = vx.getTrackFormat(vt);
            vx.selectTrack(vt);
            int w = vf.getInteger(MediaFormat.KEY_WIDTH), h = vf.getInteger(MediaFormat.KEY_HEIGHT);
            int fps = vf.containsKey(MediaFormat.KEY_FRAME_RATE) ? vf.getInteger(MediaFormat.KEY_FRAME_RATE) : 30;
            MediaFormat ef = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
            ef.setInteger(MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            ef.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(2_000_000, w * h * 5));
            ef.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            ef.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            enc.configure(ef, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface = enc.createInputSurface();
            enc.start();
            dec = MediaCodec.createDecoderByType(vf.getString(MediaFormat.KEY_MIME));
            dec.configure(vf, surface, null, 0);
            dec.start();
            mm = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            if (vf.containsKey(MediaFormat.KEY_ROTATION)) mm.setOrientationHint(vf.getInteger(MediaFormat.KEY_ROTATION));
            int audioOut = -1;
            MediaFormat af = null;
            if (at >= 0) { ax.selectTrack(at); af = ax.getTrackFormat(at); }
            MediaCodec.BufferInfo di = new MediaCodec.BufferInfo(), ei = new MediaCodec.BufferInfo();
            boolean inDone = false, decDone = false, encDone = false;
            int videoOut = -1;
            long guard = 0;
            java.util.ArrayList<Object[]> early = new java.util.ArrayList<>();
            while (!encDone && guard++ < 5_000_000) {
                if (!inDone) {
                    int ib = dec.dequeueInputBuffer(2000);
                    if (ib >= 0) {
                        ByteBuffer b = dec.getInputBuffer(ib);
                        int n = b == null ? -1 : vx.readSampleData(b, 0);
                        if (n < 0) { dec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { dec.queueInputBuffer(ib, 0, n, vx.getSampleTime(), 0); vx.advance(); }
                    }
                }
                if (!decDone) {
                    int ob = dec.dequeueOutputBuffer(di, 2000);
                    if (ob >= 0) {
                        boolean eos = (di.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        dec.releaseOutputBuffer(ob, di.size > 0); // drawn into the encoder
                        if (eos) { enc.signalEndOfInputStream(); decDone = true; }
                    }
                }
                int ob = enc.dequeueOutputBuffer(ei, 2000);
                if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    videoOut = mm.addTrack(enc.getOutputFormat());
                    if (af != null) audioOut = mm.addTrack(af);
                    mm.start();
                    started = true;
                } else if (ob >= 0) {
                    ByteBuffer o = enc.getOutputBuffer(ob);
                    if ((ei.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && ei.size > 0 && o != null && started) {
                        o.position(ei.offset);
                        o.limit(ei.offset + ei.size);
                        mm.writeSampleData(videoOut, o, ei);
                    }
                    if ((ei.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encDone = true;
                    enc.releaseOutputBuffer(ob, false);
                }
            }
            if (!started) throw new IOException("encoder gave nothing");
            if (audioOut >= 0) copy(ax, mm, audioOut);
        } finally {
            try { if (mm != null && started) mm.stop(); } catch (Throwable ignored) { }
            try { if (mm != null) mm.release(); } catch (Throwable ignored) { }
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable ignored) { }
            try { if (enc != null) { enc.stop(); enc.release(); } } catch (Throwable ignored) { }
            if (surface != null) surface.release();
            vx.release();
            ax.release();
        }
    }

    /** Puts the first video track of one file and the first audio track of another into one mp4. */
    private static void mux(File video, File audio, File out) throws IOException {
        MediaExtractor vx = new MediaExtractor();
        MediaExtractor ax = new MediaExtractor();
        MediaMuxer mm = null;
        boolean started = false;
        try {
            vx.setDataSource(video.getAbsolutePath());
            ax.setDataSource(audio.getAbsolutePath());
            int vt = firstTrack(vx, "video/");
            int at = firstTrack(ax, "audio/");
            if (vt < 0 || at < 0) throw new IOException("Missing track");
            vx.selectTrack(vt);
            ax.selectTrack(at);
            mm = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int vo = mm.addTrack(vx.getTrackFormat(vt));
            int ao = mm.addTrack(ax.getTrackFormat(at));
            mm.start();
            started = true;
            interleave(vx, ax, mm, vo, ao);
        } finally {
            try { if (mm != null && started) mm.stop(); } catch (Throwable ignored) { }
            try { if (mm != null) mm.release(); } catch (Throwable ignored) { }
            vx.release();
            ax.release();
        }
    }

    private static int firstTrack(MediaExtractor x, String prefix) {
        for (int i = 0; i < x.getTrackCount(); i++) {
            String m = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith(prefix)) return i;
        }
        return -1;
    }

    /**
     * Writes picture and sound side by side in time order, each moved to start at zero. Instagram's
     * DASH streams carry the times of the whole broadcast: the sound could start long after the
     * picture had ended, so players showed a silent video although the sound was in the file.
     */
    private static void interleave(MediaExtractor vx, MediaExtractor ax, MediaMuxer mm, int vo, int ao) {
        ByteBuffer buf = ByteBuffer.allocate(2 * 1024 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long v0 = vx.getSampleTime(), a0 = ax.getSampleTime();
        boolean vDone = v0 < 0, aDone = a0 < 0;
        long vLast = -1, aLast = -1;
        int vN = 0, aN = 0;
        while (!vDone || !aDone) {
            long vt = vDone ? Long.MAX_VALUE : vx.getSampleTime() - v0;
            long at = aDone ? Long.MAX_VALUE : ax.getSampleTime() - a0;
            boolean video = vt <= at;
            MediaExtractor x = video ? vx : ax;
            buf.clear();
            int n = x.readSampleData(buf, 0);
            if (n < 0) {
                if (video) vDone = true; else aDone = true;
                continue;
            }
            long t = Math.max(0, video ? vt : at);
            // times must keep growing inside a track
            if (video) { if (t <= vLast) t = vLast + 1; vLast = t; vN++; }
            else { if (t <= aLast) t = aLast + 1; aLast = t; aN++; }
            info.offset = 0;
            info.size = n;
            info.presentationTimeUs = t;
            info.flags = (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            mm.writeSampleData(video ? vo : ao, buf, info);
            if (!x.advance()) { if (video) vDone = true; else aDone = true; }
        }
        venista.app.diag.Diag.note("grab.mux_tracks", "video " + vN + " samples from " + v0 + "us, sound " + aN
                + " samples from " + a0 + "us, lengths " + vLast / 1000 + "/" + aLast / 1000 + " ms");
        if (aN == 0) throw new IllegalStateException("sound stream had no samples");
    }

    /** Tracks of a media file: mime, size, length, rate. For the trace. */
    static String describe(File f) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < x.getTrackCount(); i++) {
                MediaFormat m = x.getTrackFormat(i);
                if (i > 0) sb.append("; ");
                sb.append(m.getString(MediaFormat.KEY_MIME));
                if (m.containsKey(MediaFormat.KEY_WIDTH)) sb.append(' ').append(m.getInteger(MediaFormat.KEY_WIDTH)).append('x').append(m.getInteger(MediaFormat.KEY_HEIGHT));
                if (m.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sb.append(' ').append(m.getInteger(MediaFormat.KEY_SAMPLE_RATE)).append("Hz");
                if (m.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) sb.append(" ch").append(m.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                if (m.containsKey(MediaFormat.KEY_DURATION)) sb.append(' ').append(m.getLong(MediaFormat.KEY_DURATION) / 1000).append("ms");
                sb.append(m.containsKey("csd-0") ? " csd" : " no-csd");
            }
            return sb.append(']').toString();
        } catch (Throwable t) {
            return "[unreadable: " + t.getClass().getSimpleName() + "]";
        } finally {
            x.release();
        }
    }

    /**
     * How loud the first seconds of a file's sound are (0 = silent or no sound, else peak 0..1):
     * decodes them to be sure the saved video really plays sound.
     */
    static float loudness(File f) {
        MediaExtractor x = new MediaExtractor();
        MediaCodec dec = null;
        try {
            x.setDataSource(f.getAbsolutePath());
            int track = -1;
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; break; }
            }
            if (track < 0) return 0f;
            MediaFormat fmt = x.getTrackFormat(track);
            x.selectTrack(track);
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int peak = 0;
            long until = 4_000_000; // first 4 s
            boolean inDone = false;
            for (int guard = 0; guard < 2000; guard++) {
                if (!inDone) {
                    int in = dec.dequeueInputBuffer(5000);
                    if (in >= 0) {
                        ByteBuffer b = dec.getInputBuffer(in);
                        int n = b == null ? -1 : x.readSampleData(b, 0);
                        if (n < 0 || x.getSampleTime() > until) {
                            dec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(in, 0, n, x.getSampleTime(), 0);
                            x.advance();
                        }
                    }
                }
                int out = dec.dequeueOutputBuffer(info, 5000);
                if (out >= 0) {
                    ByteBuffer o = dec.getOutputBuffer(out);
                    if (o != null && info.size > 0) {
                        o.position(info.offset);
                        o.limit(info.offset + info.size);
                        java.nio.ShortBuffer sb = o.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                        while (sb.hasRemaining()) peak = Math.max(peak, Math.abs((int) sb.get()));
                    }
                    dec.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            return peak / 32768f;
        } catch (Throwable t) {
            grab("sound check failed: " + t);
            return -1f; // unknown: keep the joined file
        } finally {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Throwable ignored) { }
            x.release();
        }
    }

    /** A download step: on the timeline and in the downloads log. */
    private static void grab(String line) {
        Trace.event("GRAB", line);
        DownloadProgress.note(line);
    }

    private static void copy(MediaExtractor x, MediaMuxer mm, int track) {
        ByteBuffer buf = ByteBuffer.allocate(1024 * 1024);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            buf.clear();
            int n = x.readSampleData(buf, 0);
            if (n < 0) break;
            info.offset = 0;
            info.size = n;
            info.presentationTimeUs = x.getSampleTime();
            info.flags = (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
            mm.writeSampleData(track, buf, info);
            x.advance();
        }
    }

    private static String publish(Context app, File file, String name, String mime, String root, Uri collection) throws IOException {
        return publish(app, file, name, mime, root, collection, saveFolder(app));
    }

    private static String publish(Context app, File file, String name, String mime, String root, Uri collection, String folder) throws IOException {
        if (folder == null || folder.trim().isEmpty()) folder = saveFolder(app);
        DownloadProgress.note("publishing as " + root + "/" + folder + "/" + name + " (" + file.length() + " bytes, " + mime + ")");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver r = app.getContentResolver();
            String rel = root + "/" + folder;
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = r.insert(collection, v);
            if (uri == null) throw new IOException("The gallery refused the file");
            try {
                // Make the item visible only after every byte has been copied successfully.
                try (InputStream in = new FileInputStream(file); OutputStream out = r.openOutputStream(uri)) {
                    if (out == null) throw new IOException("Cannot open the destination");
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
                if (r.update(uri, ready, null, null) != 1) throw new IOException("Could not publish the saved file");
            } catch (IOException | RuntimeException e) {
                // Remove failed pending rows instead of leaving invisible files in the media database.
                try { r.delete(uri, null, null); } catch (Throwable ignored) { }
                throw e;
            }
            DownloadProgress.saved(rel + "/" + name, file.length(), uri.toString());
            return rel + "/" + name;
        }
        String type = root.equals("Pictures") ? Environment.DIRECTORY_PICTURES
                : root.equals("Movies") ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_MUSIC;
        File dir = new File(Environment.getExternalStoragePublicDirectory(type), folder);
        boolean publicOk = (dir.isDirectory() || dir.mkdirs()) && dir.canWrite();
        if (!publicOk) {
            File priv = app.getExternalFilesDir(type);
            dir = priv == null ? null : new File(priv, folder);
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
        }
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) throw new IOException("No external storage");
        File dest = new File(dir, name);
        try (InputStream in = new FileInputStream(file); OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (publicOk) {
            try {
                android.media.MediaScannerConnection.scanFile(
                        app,
                        new String[]{dest.getAbsolutePath()},
                        new String[]{mime},
                        null
                );
            } catch (Throwable ignored) { }
        }
        DownloadProgress.saved(dest.getAbsolutePath(), file.length());
        return dest.getAbsolutePath();
    }
}
