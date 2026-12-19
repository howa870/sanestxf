package venista.app.ui;

import android.graphics.Rect;
import java.util.function.Consumer;
import android.os.Looper;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads what a Jetpack Compose area shows. Compose draws without Android views, so the only public
 * way in is the accessibility node provider of its host view.
 */
public final class ComposeNodes {
    public static final class Node {
        public final Rect bounds = new Rect();
        public String text = "";
        public String desc = "";
        public boolean clickable;
        /** Compose's virtual id for this node: lets one node be looked up again cheaply. */
        public int id;
    }

    /**
     * Where one node is now, by its virtual id: one query, not a whole walk. False when the node is
     * gone or off screen. Used to keep something pinned to a row while the list scrolls.
     */
    public static boolean boundsOf(View host, int id, Rect out) {
        try {
            AccessibilityNodeProvider provider = host == null ? null : host.getAccessibilityNodeProvider();
            if (provider == null) return false;
            queries++;
            AccessibilityNodeInfo info = provider.createAccessibilityNodeInfo(id);
            if (info == null || !info.isVisibleToUser()) return false;
            info.getBoundsInScreen(out);
            return !out.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The words of one item and of what it holds (a chat row: name, last message, time), read
     * fresh: Compose gives a scrolled-away row's id to the row that comes in its place.
     */
    public static String wordsOf(View host, int id) {
        try {
            AccessibilityNodeProvider provider = host == null ? null : host.getAccessibilityNodeProvider();
            if (provider == null) return "";
            List<Node> out = new java.util.ArrayList<>();
            walk(provider, id, out, 37, true); // only a few levels down (depth limit 40)
            StringBuilder sb = new StringBuilder();
            AccessibilityNodeInfo self = provider.createAccessibilityNodeInfo(id);
            if (self != null) {
                if (self.getText() != null) sb.append(self.getText()).append('\n');
                if (self.getContentDescription() != null) sb.append(self.getContentDescription()).append('\n');
            }
            for (Node n : out) sb.append(n.text).append('\n').append(n.desc).append('\n');
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int HOST = AccessibilityNodeProvider.HOST_VIEW_ID; // -1: the provider's root
    private static final int MAX_NODES = 600;

    /** How many accessibility-node queries we have asked Compose for, in all. The expensive call. */
    public static long queries;

    // AccessibilityNodeInfo.getChildId(int) is hidden but gives a virtual child's id without an
    // accessibility connection; resolved once. If it is unavailable we fall back (see read()).
    private static java.lang.reflect.Method getChildId;
    private static boolean childIdTried;

        private ComposeNodes() {}

    /** The Compose host view at or under this view, or null. */
    public static View host(View v) {
        if (v == null) return null;
        if (v.getClass().getName().endsWith("AndroidComposeView")) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = host(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    public static List<Node> read(View under) {
        return read(under, false);
    }

    /** Like read, but also returns nodes that are not on screen (a row folded to no height). */
    public static List<Node> readAny(View under) {
        return read(under, true);
    }

    private static List<Node> read(View under, boolean any) {
        long t0 = venista.app.diag.Perf.begin();
        List<Node> out = new ArrayList<>();
        try {
            View host = host(under);
            AccessibilityNodeProvider provider = host == null ? null : host.getAccessibilityNodeProvider();
            if (provider != null) walk(provider, HOST, out, 0, any);
        } catch (Throwable t) {
            venista.app.diag.Diag.fail("compose.error", t);
        }
        venista.app.diag.Perf.end("compose.read", t0);
        return out;
    }

    /** Reads the whole area now and hands the result back on the main thread. */
    public static void fresh(View under, Consumer<List<Node>> done) {
        MAIN.post(() -> done.accept(read(under)));
    }

    /**
     * Walks Compose's semantics tree from a node down through its real children only. This is the
     * whole point of the rewrite: the provider returns a node for almost any id, so enumerating ids
     * meant querying hundreds of thousands of them every read. A node has a handful of children, so
     * following child links visits only what is actually there — about a dozen nodes, not 300,000.
     */
    private static void walk(AccessibilityNodeProvider provider, int id, List<Node> out, int depth, boolean any) {
        if (depth > 40 || out.size() >= MAX_NODES) return;
        queries++;
        AccessibilityNodeInfo info = provider.createAccessibilityNodeInfo(id);
        if (info == null) return;
        if (id != HOST && (any || info.isVisibleToUser())) {
            Node n = new Node();
            info.getBoundsInScreen(n.bounds);
            if (info.getText() != null) n.text = info.getText().toString();
            if (info.getContentDescription() != null) n.desc = info.getContentDescription().toString();
            n.clickable = info.isClickable();
            n.id = id;
            out.add(n);
        }
        int count = info.getChildCount();
        if (count <= 0) return;
        java.lang.reflect.Method child = childId();
        if (child == null) return; // no safe way to descend; the fallback below already ran once
        for (int i = 0; i < count && out.size() < MAX_NODES; i++) {
            try {
                long packed = (Long) child.invoke(info, i);
                // Android packs a child id as (virtualDescendantId << 32) | hostAccessibilityViewId,
                // so the virtual id is the HIGH half. Taking the low half (the host's own id) found
                // no child at all: bios, chat names and the mic button were never read.
                int childVid = (int) (packed >>> 32);
                if (childVid != id) walk(provider, childVid, out, depth + 1, any);
            } catch (Throwable t) {
                break;
            }
        }
    }

    private static java.lang.reflect.Method childId() {
        if (!childIdTried) {
            childIdTried = true;
            try {
                getChildId = AccessibilityNodeInfo.class.getMethod("getChildId", int.class);
                getChildId.setAccessible(true);
            } catch (Throwable t) {
                venista.app.diag.Diag.note("compose.childId", "unavailable: " + t);
            }
        }
        return getChildId;
    }
}
