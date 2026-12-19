package venista.app.trace;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/** Writes events to a private file as they happen, so they survive a crash or restart. */
final class Journal {
    private static final long LIMIT = 6L * 1024 * 1024;
    private static Handler handler;

    private Journal() {}

    private static File now(Context c) { return new File(c.getFilesDir(), "ifl_events.log"); }
    private static File before(Context c) { return new File(c.getFilesDir(), "ifl_events_previous.log"); }

    static synchronized void open(Context c) {
        if (handler != null) return;
        File current = now(c);
        if (current.length() > 0) {
            before(c).delete();
            current.renameTo(before(c));
        }
        HandlerThread thread = new HandlerThread("IflJournal");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    static void write(Context c, String line) {
        Handler h = handler;
        if (h == null || c == null) return;
        h.post(() -> {
            File f = now(c);
            try (OutputStream out = new FileOutputStream(f, f.length() < LIMIT)) {
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) { }
        });
    }

    /** Written on the calling thread, for a crash just before the process dies. */
    static void writeNow(Context c, String line) {
        if (c == null) return;
        File f = now(c);
        try (OutputStream out = new FileOutputStream(f, true)) {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) { }
    }

    /** The end of the previous run, for crashes. */
    static String previous(Context c) {
        try (RandomAccessFile f = new RandomAccessFile(before(c), "r")) {
            long from = Math.max(0, f.length() - 300_000);
            byte[] bytes = new byte[(int) (f.length() - from)];
            f.seek(from);
            f.readFully(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "(none)\n";
        }
    }
}
