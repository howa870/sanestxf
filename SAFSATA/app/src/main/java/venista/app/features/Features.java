package venista.app.features;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import java.lang.reflect.Method;

/** On/off switches for the small patches. Read from patched Instagram code, so they never throw. */
public final class Features {
    private static final String PREFS = "ifl_features";
    public static final String SCREENSHOT_SHIELD = "screenshot_shield";
    public static final String EMPLOYEE = "employee";
    public static final String NO_AUTOPLAY = "no_autoplay";
    public static final String HIDE_NOTES = "hide_notes";
    public static final String DM_SAVE = "dm_save";
    public static final String DM_ALERTS = "dm_alerts";
    public static final String HIDE_THREADS_PROFILE = "hide_threads_profile";
    public static final String HIDE_SUBSCRIPTIONS = "hide_subscriptions";
    public static final String STORY_MENTIONS = "story_mentions";
    public static final String VISIT_LOG = "visit_log";
    public static final String CONVERT_H264 = "convert_h264";
    public static final String DM_MEDIA_SAVE = "dm_media_save";
    public static final String HIDE_SUGGESTED_POSTS = "hide_suggested_posts";
    public static final String HIDE_COUNTS = "hide_counts";
    public static final String HIDE_FOLLOW_FEED = "hide_follow_feed";
    public static final String HIDE_COMMENT_BTN = "hide_comment_btn";
    public static final String HIDE_LIKE_BTN = "hide_like_btn";
    public static final String HIDE_SHARE_BTN = "hide_share_btn";
    public static final String HIDE_REEL_SHARE = "hide_reel_share";
    public static final String HIDE_REEL_LIKE = "hide_reel_like";
    public static final String HIDE_LINE_UNDER_NAMES = "hide_line_under_names";
    public static final String HIDE_STORY_REPLY = "hide_story_reply";
    public static final String HIDE_REELS_SUGGESTED = "hide_reels_suggested";
    public static final String HIDE_AUDIO_ICON = "hide_audio_icon";
    public static final String HIDE_GIFS_COMMENTS = "hide_gifs_comments";
    public static final String HIDE_HIGHLIGHTS = "hide_highlights";
    public static final String HIDE_COMMENT_EMOJI_ROW = "hide_comment_emoji_row";
    public static final String HIDE_NOTES_ROW = "hide_notes_row";
    public static final String HIDE_DM_SEARCH = "hide_dm_search";
    public static final String HIDE_META_AI = "hide_meta_ai";
    public static final String HIDE_FACEPILE = "hide_facepile";
    public static final String HIDE_MADE_WITH_EDITS = "hide_made_with_edits";
    public static final String HIDE_CAPTION = "hide_caption";
    public static final String HIDE_LIVE_IN_REELS = "hide_live_in_reels";
    public static final String HIDE_STORY_SEEN_LIST = "hide_story_seen_list";


    public static final String HIDE_META_APPS = "hide_meta_apps";
    public static final String HIDE_PEOPLE_SUGGESTIONS = "hide_people_suggestions";
    public static final String TRACE = "trace";
    public static final String TRACE_TAPS = "trace_taps";
    public static final String TRACE_DEEP = "trace_deep";
    public static final String POST_BUTTONS = "post_buttons";
    public static final String HIDE_TYPING = "hide_typing";
    public static final String HIDE_SEEN = "hide_seen";
    public static final String KEEP_VIEW_ONCE = "keep_view_once";
    public static final String LOCAL_BADGE = "local_badge";
    public static final String HIDE_THREADS = "hide_threads";
    public static final String DM_FULL_DATES = "dm_full_dates";
    public static final String MAX_VIDEO_QUALITY = "max_video_quality";

    // New independent INSTAVION keys (always default OFF)
    public static final String APP_LOCK = "app_lock";
    public static final String CUSTOM_CHAT_SOUNDS = "custom_chat_sounds";
    public static final String CALL_ALERTS = "call_alerts";
    public static final String DL_BY_ACCOUNT = "dl_by_account";
    public static final String DL_SMART_NAME = "dl_smart_name";
    public static final String PRIVATE_VAULT = "private_vault";
    public static final String COPY_TOOLS = "copy_tools";
    public static final String COMMENT_GIF_INFO = "comment_gif_info";
    public static final String EXACT_DATES = "exact_dates";
    public static final String REEL_SHARE_DOWNLOAD = "reel_share_download";

