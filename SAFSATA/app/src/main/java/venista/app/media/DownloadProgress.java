package venista.app.media;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.SystemClock;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

import venista.app.R;
import venista.app.trace.Trace;
import venista.app.ui.Txt;

/**
 * A notification for every download: how far it is, with a Cancel button, then "saved" or
 * "failed". The download loop asks {@link #step} for every piece it reads.
 */
public final class DownloadProgress {
    private static final String CHANNEL = "ifl_downloads";
    private static final String CANCEL = "venista.app.DOWNLOAD_CANCEL";
    private static final Map<Integer, Job> JOBS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Job> CURRENT = new ThreadLocal<>();
    private static volatile boolean receiver;
    private static int next = 9100;
    private static volatile StatusListener statusListener;
    private static final Set<StatusListener> EXTRA_LISTENERS = new CopyOnWriteArraySet<>();

    public interface StatusListener {
        void onStarted(String title);
        void onProgress(long done, long total);
        void onFinished(boolean ok, boolean cancelled, String message);
    }

    /** Optional UI observer for live download state; pass null to clear. Never blocks downloads. */
    public static void setListener(StatusListener listener) {
        statusListener = listener;
    }

    /** Registers an additional non-conflicting download observer. */
    public static void addListener(StatusListener listener) {
        if (listener != null) EXTRA_LISTENERS.add(listener);
    }

    /** Unregisters a previously added download observer. */
    public static void removeListener(StatusListener listener) {
        if (listener != null) EXTRA_LISTENERS.remove(listener);
    }

    public static final class Job {
        final int id;
        final String title;
        final Context app;
        volatile boolean cancelled;
        long lastPost, bytes, takenAt;
        final long started = System.currentTimeMillis();
        final StringBuilder steps = new StringBuilder();
        String url, saved, uri, owner, ext, kindCode;
        Job(Context app, int id, String title) { this.app = app; this.id = id; this.title = title; }
    }

    private DownloadProgress() {}

    /** Starts a download notification on this thread. */
    public static Job begin(Context c, String title) {
        Context app = c.getApplicationContext();
        ensure(app);
        Job j = new Job(app, next++, title);
        JOBS.put(j.id, j);
        CURRENT.set(j);
        post(j, 0, -1, false, null);
        Trace.step("download", "started: " + title);
        StatusListener l = statusListener;
        if (l != null) {
            try { l.onStarted(title); } catch (Throwable ignored) { }
        }
        for (StatusListener el : EXTRA_LISTENERS) {
            try { el.onStarted(title); } catch (Throwable ignored) { }
        }
        return j;
    }

    /** Called for each piece read. Throws when the user cancelled. */
    /** One line of what the download did, for the downloads log. */
    public static void note(String line) {
        Job j = CURRENT.get();
        if (j == null) return;
        j.steps.append(new java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(new java.util.Date())).append("  ").append(line).append('\n');
    }

    static void meta(String owner, String ext, long takenAt, String kindCode) {
        Job j = CURRENT.get();
        if (j == null) return;
        if (owner != null && !owner.trim().isEmpty()) j.owner = owner.trim();
        if (ext != null && !ext.trim().isEmpty()) j.ext = ext.trim();
        if (takenAt > 0) j.takenAt = takenAt;
        if (kindCode != null && !kindCode.trim().isEmpty()) j.kindCode = kindCode.trim();
    }

    static void source(String url) {
        Job j = CURRENT.get();
        if (j != null && j.url == null) j.url = url;
    }

    static void saved(String where, long size) {
        saved(where, size, null);
    }

    static void saved(String where, long size, String contentUri) {
        Job j = CURRENT.get();
        if (j == null) return;
        j.saved = where;
        j.bytes = size;
        if (contentUri != null && !contentUri.isEmpty()) j.uri = contentUri;
    }

    static void step(long done, long total) throws java.io.IOException {
        Job j = CURRENT.get();
        if (j == null) return;
        if (j.cancelled) throw new java.io.IOException("cancelled");
        long now = SystemClock.uptimeMillis();
        if (now - j.lastPost < 400) return;
        j.lastPost = now;
        post(j, done, total, false, null);
        StatusListener l = statusListener;
        if (l != null) {
            try { l.onProgress(done, total); } catch (Throwable ignored) { }
        }
        for (StatusListener el : EXTRA_LISTENERS) {
            try { el.onProgress(done, total); } catch (Throwable ignored) { }
        }
    }

