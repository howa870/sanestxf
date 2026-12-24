package venista.app.story;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import venista.app.diag.Diag;

/**
 * The user's own story fonts: any number of .ttf / .otf files kept in private storage.
 *
 * Nothing here is allowed to slow the screen down, however many fonts there are:
 *  - the folder is listed, files are copied and checked on background threads;
 *  - a typeface is opened only when its preview is actually on screen, newest request first,
 *    and at most {@link #CACHE_SIZE} stay open, so memory stays flat with thousands of fonts.
 */
public final class StoryFonts {
    public static final String PREVIEW_AR = "سيف علي";
    public static final String PREVIEW_LATIN = "Saif Ali";
    public static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final String DIR = "ifl_story_fonts";
    private static final int CACHE_SIZE = 48;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private StoryFonts() {}

    // ---- the list of fonts ----------------------------------------------------------------------

    private static volatile List<File> fonts = Collections.emptyList();
    private static volatile int version;
    private static boolean listing;
    private static final List<Runnable> afterList = new ArrayList<>();

    public static File dir(Context c) {
        File d = new File(c.getApplicationContext().getFilesDir(), DIR);
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    /** The fonts as last listed. Never touches the disk. */
    public static List<File> cached() {
        return fonts;
    }

    /** Goes up every time fonts are added or removed. */
    public static int version() {
        return version;
    }

    /** Lists the folder on a background thread, then runs done (if any) on the main thread. */
    public static void refresh(final Context context, final Runnable done) {
        final Context app = context.getApplicationContext();
        synchronized (afterList) {
            if (done != null) afterList.add(done);
            if (listing) return;
            listing = true;
        }
        new Thread(() -> {
            List<File> out = new ArrayList<>();
            try {
                File[] files = dir(app).listFiles((d, n) -> isFontName(n));
                if (files != null) {
                    final Map<File, Long> when = new HashMap<>();
                    for (File f : files) when.put(f, f.lastModified());
                    Collections.addAll(out, files);
                    Collections.sort(out, (a, b) -> {
                        int c = Long.compare(when.get(a), when.get(b));
                        return c != 0 ? c : a.getName().compareTo(b.getName());
                    });
                }
            } catch (Throwable t) {
                Diag.fail("storyfont.list", t);
            }
            fonts = Collections.unmodifiableList(out);
            version++;
            final List<Runnable> run;
            synchronized (afterList) {
                listing = false;
                run = new ArrayList<>(afterList);
                afterList.clear();
            }
            MAIN.post(() -> { for (Runnable r : run) r.run(); });
        }, "IflStoryFontList").start();
    }

    static boolean isFontName(String n) {
        if (n == null) return false;
        String l = n.toLowerCase(Locale.ROOT);
        return l.endsWith(".ttf") || l.endsWith(".otf");
    }

    /** What the user sees as the font's name: the original file name without the extension. */
    public static String label(File f) {
        String n = f.getName();
        int us = n.indexOf('_');
        if (us == 12) n = n.substring(us + 1); // our 12-character content prefix
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    // ---- opening typefaces in the background -----------------------------------------------------

    /** A loaded font and the text its preview should show. */
    public static final class Loaded {
        public final Typeface typeface;
        public final String preview;

        Loaded(Typeface t, String p) {
            typeface = t;
            preview = p;
        }
    }

    /** Fonts that cannot be opened, so they are not tried again and again. */
    private static final Set<String> BAD = Collections.synchronizedSet(new HashSet<>());
    private static final LinkedHashMap<String, Loaded> CACHE = new LinkedHashMap<String, Loaded>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Loaded> eldest) {
            return size() > CACHE_SIZE;
        }
    };
    private static final ArrayDeque<File> QUEUE = new ArrayDeque<>();
    private static final Map<String, List<Runnable>> WAITING = new HashMap<>();
    private static Thread worker;

    private static String key(File f) {
        return f.getAbsolutePath();
    }

    /** The loaded font if it is open already, else null. Cheap, main-thread safe. */
    public static Loaded peek(File f) {
        synchronized (CACHE) {
            return CACHE.get(key(f));
        }
    }

