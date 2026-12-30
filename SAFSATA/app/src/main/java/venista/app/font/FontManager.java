package venista.app.font;

import android.app.Activity;
import android.app.Application;
import androidx.annotation.RequiresApi;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.SystemFonts;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import venista.app.diag.Diag;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Lets the user replace the typeface and the emoji of the whole app with fonts of their choice.
 *
 * Instagram creates its typefaces in hundreds of places, so instead of patching each of them this
 * class watches every screen and swaps the typeface of each TextView (before it is drawn). The
 * chosen files are copied into the app's private storage, validated first, and every step is
 * guarded: if anything goes wrong the feature switches itself off for the rest of the session and
 * forgets the font, so a bad file can never leave the app unusable.
 */
public final class FontManager {

    public static final long MAX_FONT_BYTES = 100L * 1024 * 1024;

    private static final String PREFS = "ifl_fonts";
    private static final String KEY_TEXT = "text";
    private static final String KEY_EMOJI = "emoji";
    private static final String KEY_SCALE = "font_scale";
    private static final String DIR = "ifl_fonts";

    public static final float SCALE_MIN = 0.85f;
    public static final float SCALE_MAX = 1.30f;

    private static volatile Application app;
    private static volatile File textFile;
    private static volatile File emojiFile;
    private static volatile float fontScale = 1.0f;
    private static Typeface base;
    private static boolean baseBuilt;
    private static volatile boolean broken;

    /** Typefaces made here (identity), so a view that already has one is skipped. */
    private static final Set<Typeface> mine = Collections.newSetFromMap(new IdentityHashMap<Typeface, Boolean>());
    private static final Map<Integer, Typeface> derived = new java.util.HashMap<>();
    private static final Map<Activity, ViewTreeObserver.OnGlobalLayoutListener> listeners = new WeakHashMap<>();
    private static final Map<TextView, Float> baseSizes = new WeakHashMap<>();
    private static final Map<TextView, Float> appliedSizes = new WeakHashMap<>();

    private FontManager() {}

    // ---- setup -----------------------------------------------------------------------------------

