package venista.app.sec;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Local encrypted media vault backed exclusively by Android Keystore AES-256-GCM
 * via {@link LocalCrypto}. Uses 2 MB chunked encryption with chunk-index AAD so
 * large videos can be encrypted/decrypted safely on ARMv7 devices without OOM.
 */
public final class PrivateVault {
    private static final String KEY_ALIAS = "instavion_vault_key_v1";
    private static final String DIR_NAME = "instavion_vault";
    private static final String TEMP_DIR = "instavion_vault_tmp";
    private static final String INDEX_FILE = "index.enc";
    private static final int CHUNK_SIZE = 2 * 1024 * 1024; // 2 MB
    private static final int MAGIC = 0x49564C54; // "IVLT"
    private static final int VERSION = 1;
    private static final Object LOCK = new Object();

    public static final class Item {
        public final String id;
        public final String name;
        public final String mime;
        public final long size;
        public final long addedAt;

        public Item(String id, String name, String mime, long size, long addedAt) {
            this.id = id;
            this.name = name;
            this.mime = mime;
            this.size = size;
            this.addedAt = addedAt;
        }
    }

    private PrivateVault() {}

    private static File vaultDir(Context c) throws IOException {
        File dir = new File(c.getApplicationContext().getFilesDir(), DIR_NAME);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create vault directory");
        File nomedia = new File(dir, ".nomedia");
        if (!nomedia.exists()) {
            try { nomedia.createNewFile(); } catch (Throwable ignored) { }
        }
        return dir;
    }

    private static File tempDir(Context c) {
        File dir = new File(c.getApplicationContext().getCacheDir(), TEMP_DIR);
        if (!dir.isDirectory()) dir.mkdirs();
        File nomedia = new File(dir, ".nomedia");
        if (!nomedia.exists()) {
            try { nomedia.createNewFile(); } catch (Throwable ignored) { }
        }
        return dir;
    }

    private static byte[] aadFor(String itemId, int chunkIndex) {
        return (KEY_ALIAS + "|" + itemId + "|" + chunkIndex).getBytes(StandardCharsets.UTF_8);
    }

    public static List<Item> list(Context c) {
        synchronized (LOCK) {
            return readIndexLocked(c);
        }
    }

