package venista.app.utils;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import venista.app.ota.IflEnvironment;

/**
 * Writes a plain-text copy of every crash into the public Downloads folder (Download/Venista),
 * so it can be opened or shared without going through the Venista menu.
 * Runs while the process is dying, so it must never throw.
 */
public final class CrashExporter {

    private static final String FOLDER = "INSTAVION";

    private CrashExporter() {}

    /** @return where the file was written, or null if it could not be saved. */
    public static String export(Context context, Thread thread, Throwable error) {
        try {
            String text = build(context, thread, error);
            String name = "venista_crash_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt";
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return writeToDownloads(context, name, bytes);
            }
            return writeLegacy(context, name, bytes);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Saves any plain-text report next to the crash files. @return where it went, or null. */
    public static String exportText(Context context, String prefix, String text) {
        try {
            String name = prefix + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".txt";
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return writeToDownloads(context, name, bytes);
            return writeLegacy(context, name, bytes);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String build(Context context, Thread thread, Throwable error) {
        StringBuilder sb = new StringBuilder();
        sb.append("INSTAVION crash report\n");
        sb.append("Time: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(new Date())).append('\n');
        sb.append("Thread: ").append(thread == null ? "?" : thread.getName()).append('\n');
        sb.append("Package: ").append(context.getPackageName()).append('\n');
        appendSafe(sb, "INSTAVION version", () -> String.valueOf(IflEnvironment.getIflVersion(context)));
        appendSafe(sb, "Instagram version", () -> String.valueOf(IflEnvironment.getIgVersion(context)));
        appendSafe(sb, "Instagram version code", () -> String.valueOf(IflEnvironment.getIgVerCode(context)));
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Device: ").append(Build.BRAND).append(' ').append(Build.MODEL).append(" [").append(Build.PRODUCT).append("]\n");
        sb.append("\n").append(Log.getStackTraceString(error)).append('\n');
        return sb.toString();
    }

    private interface Value { String get() throws Throwable; }

    private static void appendSafe(StringBuilder sb, String label, Value v) {
        try {
            sb.append(label).append(": ").append(v.get()).append('\n');
        } catch (Throwable t) {
            sb.append(label).append(": unknown\n");
        }
    }

    private static String writeToDownloads(Context context, String name, byte[] bytes) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        String relativePath = Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER;
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("MediaStore refused the file");
        try (OutputStream out = resolver.openOutputStream(uri)) {
            if (out == null) throw new IOException("Cannot open the destination");
            out.write(bytes);
        }
        return relativePath + "/" + name;
    }

    /** Android 9: no MediaStore write access, so keep it in the app's own external folder. */
    private static String writeLegacy(Context context, String name, byte[] bytes) throws IOException {
        File dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) throw new IOException("No external storage");
        File file = new File(dir, name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
        return file.getAbsolutePath();
    }
}
