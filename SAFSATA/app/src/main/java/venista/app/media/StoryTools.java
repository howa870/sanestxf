package venista.app.media;

import venista.app.ui.Txt;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.ui.Icons;
import venista.app.ui.Overlay;
import venista.app.ui.TextActions;

/** A button on the story viewer: save the story, or copy its direct download link. */
public final class StoryTools extends Overlay {
    private static final StoryTools INSTANCE = new StoryTools();

    private StoryTools() {}

    public static void start(Application application) {
        INSTANCE.install(application);
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        // No floating button any more: "save" and "copy link" sit in the story's own "..." menu
        // (see venista.app.ui.SheetExtras), for stories and highlights alike.
    }

    /** Saves the story on screen: its video, or its picture. */
    public static void save(Activity a, View media) {
        if (media != null && MediaGrab.playsVideo(media)) MediaGrab.chooseVideo(a, "STORY");
        else if (media != null) MediaGrab.savePhoto(a, media);
        else MediaGrab.toast(a, R.string.ifl_story_none);
    }

    /** Shows and copies the story's direct link. */
    public static void link(Activity a) {
        INSTANCE.copyLink(a);
    }

    /**
     * Lists the accounts mentioned in the open story. Instagram puts one accessibility view (or a
     * virtual node) per sticker inside reel_sticker_accessibility_container, labelled with the
     * sticker's text, so @usernames are read from there. Tapping a name opens that profile.
     */
    /** The @usernames written on the open story's stickers. */
    public static java.util.LinkedHashSet<String> mentionNames(View container) {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        try {
            if (container != null) gather(container, labels, 0);
        } catch (Throwable t) {
            venista.app.diag.Diag.note("story.mentions", "read failed: " + t);
        }
        java.util.regex.Pattern at = java.util.regex.Pattern.compile("@([A-Za-z0-9._]{1,30})");
        for (String l : labels) {
            java.util.regex.Matcher m = at.matcher(l);
            boolean any = false;
            while (m.find()) { names.add(m.group(1)); any = true; }
            if (!any && l.matches("[A-Za-z0-9._]{2,30}")) names.add(l);
        }
        return names;
    }

    /** From the story's ⋯ menu: sticker labels plus Instagram's own data about the open story. */
    public static void mentions(Activity a, View container) {
        java.util.List<String> raw = new java.util.ArrayList<>(mentionNames(container));
        raw.addAll(StoryMentionBadge.current());
        java.util.List<String> names = StoryMentions.dedupCaseInsensitive(raw);
        venista.app.diag.Diag.note("story.mentions", "names=" + names.size());
        showNames(a, names);
    }

