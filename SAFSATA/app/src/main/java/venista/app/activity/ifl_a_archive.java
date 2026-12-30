package venista.app.activity;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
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
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * SAFSATA's archive: downloads, deleted/edited messages, people, and visits.
 * Styled with SAFSATA ULTRA LUXURY dual-mode Light/Dark tokens.
 */
public class ifl_a_archive extends Activity {
    private LinearLayout list;
    private int tab;
    private final TextView[] tabChips = new TextView[5];
    private boolean dark;
    private SafsataStyle.Palette p;

    @Override protected void onCreate(Bundle b) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(b);
        if (!venista.app.features.FeatureVisibility.ARCHIVE_ENABLED) {
            finish();
            return;
        }

        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(12));

        root.addView(SafsataStyle.header(this, Txt.s(R.string.ifl_archive_title), null, dark));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setGravity(Gravity.CENTER_VERTICAL);

        String[] names = {
                Txt.s(R.string.ifl_archive_downloads),
                Txt.s(R.string.ifl_archive_messages),
                Txt.s(R.string.ifl_archive_people),
                Txt.s(R.string.ifl_archive_visits),
                SafsataStyle.isArabic() ? "إشارات القصص" : "Mentions"
        };
        for (int i = 0; i < names.length; i++) {
            final int t = i;
            TextView ch = SafsataStyle.chip(this, names[i], i == tab, dark, v -> {
                tab = t;
                updateChips();
                render();
            });
            tabChips[i] = ch;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            tabs.addView(ch, lp);
        }

        TextView exportBtn = SafsataStyle.secondaryButton(this, Txt.s(R.string.ifl_archive_export), dark, v -> export());
        exportBtn.setMinHeight(dp(SafsataStyle.H_BTN_SECONDARY));
        exportBtn.setTextSize(12.5f);
        tabs.addView(exportBtn);

        hs.addView(tabs);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = dp(12);
        root.addView(hs, hlp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private void updateChips() {
        int selFg = dark ? 0xFF161108 : Color.WHITE;
        for (int i = 0; i < tabChips.length; i++) {
            boolean active = i == tab;
            TextView tv = tabChips[i];
            tv.setTextColor(active ? selFg : p.text);
            tv.setTypeface(SafsataStyle.typeface(active));
            GradientDrawable bg = active
                    ? SafsataStyle.goldGradientBg(this, dark, SafsataStyle.R_BTN_SM, 0, 0)
                    : SafsataStyle.roundedBg(p.surface, SafsataStyle.dpF(this, SafsataStyle.R_BTN_SM), p.stroke, SafsataStyle.hairlinePx(this));
            tv.setBackground(SafsataStyle.ripple(this, bg, SafsataStyle.R_BTN_SM, dark));
        }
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
        } else if (tab == 4) {
            String self = venista.app.features.LocalBadge.selfName;
            for (Archive.StoryMention sm : Archive.get(this).storiesWithMentions()) {
                Item i = new Item();
                boolean mentionsMe = self != null && !self.isEmpty() && containsIgnoreCase(sm.mentions, self);
                i.title = (mentionsMe ? "★ " : "@") + (sm.owner != null && !sm.owner.isEmpty() ? sm.owner : "story")
                        + (mentionsMe ? (SafsataStyle.isArabic() ? " أشار إليك" : " mentioned you") : "");
                StringBuilder ms = new StringBuilder();
                for (int k = 0; k < sm.mentions.size(); k++) {
                    if (k > 0) ms.append(", ");
                    ms.append('@').append(sm.mentions.get(k));
                }
                i.sub = when(sm.at) + "\n" + ms;
                i.details = "owner: @" + sm.owner + "\ncaptured: " + when(sm.at) + "\nmedia: " + sm.mediaId
                        + "\nmentions: " + ms;
                out.add(i);
            }
        } else {
            for (Archive.Person p0 : Archive.get(this).people()) {
                Item i = new Item();
                i.title = "@" + p0.username;
                i.sub = Txt.s(R.string.ifl_archive_seen) + " " + when(p0.first) + " → " + when(p0.last);
                i.details = p0.json;
                out.add(i);
            }
        }
        return out;
    }

    private static boolean containsIgnoreCase(List<String> list, String target) {
        if (list == null || target == null) return false;
        for (String s : list) if (target.equalsIgnoreCase(s)) return true;
        return false;
    }

    private void render() {
        list.removeAllViews();
        List<Item> all = items();
        if (all.isEmpty()) {
            list.addView(SafsataStyle.emptyState(this, Txt.s(R.string.ifl_archive_empty), null, dark));
            return;
        }
        int n = 0;
        for (Item i : all) {
            if (n++ > 400) break;
            LinearLayout card = SafsataStyle.card(this, dark);
            card.setPadding(dp(15), dp(13), dp(15), dp(13));
            TextView t = SafsataStyle.text(this, i.title, 14.5f, p.text, true);
            t.setMaxLines(3);
            t.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(t);

            TextView s = SafsataStyle.text(this, i.sub, 12f, p.sub, false);
            s.setLineSpacing(0f, 1.25f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(4);
            card.addView(s, slp);

            card.setOnClickListener(v -> details(i));
            SafsataStyle.applyPressScale(card);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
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

    /** The open list as a styled HTML page in Download/SAFSATA, then the share sheet. */
    private void export() {
        List<Item> all = items();
        String[] names = {"downloads", "messages", "people", "visits", "mentions"};
        String[] titles = {
                Txt.s(R.string.ifl_archive_downloads), Txt.s(R.string.ifl_archive_messages),
                Txt.s(R.string.ifl_archive_people), Txt.s(R.string.ifl_archive_visits),
                SafsataStyle.isArabic() ? "إشارات القصص" : "Mentions"
        };
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html><html dir='auto'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
                .append("<title>INSTAVION ").append(names[tab]).append("</title><style>")
                .append("body{background:#0f0f12;color:#f4f4f6;font-family:system-ui,-apple-system,'Segoe UI',Tahoma,sans-serif;margin:0;padding:24px}")
                .append("h1{font-size:22px;margin:0 0 4px}.meta{color:#9a9aa4;font-size:13px;margin-bottom:18px}")
                .append(".card{background:#18181d;border:1px solid rgba(255,255,255,.08);border-radius:16px;padding:14px 16px;margin:10px 0}")
                .append(".t{font-weight:700;font-size:15px;word-break:break-word}.s{color:#9a9aa4;font-size:12.5px;margin-top:4px;white-space:pre-wrap}")
                .append("details{margin-top:8px}summary{color:#8b6eff;cursor:pointer;font-size:13px}pre{white-space:pre-wrap;word-break:break-all;font-size:12px;color:#d7dde3}")
                .append("</style></head><body><h1>INSTAVION · ").append(esc(titles[tab]))
                .append("</h1><div class='meta'>").append(when(System.currentTimeMillis())).append(" · ").append(all.size()).append("</div>");
        for (Item i : all) {
            h.append("<div class='card'><div class='t'>").append(esc(i.title)).append("</div><div class='s'>").append(esc(i.sub))
                    .append("</div><details><summary>…</summary><pre>").append(esc(i.details)).append("</pre></details></div>");
        }
        h.append("</body></html>");
        try {
            String name = "INSTAVION_" + names[tab] + "_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".html";
            Uri uri;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "text/html");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/INSTAVION");
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                try (OutputStream o = getContentResolver().openOutputStream(uri)) { o.write(h.toString().getBytes(StandardCharsets.UTF_8)); }
            } else {
                Toast.makeText(this, "Android 10+", Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(this, Txt.s(R.string.ifl_archive_exported, "Download/INSTAVION/" + name), Toast.LENGTH_LONG).show();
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

    private int dp(int v) { return SafsataStyle.dp(this, v); }
}
