package venista.app.activity;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.archive.Archive;
import venista.app.dm.DmHistory;
import venista.app.ui.InfoSheet;
import venista.app.ui.Txt;

/**
 * Venista's archive: downloads with all their steps, deleted and edited messages, and the
 * accounts whose full data was read. Each list exports to a styled HTML page in Downloads.
 */
public class ifl_a_archive extends Activity {
    private static final int BG = 0xFF000000, CARD = 0xFF1C1C1E, LABEL = 0xFF98989F, BLUE = 0xFF0A84FF;
    private LinearLayout list;
    private int tab;

    @Override protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(40), dp(16), dp(12));
        root.addView(text(Txt.s(R.string.ifl_archive_title), 22, Color.WHITE, true));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout tabs = new LinearLayout(this);
        int[] names = {R.string.ifl_archive_downloads, R.string.ifl_archive_messages, R.string.ifl_archive_people, R.string.ifl_archive_visits};
        for (int i = 0; i < names.length; i++) {
            final int t = i;
            TextView chip = chip(Txt.s(names[i]), v -> { tab = t; render(); });
            tabs.addView(chip);
        }
        tabs.addView(chip(Txt.s(R.string.ifl_archive_export), v -> export()));
        hs.addView(tabs);
        root.addView(hs);

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render();
    }

    private static String when(long ms) {
        return new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US).format(new Date(ms));
    }

    /** One entry of the open list: title, subtitle, and what a tap shows. */
    private static final class Item {
        String title, sub, details;
    }

    private List<Item> items() {
        List<Item> out = new ArrayList<>();
        if (tab == 0) {
            for (Archive.Download d : Archive.get(this).downloads()) {
                Item i = new Item();
                i.title = d.title + "  ·  " + d.result;
                i.sub = when(d.at) + (d.size > 0 ? "  ·  " + String.format(Locale.US, "%.1f MB", d.size / 1048576.0) : "") + (d.saved != null ? "\n" + d.saved : "");
                i.details = "time: " + when(d.at) + "\nresult: " + d.result + "\nsaved: " + d.saved + "\nsize: " + d.size + " bytes\nsource: " + d.url + "\n\n" + d.details;
                out.add(i);
            }
        } else if (tab == 1) {
            for (DmHistory.Entry e : DmHistory.load(this, 0)) {
                Item i = new Item();
                boolean del = e.status == DmHistory.DELETED;
                i.title = (del ? "🗑 " : "✏️ ") + (e.text == null || e.text.isEmpty() ? "[" + e.type + "]" : e.text);
                long ts = e.ts > 100_000_000_000_000L ? e.ts / 1000 : e.ts;
                i.sub = when(ts) + (e.oldText != null ? "\n" + Txt.s(R.string.ifl_archive_before) + ": " + e.oldText : "");
                i.details = "type: " + e.type + "\nsent: " + when(ts) + "\nnoticed: " + when(e.at) + "\nthread: " + e.thread + "\nsender: " + e.sender
                        + "\nmessage id: " + e.id + "\ntext: " + e.text + (e.oldText != null ? "\nbefore: " + e.oldText : "");
                out.add(i);
            }
        } else if (tab == 3) {
            for (Archive.Visit v : Archive.get(this).visits()) {
                Item i = new Item();
                boolean search = "search".equals(v.kind);
                i.title = search ? "🔍 " + v.query : "👤 @" + v.username;
                long secs = Math.max(0, (v.left - v.at) / 1000);
                i.sub = when(v.at) + (search ? "" : "  ·  " + Txt.s(R.string.ifl_visit_stayed, secs >= 60 ? (secs / 60) + "m " + (secs % 60) + "s" : secs + "s"))
                        + (v.source != null ? "\n" + v.source : "");
                StringBuilder d = new StringBuilder();
                d.append("{\"kind\":").append(org.json.JSONObject.quote(search ? "search" : "profile visit"))
                        .append(",\"opened\":").append(org.json.JSONObject.quote(when(v.at)));
                if (!search) d.append(",\"closed\":").append(org.json.JSONObject.quote(when(v.left))).append(",\"stayed_seconds\":").append(secs);
                if (v.query != null) d.append(",\"search\":").append(org.json.JSONObject.quote(v.query));
                if (v.source != null) d.append(",\"opened_from\":").append(org.json.JSONObject.quote(v.source));
                if (v.json != null && v.json.startsWith("{")) d.append(",\"details\":").append(v.json);
                d.append('}');
                i.details = d.toString();
                out.add(i);
            }
        } else {
            for (Archive.Person p : Archive.get(this).people()) {
                Item i = new Item();
                i.title = "@" + p.username;
                i.sub = Txt.s(R.string.ifl_archive_seen) + " " + when(p.first) + " → " + when(p.last);
                i.details = p.json;
                out.add(i);
            }
        }
        return out;
    }

    private void render() {
        list.removeAllViews();
        List<Item> all = items();
        if (all.isEmpty()) list.addView(text(Txt.s(R.string.ifl_archive_empty), 14, LABEL, false));
        int n = 0;
        for (Item i : all) {
            if (n++ > 400) break;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            GradientDrawable g = new GradientDrawable();
            g.setColor(CARD);
            g.setCornerRadius(dp(12));
            card.setBackground(g);
            TextView t = text(i.title, 15, Color.WHITE, true);
            t.setMaxLines(3);
            t.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(t);
            card.addView(text(i.sub, 12.5f, LABEL, false));
            card.setOnClickListener(v -> details(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(8);
            list.addView(card, lp);
        }
    }

    private void details(Item i) {
        List<InfoSheet.Row> rows = new ArrayList<>();
        if (tab == 2 || tab == 3) InfoSheet.addJson(i.details, rows);
        else for (String line : i.details.split("\n")) {
            int c = line.indexOf(": ");
            if (c > 0 && c < 20) rows.add(new InfoSheet.Row(line.substring(0, c), line.substring(c + 2), line.length() > 60));
            else if (!line.trim().isEmpty()) rows.add(new InfoSheet.Row("•", line, line.length() > 60));
        }
        InfoSheet.show(this, null, i.title, null, rows, i.details);
    }

    /** The open list as a styled HTML page in Downloads/Venista, then the share sheet. */
    private void export() {
        List<Item> all = items();
        String[] names = {"downloads", "messages", "people", "visits"};
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html dir='auto'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
                .append("<title>Venista ").append(names[tab]).append("</title><style>")
                .append("body{background:#0c1014;color:#f5f5f5;font-family:system-ui,-apple-system,'Segoe UI',Tahoma,sans-serif;margin:0;padding:24px}")
                .append("h1{font-size:22px;margin:0 0 4px}.meta{color:#a8b0b8;font-size:13px;margin-bottom:18px}")
                .append(".card{background:#1a1f24;border-radius:14px;padding:14px 16px;margin:10px 0}")
                .append(".t{font-weight:700;font-size:15px;word-break:break-word}.s{color:#a8b0b8;font-size:12.5px;margin-top:4px;white-space:pre-wrap}")
                .append("details{margin-top:8px}summary{color:#0095f6;cursor:pointer;font-size:13px}pre{white-space:pre-wrap;word-break:break-all;font-size:12px;color:#d7dde3}")
                .append("</style></head><body><h1>Venista · ").append(esc(Txt.s(new int[]{R.string.ifl_archive_downloads, R.string.ifl_archive_messages, R.string.ifl_archive_people, R.string.ifl_archive_visits}[tab])))
                .append("</h1><div class='meta'>").append(when(System.currentTimeMillis())).append(" · ").append(all.size()).append("</div>");
        for (Item i : all) {
            h.append("<div class='card'><div class='t'>").append(esc(i.title)).append("</div><div class='s'>").append(esc(i.sub))
                    .append("</div><details><summary>…</summary><pre>").append(esc(i.details)).append("</pre></details></div>");
        }
        h.append("</body></html>");
        try {
            String name = "Venista_" + names[tab] + "_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".html";
            Uri uri;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "text/html");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Venista");
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                try (OutputStream o = getContentResolver().openOutputStream(uri)) { o.write(h.toString().getBytes(StandardCharsets.UTF_8)); }
            } else {
                Toast.makeText(this, "Android 10+", Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(this, Txt.s(R.string.ifl_archive_exported, "Download/Venista/" + name), Toast.LENGTH_LONG).show();
            Intent s = new Intent(Intent.ACTION_SEND).setType("text/html").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(s, null));
        } catch (Throwable t) {
            Toast.makeText(this, String.valueOf(t), Toast.LENGTH_LONG).show();
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private TextView chip(String s, View.OnClickListener click) {
        TextView c = text(s, 13.5f, Color.WHITE, true);
        c.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(18));
        c.setBackground(g);
        c.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(6);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