    public static void showNames(Activity a, java.util.List<String> names) {
        java.util.List<String> clean = StoryMentions.dedupCaseInsensitive(names);
        if (clean.isEmpty()) {
            MediaGrab.toast(a, R.string.ifl_story_no_mentions);
            return;
        }
        boolean ar = venista.app.ui.SafsataStyle.isArabic();
        boolean dark = venista.app.ui.SafsataStyle.isDark(a);
        int theme = dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        final String[] list = clean.toArray(new String[0]);
        String[] shown = new String[list.length];
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < list.length; i++) {
            shown[i] = "@" + list[i];
            if (i > 0) all.append('\n');
            all.append(shown[i]);
        }
        String title = Txt.s(R.string.ifl_story_mentions) + " (" + list.length + ")";
        String copyAllLabel = ar ? "نسخ الكل" : "Copy all";
        new android.app.AlertDialog.Builder(a, theme)
                .setTitle(title)
                .setItems(shown, (d, i) -> {
                    try {
                        android.content.Intent in = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("instagram://user?username=" + list[i]));
                        in.setPackage(a.getPackageName());
                        a.startActivity(in);
                    } catch (Throwable t) {
                        venista.app.diag.Diag.note("story.mentions", "open failed: " + t);
                    }
                })
                .setPositiveButton(copyAllLabel, (d, w) -> TextActions.copy(a, all.toString()))
                .setNegativeButton(venista.app.ui.Txt.s(android.R.string.cancel), null)
                .show();
    }

    private static void gather(View v, java.util.List<String> out, int depth) {
        if (depth > 12) return;
        CharSequence d = v.getContentDescription();
        if (d != null && d.length() > 0) out.add(d.toString());
        if (v instanceof android.widget.TextView) {
            CharSequence t = ((android.widget.TextView) v).getText();
            if (t != null && t.length() > 0) out.add(t.toString());
        }
        android.view.accessibility.AccessibilityNodeProvider p = v.getAccessibilityNodeProvider();
        if (p != null) {
            android.view.accessibility.AccessibilityNodeInfo root = p.createAccessibilityNodeInfo(View.NO_ID);
            if (root != null) virt(p, root, out, 0);
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) gather(g.getChildAt(i), out, depth + 1);
        }
    }

    private static void virt(android.view.accessibility.AccessibilityNodeProvider p,
                             android.view.accessibility.AccessibilityNodeInfo n, java.util.List<String> out, int depth) {
        if (n == null || depth > 6) return;
        if (n.getContentDescription() != null) out.add(n.getContentDescription().toString());
        if (n.getText() != null) out.add(n.getText().toString());
        for (int i = 0; i < n.getChildCount() && i < 40; i++) {
            try {
                long raw = (long) android.view.accessibility.AccessibilityNodeInfo.class
                        .getMethod("getChildId", int.class).invoke(n, i);
                virt(p, p.createAccessibilityNodeInfo((int) (raw >>> 32)), out, depth + 1);
            } catch (Throwable ignored) { return; }
        }
    }

    @Override protected ImageView create(Screen screen, View media) {
        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(Icons.download());
        b.setOnClickListener(v -> {
            Icons.pop(v);
            menu(screen, media);
        });
        return b;
    }

    @Override protected boolean place(Screen screen, View media, int size, int[] out) {
        screen.locate(media, out);
        boolean rtl = media.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        out[0] += rtl ? screen.dp(12) : media.getWidth() - size - screen.dp(12);
        out[1] += screen.dp(84); // under the story header
        return true;
    }

    private void menu(Screen screen, View media) {
        Activity a = screen.activity;
        String[] items = {Txt.s(R.string.ifl_story_save), Txt.s(R.string.ifl_story_link)};
        new AlertDialog.Builder(a, venista.app.ui.SafsataStyle.dialogTheme(a))
                .setItems(items, (d, which) -> {
                    if (which == 1) copyLink(a);
                    else if (MediaGrab.playsVideo(media)) MediaGrab.chooseVideo(a, "STORY");
                    else MediaGrab.savePhoto(a, media);
                })
                .show();
    }

    /** The newest story link of this kind that Instagram asked for. */
    private static UrlCatalog.Entry newest(UrlCatalog.Kind kind) {
        for (UrlCatalog.Entry e : UrlCatalog.snapshot(kind)) if (tag(e.url).contains("STORY")) return e;
        return null;
    }
    private static String tag(String url) {
        try {
            int i = url.indexOf("efg=");
            if (i < 0) return "";
            int end = url.indexOf('&', i);
            String raw = java.net.URLDecoder.decode(end < 0 ? url.substring(i + 4) : url.substring(i + 4, end), "UTF-8");
            byte[] bytes = android.util.Base64.decode(raw, android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP);
            return new String(bytes, "UTF-8").toUpperCase(Locale.US);
        } catch (Throwable t) {
            return "";
        }
    }

    private void copyLink(Activity a) {
        UrlCatalog.Entry e = newest(UrlCatalog.Kind.VIDEO);
        UrlCatalog.Entry photo = newest(UrlCatalog.Kind.IMAGE);
        if (e == null || (photo != null && photo.time > e.time)) e = photo;
        if (e == null) {
            toast(a, R.string.ifl_story_none);
            return;
        }
        String url = e.url;
        new AlertDialog.Builder(a, venista.app.ui.SafsataStyle.dialogTheme(a))
                .setTitle(Txt.s(R.string.ifl_story_link))
                .setMessage(Txt.s(url))
                .setPositiveButton(Txt.s(R.string.ifl_text_copy), (d, w) -> TextActions.copy(a, url))
                .setNegativeButton(Txt.s(android.R.string.cancel), null)
                .show();
    }

    private void toast(Activity a, int res) {
        if (a == null) return;
        final android.content.Context ctx = a.getApplicationContext();
        if (ctx == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Toast.makeText(ctx, Txt.s(res), Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) { }
        });
    }
}
