package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import venista.app.R;
import venista.app.dm.DmHistory;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Saved copy of one conversation styled with SAFSATA ULTRA LUXURY dual-mode tokens.
 * Edited messages explicitly show before-edit and after-edit versions when reliably stored.
 */
public class ifl_a_dm_thread extends Activity {

    public static final String EXTRA_THREAD = "thread";
    private final List<DmHistory.Entry> items = new ArrayList<>();
    private BaseAdapter adapter;
    private ListView list;
    private String focused;
    private boolean dark;
    private SafsataStyle.Palette p;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        final String thread = getIntent().getStringExtra(EXTRA_THREAD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(12));

        String shortId = thread == null ? "" : thread.substring(0, Math.min(8, thread.length()));
        root.addView(SafsataStyle.header(this, Txt.s(R.string.ifl_dmt_title), shortId, dark));

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        list.setVerticalScrollBarEnabled(false);

        adapter = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout wrap;
                TextView body;
                if (convert == null) {
                    wrap = new LinearLayout(ifl_a_dm_thread.this);
                    wrap.setOrientation(LinearLayout.VERTICAL);
                    wrap.setPadding(0, 0, 0, dp(8));

                    body = SafsataStyle.text(ifl_a_dm_thread.this, "", 13.5f, p.text, false);
                    body.setLineSpacing(0f, 1.28f);
                    body.setPadding(dp(14), dp(11), dp(14), dp(11));
                    wrap.addView(body, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    wrap.setTag(body);
                    convert = wrap;
                } else {
                    wrap = (LinearLayout) convert;
                    body = (TextView) wrap.getTag();
                }

                DmHistory.Entry e = items.get(i);
                int fill;
                int stroke;
                if (e.id != null && e.id.equals(focused)) {
                    fill = p.accentSoft;
                    stroke = SafsataStyle.withAlpha(p.accent, 0x88);
                } else if (e.status == DmHistory.DELETED) {
                    fill = dark ? 0x26FF453A : 0x16DC2626;
                    stroke = dark ? 0x55FF453A : 0x33DC2626;
                } else if (e.status == DmHistory.EDITED) {
                    fill = dark ? 0x22FFB800 : 0x16D97706;
                    stroke = dark ? 0x55FFB800 : 0x33D97706;
                } else {
                    fill = p.card;
                    stroke = p.stroke;
                }
                GradientDrawable card = SafsataStyle.roundedBg(
                        fill, SafsataStyle.dpF(ifl_a_dm_thread.this, 14), stroke, SafsataStyle.strokePx(ifl_a_dm_thread.this));
                body.setBackground(card);
                body.setTextColor(p.text);
                body.setText(Txt.s(describe(e)));
                return wrap;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, pos, id) -> {
            DmHistory.Entry e = items.get(pos);
            if (e.status == DmHistory.EDITED) showEdits(e);
        });
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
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
                if (focused != null && !items.isEmpty() && items.get(at).status == DmHistory.EDITED) {
                    showEdits(items.get(at));
                }
            });
        }, "IflDmThread").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private static Date when(long ts) {
        return new Date(DmHistory.normalizeMs(ts));
    }

    private String describe(DmHistory.Entry e) {
        boolean ar = SafsataStyle.isArabic();
        String lblBefore = ar ? "قبل التعديل" : Txt.s(R.string.ifl_dmh_before);
        String lblAfter = ar ? "بعد التعديل" : Txt.s(R.string.ifl_dmh_after);

        StringBuilder sb = new StringBuilder();
        if (e.status == DmHistory.DELETED) sb.append(Txt.s(R.string.ifl_dmh_tag_deleted)).append("  ");
        else if (e.status == DmHistory.EDITED) sb.append(Txt.s(R.string.ifl_dmh_tag_edited)).append("  ");
        sb.append(DateFormat.format("yyyy/MM/dd HH:mm", when(e.ts)));
        if (e.sender != null) sb.append("  ·  ").append(e.sender);
        sb.append('\n');

        String cur = e.text == null || e.text.isEmpty() ? "[" + (e.type == null ? "?" : e.type) + "]" : e.text;
        if (e.status == DmHistory.EDITED) {
            if (e.oldText != null) {
                sb.append(lblBefore).append(": ").append(e.oldText).append('\n');
                sb.append(lblAfter).append(": ").append(cur);
            } else {
                sb.append(ar ? "النسخة السابقة غير محفوظة" : "Previous version not captured").append('\n');
                sb.append(lblAfter).append(": ").append(cur);
            }
            sb.append('\n').append(Txt.s(R.string.ifl_dmt_tap_edits));
        } else {
            sb.append(cur);
        }
        return sb.toString();
    }

    private void showEdits(DmHistory.Entry e) {
        boolean ar = SafsataStyle.isArabic();
        String lblBefore = ar ? "قبل التعديل" : Txt.s(R.string.ifl_dmh_before);
        String lblAfter = ar ? "بعد التعديل" : Txt.s(R.string.ifl_dmh_after);

        List<String[]> versions = DmHistory.edits(getApplicationContext(), e.id);
        StringBuilder sb = new StringBuilder();
        if (versions.isEmpty()) {
            sb.append(Txt.s(R.string.ifl_dmt_no_edits));
        } else {
            int n = 1;
            for (String[] v : versions) {
                String stamp = "";
                try {
                    stamp = DateFormat.format("yyyy/MM/dd HH:mm", when(Long.parseLong(v[2]))).toString();
                } catch (Throwable ignored) { }
                sb.append(n++).append(".  ").append(stamp).append('\n');
                sb.append(lblBefore).append(": ").append(v[0] == null ? "" : v[0]).append('\n');
                sb.append(lblAfter).append(": ").append(v[1] == null ? "" : v[1]).append("\n\n");
            }
        }
        int theme = dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        new AlertDialog.Builder(this, theme)
                .setTitle(Txt.s(R.string.ifl_dmt_edits_title))
                .setMessage(Txt.s(sb.toString().trim()))
                .setPositiveButton(Txt.s(android.R.string.ok), null)
                .show();
    }

    private int dp(int v) {
        return SafsataStyle.dp(this, v);
    }
}
