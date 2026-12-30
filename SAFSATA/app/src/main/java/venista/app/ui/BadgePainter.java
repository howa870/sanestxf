package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import venista.app.diag.Diag;
import venista.app.features.Features;
import venista.app.features.LocalBadge;
import venista.app.trace.Trace;

/**
 * Venista's own blue badge next to your account's name and the listed accounts, wherever the
 * name is written on screen — Instagram's values are not touched any more:
 *  - a TextView showing just the name gets the badge right after the text (it moves with it);
 *  - a name written by Compose (messages, stories, lists) gets a small badge placed after it,
 *    found a few times a second and kept on the name every frame (one cheap lookup per name).
 * Instagram's own badge picture next to such a name is put away, so there is never two.
 */
public final class BadgePainter {
    private static boolean installed;

    private BadgePainter() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f0e) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Painter p = new Painter(a);
                decor.setTag(0x7f0f1f0e, p);
                vto.addOnPreDrawListener(p);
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
                    Object tag = decor.getTag(0x7f0f1f0e);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f0e, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Pin {
        View host;
        int node;
        ImageView mark;
    }

    private static final class Painter implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        FrameLayout layer;
        final List<Pin> pins = new ArrayList<>();
        long lastScan;
        final Rect r = new Rect();
        final int[] origin = new int[2];
        final java.util.Set<String> noted = new java.util.HashSet<>();

        Painter(Activity a) { this.a = a; }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            try {
                if (!Features.localBadge()) { clear(); return true; }
                long now = SystemClock.uptimeMillis();
                if (now - lastScan > 250) {
                    lastScan = now;
                    scan();
                }
                place();
            } catch (Throwable t) {
                Diag.fail("badge.paint", t);
            }
            return true;
        }

        private void scan() {
            if (a.getWindow() == null) return;
            View decor = a.getWindow().getDecorView();
            if (decor == null) return;
            List<View> compose = new ArrayList<>();
            walk(decor, compose, 0);
            // names written by Compose
            List<Pin> found = new ArrayList<>();
            long t0 = SystemClock.uptimeMillis();
            for (View host : compose) {
                if (SystemClock.uptimeMillis() - t0 > 10) break; // keep frames smooth
                for (ComposeNodes.Node n : ComposeNodes.read(host)) {
                    String t = n.text == null ? "" : n.text.trim();
                    if (t.isEmpty() || t.length() > 30 || !LocalBadge.shows(t)) continue;
                    Pin p = new Pin();
                    p.host = host;
                    p.node = n.id;
                    found.add(p);
                    if (noted.add("c:" + t)) Trace.step("badge.paint", "badge drawn after @" + t + " (Compose text)");
                }
            }
            ensureLayer(decor);
            if (layer == null) return;
            // reuse the marks
            for (int i = 0; i < found.size(); i++) {
                Pin p = found.get(i);
                if (i < pins.size() && pins.get(i).mark != null) p.mark = pins.get(i).mark;
                else {
                    p.mark = new ImageView(a);
                    p.mark.setImageDrawable(new VerifiedMark.Badge());
                    p.mark.setTag("ifl_badge_mark");
                    layer.addView(p.mark, new FrameLayout.LayoutParams(1, 1));
                }
            }
            for (int i = found.size(); i < pins.size(); i++) if (pins.get(i).mark != null) layer.removeView(pins.get(i).mark);
            pins.clear();
            pins.addAll(found);
        }

        /** Every frame: each mark stays right after its name. */
        private void place() {
            if (layer == null) return;
            layer.getLocationOnScreen(origin);
            boolean rtlText;
            for (Pin p : pins) {
                if (p.host == null || p.mark == null) continue;
                if (!p.host.isShown() || !ComposeNodes.boundsOf(p.host, p.node, r) || r.height() <= 0) {
                    p.mark.setVisibility(View.GONE);
                    continue;
                }
                int size = Math.max(Math.round(r.height() * 0.62f), 12);
                ViewGroup.LayoutParams lp = p.mark.getLayoutParams();
                if (lp != null && lp.width != size) { lp.width = size; lp.height = size; p.mark.setLayoutParams(lp); }
                // a user name is written left to right: the badge goes after its right edge
                rtlText = false;
                float x = rtlText ? r.left - size - size * 0.25f : r.right + size * 0.25f;
                p.mark.setTranslationX(x - origin[0]);
                p.mark.setTranslationY(r.centerY() - size / 2f - origin[1]);
                p.mark.setVisibility(View.VISIBLE);
            }
        }

        /** TextViews are badged in place; Compose views are collected for reading. */
        private void walk(View v, List<View> compose, int depth) {
            if (depth > 80 || v.getVisibility() != View.VISIBLE || v.getAlpha() == 0f) return;
            Object tag = v.getTag();
            if (tag instanceof String && ((String) tag).startsWith("ifl")) return;
            // a list drawn again by Venista's collapser (alpha 0) is read by its twin's rows, not here
            if (v.getClass().getName().endsWith("AndroidComposeView")) { if (v.isShown() && v.getAlpha() > 0f) compose.add(v); return; }
            if (v instanceof TextView) { text((TextView) v); return; }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), compose, depth + 1);
            }
        }

        private void text(TextView tv) {
            if (tv instanceof android.widget.EditText) return;
            CharSequence c = tv.getText();
            if (c == null || c.length() == 0 || c.length() > 30) return;
            String name = c.toString().trim();
            Drawable[] cur = tv.getCompoundDrawablesRelative();
            boolean has = cur[2] instanceof VerifiedMark.Badge;
            boolean want = LocalBadge.shows(name);
            if (want && !has) {
                VerifiedMark.Badge b = new VerifiedMark.Badge();
                int size = Math.round(tv.getTextSize() * 0.72f);
                b.setBounds(0, 0, size, size);
                tv.setTag(0x7f0f1f09, cur[2]);
                tv.setCompoundDrawablesRelative(cur[0], cur[1], b, cur[3]);
                tv.setCompoundDrawablePadding(Math.round(4 * a.getResources().getDisplayMetrics().density));
                hideOwn(tv);
                if (noted.add("t:" + name)) Trace.step("badge.paint", "badge drawn after @" + name + " (text view)");
            } else if (!want && has) {
                Object old = tv.getTag(0x7f0f1f09);
                tv.setCompoundDrawablesRelative(cur[0], cur[1], old instanceof Drawable ? (Drawable) old : null, cur[3]);
            } else if (want) hideOwn(tv);
        }

        /** Instagram's own badge picture beside the name, if it drew one. */
        private void hideOwn(TextView tv) {
            if (!(tv.getParent() instanceof ViewGroup)) return;
            ViewGroup g = (ViewGroup) tv.getParent();
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (!(c instanceof ImageView) || c.getId() == View.NO_ID || c.getVisibility() != View.VISIBLE) continue;
                try {
                    if (c.getResources().getResourceEntryName(c.getId()).contains("verified")) c.setVisibility(View.GONE);
                } catch (Throwable ignored) { }
            }
        }

        private void ensureLayer(View decor) {
            if (!(decor instanceof ViewGroup)) return;
            if (layer != null && layer.getParent() == decor) return;
            layer = new FrameLayout(a);
            layer.setTag("ifl_badges");
            layer.setClickable(false);
            layer.setFocusable(false);
            ((ViewGroup) decor).addView(layer, new FrameLayout.LayoutParams(-1, -1));
            pins.clear();
        }

        private void clear() {
            if (layer != null) layer.removeAllViews();
            pins.clear();
        }
    }
}
