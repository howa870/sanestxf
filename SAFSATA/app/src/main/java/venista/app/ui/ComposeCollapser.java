package venista.app.ui;

import android.app.Activity;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Removes parts of a list that Instagram draws as one Compose view (the chats list, the settings
 * page). The view is made transparent and a twin draws it again in slices, leaving the cut parts
 * out and closing the gaps, and hands touches on at the matching place. Several features can cut
 * the same view: each one names its cuts with an owner key.
 */
public final class ComposeCollapser extends View {
    private static final Map<View, ComposeCollapser> BY_HOST = new WeakHashMap<>();
    /** Pixels the finger's row moved by in the last gesture on a collapsed list. */
    public static volatile int touchShift;

    public final View host;
    final int background;
    private final Map<String, List<int[]>> owners = new HashMap<>();
    private final List<int[]> cut = new ArrayList<>();
    private int gestureShift;
    private String drawnKey = "";

    private ComposeCollapser(Activity a, View host, int background) {
        super(a);
        this.host = host;
        this.background = background;
    }

    /**
     * Sets this owner's cuts (host coordinates, top/bottom pairs) for the host; an empty list
     * removes them. Call before every frame while they apply.
     */
    public static void set(Activity a, View host, String owner, List<int[]> cuts, int background) {
        if (a == null || host == null) return;
        ComposeCollapser c = BY_HOST.get(host);
        if (cuts == null || cuts.isEmpty()) {
            if (c != null && c.owners.remove(owner) != null) {
                if (c.owners.isEmpty()) c.release();
                else if (c.getParent() instanceof ViewGroup) c.update((ViewGroup) c.getParent());
            }
            return;
        }
        if (c == null || c.getParent() == null) {
            if (a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return;
            // the twin sits right above the list inside the list's own container, not on top of
            // the whole window: pages and sheets Instagram opens over the list stay over the twin
            // too, so it never has to step aside (stepping aside showed the cut rows: the flicker)
            ViewGroup root = container(host);
            if (root == null) {
                View decor = a.getWindow().getDecorView();
                if (decor instanceof ViewGroup) root = (ViewGroup) decor;
            }
            if (root == null || host.getWidth() <= 0 || host.getHeight() <= 0) return;
            c = new ComposeCollapser(a, host, background);
            BY_HOST.put(host, c);
            int at = -1;
            for (int i = 0; i < root.getChildCount(); i++) if (isAncestor(root.getChildAt(i), host)) at = i;
            root.addView(c, at < 0 ? root.getChildCount() : at + 1, new FrameLayout.LayoutParams(host.getWidth(), host.getHeight()));
            // laid out at once, so it draws in this very frame (not a frame later, with the list
            // already hidden: that frame was empty)
            c.measure(View.MeasureSpec.makeMeasureSpec(host.getWidth(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(host.getHeight(), View.MeasureSpec.EXACTLY));
            c.layout(0, 0, host.getWidth(), host.getHeight());
            venista.app.trace.Trace.step("collapser", "twin made for a list of " + host.getWidth() + "x" + host.getHeight()
                    + " inside " + root.getClass().getSimpleName());
        }
        c.owners.put(owner, new ArrayList<>(cuts));
        if (c.getParent() instanceof ViewGroup) c.update((ViewGroup) c.getParent());
    }

    /** The nearest FrameLayout holding the list (Compose's own views take no children). */
    private static ViewGroup container(View host) {
        for (Object p = host.getParent(); p instanceof ViewGroup; p = ((ViewGroup) p).getParent()) {
            if (p instanceof FrameLayout && !p.getClass().getName().contains("Compose")) return (ViewGroup) p;
        }
        return null;
    }

    private static boolean isAncestor(View v, View of) {
        for (Object p = of; p instanceof View; p = ((View) p).getParent()) if (p == v) return true;
        return false;
    }

    /** Takes this owner's cuts away for good on this host (the twin goes when no owner is left). */
    public static void drop(View host, String owner) {
        ComposeCollapser c = host == null ? null : BY_HOST.get(host);
        if (c != null) c.drop(owner);
    }

    /** Forgets this owner's cuts on every host. */
    public static void clearOwner(String owner) {
        for (ComposeCollapser c : new ArrayList<>(BY_HOST.values())) c.drop(owner);
    }

    private void drop(String owner) {
        if (owners.remove(owner) == null) return;
        if (owners.isEmpty()) release();
        else if (getParent() instanceof ViewGroup) update((ViewGroup) getParent());
    }

    private void release() {
        host.setAlpha(1f);
        touchShift = 0;
        BY_HOST.remove(host);
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    private long coverCheckAt;
    private boolean coveredNow;
    private int coveredStreak;
    private long lastDrawAt;

    private void update(ViewGroup root) {
        if (root == null || host == null || !host.isAttachedToWindow()) { release(); return; }
        // the list stays hidden (alpha 0) while it is off screen too: coming back to it (from a
        // chat, from the background) its first frame is the twin's, never the full list
        if (!host.isShown()) { if (host.getAlpha() != 0f) host.setAlpha(0f); return; }
        List<int[]> all = new ArrayList<>();
        for (List<int[]> l : owners.values()) all.addAll(l);
        all.sort((p, q) -> Integer.compare(p[0], q[0]));
        cut.clear();
        for (int[] r : all) {
            int t = Math.max(0, r[0]), b = Math.min(host.getHeight(), r[1]);
            if (b <= t) continue;
            if (!cut.isEmpty() && t <= cut.get(cut.size() - 1)[1]) cut.get(cut.size() - 1)[1] = Math.max(b, cut.get(cut.size() - 1)[1]);
            else cut.add(new int[]{t, b});
        }
        // No active cuts: remove the twin immediately so native scrolling, Pull to Refresh and taps pass directly to Instagram.
        if (cut.isEmpty()) {
            release();
            return;
        }
        int[] at = new int[2], origin = new int[2];
        host.getLocationOnScreen(at);
        root.getLocationOnScreen(origin);
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp != null && (lp.width != host.getWidth() || lp.height != host.getHeight())) {
            lp.width = host.getWidth();
            lp.height = host.getHeight();
            setLayoutParams(lp);
        }
        float x = at[0] - origin[0], y = at[1] - origin[1];
        StringBuilder k = new StringBuilder();
        for (int[] r : cut) k.append(r[0]).append('-').append(r[1]).append(',');
        String key = k.toString();
        boolean moved = getTranslationX() != x || getTranslationY() != y;
        setTranslationX(x);
        setTranslationY(y);
        setVisibility(VISIBLE);
        if (host.getAlpha() != 0f) host.setAlpha(0f);
        long now = android.os.SystemClock.uptimeMillis();
        // Redraw when dirty, moved, cuts changed, or periodically so RenderNode/Compose refreshes never appear stale.
        if (host.isDirty() || moved || !key.equals(drawnKey) || (now - lastDrawAt > 250L)) {
            drawnKey = key;
            lastDrawAt = now;
            invalidate();
        }
    }

    /** True when, at three points down the list, what is on top is not the list. */
    private boolean covered(ViewGroup root) {
        android.graphics.Rect vis = new android.graphics.Rect();
        if (!host.getGlobalVisibleRect(vis) || vis.width() < host.getWidth() / 2) return true;
        int x = vis.centerX();
        int inList = 0;
        for (float f : new float[]{0.25f, 0.5f, 0.75f}) {
            int y = vis.top + Math.round(vis.height() * f);
            View top = topAt(root, x, y, 0);
            for (View p = top; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
                if (p == host) { inList++; break; }
            }
        }
        return inList == 0;
    }

    /** The view drawn on top at a screen point (skipping Venista's own layers and empty layers). */
    private View topAt(View v, int x, int y, int depth) {
        if (v == null || v.getVisibility() != VISIBLE || depth > 120 || v instanceof ComposeCollapser) return null;
        if (v != host && v.getAlpha() == 0f) return null;
        Object tag = v.getTag();
        if (tag instanceof String && ((String) tag).startsWith("ifl")) return null;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        if (x < loc[0] || y < loc[1] || x >= loc[0] + v.getWidth() || y >= loc[1] + v.getHeight()) return null;
        if (v == host) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View hit = topAt(g.getChildAt(i), x, y, depth + 1);
                if (hit != null) return hit;
            }
            if (!v.isClickable() && v.getBackground() == null) return null; // an empty layer
        }
        return v;
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        canvas.drawColor(background);
        int from = 0, shift = 0;
        for (int i = 0; i <= cut.size(); i++) {
            int to = i < cut.size() ? cut.get(i)[0] : h;
            if (to > from) {
                canvas.save();
                canvas.clipRect(0, from - shift, w, to - shift);
                canvas.translate(0, -shift);
                host.draw(canvas);
                canvas.restore();
            }
            if (i < cut.size()) {
                shift += cut.get(i)[1] - cut.get(i)[0];
                from = cut.get(i)[1];
            }
        }
    }

    /** Where a screen point over this twin really is in Instagram's list (for the trace). */
    public float realY(float rawY) {
        int[] at = new int[2];
        getLocationOnScreen(at);
        return rawY + shiftAt(rawY - at[1]);
    }

    private int shiftAt(float y) {
        int shift = 0;
        for (int[] r : cut) {
            if (y + shift >= r[0]) shift += r[1] - r[0];
            else break;
        }
        return shift;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev == null || host == null || !host.isAttachedToWindow() || cut.isEmpty()) {
            gestureShift = 0;
            touchShift = 0;
            return false;
        }
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            gestureShift = shiftAt(ev.getY());
            touchShift = gestureShift;
            venista.app.trace.Trace.step("collapser", "touch at y=" + (int) ev.getY() + " goes to the list at y=" + (int) (ev.getY() + gestureShift)
                    + " (cuts " + drawnKey + ")");
        }
        MotionEvent e = null;
        try {
            e = MotionEvent.obtain(ev);
            e.offsetLocation(0, gestureShift);
            return host.dispatchTouchEvent(e);
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (e != null) e.recycle();
        }
    }
}
