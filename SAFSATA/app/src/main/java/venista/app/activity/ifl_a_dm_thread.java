package venista.app.activity;

import venista.app.ui.Txt;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import venista.app.R;
import venista.app.dm.DmHistory;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * The saved copy of one conversation. Deleted messages have a red background; tap an edited
 * message to see every earlier version of it.
 */
public class ifl_a_dm_thread extends Activity {

    public static final String EXTRA_THREAD = "thread";
    private final List<DmHistory.Entry> items = new ArrayList<>();
    private BaseAdapter adapter;
    private ListView list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);
        final String thread = getIntent().getStringExtra(EXTRA_THREAD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#000000"));
        int pad = dp(12);
        root.setPadding(pad, dp(36), pad, pad);

        TextView title = new TextView(this);
        title.setText(Txt.s(Txt.s(R.string.ifl_dmt_title) + "  " + (thread == null ? "" : thread.substring(0, Math.min(8, thread.length())))));
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        list = new ListView(this);
        list.setDividerHeight(dp(4));
        list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                TextView t = convert instanceof TextView ? (TextView) convert : new TextView(ifl_a_dm_thread.this);
                DmHistory.Entry e = items.get(i);
                t.setTextSize(14);
                t.setPadding(dp(12), dp(8), dp(12), dp(8));
                t.setTextColor(Color.parseColor("#F2F2F7"));
                int bg = e.status == DmHistory.DELETED ? Color.parseColor("#5A1E22")
                        : e.status == DmHistory.EDITED ? Color.parseColor("#3D3418") : Color.parseColor("#1C1C1E");
                t.setBackgroundColor(bg);
                if (e.id != null && e.id.equals(focused)) t.setBackgroundColor(Color.parseColor("#1F4E79"));
                t.setText(Txt.s(describe(e)));
                return t;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            DmHistory.Entry e = items.get(pos);
            if (e.status == DmHistory.EDITED) showEdits(e);
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        new Thread(() -> {
            final List<DmHistory.Entry> data = DmHistory.loadThread(getApplicationContext(), thread);
            runOnUiThread(() -> {
                items.clear();
                items.addAll(data);
                adapter.notifyDataSetChanged();
                int at = Math.max(0, items.size() - 1);
                String focus = getIntent().getStringExtra("focus");
                if (focus != null) {
                    for (int k = 0; k < items.size(); k++) {
                        if (focus.equals(items.get(k).id)) { at = k; focused = focus; break; }
                    }
                }
                list.setSelection(Math.max(0, at - 2));
                adapter.notifyDataSetChanged();
                if (focused != null && items.get(at).status == DmHistory.EDITED) showEdits(items.get(at));
            });
        }, "IflDmThread").start();
    }

    private String focused;

    /** Instagram stores times in microseconds; older rows may hold milliseconds. */
    private static Date when(long ts) {
        return new Date(ts > 100_000_000_000_000L ? ts / 1000 : ts);
    }

    private String describe(DmHistory.Entry e) {
        StringBuilder sb = new StringBuilder();
        if (e.status == DmHistory.DELETED) sb.append(Txt.s(R.string.ifl_dmh_tag_deleted)).append("  ");
        else if (e.status == DmHistory.EDITED) sb.append(Txt.s(R.string.ifl_dmh_tag_edited)).append("  ");
        sb.append(DateFormat.format("yyyy/MM/dd HH:mm", when(e.ts)));
        if (e.sender != null) sb.append("  ·  ").append(e.sender);
        sb.append('\n');
        sb.append(e.text == null || e.text.isEmpty() ? "[" + (e.type == null ? "?" : e.type) + "]" : e.text);
        if (e.status == DmHistory.EDITED) sb.append("\n").append(Txt.s(R.string.ifl_dmt_tap_edits));
        return sb.toString();
    }

    private void showEdits(DmHistory.Entry e) {
        List<String[]> versions = DmHistory.edits(getApplicationContext(), e.id);
        StringBuilder sb = new StringBuilder();
        if (versions.isEmpty()) {
            sb.append(Txt.s(R.string.ifl_dmt_no_edits));
        } else {
            int n = 1;
            for (String[] v : versions) {
                sb.append(n++).append(".  ").append(DateFormat.format("yyyy/MM/dd HH:mm", new Date(Long.parseLong(v[2])))).append('\n');
                sb.append(Txt.s(R.string.ifl_dmh_before)).append(": ").append(v[0]).append('\n');
                sb.append(Txt.s(R.string.ifl_dmh_after)).append(": ").append(v[1]).append("\n\n");
            }
        }
        new AlertDialog.Builder(this).setTitle(Txt.s(R.string.ifl_dmt_edits_title)).setMessage(Txt.s(sb.toString().trim()))
                .setPositiveButton(Txt.s(android.R.string.ok), null).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
