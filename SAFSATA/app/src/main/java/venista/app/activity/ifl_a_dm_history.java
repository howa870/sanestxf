package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import venista.app.R;
import venista.app.dm.DmHistory;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Lists messages that were deleted or edited by the other person, with the original text.
 * Styled with SAFSATA ULTRA LUXURY dual-mode Light/Dark tokens.
 */
public class ifl_a_dm_history extends Activity {

    private final List<DmHistory.Entry> items = new ArrayList<>();
    private BaseAdapter adapter;
    private int filter = 0;
    private View emptyBox;
    private ListView list;
    private final TextView[] chips = new TextView[3];
    private boolean dark;
    private SafsataStyle.Palette p;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(savedInstanceState);

        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(12));

        root.addView(SafsataStyle.header(this, Txt.s(R.string.ifl_dmh_title), null, dark));

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        int[] labels = {R.string.ifl_dmh_all, R.string.ifl_dmh_deleted, R.string.ifl_dmh_edited};
        for (int i = 0; i < labels.length; i++) {
            final int f = i;
            TextView ch = SafsataStyle.chip(this, Txt.s(labels[i]), i == filter, dark, v -> {
                filter = f;
                updateChips();
                reload();
            });
            chips[i] = ch;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            bar.addView(ch, lp);
        }

        TextView clear = SafsataStyle.dangerButton(this, Txt.s(R.string.ifl_dmh_clear), dark, v -> {
            boolean ar = SafsataStyle.isArabic();
            SafsataStyle.confirm(
                    this,
                    ar ? "مسح سجل الرسائل المحذوفة؟" : "Clear deleted message log?",
                    ar ? "سيتم حذف جميع الرسائل المحذوفة والمعدّلة المحفوظة نهائياً ولا يمكن التراجع عن ذلك."
                            : "All saved deleted and edited messages will be permanently removed. This cannot be undone.",
                    ar ? "مسح الكل" : "Clear all",
                    true,
                    () -> {
                        DmHistory.clear(getApplicationContext());
                        Toast.makeText(this, Txt.s(R.string.ifl_dmh_cleared), Toast.LENGTH_SHORT).show();
                        reload();
                    });
        });
        clear.setMinHeight(dp(SafsataStyle.H_BTN_SECONDARY));
        clear.setPadding(dp(14), dp(7), dp(14), dp(7));
        clear.setTextSize(12.5f);
        bar.addView(clear);

        hsv.addView(bar);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = dp(12);
        root.addView(hsv, blp);

        emptyBox = SafsataStyle.emptyState(this, Txt.s(R.string.ifl_dmh_empty), null, dark);
        emptyBox.setVisibility(View.GONE);
        root.addView(emptyBox);

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(android.R.color.transparent);
        list.setVerticalScrollBarEnabled(false);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout wrap;
                TextView badge;
                TextView meta;
                TextView body;
                if (convert == null) {
                    wrap = new LinearLayout(ifl_a_dm_history.this);
                    wrap.setOrientation(LinearLayout.VERTICAL);
                    wrap.setPadding(0, 0, 0, dp(10));

                    LinearLayout card = SafsataStyle.card(ifl_a_dm_history.this, dark);
                    card.setPadding(dp(14), dp(13), dp(14), dp(13));

                    LinearLayout top = new LinearLayout(ifl_a_dm_history.this);
                    top.setOrientation(LinearLayout.HORIZONTAL);
                    top.setGravity(Gravity.CENTER_VERTICAL);
                    badge = SafsataStyle.text(ifl_a_dm_history.this, "", 11f, p.accent, true);
                    badge.setPadding(dp(8), dp(3), dp(8), dp(3));
                    top.addView(badge);
                    meta = SafsataStyle.text(ifl_a_dm_history.this, "", 11f, p.sub, false);
                    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    mlp.setMarginStart(dp(8));
                    top.addView(meta, mlp);
                    card.addView(top);

                    body = SafsataStyle.text(ifl_a_dm_history.this, "", 13.5f, p.text, false);
                    body.setLineSpacing(0f, 1.25f);
                    LinearLayout.LayoutParams bdLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bdLp.topMargin = dp(8);
                    card.addView(body, bdLp);

                    wrap.addView(card, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    wrap.setTag(new TextView[]{badge, meta, body});
                    convert = wrap;
                }
                wrap = (LinearLayout) convert;
                TextView[] views = (TextView[]) wrap.getTag();
                DmHistory.Entry e = items.get(i);
                boolean isDel = e.status == DmHistory.DELETED;
                views[0].setText(isDel ? Txt.s(R.string.ifl_dmh_tag_deleted) : Txt.s(R.string.ifl_dmh_tag_edited));
                int bg = isDel ? (dark ? 0x24FF453A : 0x16DC2626) : p.accentSoft;
                int fg = isDel ? p.danger : p.accent;
                views[0].setTextColor(fg);
                views[0].setBackground(SafsataStyle.roundedBg(bg, SafsataStyle.dpF(ifl_a_dm_history.this, 7), 0, 0));

                String when = DateFormat.format("yyyy-MM-dd HH:mm", new Date(e.at)).toString();
                StringBuilder m = new StringBuilder(when);
                if (e.sender != null) m.append(" · ").append(e.sender);
                m.append(" · ").append(shorten(e.thread, 8));
                views[1].setText(m.toString());

                views[2].setText(Txt.s(bodyText(e)));
                return wrap;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, pos, id) -> {
            DmHistory.Entry e = items.get(pos);
            if (e.thread == null) return;
            Intent it = new Intent(this, ifl_a_dm_thread.class);
            it.putExtra(ifl_a_dm_thread.EXTRA_THREAD, e.thread);
            startActivity(it);
        });
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
            return;
        }
        if (adapter != null) reload();
    }

    private void updateChips() {
        for (int i = 0; i < chips.length; i++) {
            boolean active = i == filter;
            TextView tv = chips[i];
            tv.setTextColor(active ? Color.WHITE : p.text);
            tv.setTypeface(SafsataStyle.typeface(active));
            GradientDrawable bg = active
                    ? SafsataStyle.roundedBg(p.accent, SafsataStyle.dpF(this, SafsataStyle.R_BTN_SM), 0, 0)
                    : SafsataStyle.roundedBg(p.surface, SafsataStyle.dpF(this, SafsataStyle.R_BTN_SM), p.stroke, SafsataStyle.hairlinePx(this));
            tv.setBackground(SafsataStyle.ripple(this, bg, SafsataStyle.R_BTN_SM, dark));
        }
    }

    private void reload() {
        new Thread(() -> {
            final List<DmHistory.Entry> data = DmHistory.load(getApplicationContext(), filter);
            runOnUiThread(() -> {
                items.clear();
                items.addAll(data);
                adapter.notifyDataSetChanged();
                boolean empty = items.isEmpty();
                emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
                list.setVisibility(empty ? View.GONE : View.VISIBLE);
            });
        }, "IflDmLoad").start();
    }

    private String bodyText(DmHistory.Entry e) {
        boolean ar = SafsataStyle.isArabic();
        StringBuilder sb = new StringBuilder();
        String sent = DateFormat.format("yyyy-MM-dd HH:mm", new Date(DmHistory.normalizeMs(e.ts))).toString();
        sb.append(Txt.s(R.string.ifl_dmh_sent)).append(' ').append(sent).append('\n');
        if (e.status == DmHistory.EDITED) {
            String before = e.oldText != null ? e.oldText : (ar ? "غير محفوظة" : "Not captured");
            String after = e.text != null ? e.text : (ar ? "غير متاح" : "Unavailable");
            sb.append(ar ? "قبل التعديل" : Txt.s(R.string.ifl_dmh_before)).append(": ").append(before).append('\n');
            sb.append(ar ? "بعد التعديل" : Txt.s(R.string.ifl_dmh_after)).append(": ").append(after);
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
        return SafsataStyle.dp(this, v);
    }
}
