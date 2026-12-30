package venista.app.media;

import android.util.Base64;

import venista.app.diag.Diag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * Remembers the media links Instagram requests while you use it.
 *
 * Every network request Instagram makes is built by one class (TigonRequestBuilder); the
 * "media_url_capture" patch passes each request address here. Only links to Instagram's media
 * servers are kept: photos, video tracks and audio, newest 300. Nothing is downloaded until you
 * tap an item in the Media saver, so this costs a few kilobytes of memory.
 */
public final class UrlCatalog {

    public enum Kind { IMAGE, VIDEO, AUDIO }

    public static final class Entry {
        public final Kind kind;
        /** Address with the byte-range parameters removed, so it downloads the whole file. */
        public final String url;
        public long time;
        /** True when the address was one chunk of an adaptive (DASH) stream. */
        public boolean chunked;
        public final String ext;
        public final long firstSeen;
        /** How many separate requests this exact address has had. The reel actually playing is
         *  fetched piece by piece as it plays, while one Instagram preloads ahead is asked for once. */
        public int hits = 1;

        /** A link known from elsewhere (an account's picture), to save it like a seen one. */
        public static Entry of(Kind kind, String url, String ext) {
            return new Entry(kind, url, System.currentTimeMillis(), false, ext);
        }

        Entry(Kind kind, String url, long time, boolean chunked, String ext) {
            this.kind = kind;
            this.url = url;
            this.time = time;
            this.firstSeen = time;
            this.chunked = chunked;
            this.ext = ext;
        }
    }

    private static final int MAX = 300;
    private static final java.util.regex.Pattern ASSET_PATTERN =
            java.util.regex.Pattern.compile("\"(?:XPV_ASSET_ID|ASSET_ID|VIDEO_ID)\"\\s*:\\s*\"?(\\d{5,})");
    private static final LinkedHashMap<String, Entry> ENTRIES = new LinkedHashMap<>();

    private UrlCatalog() {}

    /** Called for every request. Must be fast and must never throw. */
    public static void record(String url) {
        try {
            if (url == null || url.length() > 3000) return;
            boolean giphy = url.contains("giphy.com");
            if (!giphy && !url.contains("fbcdn.net") && !url.contains("cdninstagram.com")) return;
            int q = url.indexOf('?');
            String path = q < 0 ? url : url.substring(0, q);
            String query = q < 0 ? "" : url.substring(q + 1);
            int dot = path.lastIndexOf('.');
            if (dot < 0 || path.length() - dot > 6) return;
            String ext = path.substring(dot + 1).toLowerCase(Locale.US);

            Kind kind;
            switch (ext) {
                case "jpg": case "jpeg": case "png": case "webp": case "heic": case "gif":
                    kind = Kind.IMAGE;
                    if (!giphy && isSmallThumbnail(path, query)) return;
                    break;
                case "mp4":
                    kind = isAudioTrack(query) ? Kind.AUDIO : Kind.VIDEO;
                    break;
                case "m4a": case "aac": case "mp3": case "ogg": case "opus":
                    kind = Kind.AUDIO;
                    break;
                default:
                    return;
            }

            boolean chunked = false;
            StringBuilder cleaned = new StringBuilder(path);
            if (!query.isEmpty()) {
                boolean first = true;
                for (String part : query.split("&")) {
                    if (part.startsWith("bytestart=") || part.startsWith("byteend=")) { chunked = true; continue; }
                    cleaned.append(first ? '?' : '&').append(part);
                    first = false;
                }
            }
            Diag.hit("media.urls_seen");
            String key = path;
            synchronized (ENTRIES) {
                Entry old = ENTRIES.remove(key);
                Entry made = new Entry(kind, cleaned.toString(), System.currentTimeMillis(), chunked, ext);
                if (old != null) {
                    made.chunked = chunked || old.chunked;
                    made.hits = old.hits + 1;
                }
                ENTRIES.put(key, made);
                while (ENTRIES.size() > MAX) {
                    String eldest = ENTRIES.keySet().iterator().next();
                    ENTRIES.remove(eldest);
                }
            }
        } catch (Throwable ignored) {
            // never break Instagram's networking
        }
    }

    /**
     * Pictures and animated stickers (GIFs, also when served as video) fetched since a moment:
     * what the comments that were open showed. Newest first.
     */
    public static List<Entry> commentMedia(long since) {
        List<Entry> out = new ArrayList<>();
        synchronized (ENTRIES) {
            for (Entry e : ENTRIES.values()) {
                if (e.time < since) continue;
                boolean sticker = e.url.contains("giphy.com") || "gif".equals(e.ext);
                if (e.kind == Kind.IMAGE || (sticker && e.kind == Kind.VIDEO)) out.add(e);
            }
        }
        java.util.Collections.reverse(out);
        return out;
    }

