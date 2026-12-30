package venista.app.media;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.features.Features;

/**
 * Folds Threads cards out of the feed ("Threads in feed": a row of tifu_media_layout cards with a
 * header). Checked right before each frame is drawn, so a card never flashes and a recycled row
 * that now holds a normal post is given its height back before it is shown.
 */
public final class ThreadsHider {
    private static boolean installed;
    private static final WeakHashMap<View, int[]> FOLDED = new WeakHashMap<>();

    private ThreadsHider() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().endsWith("InstagramMainActivity")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f01) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(a, decor);
                decor.setTag(0x7f0f1f01, w);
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
                    Object tag = decor.getTag(0x7f0f1f01);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f01, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final View decor;
        final int tifu, list;
        int folds;
        int skipped;

        Watcher(Activity a, View decor) {
            this.a = a;
            this.decor = decor;
            tifu = a.getResources().getIdentifier("tifu_media_layout", "id", a.getPackageName());
            list = a.getResources().getIdentifier("list", "id", a.getPackageName());
        }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null || decor == null) return true;
            try {
                boolean on = Features.hideThreads();
                // give rows back their height when they no longer hold a Threads card
                for (View row : new ArrayList<>(FOLDED.keySet())) {
                    if (row == null || !row.isAttachedToWindow()) { FOLDED.remove(row); continue; }
                    if (!on || !threadsUnit(row)) {
                        unfold(row);
                    }
                }
                if (on && list != 0) {
                    // several views carry the id "list" (other tabs keep theirs): every shown one
                    for (View l : lists()) {
                        ViewGroup g = (ViewGroup) l;
                        for (int i = 0; i < g.getChildCount(); i++) {
                            View row = g.getChildAt(i);
                            if (row != null && !FOLDED.containsKey(row) && threadsUnit(row)) {
                                fold(row);
                            }
                        }
                    }
                }
                profilePass();
                skipped = 0;
                return true;
            } catch (Throwable t) {
                Diag.fail("threads.error", t);
                skipped = 0;
                return true;
            }
        }

        /**
         * A feed row that is a Threads unit: it holds a Threads card (tifu), or its header says
         * Threads ("Get Threads" / "الحصول على ثريدز" button, "Threads" title). The carousel's own
         * cards are recycled as it scrolls, so the card alone came and went and the unit reappeared.
         */
        private long listsAt;
        private final List<View> listsCache = new ArrayList<>();

        private List<View> lists() {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - listsAt > 500) {
                listsAt = now;
                listsCache.clear();
                findLists(decor, 0);
            }
            List<View> out = new ArrayList<>();
            for (View v : listsCache) if (v.isShown()) out.add(v);
            return out;
        }

        private void findLists(View v, int depth) {
            if (depth > 70 || v.getVisibility() != View.VISIBLE) return;
            if (v.getId() == list && v instanceof ViewGroup) { listsCache.add(v); return; }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) findLists(g.getChildAt(i), depth + 1);
            }
        }

        private boolean threadsUnit(View row) {
            if (tifu != 0 && row.findViewById(tifu) != null) return true;
            return threadsHeader(row, 0);
        }

        private static boolean threadsHeader(View v, int depth) {
            if (depth > 5 || v.getVisibility() != View.VISIBLE) return false;
            if (v instanceof android.widget.TextView) {
                android.widget.TextView t = (android.widget.TextView) v;
                if (t.length() < 30 && isThreadsPromo(t.getText())) return true;
            }
            if (v.getContentDescription() != null && v.getContentDescription().length() < 40 && isThreadsPromo(v.getContentDescription())) return true;
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0, n = Math.min(g.getChildCount(), 8); i < n; i++) if (threadsHeader(g.getChildAt(i), depth + 1)) return true;
            }
            return false;
        }

        private static boolean isThreadsPromo(CharSequence c) {
            if (c == null) return false;
            String s = c.toString().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ").trim();
            if (s.isEmpty()) return false;
            return s.equals("threads") || s.equals("ثريدز")
                    || s.contains("get threads") || s.contains("open threads")
                    || s.contains("from threads") || s.contains("threads for instagram")
                    || s.contains("threads.net") || s.contains("threads.com")
                    || s.contains("احصل على ثريدز") || s.contains("الحصول على ثريدز")
                    || s.contains("افتح ثريدز") || s.contains("من ثريدز")
                    || s.contains("تطبيق ثريدز");
        }

        // ---- profile: Threads badge / chip / link ----------------------------------------------

        private long lastProfile;
        private final WeakHashMap<View, Boolean> gone = new WeakHashMap<>();

        /** Hides every Threads entry on profiles (the chip under the bio, the Threads badge and link). */
        private boolean profilePass() {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastProfile < 400) return false;
            lastProfile = now;
            boolean on = Features.get(decor.getContext(), Features.HIDE_THREADS_PROFILE);
            boolean changed = false;
            if (!on) {
                for (View v : new ArrayList<>(gone.keySet())) { v.setVisibility(View.VISIBLE); changed = true; }
                gone.clear();
                return changed;
            }
            ArrayList<View> found = new ArrayList<>();
            collect(decor, found, 0);
            for (View v : found) {
                if (gone.containsKey(v)) continue;
                v.setVisibility(View.GONE);
                gone.put(v, Boolean.TRUE);
                changed = true;
                String id = "-";
                try { if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId()); } catch (Throwable ignored) { }
                Diag.note("threads.profile", "hidden " + v.getClass().getSimpleName() + "#" + id);
            }
            return changed;
        }

        private static boolean threadsWord(CharSequence c) {
            if (c == null) return false;
            String s = c.toString().toLowerCase(java.util.Locale.ROOT);
            return s.contains("threads") || s.contains("ثريدز") || s.contains("threads.net") || s.contains("threads.com");
        }

        private void collect(View v, ArrayList<View> out, int depth) {
            if (depth > 90 || v.getVisibility() != View.VISIBLE) return;
            String id = null;
            try { if (v.getId() != View.NO_ID && v.getId() > 0x7f000000) id = v.getResources().getResourceEntryName(v.getId()); } catch (Throwable ignored) { }
            boolean byId = id != null && (id.contains("threads") || id.contains("barcelona") || id.contains("text_app"))
                    && !id.contains("thread_") && !id.startsWith("direct");
            boolean byWord = threadsWord(v.getContentDescription())
                    || (v instanceof android.widget.TextView && threadsWord(((android.widget.TextView) v).getText())
                        && ((android.widget.TextView) v).length() < 40);
            // the Threads badge under the bio is a chip in banner_row labelled with the @username
            if (!byWord && v instanceof android.widget.TextView && "igds_prism_chip_label".equals(id) && inBanner(v)) {
                CharSequence t = ((android.widget.TextView) v).getText();
                String label = t == null ? "" : t.toString().trim();
                if (label.startsWith("@") || label.startsWith("\u200f@") || label.startsWith("\u200e@")) byWord = true;
                else if (!label.equals(lastLabel)) { lastLabel = label; Diag.note("threads.chip", "kept chip: " + label); }
            }
            if ((byId || byWord) && v.getHeight() > 0 && v.getHeight() < 260 && inProfile(v)) {
                View target = v;
                // a chip label: hide the whole chip
                View p = v.getParent() instanceof View ? (View) v.getParent() : null;
                if (p != null && p.getClass().getSimpleName().contains("Chip")) target = p;
                out.add(target);
                return;
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out, depth + 1);
            }
        }

        private String lastLabel;

        private static boolean inBanner(View v) {
            for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
                View pv = (View) p;
                if (pv.getId() == View.NO_ID || pv.getId() < 0x7f000000) continue;
                try { if ("banner_row".equals(pv.getResources().getResourceEntryName(pv.getId()))) return true; }
                catch (Throwable ignored) { }
            }
            return false;
        }

        /** Only inside a profile header, never in the feed, DMs or comments. */
        private static boolean inProfile(View v) {
            for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
                View pv = (View) p;
                if (pv.getId() == View.NO_ID || pv.getId() < 0x7f000000) continue;
                try {
                    String n = pv.getResources().getResourceEntryName(pv.getId());
                    if (n.startsWith("profile_header") || n.equals("profile_user_info_compose_view") || n.startsWith("profile_tabs")
                            || n.equals("banner_row") || n.equals("row_profile_header")) return true;
                } catch (Throwable ignored) { }
            }
            return false;
        }

        private void fold(View row) {
            if (row == null) return;
            ViewGroup.LayoutParams lp = row.getLayoutParams();
            if (lp == null) return;
            int[] old = {lp.height, 0, 0};
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) lp;
                old[1] = m.topMargin;
                old[2] = m.bottomMargin;
            }
            FOLDED.put(row, old);
            row.setAlpha(0f);
            row.post(() -> {
                try {
                    if (!FOLDED.containsKey(row) || !row.isAttachedToWindow()) return;
                    ViewGroup.LayoutParams cur = row.getLayoutParams();
                    if (cur == null) return;
                    if (cur instanceof ViewGroup.MarginLayoutParams) {
                        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) cur;
                        m.topMargin = 0;
                        m.bottomMargin = 0;
                    }
                    cur.height = 0;
                    row.setLayoutParams(cur);
                } catch (Throwable ignored) { }
            });
            folds++;
            Diag.note("threads.hidden", "Threads cards folded: " + folds);
        }

        private void unfold(View row) {
            int[] old = FOLDED.remove(row);
            if (row == null) return;
            row.setAlpha(1f);
            if (old == null) return;
            row.post(() -> {
                try {
                    if (FOLDED.containsKey(row) || !row.isAttachedToWindow()) return;
                    ViewGroup.LayoutParams cur = row.getLayoutParams();
                    if (cur == null) return;
                    cur.height = old[0];
                    if (cur instanceof ViewGroup.MarginLayoutParams) {
                        ((ViewGroup.MarginLayoutParams) cur).topMargin = old[1];
                        ((ViewGroup.MarginLayoutParams) cur).bottomMargin = old[2];
                    }
                    row.setLayoutParams(cur);
                } catch (Throwable ignored) { }
            });
        }
    }
}
