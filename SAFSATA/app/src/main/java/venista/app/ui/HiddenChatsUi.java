package venista.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.trace.Trace;
import venista.app.features.HiddenChats;

/**
 * Hidden chats on screen:
 *  - in the chat list and in the inbox search, a hidden chat's row is covered (name, picture and
 *    last message cannot be seen, and it cannot be tapped). Each cover follows its row on every
 *    frame by asking Compose for that one row's position;
 *  - typing the secret code into the inbox search opens the hidden chats, after the fingerprint
 *    or the phone's screen lock;
 *  - "Hide chat" in a chat's long-press menu (added by MenuExtras through {@link #nameAt}).
 */
public final class HiddenChatsUi {
    private static boolean installed;
    private static final WeakHashMap<Activity, Tracker> TRACKERS = new WeakHashMap<>();
    private static final WeakHashMap<EditText, Boolean> WATCHED = new WeakHashMap<>();
    private static final ScheduledExecutorService SEARCH_CRYPTO_EXEC = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "InstavionHiddenSearch");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final long SEARCH_DEBOUNCE_MS = 450L;
    /** A hidden chat the user chose to open: not covered in the search results meanwhile. */
    private static String revealed;

    private HiddenChatsUi() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return;
                if (a.getClass().getName().startsWith("venista.")) return;
                if (TRACKERS.containsKey(a)) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Tracker t = new Tracker(a);
                TRACKERS.put(a, t);
                vto.addOnPreDrawListener(t);
            }
            @Override public void onActivityDestroyed(Activity a) {
                Tracker t = TRACKERS.remove(a);
                if (t != null) {
                    t.cancelPendingSearch();
                    try {
                        if (a != null && a.getWindow() != null && a.getWindow().getDecorView() != null) {
                            ViewTreeObserver vto = a.getWindow().getDecorView().getViewTreeObserver();
                            if (vto != null && vto.isAlive()) vto.removeOnPreDrawListener(t);
                        }
                    } catch (Throwable ignored) { }
                }
                if (a != null && a.getClass().getName().endsWith("ModalActivity")) revealed = null;
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    // ---- the chat under the finger (for "Hide chat") -------------------------------------------------

    /** The name of the chat row at this height in the chat list or search, or "". */

    private static final java.util.regex.Pattern NOISE_LABEL = java.util.regex.Pattern.compile(
            "(?i)^(\\d+\\+?|\\d{1,2}:\\d{2}(\\s?[ap]m)?|\\d+[smhdwy]|\\d+\\s?(د|س|ي|ث|أ)|now|الآن"
                    + "|pinned|مثبت|مثبّت|active(\\s+now)?|online|نشط(\\s+الآن)?|متصل(\\s+الآن)?"
                    + "|draft|مسودة|unread|غير مقروء|muted?|مكتوم|seen|تمت المشاهدة|delivered|تم التسليم"
                    + "|typing\\.{0,3}|يكتب\\.{0,3}|يكتب الآن|new|جديد|you:?|أنت:?)$");

    private static boolean isNoiseLabel(String raw) {
        if (raw == null) return true;
        String s = raw.trim();
        if (s.length() < 2) return true;
        return NOISE_LABEL.matcher(s).matches();
    }

    public static String nameAt(Activity a, int y) {
        if (a == null || y <= 0 || a.getWindow() == null) return "";
        y += ComposeCollapser.touchShift; // the list is drawn with parts taken out: map back to the real row
        View decor = a.getWindow().getDecorView();
        if (decor == null) return "";
        for (View host : hosts(a, decor)) {
            List<ComposeNodes.Node> nodes = ComposeNodes.read(host);
            for (ComposeNodes.Node row : rows(host, nodes)) {
                if (y < row.bounds.top || y > row.bounds.bottom) continue;
                ComposeNodes.Node title = null;
                for (ComposeNodes.Node n : nodes) {
                    if (n.text.isEmpty() || !row.bounds.contains(n.bounds) || n == row) continue;
                    String candidate = n.text.trim();
                    if (isNoiseLabel(candidate)) continue;
                    if (title == null || n.bounds.top < title.bounds.top) title = n;
                }
                return title != null ? title.text.trim() : "";
            }
        }
        return "";
    }

    /** True while a chat list or inbox search is on screen (so "Hide chat" belongs in the menu). */
    public static boolean inChatList(Activity a) {
        if (a == null || a.getWindow() == null) return false;
        View decor = a.getWindow().getDecorView();
        return decor != null && !hosts(a, decor).isEmpty();
    }

    public static void hideFromMenu(Activity a, String name) {
        if (name == null || name.isEmpty()) {
            Toast.makeText(a, Txt.s(R.string.ifl_hidden_noname), Toast.LENGTH_LONG).show();
            return;
        }
        try {
            a.onBackPressed(); // close Instagram's menu
        } catch (Throwable ignored) { }
        new AlertDialog.Builder(a, dialogTheme(a))
                .setMessage(Txt.s(R.string.ifl_hidden_confirm, name))
                .setPositiveButton(Txt.s(R.string.ifl_hidden_hide), (d, w) -> {
                    boolean ar = "ar".equals(java.util.Locale.getDefault().getLanguage());
                    Runnable doHide = () -> {
                        final Context appCtx = a.getApplicationContext();
                        SEARCH_CRYPTO_EXEC.execute(() -> {
                            final boolean saved = HiddenChats.hide(appCtx, name);
                            final boolean locked = !saved && HiddenChats.isDecryptLocked();
                            a.runOnUiThread(() -> {
                                if (a.isFinishing() || a.isDestroyed()) return;
                                if (saved) {
                                    Toast.makeText(a, Txt.s(R.string.ifl_hidden_done, name, HiddenChats.MASKED_CODE), Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(a,
                                            locked
                                                    ? (ar ? "تعذّر حفظ التغييرات لحماية بياناتك المشفرة القديمة"
                                                          : "Save blocked to protect existing encrypted hidden chats")
                                                    : (ar ? "تعذّر حفظ المحادثة المخفية بأمان"
                                                          : "Could not save hidden chat securely"),
                                            Toast.LENGTH_LONG).show();
                                }
                            });
                        });
                    };
                    if (!HiddenChats.hasCustomCodeFast(a)) {
                        promptSetupCode(a, doHide);
                        return;
                    }
                    HiddenChats.warmCodeMigrationAsync(a);
                    doHide.run();
                })
                .setNegativeButton(Txt.s(android.R.string.cancel), null)
                .show();
    }

    // ---- where chat rows are ------------------------------------------------------------------------

    private static int id(Activity a, String name) {
        return MenuExtras.id(a, name);
    }

    /** True if a Reels/Posts/Profile surface is currently visible so inbox-only actions must stay hidden. */
    private static boolean isNonChatSurfaceActive(Activity a, View decor) {
        if (decor == null) return true;
        Rect r = new Rect();
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        for (String name : new String[]{
                "reel_viewer_root",
                "clips_video_container",
                "clips_viewer_view_pager",
                "row_feed_photo_imageview",
                "feed_action_bar_add_button"
        }) {
            int vid = id(a, name);
            if (vid == 0) continue;
            View v = decor.findViewById(vid);
            if (v != null && v.isShown() && v.getGlobalVisibleRect(r) && r.width() >= screenW / 3 && r.height() > 0) {
                return true;
            }
        }
        for (String tabName : new String[]{"clips_tab", "feed_tab", "search_tab", "profile_tab"}) {
            int tid = id(a, tabName);
            if (tid == 0) continue;
            View tab = decor.findViewById(tid);
            if (tab != null && tab.isShown() && tab.isSelected()) {
                return true;
            }
        }
        return false;
    }

    private static boolean onScreenWide(Activity a, View v) {
        if (v == null || !v.isShown()) return false;
        Rect r = new Rect();
        if (!v.getGlobalVisibleRect(r)) return false;
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        return r.height() > 0 && r.width() >= screenW / 2 && r.centerX() > 0 && r.centerX() < screenW;
    }

    /** Compose views that hold chat rows: the chat list, and each row of the inbox search. */
    private static List<View> hosts(Activity a, View decor) {
        List<View> out = new ArrayList<>();
        if (isNonChatSurfaceActive(a, decor)) return out;
        int listId = id(a, "list_container"), inbox = id(a, "direct_inbox_action_bar");
        View inboxView = inbox == 0 ? null : decor.findViewById(inbox);
        if (listId != 0 && onScreenWide(a, inboxView)) {
            View l = decor.findViewById(listId);
            // Instagram 459 gives every inbox row its own ComposeView inside a RecyclerView;
            // older builds drew the whole list in one. Collect them all, so a long-press on any
            // row finds its name (only the first row was read before: "couldn't read the name").
            if (onScreenWide(a, l)) collectHosts(l, out);
        }
        int search = id(a, "search_results_container");
        View s = search == 0 ? null : decor.findViewById(search);
        if (onScreenWide(a, s)) collectHosts(s, out);
        return out;
    }

    private static void collectHosts(View v, List<View> out) {
        if (v.getClass().getName().endsWith("AndroidComposeView")) {
            if (v.isShown()) out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectHosts(g.getChildAt(i), out);
        }
    }

    /** Chat rows: clickable nodes nearly as wide as the list and about a row high. */
    private static List<ComposeNodes.Node> rows(View host, List<ComposeNodes.Node> nodes) {
        List<ComposeNodes.Node> out = new ArrayList<>();
        float d = host.getResources().getDisplayMetrics().density;
        int w = host.getWidth();
        int[] at = new int[2];
        host.getLocationOnScreen(at);
        for (ComposeNodes.Node n : nodes) {
            if (rowShaped(n.bounds, at[0], w, d) && n.clickable) out.add(n);
        }
        return out;
    }

    /**
     * A chat row spans the list from edge to edge and is about one row high. The search field
     * (inset on both sides) and bigger containers are not rows: covering them once hid the search
     * bar and, stretched over the screen, swallowed every tap.
     */
    private static boolean rowShaped(Rect b, int hostLeft, int hostWidth, float d) {
        if (b.width() < hostWidth * 0.95f) return false;
        if (Math.abs(b.left - hostLeft) > 8 * d) return false;
        return b.height() >= 48 * d && b.height() <= 140 * d;
    }

    private static String matchNodeList(List<ComposeNodes.Node> nodes) {
        if (nodes == null || nodes.isEmpty()) return null;
        for (ComposeNodes.Node n : nodes) {
            if (!n.text.isEmpty()) {
                String exact = HiddenChats.matchExact(n.text);
                if (exact != null) return exact;
            }
        }
        for (ComposeNodes.Node n : nodes) {
            if (!n.desc.isEmpty()) {
                String hit = HiddenChats.match(n.desc);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static String matchRow(ComposeNodes.Node row, List<ComposeNodes.Node> nodes) {
        if (row != null && !row.text.isEmpty()) {
            String exact = HiddenChats.matchExact(row.text);
            if (exact != null) return exact;
        }
        for (ComposeNodes.Node n : nodes) {
            if (n != row && row.bounds.contains(n.bounds) && !n.text.isEmpty()) {
                String exact = HiddenChats.matchExact(n.text);
                if (exact != null) return exact;
            }
        }
        if (row != null && !row.desc.isEmpty()) {
            String hit = HiddenChats.match(row.desc);
            if (hit != null) return hit;
        }
        for (ComposeNodes.Node n : nodes) {
            if (n != row && row.bounds.contains(n.bounds) && !n.desc.isEmpty()) {
                String hit = HiddenChats.match(n.desc);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    // ---- covering hidden rows --------------------------------------------------------------------

    private static final class Cover {
        final View host;
        final int id;
        final View view;
        /** A row of the chats list itself (collapsed), not of search results (covered). */
        boolean inList;

        Cover(View host, int id, View view) {
            this.host = host;
            this.id = id;
            this.view = view;
        }
    }

    private static final class Tracker implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        FrameLayout layer;
        final List<Cover> covers = new ArrayList<>();
        long lastScan;
        final Rect r = new Rect();
        final int[] origin = new int[2];
        private ScheduledFuture<?> pendingSearch;
        int color = 0xFF000000;

        Tracker(Activity a) {
            this.a = a;
            TypedValue tv = new TypedValue();
            if (a.getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true) && tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) color = tv.data | 0xFF000000;
        }

        void cancelPendingSearch() {
            ScheduledFuture<?> f = pendingSearch;
            pendingSearch = null;
            if (f != null) {
                f.cancel(false);
            }
        }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            try {
                watchSearch();
                java.util.Set<String> cached = HiddenChats.namesIfLoaded();
                if (cached == null) {
                    HiddenChats.warmNamesAsync(a);
                    return true;
                }
                if (cached.isEmpty()) {
                    clear();
                    return true;
                }
                int ver = HiddenChats.namesVersion();
                boolean versionChanged = ver != lastNamesVersion;
                if (versionChanged) {
                    lastNamesVersion = ver;
                    lastScan = 0;
                }
                View decor = a.getWindow().getDecorView();
                if (decor == null) return true;
                long now = SystemClock.uptimeMillis();
                // read the list before anything is drawn, every frame while that is cheap: a hidden
                // chat coming into view (opening the inbox, scrolling, a refresh) is cut out in the
                // very frame it first shows, never one frame later (that frame was the "flicker")
                boolean lost = versionChanged;
                if (layer != null) layer.getLocationOnScreen(origin);
                if (!lost) {
                    for (Cover c : covers) {
                        boolean same = c.inList ? HiddenChats.match(ComposeNodes.wordsOf(c.host, c.id)) != null : true;
                        if (!same || !c.host.isShown() || !ComposeNodes.boundsOf(c.host, c.id, r) || !fits(c.host, r)) { lost = true; break; }
                    }
                }
                if (lost || now - lastScan > (scanCost < 6 ? 0 : 120)) {
                    long t0 = SystemClock.uptimeMillis();
                    lastScan = t0;
                    scan(decor);
                    scanCost = SystemClock.uptimeMillis() - t0;
                    if (scanCost > slowest) { slowest = scanCost; Trace.step("hidden.scan", "slowest list read so far: " + scanCost + " ms"); }
                }
                if (layer != null) layer.getLocationOnScreen(origin);
                for (Cover c : covers) {
                    boolean same = c.inList ? HiddenChats.match(ComposeNodes.wordsOf(c.host, c.id)) != null : true;
                    if (same && c.host.isShown() && ComposeNodes.boundsOf(c.host, c.id, r) && fits(c.host, r)) place(c.view, r);
                    else {
                        if (!same) Trace.step("hidden", "row id now shows another chat: dropped");
                        c.view.setVisibility(View.GONE);
                    }
                }
                collapse();
                skipped = 0;
            } catch (Throwable t) {
                Diag.fail("hidden.error", t);
            }
            return true;
        }

        private long scanCost, slowest;
        private int skipped;
        private int lastNamesVersion = -1;

        private final Rect hostRect = new Rect();

        // ---- collapsing: the list is redrawn with hidden rows cut out --------------------------

        private View collapsedHost;

        /**
         * When Instagram draws the whole inbox as one Compose view, a row cannot be removed from
         * it, so ComposeCollapser redraws the list without the hidden rows.
         */
        private void collapse() {
            View host = null;
            List<int[]> cut = new ArrayList<>();
            int[] at = new int[2];
            for (Cover c : covers) {
                if (c.view.getVisibility() != View.VISIBLE || !c.inList) continue;
                if (host == null) { host = c.host; host.getLocationOnScreen(at); }
                if (c.host != host) continue;
                float top = c.view.getTranslationY() + origin[1] - at[1];
                cut.add(new int[]{Math.round(top), Math.round(top) + c.view.getHeight()});
            }
            if (host == null) {
                // no hidden row on screen this frame: the twin keeps drawing the whole list
                if (collapsedHost != null) ComposeCollapser.set(a, collapsedHost, "hidden", null, color);
                return;
            }
            if (collapsedHost != null && collapsedHost != host) ComposeCollapser.drop(collapsedHost, "hidden");
            collapsedHost = host;
            for (Cover c : covers) if (c.inList && c.host == host) c.view.setVisibility(View.INVISIBLE);
            ComposeCollapser.set(a, host, "hidden", cut, color);
        }

        /** The node is still a row of this list (ids can be reused), clipped to the visible list. */
        private boolean fits(View host, Rect at) {
            if (!host.getGlobalVisibleRect(hostRect)) return false;
            float d = host.getResources().getDisplayMetrics().density;
            int[] loc = new int[2];
            host.getLocationOnScreen(loc);
            if (!rowShaped(at, loc[0], host.getWidth(), d) && !(at.height() < 48 * d && at.width() >= host.getWidth() * 0.95f)) return false;
            if (!at.intersect(hostRect)) return false;
            return at.height() > 0;
        }

        private void place(View v, Rect at) {
            v.setVisibility(View.VISIBLE);
            v.setTranslationX(at.left - origin[0]);
            v.setTranslationY(at.top - origin[1]);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && (lp.width != at.width() || lp.height != at.height())) {
                lp.width = at.width();
                lp.height = at.height();
                v.setLayoutParams(lp);
            }
        }

        /** Metadata for a folded RecyclerView row so unhiding always restores it even if semantics empty out. */
        private static final class FoldedRow {
            final int[] old;
            final String chatNameNorm;
            FoldedRow(int[] old, String chatNameNorm) {
                this.old = old;
                this.chatNameNorm = chatNameNorm;
            }
        }

        /** Rows folded to no height, with the normalized hidden chat name that caused the fold. */
        private final java.util.WeakHashMap<View, FoldedRow> folded = new java.util.WeakHashMap<>();

        /** The view a RecyclerView holds for this row, when every row is its own ComposeView. */
        private View recyclerRow(View host) {
            View child = host;
            for (Object p = host.getParent(); p instanceof View; p = ((View) p).getParent()) {
                if (p.getClass().getName().contains("RecyclerView")) return child;
                child = (View) p;
            }
            return null;
        }

        private boolean stillHiddenNorm(java.util.Set<String> cachedNames, String normName) {
            if (cachedNames == null || cachedNames.isEmpty() || normName == null || normName.isEmpty()) return false;
            String revNorm = HiddenChats.norm(revealed);
            if (!revNorm.isEmpty() && revNorm.equals(normName)) return false;
            for (String n : cachedNames) {
                if (HiddenChats.norm(n).equals(normName)) return true;
            }
            return false;
        }

        /**
         * Rows that are their own RecyclerView item are folded to no height, like Instagram never
         * listed them: no gap and nothing to cover. A row whose chat was unhidden (or revealed) is
         * immediately restored even if Compose emptied its accessibility nodes while folded.
         */
        private boolean foldRows(List<View> hosts) {
            boolean changed = false;
            java.util.Set<String> cachedNames = HiddenChats.namesIfLoaded();
            if (cachedNames == null || cachedNames.isEmpty()) {
                for (View r : new ArrayList<>(folded.keySet())) { unfold(r); changed = true; }
                return changed;
            }
            // First unfold any row whose recorded chat is no longer hidden or is currently revealed.
            for (java.util.Map.Entry<View, FoldedRow> e : new ArrayList<>(folded.entrySet())) {
                if (!stillHiddenNorm(cachedNames, e.getValue().chatNameNorm)) {
                    unfold(e.getKey());
                    changed = true;
                }
            }
            String revNorm = HiddenChats.norm(revealed);
            for (View host : hosts) {
                View row = recyclerRow(host);
                if (row == null) continue;
                List<ComposeNodes.Node> nodes = ComposeNodes.readAny(host);
                String who = nodes.isEmpty() ? null : matchNodeList(nodes);
                String whoNorm = who == null ? "" : HiddenChats.norm(who);
                if (!whoNorm.isEmpty() && !revNorm.isEmpty() && whoNorm.equals(revNorm)) {
                    who = null;
                    whoNorm = "";
                }
                FoldedRow existing = folded.get(row);
                if (who != null && existing == null) {
                    fold(row, whoNorm);
                    changed = true;
                } else if (who != null && existing != null && !whoNorm.equals(existing.chatNameNorm)) {
                    folded.put(row, new FoldedRow(existing.old, whoNorm));
                } else if (who == null && existing != null && !nodes.isEmpty()) {
                    unfold(row);
                    changed = true;
                }
            }
            return changed;
        }

        private void fold(View row, String chatNameNorm) {
            if (row == null) return;
            ViewGroup.LayoutParams lp = row.getLayoutParams();
            if (lp == null) return;
            int[] old = {lp.height, 0, 0};
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) lp;
                old[1] = m.topMargin; old[2] = m.bottomMargin;
            }
            folded.put(row, new FoldedRow(old, chatNameNorm));
            row.setAlpha(0f); // gone in this very frame, before the list lays out again
            row.post(() -> {
                try {
                    if (!folded.containsKey(row) || !row.isAttachedToWindow()) return;
                    ViewGroup.LayoutParams cur = row.getLayoutParams();
                    if (cur == null) return;
                    if (cur instanceof ViewGroup.MarginLayoutParams) {
                        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) cur;
                        m.topMargin = 0; m.bottomMargin = 0;
                    }
                    cur.height = 0;
                    row.setLayoutParams(cur);
                } catch (Throwable ignored) { }
            });
            Diag.note("hidden.fold", "folded rows: " + folded.size());
        }

        private void unfold(View row) {
            FoldedRow fr = folded.remove(row);
            if (row == null) return;
            row.setAlpha(1f);
            if (row.getVisibility() != View.VISIBLE) row.setVisibility(View.VISIBLE);
            if (fr == null) return;
            row.post(() -> {
                try {
                    if (folded.containsKey(row) || !row.isAttachedToWindow()) return;
                    ViewGroup.LayoutParams cur = row.getLayoutParams();
                    if (cur == null) return;
                    cur.height = fr.old[0];
                    if (cur instanceof ViewGroup.MarginLayoutParams) {
                        ((ViewGroup.MarginLayoutParams) cur).topMargin = fr.old[1];
                        ((ViewGroup.MarginLayoutParams) cur).bottomMargin = fr.old[2];
                    }
                    row.setLayoutParams(cur);
                    row.requestLayout();
                } catch (Throwable ignored) { }
            });
        }

        /** Returns true when a row was folded or unfolded (the list must lay out again). */
        private boolean scan(View decor) {
            List<View> hosts = hosts(a, decor);
            boolean folds = foldRows(hosts);
            List<Cover> want = new ArrayList<>();
            String revNorm = HiddenChats.norm(revealed);
            for (View host : hosts) {
                if (recyclerRow(host) != null) continue; // folded instead of covered
                List<ComposeNodes.Node> nodes = ComposeNodes.read(host);
                for (ComposeNodes.Node row : rows(host, nodes)) {
                    String who = matchRow(row, nodes);
                    if (who == null) continue;
                    String whoNorm = HiddenChats.norm(who);
                    if (!revNorm.isEmpty() && HiddenChats.isHidden(revealed) && whoNorm.equals(revNorm)) continue;
                    want.add(new Cover(host, row.id, null));
                }
            }
            if (want.isEmpty() && covers.isEmpty()) return folds;
            // reuse cover views
            ensureLayer(decor);
            layer.getLocationOnScreen(origin);
            List<Cover> next = new ArrayList<>();
            for (int i = 0; i < want.size(); i++) {
                View v;
                if (i < covers.size()) v = covers.get(i).view;
                else {
                    v = new View(a);
                    v.setBackgroundColor(color);
                    v.setClickable(true);  // the hidden row cannot be opened by a tap
                    v.setLongClickable(true);
                    v.setOnLongClickListener(x -> true);
                    layer.addView(v, new FrameLayout.LayoutParams(1, 1));
                }
                Cover c = new Cover(want.get(i).host, want.get(i).id, v);
                c.inList = inChatsList(c.host);
                if (ComposeNodes.boundsOf(c.host, c.id, r) && fits(c.host, r)) place(v, r);
                else v.setVisibility(View.GONE);
                next.add(c);
            }
            for (int i = want.size(); i < covers.size(); i++) layer.removeView(covers.get(i).view);
            covers.clear();
            covers.addAll(next);
            return folds;
        }

        /** Inside the inbox's list_container (not the search results). */
        private boolean inChatsList(View host) {
            int list = id(a, "list_container");
            for (Object p = host; p instanceof View; p = ((View) p).getParent()) {
                if (((View) p).getId() == list) return true;
            }
            return false;
        }

        private void ensureLayer(View decor) {
            if (!(decor instanceof ViewGroup)) return;
            if (layer != null && layer.getParent() == decor) return;
            layer = new FrameLayout(a);
            layer.setClickable(false);
            ((ViewGroup) decor).addView(layer, new FrameLayout.LayoutParams(-1, -1));
            covers.clear();
        }

        private void clear() {
            if (collapsedHost != null) { ComposeCollapser.drop(collapsedHost, "hidden"); collapsedHost = null; }
            if (layer != null) layer.removeAllViews();
            covers.clear();
            for (View r : new ArrayList<>(folded.keySet())) unfold(r);
        }

        /**
         * The inbox search field: checks the secret code strictly off the main thread with debounce
         * and read-only verification so normal searches never freeze or trigger lockouts.
         */
        private void watchSearch() {
            if (a == null || a.getWindow() == null) return;
            View decor = a.getWindow().getDecorView();
            if (decor == null) return;
            int sid = id(a, "search_bar_real_field");
            View v = sid == 0 ? null : decor.findViewById(sid);
            if (!(v instanceof EditText) || WATCHED.containsKey(v)) return;
            final EditText field = (EditText) v;
            WATCHED.put(field, Boolean.TRUE);
            Diag.note("hidden.search", "watching the inbox search field (debounced background)");
            final AtomicInteger seq = new AtomicInteger(0);
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
                @Override public void afterTextChanged(Editable s) {
                    final int token = seq.incrementAndGet();
                    cancelPendingSearch();
                    if (!HiddenChats.hasCustomCodeFast(a)) return;
                    final String raw = s == null ? "" : s.toString();
                    final String cleaned = HiddenChats.clean(raw);
                    if (cleaned.length() < 3) return;
                    pendingSearch = SEARCH_CRYPTO_EXEC.schedule(() -> {
                        if (seq.get() != token || a.isFinishing() || a.isDestroyed()) return;
                        if (!HiddenChats.matchesCodeForSearch(a, raw)) return;
                        if (seq.get() != token || a.isFinishing() || a.isDestroyed()) return;
                        field.post(() -> {
                            if (seq.get() != token || a.isFinishing() || a.isDestroyed()) return;
                            Editable cur = field.getText();
                            if (cur == null || !raw.equals(cur.toString())) return;
                            field.setText("");
                            // the hidden chats open on their own page, never inside the chats list
                            unlock(a, () -> a.startActivity(new android.content.Intent(a, venista.app.activity.ifl_a_hidden_chats.class)
                                    .putExtra("vault", true)));
                        });
                    }, SEARCH_DEBOUNCE_MS, TimeUnit.MILLISECONDS);
                }
            });
        }
    }

    static String swapEnds(String code) {
        return HiddenChats.swapEnds(code);
    }

    static String clean(String s) {
        return HiddenChats.clean(s);
    }

    // ---- hidden chats settings & code setup -------------------------------------------------------

    /** Lets one hidden chat show while it is opened from the hidden chats page. */
    public static void reveal(String name) {
        revealed = name;
    }

    public static void clearReveal() {
        revealed = null;
    }

    /** Opens the hidden chats page, prompting for initial code setup on first activation. */
    public static void settings(Activity a) {
        HiddenChats.warmNamesAsync(a);
        HiddenChats.warmCodeMigrationAsync(a);
        if (!HiddenChats.hasCustomCodeFast(a)) {
            unlock(a, () -> promptSetupCode(a, () ->
                    a.startActivity(new android.content.Intent(a, venista.app.activity.ifl_a_hidden_chats.class))));
            return;
        }
        unlock(a, () -> a.startActivity(new android.content.Intent(a, venista.app.activity.ifl_a_hidden_chats.class)));
    }

    public static void changeCode(Activity a) {
        promptSetupCode(a, null);
    }

    private static void promptSetupCode(Activity a, Runnable onSaved) {
        boolean ar = "ar".equals(java.util.Locale.getDefault().getLanguage());
        boolean firstTime = !HiddenChats.hasCustomCodeFast(a);
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText first = new EditText(a);
        first.setHint(ar ? "أدخل رمزاً سرياً خاصاً (4 أحرف على الأقل)" : "Enter secret code (min 4 characters)");
        first.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(first);

        EditText confirm = new EditText(a);
        confirm.setHint(ar ? "أعد إدخال الرمز للتأكيد" : "Confirm secret code");
        confirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.widget.LinearLayout.LayoutParams clp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Math.round(10 * a.getResources().getDisplayMetrics().density);
        box.addView(confirm, clp);

        final AlertDialog dialog = new AlertDialog.Builder(a, dialogTheme(a))
                .setTitle(firstTime
                        ? (ar ? "تعيين رمز المحادثات المخفية" : "Set Hidden Chats Code")
                        : Txt.s(R.string.ifl_hidden_code_title))
                .setMessage(firstTime
                        ? (ar ? "لحماية خصوصيتك، يجب تعيين رمز سري خاص بك قبل استخدام المحادثات المخفية."
                              : "For your privacy, set a personal secret code before using hidden chats.")
                        : null)
                .setView(box)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        dialog.setOnShowListener(di -> {
            final android.widget.Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            okBtn.setOnClickListener(v -> {
                String c1 = first.getText().toString().trim();
                String c2 = confirm.getText().toString().trim();
                if (HiddenChats.clean(c1).length() < HiddenChats.MIN_NEW_CODE_LENGTH) {
                    Toast.makeText(a,
                            ar ? "يجب أن يتكون الرمز من 4 أحرف على الأقل" : "Secret code must be at least 4 characters",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!HiddenChats.clean(c1).equals(HiddenChats.clean(c2))) {
                    Toast.makeText(a,
                            ar ? "الرمزان غير متطابقين" : "Secret codes do not match",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                okBtn.setEnabled(false);
                first.setEnabled(false);
                confirm.setEnabled(false);
                final android.content.Context appCtx = a.getApplicationContext();
                SEARCH_CRYPTO_EXEC.execute(() -> {
                    final boolean ok = HiddenChats.setCode(appCtx, c1);
                    a.runOnUiThread(() -> {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        if (ok) {
                            dialog.dismiss();
                            Toast.makeText(a,
                                    ar ? "تم حفظ الرمز السري بنجاح" : "Secret code saved",
                                    Toast.LENGTH_SHORT).show();
                            if (onSaved != null) onSaved.run();
                        } else {
                            okBtn.setEnabled(true);
                            first.setEnabled(true);
                            confirm.setEnabled(true);
                            Toast.makeText(a,
                                    ar ? "تعذّر حفظ الرمز السري" : "Could not save secret code",
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                });
            });
        });
        dialog.show();
    }

    // ---- fingerprint / screen lock -----------------------------------------------------------------

    static void unlock(Activity a, Runnable ok) {
        KeyguardManager km = (KeyguardManager) a.getSystemService(Context.KEYGUARD_SERVICE);
        boolean secure = km != null && km.isDeviceSecure();
        if (!secure) {
            // No screen lock on this phone: if a custom secret code exists, NEVER bypass it.
            if (HiddenChats.hasCustomCodeFast(a)) {
                promptCode(a, ok);
            } else {
                ok.run();
            }
            return;
        }
        if (Build.VERSION.SDK_INT < 28) {
            promptCode(a, ok);
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                BiometricManager bm = a.getSystemService(BiometricManager.class);
                int auth = BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
                if (bm == null || bm.canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) {
                    promptCode(a, ok);
                    return;
                }
            }
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(a).setTitle(Txt.s(R.string.ifl_hidden_title));
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else {
                b.setDeviceCredentialAllowed(true);
            }
            b.build().authenticate(new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    ok.run();
                }

                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                            || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                        return;
                    }
                    promptCode(a, ok);
                }
            });
        } catch (Throwable t) {
            Diag.fail("hidden.lock", t);
            promptCode(a, ok);
        }
    }

    /** Secure masked secret-code fallback when system biometrics are unavailable in the host app. */
    private static void promptCode(Activity a, Runnable ok) {
        boolean ar = "ar".equals(java.util.Locale.getDefault().getLanguage());
        EditText e = new EditText(a);
        e.setHint(HiddenChats.MASKED_CODE);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(a);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(e);
        new AlertDialog.Builder(a, dialogTheme(a))
                .setTitle(Txt.s(R.string.ifl_hidden_title))
                .setMessage(ar ? "أدخل الرمز السري للمتابعة" : "Enter your secret code to continue")
                .setView(box)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    long remMs = HiddenChats.remainingLockoutMs(a);
                    if (remMs > 0L) {
                        long sec = Math.max(1L, (remMs + 999L) / 1000L);
                        Toast.makeText(a,
                                ar ? ("محاولات كثيرة، انتظر " + sec + " ثانية")
                                   : ("Too many attempts, wait " + sec + "s"),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final String input = e.getText().toString().trim();
                    SEARCH_CRYPTO_EXEC.execute(() -> {
                        final boolean matched = HiddenChats.matchesCode(a, input);
                        final long afterRem = matched ? 0L : HiddenChats.remainingLockoutMs(a);
                        a.runOnUiThread(() -> {
                            if (a.isFinishing() || a.isDestroyed()) return;
                            if (matched) {
                                ok.run();
                            } else if (afterRem > 0L) {
                                long sec = Math.max(1L, (afterRem + 999L) / 1000L);
                                Toast.makeText(a,
                                        ar ? ("محاولات كثيرة، انتظر " + sec + " ثانية")
                                           : ("Too many attempts, wait " + sec + "s"),
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(a, ar ? "الرمز السري غير صحيح" : "Incorrect secret code", Toast.LENGTH_SHORT).show();
                            }
                        });
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static int dialogTheme(Activity a) {
        return SafsataStyle.isDark(a)
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
    }
}
