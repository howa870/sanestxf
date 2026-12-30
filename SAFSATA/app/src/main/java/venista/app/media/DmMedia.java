package venista.app.media;

import venista.app.ui.Txt;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import venista.app.R;
import venista.app.diag.Diag;

/** Voice messages, photos and videos of recent chats, read from Instagram's database on this phone. */
public final class DmMedia {
    static final class Item {
        UrlCatalog.Kind kind;
        String url;
        long durationMs;
        long time;
    }

    private DmMedia() {}

    /** A list of the newest media in your chats; tap one to save it. */
    public static void chooseVisual(Activity a) {
        if (a == null) return;
        new Thread(() -> {
            try {
                List<Item> items = new ArrayList<>();
                for (Item i : recent(a.getApplicationContext())) if (i.kind != UrlCatalog.Kind.AUDIO) items.add(i);
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    show(a, items);
                });
            } catch (Throwable t) {
                Diag.fail("dm.media.choose", t);
                MediaGrab.toast(a, R.string.ifl_story_failed);
            }
        }, "IflDmMedia").start();
    }

    /**
     * The stored voice message that was long-pressed: the one whose length is closest to the m:ss
     * label; among voices of that same length, the one with as many newer ones as the chat shows
     * below it. Never a list of every voice note.
     */
    static Item pickVoice(Context c, String label, int newer) {
        Matcher m = Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(label);
        long seconds = m.find() ? Long.parseLong(m.group(1)) * 60 + Long.parseLong(m.group(2)) : -1;
        List<Item> voices = new ArrayList<>();
        for (Item i : recent(c)) if (i.kind == UrlCatalog.Kind.AUDIO) voices.add(i);
        if (voices.isEmpty()) return null;
        long best = Long.MAX_VALUE;
        for (Item i : voices) best = Math.min(best, Math.abs(Math.round(i.durationMs / 1000.0) - seconds));
        List<Item> fit = new ArrayList<>();
        for (Item i : voices) if (Math.abs(Math.round(i.durationMs / 1000.0) - seconds) == best) fit.add(i);
        java.util.Collections.sort(fit, (x, y) -> Long.compare(y.time, x.time)); // newest first
        Diag.note("voice.pick", "label=" + label + " gap=" + best + "s same=" + fit.size() + " newer=" + newer);
        return fit.get(Math.min(newer, fit.size() - 1));
    }

    public static void saveVoiceLike(Activity a, String label, int newer) {
        if (a == null) return;
        new Thread(() -> {
            try {
                Item pick = pickVoice(a.getApplicationContext(), label, newer);
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (pick == null) MediaGrab.toast(a, R.string.ifl_story_none);
                    else store(a, pick);
                });
            } catch (Throwable t) {
                Diag.fail("dm.voice.save", t);
                MediaGrab.toast(a, R.string.ifl_story_failed);
            }
        }, "IflDmMedia").start();
    }

    /**
     * Forwards the long-pressed voice note: finds it the same way as "save", downloads it, and
     * goes back to the chat list; the next chat you open offers to send it there.
     */
    public static void forwardVoiceLike(Activity a, String label, int newer) {
        new Thread(() -> {
            try {
                Item pick = pickVoice(a.getApplicationContext(), label, newer);
                if (pick == null) {
                    a.runOnUiThread(() -> MediaGrab.toast(a, R.string.ifl_story_none));
                    return;
                }
                java.io.File out = new java.io.File(a.getCacheDir(), "ifl_forward_voice.m4a");
                try (InputStream in = new URL(pick.url).openStream();
                     java.io.FileOutputStream fo = new java.io.FileOutputStream(out)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                }
                final venista.app.voice.VoiceMessageConverter.Result direct =
                        venista.app.voice.VoiceMessageConverter.passThrough(out, venista.app.voice.VoiceMessageConverter.DEFAULT_WAVEFORM_BARS);
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    venista.app.voice.VoiceJob.startForward(a, android.net.Uri.fromFile(out), direct);
                    android.widget.Toast.makeText(a, Txt.s(R.string.ifl_voice_forward_pick), android.widget.Toast.LENGTH_LONG).show();
                    a.finish(); // back to the chat list: open the chat to send it to
                });
                Diag.note("voice.forward", "ready, " + pick.durationMs + " ms");
            } catch (Throwable t) {
                Diag.note("voice.forward", "failed: " + t);
                a.runOnUiThread(() -> MediaGrab.toast(a, R.string.ifl_story_failed));
            }
        }, "IflVoiceForward").start();
    }

    private static void show(Activity a, List<Item> items) {
        if (a.isFinishing()) return;
        if (items.isEmpty()) {
            MediaGrab.toast(a, R.string.ifl_story_none);
            return;
        }
        SimpleDateFormat format = new SimpleDateFormat("dd/MM HH:mm", Locale.US);
        String[] names = new String[items.size()];
        for (int i = 0; i < names.length; i++) {
            Item item = items.get(i);
            long ms = item.time > 100_000_000_000_000L ? item.time / 1000 : item.time; // microseconds
            String kind = item.kind == UrlCatalog.Kind.AUDIO
                    ? Txt.s(R.string.ifl_media_audio) + String.format(Locale.US, " %d:%02d", item.durationMs / 60000, item.durationMs / 1000 % 60)
                    : Txt.s(item.kind == UrlCatalog.Kind.VIDEO ? R.string.ifl_media_video : R.string.ifl_media_image);
            names[i] = kind + "  •  " + format.format(new Date(ms));
        }
        new AlertDialog.Builder(a, venista.app.ui.SafsataStyle.dialogTheme(a))
                .setTitle(Txt.s(R.string.ifl_grab_chat))
                .setItems(names, (d, which) -> save(a, items.get(which)))
                .show();
    }

    private static void save(Activity a, Item i) {
        if (i.kind != UrlCatalog.Kind.IMAGE) {
            store(a, i);
            return;
        }
        String[] options = {Txt.s(R.string.ifl_png_original), Txt.s(R.string.ifl_png_rounded)};
        new AlertDialog.Builder(a, venista.app.ui.SafsataStyle.dialogTheme(a))
                .setItems(options, (d, which) -> {
                    if (which == 0) store(a, i);
                    else savePng(a, i.url);
                })
                .show();
    }

    /** The photo as a PNG with see-through rounded corners. */
    private static void savePng(Activity a, String url) {
        new Thread(() -> {
            try (InputStream in = new URL(url).openStream()) {
                Bitmap photo = BitmapFactory.decodeStream(in);
                Bitmap out = Bitmap.createBitmap(photo.getWidth(), photo.getHeight(), Bitmap.Config.ARGB_8888);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setShader(new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                float radius = photo.getWidth() * 0.05f;
                new Canvas(out).drawRoundRect(0, 0, out.getWidth(), out.getHeight(), radius, radius, paint);
                UrlDownloader.savePng(a.getApplicationContext(), out);
                MediaGrab.toast(a, R.string.ifl_comment_saved);
            } catch (Throwable t) {
                Diag.fail("png.error", t);
                MediaGrab.toast(a, R.string.ifl_story_failed);
            }
        }, "IflPngPhoto").start();
    }

    private static void store(Activity a, Item i) {
        String ext = i.kind == UrlCatalog.Kind.AUDIO ? "m4a" : i.kind == UrlCatalog.Kind.VIDEO ? "mp4" : "jpg";
        MediaGrab.saveEntry(a, new UrlCatalog.Entry(i.kind, i.url, i.time, false, ext));
    }

    static List<Item> recent(Context context) {
        List<Item> out = new ArrayList<>();
        Set<String> types = new LinkedHashSet<>();
        SQLiteDatabase db = null;
        int rows = 0;
        String error = "";
        try {
            File src = context.getDatabasePath("direct.db");
            db = SQLiteDatabase.openDatabase(src.getAbsolutePath(), null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            try (Cursor c = db.rawQuery("SELECT timestamp, message, message_type FROM messages ORDER BY timestamp DESC LIMIT 600", null)) {
                while (c.moveToNext() && out.size() < 80) {
                    rows++;
                    String type = c.getString(2);
                    String json = c.getType(1) == Cursor.FIELD_TYPE_BLOB ? new String(c.getBlob(1), StandardCharsets.UTF_8) : c.getString(1);
                    boolean parsed = json != null && json.startsWith("{");
                    types.add(type + (parsed ? "" : "(not json)"));
                    if (!parsed) continue;
                    try {
                        find(new JSONObject(json), "", 0, c.getLong(0), out);
                    } catch (Throwable ignored) { }
                }
            }
        } catch (Throwable t) {
            error = " failed: " + t;
        } finally {
            if (db != null) try { db.close(); } catch (Throwable ignored) { }
        }
        // counts and type names only, for the recorder's report
        Diag.note("dm.media", "rows=" + rows + " found=" + out.size() + " types=" + types + error);
        return out;
    }

    private static void add(List<Item> out, UrlCatalog.Kind kind, String url, long duration, long time) {
        if (url == null || !url.startsWith("http")) return;
        Item i = new Item();
        i.kind = kind;
        i.url = url;
        i.durationMs = duration;
        i.time = time;
        out.add(i);
    }

    private static String plain(String key) {
        return key.replace("_", "").toLowerCase(Locale.US);
    }

    /** The first URL in a list of versions; Instagram lists the best one first. */
    private static String firstUrl(Object list) {
        if (list instanceof JSONObject) list = ((JSONObject) list).opt("candidates");
        if (!(list instanceof JSONArray)) return null;
        JSONObject o = ((JSONArray) list).optJSONObject(0);
        return o == null ? null : o.optString("url", null);
    }

    private static void find(Object node, String name, long inherited, long time, List<Item> out) throws Exception {
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) find(a.get(i), name, inherited, time, out);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;
        String audio = null, video = null, image = null;
        long duration = inherited;
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String key = it.next();
            String k = plain(key);
            if (k.equals("audiosrc")) audio = o.optString(key);
            else if (k.equals("videoversions")) video = firstUrl(o.opt(key));
            else if (k.equals("imageversions2") || k.equals("imageversions")) image = firstUrl(o.opt(key));
            else if (k.equals("duration") || k.equals("durationms")) duration = o.optLong(key, duration);
        }
        if (audio != null) add(out, UrlCatalog.Kind.AUDIO, audio, duration, time);
        else if (video != null) add(out, UrlCatalog.Kind.VIDEO, video, duration, time);
        else if (image != null) add(out, UrlCatalog.Kind.IMAGE, image, duration, time);
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String key = it.next();
            // avatars of the people in the message are not chat media
            if (!plain(key).contains("user")) find(o.get(key), key, duration, time, out);
        }
    }
}
