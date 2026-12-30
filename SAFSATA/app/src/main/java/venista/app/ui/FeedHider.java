package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.features.Features;
import venista.app.trace.Trace;

/**
 * Three ways to make Instagram quieter, all chosen in Venista's settings:
 *  - hide bottom tabs (reels, messages, search, create) — the home and profile tabs always stay;
 *  - hide suggested posts and suggested reels in the home feed (posts of accounts not followed,
 *    shown with a "Follow" button or a "Suggested for you" label): their rows are folded away;
 *  - hide numbers: followers, following and posts on profiles, and like counts where Instagram
 *    writes them as text.
 */
public final class FeedHider {
    public static final String PREFS = "ifl_tabs", HIDDEN = "hidden";
    public static final String[] TABS = {"clips_tab", "direct_tab", "search_tab", "creation_tab", "camera_tab"};
    private static boolean installed;

    private FeedHider() {}

    public static Set<String> hiddenTabs(Context c) {
        return new HashSet<>(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(HIDDEN, new HashSet<>()));
    }

    public static void setHiddenTabs(Context c, Set<String> tabs) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(HIDDEN, new HashSet<>(tabs)).apply();
    }

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null) return;
                Watcher w = (Watcher) decor.getTag(0x7f0f1f0c);
                if (w == null) {
                    ViewTreeObserver vto = decor.getViewTreeObserver();
                    if (vto == null || !vto.isAlive()) return;
                    w = new Watcher(a);
                    decor.setTag(0x7f0f1f0c, w);
                    vto.addOnPreDrawListener(w);
                }
                w.tabs = hiddenTabs(a); // settings may have changed
            }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                try {
                    if (a == null || a.getWindow() == null) return;
                    View decor = a.getWindow().getDecorView();
                    if (decor == null) return;
                    Object tag = decor.getTag(0x7f0f1f0c);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f0c, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        Set<String> tabs = new HashSet<>();
        long last;
        int skipped;
        final WeakHashMap<View, int[]> folded = new WeakHashMap<>();
        final WeakHashMap<View, Float> hiddenCounts = new WeakHashMap<>();
        final int follow, secondary;
        final Set<String> noted = new HashSet<>();

        Watcher(Activity a) {
            this.a = a;
            follow = id("inline_follow_button");
            secondary = id("secondary_label");
        }

        int id(String n) { return a.getResources().getIdentifier(n, "id", a.getPackageName()); }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            long now = SystemClock.uptimeMillis();
            if (now - last < 120) return true;
            last = now;
            try {
                View decor = a.getWindow().getDecorView();
                if (decor == null) return true;
                tabs = hiddenTabs(a);
                for (String t : TABS) {
                    int i = id(t);
                    View v = i == 0 ? null : decor.findViewById(i);
                    if (v == null) continue;
                    int want = tabs.contains(t) ? View.GONE : View.VISIBLE;
                    if (v.getVisibility() != want && (want == View.GONE || v.getTag(0x7f0f1f0d) != null)) {
                        v.setVisibility(want);
                        v.setTag(0x7f0f1f0d, want == View.GONE ? Boolean.TRUE : null);
                    }
                }
                boolean sugg = Features.get(a, Features.HIDE_SUGGESTED_POSTS);
                boolean counts = Features.get(a, Features.HIDE_COUNTS);
                // Home feed only (an opened post of an account you do not follow also has a Follow button).
                int feedTabId = id("feed_tab");
                View home = feedTabId == 0 ? null : decor.findViewById(feedTabId);
                boolean onHome = a.getClass().getName().endsWith("InstagramMainActivity") && home != null && home.isSelected();
                if (sugg && onHome) suggested(decor);
                else if (!folded.isEmpty()) { for (View r : new java.util.ArrayList<>(folded.keySet())) unfold(r); }
                if (counts) {
                    counts(decor, 0);
                } else if (!hiddenCounts.isEmpty()) {
                    for (java.util.Map.Entry<View, Float> e : new java.util.ArrayList<>(hiddenCounts.entrySet())) {
                        View v = e.getKey();
                        if (v != null && v.isAttachedToWindow()) {
                            try { v.setAlpha(e.getValue() == null ? 1f : e.getValue()); } catch (Throwable ignored) { }
                        }
                        hiddenCounts.remove(v);
                    }
                }
            } catch (Throwable t) {
                Diag.fail("feed.hider", t);
            }
            skipped = 0;
            return true;
        }

        // ---- suggested posts (shared netego helper, independent from HIDE_REELS_SUGGESTED) ----

        static boolean isNetegoFragment(String resName) {
            return resName != null && (resName.contains("netego") || resName.startsWith("suggested_"));
        }

        private boolean suggested(View decor) {
            boolean changed = false;
            // rows folded earlier that now show a followed account's post (rows are reused)
            for (View r : new java.util.ArrayList<>(folded.keySet())) {
                if (!r.isAttachedToWindow()) { folded.remove(r); continue; }
                if (!isSuggested(r)) { unfold(r); changed = true; }
            }
            java.util.List<View> marks = new java.util.ArrayList<>();
            find(decor, marks, 0);
            for (View m : marks) {
                View row = recyclerRow(m);
                if (row == null || folded.containsKey(row)) continue;
                fold(row);
                changed = true;
                String why = m.getId() == follow ? "follow button" : "suggested label";
                if (noted.add(why)) Trace.step("feed.hider", "suggested post folded (" + why + ")");
            }
            return changed;
        }

        private void find(View v, java.util.List<View> out, int depth) {
            if (depth > 40 || v == null || v.getVisibility() == View.GONE) return;
            if (isMark(v)) { out.add(v); return; }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) find(g.getChildAt(i), out, depth + 1);
            }
        }

        private boolean isMark(View v) {
            int i = v.getId();
            if (i == View.NO_ID) return false;
            if (follow != 0 && i == follow && v.getVisibility() == View.VISIBLE && inFeedHeader(v)) return true;
            if (secondary != 0 && i == secondary) {
                CharSequence d = v.getContentDescription();
                if (d == null && v instanceof TextView) d = ((TextView) v).getText();
                if (d != null && SUGG.matcher(d).find()) return true;
            }
            try {
                String n = v.getResources().getResourceEntryName(i);
                if (isNetegoFragment(n) && !n.contains("clips_netego")) return v.getHeight() > 0;
            } catch (Throwable ignored) { }
            return false;
        }

        private static final java.util.regex.Pattern SUGG = java.util.regex.Pattern.compile("(?i)suggest|اقتراح|مقترح|قد تعجبك|recommended");

        private boolean inFeedHeader(View v) {
            for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
                int i = ((View) p).getId();
                if (i == View.NO_ID) continue;
                try {
                    if ("row_feed_profile_header".equals(((View) p).getResources().getResourceEntryName(i))) return true;
                } catch (Throwable ignored) { }
            }
            return false;
        }

        private boolean isSuggested(View row) {
            java.util.List<View> marks = new java.util.ArrayList<>();
            find(row, marks, 0);
            return !marks.isEmpty();
        }

        private View recyclerRow(View v) {
            View child = v;
            for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
                if (p.getClass().getName().contains("RecyclerView")) return child;
                child = (View) p;
            }
            return null;
        }

        private void fold(View row) {
            if (row == null) return;
            ViewGroup.LayoutParams lp = row.getLayoutParams();
            if (lp == null) return;
            folded.put(row, new int[]{lp.height});
            row.setAlpha(0f);
            row.post(() -> {
                try {
                    if (!folded.containsKey(row) || !row.isAttachedToWindow()) return;
                    ViewGroup.LayoutParams cur = row.getLayoutParams();
                    if (cur != null && cur.height != 1) {
                        cur.height = 1;
                        row.setLayoutParams(cur);
                    }
                } catch (Throwable ignored) { }
            });
        }

        private void unfold(View row) {
            int[] old = folded.remove(row);
            if (row == null) return;
            row.setAlpha(1f);
            if (old == null) return;
            final int targetH = old[0];
            row.post(() -> {
                try {
                    if (folded.containsKey(row) || !row.isAttachedToWindow()) return;
                    ViewGroup.LayoutParams cur = row.getLayoutParams();
                    if (cur != null && cur.height != targetH) {
                        cur.height = targetH;
                        row.setLayoutParams(cur);
                    }
                } catch (Throwable ignored) { }
            });
        }

        // ---- numbers ----

        private void counts(View v, int depth) {
            if (depth > 60 || v == null || v.getVisibility() != View.VISIBLE) return;
            if (v instanceof TextView && v.getId() != View.NO_ID) {
                try {
                    String n = v.getResources().getResourceEntryName(v.getId());
                    boolean number = n.endsWith("_value") && n.startsWith("profile_header_")
                            || n.contains("like_count") || n.contains("likes_count") || n.equals("row_feed_textview_likes")
                            || n.contains("follower_count") || n.contains("following_count");
                    if (number && v.getAlpha() != 0f) {
                        hiddenCounts.put(v, v.getAlpha());
                        v.setAlpha(0f);
                    }
                } catch (Throwable ignored) { }
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) counts(g.getChildAt(i), depth + 1);
            }
        }
    }
}