    /** Called once from Instagram's Application.onCreate. Does nothing until a font is chosen. */
    public static void install(Application application) {
        try {
            app = application;
            loadFiles();
            Diag.note("font.installed", "yes");
            // build the combined font (the emoji file is large) off the main thread right away,
            // so the first screen does not wait for it and emoji show in the user's font at once
            if (textFile != null || emojiFile != null) {
                new Thread(() -> {
                    try {
                        long t0 = android.os.SystemClock.uptimeMillis();
                        map(Typeface.DEFAULT);
                        map(Typeface.DEFAULT_BOLD);
                        Diag.note("font.warmup", (android.os.SystemClock.uptimeMillis() - t0) + " ms");
                    } catch (Throwable t) {
                        Diag.fail("font.warmup", t);
                    }
                }, "IflFontWarmup").start();
            }
            application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(Activity a) { attach(a); }
                @Override public void onActivityDestroyed(Activity a) { detach(a); }
                @Override public void onActivityCreated(Activity a, Bundle b) { }
                @Override public void onActivityStarted(Activity a) { attach(a); }
                @Override public void onActivityPaused(Activity a) { }
                @Override public void onActivityStopped(Activity a) { }
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            });
        } catch (Throwable t) {
            broken = true;
        }
    }

    private static SharedPreferences prefs() {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void loadFiles() {
        textFile = existing(prefs().getString(KEY_TEXT, null));
        emojiFile = existing(prefs().getString(KEY_EMOJI, null));
        fontScale = clampScale(prefs().getFloat(KEY_SCALE, 1.0f));
    }

    private static float clampScale(float s) {
        if (Float.isNaN(s) || Float.isInfinite(s)) return 1.0f;
        return Math.max(SCALE_MIN, Math.min(SCALE_MAX, s));
    }

    public static float getScale() { return fontScale; }

    public static float getScale(Context context) {
        try {
            if (app == null && context != null) {
                app = (Application) context.getApplicationContext();
                fontScale = clampScale(prefs().getFloat(KEY_SCALE, 1.0f));
            }
        } catch (Throwable ignored) { }
        return fontScale;
    }

    /** Updates the relative font size scale (0.85x–1.30x) and applies it immediately to open screens. */
    public static void setScale(Context context, float scale) {
        if (context != null && app == null) app = (Application) context.getApplicationContext();
        float clamped = clampScale(scale);
        fontScale = clamped;
        try {
            if (app != null) prefs().edit().putFloat(KEY_SCALE, clamped).apply();
        } catch (Throwable ignored) { }
        final Activity[] open;
        synchronized (listeners) {
            open = listeners.keySet().toArray(new Activity[0]);
        }
        onMain(new Runnable() {
            @Override public void run() {
                try {
                    for (Activity a : open) {
                        if (a == null || a.isFinishing() || a.isDestroyed()) continue;
                        View root = a.getWindow() == null ? null : a.getWindow().getDecorView();
                        if (root != null) guardedWalk(root);
                    }
                    if (Math.abs(fontScale - 1.0f) <= 0.005f) {
                        baseSizes.clear();
                        appliedSizes.clear();
                    }
                } catch (Throwable t) {
                    Diag.fail("font.scale", t);
                }
            }
        });
    }

    private static File existing(String path) {
        if (path == null) return null;
        File f = new File(path);
        return f.isFile() ? f : null;
    }

    public static boolean hasText() { return textFile != null; }
    public static boolean hasEmoji() { return emojiFile != null; }

    private static final java.util.Map<String, Typeface> WITH_EMOJI = new java.util.HashMap<>();

    /**
     * A font file followed by the user's emoji font (then the system fonts), so text in that font
     * (a story font) shows the chosen emoji instead of the phone's. Falls back to the plain file.
     */
    public static Typeface withEmoji(File file) {
        if (file == null) return null;
        synchronized (WITH_EMOJI) {
            String key = file.getAbsolutePath() + "|" + (emojiFile == null ? "" : emojiFile.getAbsolutePath());
            Typeface t = WITH_EMOJI.get(key);
            if (t != null) return t;
            try {
                if (emojiFile != null && Build.VERSION.SDK_INT >= 29) {
                    Typeface.CustomFallbackBuilder b = new Typeface.CustomFallbackBuilder(family(file));
                    b.addCustomFallback(family(emojiFile));
                    b.setSystemFallback("sans-serif");
                    t = b.build();
                }
            } catch (Throwable e) {
                Diag.note("font.story_emoji", "failed: " + e);
                t = null;
            }
            if (t == null) t = Typeface.createFromFile(file);
            WITH_EMOJI.put(key, t);
            return t;
        }
    }


    /**
     * Called by patched Instagram code every time it obtains a Typeface (its font repository and
     * every Typeface.create). Returns the user's font in the same weight and slant, or the original
     * typeface untouched when no font is set. Never throws.
     */
    public static Typeface map(Typeface original) {
        if (original == null || broken || app == null || (textFile == null && emojiFile == null)) return original;
        try {
            synchronized (FontManager.class) {
                if (mine.contains(original)) return original;
                Typeface d = derive(original);
                Diag.hit(d != null && d != original ? "font.mapped" : "font.map_unchanged");
                traceMap("source", original, d, null);
                return d != null ? d : original;
            }
        } catch (Throwable t) {
            Diag.fail("font.error", t);
            return original;
        }
    }

    /** Safe static replacement for TextView.setTypeface(Typeface) without mutating caller registers. */
    public static void setTextViewTypeface(TextView tv, Typeface tf) {
        if (tv != null) tv.setTypeface(map(tf));
    }

    /** Safe static replacement for TextView.setTypeface(Typeface, int) without mutating caller registers. */
    public static void setTextViewTypeface(TextView tv, Typeface tf, int style) {
        if (tv != null) tv.setTypeface(map(tf), style);
    }

    /** Safe static replacement for Paint.setTypeface(Typeface) without mutating caller registers. */
    public static Typeface setPaintTypeface(Paint paint, Typeface tf) {
        return paint == null ? null : paint.setTypeface(map(tf));
    }

    private static final java.util.Set<String> TRACED = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /**
     * Deep trace of the font path: each different kind of change once (where it came from, the
     * style asked for, whether the user's font and emoji font were put in, and for a view its
     * id, size and words), so a screen that keeps the old font or the phone's emoji shows why.
     */
    private static void traceMap(String path, Typeface in, Typeface out, TextView tv) {
        if (!venista.app.trace.Trace.deepFast() || TRACED.size() > 400) return;
        String inName = in == null ? "null" : in == Typeface.DEFAULT ? "DEFAULT" : in == Typeface.DEFAULT_BOLD ? "DEFAULT_BOLD"
                : in == Typeface.SANS_SERIF ? "SANS_SERIF" : in == Typeface.MONOSPACE ? "MONOSPACE" : in == Typeface.SERIF ? "SERIF"
                : isMine(in) ? "mine" : "other#" + Integer.toHexString(System.identityHashCode(in));
        String style = in == null ? "-" : (in.isBold() ? "bold" : "regular") + (in.isItalic() ? "+italic" : "")
                + (android.os.Build.VERSION.SDK_INT >= 28 ? " w" + in.getWeight() : "");
        String where = "";
        if (tv != null) {
            String id = "-";
            try { if (tv.getId() != android.view.View.NO_ID) id = tv.getResources().getResourceEntryName(tv.getId()); } catch (Throwable ignored) { }
            where = " " + tv.getClass().getSimpleName() + "#" + id + " " + Math.round(tv.getTextSize()) + "px";
        }
        String key = path + "|" + inName.replaceAll("#.*", "") + "|" + style + "|" + (out != null) + "|" + where.replaceAll(" \\d+px", "");
        if (!TRACED.add(key)) return;
        String words = "";
        if (tv != null && tv.getText() != null) {
            CharSequence c = tv.getText();
            boolean emoji = false;
            for (int i = 0; i < c.length(); ) {
                int cp = Character.codePointAt(c, i);
                if (cp >= 0x1F000 || (cp >= 0x2600 && cp <= 0x27BF)) { emoji = true; break; }
                i += Character.charCount(cp);
            }
            String t = c.toString().replace('\n', ' ');
            String missing = "";
            if (emoji) {
                // which emoji this view's font cannot draw (they show as boxes or the phone's emoji)
                StringBuilder ms = new StringBuilder();
                java.util.regex.Matcher em = java.util.regex.Pattern.compile(
                        "[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}][\\x{FE0F}\\x{200D}\\x{1F3FB}-\\x{1F3FF}\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}]*").matcher(c);
                while (em.find() && ms.length() < 120) {
                    if (!tv.getPaint().hasGlyph(em.group())) ms.append("U+").append(Integer.toHexString(em.group().codePointAt(0)).toUpperCase()).append(' ');
                }
                missing = ms.length() == 0 ? " (has emoji, all drawable)" : " (has emoji, NOT drawable: " + ms.toString().trim() + ")";
            }
            words = " \"" + (t.length() > 40 ? t.substring(0, 40) + "…" : t) + "\"" + missing
                    + (c instanceof android.text.Spanned ? " spans=" + spanKinds((android.text.Spanned) c) : "");
        }
        venista.app.trace.Trace.step("font." + path, inName + " " + style + " -> " + (out == null ? "kept" : isMine(out) ? "user font" + (emojiFile != null ? " + emoji font" : "") : "other")
                + where + words);
    }

    private static String spanKinds(android.text.Spanned s) {
        java.util.Set<String> k = new java.util.TreeSet<>();
        for (Object o : s.getSpans(0, s.length(), Object.class)) k.add(o.getClass().getSimpleName());
        return k.toString();
    }

    public static boolean isBroken() { return broken; }
    public static boolean isInstalled() { return app != null; }
    public static java.io.File textFileNow() { return textFile; }
    public static java.io.File emojiFileNow() { return emojiFile; }
    public static String textName() { return textFile == null ? "-" : textFile.getName(); }
    /**
     * True when the user's own emoji font is installed. Asked by the patched EmojiCompat
     * initializer, which runs before Venista starts: with it on, Android's EmojiCompat would swap
     * every emoji for its own emoji font (that is why comments showed the phone's emoji), so it is
     * left off and emoji are drawn from the user's font. Never throws.
     */
    private static volatile Boolean emojiReplacedCache;

    public static boolean emojiReplaced() {
        Boolean c = emojiReplacedCache;
        if (c != null) return c;
        boolean r = emojiReplacedNow();
        emojiReplacedCache = r;
        Diag.note("font.emojicompat", r ? "kept off: the user's emoji font draws emoji" : "left on: no emoji font of the user");
        return r;
    }

    private static boolean emojiReplacedNow() {
        try {
            android.app.Application a = (android.app.Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (a == null) return false;
            String path = a.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(KEY_EMOJI, null);
            return path != null && new File(path).isFile();
        } catch (Throwable t) {
            return false;
        }
    }

    public static String emojiName() { return emojiFile == null ? "-" : emojiFile.getName(); }

    // ---- choosing and resetting -----------------------------------------------------------------

    public enum Result { OK, NOT_A_FONT, TOO_BIG, NEEDS_TEXT_BASE, ERROR }

    /** Copies the picked file into private storage, checks it loads, and makes it the app font. */
    public static Result choose(Context context, Uri uri, boolean emoji) {
        Application a = (Application) context.getApplicationContext();
        if (app == null) app = a;
        File dir = new File(a.getFilesDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return Result.ERROR;
        File tmp = new File(dir, (emoji ? "emoji" : "text") + ".tmp");
        File dest = new File(dir, (emoji ? "emoji" : "text") + ".font");
        try (InputStream in = a.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(tmp)) {
            if (in == null) return Result.ERROR;
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_FONT_BYTES) { tmp.delete(); return Result.TOO_BIG; }
                out.write(buf, 0, n);
            }
        } catch (Throwable t) {
            tmp.delete();
            return Result.ERROR;
        }
        if (!loads(tmp)) { tmp.delete(); return Result.NOT_A_FONT; }
        if (emoji && textFile == null && Build.VERSION.SDK_INT >= 29 && coversLatin(tmp) && systemBaseFont() == null) {
            tmp.delete();
            return Result.NEEDS_TEXT_BASE;
        }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) { tmp.delete(); return Result.ERROR; }
        prefs().edit().putString(emoji ? KEY_EMOJI : KEY_TEXT, dest.getAbsolutePath()).apply();
        if (emoji) emojiReplacedCache = null;
        broken = false;
        rebuild();
        return Result.OK;
    }

    /** Installs a font file already on disk (downloaded by the repo browser). Never deletes src. */
    public static Result chooseFile(Context context, File src, boolean emoji) {
        Application a = (Application) context.getApplicationContext();
        if (app == null) app = a;
        File dir = new File(a.getFilesDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return Result.ERROR;
        if (src == null || !src.isFile()) return Result.ERROR;
        if (src.length() > MAX_FONT_BYTES) return Result.TOO_BIG;
        if (!loads(src)) return Result.NOT_A_FONT;
        if (emoji && textFile == null && Build.VERSION.SDK_INT >= 29 && coversLatin(src) && systemBaseFont() == null) return Result.NEEDS_TEXT_BASE;
        File dest = new File(dir, (emoji ? "emoji" : "text") + ".font");
        try (InputStream in = new java.io.FileInputStream(src); FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Throwable t) {
            return Result.ERROR;
        }
        prefs().edit().putString(emoji ? KEY_EMOJI : KEY_TEXT, dest.getAbsolutePath()).apply();
        if (emoji) emojiReplacedCache = null;
        broken = false;
        rebuild();
        return Result.OK;
    }

    /** Forgets both fonts. Screens return to Instagram's own typefaces as they are redrawn. */
    public static void reset(Context context) {
        if (app == null) app = (Application) context.getApplicationContext();
        prefs().edit().clear().apply();
        File dir = new File(app.getFilesDir(), DIR);
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
        textFile = null;
        emojiFile = null;
        fontScale = 1.0f;
        emojiReplacedCache = null;
        broken = false;
        // Views keep our typeface until Instagram sets its own again: hand them a default first.
        final Activity[] open;
        synchronized (listeners) {
            open = listeners.keySet().toArray(new Activity[0]);
        }
        onMain(new Runnable() {
            @Override public void run() {
                for (Activity a : open) restoreAll(a);
                baseSizes.clear();
                appliedSizes.clear();
            }
        });
        rebuild();
    }

    private static boolean loads(File file) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                new Font.Builder(file).build();
                return true;
            }
            Typeface t = Typeface.createFromFile(file);
            return t != null && t != Typeface.DEFAULT;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- building the typeface ------------------------------------------------------------------

    private static synchronized void rebuild() {
        loadFiles();
        base = null;
        baseBuilt = false;
        derived.clear();
        mine.clear();
        // Views may only be touched on the main thread, and choose() runs on a worker thread.
        final Activity[] open;
        synchronized (listeners) {
            open = listeners.keySet().toArray(new Activity[0]);
        }
        onMain(new Runnable() {
            @Override public void run() {
                try {
                    for (Activity a : open) {
                        if (a == null || a.isFinishing() || a.isDestroyed()) continue;
                        View root = a.getWindow() == null ? null : a.getWindow().getDecorView();
                        if (root != null) guardedWalk(root);
                    }
                } catch (Throwable t) {
                    Diag.fail("font.error", t);
                }
            }
        });
    }

    private static void onMain(Runnable r) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) r.run();
        else new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    private static Typeface base() {
        if (baseBuilt) return base;
        baseBuilt = true;
        try {
            if (textFile == null && emojiFile == null) return base = null;
            if (Build.VERSION.SDK_INT < 29) {
                return base = textFile != null ? Typeface.createFromFile(textFile) : null;
            }
            FontFamily textFamily = textFile != null ? family(textFile) : null;
            FontFamily emojiFamily = emojiFile != null ? family(emojiFile) : null;
            Typeface.CustomFallbackBuilder builder;
            if (textFamily != null) {
                builder = new Typeface.CustomFallbackBuilder(textFamily);
                if (emojiFamily != null) builder.addCustomFallback(emojiFamily);
            } else {
                // Emoji only. A pure emoji font can lead the chain; one that also draws letters and
                // digits must sit behind a normal text font or numbers would look wrong.
                if (coversLatin(emojiFile)) {
                    Font sys = systemBaseFont();
                    if (sys == null) return base = null;
                    builder = new Typeface.CustomFallbackBuilder(new FontFamily.Builder(sys).build());
                    builder.addCustomFallback(emojiFamily);
                } else {
                    builder = new Typeface.CustomFallbackBuilder(emojiFamily);
                }
            }
            builder.setSystemFallback("sans-serif");
            base = builder.build();
            selfTest(base);
            return base;
        } catch (Throwable t) {
            Diag.fail("font.base", t);
            if (Build.VERSION.SDK_INT >= 29) {
                fail();
            }
            return base = null;
        }
    }

    @RequiresApi(29)
    /** Records in the diagnostics whether the built typeface can really draw emoji. */
    private static void selfTest(Typeface t) {
        try {
            Paint p = new Paint();
            p.setTypeface(t);
            StringBuilder sb = new StringBuilder();
            sb.append("combined has U+1F600: ").append(p.hasGlyph("\uD83D\uDE00"));
            sb.append(", has A: ").append(p.hasGlyph("A"));
            if (emojiFile != null) {
                sb.append(", file ").append(emojiFile.length() / 1024).append(" KB");
                try (java.io.FileInputStream in = new java.io.FileInputStream(emojiFile)) {
                    byte[] h = new byte[4];
                    int n = in.read(h);
                    sb.append(", magic ");
                    for (int i = 0; i < n; i++) sb.append(String.format("%02x", h[i]));
                }
                Paint own = new Paint();
                own.setTypeface(new Typeface.CustomFallbackBuilder(family(emojiFile)).build());
                sb.append(", font alone has U+1F600: ").append(own.hasGlyph("\uD83D\uDE00"));
                sb.append(", has U+2764: ").append(own.hasGlyph("\u2764"));
            }
            Diag.note("font.emoji_test", sb.toString());
        } catch (Throwable e) {
            Diag.note("font.emoji_test", "failed: " + e);
        }
    }

    @RequiresApi(29)
    private static FontFamily family(File file) throws IOException {
        return new FontFamily.Builder(new Font.Builder(file).build()).build();
    }

    /** True when the font draws plain letters/digits, i.e. it is not a pure emoji font. */
    @RequiresApi(29)
    private static boolean coversLatin(File file) {
        try {
            Typeface only = new Typeface.CustomFallbackBuilder(family(file)).build();
            Paint p = new Paint();
            p.setTypeface(only);
            return p.hasGlyph("A") || p.hasGlyph("1");
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * A plain system text font to sit in front of an emoji font that also draws letters. Roboto is
     * preferred, but many phones ship another default (Samsung One, Google Sans, MIUI...), so any
     * regular upright font that draws Latin letters and digits is accepted.
     */
    @RequiresApi(29)
    private static Font systemBaseFont() {
        try {
            Font best = null;
            int bestScore = -1;
            String[] bad = {"Emoji", "Symbol", "Color", "Mono", "Serif", "Italic", "Cjk", "CJK", "Arabic",
                    "Hebrew", "Thai", "Devanagari", "Condensed", "Light", "Thin", "Black", "Bold", "Medium",
                    "Cursive", "Casual", "Comic", "Fallback", "Math", "Music", "Flex"};
            for (Font f : SystemFonts.getAvailableFonts()) {
                File file = f.getFile();
                if (file == null) continue;
                String name = file.getName();
                boolean skip = false;
                for (String b : bad) if (name.contains(b)) { skip = true; break; }
                if (skip) continue;
                int score = 1;
                if (name.startsWith("Roboto")) score = 5;
                else if (name.startsWith("GoogleSans") || name.startsWith("SamsungOne") || name.startsWith("OneUI")) score = 4;
                else if (name.contains("Regular")) score = 3;
                if (score <= bestScore) continue;
                try {
                    Typeface t = new Typeface.CustomFallbackBuilder(new FontFamily.Builder(f).build()).build();
                    Paint p = new Paint();
                    p.setTypeface(t);
                    if (!(p.hasGlyph("A") && p.hasGlyph("a") && p.hasGlyph("1"))) continue;
                } catch (Throwable ignore) {
                    continue;
                }
                best = f;
                bestScore = score;
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }

    private static synchronized Typeface derive(Typeface original) {
        Typeface b = base();
        if (b == null) return null;
        int weight = 400;
        boolean italic = false;
        if (original != null) {
            weight = Build.VERSION.SDK_INT >= 28 ? original.getWeight() : (original.isBold() ? 700 : 400);
            italic = original.isItalic();
        }
        int key = weight * 2 + (italic ? 1 : 0);
        Typeface d = derived.get(key);
        if (d == null) {
            d = Build.VERSION.SDK_INT >= 28
                    ? Typeface.create(b, weight, italic)
                    : Typeface.create(b, (weight >= 600 ? Typeface.BOLD : 0) | (italic ? Typeface.ITALIC : 0));
            if (d != null) {
                derived.put(key, d);
                mine.add(d);
            }
        }
        return d;
    }

    // ---- watching screens -----------------------------------------------------------------------

    private static synchronized boolean isMine(Typeface t) {
        return mine.contains(t);
    }

    private static void attach(final Activity activity) {
        try {
            if (broken || app == null || activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            if (activity.getWindow() == null) return;
            View root = activity.getWindow().getDecorView();
            if (root == null) return;
            ViewTreeObserver vto = root.getViewTreeObserver();
            if (vto == null || !vto.isAlive()) return;
            ViewTreeObserver.OnGlobalLayoutListener old;
            synchronized (listeners) {
                old = listeners.remove(activity);
            }
            if (old != null) {
                vto.removeOnGlobalLayoutListener(old);
            }
            final View decor = root;
            final java.lang.ref.WeakReference<Activity> actRef = new java.lang.ref.WeakReference<>(activity);
            ViewTreeObserver.OnGlobalLayoutListener l = new ViewTreeObserver.OnGlobalLayoutListener() {
                private long lastWalkAt;
                @Override public void onGlobalLayout() {
                    if (broken || !shouldWalk()) return;
                    Activity a = actRef.get();
                    if (a == null || a.isFinishing() || a.isDestroyed()) return;
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - lastWalkAt < 120L) return;
                    lastWalkAt = now;
                    guardedWalk(decor);
                }
            };
            synchronized (listeners) {
                listeners.put(activity, l);
            }
            vto.addOnGlobalLayoutListener(l);
            if (shouldWalk()) guardedWalk(root);
        } catch (Throwable t) {
            Diag.fail("font.attach", t);
        }
    }

    private static void detach(Activity activity) {
        try {
            ViewTreeObserver.OnGlobalLayoutListener l;
            synchronized (listeners) {
                l = listeners.remove(activity);
            }
            if (l != null && activity != null && activity.getWindow() != null) {
                View root = activity.getWindow().getDecorView();
                if (root != null) {
                    ViewTreeObserver vto = root.getViewTreeObserver();
                    if (vto != null && vto.isAlive()) vto.removeOnGlobalLayoutListener(l);
                }
            }
        } catch (Throwable ignored) { }
    }

    private static void guardedWalk(View root) {
        if (root == null) return;
        try {
            walk(root);
        } catch (Throwable t) {
            // Do not permanently disable user fonts or wipe prefs on a single transient view error.
            Diag.fail("font.walk", t);
        }
    }

    private static void walk(View v) {
        if (v == null) return;
        if (v instanceof TextView) {
            try {
                apply((TextView) v);
            } catch (Throwable t) {
                Diag.fail("font.apply_tv", t);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0, n = g.getChildCount(); i < n; i++) walk(g.getChildAt(i));
        }
    }

    private static boolean shouldWalk() {
        return textFile != null || emojiFile != null
                || Math.abs(fontScale - 1.0f) > 0.005f || !baseSizes.isEmpty();
    }

    private static void apply(TextView tv) {
        if (tv == null) return;
        CharSequence text = tv.getText();
        // Icon fonts draw private-use characters; leave those views alone.
        if (text != null && text.length() > 0) {
            char c = text.charAt(0);
            if (c >= 0xE000 && c <= 0xF8FF) return;
        }
        applyScale(tv);
        if (textFile == null && emojiFile == null) return;
        Typeface current = tv.getTypeface();
        if (current != null && isMine(current)) return;
        Typeface d = derive(current);
        if (d != null) { tv.setTypeface(d); Diag.hit("font.textview_changed"); }
        traceMap("view", current, d, tv);
    }

    private static void applyScale(TextView tv) {
        try {
            boolean isDefault = Math.abs(fontScale - 1.0f) <= 0.005f;
            Float basePx = baseSizes.get(tv);
            if (isDefault) {
                if (basePx != null) {
                    Float lastApplied = appliedSizes.remove(tv);
                    baseSizes.remove(tv);
                    if (lastApplied != null && Math.abs(tv.getTextSize() - lastApplied) <= 1.0f) {
                        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, basePx);
                    }
                }
                return;
            }
            float curPx = tv.getTextSize();
            Float lastApplied = appliedSizes.get(tv);
            if (basePx == null || (lastApplied != null && Math.abs(curPx - lastApplied) > 1.0f)) {
                basePx = curPx;
                baseSizes.put(tv, basePx);
            }
            float targetPx = basePx * fontScale;
            if (targetPx > 1f && Math.abs(curPx - targetPx) > 0.5f) {
                tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, targetPx);
                appliedSizes.put(tv, targetPx);
            } else {
                appliedSizes.put(tv, curPx);
            }
        } catch (Throwable ignored) { }
    }

    /** After a reset, give each of our TextViews back a default typeface so Instagram can restyle it. */
    private static void restoreAll(Activity a) {
        try {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return;
            View root = a.getWindow().getDecorView();
            if (root != null) restore(root);
        } catch (Throwable ignored) { }
    }

    private static void restore(View v) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            Typeface t = tv.getTypeface();
            if (t != null && isMine(t)) tv.setTypeface(Typeface.DEFAULT, t.getStyle());
            Float basePx = baseSizes.get(tv);
            Float lastApplied = appliedSizes.get(tv);
            if (basePx != null && lastApplied != null && Math.abs(tv.getTextSize() - lastApplied) <= 1.0f) {
                tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, basePx);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0, n = g.getChildCount(); i < n; i++) restore(g.getChildAt(i));
        }
    }

    /** Something went wrong: stop touching views and forget the fonts so the next launch is clean. */
    private static void fail() {
        broken = true;
        try {
            if (app != null) prefs().edit().clear().apply();
        } catch (Throwable ignored) { }
    }
}
