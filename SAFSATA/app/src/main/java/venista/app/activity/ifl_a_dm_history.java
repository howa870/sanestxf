package venista.app.activity;

import venista.app.ui.Txt;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import venista.app.R;
import venista.app.dm.DmHistory;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Lists the messages that were deleted or edited by the other person, with the original text. */
public class ifl_a_dm_history extends Activity {

    private final List<DmHistory.Entry> items = new ArrayList<>();
    private BaseAdapter adapter;
    private int filter = 0;
    private TextView empty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#000000"));
        int pad = dp(16);
        root.setPadding(pad, dp(36), pad, pad);

        TextView title = new TextView(this);
        title.setText(Txt.s(R.string.ifl_dmh_title));
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.addView(chip(R.string.ifl_dmh_all, 0));
        bar.addView(chip(R.string.ifl_dmh_deleted, 1));
        bar.addView(chip(R.string.ifl_dmh_edited, 2));
        Button clear = new Button(this);
        clear.setText(Txt.s(R.string.ifl_dmh_clear));
        clear.setOnClickListener(v -> {
            DmHistory.clear(getApplicationContext());
            Toast.makeText(this, Txt.s(R.string.ifl_dmh_cleared), Toast.LENGTH_SHORT).show();
            reload();
        });
        bar.addView(clear);
        root.addView(bar);

        empty = new TextView(this);
        empty.setText(Txt.s(R.string.ifl_dmh_empty));
        empty.setTextColor(Color.parseColor("#98989F"));
        empty.setPadding(0, dp(20), 0, 0);
        root.addView(empty);

        ListView list = new ListView(this);
        list.setDividerHeight(0);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                TextView t = convert instanceof TextView ? (TextView) convert : new TextView(ifl_a_dm_history.this);
                t.setTextColor(Color.parseColor("#F2F2F7"));
                t.setTextSize(14);
                t.setPadding(dp(12), dp(10), dp(12), dp(10));
                t.setBackgroundColor(i % 2 == 0 ? Color.parseColor("#1C1C1E") : Color.parseColor("#000000"));
                t.setTextIsSelectable(false);
                t.setText(Txt.s(describe(items.get(i))));
                return t;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            DmHistory.Entry e = items.get(pos);
            if (e.thread == null) return;
            android.content.Intent it = new android.content.Intent(this, ifl_a_dm_thread.class);
            it.putExtra(ifl_a_dm_thread.EXTRA_THREAD, e.thread);
            startActivity(it);
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adapter != null) reload();
    }

    private Button chip(int res, final int f) {
        Button b = new Button(this);
        b.setText(Txt.s(res));
        b.setOnClickListener(v -> { filter = f; reload(); });
        return b;
    }

    private void reload() {
        new Thread(() -> {
            final List<DmHistory.Entry> data = DmHistory.load(getApplicationContext(), filter);
            runOnUiThread(() -> {
                items.clear();
                items.addAll(data);
                adapter.notifyDataSetChanged();
                empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            });
        }, "IflDmLoad").start();
    }

    private String describe(DmHistory.Entry e) {
        StringBuilder sb = new StringBuilder();
        String when = DateFormat.format("yyyy-MM-dd HH:mm", new Date(e.status == DmHistory.EDITED ? e.at : e.at)).toString();
        sb.append(e.status == DmHistory.DELETED ? Txt.s(R.string.ifl_dmh_tag_deleted) : Txt.s(R.string.ifl_dmh_tag_edited))
                .append("  ").append(when);
        String sent = DateFormat.format("yyyy-MM-dd HH:mm", new Date(e.ts)).toString();
        sb.append("\n").append(Txt.s(R.string.ifl_dmh_sent)).append(' ').append(sent);
        if (e.sender != null) sb.append("  ·  ").append(e.sender);
        sb.append("  ·  ").append(shorten(e.thread, 8));
        sb.append("\n");
        if (e.status == DmHistory.EDITED) {
            sb.append(Txt.s(R.string.ifl_dmh_before)).append(": ").append(e.oldText == null ? "-" : e.oldText).append('\n');
            sb.append(Txt.s(R.string.ifl_dmh_after)).append(": ").append(e.text == null ? "-" : e.text);
        } else {
            sb.append(e.text == null || e.text.isEmpty() ? "[" + (e.type == null ? "?" : e.type) + "]" : e.text);
        }
        return sb.toString();
    }

    private static String shorten(String s, int n) {
        if (s == null) return "?";
        return s.length() <= n ? s : s.substring(0, n);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
