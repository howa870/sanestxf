package venista.app.media;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import venista.app.diag.Diag;
import venista.app.trace.Trace;

/**
 * Instagram's own description of recent videos. Media objects are remembered as they are made
 * (story_mentions patch) and read only when needed, once Instagram has filled them in: the DASH
 * manifest names the picture and sound streams of a video, and the ready-made MP4 versions carry
 * both together. So a reel can be saved with its sound even when the sound was never played.
 */
public final class MediaIndex {
    private static final Map<Class<?>, Field[]> FIELDS = new ConcurrentHashMap<>();
    private static final Pattern BASE_URL = Pattern.compile("<BaseURL[^>]*>([^<]+)</BaseURL>");
    private static final int KEEP = 4000;
    /** Weak: Instagram keeps the media it still shows; we never keep anything alive. */
    private static final ArrayDeque<java.lang.ref.WeakReference<Object>> RECENT = new ArrayDeque<>();
    /** file name of every stream seen in a manifest -> what we learned (strings only). */
    private static final Map<String, Video> BY_FILE = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, Video>(512, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Video> e) { return size() > 20000; }
            });
    private static final java.util.Set<Object> INDEXED = java.util.Collections.synchronizedSet(
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<Object, Boolean>()));
    private static volatile boolean indexerOn;

    private MediaIndex() {}

    /** Called for every new media object: only remembered. */
    static void onMedia(Object media) {
        synchronized (RECENT) {
            RECENT.addFirst(new java.lang.ref.WeakReference<>(media));
            while (RECENT.size() > KEEP) RECENT.removeLast();
        }
        if (!indexerOn) startIndexer();
    }

    static List<Object> live() {
        List<Object> out = new ArrayList<>();
        synchronized (RECENT) {
            Iterator<java.lang.ref.WeakReference<Object>> it = RECENT.iterator();
            while (it.hasNext()) {
                Object o = it.next().get();
                if (o == null) it.remove(); else out.add(o);
            }
        }
        return out;
    }

    /**
     * Every few seconds, reads the media Instagram has filled in since and notes the file names
     * of all their streams, so a story or reel seen long ago is still matched to its sound.
     */
    private static synchronized void startIndexer() {
        if (indexerOn) return;
        indexerOn = true;
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(4000);
                    indexNew();
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable t2) {
                    Diag.fail("media.indexer", t2);
                }
            }
        }, "ifl-media-index");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void indexNew() {
        for (Object media : live()) {
            try {
                if (INDEXED.contains(media)) continue;
                String manifest = manifestOf(media);
                if (manifest == null) continue; // not filled in yet: looked at again next time
                INDEXED.add(media);
                Video v = new Video();
                v.manifest = manifest;
                v.sound = soundOf(manifest);
                v.full = fullOf(media);
                try { v.owner = BulkDownload.ownerOf(media); } catch (Throwable ignored) { }
                try { v.takenAt = BulkDownload.takenAt(media, System.currentTimeMillis() / 1000L); } catch (Throwable ignored) { }
                Matcher m = BASE_URL.matcher(manifest);
                while (m.find()) {
                    String f = StoryMentions.fileOf(m.group(1).replace("&amp;", "&"));
                    if (f != null) BY_FILE.put(f, v);
                }
            } catch (Throwable ignored) { }
        }
    }

    public static int indexed() {
        return BY_FILE.size();
    }

    public static int count() {
        synchronized (RECENT) { return RECENT.size(); }
    }

    public static final class Video {
        public String manifest, sound, full, owner;
        public long takenAt;
    }

    public static String ownerForStream(String url) {
        if (url == null) return null;
        try {
            Video v = forStream(url);
            return v == null ? null : v.owner;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static long takenAtForStream(String url) {
        if (url == null) return 0L;
        try {
            Video v = forStream(url);
            return v == null ? 0L : v.takenAt;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    /** What Instagram knows about the video this DASH stream belongs to, or null. */
    public static Video forStream(String dashUrl) {
        String file = StoryMentions.fileOf(dashUrl);
        if (file == null) return null;
        try { indexNew(); } catch (Throwable ignored) { }
        Video known = BY_FILE.get(file);
        if (known != null) {
            Trace.step("media.index", "found the video by its file name among " + BY_FILE.size() + " known streams: sound "
                    + (known.sound != null) + ", ready-made " + (known.full != null));
            return known;
        }
        List<Object> list = live();
        int manifests = 0;
        for (Object media : list) {
            try {
                String manifest = manifestOf(media);
                if (manifest == null) continue;
                manifests++;
                if (!manifest.contains(file)) continue;
                Video v = new Video();
                v.manifest = manifest;
                v.sound = soundOf(manifest);
                v.full = fullOf(media);
                Trace.step("media.index", "found the video among " + list.size() + " (" + manifests + " with manifests): sound "
                        + (v.sound != null) + ", ready-made " + (v.full != null));
                return v;
            } catch (Throwable t) {
                Diag.fail("media.index_error", t);
            }
        }
        Trace.step("media.index", "video not found among " + list.size() + " media (" + manifests + " with manifests, "
                + BY_FILE.size() + " stream names known), file " + file);
        return null;
    }

    private static String manifestOf(Object media) throws IllegalAccessException {
        for (Object v : values(media)) {
            if (v instanceof String) {
                String s = (String) v;
                if (s.length() > 200 && s.contains("<MPD")) return s;
            } else if (v != null && v.getClass().getName().startsWith("X.") && !(v instanceof Collection)) {
                for (Object w : values(v)) {
                    if (w instanceof String && ((String) w).length() > 200 && ((String) w).contains("<MPD")) return (String) w;
                }
            }
        }
        return null;
    }

    /** The first stream of the manifest's sound part. */
    private static String soundOf(String manifest) {
        String[] sets = manifest.split("<AdaptationSet");
        for (int i = 1; i < sets.length; i++) {
            String head = sets[i].substring(0, Math.min(sets[i].length(), 400));
            if (!head.contains("audio")) continue;
            Matcher m = BASE_URL.matcher(sets[i]);
            if (m.find()) return m.group(1).replace("&amp;", "&");
        }
        return null;
    }

    /** The first ready-made MP4 (picture and sound) among the media's lists. */
    static String fullOf(Object media) throws IllegalAccessException {
        for (Object v : values(media)) {
            if (!(v instanceof Collection) || ((Collection<?>) v).isEmpty()) continue;
            Iterator<?> it = ((Collection<?>) v).iterator();
            for (int k = 0; k < 8 && it.hasNext(); k++) {
                Object item = it.next();
                if (item == null || !item.getClass().getName().startsWith("X.")) break;
                for (Object w : values(item)) {
                    if (w instanceof String && ((String) w).startsWith("http") && ((String) w).contains(".mp4")) return (String) w;
                }
            }
        }
        return null;
    }

    /**
     * The values an object holds: its fields, and the items of an Object[] field (Instagram's
     * big media model keeps its hundreds of values in one array).
     */
    static List<Object> values(Object o) throws IllegalAccessException {
        List<Object> out = new ArrayList<>();
        for (Field f : fields(o.getClass())) {
            if (f.getType().isPrimitive()) { out.add(f.get(o)); continue; }
            Object v = f.get(o);
            if (v instanceof Object[]) { for (Object e : (Object[]) v) out.add(e); }
            else out.add(v);
        }
        return out;
    }

    static Field[] fields(Class<?> c) {
        Field[] fs = FIELDS.get(c);
        if (fs != null) return fs;
        List<Field> out = new ArrayList<>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try { f.setAccessible(true); out.add(f); } catch (Throwable ignored) { }
            }
        }
        fs = out.toArray(new Field[0]);
        FIELDS.put(c, fs);
        return fs;
    }
}
