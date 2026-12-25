package venista.app.activity;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import venista.app.R;
import venista.app.features.Usage;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Time spent in Instagram: today by part, and the last seven days, as bar charts.
 * Fully synced with SAFSATA ULTRA LUXURY dual-mode Light/Dark palette.
 */
public class ifl_a_usage extends Activity {
    private static final int[] COLORS = {0xFFFF375F, 0xFFFF9F0A, 0xFF0A84FF, 0xFF30D158, 0xFFBF5AF2, 0xFFFFD60A, 0xFF8E8E93};
    private static final int[] NAMES = {R.string.ifl_usage_reels, R.string.ifl_usage_stories, R.string.ifl_usage_messages,
            R.string.ifl_usage_home, R.string.ifl_usage_search, R.string.ifl_usage_profiles, R.string.ifl_usage_other};

    private boolean dark;
    private SafsataStyle.Palette p;

    @Override protected void onCreate(Bundle b) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(b);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(p.bg);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(list, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(24));
        sv.addView(list);
        setContentView(sv);

        list.addView(SafsataStyle.header(this, Txt.s(R.string.ifl_usage_title), null, dark));
        String today = Usage.day(System.currentTimeMillis());
        int[] secs = new int[Usage.PARTS.length];
        int total = 0;
        for (int i = 0; i < secs.length; i++) {
            secs[i] = Usage.get(this, today + "|" + Usage.PARTS[i]);
            total += secs[i];
        }

        LinearLayout t = card(list, Txt.s(R.string.ifl_usage_today));
        t.addView(SafsataStyle.text(this, time(total), 30f, p.text, true));
        TextView opens = SafsataStyle.text(this, Txt.s(R.string.ifl_usage_opens, String.valueOf(Usage.get(this, today + "|opens"))), 13f, p.sub, false);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.topMargin = dp(4);
        t.addView(opens, olp);

        int max = 1;
        for (int s : secs) max = Math.max(max, s);
        for (int i = 0; i < secs.length; i++) {
            if (secs[i] == 0) continue;
            t.addView(bar(Txt.s(NAMES[i]), secs[i], max, COLORS[i]));
        }

        LinearLayout w = card(list, Txt.s(R.string.ifl_usage_week));
        long now = System.currentTimeMillis();
        int[] days = new int[7];
        String[] labels = new String[7];
        int wmax = 1, wsum = 0;
        for (int d = 6; d >= 0; d--) {
            long ms = now - d * 86_400_000L;
            String key = Usage.day(ms);
            int s = 0;
            for (String part : Usage.PARTS) s += Usage.get(this, key + "|" + part);
            days[6 - d] = s;
            labels[6 - d] = new SimpleDateFormat("EEE", Locale.getDefault()).format(new Date(ms));
            wmax = Math.max(wmax, s);
            wsum += s;
        }
        TextView avg = SafsataStyle.text(this, Txt.s(R.string.ifl_usage_avg, time(wsum / 7)), 13f, p.sub, false);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(4);
        w.addView(avg, alp);
        w.addView(new Week(this, days, labels, wmax, p), new LinearLayout.LayoutParams(-1, dp(180)));
    }

    @Override protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private static String time(int s) {
        int h = s / 3600, m = (s % 3600) / 60;
        return h > 0 ? String.format(Locale.US, "%dh %02dm", h, m) : String.format(Locale.US, "%dm %02ds", m, s % 60);
    }

    private View bar(String name, int secs, int max, int color) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(10), 0, 0);
        LinearLayout top = new LinearLayout(this);
        TextView n = SafsataStyle.text(this, name, 13f, p.text, false);
        top.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(SafsataStyle.text(this, time(secs), 12.5f, p.sub, false));
        r.addView(top);
        View bar = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(4));
        bar.setBackground(g);
        LinearLayout holder = new LinearLayout(this);
        holder.setBackground(SafsataStyle.roundedBg(p.surface, dp(4), 0, 0));
        holder.addView(bar, new LinearLayout.LayoutParams(0, dp(8), Math.max(0.02f, secs / (float) max)));
        holder.addView(new View(this), new LinearLayout.LayoutParams(0, dp(8), Math.max(0f, 1f - secs / (float) max)));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(5);
        r.addView(holder, hlp);
        return r;
    }

    /** Seven bars, one per day, with the duration written above. */
    private static final class Week extends View {
        final int[] v; final String[] l; final int max;
        final int accentColor;
        final int mutedBarColor;
        final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Week(Context c, int[] v, String[] l, int max, SafsataStyle.Palette pal) {
            super(c);
            this.v = v;
            this.l = l;
            this.max = max;
            this.accentColor = pal.accent;
            this.mutedBarColor = pal.dark ? 0xFF3A3A46 : 0xFFD2D2DC;
            labelPaint.setColor(pal.sub);
            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setTextSize(11 * c.getResources().getDisplayMetrics().scaledDensity);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float slot = w / v.length;
            float top = labelPaint.getTextSize() * 1.6f;
            float bottom = h - labelPaint.getTextSize() * 1.8f;
            for (int i = 0; i < v.length; i++) {
                float x = slot * i + slot / 2f;
                float bh = (bottom - top) * v[i] / (float) max;
                barPaint.setColor(i == v.length - 1 ? accentColor : mutedBarColor);
                c.drawRoundRect(new RectF(x - slot * 0.28f, bottom - bh, x + slot * 0.28f, bottom), 8, 8, barPaint);
                c.drawText(l[i], x, h - labelPaint.getTextSize() * 0.4f, labelPaint);
                if (v[i] > 0) {
                    String txt = v[i] >= 3600 ? (v[i] / 3600) + "h" + (v[i] % 3600) / 60 : (v[i] / 60) + "m";
                    c.drawText(txt, x, bottom - bh - labelPaint.getTextSize() * 0.4f, labelPaint);
                }
            }
        }
    }

    private LinearLayout card(LinearLayout list, String title) {
        LinearLayout c = SafsataStyle.card(this, dark);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        TextView tv = SafsataStyle.text(this, title, 15.5f, p.text, true);
        tv.setGravity(Gravity.START);
        c.addView(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        list.addView(c, lp);
        return c;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
