package venista.app.activity;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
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
import venista.app.ui.Txt;

/** Time spent in Instagram: today by part, and the last seven days, as bar charts. */
public class ifl_a_usage extends Activity {
    private static final int BG = 0xFF0C1014, CARD = 0xFF1A1F24, LABEL = 0xFFA8B0B8, BLUE = 0xFF0095F6;
    private static final int[] COLORS = {0xFFE1306C, 0xFFF77737, 0xFF0095F6, 0xFF2ECC71, 0xFF9B59B6, 0xFFF1C40F, 0xFF7F8C8D};
    private static final int[] NAMES = {R.string.ifl_usage_reels, R.string.ifl_usage_stories, R.string.ifl_usage_messages,
            R.string.ifl_usage_home, R.string.ifl_usage_search, R.string.ifl_usage_profiles, R.string.ifl_usage_other};

    @Override protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(40), dp(16), dp(24));
        sv.addView(list);
        setContentView(sv);

        list.addView(text(Txt.s(R.string.ifl_usage_title), 22, Color.WHITE, true));
        String today = Usage.day(System.currentTimeMillis());
        int[] secs = new int[Usage.PARTS.length];
        int total = 0;
        for (int i = 0; i < secs.length; i++) { secs[i] = Usage.get(this, today + "|" + Usage.PARTS[i]); total += secs[i]; }

        LinearLayout t = card(list, Txt.s(R.string.ifl_usage_today));
        t.addView(text(time(total), 30, Color.WHITE, true));
        t.addView(text(Txt.s(R.string.ifl_usage_opens, String.valueOf(Usage.get(this, today + "|opens"))), 13, LABEL, false));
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
            for (String p : Usage.PARTS) s += Usage.get(this, key + "|" + p);
            days[6 - d] = s;
            labels[6 - d] = new SimpleDateFormat("EEE", Locale.getDefault()).format(new Date(ms));
            wmax = Math.max(wmax, s);
            wsum += s;
        }
        w.addView(text(Txt.s(R.string.ifl_usage_avg, time(wsum / 7)), 13, LABEL, false));
        w.addView(new Week(this, days, labels, wmax), new LinearLayout.LayoutParams(-1, dp(180)));
    }

    private static String time(int s) {
        int h = s / 3600, m = (s % 3600) / 60;
        return h > 0 ? String.format(Locale.US, "%dh %02dm", h, m) : String.format(Locale.US, "%dm %02ds", m, s % 60);
    }

    private View bar(String name, int secs, int max, int color) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(8), 0, 0);
        LinearLayout top = new LinearLayout(this);
        TextView n = text(name, 13, Color.WHITE, false);
        top.addView(n, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(text(time(secs), 13, LABEL, false));
        r.addView(top);
        View bar = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(4));
        bar.setBackground(g);
        LinearLayout holder = new LinearLayout(this);
        holder.addView(bar, new LinearLayout.LayoutParams(0, dp(8), Math.max(0.02f, secs / (float) max)));
        holder.addView(new View(this), new LinearLayout.LayoutParams(0, dp(8), Math.max(0f, 1f - secs / (float) max)));
        r.addView(holder, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    /** Seven bars, one per day, with the hours written above. */
    private static final class Week extends View {
        final int[] v; final String[] l; final int max;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
        Week(Context c, int[] v, String[] l, int max) {
            super(c);
            this.v = v; this.l = l; this.max = max;
            t.setColor(LABEL);
            t.setTextAlign(Paint.Align.CENTER);
            t.setTextSize(11 * c.getResources().getDisplayMetrics().scaledDensity);
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), slot = w / v.length, top = t.getTextSize() * 1.6f, bottom = h - t.getTextSize() * 1.8f;
            for (int i = 0; i < v.length; i++) {
                float x = slot * i + slot / 2f, bh = (bottom - top) * v[i] / (float) max;
                p.setColor(i == v.length - 1 ? BLUE : 0xFF3A4450);
                c.drawRoundRect(new RectF(x - slot * 0.28f, bottom - bh, x + slot * 0.28f, bottom), 8, 8, p);
                c.drawText(l[i], x, h - t.getTextSize() * 0.4f, t);
                if (v[i] > 0) c.drawText(v[i] >= 3600 ? (v[i] / 3600) + "h" + (v[i] % 3600) / 60 : (v[i] / 60) + "m", x, bottom - bh - t.getTextSize() * 0.4f, t);
            }
        }
    }

    private LinearLayout card(LinearLayout list, String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(14));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(14));
        c.setBackground(g);
        c.addView(text(title, 16, Color.WHITE, true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        list.addView(c, lp);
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