    public static void end(Job j, boolean ok, String message) {
        if (j == null) return;
        JOBS.remove(j.id);
        CURRENT.remove();
        String text = j.cancelled ? Txt.s(R.string.ifl_dl_cancelled) : ok ? Txt.s(R.string.ifl_dl_done) : Txt.s(R.string.ifl_dl_failed) + (message == null ? "" : ": " + message);
        post(j, 0, 0, true, ok, text);
        try {
            venista.app.archive.Archive.Download d = new venista.app.archive.Archive.Download();
            d.at = j.started;
            d.title = j.title;
            d.kind = j.title;
            d.url = j.url;
            d.saved = j.saved;
            d.size = j.bytes;
            d.owner = j.owner;
            d.ext = j.ext;
            d.takenAt = j.takenAt;
            d.uri = j.uri;
            d.kindCode = j.kindCode;
            d.status = (!j.cancelled && ok) ? "ok" : "failed";
            d.error = j.cancelled ? "cancelled" : (ok ? null : message);
            d.details = j.steps.toString() + "took " + (System.currentTimeMillis() - j.started) + " ms";
            d.result = j.cancelled ? "cancelled" : ok ? "saved" : "failed" + (message == null ? "" : ": " + message);
            venista.app.archive.Archive.get(j.app).addDownloadV2(d);
        } catch (Throwable ignored) { }
        Trace.step("download", (j.cancelled ? "cancelled: " : ok ? "saved: " : "failed: ") + j.title + (message == null ? "" : " (" + message + ")"));
        StatusListener l = statusListener;
        if (l != null) {
            try { l.onFinished(ok, j.cancelled, message); } catch (Throwable ignored) { }
        }
        for (StatusListener el : EXTRA_LISTENERS) {
            try { el.onFinished(ok, j.cancelled, message); } catch (Throwable ignored) { }
        }
    }

    private static void post(Job j, long done, long total, boolean finished, String text) {
        post(j, done, total, finished, true, text);
    }

    private static void post(Job j, long done, long total, boolean finished, boolean ok, String text) {
        try {
            NotificationManager nm = (NotificationManager) j.app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                if (finished && text != null) toastFallback(j.app, text, !ok && !j.cancelled);
                return;
            }
            int smallIcon = finished
                    ? (ok || j.cancelled ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_notify_error)
                    : android.R.drawable.stat_sys_download;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(j.app, CHANNEL) : new Notification.Builder(j.app);
            b.setSmallIcon(smallIcon)
                    .setContentTitle(j.title)
                    .setOnlyAlertOnce(!finished || ok);
            if (finished) {
                b.setContentText(text).setAutoCancel(true).setOngoing(false);
            } else {
                int pct = total > 0 ? (int) (done * 100 / total) : 0;
                b.setOngoing(true)
                        .setProgress(100, pct, total <= 0)
                        .setContentText(total > 0 ? pct + "%  ·  " + mb(done) + " / " + mb(total) : done > 0 ? mb(done) : Txt.s(R.string.ifl_dl_waiting));
                Intent cancel = new Intent(CANCEL).setPackage(j.app.getPackageName()).putExtra("id", j.id);
                PendingIntent pi = PendingIntent.getBroadcast(j.app, j.id, cancel, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                b.addAction(new Notification.Action.Builder(null, Txt.s(R.string.ifl_dl_cancel), pi).build());
            }
            if (Build.VERSION.SDK_INT >= 33
                    && j.app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                if (finished && text != null) toastFallback(j.app, text, !ok && !j.cancelled);
                return;
            }
            nm.notify("ifl_dl", j.id, b.build());
        } catch (Throwable ignored) {
            if (finished && text != null) toastFallback(j.app, text, !ok && !j.cancelled);
        }
    }

    private static void toastFallback(final Context app, final String msg, final boolean longToast) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                android.widget.Toast.makeText(app, msg,
                        longToast ? android.widget.Toast.LENGTH_LONG : android.widget.Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) { }
        });
    }

    private static String mb(long bytes) {
        return String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0);
    }

    private static synchronized void ensure(Context app) {
        try {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, Txt.s(R.string.ifl_dl_channel), NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            if (receiver) return;
            receiver = true;
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    Job j = JOBS.get(i.getIntExtra("id", -1));
                    if (j != null) { j.cancelled = true; Trace.event("ACT", "download cancelled from the notification"); }
                }
            };
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, new IntentFilter(CANCEL), Context.RECEIVER_NOT_EXPORTED);
            else app.registerReceiver(r, new IntentFilter(CANCEL));
        } catch (Throwable ignored) { }
    }
}
