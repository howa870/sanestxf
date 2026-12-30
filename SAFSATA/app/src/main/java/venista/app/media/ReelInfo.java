package venista.app.media;

import android.app.Activity;
import android.app.AlertDialog;
import android.media.MediaMetadataRetriever;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Function;

import venista.app.R;
import venista.app.ui.InfoSheet;
import venista.app.ui.TextActions;
import venista.app.ui.Txt;
import venista.app.ui.ViewText;

/**
 * Everything about the reel on screen in one selectable text: who posted it, the caption, every
 * count Instagram shows (likes, comments, reposts, shares, saves), and the video file itself:
 * size, length, frame rate, bitrate, codec, sound track and the direct links with their expiry.
 */
public final class ReelInfo {
    private ReelInfo() {}

    /** @param find looks a view up by its id name in the open windows */
    public static void show(Activity a, Function<String, View> find) {
        final String user = text(find, "clips_author_username");
        final List<InfoSheet.Row> rows = new ArrayList<>();
        row(rows, Txt.s(R.string.ifl_reel_caption), text(find, "clips_caption_component"), true);
        row(rows, "❤", desc(find, "like_count"), false);
        row(rows, "💬", desc(find, "comment_count"), false);
        row(rows, "🔁", desc(find, "repost_count"), false);
        row(rows, "📤", desc(find, "ufi_text_component"), false);
        row(rows, "🔖", desc(find, "save_count"), false);
        row(rows, "🎵", text(find, "clips_audio_attribution_component"), false);

        UrlCatalog.Entry video = UrlCatalog.playingNow("CLIPS", 8_000);
        if (video == null) video = UrlCatalog.busiest("CLIPS", 20_000);
        final UrlCatalog.Entry v = video, s = video == null ? null : UrlCatalog.audioFor(video);
        MediaGrab.toast(a, R.string.ifl_reel_info_loading);
        final List<InfoSheet.Row> initialRows = new ArrayList<>(rows);
        new Thread(() -> {
            try {
                List<InfoSheet.Row> localRows = new ArrayList<>(initialRows);
                StringBuilder all = new StringBuilder();
                if (!user.isEmpty()) all.append("@").append(user).append('\n');
                if (v != null) {
                    if (venista.app.features.Features.get(a, venista.app.features.Features.EXACT_DATES)) {
                        long takenAt = MediaIndex.takenAtForStream(v.url);
                        if (takenAt > 0L) {
                            String exact = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.US).format(new Date(takenAt * 1000L));
                            localRows.add(0, new InfoSheet.Row("📅", exact, false));
                        }
                    }
                    StringBuilder tech = new StringBuilder();
                    file(tech, "", v, true);
                    localRows.add(new InfoSheet.Row(Txt.s(R.string.ifl_reel_info_video), tech.toString().replace("— ", "").replace(" —\n", "").trim(), true));
                    localRows.add(new InfoSheet.Row(Txt.s(R.string.ifl_reel_link_video), shortLink(v.url), false, v.url));
                } else {
                    localRows.add(new InfoSheet.Row(Txt.s(R.string.ifl_reel_info_video), Txt.s(R.string.ifl_reel_info_novideo), true));
                }
                if (s != null) {
                    StringBuilder tech = new StringBuilder();
                    file(tech, "", s, false);
                    localRows.add(new InfoSheet.Row(Txt.s(R.string.ifl_reel_info_audio), tech.toString().replace("— ", "").replace(" —\n", "").trim(), true));
                    localRows.add(new InfoSheet.Row(Txt.s(R.string.ifl_reel_link_audio), shortLink(s.url), false, s.url));
                }
                for (InfoSheet.Row r : localRows) if (r.copy != null && !r.copy.isEmpty()) all.append(r.label).append(": ").append(r.copy).append('\n');
                final String summary = all.toString().trim();
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    InfoSheet.show(a, null, Txt.s(R.string.ifl_reel_info), user, localRows, summary);
                });
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("reel.info", t);
                MediaGrab.toast(a, R.string.ifl_story_failed);
            }
        }, "IflReelInfo").start();
    }

    private static void row(List<InfoSheet.Row> rows, String label, String value, boolean multi) {
        if (value != null && !value.trim().isEmpty()) rows.add(new InfoSheet.Row(label, value.trim(), multi));
    }

    /** "fbcdn.net/…/AQN3x…kL.mp4": host and the file name cut short; a tap copies the whole link. */
    static String shortLink(String url) {
        try {
            android.net.Uri u = android.net.Uri.parse(url);
            String host = u.getHost() == null ? "" : u.getHost();
            String[] parts = host.split("\\.");
            String shortHost = parts.length >= 2 ? parts[parts.length - 2] + "." + parts[parts.length - 1] : host;
            String name = u.getLastPathSegment() == null ? "" : u.getLastPathSegment();
            if (name.length() > 18) name = name.substring(0, 8) + "…" + name.substring(name.length() - 8);
            return shortHost + "/…/" + name;
        } catch (Throwable t) {
            return url.length() > 40 ? url.substring(0, 38) + "…" : url;
        }
    }

    private static void file(StringBuilder out, String title, UrlCatalog.Entry e, boolean video) {
        if (!title.isEmpty()) out.append("— ").append(title).append(" —\n");
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(e.url, new HashMap<>());
            String w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            String ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            String br = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE);
            String mime = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
            String frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT);
            String date = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE);
            if (video && w != null && h != null) out.append(w).append("×").append(h).append('\n');
            if (ms != null) {
                long d = Long.parseLong(ms);
                out.append(String.format(Locale.US, "%d:%02d.%d", d / 60000, (d / 1000) % 60, (d % 1000) / 100)).append('\n');
                if (video && frames != null && d > 0) {
                    out.append(String.format(Locale.US, "%.1f fps", Long.parseLong(frames) * 1000.0 / d)).append('\n');
                }
            }
            if (br != null) out.append(Long.parseLong(br) / 1000).append(" kbps\n");
            if (mime != null) out.append(mime).append('\n');
            if (date != null) out.append(date).append('\n');
        } catch (Throwable t) {
            out.append("(").append(t.getClass().getSimpleName()).append(")\n");
        } finally {
            try {
                r.release();
            } catch (Throwable ignored) { }
        }
        String tag = PostButtons.tag(e.url);
        if (!tag.isEmpty()) out.append(tag.toLowerCase(Locale.US)).append('\n');
        String expiry = expiry(e.url);
        if (!expiry.isEmpty()) out.append(Txt.s(R.string.ifl_reel_info_expires)).append(' ').append(expiry).append('\n');
        out.append(e.url).append("\n\n");
    }

    /** CDN links carry their expiry as a hex unix time in "oe=". */
    private static String expiry(String url) {
        try {
            int i = url.indexOf("oe=");
            if (i < 0) return "";
            int end = url.indexOf('&', i);
            long sec = Long.parseLong(end < 0 ? url.substring(i + 3) : url.substring(i + 3, end), 16);
            return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(sec * 1000));
        } catch (Throwable t) {
            return "";
        }
    }

    private static void add(StringBuilder sb, String prefix, String value) {
        if (value == null || value.trim().isEmpty()) return;
        sb.append(prefix).append(value.trim()).append('\n');
    }

    private static String text(Function<String, View> find, String name) {
        View v = find.apply(name);
        return v == null ? "" : ViewText.of(v).trim();
    }

    private static String desc(Function<String, View> find, String name) {
        View v = find.apply(name);
        if (v == null) return "";
        CharSequence d = v.getContentDescription();
        if (d != null && d.length() > 0) return d.toString();
        return ViewText.of(v).trim();
    }
}
