package venista.app.media;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import venista.app.diag.Diag;
import venista.app.trace.Trace;
import venista.app.features.LocalBadge;

/**
 * Which stories mention which accounts, taken from Instagram's own data as it is read from the
 * network (the story_mentions patch):
 *  - every parsed "reel_mentions" entry calls {@link #mention}; its user's @username is kept aside;
 *  - when the media (story) that holds them is finished, {@link #media} stores those usernames
 *    with the story's owner, its posting time and the file names of its pictures and videos.
 * The story screen then looks the open story up by the video playing, or by owner and age.
 */
public final class StoryMentions {
    public static final class Story {
        public String owner;
        public long takenAt; // seconds
        public final List<String> names;
        public LinkedHashSet<String> files;
        final Object media;
        boolean resolved;
        int tries;
        Story(Object media, List<String> names) {
            this.media = media; this.names = names; this.files = new LinkedHashSet<>();
        }

        /**
         * Instagram fills the media object in after making it, so owner, time and file names are
         * read the first time the story is looked up, not when it is made.
         */
        void resolve() {
            // Instagram may fill the owner in after the time and files: read again until it is known
            if (resolved || tries > 30) return;
            tries++;
            try {
                long now = System.currentTimeMillis() / 1000;
                for (Object v : MediaIndex.values(media)) {
                    if (v == null) continue;
                    if (owner == null && LocalBadge.isUser(v)) owner = LocalBadge.usernameOf(v);
                    else if (owner == null && !(v instanceof Collection) && v.getClass().getName().startsWith("X.")) {
                        for (Object w : MediaIndex.values(v)) {
                            if (LocalBadge.isUser(w)) { owner = LocalBadge.usernameOf(w); break; }
                        }
                    }
                    if (v instanceof Long) {
                        long l = (Long) v;
                        if (l > 1_400_000_000L && l < now + 100_000 && (takenAt == 0 || l < takenAt)) takenAt = l;
                    }
                }
                collectFiles(media, files, 0, new IdentityHashMap<>());
                resolved = owner != null && takenAt > 0 && !files.isEmpty();
            } catch (Throwable t) {
                Diag.note("mentions.error", "resolve: " + t);
            }
        }
    }

    private static final ThreadLocal<ArrayList<String>> PENDING = ThreadLocal.withInitial(ArrayList::new);
    private static final List<Story> STORIES = new ArrayList<>();
    private static final java.util.regex.Pattern HANDLE_PATTERN = java.util.regex.Pattern.compile("[A-Za-z0-9._]{1,30}");
    private static final int KEEP = 400;
    private static String lastMiss;

    private StoryMentions() {}

    /** Called by the patch for every parsed mention. Never throws. */
    public static void mention(Object m) {
        try {
            String u = normalizeHandle(findUsername(m, 0, new IdentityHashMap<>()));
            if (u != null) PENDING.get().add(u);
        } catch (Throwable t) {
            Diag.note("mentions.error", "mention: " + t);
        }
    }

    /** Called by the patch when a media object is complete. Never throws. */
    public static void media(Object media) {
        if (media != null) MediaIndex.onMedia(media);
        ArrayList<String> p = PENDING.get();
        if (p.isEmpty() || media == null) return;
        List<String> names = dedupCaseInsensitive(p);
        p.clear();
        if (names.isEmpty()) return;
        synchronized (STORIES) {
            STORIES.add(new Story(media, names));
            while (STORIES.size() > KEEP) STORIES.remove(0);
        }
        Diag.hit("mentions.stories");
        Trace.step("mentions", "story data with " + names.size() + " mention(s) kept");
    }

    public static String normalizeHandle(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        while (s.startsWith("@")) s = s.substring(1).trim();
        return HANDLE_PATTERN.matcher(s).matches() ? s : null;
    }

    public static List<String> dedupCaseInsensitive(Collection<String> raw) {
        List<String> out = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        if (raw == null) return out;
        for (String item : raw) {
            String clean = normalizeHandle(item);
            if (clean == null) continue;
            if (seen.add(clean.toLowerCase(java.util.Locale.ROOT))) out.add(clean);
        }
        return out;
    }

    public static int count() {
        synchronized (STORIES) { return STORIES.size(); }
    }

