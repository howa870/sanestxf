package venista.app.media;

import android.app.Activity;
import android.app.Application;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;

import venista.app.trace.Trace;

/**
 * A download button at the top of a reel's action column (above the like button). It is placed
 * again before every frame from where the like button is, so it slides, fades and scrolls
 * together with Instagram's own buttons. A tap saves the reel straight away, with its sound.
 */
public final class ReelDownloadButton {
    private static boolean installed;

    private ReelDownloadButton() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                View decor = a.getWindow().getDecorView();
                if (decor.getTag(0x7f0f1f06) != null) return;
                Watcher w = new Watcher(a);
                decor.setTag(0x7f0f1f06, w);
                decor.getViewTreeObserver().addOnPreDrawListener(w);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                try {
                    if (a.getWindow() == null || a.getWindow().getDecorView() == null) return;
                    ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
                    Object tag = decor.getTag(0x7f0f1f06);
                    if (tag instanceof Watcher) {
                        Watcher w = (Watcher) tag;
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) vto.removeOnPreDrawListener(w);
                        if (w.button != null && w.button.getParent() instanceof ViewGroup) {
                            ((ViewGroup) w.button.getParent()).removeView(w.button);
                        }
                        w.button = null;
                        decor.setTag(0x7f0f1f06, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final int ufi, like;
        ImageView button;
        boolean shownOnce;
        final Rect r = new Rect();
        final int[] at = new int[2], origin = new int[2];

        Watcher(Activity a) {
            this.a = a;
            ufi = a.getResources().getIdentifier("clips_ufi_component", "id", a.getPackageName());
            like = a.getResources().getIdentifier("like_button", "id", a.getPackageName());
        }

        @Override public boolean onPreDraw() {
            try {
                if (a.isFinishing() || a.isDestroyed()) return true;
                if (ufi == 0 || like == 0 || a.getWindow() == null) return true;
                ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
                if (decor == null || decor.getWidth() <= 0) return true;
                View target = visibleLike(decor);
                if (target == null || target.getWidth() <= 0) { hide(); return true; }
                if (!shownOnce) { shownOnce = true; Trace.step("reel.button", "shown next to reel action column"); }
                target.getLocationOnScreen(at);
                decor.getLocationOnScreen(origin);
                float density = a.getResources().getDisplayMetrics().density;
                int size = Math.max(Math.round(36 * density), Math.round(target.getWidth() * 0.92f));
                if (button == null || button.getParent() == null) {
                    button = new ImageView(a);
                    button.setImageDrawable(new Icon());
                    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                    bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    bg.setColor(0x66000000);
                    button.setBackground(bg);
                    int pad = Math.round(5 * density);
                    button.setPadding(pad, pad, pad, pad);
                    button.setContentDescription(venista.app.ui.Txt.s(venista.app.R.string.ifl_reel_save));
                    button.setOnClickListener(v -> {
                        Trace.event("ACT", "SAFSATA button: reel download");
                        MediaGrab.chooseVideo(a, "CLIPS");
                    });
                    decor.addView(button, new FrameLayout.LayoutParams(size, size));
                }
                ViewGroup.LayoutParams lp = button.getLayoutParams();
                if (lp.width != size || lp.height != size) { lp.width = size; lp.height = size; button.setLayoutParams(lp); }

                float margin = 10 * density;
                float targetCenterX = (at[0] - origin[0]) + target.getWidth() / 2f;
                float targetTopY = at[1] - origin[1];
                // Place directly above the action column (matching side) if space allows, otherwise opposite side
                boolean likeOnRight = targetCenterX > decor.getWidth() / 2f;
                float tx = likeOnRight ? (at[0] - origin[0] + (target.getWidth() - size) / 2f) : margin;
                float ty = targetTopY - size - margin;
                if (ty < 72 * density) {
                    tx = likeOnRight ? margin : (decor.getWidth() - size - margin);
                    ty = Math.max(72 * density, targetTopY);
                }
                button.setTranslationX(Math.max(0f, Math.min(decor.getWidth() - size, tx)));
                button.setTranslationY(Math.max(0f, Math.min(decor.getHeight() - size, ty)));

                // follow the column's own fading (e.g. while the caption is open)
                View column = (View) target.getParent();
                if (column != null && column.getParent() instanceof View) column = (View) column.getParent();
                button.setAlpha(column == null ? 1f : column.getAlpha() * target.getAlpha());
                button.setVisibility(View.VISIBLE);
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("reel.button", t);
            }
            return true;
        }

        /** The like button of the reel that is on screen (others in the pager are off to a side). */
        private View last;
        private long lastWalk;

        private View visibleLike(View root) {
            if (root.findViewById(ufi) == null) { last = null; return null; } // no reels on screen
            long now = android.os.SystemClock.uptimeMillis();
            if (last != null && last.isAttachedToWindow() && last.isShown() && last.getGlobalVisibleRect(r)
                    && r.width() >= last.getWidth() * 0.9f && (now - lastWalk < 300)) return last;
            lastWalk = now;
            last = find(root, 0);
            return last;
        }

        private View find(View v, int depth) {
            if (depth > 90 || v.getVisibility() != View.VISIBLE || v == button) return null;
            if (v.getId() == like && underUfi(v)
                    && v.getGlobalVisibleRect(r) && r.width() >= v.getWidth() * 0.9f && r.height() >= v.getHeight() * 0.9f) return v;
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View f = find(g.getChildAt(i), depth + 1);
                    if (f != null) return f;
                }
            }
            return null;
        }

        private void hide() {
            if (button != null) button.setVisibility(View.GONE);
        }

        /** The reel's action column holds it, a few levels up. */
        private boolean underUfi(View v) {
            Object p = v.getParent();
            for (int i = 0; i < 5 && p instanceof View; i++, p = ((View) p).getParent()) {
                if (((View) p).getId() == ufi) return true;
            }
            return false;
        }
    }

    /** White download arrow over a tray, with a soft shadow like Instagram's own icons. */
    static final class Icon extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Icon() {
            p.setColor(0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            float x = b.left + b.width() / 2f, y0 = b.top + (b.height() - s) / 2f;
            p.setStrokeWidth(s * 0.085f);
            p.setShadowLayer(s * 0.06f, 0, s * 0.02f, 0x66000000);
            path.reset();
            path.moveTo(x, y0 + s * 0.14f);
            path.lineTo(x, y0 + s * 0.62f);
            path.moveTo(x - s * 0.22f, y0 + s * 0.42f);
            path.lineTo(x, y0 + s * 0.64f);
            path.lineTo(x + s * 0.22f, y0 + s * 0.42f);
            path.moveTo(x - s * 0.36f, y0 + s * 0.66f);
            path.lineTo(x - s * 0.36f, y0 + s * 0.84f);
            path.lineTo(x + s * 0.36f, y0 + s * 0.84f);
            path.lineTo(x + s * 0.36f, y0 + s * 0.66f);
            c.drawPath(path, p);
        }

        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
