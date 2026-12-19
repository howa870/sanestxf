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

    /** True while screenshot alerts must not be reported to other people. */
    public static boolean screenshotShield() {
        Boolean v = shield;
        if (v == null) { v = read(SCREENSHOT_SHIELD, false); shield = v; }
        return v;
    }

    /** True while Instagram should believe this is an employee build. */
    public static boolean employee() {
        Boolean v = employee;
        if (v == null) { v = read(EMPLOYEE, true); employee = v; }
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
        if (v == null) { v = read(HIDE_THREADS, true); hideThreads = v; }
        return v;
    }

    /** True while chat message times show their full date (2010/11/11 8:30). */
    public static boolean dmFullDates() {
        Boolean v = dmFullDates;
        if (v == null) { v = read(DM_FULL_DATES, true); dmFullDates = v; }
        return v;
    }

    /** True while reels and videos must play in the highest quality (asked by the player). */
    public static boolean maxVideoQuality() {
        Boolean v = maxVideoQuality;
        if (v == null) { v = read(MAX_VIDEO_QUALITY, false); maxVideoQuality = v; }
        return v;
    }

    public static void set(Context context, String key, boolean on) {
        context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(key, on).apply();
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
        // our server-side kill-switch / panic can disable any feature without a new APK
        if (!venista.app.sec.RemoteConfig.featureEnabled(context, key)) return false;
        boolean def =EMPLOYEE.equals(key) || TRACE.equals(key) || TRACE_TAPS.equals(key) || TRACE_DEEP.equals(key) || DM_SAVE.equals(key) || DM_ALERTS.equals(key) || HIDE_THREADS_PROFILE.equals(key) || HIDE_SUBSCRIPTIONS.equals(key) || STORY_MENTIONS.equals(key) || VISIT_LOG.equals(key) || CONVERT_H264.equals(key) || DM_MEDIA_SAVE.equals(key) || HIDE_META_APPS.equals(key) || HIDE_PEOPLE_SUGGESTIONS.equals(key) || POST_BUTTONS.equals(key) || HIDE_THREADS.equals(key) || DM_FULL_DATES.equals(key);
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, def);
    }

    private static boolean read(String key, boolean def) {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method m = at.getMethod("currentApplication");
            Application app = (Application) m.invoke(null);
            if (app == null) return def;
            SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            return p.getBoolean(key, def);
        } catch (Throwable t) {
            return def;
        }
    }
}
