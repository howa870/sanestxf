package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.ui.InfoSheet;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Instagram's MetaConfig overrides (files/mobileconfig/mc_overrides.json).
 * Core actions preserved: import, view content, export to Downloads, remove, restore backup, and restart Instagram.
 * Directory listing and verbose file details removed for a clean, focused interface.
 */
public class ifl_a_metaconfig extends Activity {
    private static final int REQ_IMPORT = 7301;
    private LinearLayout list;
    private boolean dark;
    private SafsataStyle.Palette p;

    private File dir() { return new File(getFilesDir(), "mobileconfig"); }
    private File file() { return new File(dir(), "mc_overrides.json"); }
    private File backup() { return new File(dir(), "mc_overrides.ifl_backup.json"); }

    @Override protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(p.bg);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(list, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(28));
        sv.addView(list);
        setContentView(sv);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private void render() {
        boolean ar = isArabic();
        list.removeAllViews();
        list.addView(SafsataStyle.header(this, Txt.s(R.string.ifl_mc_title), Txt.s(R.string.ifl_mc_desc), dark));

        File f = file();
        LinearLayout now = card(Txt.s(R.string.ifl_mc_current));
        if (f.isFile()) {
            row(now, Txt.s(R.string.ifl_mc_entries), String.valueOf(entries(read(f))));
        } else {
            row(now, ar ? "الحالة" : "Status", Txt.s(R.string.ifl_mc_none));
        }

        LinearLayout acts = card(Txt.s(R.string.ifl_mc_actions));
        acts.addView(primaryBtn(Txt.s(R.string.ifl_mc_import), v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
            startActivityForResult(i, REQ_IMPORT);
        }));
        if (f.isFile()) {
            acts.addView(secondaryBtn(Txt.s(R.string.ifl_mc_view), v -> view()));
            acts.addView(secondaryBtn(Txt.s(R.string.ifl_mc_export), v -> export()));
            acts.addView(dangerBtn(Txt.s(R.string.ifl_mc_remove), v -> confirm(Txt.s(R.string.ifl_mc_remove), () -> {
                copy(f, backup());
                boolean ok = f.delete();
                done(ok);
            })));
        }
        if (backup().isFile()) {
            acts.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restore), v -> confirm(Txt.s(R.string.ifl_mc_restore), () -> done(copy(backup(), f)))));
        }
        acts.addView(secondaryBtn(Txt.s(R.string.ifl_mc_restart), v -> restart()));
    }

    private boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 20 * 1024 * 1024) throw new IllegalArgumentException("file larger than 20 MB");
            }
            String s = bo.toString("UTF-8").trim();
            Object parsed = s.startsWith("[") ? new JSONArray(s) : new JSONObject(s); // must be valid JSON
            if (!dir().isDirectory() && !dir().mkdirs()) throw new IllegalStateException("cannot make files/mobileconfig");
            if (file().isFile()) copy(file(), backup());
            try (OutputStream o = new FileOutputStream(file())) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
            venista.app.trace.Trace.event("ACT", "MetaConfig overrides imported: " + entries(parsed) + " entries");
            Toast.makeText(this, Txt.s(R.string.ifl_mc_imported, String.valueOf(entries(parsed))), Toast.LENGTH_LONG).show();
            render();
            askRestart();
        } catch (Throwable t) {
            new AlertDialog.Builder(this).setTitle(Txt.s(R.string.ifl_mc_bad)).setMessage(String.valueOf(t.getMessage())).setPositiveButton(android.R.string.ok, null).show();
        }
    }

    private void view() {
        Object o = read(file());
        List<InfoSheet.Row> rows = new ArrayList<>();
        String raw = o == null ? "" : o.toString();
        if (o instanceof JSONObject) InfoSheet.addJson(raw, rows);
        else rows.add(new InfoSheet.Row("json", raw.length() > 20000 ? raw.substring(0, 20000) + "…" : raw, true));
        InfoSheet.show(this, null, "mc_overrides.json", null, rows, raw);
    }

    private void export() {
        try {
            if (Build.VERSION.SDK_INT < 29) throw new IllegalStateException("Android 10+");
            String name = "mc_overrides_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".json";
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SAFSATA");
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            try (OutputStream o = getContentResolver().openOutputStream(uri); InputStream in = new FileInputStream(file())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            }
            Toast.makeText(this, Txt.s(R.string.ifl_archive_exported, "Download/SAFSATA/" + name), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t), Toast.LENGTH_LONG).show();
        }
    }

    private void askRestart() {
        new AlertDialog.Builder(this).setMessage(Txt.s(R.string.ifl_mc_restart_q))
                .setPositiveButton(Txt.s(R.string.ifl_mc_restart), (d, w) -> restart())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** Opens Instagram again in a fresh process, so the overrides are read at start. */
    private void restart() {
        Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
        }
        finishAffinity();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void done(boolean ok) {
        Toast.makeText(this, ok ? Txt.s(R.string.ifl_mc_done) : "✗", Toast.LENGTH_SHORT).show();
        render();
        if (ok) askRestart();
    }

    private void confirm(String what, Runnable go) {
        new AlertDialog.Builder(this).setMessage(what + "?").setPositiveButton(android.R.string.ok, (d, w) -> go.run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private static Object read(File f) {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String s = bo.toString("UTF-8").trim();
            return s.startsWith("[") ? new JSONArray(s) : new JSONObject(s);
        } catch (Throwable t) {
            return null;
        }
    }

    /** How many values the file sets (keys of nested objects and items of arrays, counted at the leaves). */
    private static int entries(Object o) {
        if (o instanceof JSONObject) {
            int n = 0;
            JSONObject j = (JSONObject) o;
            for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) {
                Object v = j.opt(it.next());
                n += v instanceof JSONObject || v instanceof JSONArray ? entries(v) : 1;
            }
            return n;
        }
        if (o instanceof JSONArray) {
            int n = 0;
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) { Object v = a.opt(i); n += v instanceof JSONObject || v instanceof JSONArray ? entries(v) : 1; }
            return n;
        }
        return 0;
    }

    private static boolean copy(File from, File to) {
        try (InputStream in = new FileInputStream(from); OutputStream o = new FileOutputStream(to)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- small views ----------------------------------------------------------------------------

    private LinearLayout card(String title) {
        LinearLayout c = SafsataStyle.card(this, dark);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(SafsataStyle.text(this, title, 14f, p.text, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        list.addView(c, lp);
        return c;
    }

    private void row(LinearLayout card, String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(10), 0, dp(2));
        r.addView(SafsataStyle.text(this, label, 13f, p.sub, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(SafsataStyle.text(this, value, 14f, p.text, true));
        card.addView(r);
    }

    private TextView primaryBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.primaryButton(this, label, dark, click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView secondaryBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.secondaryButton(this, label, dark, click);
        t.setMinHeight(dp(42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView dangerBtn(String label, View.OnClickListener click) {
        TextView t = SafsataStyle.dangerButton(this, label, dark, click);
        t.setMinHeight(dp(42));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
