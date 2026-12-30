package venista.app.archive;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import venista.app.diag.Diag;
import venista.app.trace.Trace;

/**
 * A log of the accounts whose profile was opened and of what was typed into Instagram's search,
 * kept in the archive (Venista settings → archive → visits and searches). Each profile visit
 * keeps when it opened and closed, where it was opened from (the search typed just before, or
 * the screen), what the profile header showed (name, counts, follow state, bio…) and the full
 * account data when Venista read it. Nothing is sent anywhere.
 */
public final class VisitLog {
    private static final VisitLog I = new VisitLog();
    private static boolean installed;

    private Application app;
    // the open profile visit
    private String openUser;
    private long openId = -1, openAt;
    private JSONObject openInfo;
    // the search being typed
    private String query = "";
    private long queryChanged, queryId = -1, queryAt;
    private String lastSearch;
    private long lastSearchAt;
    // last reel author logged
    private String lastReelAuthor;
    private long lastReelAt;

    private VisitLog() {}

    public static void start(Application a) {
        if (installed) return;
        installed = true;
        I.app = a;
        a.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity act) {
                if (act == null || act.isFinishing() || act.isDestroyed()) return;
                if (!act.getClass().getName().startsWith("com.instagram")) return;
                if (act.getWindow() == null) return;
                View decor = act.getWindow().getDecorView();
                if (decor == null || decor.getTag(0x7f0f1f0b) != null) return;
                ViewTreeObserver vto = decor.getViewTreeObserver();
                if (vto == null || !vto.isAlive()) return;
                Watcher w = new Watcher(act);
                decor.setTag(0x7f0f1f0b, w);
                vto.addOnPreDrawListener(w);
            }
            @Override public void onActivityPaused(Activity act) { }
            @Override public void onActivityCreated(Activity act, Bundle b) { }
            @Override public void onActivityStarted(Activity act) { }
            @Override public void onActivityStopped(Activity act) { }
            @Override public void onActivitySaveInstanceState(Activity act, Bundle b) { }
            @Override public void onActivityDestroyed(Activity act) {
                try {
                    if (act == null || act.getWindow() == null) return;
                    View decor = act.getWindow().getDecorView();
                    if (decor == null) return;
                    Object tag = decor.getTag(0x7f0f1f0b);
                    if (tag instanceof ViewTreeObserver.OnPreDrawListener) {
                        ViewTreeObserver vto = decor.getViewTreeObserver();
                        if (vto != null && vto.isAlive()) {
                            vto.removeOnPreDrawListener((ViewTreeObserver.OnPreDrawListener) tag);
                        }
                        decor.setTag(0x7f0f1f0b, null);
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity a;
        final int bar, title, search, reelAuthor;
        long last;

        Watcher(Activity a) {
            this.a = a;
            bar = id(a, "profile_action_bar");
            title = id(a, "action_bar_title");
            search = id(a, "action_bar_search_edit_text");
            reelAuthor = id(a, "clips_author_username");
        }

        @Override public boolean onPreDraw() {
            if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return true;
            long now = SystemClock.uptimeMillis();
            if (now - last < 400) return true;
            last = now;
            if (!venista.app.features.FeatureVisibility.ARCHIVE_ENABLED) return true;
            try {
                if (!venista.app.features.Features.get(a, venista.app.features.Features.VISIT_LOG)) return true;
                View decor = a.getWindow().getDecorView();
                if (decor == null) return true;
                I.searchTick(decor, search);
                I.profileTick(a, decor, bar, title);
                I.reelTick(decor, reelAuthor);
            } catch (Throwable t) {
                Diag.fail("visits", t);
            }
            return true;
        }
    }

    // ---- searches -------------------------------------------------------------------------------

    private void searchTick(View decor, int searchId) {
        View v = searchId == 0 ? null : decor.findViewById(searchId);
        CharSequence rawQ = v instanceof EditText && v.isShown() ? ((EditText) v).getText() : null;
        String q = rawQ == null ? "" : rawQ.toString().trim();
        long now = System.currentTimeMillis();
        if (!q.equals(query)) {
            query = q;
            queryChanged = now;
            return;
        }
        // kept once typing has paused for a moment; typing on (adding letters) updates the same entry
        if (q.isEmpty() || now - queryChanged < 1200) return;
        if (q.equals(lastSearch)) return;
        Archive db = Archive.get(app);
        if (queryId >= 0 && lastSearch != null && now - queryAt < 60_000
                && (q.startsWith(lastSearch) || lastSearch.startsWith(q))) {
            db.updateVisit(queryId, null, q, null);
        } else {
            Archive.Visit s = new Archive.Visit();
            s.at = now;
            s.kind = "search";
            s.query = q;
            s.source = "Instagram search";
            queryId = db.addVisit(s);
            queryAt = now;
        }
        lastSearch = q;
        lastSearchAt = now;
        Trace.step("visits.search", "search kept: \"" + q + "\"");
    }

    // ---- profiles -------------------------------------------------------------------------------

    private void profileTick(Activity a, View decor, int barId, int titleId) {
        View bar = barId == 0 ? null : decor.findViewById(barId);
        String user = null;
        if (bar != null && bar.isShown()) {
            View t = titleId == 0 ? null : bar.findViewById(titleId);
            if (t instanceof TextView) {
                CharSequence rawTitle = ((TextView) t).getText();
                user = rawTitle == null ? null : rawTitle.toString().trim();
            }
            if (user != null && !user.matches("[A-Za-z0-9._]{1,30}")) user = null;
        }
        long now = System.currentTimeMillis();
        if (user != null && user.equals(openUser)) {
            // the header fills in while the profile loads: keep the fullest reading
            JSONObject h = header(decor);
            if (h.length() > (openInfo == null ? 0 : openInfo.length())) {
                openInfo = h;
                Archive.get(app).updateVisit(openId, now, null, details(user, h));
            } else Archive.get(app).updateVisit(openId, now, null, null);
            return;
        }
        if (openUser != null) close(now);
        if (user == null) return;
        boolean self = user.equalsIgnoreCase(venista.app.features.LocalBadge.selfName);
        openUser = user;
        openAt = now;
        openInfo = header(decor);
        Archive.Visit v = new Archive.Visit();
        v.at = now;
        v.left = now;
        v.kind = "profile";
        v.username = user;
        v.source = lastSearch != null && now - lastSearchAt < 120_000 ? "search: " + lastSearch
                : (self ? "own profile" : a.getClass().getSimpleName());
        v.json = details(user, openInfo);
        openId = Archive.get(app).addVisit(v);
        Trace.step("visits.profile", "profile opened: @" + user + " from " + v.source);
    }

    private void close(long now) {
        Archive.get(app).updateVisit(openId, now, null, details(openUser, openInfo));
        Trace.step("visits.profile", "profile closed: @" + openUser + " after " + (now - openAt) / 1000 + "s");
        openUser = null;
        openId = -1;
        openInfo = null;
    }

    // ---- reels ----------------------------------------------------------------------------------

    private void reelTick(View decor, int authorId) {
        if (authorId == 0 || decor == null) return;
        View v = decor.findViewById(authorId);
        if (!(v instanceof TextView) || !v.isShown()) return;
        CharSequence rawAuthor = ((TextView) v).getText();
        if (rawAuthor == null) return;
        String user = rawAuthor.toString().trim();
        if (user.startsWith("@")) user = user.substring(1);
        if (!user.matches("[A-Za-z0-9._]{1,30}")) return;
        long now = System.currentTimeMillis();
        if (user.equalsIgnoreCase(lastReelAuthor) && now - lastReelAt < 15_000L) return;
        lastReelAuthor = user;
        lastReelAt = now;
        Archive.Visit rv = new Archive.Visit();
        rv.at = now;
        rv.left = now;
        rv.kind = "reel";
        rv.username = user;
        rv.source = "Reels viewer";
        Archive.get(app).addVisit(rv);
        Trace.step("visits.reel", "reel seen: @" + user);
    }

    /** Everything the profile header shows, by Instagram's own view names. */
    private static JSONObject header(View decor) {
        JSONObject o = new JSONObject();
        collect(decor, o, 0);
        return o;
    }

    private static void collect(View v, JSONObject o, int depth) {
        if (depth > 60 || v.getVisibility() != View.VISIBLE || o.length() > 40) return;
        if (v.getId() != View.NO_ID) {
            try {
                String n = v.getResources().getResourceEntryName(v.getId());
                if (n.startsWith("profile_header_") || n.equals("bio_text") || n.contains("biography")) {
                    CharSequence t = v instanceof TextView ? ((TextView) v).getText() : v.getContentDescription();
                    if (t != null && t.length() > 0 && !o.has(n)) o.put(n.replace("profile_header_", "").replace("familiar_", ""), t.toString());
                }
            } catch (Throwable ignored) { }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), o, depth + 1);
        }
    }

    /** The stored details: the header reading, the visit count, and the account's full data. */
    private String details(String user, JSONObject header) {
        try {
            JSONObject d = new JSONObject();
            d.put("username", user);
            d.put("profile_link", venista.app.sec.Vt.g(7) + user + "/");
            if (header != null) d.put("profile_header", header);
            d.put("times_opened", Archive.get(app).visitCount(user) + (openId < 0 ? 1 : 0));
            d.put("noted_at", new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US).format(new Date()));
            String full = venista.app.features.UserData.json(user);
            if (full != null) {
                try { d.put("account_data", new JSONObject(full)); } catch (Throwable e) { d.put("account_data", full); }
            }
            return d.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static int id(Activity a, String name) {
        return a.getResources().getIdentifier(name, "id", a.getPackageName());
    }
}
