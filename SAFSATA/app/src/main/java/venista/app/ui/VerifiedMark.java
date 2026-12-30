package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import venista.app.diag.Diag;
import venista.app.features.LocalBadge;

/**
 * The blue badge drawn next to the username in a profile's top bar, for the own account and the
 * accounts in verified_users.txt. Instagram leaves the little icon spot next to the title empty
 * however its data reads, so the badge is put there directly.
 */
public final class VerifiedMark {
    private static boolean installed;
    private static final Object TAG = "ifl_verified_mark";

    private VerifiedMark() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f04) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(a);
                decor.setTag(0x7f0f1f04, w);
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
                    Object tag = decor.getTag(0x7f0f1f04);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f04, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final int title, icons, noteField;
        long last;

        Watcher(Activity a) {
            this.a = a;
            title = a.getResources().getIdentifier("action_bar_title", "id", a.getPackageName());
            icons = a.getResources().getIdentifier("action_bar_little_icon_container", "id", a.getPackageName());
            noteField = a.getResources().getIdentifier("pog_bubble_text", "id", a.getPackageName());
        }

        TextView follow;
        String lookedFor;
        long lookedAt;
        Boolean lookedState;
        String followFor;
        Boolean followState;

        /** Under the username of someone else's profile: whether that account follows you. */
        private void followsMe(View decor, TextView title, String name) {
            String self = LocalBadge.selfName;
            Boolean state = null;
            long now = SystemClock.uptimeMillis();
            if (name.equals(lookedFor) && now - lookedAt < 5000) state = lookedState;
            else if (self == null || !self.equalsIgnoreCase(name.trim())) {
                String json = venista.app.features.UserData.json(name.trim());
                if (json != null) {
                    try {
                        org.json.JSONObject o = new org.json.JSONObject(json);
                        org.json.JSONObject f = o.optJSONObject("friendship_status");
                        Object v = f != null && f.has("followed_by") ? f.opt("followed_by") : o.opt("followed_by");
                        if (v instanceof Boolean) state = (Boolean) v;
                    } catch (Throwable ignored) { }
                }
                lookedFor = name;
                lookedAt = now;
                lookedState = state;
            }
            if (state == null || !title.isShown()) {
                if (follow != null) follow.setVisibility(View.GONE);
                return;
            }
            if (!(decor instanceof ViewGroup)) return;
            ViewGroup root = (ViewGroup) decor;
            if (follow == null || follow.getParent() == null) {
                follow = new TextView(a);
                follow.setTextSize(10.5f);
                follow.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                int p = Math.round(7 * a.getResources().getDisplayMetrics().density);
                follow.setPadding(p, Math.round(p / 3f), p, Math.round(p / 3f));
                root.addView(follow, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            if (!name.equals(followFor) || !state.equals(followState)) {
                followFor = name;
                followState = state;
                follow.setText(venista.app.ui.Txt.s(state ? venista.app.R.string.ifl_follows_you : venista.app.R.string.ifl_not_follows_you));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(state ? 0xFF1F8A4C : 0xFF4A5056);
                bg.setCornerRadius(40);
                follow.setBackground(bg);
                follow.setTextColor(0xFFFFFFFF);
                venista.app.trace.Trace.step("follows.me", "@" + name + " follows you: " + state);
            }
            int[] at = new int[2], origin = new int[2];
            title.getLocationOnScreen(at);
            decor.getLocationOnScreen(origin);
            follow.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            float textBottom = at[1] + title.getHeight() / 2f + title.getTextSize() * 0.75f;
            follow.setTranslationX(at[0] - origin[0] + (title.getWidth() - follow.getMeasuredWidth()) / 2f);
            follow.setTranslationY(textBottom - origin[1]);
            follow.setVisibility(View.VISIBLE);
        }

        private void longNotes(View decor) {
            if (noteField == 0) return;
            View n = decor.findViewById(noteField);
            if (n instanceof android.widget.EditText) lift((android.widget.EditText) n);
        }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            long now = SystemClock.uptimeMillis();
            if (now - last < 250 || title == 0) return true;
            last = now;
            try {
                View decor = a.getWindow().getDecorView();
                if (decor == null) return true;
                longNotes(decor);
                View t = decor.findViewById(title);
                if (!(t instanceof TextView) || !t.isShown()) {
                    if (follow != null) follow.setVisibility(View.GONE);
                    return true;
                }
                TextView tv = (TextView) t;
                CharSequence rawText = tv.getText();
                if (rawText == null) return true;
                String name = rawText.toString();
                boolean want = LocalBadge.shows(name);
                if (want) {
                    // Instagram's own badge view can come up empty (its picture is never drawn): it is
                    // put away and ours, always drawn, takes its place
                    View own = ownBadge(tv);
                    if (own != null) {
                        own.setVisibility(View.GONE);
                        if (!name.equals(hiddenOwnFor)) {
                            hiddenOwnFor = name;
                            Diag.note("badge.mark", "Instagram's own badge view for @" + name + " put away, ours drawn instead ("
                                    + (own instanceof ImageView && ((ImageView) own).getDrawable() != null
                                    ? ((ImageView) own).getDrawable().getClass().getSimpleName() + " " + ((ImageView) own).getDrawable().getIntrinsicWidth() + "px"
                                    : "no picture") + ")");
                        }
                    }
                }
                android.graphics.drawable.Drawable[] cur = tv.getCompoundDrawablesRelative();
                boolean has = cur[2] instanceof Badge;
                if (want && !has) {
                    // the badge rides on the title itself, right after the name: it can never be
                    // placed over or under it, and it stays put while the bar redraws
                    Badge b = new Badge();
                    int size = Math.round(tv.getTextSize() * 0.72f); // the size of Instagram's own badge next to a name
                    b.setBounds(0, 0, size, size);
                    tv.setTag(0x7f0f1f09, cur[2]);
                    tv.setCompoundDrawablesRelative(cur[0], cur[1], b, cur[3]);
                    tv.setCompoundDrawablePadding(Math.round(4 * a.getResources().getDisplayMetrics().density));
                    Diag.note("badge.mark", "on the title of @" + name);
                } else if (!want && has) {
                    Object old = tv.getTag(0x7f0f1f09);
                    tv.setCompoundDrawablesRelative(cur[0], cur[1], old instanceof android.graphics.drawable.Drawable ? (android.graphics.drawable.Drawable) old : null, cur[3]);
                }
                followsMe(decor, tv, name);
            } catch (Throwable e) {
                Diag.fail("badge.mark", e);
            }
            return true;
        }
    }

    /**
     * Instagram's note field stops at a set number of characters. Its length limits are lifted
     * to 10,000 (Instagram's servers may still refuse a long note).
     */
    private static final Object LONG = "ifl_long_note";

    static void lift(android.widget.EditText e) {
        if (e.getTag(0x7f0f1f05) == LONG) return;
        android.text.InputFilter[] fs = e.getFilters();
        List<android.text.InputFilter> keep = new java.util.ArrayList<>();
        int was = -1;
        for (android.text.InputFilter f : fs) {
            if (f instanceof android.text.InputFilter.LengthFilter) { was = ((android.text.InputFilter.LengthFilter) f).getMax(); continue; }
            keep.add(f);
        }
        keep.add(new android.text.InputFilter.LengthFilter(10_000));
        e.setFilters(keep.toArray(new android.text.InputFilter[0]));
        e.setTag(0x7f0f1f05, LONG);
        Diag.note("notes.limit", "lifted from " + was + " to 10000");
    }

    private static String hiddenOwnFor;

    /** Instagram's own badge view next to this title, while it is shown; null when there is none. */
    private static View ownBadge(TextView title) {
        Object parent = title.getParent();
        if (!(parent instanceof View)) return null;
        View p = (View) parent;
        for (int up = 0; up < 3 && p instanceof ViewGroup; up++, p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            View v = ownBadgeIn((ViewGroup) p, 0);
            if (v != null) return v;
        }
        return null;
    }

    private static View ownBadgeIn(ViewGroup g, int depth) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE || c.getTag() == TAG) continue;
            if (c instanceof ImageView) {
                try {
                    String n = c.getId() == View.NO_ID ? "" : c.getResources().getResourceEntryName(c.getId());
                    if (n.contains("verified")) return c;
                } catch (Throwable ignored) { }
            }
            if (depth < 2 && c instanceof ViewGroup) {
                View v = ownBadgeIn((ViewGroup) c, depth + 1);
                if (v != null) return v;
            }
        }
        return null;
    }

    /** Instagram's blue scalloped badge with a white check. */
    public static final class Badge extends Drawable {
        private final Paint blue = new Paint(Paint.ANTI_ALIAS_FLAG), white = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public Badge() {
            blue.setColor(0xFF0095F6);
            white.setColor(0xFFFFFFFF);
            white.setStyle(Paint.Style.STROKE);
            white.setStrokeCap(Paint.Cap.ROUND);
            white.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public void draw(Canvas c) {
            float w = getBounds().width(), h = getBounds().height();
            float cx = getBounds().left + w / 2f, cy = getBounds().top + h / 2f, r = Math.min(w, h) / 2f;
            path.reset();
            int n = 16;
            for (int i = 0; i <= n; i++) {
                double ang = Math.PI * 2 * i / n - Math.PI / 2;
                float rr = (i % 2 == 0) ? r : r * 0.86f;
                float x = cx + (float) (Math.cos(ang) * rr), y = cy + (float) (Math.sin(ang) * rr);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, blue);
            white.setStrokeWidth(r * 0.2f);
            Path check = new Path();
            check.moveTo(cx - r * 0.38f, cy + r * 0.02f);
            check.lineTo(cx - r * 0.1f, cy + r * 0.3f);
            check.lineTo(cx + r * 0.42f, cy - r * 0.28f);
            c.drawPath(check, white);
        }

        @Override public void setAlpha(int alpha) { blue.setAlpha(alpha); white.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
