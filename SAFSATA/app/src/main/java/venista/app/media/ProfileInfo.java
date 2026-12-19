package venista.app.media;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The id of the profile last opened, taken from the request Instagram itself makes for it
 * (/api/v1/users/{id}/info/ or /feed/user/{id}/). Nothing extra is asked of Instagram.
 */
public final class ProfileInfo {
    private static final Pattern INFO = Pattern.compile("/api/v1/users/(\\d{3,25})/(?:info|full_detail_info)");
    private static final Pattern FEED = Pattern.compile("/api/v1/feed/user/(\\d{3,25})/");
    private static volatile String lastId = "";
    private static volatile long lastAt;

    private ProfileInfo() {}

    /** Called for every request; cheap unless the address is a profile request. Never throws. */
    public static void record(String url) {
        try {
            if (url == null || (!url.contains("/users/") && !url.contains("/feed/user/"))) return;
            Matcher m = INFO.matcher(url);
            if (!m.find()) {
                m = FEED.matcher(url);
                if (!m.find()) return;
            }
            lastId = m.group(1);
            lastAt = System.currentTimeMillis();
        } catch (Throwable ignored) { }
    }

    /** The id of the profile opened in the last few minutes, or "". */
    public static String lastId() {
        return System.currentTimeMillis() - lastAt < 10 * 60_000 ? lastId : "";
    }
}
