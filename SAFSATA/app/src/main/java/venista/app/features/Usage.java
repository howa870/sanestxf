package venista.app.features;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Time spent in Instagram, per day and per part (reels, stories, messages, home, search,
 * profiles, other), counted once a second while Instagram is on screen. Kept on the phone only
 * (prefs "ifl_usage", key "yyyyMMdd|part" = seconds; "yyyyMMdd|opens" = times opened).
 */
public final class Usage {
    public static final String PREFS = "ifl_usage";
    public static final String[] PARTS = {"reels", "stories", "messages", "home", "search", "profiles", "other"};
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, Integer> pending = new HashMap<>();
    private static Activity current;
    private static Application app;
    private static boolean installed;
    private static long lastFlush;

    private Usage() {}

    public static String day(long ms) {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(ms));
    }

    public static void start(Application a) {
        if (installed) return;
        installed = true;
        app = a;
        a.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            int started;
            @Override public void onActivityStarted(Activity act) {
                if (act.getClass().getName().startsWith("venista.")) return;
                if (started++ == 0) add(day(System.currentTimeMillis()) + "|opens", 1);
            }
            @Override public void onActivityStopped(Activity act) {
                if (act.getClass().getName().startsWith("venista.")) return;
                if (--started <= 0) { started = 0; flush(); }
            }
            @Override public void onActivityResumed(Activity act) {
                if (act.getClass().getName().startsWith("venista.")) return;
                current = act;
                MAIN.removeCallbacks(TICK);
                MAIN.postDelayed(TICK, 1000);
            }
            @Override public void onActivityPaused(Activity act) {
                if (current == act) { current = null; MAIN.removeCallbacks(TICK); }
            }
            @Override public void onActivityCreated(Activity act, Bundle b) { }
            @Override public void onActivitySaveInstanceState(Activity act, Bundle b) { }
            @Override public void onActivityDestroyed(Activity act) { }
        });
    }

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            Activity a = current;
            if (a == null || a.isFinishing() || a.isDestroyed()) return;
            try {
                if (a.getWindow() != null) add(day(System.currentTimeMillis()) + "|" + part(a), 1);
                if (System.currentTimeMillis() - lastFlush > 15000) flush();
            } catch (Throwable ignored) { }
            MAIN.postDelayed(this, 1000);
        }
    };

    private static String part(Activity a) {
        if (a == null || a.getWindow() == null) return "other";
        View d = a.getWindow().getDecorView();
        if (d == null) return "other";
        if (shown(a, d, "reel_viewer_root")) return "stories";
        if (shown(a, d, "message_composer_bar") || shown(a, d, "direct_inbox_action_bar")) return "messages";
        if (shown(a, d, "clips_video_container") || shown(a, d, "clips_viewer_view_pager")) return "reels";
        if (shown(a, d, "profile_action_bar")) return "profiles";
        if (shown(a, d, "action_bar_search_edit_text") || selected(a, d, "search_tab")) return "search";
        if (selected(a, d, "feed_tab")) return "home";
        if (selected(a, d, "clips_tab")) return "reels";
        return "other";
    }

    private static boolean shown(Activity a, View d, String name) {
        int id = a.getResources().getIdentifier(name, "id", a.getPackageName());
        View v = id == 0 ? null : d.findViewById(id);
        return v != null && v.isShown();
    }

    private static boolean selected(Activity a, View d, String name) {
        int id = a.getResources().getIdentifier(name, "id", a.getPackageName());
        View v = id == 0 ? null : d.findViewById(id);
        return v != null && v.isShown() && v.isSelected();
    }

    private static synchronized void add(String key, int n) {
        Integer o = pending.get(key);
        pending.put(key, (o == null ? 0 : o) + n);
    }

    private static synchronized void flush() {
        lastFlush = System.currentTimeMillis();
        if (app == null || pending.isEmpty()) return;
        SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor e = p.edit();
        for (Map.Entry<String, Integer> en : pending.entrySet()) e.putInt(en.getKey(), p.getInt(en.getKey(), 0) + en.getValue());
        e.apply();
        pending.clear();
    }

    /** Seconds (or opens) stored for a key, with what is not written yet. */
    public static synchronized int get(Context c, String key) {
        Integer o = pending.get(key);
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(key, 0) + (o == null ? 0 : o);
    }
}