    private static List<Item> readIndexLocked(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            File idx = new File(vaultDir(c), INDEX_FILE);
            if (!idx.exists()) return out;
            byte[] enc = readAllBytes(idx);
            byte[] plain = LocalCrypto.decryptBytes(KEY_ALIAS, enc, aadFor("index", 0));
            String json = new String(plain, StandardCharsets.UTF_8);
            LocalCrypto.wipe(plain);
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                out.add(new Item(id, o.optString("name", id), o.optString("mime", "application/octet-stream"),
                        o.optLong("size", 0), o.optLong("at", 0)));
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static void writeIndexLocked(Context c, List<Item> items) throws Exception {
        JSONArray arr = new JSONArray();
        for (Item it : items) {
            JSONObject o = new JSONObject();
            o.put("id", it.id);
            o.put("name", it.name);
            o.put("mime", it.mime);
            o.put("size", it.size);
            o.put("at", it.addedAt);
            arr.put(o);
        }
        byte[] plain = arr.toString().getBytes(StandardCharsets.UTF_8);
        byte[] enc = LocalCrypto.encryptBytes(KEY_ALIAS, plain, aadFor("index", 0));
        LocalCrypto.wipe(plain);
        File dir = vaultDir(c);
        File tmp = new File(dir, INDEX_FILE + ".tmp");
        File target = new File(dir, INDEX_FILE);
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(enc);
        }
        if (!tmp.renameTo(target)) {
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(enc);
            }
            tmp.delete();
        }
    }

    public static Item importUri(Context c, Uri uri) throws Exception {
        if (c == null || uri == null) throw new IOException("Missing URI");
        ContentResolver cr = c.getApplicationContext().getContentResolver();
        String name = queryDisplayName(cr, uri);
        String mime = cr.getType(uri);
        if (mime == null || mime.trim().isEmpty()) mime = guessMime(name);
        if (name == null || name.trim().isEmpty()) name = "media_" + System.currentTimeMillis() + extFromMime(mime);
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new IOException("Cannot read selected file");
            return importStream(c, in, name, mime);
        }
    }

    public static Item importFile(Context c, File file, String mime) throws Exception {
        if (c == null || file == null || !file.exists()) throw new IOException("File missing");
        String m = (mime == null || mime.trim().isEmpty()) ? guessMime(file.getName()) : mime;
        try (InputStream in = new FileInputStream(file)) {
            return importStream(c, in, file.getName(), m);
        }
    }

    private static Item importStream(Context c, InputStream in, String name, String mime) throws Exception {
        String id = UUID.randomUUID().toString().replace("-", "");
        File dir = vaultDir(c);
        File dest = new File(dir, id + ".vault");
        long total = 0;
        byte[] buf = new byte[CHUNK_SIZE];
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(dest))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            int chunkIdx = 0;
            while (true) {
                int read = readChunk(in, buf);
                if (read <= 0) break;
                byte[] plain = (read == buf.length) ? buf : java.util.Arrays.copyOf(buf, read);
                byte[] enc = LocalCrypto.encryptBytes(KEY_ALIAS, plain, aadFor(id, chunkIdx));
                if (plain != buf) LocalCrypto.wipe(plain);
                out.writeInt(enc.length);
                out.write(enc);
                total += read;
                chunkIdx++;
            }
            out.writeInt(0); // EOF sentinel
        } catch (Exception e) {
            dest.delete();
            throw e;
        } finally {
            LocalCrypto.wipe(buf);
        }
        Item item = new Item(id, sanitizeName(name), mime, total, System.currentTimeMillis());
        synchronized (LOCK) {
            List<Item> items = readIndexLocked(c);
            items.add(0, item);
            writeIndexLocked(c, items);
        }
        return item;
    }

    public static File decryptToTemp(Context c, Item item) throws Exception {
        if (c == null || item == null) throw new IOException("Missing item");
        File src = new File(vaultDir(c), item.id + ".vault");
        if (!src.exists()) throw new IOException("Encrypted file missing");
        File outFile = new File(tempDir(c), sanitizeName(item.id + "_" + item.name));
        try (DataInputStream in = new DataInputStream(new FileInputStream(src));
             FileOutputStream out = new FileOutputStream(outFile)) {
            int magic = in.readInt();
            int ver = in.readInt();
            if (magic != MAGIC || ver != VERSION) throw new IOException("Corrupt vault file header");
            int chunkIdx = 0;
            while (true) {
                int len = in.readInt();
                if (len == 0) break;
                if (len < 0 || len > CHUNK_SIZE + 1024) throw new IOException("Invalid chunk length");
                byte[] enc = new byte[len];
                in.readFully(enc);
                byte[] plain = LocalCrypto.decryptBytes(KEY_ALIAS, enc, aadFor(item.id, chunkIdx));
                out.write(plain);
                LocalCrypto.wipe(plain);
                chunkIdx++;
            }
        } catch (Exception e) {
            outFile.delete();
            throw e;
        }
        return outFile;
    }

    public static String restoreToGallery(Context c, Item item) throws Exception {
        File tmp = decryptToTemp(c, item);
        try {
            String mime = item.mime == null ? guessMime(item.name) : item.mime;
            boolean isVideo = mime.startsWith("video/");
            boolean isAudio = mime.startsWith("audio/");
            String root = isVideo ? "Movies" : isAudio ? "Music" : "Pictures";
            Uri col = isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : isAudio ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver cr = c.getApplicationContext().getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, sanitizeName(item.name));
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, root + "/INSTAVION");
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = cr.insert(col, v);
                if (uri == null) throw new IOException("MediaStore refused restore");
                try (InputStream in = new FileInputStream(tmp); OutputStream out = cr.openOutputStream(uri)) {
                    if (out == null) throw new IOException("Cannot write restored file");
                    copyStream(in, out);
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(uri, done, null, null);
                return root + "/INSTAVION/" + sanitizeName(item.name);
            } else {
                String type = isVideo ? Environment.DIRECTORY_MOVIES
                        : isAudio ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_PICTURES;
                File dir = new File(Environment.getExternalStoragePublicDirectory(type), "INSTAVION");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No storage directory");
                File dest = new File(dir, sanitizeName(item.name));
                try (InputStream in = new FileInputStream(tmp); OutputStream out = new FileOutputStream(dest)) {
                    copyStream(in, out);
                }
                return dest.getAbsolutePath();
            }
        } finally {
            tmp.delete();
        }
    }

    public static void delete(Context c, String itemId) {
        if (c == null || itemId == null) return;
        synchronized (LOCK) {
            try {
                File f = new File(vaultDir(c), itemId + ".vault");
                if (f.exists()) f.delete();
                List<Item> items = readIndexLocked(c);
                for (int i = items.size() - 1; i >= 0; i--) {
                    if (itemId.equals(items.get(i).id)) items.remove(i);
                }
                writeIndexLocked(c, items);
            } catch (Throwable ignored) { }
        }
    }

    public static void wipeTemp(Context c) {
        if (c == null) return;
        try {
            File dir = tempDir(c);
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!".nomedia".equals(f.getName())) f.delete();
                }
            }
        } catch (Throwable ignored) { }
    }

    private static int readChunk(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) break;
            off += n;
        }
        return off;
    }

    private static byte[] readAllBytes(File f) throws IOException {
        try (InputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            copyStream(in, out);
            return out.toByteArray();
        }
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static String queryDisplayName(ContentResolver cr, Uri uri) {
        try (Cursor cur = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Throwable ignored) { }
        return null;
    }

    private static String sanitizeName(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "item.bin";
        return raw.trim().replaceAll("[^\\p{L}\\p{N}._\\- ]", "_");
    }

    private static String guessMime(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".mp4") || n.endsWith(".mov") || n.endsWith(".webm")) return "video/mp4";
        if (n.endsWith(".m4a") || n.endsWith(".mp3") || n.endsWith(".ogg") || n.endsWith(".opus")) return "audio/mp4";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".webp")) return "image/webp";
        return "image/jpeg";
    }

    private static String extFromMime(String mime) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (m.startsWith("video/")) return ".mp4";
        if (m.startsWith("audio/")) return ".m4a";
        if (m.contains("png")) return ".png";
        if (m.contains("webp")) return ".webp";
        return ".jpg";
    }
}
