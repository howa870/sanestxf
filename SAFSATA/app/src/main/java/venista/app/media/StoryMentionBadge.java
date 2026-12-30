package venista.app.media;

import android.app.Activity;
import android.app.Application;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.LinkedHashSet;

import venista.app.diag.Diag;

/**
 * A small story-sticker-style @ tag at the top of a story that mentions accounts. Tapping it lists them.
 * Read from the story's sticker labels a few times a second, before frames are drawn.
 */
public final class StoryMentionBadge {
    private static boolean installed;

    private static volatile java.util.List<String> CURRENT = new java.util.ArrayList<>();

    private StoryMentionBadge() {}

    /** The accounts mentioned in the story open now (empty when none or no story). */
    /** The account whose story is open now (read from the story header). */
    public static volatile String CURRENT_OWNER;

    public static java.util.List<String> current() {
        return CURRENT;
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
                if (decor == null || decor.getTag(0x7f0f1f02) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(a);
                decor.setTag(0x7f0f1f02, w);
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
                    Object tag = decor.getTag(0x7f0f1f02);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f02, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final int titleId, rowId, stickersId;
        String owner, lastSeen;
        final Rect nameRect = new Rect(), timeRect = new Rect();
        android.widget.ImageView save;
        java.util.List<String> names = new java.util.ArrayList<>();
        TextView badge;
        long last;
        int shownCount = -1;
        final Rect r = new Rect();
        final int[] at = new int[2];

        Watcher(Activity a) {
            this.a = a;
            titleId = a.getResources().getIdentifier("reel_viewer_title", "id", a.getPackageName());
            rowId = a.getResources().getIdentifier("reel_viewer_title_row_compose", "id", a.getPackageName());
            stickersId = a.getResources().getIdentifier("reel_sticker_accessibility_container", "id", a.getPackageName());
        }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            try {
                View decor = a.getWindow().getDecorView();
                if (decor == null) return true;
                // Instagram 459 draws the story header (name and age) with Compose
                View title = rowId == 0 ? null : decor.findViewById(rowId);
                if (title == null || !title.isShown()) title = titleId == 0 ? null : decor.findViewById(titleId);
                if (title == null || !title.isShown() || !title.getGlobalVisibleRect(r)) {
                    hide();
                    return true;
                }
                long now = SystemClock.uptimeMillis();
                if (now - last < 450) {
                    if (badge != null && badge.getVisibility() == View.VISIBLE) position(r);
                    if (save != null && save.getVisibility() == View.VISIBLE) placeSave(r);
                    return true;
                }
                last = now;
                nameRect.setEmpty();
                timeRect.setEmpty();
                View stickers = stickersId == 0 ? null : decor.findViewById(stickersId);
                java.util.List<String> combined = new java.util.ArrayList<>(StoryTools.mentionNames(stickers));
                // Instagram's own data: the story's mentions as it was loaded (hidden + visible)
                String user = null;
                long age = -1;
                if (title instanceof android.widget.TextView) {
                    CharSequence raw = ((android.widget.TextView) title).getText();
                    user = raw == null ? null : raw.toString();
                } else for (venista.app.ui.ComposeNodes.Node n : venista.app.ui.ComposeNodes.read(title)) {
                    String t = n.text == null ? "" : n.text.trim();
                    if (user == null && t.matches("[A-Za-z0-9._]{2,30}")) { user = t; nameRect.set(n.bounds); }
                    else if (age < 0) { age = ageOf(t); if (age >= 0) timeRect.set(n.bounds); }
                }
                UrlCatalog.Entry playing = UrlCatalog.playingNow("", 4000);
                StoryMentions.Story st = StoryMentions.find(user, playing == null ? null : playing.url, age);
                if (st != null) combined.addAll(st.names);
                java.util.List<String> found = StoryMentions.dedupCaseInsensitive(combined);
                String seen = user + "|" + age + "|" + (st != null) + "|" + found.size();
                if (!seen.equals(lastSeen)) {
                    lastSeen = seen;
                    venista.app.trace.Trace.step("mentions", "story of @" + user + ", age " + age + "s, data match " + (st != null)
                            + ", names " + found.size() + ", stored stories " + StoryMentions.count());
                }
                owner = user;
                CURRENT_OWNER = user;
                names = found;
                CURRENT = names;
                // keep a persistent record of who was mentioned (Honista-style archive)
                if (user != null && !found.isEmpty())
                    venista.app.features.MediaCapture.rememberStoryMentions(user, names, age);
                // Keep the download affordance available, but never display an empty @ marker.
                if (!venista.app.features.Features.get(a, venista.app.features.Features.STORY_MENTIONS)) hide();
                else if (found.isEmpty()) hideBadge();
                else { show(decor, found.size()); position(r); }
                saveButton(decor, r);
            } catch (Throwable t) {
                Diag.fail("story.badge", t);
            }
            return true;
        }

        /** "5h", "٥ س", "12m", "2d" … in seconds; -1 when it is not an age. */
        private static long ageOf(String t) {
            if (t.isEmpty() || t.length() > 12) return -1;
            StringBuilder digits = new StringBuilder();
            StringBuilder unit = new StringBuilder();
            for (int i = 0; i < t.length(); i++) {
                char c = t.charAt(i);
                if (Character.isDigit(c)) digits.append(Character.forDigit(Character.digit(c, 10), 10));
                else if (!Character.isWhitespace(c)) unit.append(c);
            }
            if (digits.length() == 0 || digits.length() > 3) return -1;
            long n = Long.parseLong(digits.toString());
            String u = unit.toString().toLowerCase(java.util.Locale.ROOT);
            if (u.startsWith("s") || u.startsWith("ث")) return n;
            if (u.startsWith("m") || u.startsWith("د")) return n * 60;
            if (u.startsWith("h") || u.startsWith("س")) return n * 3600;
            if (u.startsWith("d") || u.startsWith("ي")) return n * 86400;
            if (u.startsWith("w") || u.startsWith("أ") || u.startsWith("ا")) return n * 7 * 86400;
            return -1;
        }

        private void show(View decor, int count) {
            if (badge == null || badge.getParent() == null) {
                badge = new TextView(a);
                badge.setTextColor(Color.WHITE);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                badge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                badge.setMinWidth(dp(28));
                badge.setMinHeight(dp(28));
                badge.setElevation(dp(2));
                badge.setGravity(Gravity.CENTER);
                int p = dp(9);
                badge.setPadding(p, dp(2), p, dp(2));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xCC171717);
                bg.setCornerRadius(dp(7));
                bg.setStroke(dp(1), 0x99FFFFFF);
                badge.setBackground(bg);
                badge.setOnClickListener(v -> {
                    venista.app.trace.Trace.event("ACT", "SAFSATA button: story mentions (" + names.size() + ")");
                    if (names.isEmpty()) MediaGrab.toast(a, venista.app.R.string.ifl_story_no_mentions);
                    else StoryTools.showNames(a, names);
                });
                if (!(decor instanceof ViewGroup)) return;
                ((ViewGroup) decor).addView(badge, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            if (count != shownCount) {
                badge.setText("@ " + count);
                badge.setContentDescription("@ " + count + "؛ اضغط لعرض الحسابات المذكورة في الستوري");
                shownCount = count;
                Diag.note("story.badge", "story mentions " + count);
            }
            badge.setVisibility(View.VISIBLE);
        }

        /** Below the story header, aligned to the username and clamped inside the visible screen. */
        private void position(Rect title) {
            if (badge == null || a.getWindow() == null) return;
            View decor = a.getWindow().getDecorView();
            if (decor == null) return;
            decor.getLocationOnScreen(at);
            boolean rtl = decor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            Rect name = nameRect.isEmpty() ? title : nameRect;
            int w = badge.getWidth() == 0 ? dp(24) : badge.getWidth(), h = badge.getHeight() == 0 ? dp(20) : badge.getHeight();
            int margin = dp(12);
            float x = (rtl ? name.right - w : name.left) - at[0];
            float y = name.bottom + dp(6) - at[1];
            x = Math.max(margin, Math.min(x, decor.getWidth() - w - margin));
            y = Math.max(margin, Math.min(y, decor.getHeight() - h - margin));
            badge.setTranslationX(x);
            badge.setTranslationY(y);
        }

        /** A download button on every story and highlight, under the top bar, at its far end. */
        private void saveButton(View decor, Rect title) {
            if (save == null || save.getParent() == null) {
                save = new android.widget.ImageView(a);
                save.setImageDrawable(new ReelDownloadButton.Icon());
                save.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                int p = dp(10);
                save.setPadding(p, p, p, p);
                // like Instagram's own header icons: plain white with a soft shadow so it shows on light stories
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                bg.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
                bg.setGradientRadius(dp(22));
                bg.setColors(new int[]{0x40000000, 0x00000000});
                save.setBackground(bg);
                save.setElevation(dp(3));
                save.setContentDescription(venista.app.ui.Txt.s(venista.app.R.string.ifl_story_save));
                save.setOnClickListener(v -> {
                    venista.app.trace.Trace.event("ACT", "SAFSATA button: story/highlight download");
                    if (a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return;
                    View dv = a.getWindow().getDecorView();
                    if (dv == null) return;
                    int mc = a.getResources().getIdentifier("reel_viewer_media_container", "id", a.getPackageName());
                    int ml = a.getResources().getIdentifier("reel_viewer_media_layout", "id", a.getPackageName());
                    View media = mc == 0 ? null : dv.findViewById(mc);
                    if (media == null && ml != 0) media = dv.findViewById(ml);
                    StoryTools.save(a, media);
                });
                if (!(decor instanceof ViewGroup)) return;
                ((ViewGroup) decor).addView(save, new FrameLayout.LayoutParams(dp(44), dp(44)));
            }
            save.setVisibility(View.VISIBLE);
            placeSave(title);
        }

        private final Rect more = new Rect();
        private boolean lastRtl;
        private int moreId = -1;

        /**
         * Instagram's own place for header buttons: right beside its "⋯" button, on the inner side.
         * The "⋯" sits at the end Instagram's language puts it, so ours follows the app's language too.
         */
        private void placeSave(Rect title) {
            if (save == null || a.getWindow() == null) return;
            View decor = a.getWindow().getDecorView();
            if (decor == null) return;
            decor.getLocationOnScreen(at);
            if (moreId == -1) moreId = a.getResources().getIdentifier("mimicry_top_right_hamburger_container", "id", a.getPackageName());
            View m = moreId == 0 ? null : decor.findViewById(moreId);
            if (m == null || !m.isShown()) {
                int ex = a.getResources().getIdentifier("reel_header_extras_container", "id", a.getPackageName());
                m = ex == 0 ? null : decor.findViewById(ex);
            }
            int w = dp(44);
            float x, y;
            // the app's own language decides the side; Instagram's "⋯" only gives the height, and
            // only while it really sits at the screen's edge (mid-animation it reported odd places)
            boolean rtl = a.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int sw = decor.getWidth();
            boolean good = m != null && m.isShown() && m.getGlobalVisibleRect(more) && more.width() >= dp(30)
                    && more.height() >= dp(30) && (rtl ? more.left <= dp(12) : more.right >= sw - dp(12));
            if (good) {
                x = rtl ? more.right : more.left - w;
                y = more.centerY() - w / 2f;
            } else {
                x = rtl ? dp(48) : sw - w - dp(48);
                y = title.centerY() - w / 2f;
            }
            if (rtl != lastRtl || save.getTag() == null) {
                lastRtl = rtl;
                save.setTag(Boolean.TRUE);
                venista.app.trace.Trace.step("story.save", "download button beside the menu, " + (rtl ? "right-to-left" : "left-to-right")
                        + (good ? " at " + more.toShortString() : " (menu not usable: placed by language)"));
            }
            save.setTranslationX(x - at[0]);
            save.setTranslationY(y - at[1]);
        }

        private void hide() {
            if (save != null) save.setVisibility(View.GONE);
            CURRENT = new java.util.ArrayList<>();
            CURRENT_OWNER = null; // Do not let bulk-save actions reuse the previous story's owner.
            hideBadge();
        }

        /** Hides only the mentions marker when this story has no discoverable account names. */
        private void hideBadge() {
            if (badge != null) badge.setVisibility(View.GONE);
        }

        private int dp(int v) {
            return Math.round(v * a.getResources().getDisplayMetrics().density);
        }
    }
}
