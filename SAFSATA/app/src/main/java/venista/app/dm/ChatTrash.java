package venista.app.dm;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.trace.Trace;
import venista.app.ui.InfoSheet;
import venista.app.ui.Txt;

/**
 * The chat's trash bin: a bin on the typing bar of every chat, with the number of messages
 * deleted in that chat. A tap shows them (what was written or sent, who sent it, when it was
 * sent and when it disappeared), and the edits too, with a button to the chat's full saved copy.
 * The numbers come from Venista's own store of the chat (DmHistory), read off the main thread.
 */
public final class ChatTrash {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();
    private static String countedFor = "";
    private static String countedThread;
    private static int deleted = -1, edited;
    private static long countedAt;
    private static volatile boolean counting;

    private ChatTrash() {}

    /** The number to show for this chat (-1 while unknown); refreshed in the background. */
    public static int count(Activity a, String chat) {
        if (chat == null || chat.isEmpty()) return -1;
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            boolean same = chat.equals(countedFor);
            if (!counting && (!same || now - countedAt > 4000)) {
                counting = true;
                final android.content.Context app = a.getApplicationContext();
                new Thread(() -> {
                    String thread = null;
                    int d = 0, e = 0;
                    try {
                        ChatList.Chat c = ChatList.named(app, chat);
                        thread = c == null ? null : c.id;
                        if (thread != null) for (DmHistory.Entry x : DmHistory.loadThread(app, thread)) {
                            if (x.status == DmHistory.DELETED) d++;
                            else if (x.status == DmHistory.EDITED) e++;
                        }
                    } catch (Throwable ignored) { }
                    synchronized (LOCK) {
                        if (!chat.equals(countedFor) || deleted != d) {
                            Trace.step("dm.trash", "chat \"" + chat + "\" thread " + (thread != null) + ": " + d + " deleted, " + e + " edited");
                        }
                        countedFor = chat;
                        countedThread = thread;
                        deleted = thread == null ? -1 : d;
                        edited = e;
                        countedAt = System.currentTimeMillis();
                        counting = false;
                    }
                }, "ifl-trash").start();
            }
            return same ? deleted : -1;
        }
    }

    /** The deleted (and edited) messages of this chat in a sheet. */
    public static void show(Activity a, String chat) {
        Trace.event("ACT", "Venista button: chat trash (" + chat + ")");
        new Thread(() -> {
            ChatList.Chat c = ChatList.named(a, chat);
            List<DmHistory.Entry> gone = new ArrayList<>(), changed = new ArrayList<>();
            if (c != null && c.id != null) for (DmHistory.Entry x : DmHistory.loadThread(a, c.id)) {
                if (x.status == DmHistory.DELETED) gone.add(x);
                else if (x.status == DmHistory.EDITED) changed.add(x);
            }
            Collections.reverse(gone);
            Collections.reverse(changed);
            List<InfoSheet.Row> rows = new ArrayList<>();
            SimpleDateFormat f = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US);
            if (c == null) rows.add(new InfoSheet.Row("•", Txt.s(R.string.ifl_trash_unknown), true));
            else if (gone.isEmpty() && changed.isEmpty()) rows.add(new InfoSheet.Row("•", Txt.s(R.string.ifl_trash_empty), true));
            for (DmHistory.Entry x : gone) rows.add(row(a, x, f, "🗑"));
            for (DmHistory.Entry x : changed) {
                InfoSheet.Row r = row(a, x, f, "✏️");
                List<String[]> eds = DmHistory.edits(a, x.id);
                StringBuilder before = new StringBuilder();
                for (String[] e : eds) before.append(e[0]).append('\n');
                if (before.length() > 0) r = new InfoSheet.Row(r.label, r.value + "\n" + Txt.s(R.string.ifl_archive_before) + ": " + before.toString().trim(), true);
                rows.add(r);
            }
            final String thread = c == null ? null : c.id;
            MAIN.post(() -> {
                String title = Txt.s(R.string.ifl_trash_title) + " · " + chat + "  (" + gone.size() + ")";
                if (thread != null) {
                    InfoSheet.show(a, null, title, null, rows, null, Txt.s(R.string.ifl_trash_all),
                            () -> a.startActivity(new Intent().setClassName(a.getPackageName(), "venista.app.activity.ifl_a_dm_thread").putExtra("thread", thread)));
                } else InfoSheet.show(a, null, title, null, rows, null);
            });
        }, "ifl-trash-show").start();
    }

    private static InfoSheet.Row row(Activity a, DmHistory.Entry x, SimpleDateFormat f, String mark) {
        long ts = x.ts > 100_000_000_000_000L ? x.ts / 1000 : x.ts;
        String what = x.text == null || x.text.isEmpty() ? "[" + x.type + "]" : x.text;
        String meta = Txt.s(R.string.ifl_trash_sent) + " " + f.format(new Date(ts))
                + "\n" + Txt.s(R.string.ifl_trash_gone) + " " + f.format(new Date(x.at))
                + (x.sender != null ? "\n" + Txt.s(R.string.ifl_trash_sender) + " " + x.sender : "")
                + (x.type != null ? "\n" + x.type : "")
                + (DmMedia.cached(a, x.id) != null ? "\n📎 " + Txt.s(R.string.ifl_trash_media_saved) : "");
        return new InfoSheet.Row(mark + " " + what, meta, true);
    }

    /** A bin with the count on a small red bubble. */
    public static final class Icon extends Drawable {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
                badge = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path p = new Path();
        private int n;

        public Icon() {
            line.setColor(0xFFFFFFFF);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(0xCC1A1F24);
            badge.setColor(0xFFED4956);
            text.setColor(0xFFFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            text.setFakeBoldText(true);
        }

        public void setCount(int count) {
            if (count == n) return;
            n = count;
            invalidateSelf();
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height()), x = b.exactCenterX(), y = b.exactCenterY();
            c.drawCircle(x, y, s / 2f, fill);
            line.setStrokeWidth(s * 0.06f);
            float w = s * 0.34f, top = y - s * 0.16f, bot = y + s * 0.24f;
            p.reset();
            p.moveTo(x - w / 2f, top);
            p.lineTo(x - w / 2f * 0.85f, bot);
            p.lineTo(x + w / 2f * 0.85f, bot);
            p.lineTo(x + w / 2f, top);
            c.drawPath(p, line);
            c.drawLine(x - w * 0.7f, top - s * 0.04f, x + w * 0.7f, top - s * 0.04f, line);
            c.drawLine(x - w * 0.18f, top - s * 0.11f, x + w * 0.18f, top - s * 0.11f, line);
            c.drawLine(x - w * 0.16f, top + s * 0.08f, x - w * 0.14f, bot - s * 0.06f, line);
            c.drawLine(x + w * 0.16f, top + s * 0.08f, x + w * 0.14f, bot - s * 0.06f, line);
            if (n > 0) {
                float r = s * 0.2f, bx = b.right - r, by = b.top + r;
                c.drawCircle(bx, by, r, badge);
                text.setTextSize(r * (n > 99 ? 0.85f : 1.2f));
                c.drawText(n > 99 ? "99+" : String.valueOf(n), bx, by + text.getTextSize() * 0.36f, text);
            }
        }

        @Override public void setAlpha(int alpha) { line.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { line.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    @SuppressWarnings("unused")
    private static RectF unused() { return null; }
}
