package venista.app.sec;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;

import venista.app.trace.Trace;

/**
 * Request-layer blocking: Instagram's network layer calls {@link #onRequest} as each request
 * starts, and we cancel telemetry/analytics uploads by throwing — Instagram's uploader treats that
 * as an ordinary network failure. Content requests (feed, reels, …) are never thrown here; blocking
 * those belongs at the response level, so this stays safe.
 *
 * The approach and the telemetry path list are adapted from FeurStagram
 * (https://github.com/jean-voila/FeurStagram), GPL-3.0 — see NOTICE.
 *
 * Which paths are cancelled is controlled from our own server ({@link RemoteConfig}); the built-in
 * defaults below are the analytics sinks only, so a config-less build still kills tracking and
 * nothing else.
 */
public final class NetBlock {
    private NetBlock() {}

    // Analytics/telemetry sinks only — never login, security, config or content.
    private static final String[] TELEMETRY = {
            "/pigeon_nest",
            "/logging_client_events",
            "/launcher/mobileconfiglogging/",
            "/news/log/",
            "/fbevents.js",
    };

    /** Called from patched smali (TigonServiceLayer) at the start of every request. Never changes it. */
    public static void onRequest(URI uri) throws IOException {
        if (uri == null) return;
        try {
            String path = uri.getPath();
            if (path == null) return;
            if (!telemetryBlocked()) return;
            if (containsAny(path, TELEMETRY) || inRemoteList(path)) {
                Trace.step("netblock", "cancelled telemetry " + path);
                throw new IOException("blocked");
            }
        } catch (IOException io) {
            throw io;
        } catch (Throwable ignored) {
            // never break a request over an unexpected shape
        }
    }

    private static boolean telemetryBlocked() {
        // default ON (kill analytics); the server can turn it off via values.block_telemetry = 0
        return RemoteConfig.value("block_telemetry", 1) != 0;
    }

    // extra paths the server wants cancelled (advanced; empty by default)
    private static boolean inRemoteList(String path) {
        try {
            String list = RemoteConfig.endpoint("block_paths"); // comma-separated
            if (list == null) return false;
            for (String p : list.split(",")) {
                String t = p.trim();
                if (!t.isEmpty() && path.contains(t)) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static boolean containsAny(String path, String[] needles) {
        String p = path.toLowerCase(Locale.ROOT);
        for (String n : needles) if (p.contains(n)) return true;
        return false;
    }
}