    public static boolean isBad(File f) {
        return BAD.contains(key(f));
    }

    /**
     * Asks for a font to be opened. The newest request is served first, so when the user scrolls
     * fast the fonts now on screen load before the ones that already scrolled away.
     * onReady runs on the main thread, also when the font turns out to be broken.
     */
    public static void request(File f, Runnable onReady) {
        String k = key(f);
        synchronized (CACHE) {
            if (CACHE.containsKey(k) || BAD.contains(k)) {
                if (onReady != null) MAIN.post(onReady);
                return;
            }
            List<Runnable> w = WAITING.get(k);
            if (w == null) {
                w = new ArrayList<>();
                WAITING.put(k, w);
                QUEUE.addLast(f);
            } else {
                // move it to the front of the line
                QUEUE.remove(f);
                QUEUE.addLast(f);
            }
            if (onReady != null) w.add(onReady);
            // a long fast scroll should not leave hundreds of stale requests behind
            while (QUEUE.size() > 64) {
                File old = QUEUE.pollFirst();
                List<Runnable> dropped = WAITING.remove(key(old));
                if (dropped != null) for (Runnable r : dropped) MAIN.post(r);
            }
            if (worker == null) {
                worker = new Thread(StoryFonts::work, "IflStoryFontLoad");
                worker.setPriority(Thread.NORM_PRIORITY - 1);
                worker.start();
            }
            CACHE.notifyAll();
        }
    }

    private static void work() {
        while (true) {
            File f;
            synchronized (CACHE) {
                while (QUEUE.isEmpty()) {
                    try {
                        CACHE.wait(30_000);
                    } catch (InterruptedException e) {
                        return;
                    }
                    if (QUEUE.isEmpty()) {
                        worker = null;
                        return;
                    }
                }
                f = QUEUE.pollLast();
            }
            Loaded l = open(f);
            List<Runnable> ready;
            synchronized (CACHE) {
                if (l != null) CACHE.put(key(f), l);
                else BAD.add(key(f));
                ready = WAITING.remove(key(f));
            }
            if (ready != null) for (Runnable r : ready) MAIN.post(r);
        }
    }

    private static Loaded open(File f) {
        try {
            // the story font, then the user's emoji font: emoji written in this font show the chosen
            // emoji, not the phone's
            Typeface t = venista.app.font.FontManager.withEmoji(f);
            if (t == null || t == Typeface.DEFAULT) return null;
            Paint p = new Paint();
            p.setTypeface(t);
            boolean arabic = p.hasGlyph("س") && p.hasGlyph("ي");
            return new Loaded(t, arabic ? PREVIEW_AR : PREVIEW_LATIN);
        } catch (Throwable e) {
            return null;
        }
    }

    // ---- the span that puts a font on story text ----------------------------------------------------

    /**
     * Sets the font on the text it covers. Instagram keeps the text's spans when it turns the
     * typed text into the sticker on the story, so the font goes with it.
     */
    public static final class Span extends MetricAffectingSpan {
        public final Typeface typeface; // null: Instagram's own font, only an effect
        public final String path;
        /** 0 none, 1 shadow, 2 outline, 3 glow, 4 neon, 5 dark box, 6 light box, 7 gradient, 8 3D */
        public final int effect;

        public Span(Typeface typeface, String path) {
            this(typeface, path, 0);
        }

        public Span(Typeface typeface, String path, int effect) {
            this.typeface = typeface;
            this.path = path == null ? "" : path;
            this.effect = effect;
        }

