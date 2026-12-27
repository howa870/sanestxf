package venista.app.ghost;

import android.content.Context;
import android.content.SharedPreferences;

import java.lang.reflect.Method;

/**
 * "Ghost mode" switch for story views.
 *
 * The send-seen-state code inside Instagram is patched to call {@link #isStoryGhost()} before it
 * records a viewed story. That call comes from patched smali with no Context at hand, so the flag
 * is cached in memory and loaded from the app's preferences the first time it is needed.
 */
public final class GhostMode {

    private static final String PREFS = "ifl_ghost_mode";
    private static final String KEY_STORY = "story_ghost";
    private static final String KEY_MASTER = "master_ghost";

    private static volatile Boolean storyGhost;

    private GhostMode() {}

    /** Called from patched Instagram code: must never throw. */
    public static boolean isStoryGhost() {
        Boolean cached = storyGhost;
        if (cached != null) return cached;
        try {
            Context app = currentApplication();
            if (app == null) return false; // too early; do not cache, try again next time
            boolean value = prefs(app).getBoolean(KEY_STORY, false);
            storyGhost = value;
            return value;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void setStoryGhost(Context context, boolean enabled) {
        storyGhost = enabled;
        prefs(context.getApplicationContext()).edit().putBoolean(KEY_STORY, enabled).apply();
    }

    public static boolean isMasterGhost(Context context) {
        if (context == null) return false;
        try {
            return prefs(context.getApplicationContext()).getBoolean(KEY_MASTER, false);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void setMasterGhost(Context context, boolean enabled) {
        if (context == null) return;
        try {
            prefs(context.getApplicationContext()).edit().putBoolean(KEY_MASTER, enabled).apply();
        } catch (Throwable ignored) { }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Context currentApplication() throws Exception {
        Class<?> activityThread = Class.forName("android.app.ActivityThread");
        Method m = activityThread.getMethod("currentApplication");
        return (Context) m.invoke(null);
    }
}
