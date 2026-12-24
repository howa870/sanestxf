package venista.app.ui;

import android.app.Application;

/**
 * Intentionally inert under SAFSATA ULTRA LUXURY.
 *
 * <p>Instagram's native UI, buttons, text, icons, media, Compose screens, and night mode are left
 * 100% untouched. Only SAFSATA's own windows and add-ons are styled via {@link SafsataStyle}.</p>
 */
public final class InstagramThemeEngine {
    private static volatile boolean attached;

    private InstagramThemeEngine() {}

    public static void start(Application app) {
        if (attached) return;
        attached = true;
        SafsataThemes.attachAppContext(app);
    }

    public static void requestRefresh() {
        // No-op: Instagram native views are never recolored.
    }

    public static int lastThemedViews() {
        return 0;
    }

    public static String lastScreenName() {
        return "";
    }

    public static long lastAppliedAt() {
        return 0L;
    }
}