        @Override public void updateDrawState(TextPaint p) {
            apply(p);
            float s = p.getTextSize();
            int c = p.getColor();
            switch (effect) {
                case 1: p.setShadowLayer(s * 0.08f, s * 0.05f, s * 0.05f, 0xAA000000); break;
                case 2: p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(Math.max(2f, s * 0.06f)); break;
                case 3: p.setShadowLayer(s * 0.35f, 0, 0, 0xEEFFFFFF); break;
                case 4: p.setShadowLayer(s * 0.45f, 0, 0, c | 0xFF000000); p.setColor(lighter(c)); break;
                case 5: p.bgColor = 0xCC000000; break;
                case 6: p.bgColor = 0xE6FFFFFF; if (isLight(c)) p.setColor(0xFF111111); break;
                case 7: p.setShader(new android.graphics.LinearGradient(0, 0, s * 6, s, new int[]{0xFFFF3CAC, 0xFF784BA0, 0xFF2B86C5},
                        null, android.graphics.Shader.TileMode.MIRROR)); break;
                case 8: p.setShadowLayer(0.01f, s * 0.07f, s * 0.07f, darker(c)); break;
                default: break;
            }
        }

        @Override public void updateMeasureState(TextPaint p) {
            apply(p);
        }

        private void apply(TextPaint p) {
            if (typeface == null) return;
            Typeface old = p.getTypeface();
            boolean bold = old != null && old.isBold();
            p.setTypeface(typeface);
            if (bold && !typeface.isBold()) p.setFakeBoldText(true);
        }

        private static boolean isLight(int c) {
            return (0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255)) > 160;
        }

        private static int lighter(int c) {
            int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            return 0xFF000000 | ((r + (255 - r) / 2) << 16) | ((g + (255 - g) / 2) << 8) | (b + (255 - b) / 2);
        }

