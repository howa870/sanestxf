package venista.app.media;

import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.util.List;

import venista.app.R;
import venista.app.ui.ComposeNodes;
import venista.app.ui.Txt;
import venista.app.ui.Icons;
import venista.app.ui.Overlay;
import venista.app.ui.TextActions;
import venista.app.ui.ViewText;

/** A button beside the name on a profile that copies or translates the bio. */
public final class BioTools extends Overlay {
    private static final BioTools INSTANCE = new BioTools();

    private BioTools() {}

    public static void start(Application application) {
        INSTANCE.install(application);
    }

    @Override protected boolean enabled(android.app.Activity a) {
        return venista.app.features.Features.get(a, venista.app.features.Features.COPY_TOOLS);
    }

    @Override protected int sizeDp() {
        return 28;
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        screen.collect(screen.decor, out, "profile_header_full_name", "profile_header_full_name_above_vanity");
    }

    @Override protected ImageView create(Screen screen, View name) {
        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(Icons.text());
        b.setOnClickListener(v -> {
            Icons.pop(v);
            android.app.Activity a = screen.activity;
            boolean dark = venista.app.ui.SafsataStyle.isDark(a);
            int dlgTheme = dark
                    ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                    : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
            String[] items = {Txt.s(R.string.ifl_bio_text), Txt.s(R.string.ifl_account_info)};
            new android.app.AlertDialog.Builder(a, dlgTheme)
                    .setTitle("INSTAVION")
                    .setItems(items, (d, which) -> {
                        if (which == 0) TextActions.show(a, bio(screen, name));
                        else accountInfo(a, screen, name);
                    })
                    .show();
        });
        return b;
    }

    @Override protected boolean place(Screen screen, View name, int size, int[] out) {
        screen.locate(name, out);
        boolean rtl = name.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        out[0] = rtl ? screen.dp(12) : screen.layer.getWidth() - size - screen.dp(12);
        out[1] += (name.getHeight() - size) / 2;
        return true;
    }