    private static final String KEY_DEFAULTS_V2 = "_instavion_defaults_v2";
    private static final String[] LEGACY_DEFAULT_ON = {
            EMPLOYEE, DM_SAVE, DM_ALERTS, HIDE_THREADS_PROFILE, HIDE_SUBSCRIPTIONS,
            STORY_MENTIONS, VISIT_LOG, CONVERT_H264, DM_MEDIA_SAVE, HIDE_META_APPS,
            HIDE_PEOPLE_SUGGESTIONS, POST_BUTTONS, HIDE_THREADS, DM_FULL_DATES
    };

    public static final String[] ALL_BOOLEAN_KEYS = {
            SCREENSHOT_SHIELD, EMPLOYEE, NO_AUTOPLAY, HIDE_NOTES, DM_SAVE, DM_ALERTS,
            HIDE_THREADS_PROFILE, HIDE_SUBSCRIPTIONS, STORY_MENTIONS, VISIT_LOG,
            CONVERT_H264, DM_MEDIA_SAVE, HIDE_SUGGESTED_POSTS, HIDE_COUNTS,
            HIDE_FOLLOW_FEED, HIDE_COMMENT_BTN, HIDE_LIKE_BTN, HIDE_SHARE_BTN,
            HIDE_REEL_SHARE, HIDE_REEL_LIKE, HIDE_LINE_UNDER_NAMES, HIDE_STORY_REPLY,
            HIDE_REELS_SUGGESTED, HIDE_AUDIO_ICON, HIDE_GIFS_COMMENTS, HIDE_HIGHLIGHTS,
            HIDE_COMMENT_EMOJI_ROW, HIDE_NOTES_ROW, HIDE_DM_SEARCH, HIDE_META_AI,
            HIDE_FACEPILE, HIDE_MADE_WITH_EDITS, HIDE_CAPTION, HIDE_LIVE_IN_REELS,
            HIDE_STORY_SEEN_LIST, HIDE_META_APPS, HIDE_PEOPLE_SUGGESTIONS,
            POST_BUTTONS, HIDE_TYPING, HIDE_SEEN, KEEP_VIEW_ONCE, LOCAL_BADGE,
            HIDE_THREADS, DM_FULL_DATES, MAX_VIDEO_QUALITY,
            APP_LOCK, CUSTOM_CHAT_SOUNDS, CALL_ALERTS, DL_BY_ACCOUNT, DL_SMART_NAME,
            PRIVATE_VAULT, COPY_TOOLS, COMMENT_GIF_INFO, EXACT_DATES, REEL_SHARE_DOWNLOAD
    };

    private static volatile boolean migrated;
    private static volatile Boolean shield;
    private static volatile Boolean employee;
    private static volatile Boolean noAutoplay;
    private static volatile Boolean hideNotes;
    private static volatile Boolean hideTyping;
    private static volatile Boolean hideSeen;
    private static volatile Boolean keepViewOnce;
    private static volatile Boolean localBadge;
    private static volatile Boolean hideThreads;
    private static volatile Boolean dmFullDates;
    private static volatile Boolean maxVideoQuality;

    private Features() {}

    /**
     * One-time migration: fresh installs start with ALL toggles OFF.
     * Existing users (who already have persisted preferences before v2) keep their previous
     * effective values for keys they never explicitly toggled.
     */
    public static void ensureMigrated(Context context) {
        if (migrated || context == null) return;
        synchronized (Features.class) {
            if (migrated) return;
            try {
                SharedPreferences p = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                if (!p.getBoolean(KEY_DEFAULTS_V2, false)) {
                    SharedPreferences.Editor ed = p.edit();
                    if (!p.getAll().isEmpty()) {
                        for (String k : LEGACY_DEFAULT_ON) {
                            if (!p.contains(k)) ed.putBoolean(k, true);
                        }
                    }
                    ed.putBoolean(KEY_DEFAULTS_V2, true).apply();
                }
            } catch (Throwable ignored) { }
            migrated = true;
        }
    }