    /** The stored story of this owner that best fits: the playing video, else the closest age. */
    public static Story find(String owner, String playingUrl, long ageSeconds) {
        String file = fileOf(playingUrl);
        synchronized (STORIES) {
            for (Story st : STORIES) st.resolve();
            if (file != null) {
                for (int i = STORIES.size() - 1; i >= 0; i--) if (STORIES.get(i).files.contains(file)) return STORIES.get(i);
            }
            if (owner == null) return null;
            Story best = null;
            long bestGap = Long.MAX_VALUE;
            long now = System.currentTimeMillis() / 1000;
            for (int i = STORIES.size() - 1; i >= 0; i--) {
                Story s = STORIES.get(i);
                if (s.owner == null || !s.owner.equalsIgnoreCase(owner)) continue;
                if (ageSeconds < 0) return s; // no age shown: the newest of this owner
                long gap = Math.abs((now - s.takenAt) - ageSeconds);
                if (gap < bestGap) { best = s; bestGap = gap; }
            }
            // ages are rounded ("5h"): accept within the rounding of that unit
            long slack = ageSeconds < 3600 ? 120 : ageSeconds < 86400 ? 3600 : 86400;
            if (best != null && bestGap <= slack) return best;
            // for the report: what is stored, so a miss can be told apart from missing data
            StringBuilder sb = new StringBuilder();
            for (int i = STORIES.size() - 1, k = 0; i >= 0 && k < 10; i--, k++) {
                Story s = STORIES.get(i);
                sb.append('@').append(s.owner).append(' ').append(s.takenAt == 0 ? "?" : (now - s.takenAt) + "s")
                        .append(' ').append(s.names.size()).append("m ").append(s.files.size()).append("f; ");
            }
            String line = "no stored story for @" + owner + " age " + ageSeconds + "s (playing " + file + "): " + sb;
            if (!line.equals(lastMiss)) { lastMiss = line; Trace.step("mentions.miss", line); }
            return null;
        }
    }

    // ---- reflection helpers -----------------------------------------------------------------

    private static String findUsername(Object o, int depth, IdentityHashMap<Object, Boolean> seen) throws IllegalAccessException {
        if (o == null || depth > 3 || seen.put(o, Boolean.TRUE) != null) return null;
        if (LocalBadge.isUser(o)) return LocalBadge.usernameOf(o);
        String cn = o.getClass().getName();
        if (o instanceof String) return null;
        if (cn.startsWith("com.facebook.pando") || cn.contains("TreeJNI")) return fromTree(o);
        if (o instanceof Object[]) {
            for (Object e : (Object[]) o) { String u = findUsername(e, depth + 1, seen); if (u != null) return u; }
            return null;
        }
        if (!cn.startsWith("X.")) return null;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                Object val = f.get(o);
                if (val instanceof String) {
                    String fn = f.getName().toLowerCase(java.util.Locale.ROOT);
                    if (fn.equals("username") || fn.equals("user_name")) {
                        String u = normalizeHandle((String) val);
                        if (u != null) return u;
                    }
                    continue;
                }
                String u = findUsername(val, depth + 1, seen);
                if (u != null) return u;
            }
        }
        return null;
    }

    private static String fromTree(Object tree) {
        try {
            java.lang.reflect.Method m = tree.getClass().getMethod("getOptionalTreeValueByHashCode", int.class, Class.class, int.class);
            Object user = m.invoke(tree, "user".hashCode(), tree.getClass(), 0);
            Object target = user != null ? user : tree;
            java.lang.reflect.Method s = target.getClass().getMethod("getOptionalStringValueByHashCode", int.class);
            Object u = s.invoke(target, "username".hashCode());
            return u instanceof String ? (String) u : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void collectFiles(Object o, LinkedHashSet<String> out, int depth, IdentityHashMap<Object, Boolean> seen) throws IllegalAccessException {
        if (o == null || depth > 5 || out.size() > 40) return;
        if (o instanceof String) {
            String s = (String) o;
            if (s.startsWith("http")) { String f = fileOf(s); if (f != null) out.add(f); }
            return;
        }
        if (seen.put(o, Boolean.TRUE) != null) return;
        if (o instanceof Collection) { for (Object e : (Collection<?>) o) collectFiles(e, out, depth + 1, seen); return; }
        if (o instanceof Object[]) { for (Object e : (Object[]) o) collectFiles(e, out, depth + 1, seen); return; }
        if (o instanceof Map) { for (Object e : ((Map<?, ?>) o).values()) collectFiles(e, out, depth + 1, seen); return; }
        if (!o.getClass().getName().startsWith("X.") || LocalBadge.isUser(o)) return;
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                collectFiles(f.get(o), out, depth + 1, seen);
            }
        }
    }

    /** The file name of a CDN address (what stays the same between sizes and signatures). */
    static String fileOf(String url) {
        if (url == null) return null;
        int q = url.indexOf('?');
        String path = q >= 0 ? url.substring(0, q) : url;
        int slash = path.lastIndexOf('/');
        String f = slash >= 0 ? path.substring(slash + 1) : path;
        return f.length() > 12 && (f.endsWith(".mp4") || f.endsWith(".jpg") || f.endsWith(".webp") || f.endsWith(".heic")) ? f : null;
    }
}
