package venista.app.dm;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import venista.app.diag.Diag;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Looks at Instagram's own local databases and reports their SHAPE only: file names, table names,
 * column names and row counts. No message text or other content is read or stored. The report goes
 * to the Diagnostics screen so we can see where chat messages live before building a saver for
 * deleted and edited messages.
 */
public final class DmProbe {
    private static final int MAX_CHARS = 7000;

    private DmProbe() {}

    public static void run(Context context) {
        StringBuilder out = new StringBuilder();
        try {
            File dir = context.getDatabasePath("probe").getParentFile();
            File[] files = dir == null ? null : dir.listFiles();
            if (files == null) { Diag.note("dm.probe", "no databases folder"); return; }
            Arrays.sort(files, new Comparator<File>() {
                @Override public int compare(File a, File b) { return Long.compare(b.length(), a.length()); }
            });
            int shown = 0;
            for (File f : files) {
                String n = f.getName();
                if (!f.isFile() || n.endsWith("-wal") || n.endsWith("-shm") || n.endsWith("-journal")) continue;
                if (out.length() > MAX_CHARS || shown >= 25) break;
                shown++;
                out.append(n).append(" (").append(f.length() / 1024).append(" KB)");
                SQLiteDatabase db = null;
                try {
                    db = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null,
                            SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                    Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'", null);
                    int tables = 0;
                    try {
                        while (c.moveToNext() && tables < 40) {
                            String t = c.getString(0);
                            tables++;
                            out.append("\n  ").append(t);
                            appendShape(db, t, out);
                            if (out.length() > MAX_CHARS) break;
                        }
                    } finally {
                        c.close();
                    }
                    if (tables == 0) out.append(": no tables");
                } catch (Throwable t) {
                    out.append(": cannot open (").append(t.getClass().getSimpleName()).append(")");
                } finally {
                    if (db != null) try { db.close(); } catch (Throwable ignored) { }
                }
                out.append('\n');
            }
        } catch (Throwable t) {
            out.append("probe failed: ").append(t.getClass().getSimpleName());
        }
        Diag.note("dm.probe", out.toString());
    }

    private static void appendShape(SQLiteDatabase db, String table, StringBuilder out) {
        try {
            String q = "\"" + table.replace("\"", "") + "\"";
            Cursor info = db.rawQuery("PRAGMA table_info(" + q + ")", null);
            StringBuilder cols = new StringBuilder();
            try {
                while (info.moveToNext()) {
                    if (cols.length() > 0) cols.append(',');
                    cols.append(info.getString(1));
                }
            } finally {
                info.close();
            }
            long rows = -1;
            Cursor cnt = db.rawQuery("SELECT COUNT(*) FROM " + q, null);
            try { if (cnt.moveToFirst()) rows = cnt.getLong(0); } finally { cnt.close(); }
            out.append(" [").append(rows).append(" rows] (").append(cols.length() > 240 ? cols.substring(0, 240) + "..." : cols).append(')');
        } catch (Throwable t) {
            out.append(" [unreadable]");
        }
    }
}
