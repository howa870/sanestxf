package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import java.util.regex.Matcher;

import venista.app.diag.Diag;
import venista.app.font.FontManager;

/**
 * Instagram shows reaction emoji (the long-press reaction bar and the little reaction pills under
 * messages) as pictures of the phone's emoji. They are redrawn with the user's emoji font right
 * before a frame is drawn, so the phone's emoji never shows first. Before this they were swapped
 * on a timer, a moment after they had already appeared.
 */
public final class EmojiImages {
    private static boolean installed;

    private EmojiImages() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f03) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(a);
                decor.setTag(0x7f0f1f03, w);
                vto.addOnPreDrawListener(w);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                try {
                    if (a.getWindow() == null || a.getWindow().getDecorView() == null) return;
                    View decor = a.getWindow().getDecorView();
                    Object tag = decor.getTag(0x7f0f1f03);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f03, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final int row, image;
        boolean noted;
        long lastAll;
        final java.util.Set<String> seenIds = new java.util.HashSet<>();

        /** Pictures labelled with one emoji only (no words), anywhere on screen. */
        private void any(View v, int depth) {
            if (depth > 70 || v.getVisibility() != View.VISIBLE) return;
            if (v instanceof ImageView) {
                CharSequence d = v.getContentDescription();
                if (d == null && v.getParent() instanceof ViewGroup && ((ViewGroup) v.getParent()).getContentDescription() != null
                        && ((ViewGroup) v.getParent()).getChildCount() == 1) d = ((ViewGroup) v.getParent()).getContentDescription();
                if (d != null && d.length() <= 16 && onlyEmoji(d)) {
                    redraw((ImageView) v);
                    String id = "-";
                    try { if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId()); } catch (Throwable ignored) { }
                    if (seenIds.add(id)) venista.app.trace.Trace.step("emoji.images", "emoji picture redrawn with the user's font: " + id + " \"" + d + "\"");
                }
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0, n = g.getChildCount(); i < n; i++) any(g.getChildAt(i), depth + 1);
            }
        }

        private static boolean onlyEmoji(CharSequence d) {
            String s = d.toString().trim();
            if (s.isEmpty()) return false;
            Matcher m = MenuExtras.EMOJI.matcher(s);
            return m.matches();
        }

        Watcher(Activity a) {
            this.a = a;
            row = a.getResources().getIdentifier("emoji_reaction_row", "id", a.getPackageName());
            image = a.getResources().getIdentifier("emoji_image", "id", a.getPackageName());
        }

        @Override public boolean onPreDraw() {
            try {
                if (a.isFinishing() || a.isDestroyed()) return true;
                if (!FontManager.hasEmoji()) return true;
                if (a.getWindow() == null) return true;
                View decor = a.getWindow().getDecorView();
                if (decor == null) return true;
                View r = row == 0 ? null : decor.findViewById(row);
                if (r != null && r.isShown()) walk(r, true, 0);
                // reaction pills under messages live in chat/modal screens
                if (image != 0 && (a.getClass().getName().endsWith("ModalActivity")
                        || a.getClass().getName().contains("Direct")
                        || decor.findViewById(image) != null)) {
                    walk(decor, false, 0);
                }
                // everywhere else (comment emoji bar, story quick reactions, pickers): any picture
                // whose label is just an emoji is redrawn too, read a few times a second
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastAll > 180) { lastAll = now; any(decor, 0); }
            } catch (Throwable t) {
                Diag.fail("emoji.images", t);
            }
            return true;
        }

        private void walk(View v, boolean inRow, int depth) {
            if (depth > 60 || v.getVisibility() != View.VISIBLE) return;
            int id = v.getId();
            boolean here = inRow || (row != 0 && id == row);
            if (v instanceof ImageView && (here || (image != 0 && id == image))) redraw((ImageView) v);
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0, n = g.getChildCount(); i < n; i++) walk(g.getChildAt(i), here, depth + 1);
            }
        }

        private void redraw(ImageView v) {
            int size = Math.max(v.getWidth(), v.getHeight());
            if (size == 0) size = v.getMeasuredWidth();
            if (size == 0) return;
            Object mine = v.getTag();
            if (mine != null && mine == v.getDrawable()) return;
            CharSequence d = v.getContentDescription();
            if (d == null) {
                // the pill's picture carries no label itself; its parent does
                Object p = v.getParent();
                if (p instanceof View) d = ((View) p).getContentDescription();
            }
            if (d == null) return;
            Matcher m = MenuExtras.EMOJI.matcher(d);
            if (!m.find()) return;
            BitmapDrawable drawn = new BitmapDrawable(a.getResources(), MenuExtras.draw(m.group(), size));
            v.setTag(drawn);
            v.setImageDrawable(drawn);
            if (!noted) { noted = true; Diag.note("emoji.images", "redrawn before drawing"); }
        }
    }
}
