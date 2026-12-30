package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import venista.app.features.Features;
import venista.app.trace.Trace;

/**
 * Takes away parts of Instagram the user switched off:
 *  - in Settings and activity: the Subscriptions section and "Also from Meta";
 *  - people suggestions: "Explore people" under profiles, its button, suggested-accounts cards in
 *    the feed and "Accounts to follow" under the chats;
 *  - the Threads button at the top of profiles.
 * Compose lists lose their sections through ComposeCollapser; plain views are hidden or folded.
 */
public final class Cleaner {
    private static boolean installed;

    private static final Set<String> SUBSCRIPTIONS = new HashSet<>(Arrays.asList("الاشتراكات", "Subscriptions"));
    private static final Set<String> FROM_META = new HashSet<>(Arrays.asList("أيضًا من Meta", "أيضا من Meta", "Also from Meta", "More from Meta"));
    private static final Set<String> TO_FOLLOW = new HashSet<>(Arrays.asList("حسابات لمتابعتها", "Accounts to follow", "Suggested for you", "اقتراحات لك",
            "اقتراحات قد تعجبك", "المزيد من الاقتراحات", "More suggestions", "رد المتابعة بمتابعة", "Follow back"));

    private Cleaner() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f07) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(a);
                decor.setTag(0x7f0f1f07, w);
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
                    Object tag = decor.getTag(0x7f0f1f07);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f07, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    /** One section of a Compose list to take out: from a header node to the next header (or the end). */
    private static final class Section {
        View host;
        int startId, endId; // endId 0 = to the end of the list
        final List<Integer> members = new ArrayList<>(); // every node of the section
        String what;
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final List<Section> sections = new ArrayList<>();
        final WeakHashMap<View, Integer> hidden = new WeakHashMap<>();
        final WeakHashMap<View, Integer> folded = new WeakHashMap<>();
        final Rect r = new Rect(), e = new Rect();
        long lastScan, lastCompose;
        boolean composeStale;
        boolean subs, meta, people, threads;
        int background;
        final int similar, chaining, card;

        Watcher(Activity a) {
            this.a = a;
            similar = id("similar_accounts_container");
            chaining = id("row_profile_header_button_chaining");
            card = id("suggested_entity_card_container");
            TypedValue tv = new TypedValue();
            background = a.getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true) ? tv.data : 0xFF000000;
        }

        int id(String name) { return a.getResources().getIdentifier(name, "id", a.getPackageName()); }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            try {
                long now = SystemClock.uptimeMillis();
                View decor = a.getWindow().getDecorView();
                if (decor == null) return true;
                if (now - lastScan > 400) {
                    lastScan = now;
                    subs = Features.get(a, Features.HIDE_SUBSCRIPTIONS);
                    meta = Features.get(a, Features.HIDE_META_APPS);
                    people = Features.get(a, Features.HIDE_PEOPLE_SUGGESTIONS);
                    threads = Features.get(a, Features.HIDE_THREADS_PROFILE);
                    if (now - lastCompose > 900 || composeStale) { lastCompose = now; composeStale = false; scanCompose(decor); }
                    views(decor);
                }
                cut();
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("cleaner.error", t);
            }
            return true;
        }

        /** Finds the sections to take out in the big Compose lists on screen. */
        private void scanCompose(View decor) {
            sections.clear();
            // Taking sections out of a Compose page is not done any more: Compose lays out only what
            // is on screen, so the space under a cut stayed empty (a black block over the settings).
            ComposeCollapser.clearOwner("cleaner");
            cutHosts.clear();
            if (true) return;
            if (!subs && !meta && !people) { ComposeCollapser.clearOwner("cleaner"); cutHosts.clear(); return; }
            List<View> hosts = new ArrayList<>();
            composeHosts(decor, hosts, 0);
            int screenH = decor.getHeight();
            for (View host : hosts) {
                if (host.getHeight() < screenH * 0.4f || !host.isShown()) continue;
                List<ComposeNodes.Node> nodes = ComposeNodes.read(host);
                for (int i = 0; i < nodes.size(); i++) {
                    ComposeNodes.Node n = nodes.get(i);
                    String t = n.text.trim();
                    if (n.bounds.width() < host.getWidth() * 0.8f) continue; // section titles span the list
                    String what = subs && SUBSCRIPTIONS.contains(t) ? "subscriptions"
                            : meta && FROM_META.contains(t) ? "also from Meta"
                            : people && TO_FOLLOW.contains(t) ? "accounts to follow" : null;
                    if (what == null) continue;
                    Section s = new Section();
                    s.host = host;
                    s.startId = n.id;
                    s.what = what;
                    // the next header has the same place and width as this one
                    for (int j = i + 1; j < nodes.size(); j++) {
                        ComposeNodes.Node m = nodes.get(j);
                        if (m.bounds.top > n.bounds.bottom && !m.text.isEmpty()
                                && Math.abs(m.bounds.left - n.bounds.left) < 4 && Math.abs(m.bounds.width() - n.bounds.width()) < 4) {
                            s.endId = m.id;
                            break;
                        }
                    }
                    int endTop = Integer.MAX_VALUE;
                    for (ComposeNodes.Node m : nodes) if (m.id == s.endId) endTop = m.bounds.top;
                    for (ComposeNodes.Node m : nodes) {
                        if (m.bounds.top >= n.bounds.top && m.bounds.bottom <= endTop && m.bounds.width() < host.getWidth()) s.members.add(m.id);
                    }
                    if ("accounts to follow".equals(what)) s.endId = 0;
                    sections.add(s);
                }
            }
            if (!sections.isEmpty()) venista.app.diag.Diag.note("cleaner.sections", sections.size() + " section(s) taken out");
        }

        private void composeHosts(View v, List<View> out, int depth) {
            if (depth > 90 || v.getVisibility() != View.VISIBLE) return;
            if (v instanceof ComposeCollapser) return;
            if (v.getClass().getName().endsWith("AndroidComposeView")) { out.add(v); return; }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) composeHosts(g.getChildAt(i), out, depth + 1);
            }
        }

        /** Every frame: where the sections are now, so they stay out while the list scrolls. */
        private final java.util.Set<View> cutHosts = new java.util.HashSet<>();

        private void cut() {
            java.util.Map<View, List<int[]>> byHost = new java.util.LinkedHashMap<>();
            for (Section s : sections) {
                View host = s.host;
                int[] at = new int[2];
                host.getLocationOnScreen(at);
                int top;
                if (ComposeNodes.boundsOf(host, s.startId, r)) top = r.top - at[1];
                else {
                    // the header scrolled away: the section starts at its first node still on screen
                    top = Integer.MAX_VALUE;
                    for (int m : s.members) if (ComposeNodes.boundsOf(host, m, r)) top = Math.min(top, r.top - at[1]);
                    if (top == Integer.MAX_VALUE) { composeStale = true; continue; }
                    top = Math.min(top, 0);
                }
                int bottom;
                if (s.endId != 0 && ComposeNodes.boundsOf(host, s.endId, e)) bottom = e.top - at[1];
                else bottom = host.getHeight() + 4000; // to the end
                top = Math.max(0, top - Math.round(12 * a.getResources().getDisplayMetrics().density));
                byHost.computeIfAbsent(host, k -> new ArrayList<>()).add(new int[]{top, bottom});
            }
            // every host keeps its own cuts (the settings page and the chats list can both be open)
            for (View old : new ArrayList<>(cutHosts)) {
                if (!byHost.containsKey(old)) { ComposeCollapser.drop(old, "cleaner"); cutHosts.remove(old); }
            }
            for (java.util.Map.Entry<View, List<int[]>> en : byHost.entrySet()) {
                ComposeCollapser.set(a, en.getKey(), "cleaner", en.getValue(), background);
                cutHosts.add(en.getKey());
            }
        }

        /** Plain views: profile suggestions, their button, feed suggestion cards, Threads button. */
        private void views(View decor) {
            List<View> want = new ArrayList<>();
            if (people) {
                View s = similar == 0 ? null : decor.findViewById(similar);
                if (s != null) want.add(s);
                View c = chaining == 0 ? null : decor.findViewById(chaining);
                if (c != null) want.add(c);
                // "Connect contacts" / "Connect to Facebook" prompts (they ask for the contacts)
                for (String n : new String[]{"contacts_button", "facebook_button"}) {
                    int i = id(n);
                    View f = i == 0 ? null : decor.findViewById(i);
                    if (f != null) want.add(f);
                }
            }
            if (threads) threadsButtons(decor, want, 0);
            for (View v : want) {
                if (!hidden.containsKey(v)) {
                    hidden.put(v, v.getVisibility());
                    v.setVisibility(View.GONE);
                    Trace.step("cleaner", "hid " + Trace.idNameOf(v));
                }
            }
            for (View v : new ArrayList<>(hidden.keySet())) {
                if (!want.contains(v)) { Integer old = hidden.remove(v); v.setVisibility(old == null ? View.VISIBLE : old); }
            }
            // feed rows that are suggested-accounts cards: fold them
            if (people && card != 0) foldCards(decor);
            else unfoldAll();
        }

        private void threadsButtons(View v, List<View> out, int depth) {
            if (depth > 90) return;
            CharSequence d = v.getContentDescription();
            if (d != null && d.length() < 60 && d.toString().contains("Threads") && v.getHeight() < 260 && inActionBar(v)) out.add(v);
            if (v instanceof ViewGroup && v.getVisibility() == View.VISIBLE) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) threadsButtons(g.getChildAt(i), out, depth + 1);
            }
        }

        private static boolean inActionBar(View v) {
            for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
                View pv = (View) p;
                if (pv.getId() == View.NO_ID || pv.getId() < 0x7f000000) continue;
                try { if (pv.getResources().getResourceEntryName(pv.getId()).startsWith("action_bar")) return true; }
                catch (Throwable ignored) { }
            }
            return false;
        }

        private void foldCards(View decor) {
            List<View> rows = new ArrayList<>();
            findCards(decor, rows, 0);
            for (View row : rows) {
                if (row == null || folded.containsKey(row)) continue;
                ViewGroup.LayoutParams lp = row.getLayoutParams();
                if (lp == null) continue;
                folded.put(row, lp.height);
                row.setAlpha(0f);
                row.post(() -> {
                    try {
                        if (!folded.containsKey(row) || !row.isAttachedToWindow()) return;
                        ViewGroup.LayoutParams cur = row.getLayoutParams();
                        if (cur != null && cur.height != 0) {
                            cur.height = 0;
                            row.setLayoutParams(cur);
                        }
                    } catch (Throwable ignored) { }
                });
                Trace.step("cleaner", "folded a suggested-accounts unit in the feed");
            }
            for (View row : new ArrayList<>(folded.keySet())) {
                if (!rows.contains(row) && row.findViewById(card) == null) unfold(row);
            }
        }

        private void findCards(View v, List<View> rows, int depth) {
            if (depth > 90) return;
            if (v.getId() == card) {
                View row = feedRow(v);
                if (row != null && !rows.contains(row)) rows.add(row);
                return;
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) findCards(g.getChildAt(i), rows, depth + 1);
            }
        }

        /** The feed row holding a card: the item of the outer (not the carousel's) RecyclerView. */
        private View feedRow(View v) {
            View child = v;
            View found = null;
            for (Object p = v.getParent(); p instanceof View; p = ((View) p).getParent()) {
                String cn = p.getClass().getName();
                if (cn.contains("RecyclerView") && !cn.contains("Nestable")) { found = child; }
                if (found != null) break;
                child = (View) p;
            }
            // never a profile page (its suggestions container is hidden instead)
            if (found != null && similar != 0 && found.findViewById(similar) != null) return null;
            return found;
        }

        private void unfold(View row) {
            Integer old = folded.remove(row);
            if (row == null) return;
            row.setAlpha(1f);
            if (old == null) return;
            final int targetH = old;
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

        private void unfoldAll() {
            for (View r : new ArrayList<>(folded.keySet())) unfold(r);
        }
    }
}
