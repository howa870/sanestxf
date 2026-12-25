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
        Trace.event("ACT", "SAFSATA button: chat trash (" + chat + ")");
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
                rows.add(editedRow(a, x, f));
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

    private static InfoSheet.Row editedRow(Activity a, DmHistory.Entry x, SimpleDateFormat f) {
        boolean ar = venista.app.ui.SafsataStyle.isArabic();
        String lblBefore = ar ? "قبل التعديل" : Txt.s(R.string.ifl_dmh_before);
        String lblAfter = ar ? "بعد التعديل" : Txt.s(R.string.ifl_dmh_after);
        String lblNoPrev = ar ? "النسخة السابقة غير محفوظة" : "Previous version not captured";

        long ts = DmHistory.normalizeMs(x.ts);
        String cur = x.text == null || x.text.isEmpty() ? "[" + x.type + "]" : x.text;
        List<String[]> eds = DmHistory.edits(a, x.id);

        StringBuilder body = new StringBuilder();
        if (eds.isEmpty()) {
            if (x.oldText != null) {
                body.append(lblBefore).append(": ").append(x.oldText).append('\n');
                body.append(lblAfter).append(": ").append(cur);
            } else {
                body.append(lblNoPrev).append('\n');
                body.append(lblAfter).append(": ").append(cur);
            }
        } else {
            int n = 1;
            for (String[] e : eds) {
                String prev = e[0] == null ? "" : e[0];
                String next = e[1] == null ? cur : e[1];
                if (eds.size() > 1) body.append("#").append(n++).append('\n');
                body.append(lblBefore).append(": ").append(prev).append('\n');
                body.append(lblAfter).append(": ").append(next);
                if (e[2] != null && !e[2].isEmpty()) {
                    try {
                        long ea = DmHistory.normalizeMs(Long.parseLong(e[2]));
                        body.append("\n(").append(f.format(new Date(ea))).append(')');
                    } catch (Throwable ignored) { }
                }
                body.append("\n\n");
            }
        }
        String meta = body.toString().trim()
                + "\n" + Txt.s(R.string.ifl_trash_sent) + " " + f.format(new Date(ts))
                + (x.sender != null ? "\n" + Txt.s(R.string.ifl_trash_sender) + " " + x.sender : "");
        return new InfoSheet.Row("✏️ " + cur, meta, true);
    }

    private static InfoSheet.Row row(Activity a, DmHistory.Entry x, SimpleDateFormat f, String mark) {
        long ts = DmHistory.normalizeMs(x.ts);
        String what = x.text == null || x.text.isEmpty() ? "[" + x.type + "]" : x.text;
        String meta = Txt.s(R.string.ifl_trash_sent) + " " + f.format(new Date(ts))
                + "\n" + Txt.s(R.string.ifl_trash_gone) + " " + f.format(new Date(DmHistory.normalizeMs(x.at)))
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