    /**
     * Everything the profile shows, in one selectable text: username, name, pronouns, counts, bio,
     * and the account ID (from Instagram's own profile request), with Copy all / Copy ID.
     */
    private void accountInfo(android.app.Activity a, Screen screen, View name) {
        String id = ProfileInfo.lastId();
        StringBuilder sb = new StringBuilder();
        line(sb, "@", text(screen, "action_bar_title", "igds_action_bar_title"));
        line(sb, "", ViewText.of(name));
        line(sb, "", text(screen, "profile_header_pronouns_above_vanity", "profile_header_pronouns"));
        line(sb, "ID: ", id.isEmpty() ? Txt.s(R.string.ifl_account_id_unknown) : id);
        String[][] counts = {
                {"profile_header_familiar_post_count_value", "profile_header_familiar_post_count_label"},
                {"profile_header_familiar_followers_value", "profile_header_familiar_followers_label"},
                {"profile_header_familiar_following_value", "profile_header_familiar_following_label"}};
        for (String[] c : counts) {
            String v = text(screen, c[0]), l = text(screen, c[1]);
            if (!v.isEmpty()) line(sb, "", v + " " + l);
        }
        String bio = bio(screen, name);
        if (!bio.isEmpty()) sb.append("\n").append(bio).append("\n");
        sb.append("\n").append(Txt.s(R.string.ifl_account_joined_hint));
        final String all = sb.toString().trim();
        String user = text(screen, "action_bar_title", "igds_action_bar_title");
        boolean ar = venista.app.ui.SafsataStyle.isArabic();
        java.util.List<venista.app.ui.InfoSheet.Row> rows = new java.util.ArrayList<>();

        // 1. Identity
        rows.add(venista.app.ui.InfoSheet.Row.section(ar ? "الهوية" : "Identity"));
        if (!user.isEmpty()) rows.add(new venista.app.ui.InfoSheet.Row(ar ? "اسم المستخدم" : "Username", "@" + user, false, user));
        rows.add(new venista.app.ui.InfoSheet.Row("ID", id.isEmpty() ? Txt.s(R.string.ifl_account_id_unknown) : id, false, id.isEmpty() ? "" : id));
        String pronouns = text(screen, "profile_header_pronouns_above_vanity", "profile_header_pronouns");
        if (!pronouns.isEmpty()) {
            rows.add(new venista.app.ui.InfoSheet.Row(Txt.s(R.string.ifl_account_pronouns), pronouns, false));
        }

        // 2. Stats
        java.util.List<venista.app.ui.InfoSheet.Row> statRows = new java.util.ArrayList<>();
        for (String[] c : counts) {
            String v = text(screen, c[0]), l = text(screen, c[1]);
            if (!v.isEmpty()) statRows.add(new venista.app.ui.InfoSheet.Row(l.isEmpty() ? "-" : l, v, false));
        }
        try {
            if (!user.isEmpty()) {
                int vc = venista.app.archive.Archive.get(a).visitCount(user);
                if (vc > 0) statRows.add(new venista.app.ui.InfoSheet.Row(ar ? "عدد الزيارات المسجلة" : "Recorded visits", vc + "×", false));
            }
        } catch (Throwable ignored) { }
        if (!statRows.isEmpty()) {
            rows.add(venista.app.ui.InfoSheet.Row.section(ar ? "الإحصائيات" : "Statistics"));
            rows.addAll(statRows);
        }

        // 3. Bio & Links
        if (!bio.isEmpty() || !user.isEmpty()) {
            rows.add(venista.app.ui.InfoSheet.Row.section(ar ? "البايو والروابط" : "Bio & Links"));
            if (!bio.isEmpty()) rows.add(new venista.app.ui.InfoSheet.Row(Txt.s(R.string.ifl_account_bio), bio, true));
            if (!user.isEmpty()) rows.add(new venista.app.ui.InfoSheet.Row(Txt.s(R.string.ifl_account_link), venista.app.sec.Vt.g(7) + user, false));
        }

        // 4. Account Details (real extracted fields only)
        String json = venista.app.features.UserData.json(user);
        java.util.List<venista.app.ui.InfoSheet.Row> detailRows = new java.util.ArrayList<>();
        try {
            if (json != null) {
                org.json.JSONObject o = new org.json.JSONObject(json);
                org.json.JSONObject u = o.optJSONObject("user");
                if (u == null) u = o;
                if (u.has("is_verified")) {
                    detailRows.add(new venista.app.ui.InfoSheet.Row(
                            ar ? "موثّق" : "Verified",
                            u.optBoolean("is_verified", false) ? (ar ? "نعم ✓" : "Yes ✓") : (ar ? "لا" : "No"),
                            false));
                }
                if (u.has("is_business") || u.has("is_business_account")) {
                    boolean biz = u.optBoolean("is_business", u.optBoolean("is_business_account", false));
                    detailRows.add(new venista.app.ui.InfoSheet.Row(
                            ar ? "نوع الحساب" : "Account type",
                            biz ? (ar ? "حساب أعمال" : "Business") : (ar ? "شخصي" : "Personal"),
                            false));
                }
                String cat = u.optString("category", u.optString("category_name", ""));
                if (!cat.isEmpty() && !"null".equals(cat)) {
                    detailRows.add(new venista.app.ui.InfoSheet.Row(ar ? "التصنيف" : "Category", cat, false));
                }
                if (u.has("is_private")) {
                    detailRows.add(new venista.app.ui.InfoSheet.Row(
                            ar ? "الخصوصية" : "Privacy",
                            u.optBoolean("is_private", false) ? (ar ? "حساب خاص" : "Private") : (ar ? "حساب عام" : "Public"),
                            false));
                }
            }
        } catch (Throwable ignored) { }
        detailRows.add(new venista.app.ui.InfoSheet.Row(Txt.s(R.string.ifl_account_joined), Txt.s(R.string.ifl_account_joined_hint), true));
        rows.add(venista.app.ui.InfoSheet.Row.section(ar ? "تفاصيل الحساب" : "Account Details"));
        rows.addAll(detailRows);

        // 5. Captured Hidden / Technical Data
        venista.app.trace.Trace.step("account.info", "hidden data for @" + user + ": " + (json == null ? "not seen yet" : json.length() + " chars"));
        if (json != null) {
            rows.add(venista.app.ui.InfoSheet.Row.section(Txt.s(R.string.ifl_account_hidden)));
            venista.app.ui.InfoSheet.addJson(json, rows);
        }
        android.graphics.drawable.Drawable pic = null;
        View p = screen.first("avatar_on_profile_header_view", "profile_header_avatar_container_top_left_stub", "row_profile_header_imageview");
        ImageView iv = firstImage(p, 0);
        if (iv != null) pic = iv.getDrawable();
        StringBuilder full = new StringBuilder(all);
        if (json != null) full.append("\n\n").append(json);
        String picUrl = profilePicture(json);
        venista.app.trace.Trace.step("account.info", "profile picture link " + (picUrl != null ? "found" : "not found"));
        venista.app.ui.InfoSheet.show(a, pic, ViewText.of(name).trim(), user, rows, full.toString(),
                Txt.s(R.string.ifl_account_save_pic), () -> {
                    if (picUrl != null) MediaGrab.saveEntry(a, UrlCatalog.Entry.of(UrlCatalog.Kind.IMAGE, picUrl, MediaGrab.imageExtension(picUrl)));
                    else savePictureFromScreen(a, screen);
                });
    }

