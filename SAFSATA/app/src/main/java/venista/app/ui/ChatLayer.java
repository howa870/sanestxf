package venista.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.graphics.drawable.GradientDrawable;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.WeakHashMap;

import venista.app.R;
import venista.app.activity.ifl_a_chat_bg;
import venista.app.activity.ifl_a_dm_history;
import venista.app.diag.Diag;
import venista.app.voice.VoiceJob;

/**
 * Everything added to a chat. The chat is drawn with Jetpack Compose, so it is found by the views
 * that still have names (composer bar, message list, background) and, inside them, by Compose's own nodes.
 */
public final class ChatLayer {
    private static final long EVERY_MS = 500;
    public static final String GLOBAL_CHAT_KEY = "__safsata_global__";

    private static final WeakHashMap<Activity, ChatLayer> ACTIVE = new WeakHashMap<>();
    private static boolean installed;
    private static String currentChat = "";
    private static int bgVersion;
    private static final String ROW = "ifl_bg_row";
    private static final String TRASH_MENU_ROW = "ifl_trash_plus_row";

    /** Name of the chat last seen on screen. */
    public static String currentChat() {
        return currentChat;
    }

    /** Forces all open chat screens to re-apply or clear their wallpaper on the next tick. */
    public static void invalidateBackgrounds() {
        bgVersion++;
        for (ChatLayer c : new java.util.ArrayList<>(ACTIVE.values())) {
            try {
                c.painted.clear();
                c.lastBgVersion = -1;
            } catch (Throwable ignored) { }
        }
    }

    private final Activity activity;
    private final FrameLayout layer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final venista.app.dm.ChatTrash.Icon trashIcon = new venista.app.dm.ChatTrash.Icon();
    private final LinearLayout converting;
    private final WeakHashMap<View, Object[]> painted = new WeakHashMap<>();
    private int lastBgVersion = -1;
    private String chat = "";
    private String lastStatus = "";
    private int ticks;
    private final Rect composerWas = new Rect();
    private final Rect composerNow = new Rect();

