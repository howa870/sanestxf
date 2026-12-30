package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.List;

import venista.app.diag.Diag;
import venista.app.features.Features;
import venista.app.trace.Trace;

/**
 * Hides parts of Instagram's screens that each have a switch in settings. A part is matched by
 * Instagram's own internal view name (resource id name, which stays in English across languages),
 * so a switch either hides its part or does nothing — it can never crash the app. Several of the
 * hide-features ported from other Instagram patch sets live here; adding another is one row in
 * {@link #RULES}.
 */
public final class UiHider {
    private static boolean installed;

    /** featureKey -> id-name fragments to hide (any match). */
    private static final Object[][] RULES = {
            {Features.HIDE_FOLLOW_FEED, new String[]{"inline_follow_button", "row_profile_header_button_follow"}},
            {Features.HIDE_COMMENT_BTN, new String[]{"row_feed_button_comment", "feed_button_comment"}},
            {Features.HIDE_LIKE_BTN, new String[]{"row_feed_button_like", "feed_button_like"}},
            {Features.HIDE_SHARE_BTN, new String[]{"row_feed_button_share", "feed_button_share"}},
            {Features.HIDE_REEL_SHARE, new String[]{"toolbar_reshare_button"}},
            {Features.HIDE_REEL_LIKE, new String[]{"toolbar_like_button"}},
            {Features.HIDE_LINE_UNDER_NAMES, new String[]{"secondary_label", "row_feed_photo_profile_subtitle"}},
            {Features.HIDE_STORY_REPLY, new String[]{"message_composer_container", "reel_viewer_reply"}},
            {Features.HIDE_REELS_SUGGESTED, new String[]{"netego", "suggested_clips", "clips_netego"}},
            {Features.HIDE_AUDIO_ICON, new String[]{"video_sound", "feed_sound", "sound_toggle_button"}},
            {Features.HIDE_GIFS_COMMENTS, new String[]{"comment_gif", "giphy", "sticker_button_comment"}},
            {Features.HIDE_HIGHLIGHTS, new String[]{"highlights_tray", "reel_tray_profile", "profile_highlights"}},
            {Features.HIDE_COMMENT_EMOJI_ROW, new String[]{"comment_composer_emoji", "quick_reaction_emoji", "emoji_quick_react"}},
            {Features.HIDE_NOTES_ROW, new String[]{"notes_tray", "direct_notes", "notes_inbox"}},
            {Features.HIDE_DM_SEARCH, new String[]{"inbox_search", "direct_search_bar", "thread_list_search"}},
            {Features.HIDE_META_AI, new String[]{"meta_ai", "metaai", "ai_agent", "ai_search"}},
            {Features.HIDE_FACEPILE, new String[]{"facepile", "social_context_facepile", "activity_social_context"}},
            {Features.HIDE_MADE_WITH_EDITS, new String[]{"made_with_edits", "edits_attribution", "clips_edits"}},
            {Features.HIDE_CAPTION, new String[]{"row_feed_comment_textview_layout", "caption_text", "clips_caption"}},
            {Features.HIDE_LIVE_IN_REELS, new String[]{"clips_live", "live_with", "iglive_in_clips"}},
            {Features.HIDE_STORY_SEEN_LIST, new String[]{"reel_viewer_viewers", "story_viewer_list_button", "viewer_count"}},
    };

    private UiHider() {}

    public static void start(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a == null || a.isFinishing() || a.isDestroyed()) return;
                if (!a.getClass().getName().startsWith("com.instagram")) return;
                if (a.getWindow() == null) return;
                View decor = a.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f0f) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(a);
                decor.setTag(0x7f0f1f0f, w);
                vto.addOnPreDrawListener(w);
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
                    Object tag = decor.getTag(0x7f0f1f0f);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f0f, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        long last;
        final java.util.Set<String> noted = new java.util.HashSet<>();

        private final java.util.WeakHashMap<View, String> hiddenByRule = new java.util.WeakHashMap<>();

        Watcher(Activity a) { this.a = a; }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            long now = SystemClock.uptimeMillis();
            if (now - last < 150) return true;
            last = now;
            try {
                java.util.Set<String> activeKeys = new java.util.HashSet<>();
                List<Object[]> on = new ArrayList<>();
                boolean hideNotesFallback = Features.get(a, Features.HIDE_NOTES)
                        && !venista.app.AppEnv.isPatchApplied("feed_tweaks");
                for (Object[] rule : RULES) {
                    String key = (String) rule[0];
                    boolean enabled = Features.get(a, key)
                            || (Features.HIDE_NOTES_ROW.equals(key) && hideNotesFallback);
                    if (enabled) {
                        activeKeys.add(key);
                        on.add(rule);
                    }
                }
                // Restore any view whose owning toggle was turned OFF.
                if (!hiddenByRule.isEmpty()) {
                    java.util.Iterator<java.util.Map.Entry<View, String>> it = hiddenByRule.entrySet().iterator();
                    while (it.hasNext()) {
                        java.util.Map.Entry<View, String> e = it.next();
                        View v = e.getKey();
                        if (v == null || !v.isAttachedToWindow()) {
                            it.remove();
                            continue;
                        }
                        if (!activeKeys.contains(e.getValue())) {
                            try { v.setVisibility(View.VISIBLE); } catch (Throwable ignored) { }
                            it.remove();
                        }
                    }
                }
                if (on.isEmpty()) return true;
                View decor = a.getWindow().getDecorView();
                if (decor != null) walk(decor, on, 0);
            } catch (Throwable t) {
                Diag.fail("ui.hider", t);
            }
            return true;
        }

        private void walk(View v, List<Object[]> on, int depth) {
            if (depth > 80 || v == null || v.getVisibility() == View.GONE) return;
            int id = v.getId();
            if (id != View.NO_ID) {
                String name = null;
                try { name = v.getResources().getResourceEntryName(id); } catch (Throwable ignored) { }
                if (name != null) {
                    for (Object[] rule : on) {
                        String key = (String) rule[0];
                        String[] frags = (String[]) rule[1];
                        for (String f : frags) {
                            if (name.contains(f)) {
                                if (v.getVisibility() != View.GONE) {
                                    v.setVisibility(View.GONE);
                                    hiddenByRule.put(v, key);
                                }
                                if (noted.add(name)) Trace.step("ui.hider", "hid " + name);
                                return; // this view is gone; no need to walk into it
                            }
                        }
                    }
                }
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), on, depth + 1);
            }
        }
    }
}
