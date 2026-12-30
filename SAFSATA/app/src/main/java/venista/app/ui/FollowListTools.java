package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;

import venista.app.R;
import venista.app.features.UserData;
import venista.app.trace.Trace;

/**
 * On followers / following lists: a button that lays out, for every account in the list, what
 * Instagram knows and does not show (id, private, verified, follow status and the rest).
 */
public final class FollowListTools {
    private static boolean installed;

    private FollowListTools() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f08) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(a);
                decor.setTag(0x7f0f1f08, w);
                vto.addOnPreDrawListener(w);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                try {
                    if (a == null || a.getWindow() == null) return;
                    View decor = a.getWindow().getDecorView();
                    if (decor == null) return;
                    Object tag = decor.getTag(0x7f0f1f08);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f08, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final int nameId;
        TextView pill;
        long last;

        Watcher(Activity a) {
            this.a = a;
            nameId = a.getResources().getIdentifier("follow_list_username", "id", a.getPackageName());
        }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            long now = SystemClock.uptimeMillis();
            if (now - last < 400 || nameId == 0) return true;
            last = now;
            try {
                View rawDecor = a.getWindow().getDecorView();
                if (!(rawDecor instanceof ViewGroup)) return true;
                ViewGroup decor = (ViewGroup) rawDecor;
                View any = decor.findViewById(nameId);
                boolean on = any != null && any.isShown();
                if (!on) { if (pill != null) pill.setVisibility(View.GONE); return true; }
                if (pill == null || pill.getParent() == null) {
                    pill = new TextView(a);
                    pill.setText(Txt.s(R.string.ifl_follow_hidden));
                    pill.setTextColor(0xFFFFFFFF);
                    pill.setTextSize(13.5f);
                    pill.setTypeface(pill.getTypeface(), android.graphics.Typeface.BOLD);
                    int p = InfoSheet.dp(a, 14);
                    pill.setPadding(p, InfoSheet.dp(a, 9), p, InfoSheet.dp(a, 9));
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(0xF00095F6);
                    bg.setCornerRadius(InfoSheet.dp(a, 22));
                    pill.setBackground(bg);
                    pill.setElevation(InfoSheet.dp(a, 6));
                    pill.setOnClickListener(v -> {
                        Trace.event("ACT", "SAFSATA button: follow list hidden info");
                        show(a, names(decor));
                    });
                    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                    lp.bottomMargin = InfoSheet.dp(a, 90);
                    decor.addView(pill, lp);
                }
                pill.setVisibility(View.VISIBLE);
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("follow.tools", t);
            }
            return true;
        }

        private List<String> names(View root) {
            LinkedHashSet<String> out = new LinkedHashSet<>();
            collect(root, out, 0);
            return new ArrayList<>(out);
        }

        private void collect(View v, LinkedHashSet<String> out, int depth) {
            if (depth > 90 || v == null || v.getVisibility() != View.VISIBLE) return;
            if (v.getId() == nameId && v instanceof TextView) {
                CharSequence txt = ((TextView) v).getText();
                if (txt != null) out.add(txt.toString().trim());
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out, depth + 1);
            }
        }
    }

    /** Keys that tell most about an account, shown first in each row. */
    private static final String[] KEYS = {"full_name", "pk", "id", "is_private", "is_verified", "followed_by", "following",
            "follows_viewer", "followed_by_viewer", "is_favorite", "has_anonymous_profile_picture", "account_type", "category"};

    static void show(Activity a, List<String> names) {
        List<InfoSheet.Row> rows = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        int known = 0;
        for (String n : names) {
            String json = UserData.json(n);
            StringBuilder sum = new StringBuilder();
            if (json != null) {
                known++;
                try {
                    JSONObject o = new JSONObject(json);
                    JSONObject f = o.optJSONObject("friendship_status");
                    for (String k : KEYS) {
                        Object v = o.opt(k);
                        if (v == null && f != null) v = f.opt(k);
                        if (v == null || v == JSONObject.NULL || String.valueOf(v).isEmpty()) continue;
                        sum.append(k).append(": ").append(v).append('\n');
                    }
                    if (f != null) for (Iterator<String> it = f.keys(); it.hasNext(); ) {
                        String k = it.next();
                        if (sum.indexOf(k + ":") < 0) sum.append(k).append(": ").append(f.opt(k)).append('\n');
                    }
                } catch (Throwable t) {
                    sum.append(json.length() > 200 ? json.substring(0, 200) + "…" : json);
                }
            } else sum.append(Txt.s(R.string.ifl_follow_not_loaded));
            rows.add(new InfoSheet.Row("@" + n, sum.toString().trim(), true, json != null ? json : n));
            all.append("@").append(n).append('\n').append(json != null ? json : "").append("\n\n");
        }
        Trace.step("follow.tools", names.size() + " accounts listed, data for " + known);
        InfoSheet.show(a, null, Txt.s(R.string.ifl_follow_hidden), null, rows, all.toString().trim());
    }
}