    public static void start(Application application) {
        if (installed) return;
        installed = true;
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a.getClass().getName().startsWith("venista.") || ACTIVE.containsKey(a)) return;
                try {
                    ChatLayer c = new ChatLayer(a);
                    ACTIVE.put(a, c);
                    c.tick.run();
                } catch (Throwable t) {
                    Diag.fail("chat.start", t);
                }
            }
            @Override public void onActivityPaused(Activity a) { stop(a); }
            @Override public void onActivityDestroyed(Activity a) { stop(a); }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    private static void stop(Activity a) {
        ChatLayer c = ACTIVE.remove(a);
        if (c != null) {
            // a name from a chat that is no longer on screen must not be used for the next one
            if (c.chat.equals(currentChat) && a != null && a.isFinishing()) currentChat = "";
            c.handler.removeCallbacks(c.tick);
            if (a != null && a.isFinishing()) ChatLock.left();
            VoiceJob.leaving(a);
            try {
                if (c.layer.getParent() instanceof ViewGroup) {
                    ((ViewGroup) c.layer.getParent()).removeView(c.layer);
                } else if (a != null && a.getWindow() != null && a.getWindow().getDecorView() instanceof ViewGroup) {
                    ((ViewGroup) a.getWindow().getDecorView()).removeView(c.layer);
                }
            } catch (Throwable ignored) { }
        }
    }

    private ChatLayer(Activity a) {
        activity = a;
        layer = new FrameLayout(a);
        layer.setTag("ifl_layer");
        layer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) throw new IllegalStateException("No ViewGroup decor");
        ((ViewGroup) decor).addView(layer, new FrameLayout.LayoutParams(-1, -1));
        converting = pill();
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }

    /** "Converting" notice. It takes no touches, so the chat works underneath. */
    private LinearLayout pill() {
        LinearLayout p = new LinearLayout(activity);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xE6222222);
        shape.setCornerRadius(dp(20));
        p.setBackground(shape);
        ProgressBar spinner = new ProgressBar(activity);
        p.addView(spinner, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView text = new TextView(activity);
        text.setText(Txt.s(R.string.ifl_voice_converting));
        text.setTextColor(0xFFFFFFFF);
        text.setPadding(dp(8), 0, dp(8), 0);
        p.addView(text);
        p.setElevation(dp(6));
        p.setVisibility(View.GONE);
        layer.addView(p, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT));
        return p;
    }

    private final Rect visible = new Rect();

    private View byName(String name) {
        if (activity == null || activity.getWindow() == null) return null;
        View decor = activity.getWindow().getDecorView();
        if (decor == null) return null;
        int id = MenuExtras.id(activity, name);
        View v = id == 0 ? null : decor.findViewById(id);
        return v != null && v.isShown() && v.getGlobalVisibleRect(visible) ? v : null;
    }

    /** For diagnosis: the resource-entry-names of shown views that look like a composer/footer. */
    private String composerCandidates() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        try {
            if (activity != null && activity.getWindow() != null) collectNames(activity.getWindow().getDecorView(), names, 0);
        } catch (Throwable ignored) { }
        return names.isEmpty() ? "(none)" : android.text.TextUtils.join(", ", names);
    }

    private void collectNames(View v, java.util.Set<String> out, int depth) {
        if (v == null || depth > 60 || out.size() > 40) return;
        try {
            if (v.getId() != View.NO_ID && v.isShown()) {
                String n = v.getResources().getResourceEntryName(v.getId());
                if (n != null && (n.contains("composer") || n.contains("footer") || n.contains("message_bar")
                        || n.contains("edit_text") || n.contains("send"))) out.add(n);
            }
        } catch (Throwable ignored) { }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectNames(g.getChildAt(i), out, depth + 1);
        }
    }

    /** Position of a screen point inside our layer. */
    private void put(View v, int screenX, int screenY) {
        int[] origin = new int[2];
        layer.getLocationOnScreen(origin);
        v.setTranslationX(screenX - origin[0]);
        v.setTranslationY(screenY - origin[1]);
        v.setVisibility(View.VISIBLE);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (ACTIVE.get(activity) != ChatLayer.this || activity == null || activity.isFinishing() || activity.isDestroyed() || activity.getWindow() == null) return;
            long t0 = venista.app.diag.Perf.begin();
            try {
                update();
            } catch (Throwable t) {
                Diag.note("chat.error", android.util.Log.getStackTraceString(t));
            }
            venista.app.diag.Perf.end("chatlayer.tick", t0);
            if (ACTIVE.get(activity) != ChatLayer.this) return;
            // the scan period is tunable from our server (falls back to the built-in default)
            handler.postDelayed(this, venista.app.sec.RemoteConfig.value("chatlayer_interval_ms", EVERY_MS));
        }
    };

    private void hide() {
        converting.setVisibility(View.GONE);
    }

    private long lastNoComposerLog;

    private void update() {
        // Always check for the chat info page's theme_section so the background/lock rows appear
        // even when message_composer_bar is hidden on the info screen.
        addBackgroundRow();

        // Find the chat's background container independently of message_composer_bar so wallpapers
        // always render inside DM threads even if the composer is hidden, animated, or renamed.
        View back = findChatBackgroundTarget();
        View list = byName("message_list_refresh_container");
        View composer = byName("message_composer_bar");
        View header = byName("direct_thread_header");
        boolean inChat = back != null || list != null || composer != null || header != null;
        boolean overlayOpen = byName("bottom_sheet_container_view") != null
                || byName("reel_viewer_root") != null
                || byName("message_actions_container") != null;

        if (!inChat) {
            hide();
            return;
        }

        if (lastBgVersion != bgVersion) {
            lastBgVersion = bgVersion;
            painted.clear();
        }

        if (ticks++ % 4 == 0 || chat.isEmpty()) {
            String detected = chatName();
            if (!detected.isEmpty()) chat = detected;
        }
        if (!chat.isEmpty()) currentChat = chat;

        // Paint wallpaper whenever we are inside a chat screen (even if composer is missing or sheet is open).
        if (back != null) paint(back);

        // Keep deleted-message count warm while inside a chat and attach Trash inside the composer (+) drawer/sheet.
        int gone = chat.isEmpty() ? -1 : venista.app.dm.ChatTrash.count(activity, chat);
        if (gone >= 0) trashIcon.setCount(gone);
        if (!chat.isEmpty() && byName("reel_viewer_root") == null && byName("message_actions_container") == null) {
            attachTrashToComposerMenu(Math.max(0, gone));
        }

        if (composer == null || overlayOpen) {
            hide();
            return;
        }

        // in a chat with active composer from here on
        int[] at = new int[2];
        composer.getLocationOnScreen(at);
        composer.getGlobalVisibleRect(composerNow);
        boolean moved = !composerNow.equals(composerWas);
        composerWas.set(composerNow);
        if (moved) {
            String detected = chatName();
            if (!detected.isEmpty()) {
                chat = detected;
                currentChat = chat;
            }
            if (back != null) paint(back);
        }

        VoiceJob.tick(activity, chat);
        venista.app.dm.DmHistory.poke(); // vanish-mode messages are kept before they go
        if (ChatLock.guard(activity, layer, chat)) { converting.setVisibility(View.GONE); return; }

        if (VoiceJob.isConverting()) put(converting, dp(12), at[1] - dp(40));
        else converting.setVisibility(View.GONE);

        String status = "composer=yes back=" + (back != null) + " list=" + (list != null)
                + " chatNamed=" + !chat.isEmpty() + " on " + activity.getClass().getSimpleName();
        if (!status.equals(lastStatus)) {
            lastStatus = status;
            Overlay.say("ChatLayer", status);
        }
    }

    /**
     * Attaches a calm "سلة المحذوفات" row inside the composer (+) drawer / bottom sheet when open
     * inside a DM thread, replacing the removed floating button above the composer.
     */
    private void attachTrashToComposerMenu(int deletedCount) {
        if (activity == null || activity.getWindow() == null) return;
        java.util.List<View> roots = new java.util.ArrayList<>();
        View decor = activity.getWindow().getDecorView();
        if (decor != null) roots.add(decor);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                for (View v : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                    if (v != null && !roots.contains(v)) roots.add(v);
                }
            } catch (Throwable ignored) { }
        }

        // Skip if a non-composer sheet (like post options, profile, or story) is open.
        String[] candidateIds = {
                "direct_composer_drawer",
                "composer_drawer_container",
                "direct_composer_more_options",
                "composer_options_container",
                "action_sheet_container",
                "bottom_sheet_container_view"
        };

        for (View root : roots) {
            if (root == null) continue;
            for (String name : candidateIds) {
                int cid = MenuExtras.id(activity, name);
                if (cid == 0) continue;
                View target = root.findViewById(cid);
                if (target == null || !target.isShown() || target.getHeight() <= dp(32)) continue;
                if (!(target instanceof ViewGroup)) continue;
                // Avoid injecting into unrelated post/reel action sheets when not in a DM thread.
                if (name.equals("bottom_sheet_container_view") || name.equals("action_sheet_container")) {
                    if (byName("direct_thread_header") == null && byName("message_composer_bar") == null) continue;
                    if (byName("layout_comment_thread_edittext") != null) continue;
                }
                ViewGroup group = (ViewGroup) target;
                View existing = group.findViewWithTag(TRASH_MENU_ROW);
                String label = trashMenuLabel(deletedCount);
                if (existing != null) {
                    TextView tv = existing.findViewWithTag("ifl_trash_label");
                    if (tv != null && !label.contentEquals(tv.getText())) tv.setText(label);
                    return;
                }
                LinearLayout row = buildTrashMenuRow(label);
                if (group instanceof LinearLayout) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.setMargins(dp(12), dp(8), dp(12), dp(4));
                    group.addView(row, 0, lp);
                } else {
                    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP);
                    lp.setMargins(dp(12), dp(10), dp(12), dp(4));
                    group.addView(row, lp);
                }
                Overlay.say("ChatTrashMenu", "attached to " + name);
                return;
            }
        }
    }

    private String trashMenuLabel(int count) {
        String base = SafsataStyle.isArabic() ? "سلة المحذوفات" : Txt.s(R.string.ifl_trash_title);
        return count > 0 ? base + " (" + count + ")" : base;
    }

    private LinearLayout buildTrashMenuRow(String label) {
        boolean dark = SafsataStyle.isDark(activity);
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        LinearLayout row = new LinearLayout(activity);
        row.setTag(TRASH_MENU_ROW);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setMinimumHeight(dp(44));
        row.setElevation(dp(4));
        GradientDrawable bg = SafsataStyle.roundedBg(
                p.surface,
                SafsataStyle.dpF(activity, SafsataStyle.R_BTN_SM),
                SafsataStyle.withAlpha(p.accent, dark ? 0x60 : 0x40),
                SafsataStyle.strokePx(activity));
        row.setBackground(SafsataStyle.ripple(activity, bg, SafsataStyle.R_BTN_SM, dark));
        SafsataStyle.applyPressScale(row);

        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(trashIcon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(26), dp(26));
        ilp.setMarginEnd(dp(10));
        row.addView(icon, ilp);

        TextView tv = SafsataStyle.text(activity, label, 13.5f, p.text, true);
        tv.setTag("ifl_trash_label");
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            String activeChat = chat.isEmpty() ? currentChat : chat;
            venista.app.dm.ChatTrash.show(activity, activeChat);
        });
        return row;
    }

    private View findChatBackgroundTarget() {
        for (String name : new String[]{
                "thread_background_view",
                "message_list_refresh_container",
                "direct_thread_content_container",
                "direct_thread_fragment_container"
        }) {
            View v = byName(name);
            if (v != null && v.getWidth() > 0 && v.getHeight() > 0) return v;
        }
        return null;
    }

    /** Reads the active chat title from Compose header nodes, TextViews, or avatar description. */
    private String chatName() {
        View header = byName("direct_thread_header");
        if (header != null) {
            ComposeNodes.Node title = null;
            for (ComposeNodes.Node n : ComposeNodes.read(header)) {
                String t = n.text == null ? "" : n.text.trim();
                if (!t.isEmpty() && (title == null || n.bounds.top < title.bounds.top)) title = n;
            }
            if (title != null && title.text != null && !title.text.trim().isEmpty()) {
                return title.text.trim();
            }
            TextView tv = firstText(header);
            if (tv != null && tv.getText() != null) {
                String t = tv.getText().toString().trim();
                if (!t.isEmpty()) return t;
            }
        }
        for (String name : new String[]{"thread_title", "direct_thread_header_title", "header_title"}) {
            View t = byName(name);
            if (t instanceof TextView && ((TextView) t).getText() != null) {
                String val = ((TextView) t).getText().toString().trim();
                if (!val.isEmpty()) return val;
            }
        }
        View avatar = byName("floating_header_avatar");
        if (avatar != null && avatar.getContentDescription() != null) {
            String desc = avatar.getContentDescription().toString().trim();
            if (!desc.isEmpty()) return desc;
        }
        return chat;
    }

    // ---- background -------------------------------------------------------------------------------

    private static final String BG_PREFS = "ifl_chat_bg";
    private static final int DEFAULT_DIM_PERCENT = 20;

    private static String stableChatKey(String chat) {
        String norm = (chat == null ? "" : chat.trim().toLowerCase(java.util.Locale.ROOT));
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(norm.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(24);
            for (int i = 0; i < 12; i++) {
                sb.append(Character.forDigit((h[i] >> 4) & 0xF, 16))
                        .append(Character.forDigit(h[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return Integer.toHexString(norm.hashCode());
        }
    }

    private static String normalizeChatKey(String chat) {
        String norm = (chat == null ? "" : chat.trim());
        return norm.isEmpty() ? GLOBAL_CHAT_KEY : norm;
    }

    public static File backgroundFile(Context c, String chat) {
        String key = normalizeChatKey(chat);
        File stable = new File(c.getFilesDir(), "ifl_bg_" + stableChatKey(key) + ".jpg");
        if (stable.isFile()) return stable;
        // Preserve any wallpaper saved by older builds using hashCode()
        File legacy = new File(c.getFilesDir(), "ifl_bg_" + Integer.toHexString(key.hashCode()) + ".jpg");
        if (legacy.isFile()) return legacy;
        return stable;
    }

    /** Resolves per-chat wallpaper first, falling back to the global chat wallpaper if set. */
    public static File resolveBackgroundFile(Context c, String chat) {
        if (chat != null && !chat.trim().isEmpty()) {
            File specific = backgroundFile(c, chat);
            if (specific.isFile()) return specific;
        }
        File global = backgroundFile(c, GLOBAL_CHAT_KEY);
        if (global.isFile()) return global;
        return backgroundFile(c, chat);
    }

    public static int resolveBackgroundDim(Context c, String chat) {
        if (chat != null && !chat.trim().isEmpty() && backgroundFile(c, chat).isFile()) {
            return backgroundDim(c, chat);
        }
        if (backgroundFile(c, GLOBAL_CHAT_KEY).isFile()) {
            return backgroundDim(c, GLOBAL_CHAT_KEY);
        }
        return backgroundDim(c, chat);
    }

    public static boolean hasBackground(Context c, String chat) {
        return resolveBackgroundFile(c, chat).isFile();
    }

    public static void clearBackground(Context c, String chat) {
        String key = normalizeChatKey(chat);
        File f = backgroundFile(c, key);
        if (f.isFile()) f.delete();
        File legacy = new File(c.getFilesDir(), "ifl_bg_" + Integer.toHexString(key.hashCode()) + ".jpg");
        if (legacy.isFile()) legacy.delete();
        try {
            c.getSharedPreferences(BG_PREFS, Context.MODE_PRIVATE)
                    .edit().remove("dim_" + stableChatKey(key)).apply();
        } catch (Throwable ignored) { }
        invalidateBackgrounds();
    }

    public static int backgroundDim(Context c, String chat) {
        String key = normalizeChatKey(chat);
        try {
            int p = c.getSharedPreferences(BG_PREFS, Context.MODE_PRIVATE)
                    .getInt("dim_" + stableChatKey(key), DEFAULT_DIM_PERCENT);
            return Math.max(0, Math.min(75, p));
        } catch (Throwable ignored) {
            return DEFAULT_DIM_PERCENT;
        }
    }

    public static void setBackgroundDim(Context c, String chat, int percent) {
        String key = normalizeChatKey(chat);
        int clamped = Math.max(0, Math.min(75, percent));
        try {
            c.getSharedPreferences(BG_PREFS, Context.MODE_PRIVATE)
                    .edit().putInt("dim_" + stableChatKey(key), clamped).apply();
        } catch (Throwable ignored) { }
    }

    /** Puts a "chat background" row under the theme row of the chat's info page. */
    private void addBackgroundRow() {
        View theme = byName("theme_section");
        if (theme == null || !(theme.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) theme.getParent();
        if (parent.findViewWithTag(ROW) != null) return;
        TextView row = new TextView(activity);
        row.setTag(ROW);
        row.setText(Txt.s(R.string.ifl_chatbg_title));
        row.setTextSize(16);
        TextView sample = firstText(theme);
        if (sample != null) row.setTextColor(sample.getCurrentTextColor());
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setPadding(dp(16), dp(16), dp(16), dp(16));
        row.setOnClickListener(v -> backgroundMenu());
        TextView deleted = new TextView(activity);
        deleted.setText(Txt.s(R.string.ifl_dmh_tile));
        deleted.setTextSize(16);
        deleted.setTextColor(row.getTextColors());
        deleted.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        deleted.setPadding(dp(16), dp(16), dp(16), dp(16));
        deleted.setOnClickListener(v -> activity.startActivity(new Intent(activity, ifl_a_dm_history.class)));
        TextView lock = new TextView(activity);
        lock.setTextSize(16);
        lock.setTextColor(row.getTextColors());
        lock.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        lock.setPadding(dp(16), dp(16), dp(16), dp(16));
        final String lockChat = currentChat;
        lock.setText(Txt.s(ChatLock.isLocked(activity, lockChat) ? R.string.ifl_lock_off : R.string.ifl_lock_on));
        lock.setOnClickListener(v -> {
            String n = currentChat;
            if (n == null || n.isEmpty()) { Toast.makeText(activity, Txt.s(R.string.ifl_voice_not_ready), Toast.LENGTH_LONG).show(); return; }
            boolean on = !ChatLock.isLocked(activity, n);
            ChatLock.set(activity, n, on);
            lock.setText(Txt.s(on ? R.string.ifl_lock_off : R.string.ifl_lock_on));
            Toast.makeText(activity, Txt.s(on ? R.string.ifl_lock_done_on : R.string.ifl_lock_done_off), Toast.LENGTH_SHORT).show();
        });
        TextView trashRow = new TextView(activity);
        trashRow.setText(trashMenuLabel(Math.max(0, venista.app.dm.ChatTrash.count(activity, currentChat))));
        trashRow.setTextSize(16);
        trashRow.setTextColor(row.getTextColors());
        trashRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        trashRow.setPadding(dp(16), dp(16), dp(16), dp(16));
        trashRow.setOnClickListener(v -> venista.app.dm.ChatTrash.show(activity, currentChat));
        parent.addView(lock, parent.indexOfChild(theme) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(deleted, parent.indexOfChild(theme) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(trashRow, parent.indexOfChild(theme) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row, parent.indexOfChild(theme) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Overlay.say("ChatBackgroundRow", "added");
    }

    private static TextView firstText(View v) {
        if (v instanceof TextView) return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView found = firstText(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void backgroundMenu() {
        // the info page covers the chat, so the chat we came from is the one meant
        String name = currentChat;
        // the chat's name could not be read in the chat itself: the info page writes it out
        if (name.isEmpty()) {
            View t = byName("thread_title");
            if (t instanceof TextView && ((TextView) t).getText() != null) name = ((TextView) t).getText().toString().trim();
            if (!name.isEmpty()) currentChat = name;
            Diag.note("chatbg.name", "from info page: " + !name.isEmpty());
        }
        final String chosen = name.isEmpty() ? GLOBAL_CHAT_KEY : name;
        String[] items = {Txt.s(R.string.ifl_chatbg_pick), Txt.s(R.string.ifl_chatbg_remove)};
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        new AlertDialog.Builder(activity, SafsataStyle.dialogTheme(activity))
                .setTitle(GLOBAL_CHAT_KEY.equals(chosen) ? Txt.s(R.string.ifl_chatbg_title) : chosen)
                .setItems(items, (d, which) -> {
                    if (which == 1) {
                        clearBackground(activity, chosen);
                        painted.clear();
                        View back = findChatBackgroundTarget();
                        if (back != null) paint(back);
                        Toast.makeText(activity, Txt.s(R.string.ifl_chatbg_remove), Toast.LENGTH_SHORT).show();
                    } else {
                        activity.startActivity(new Intent(activity, ifl_a_chat_bg.class).putExtra("chat", chosen));
                    }
                })
                .show();
    }

    /**
     * Puts the chosen picture on the chat's background view. On Instagram's own background image
     * view the picture replaces the image (Instagram's theme picture would cover a background), and
     * it is put back if Instagram sets its own image again.
     */
    private void paint(View target) {
        File f = resolveBackgroundFile(activity, chat);
        int dimPct = resolveBackgroundDim(activity, chat);
        String stamp = f.isFile() ? f.getAbsolutePath() + ":" + f.lastModified() + ":" + dimPct : "";
        boolean image = target instanceof ImageView;
        Object[] now = painted.get(target);
        if (now == null) {
            if (stamp.isEmpty()) return;
            now = new Object[]{"", image ? ((ImageView) target).getDrawable() : target.getBackground(), null};
            painted.put(target, now);
        }
        Drawable shown = image ? ((ImageView) target).getDrawable() : target.getBackground();
        boolean replaced = now[2] != null && shown != now[2];
        if (now[0].equals(stamp) && !replaced) return;
        if (replaced) now[1] = shown; // Instagram changed its own picture: that is the new original
        now[0] = stamp;
        Bitmap b = stamp.isEmpty() ? null : BitmapFactory.decodeFile(f.getAbsolutePath());
        int dimAlpha = Math.round(dimPct * 255f / 100f);
        Drawable mine = b == null ? null : new Cover(b, android.graphics.Color.argb(dimAlpha, 0, 0, 0));
        now[2] = mine;
        if (image) {
            ImageView iv = (ImageView) target;
            iv.setImageDrawable(mine == null ? (Drawable) now[1] : mine);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
        } else {
            target.setBackground(mine == null ? (Drawable) now[1] : mine);
        }
        target.invalidate();
        Diag.note("chatbg.paint", "applied=" + (b != null) + " dim=" + dimPct + "% on=" + (image ? "thread_background_view" : target.getClass().getSimpleName())
                + " file=" + (stamp.isEmpty() ? 0 : f.length()));
    }

    /** Fills the area, cropping instead of stretching, dimmed so messages stay readable. */
    private static final class Cover extends Drawable {
        private final Bitmap bitmap;
        private final int dimColor;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

        Cover(Bitmap b, int dimColor) {
            bitmap = b;
            this.dimColor = dimColor;
        }

        @Override public void draw(Canvas canvas) {
            Rect r = getBounds();
            if (bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0 || r.width() <= 0 || r.height() <= 0) return;
            float scale = Math.max(r.width() / (float) bitmap.getWidth(), r.height() / (float) bitmap.getHeight());
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(r.left + (r.width() - bitmap.getWidth() * scale) / 2, r.top + (r.height() - bitmap.getHeight() * scale) / 2);
            canvas.save();
            canvas.clipRect(r);
            canvas.drawBitmap(bitmap, m, paint);
            if (dimColor != 0) canvas.drawColor(dimColor);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
