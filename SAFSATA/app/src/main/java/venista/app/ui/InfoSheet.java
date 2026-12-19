package venista.app.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import venista.app.R;

/**
 * An account card in Instagram's own look: a dark bottom sheet with the profile picture, name and
 * @username at the top, then labelled rows (each copies its value on tap), and two buttons.
 */
public final class InfoSheet {
    private static final int BG = 0xFF0C1014, CARD = 0xFF1A1F24, LINE = 0xFF262C31,
            LABEL = 0xFFA8B0B8, TEXT = 0xFFF5F5F5, BLUE = 0xFF0095F6;

    public static final class Row {
        public final String label, value, copy;
        public final boolean multi;
        public Row(String label, String value, boolean multi) { this(label, value, multi, value); }
        /** @param copy what a tap copies (a full link behind a short one) */
        public Row(String label, String value, boolean multi, String copy) {
            this.label = label; this.value = value; this.multi = multi; this.copy = copy;
        }
    }

    private InfoSheet() {}

    public static void show(Activity a, Drawable avatar, String name, String username, List<Row> rows, String copyAll) {
        show(a, avatar, name, username, rows, copyAll, null, null);
    }

    /** With one more full-width button under the others (e.g. save the profile picture). */
    public static void show(Activity a, Drawable avatar, String name, String username, List<Row> rows, String copyAll,
                            String extraLabel, Runnable extra) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        float r = dp(a, 22);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);
        root.setPadding(dp(a, 18), dp(a, 10), dp(a, 18), dp(a, 18));

        // grab handle
        View handle = new View(a);
        GradientDrawable hb = new GradientDrawable();
        hb.setColor(0xFF4A5056);
        hb.setCornerRadius(dp(a, 3));
        handle.setBackground(hb);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(a, 40), dp(a, 4));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        hl.bottomMargin = dp(a, 14);
        root.addView(handle, hl);

        // header
        if (avatar != null) {
            ImageView pic = new ImageView(a);
            Drawable copy = avatar.getConstantState() != null ? avatar.getConstantState().newDrawable().mutate() : avatar;
            pic.setImageDrawable(copy);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setClipToOutline(true);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(CARD);
            pic.setBackground(circle);
            pic.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(a, 76), dp(a, 76));
            pl.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(pic, pl);
        }
        if (!TextUtils.isEmpty(name)) root.addView(centered(a, name, 18, TEXT, true, dp(a, 10)));
        if (!TextUtils.isEmpty(username)) root.addView(centered(a, "@" + username, 14, LABEL, false, dp(a, 2)));

        // rows in a rounded card
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(CARD);
        cb.setCornerRadius(dp(a, 14));
        card.setBackground(cb);
        boolean first = true;
        for (Row row : rows) {
            if (row.value == null || row.value.trim().isEmpty()) continue;
            if (!first) {
                View line = new View(a);
                line.setBackgroundColor(LINE);
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                ll.setMarginStart(dp(a, 14));
                card.addView(line, ll);
            }
            first = false;
            card.addView(row(a, row));
        }
        ScrollView sv = new ScrollView(a) {
            @Override protected void onMeasure(int w, int h) {
                int max = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.55f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        sv.addView(card);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = dp(a, 16);
        root.addView(sv, sl);

        // buttons
        LinearLayout buttons = new LinearLayout(a);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = dp(a, 14);
        root.addView(buttons, bl);
        buttons.addView(button(a, Txt.s(R.string.ifl_text_copy), BLUE, Color.WHITE, v -> { TextActions.copy(a, copyAll); d.dismiss(); }), weight(a, true));
        if (!TextUtils.isEmpty(username)) {
            buttons.addView(button(a, Txt.s(R.string.ifl_account_share), CARD, TEXT, v -> {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType("text/plain");
                s.putExtra(Intent.EXTRA_TEXT, venista.app.sec.Vt.g(7) + username);
                a.startActivity(Intent.createChooser(s, null));
                d.dismiss();
            }), weight(a, false));
        }

        if (extraLabel != null && extra != null) {
            TextView x = button(a, extraLabel, CARD, TEXT, v -> { d.dismiss(); extra.run(); });
            LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            xl.topMargin = dp(a, 8);
            root.addView(x, xl);
        }
        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.windowAnimations = android.R.style.Animation_InputMethod;
            lp.dimAmount = 0.55f;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
    }

    private static View row(Activity a, Row row) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(a, 14), dp(a, 11), dp(a, 14), dp(a, 11));
        TypedValue tv = new TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        if (tv.resourceId != 0) l.setForeground(a.getDrawable(tv.resourceId));
        TextView label = new TextView(a);
        label.setText(row.label);
        label.setTextColor(LABEL);
        label.setTextSize(12.5f);
        l.addView(label);
        TextView value = new TextView(a);
        value.setText(row.value);
        value.setTextColor(TEXT);
        value.setTextSize(15.5f);
        value.setTextIsSelectable(row.multi);
        if (!row.multi) { value.setSingleLine(false); value.setMaxLines(3); value.setEllipsize(TextUtils.TruncateAt.END); }
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vl.topMargin = dp(a, 2);
        l.addView(value, vl);
        l.setOnClickListener(v -> TextActions.copy(a, row.copy));
        return l;
    }

    private static TextView centered(Activity a, String s, float sp, int color, boolean bold, int top) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(t.getTypeface(), Typeface.BOLD);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = top;
        t.setLayoutParams(l);
        return t;
    }

    private static TextView button(Activity a, String s, int bgColor, int textColor, View.OnClickListener click) {
        TextView b = new TextView(a);
        b.setText(s);
        b.setTextColor(textColor);
        b.setTextSize(14.5f);
        b.setTypeface(b.getTypeface(), Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, dp(a, 11), 0, dp(a, 11));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgColor);
        g.setCornerRadius(dp(a, 10));
        b.setBackground(g);
        b.setOnClickListener(click);
        return b;
    }

    private static LinearLayout.LayoutParams weight(Activity a, boolean first) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!first) l.setMarginStart(dp(a, 8));
        return l;
    }

    static int dp(Activity a, float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    /** Adds every field of a JSON text as rows: nested ones as a.b.c, long values cut (a tap copies them whole). */
    public static void addJson(String json, List<Row> rows) {
        if (json == null) return;
        try {
            Object root = new org.json.JSONTokener(json).nextValue();
            flatten(root, "", rows, 0);
        } catch (Throwable t) {
            rows.add(new Row("json", json, true));
        }
    }

    private static String when(long ts) {
        long ms = ts > 100_000_000_000_000L ? ts / 1000 : ts > 100_000_000_000L ? ts : ts * 1000;
        return new java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm:ss", java.util.Locale.US).format(new java.util.Date(ms));
    }

    private static void flatten(Object node, String path, List<Row> rows, int depth) throws Exception {
        if (rows.size() > 160 || depth > 5) return;
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject o = (org.json.JSONObject) node;
            java.util.Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                flatten(o.get(k), path.isEmpty() ? k : path + "." + k, rows, depth + 1);
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray arr = (org.json.JSONArray) node;
            if (arr.length() == 0) return;
            for (int i = 0; i < Math.min(arr.length(), 10); i++) flatten(arr.get(i), path + "[" + i + "]", rows, depth + 1);
        } else if (node != null && node != org.json.JSONObject.NULL) {
            String v = String.valueOf(node);
            if (v.isEmpty() || "false".equals(v) && path.startsWith("is_")) return;
            String shown = v.length() > 120 ? v.substring(0, 70) + "…" + v.substring(v.length() - 30) : v;
            if (v.matches("\\d{10,16}") && (path.endsWith("timestamp") || path.endsWith("_at") || path.endsWith("time"))) shown = when(Long.parseLong(v)) + "  (" + v + ")";
            rows.add(new Row(path, shown, v.length() > 60, v));
        }
    }
}
