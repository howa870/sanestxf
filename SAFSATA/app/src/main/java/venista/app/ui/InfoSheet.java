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
        public final boolean isSection;
        public Row(String label, String value, boolean multi) { this(label, value, multi, value, false); }
        /** @param copy what a tap copies (a full link behind a short one) */
        public Row(String label, String value, boolean multi, String copy) {
            this(label, value, multi, copy, false);
        }
        private Row(String label, String value, boolean multi, String copy, boolean isSection) {
            this.label = label; this.value = value; this.multi = multi; this.copy = copy; this.isSection = isSection;
        }
        public static Row section(String title) {
            return new Row(title == null ? "" : title, "", false, "", true);
        }
    }

    private static java.lang.ref.WeakReference<Dialog> activeRef;

    private InfoSheet() {}

    public static boolean isShowing() {
        Dialog d = activeRef == null ? null : activeRef.get();
        return d != null && d.isShowing();
    }

    public static void dismiss() {
        Dialog d = activeRef == null ? null : activeRef.get();
        activeRef = null;
        if (d != null) {
            try { if (d.isShowing()) d.dismiss(); } catch (Throwable ignored) { }
        }
    }

    public static void show(Activity a, Drawable avatar, String name, String username, List<Row> rows, String copyAll) {
        show(a, avatar, name, username, rows, copyAll, null, null);
    }

    /** With one more full-width button under the others (e.g. save the profile picture). */
    public static void show(Activity a, Drawable avatar, String name, String username, List<Row> rows, String copyAll,
                            String extraLabel, Runnable extra) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        TextActions.dismiss();
        dismiss();
        final boolean dark = SafsataStyle.isDark(a);
        final SafsataStyle.Palette p = SafsataStyle.palette(dark);

        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(SafsataStyle.sheetBg(a, dark));
        root.setPadding(dp(a, 18), dp(a, 12), dp(a, 18), dp(a, 20));

        root.addView(SafsataStyle.dialogHandle(a, dark));

        // header
        if (avatar != null) {
            ImageView pic = new ImageView(a);
            Drawable copy = avatar.getConstantState() != null ? avatar.getConstantState().newDrawable().mutate() : avatar;
            pic.setImageDrawable(copy);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setClipToOutline(true);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(p.surface);
            circle.setStroke(SafsataStyle.strokePx(a), p.stroke);
            pic.setBackground(circle);
            pic.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(a, 72), dp(a, 72));
            pl.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(pic, pl);
        }
        if (!TextUtils.isEmpty(name)) root.addView(centered(a, name, 18, p.text, true, dp(a, 10)));
        if (!TextUtils.isEmpty(username)) root.addView(centered(a, "@" + username, 13, p.sub, false, dp(a, 3)));

        // rows in a rounded card
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(SafsataStyle.roundedBg(p.surface, SafsataStyle.dpF(a, SafsataStyle.R_CARD), p.stroke, SafsataStyle.strokePx(a)));
        card.setClipToOutline(true);
        boolean first = true;
        boolean prevWasSection = false;
        for (Row row : rows) {
            if (row.isSection) {
                if (!first) card.addView(SafsataStyle.divider(a, dark, 0));
                card.addView(sectionRow(a, row.label, p, dark));
                first = false;
                prevWasSection = true;
                continue;
            }
            if (row.value == null || row.value.trim().isEmpty()) continue;
            if (!first && !prevWasSection) {
                card.addView(SafsataStyle.divider(a, dark, 14));
            }
            first = false;
            prevWasSection = false;
            card.addView(row(a, row, p, dark));
        }
        ScrollView sv = new ScrollView(a) {
            @Override protected void onMeasure(int w, int h) {
                int max = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.55f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        sv.setVerticalScrollBarEnabled(false);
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
        buttons.addView(SafsataStyle.primaryButton(a, Txt.s(R.string.ifl_text_copy), dark, v -> {
            TextActions.copy(a, copyAll);
            d.dismiss();
        }), weight(a, true));
        if (!TextUtils.isEmpty(username)) {
            TextView share = SafsataStyle.secondaryButton(a, Txt.s(R.string.ifl_account_share), dark, v -> {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType("text/plain");
                s.putExtra(Intent.EXTRA_TEXT, venista.app.sec.Vt.g(7) + username);
                a.startActivity(Intent.createChooser(s, null));
                d.dismiss();
            });
            share.setMinHeight(dp(a, SafsataStyle.H_BTN_PRIMARY));
            buttons.addView(share, weight(a, false));
        }

        if (extraLabel != null && extra != null) {
            TextView x = SafsataStyle.secondaryButton(a, extraLabel, dark, v -> {
                d.dismiss();
                extra.run();
            });
            x.setMinHeight(dp(a, 44));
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
            lp.dimAmount = dark ? 0.55f : 0.35f;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        activeRef = new java.lang.ref.WeakReference<>(d);
        d.setOnDismissListener(x -> {
            Dialog cur = activeRef == null ? null : activeRef.get();
            if (cur == x) activeRef = null;
        });
        d.show();
    }

    private static View sectionRow(Activity a, String title, SafsataStyle.Palette p, boolean dark) {
        TextView tv = SafsataStyle.text(a, title, 11.5f, p.accent, true);
        tv.setBackgroundColor(p.accentSoft);
        tv.setPadding(dp(a, 14), dp(a, 9), dp(a, 14), dp(a, 7));
        if (android.os.Build.VERSION.SDK_INT >= 21) tv.setLetterSpacing(0.03f);
        return tv;
    }

    private static View row(Activity a, Row row, SafsataStyle.Palette p, boolean dark) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(a, 14), dp(a, 11), dp(a, 14), dp(a, 11));
        l.setBackground(SafsataStyle.ripple(a, new ColorDrawable(Color.TRANSPARENT), 0, dark));
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = SafsataStyle.text(a, row.label, 12f, p.sub, false);
        head.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (row.copy != null && !row.copy.isEmpty()) {
            TextView hint = SafsataStyle.text(a, SafsataStyle.isArabic() ? "نسخ" : "Copy", 10.5f, p.sub, false);
            hint.setAlpha(0.65f);
            head.addView(hint);
        }
        l.addView(head);
        TextView value = SafsataStyle.text(a, row.value, 14.5f, p.text, true);
        value.setTextIsSelectable(row.multi);
        if (!row.multi) { value.setSingleLine(false); value.setMaxLines(3); value.setEllipsize(TextUtils.TruncateAt.END); }
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vl.topMargin = dp(a, 3);
        l.addView(value, vl);
        if (row.copy != null && !row.copy.isEmpty()) {
            l.setOnClickListener(v -> TextActions.copy(a, row.copy));
        }
        return l;
    }

    private static TextView centered(Activity a, String s, float sp, int color, boolean bold, int top) {
        TextView t = SafsataStyle.text(a, s, sp, color, bold);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        if (bold) t.setTypeface(SafsataStyle.typeface(true), Typeface.BOLD);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = top;
        t.setLayoutParams(l);
        return t;
    }

    private static TextView button(Activity a, String s, int bgColor, int textColor, View.OnClickListener click) {
        TextView b = SafsataStyle.text(a, s, 14f, textColor, true);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        b.setPadding(0, dp(a, 11), 0, dp(a, 11));
        b.setBackground(SafsataStyle.roundedBg(bgColor, SafsataStyle.dpF(a, SafsataStyle.R_BTN), 0, 0));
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