    /** The biggest profile picture Instagram lists for the account (HD first). */
    private static String profilePicture(String json) {
        if (json == null) return null;
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            org.json.JSONObject hd = o.optJSONObject("hd_profile_pic_url_info");
            if (hd != null && hd.optString("url", "").startsWith("http")) return hd.optString("url");
            org.json.JSONArray versions = o.optJSONArray("hd_profile_pic_versions");
            if (versions != null && versions.length() > 0) {
                org.json.JSONObject last = versions.optJSONObject(versions.length() - 1);
                if (last != null && last.optString("url", "").startsWith("http")) return last.optString("url");
            }
            for (String k : new String[]{"profile_pic_url_hd", "profile_pic_url"}) {
                String u = o.optString(k, "");
                if (u.startsWith("http")) return u;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** Without a link: the picture as the profile shows it. */
    private static void savePictureFromScreen(android.app.Activity a, Screen screen) {
        View p = screen.first("avatar_on_profile_header_view", "profile_header_avatar_container_top_left_stub", "row_profile_header_imageview");
        ImageView iv = firstImage(p, 0);
        if (iv == null || !(iv.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)) { MediaGrab.toast(a, R.string.ifl_story_none); return; }
        android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) iv.getDrawable()).getBitmap();
        new Thread(() -> {
            try {
                UrlDownloader.saveBitmap(a.getApplicationContext(), b);
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    MediaGrab.toast(a, R.string.ifl_dl_done);
                });
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("account.pic", t);
            }
        }, "IflPic").start();
    }

    private static ImageView firstImage(View v, int depth) {
        if (v == null || depth > 6) return null;
        if (v instanceof ImageView && ((ImageView) v).getDrawable() != null) return (ImageView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ImageView r = firstImage(g.getChildAt(i), depth + 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static void line(StringBuilder sb, String prefix, String value) {
        if (value == null || value.trim().isEmpty()) return;
        sb.append(prefix).append(value.trim()).append('\n');
    }

    private static String text(Screen screen, String... names) {
        View v = screen.first(names);
        return v == null ? "" : ViewText.of(v).replace('\n', ' ').trim();
    }

    /**
     * The bio. Instagram draws it with Jetpack Compose (profile_user_info_compose_view), which has
     * no text views, so it is read from Compose's own nodes, top to bottom. Older layouts with
     * plain views are still read the old way.
     */
    private String bio(Screen screen, View name) {
        View compose = screen.first("profile_user_info_compose_view");
        if (compose != null) {
            java.util.List<ComposeNodes.Node> nodes = new java.util.ArrayList<>();
            for (ComposeNodes.Node n : ComposeNodes.read(compose)) {
                String t = n.text.trim();
                if (t.isEmpty()) continue;
                // a parent node repeats the text of its children: keep only the innermost ones
                boolean repeated = false;
                for (ComposeNodes.Node m : nodes) {
                    if (m.text.trim().equals(t)) { repeated = true; break; }
                }
                if (!repeated) nodes.add(n);
            }
            java.util.Collections.sort(nodes, (a, b) -> a.bounds.top != b.bounds.top
                    ? Integer.compare(a.bounds.top, b.bounds.top) : Integer.compare(a.bounds.left, b.bounds.left));
            StringBuilder out = new StringBuilder();
            for (ComposeNodes.Node n : nodes) {
                String t = n.text.trim();
                if (out.indexOf(t) >= 0) continue;
                if (out.length() > 0) out.append('\n');
                out.append(t);
            }
            venista.app.diag.Diag.note("bio.read", "compose nodes=" + nodes.size() + " chars=" + out.length());
            if (out.length() > 0) return out.toString();
        }
        if (!(name.getParent() instanceof ViewGroup)) return "";
        ViewGroup header = (ViewGroup) name.getParent();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < header.getChildCount(); i++) {
            View child = header.getChildAt(i);
            if (child == name || child.getTop() < name.getBottom() - 2) continue;
            String text = ViewText.of(child);
            if (text.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(text);
        }
        return out.toString();
    }
}