    /** Newest first, optionally only one kind. */
    public static List<Entry> snapshot(Kind only) {
        List<Entry> out = new ArrayList<>();
        synchronized (ENTRIES) {
            for (Entry e : ENTRIES.values()) if (only == null || e.kind == only) out.add(e);
        }
        java.util.Collections.reverse(out);
        return out;
    }

    /**
     * Among the videos tagged with {@code kind} and touched in the last little while, the one
     * asked for the most times: the clip actually playing, not one Instagram is only prefetching.
     * Returns null when nothing stands out clearly enough to skip asking.
     */
    public static Entry busiest(String kind, long windowMs) {
        long now = System.currentTimeMillis();
        Entry best = null, second = null;
        synchronized (ENTRIES) {
            for (Entry e : ENTRIES.values()) {
                if (e.kind != Kind.VIDEO || now - e.time > windowMs) continue;
                if (kind != null && !kind.isEmpty() && !tagOf(e).contains(kind)) continue;
                if (best == null || e.hits > best.hits || (e.hits == best.hits && e.time > best.time)) {
                    second = best;
                    best = e;
                } else if (second == null || e.hits > second.hits) {
                    second = e;
                }
            }
        }
        if (best == null || best.hits < 2) return null;
        if (second != null && second.hits >= best.hits) return null; // a tie: let the person choose
        return best;
    }

    /**
     * The video being played right now: asked for again within the last few seconds, at least
     * three times in all, and clearly more recently than any other video. Null when unsure.
     */
    public static Entry playingNow(String kind, long withinMs) {
        long now = System.currentTimeMillis();
        Entry best = null, second = null;
        synchronized (ENTRIES) {
            for (Entry e : ENTRIES.values()) {
                if (e.kind != Kind.VIDEO || now - e.time > withinMs || e.hits < 3) continue;
                if (kind != null && !kind.isEmpty() && !tagOf(e).contains(kind)) continue;
                if (best == null || e.time > best.time) { second = best; best = e; }
                else if (second == null || e.time > second.time) second = e;
            }
        }
        if (best == null) return null;
        if (second != null && best.time - second.time < 1500) return null; // two playing at once
        return best;
    }

    private static String tagOf(Entry e) {
        return venista.app.media.PostButtons.tag(e.url);
    }

    /**
     * The sound of a video. Instagram serves a reel's picture and sound as two separate streams
     * that share the same asset id inside "efg" (xpv_asset_id), so that id is matched first; only
     * when it is missing is the sound fetched closest in time used. The old time-only match
     * often picked the sound of the next, preloaded reel or nothing at all: saved reels were silent.
     */
    public static Entry audioFor(Entry video) {
        String asset = assetOf(video.url);
        Entry best = null;
        long bestGap = 30_000;
        synchronized (ENTRIES) {
            if (asset != null) {
                for (Entry e : ENTRIES.values()) {
                    if (e.kind == Kind.AUDIO && asset.equals(assetOf(e.url)) && (best == null || e.time > best.time)) best = e;
                }
                if (best != null) {
                    venista.app.diag.Diag.note("grab.mux", "sound matched by asset id " + asset);
                    return best;
                }
            }
            for (Entry e : ENTRIES.values()) {
                if (e.kind != Kind.AUDIO || !e.chunked) continue;
                long gap = Math.abs(e.time - video.time);
                if (gap <= bestGap) { best = e; bestGap = gap; }
            }
        }
        venista.app.diag.Diag.note("grab.mux", "asset=" + asset + " sound by time=" + (best != null));
        return best;
    }

    /** The xpv_asset_id (or asset id) inside a stream's efg JSON, or null. */
    public static String assetOf(String url) {
        String json = PostButtons.tag(url);
        if (json.isEmpty()) return null;
        java.util.regex.Matcher m = ASSET_PATTERN.matcher(json);
        return m.find() ? m.group(1) : null;
    }

    /** Instagram's tiny avatars and previews are noise in the list. */
    private static boolean isSmallThumbnail(String path, String query) {
        String all = path + "?" + query;
        return all.contains("s150x150") || all.contains("s64x64") || all.contains("s96x96")
                || all.contains("s100x100") || all.contains("s110x110") || all.contains("s32x32");
    }

    /** Adaptive streams name their track kind inside the "efg" parameter (base64 JSON). */
    private static boolean isAudioTrack(String query) {
        int i = query.indexOf("efg=");
        if (i < 0) return false;
        int end = query.indexOf('&', i);
        String raw = end < 0 ? query.substring(i + 4) : query.substring(i + 4, end);
        try {
            raw = java.net.URLDecoder.decode(raw, "UTF-8");
            String json = new String(Base64.decode(raw, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP), "UTF-8");
            String lower = json.toLowerCase(Locale.US);
            return lower.contains("audio");
        } catch (Throwable t) {
            return false;
        }
    }
}