    /** Invalidates cached volatile flags after a local settings restore. */
    public static void invalidateCache() {
        shield = null;
        employee = null;
        noAutoplay = null;
        hideNotes = null;
        hideTyping = null;
        hideSeen = null;
        keepViewOnce = null;
        localBadge = null;
        hideThreads = null;
        dmFullDates = null;
        maxVideoQuality = null;
    }

    /** True while screenshot alerts must not be reported to other people. */
    public static boolean screenshotShield() {
        Boolean v = shield;
        if (v == null) { v = read(SCREENSHOT_SHIELD, false); shield = v; }
        return v;
    }

    /** True while Instagram should believe this is an employee build. */
    public static boolean employee() {
        Boolean v = employee;
        if (v == null) { v = read(EMPLOYEE, false); employee = v; }
        return v;
    }

    /** True while Instagram must not start videos by itself. */
    public static boolean noAutoplay() {
        Boolean v = noAutoplay;
        if (v == null) { v = read(NO_AUTOPLAY, false); noAutoplay = v; }
        return v;
    }

    /** True while the notes tray in the inbox must not load. */
    public static boolean hideNotes() {
        Boolean v = hideNotes;
        if (v == null) { v = read(HIDE_NOTES, false); hideNotes = v; }
        return v;
    }

    /** True while the typing indicator must not be sent. */
    public static boolean hideTyping() {
        Boolean v = hideTyping;
        if (v == null) { v = read(HIDE_TYPING, false); hideTyping = v; }
        return v;
    }

    /** True while opening a chat must not mark it as seen for the other person. */
    public static boolean hideSeen() {
        Boolean v = hideSeen;
        if (v == null) { v = read(HIDE_SEEN, false); hideSeen = v; }
        return v;
    }

    /** True while view-once photos, videos and voice messages must stay replayable. */
    public static boolean keepViewOnce() {
        Boolean v = keepViewOnce;
        if (v == null) { v = read(KEEP_VIEW_ONCE, false); keepViewOnce = v; }
        return v;
    }

    /** True while your own account shows the blue badge (only on this phone). */
    public static boolean localBadge() {
        Boolean v = localBadge;
        if (v == null) { v = read(LOCAL_BADGE, false); localBadge = v; }
        return v;
    }

    /** True while Threads cards are folded away in the feed. */
    public static boolean hideThreads() {
        Boolean v = hideThreads;
        if (v == null) { v = read(HIDE_THREADS, false); hideThreads = v; }
        return v;
    }

    /** True while chat message times show their full date (2010/11/11 8:30). */
    public static boolean dmFullDates() {
        Boolean v = dmFullDates;
        if (v == null) { v = read(DM_FULL_DATES, false); dmFullDates = v; }
        return v;
    }

    /** True while reels and videos must play in the highest quality (asked by the player). */
    public static boolean maxVideoQuality() {
        Boolean v = maxVideoQuality;
        if (v == null) { v = read(MAX_VIDEO_QUALITY, false); maxVideoQuality = v; }
        return v;
    }

    public static void set(Context context, String key, boolean on) {
        if (context == null || key == null) return;
        try {
            ensureMigrated(context);
            context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(key, on).apply();
        } catch (Throwable ignored) { }
        if (SCREENSHOT_SHIELD.equals(key)) shield = on;
        if (EMPLOYEE.equals(key)) employee = on;
        if (NO_AUTOPLAY.equals(key)) noAutoplay = on;
        if (HIDE_NOTES.equals(key)) hideNotes = on;
        if (HIDE_TYPING.equals(key)) hideTyping = on;
        if (HIDE_SEEN.equals(key)) hideSeen = on;
        if (KEEP_VIEW_ONCE.equals(key)) keepViewOnce = on;
        if (LOCAL_BADGE.equals(key)) localBadge = on;
        if (HIDE_THREADS.equals(key)) hideThreads = on;
        if (DM_FULL_DATES.equals(key)) dmFullDates = on;
        if (MAX_VIDEO_QUALITY.equals(key)) maxVideoQuality = on;
    }

    public static boolean get(Context context, String key) {
        if (context == null || key == null) return false;
        try {
            ensureMigrated(context);
            return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean read(String key, boolean def) {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method m = at.getMethod("currentApplication");
            Application app = (Application) m.invoke(null);
            if (app == null) return def;
            ensureMigrated(app);
            SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            return p.getBoolean(key, def);
        } catch (Throwable t) {
            return def;
        }
    }
}