        private static int darker(int c) {
            int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            return 0xFF000000 | ((r / 3) << 16) | ((g / 3) << 8) | (b / 3);
        }
    }

    /**
     * Called by patched Instagram code (story_fonts patch) whenever it copies text keeping only
     * some span types: adds ours, so the font survives the copy into the story sticker. Never throws.
     */
    @SuppressWarnings("rawtypes")
    public static Class[] allow(Class[] types) {
        try {
            if (types == null) return null;
            for (Class c : types) if (c == Span.class) return types;
            Class[] out = java.util.Arrays.copyOf(types, types.length + 1);
            out[types.length] = Span.class;
            return out;
        } catch (Throwable t) {
            return types;
        }
    }

    // ---- adding fonts ---------------------------------------------------------------------------

    public interface Progress {
        /** Main thread. scanned counts the files found so far while a folder is still being read. */
        void update(int done, int total, int scanned);

        void finished(int added, int existing, int rejected);
    }

    private static volatile boolean importing;

    public static boolean isImporting() {
        return importing;
    }

    /**
     * Copies every picked file (and every .ttf/.otf inside the picked folder, sub-folders too)
     * on a background thread. A file is kept only if its name ends in .ttf or .otf, its first bytes
     * say it is a font, and Android can open it. Files already added are skipped.
     */
    public static boolean importAll(Context context, final List<Uri> files, final Uri tree, final Progress progress) {
        if (importing) return false;
        importing = true;
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            int added = 0, existing = 0, rejected = 0;
            try {
                ContentResolver cr = app.getContentResolver();
                List<Uri> todo = new ArrayList<>();
                List<String> names = new ArrayList<>();
                for (Uri u : files) {
                    todo.add(u);
                    names.add(displayName(cr, u));
                }
                if (tree != null) scanTree(cr, tree, todo, names, progress);
                Set<String> have = new HashSet<>();
                File[] old = dir(app).listFiles();
                if (old != null) for (File f : old) {
                    String n = f.getName();
                    if (n.length() > 12 && n.charAt(12) == '_') have.add(n.substring(0, 12));
                }
                long lastPost = 0;
                for (int i = 0; i < todo.size(); i++) {
                    int r = addOne(app, cr, todo.get(i), names.get(i), have);
                    if (r == 0) added++;
                    else if (r == 1) existing++;
                    else rejected++;
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - lastPost > 120 || i == todo.size() - 1) {
                        lastPost = now;
                        final int done = i + 1, total = todo.size();
                        MAIN.post(() -> progress.update(done, total, -1));
                    }
                }
            } catch (Throwable t) {
                Diag.fail("storyfont.import", t);
            }
            final int a = added, e = existing, r = rejected;
            Diag.note("storyfont.import", "added=" + a + " existing=" + e + " rejected=" + r);
            importing = false;
            refresh(app, () -> progress.finished(a, e, r));
        }, "IflStoryFontImport").start();
        return true;
    }

    private static void scanTree(ContentResolver cr, Uri tree, List<Uri> todo, List<String> names, Progress progress) {
        ArrayDeque<String> dirs = new ArrayDeque<>();
        dirs.add(DocumentsContract.getTreeDocumentId(tree));
        long lastPost = 0;
        while (!dirs.isEmpty()) {
            String id = dirs.poll();
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
            try (Cursor c = cr.query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
                if (c == null) continue;
                while (c.moveToNext()) {
                    String doc = c.getString(0), name = c.getString(1), mime = c.getString(2);
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) dirs.add(doc);
                    else if (isFontName(name)) {
                        todo.add(DocumentsContract.buildDocumentUriUsingTree(tree, doc));
                        names.add(name);
                    }
                }
            } catch (Throwable t) {
                Diag.fail("storyfont.scan", t);
            }
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastPost > 200) {
                lastPost = now;
                final int found = todo.size();
                MAIN.post(() -> progress.update(0, 0, found));
            }
        }
    }

    /** 0 added, 1 already there, 2 rejected. */
    private static int addOne(Context app, ContentResolver cr, Uri uri, String name, Set<String> have) {
        if (!isFontName(name)) return 2;
        File d = dir(app);
        File tmp = new File(d, ".incoming");
        String hash;
        try (InputStream in = cr.openInputStream(uri); FileOutputStream out = new FileOutputStream(tmp)) {
            if (in == null) return 2;
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) {
                    tmp.delete();
                    return 2;
                }
                md.update(buf, 0, n);
                out.write(buf, 0, n);
            }
            hash = hex(md.digest()).substring(0, 12);
        } catch (Throwable t) {
            tmp.delete();
            return 2;
        }
        if (have.contains(hash)) {
            tmp.delete();
            return 1;
        }
        if (!looksLikeFont(tmp) || !loads(tmp)) {
            tmp.delete();
            return 2;
        }
        String safe = name.replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        if (safe.length() > 80) safe = safe.substring(safe.length() - 80);
        File dest = new File(d, hash + "_" + safe);
        if (!tmp.renameTo(dest)) {
            tmp.delete();
            return 2;
        }
        have.add(hash);
        return 0;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x));
        return sb.toString();
    }

    /** TrueType (00 01 00 00 or "true") or OpenType ("OTTO"). */
    private static boolean looksLikeFont(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] h = new byte[4];
            if (in.read(h) != 4) return false;
            if (h[0] == 0 && h[1] == 1 && h[2] == 0 && h[3] == 0) return true;
            String s = new String(h, "ISO-8859-1");
            return s.equals("OTTO") || s.equals("true");
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean loads(File f) {
        try {
            if (Build.VERSION.SDK_INT >= 29) new Font.Builder(f).build();
            Typeface t = Typeface.createFromFile(f);
            return t != null && t != Typeface.DEFAULT;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String displayName(ContentResolver cr, Uri uri) {
        try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null) return n;
            }
        } catch (Throwable ignored) { }
        String last = uri.getLastPathSegment();
        return last == null ? "" : last.substring(last.lastIndexOf('/') + 1);
    }

    // ---- removing --------------------------------------------------------------------------------

    public static void delete(final Context context, final List<File> which, final Runnable done) {
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            for (File f : which) {
                f.delete();
                synchronized (CACHE) {
                    CACHE.remove(key(f));
                }
                BAD.remove(key(f));
            }
            refresh(app, done);
        }, "IflStoryFontDelete").start();
    }

    /** Drops open typefaces that are no longer wanted. */
    public static void trim() {
        synchronized (CACHE) {
            Iterator<Map.Entry<String, Loaded>> it = CACHE.entrySet().iterator();
            while (it.hasNext() && CACHE.size() > CACHE_SIZE / 2) {
                it.next();
                it.remove();
            }
        }
    }
}
