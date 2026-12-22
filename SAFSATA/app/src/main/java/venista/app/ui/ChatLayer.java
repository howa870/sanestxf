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
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.graphics.drawable.GradientDrawable;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

import venista.app.R;
import venista.app.activity.ifl_a_chat_bg;
import venista.app.activity.ifl_a_dm_history;
import venista.app.activity.ifl_a_voice_picker;
import venista.app.diag.Diag;
import venista.app.media.DmMedia;
import venista.app.voice.VoiceBridge;
import venista.app.voice.VoiceJob;

/**
 * Everything added to a chat. The chat is drawn with Jetpack Compose, so it is found by the views
 * that still have names (composer bar, message list) and, inside them, by Compose's own nodes.
 */
public final class ChatLayer {
    private static final Pattern MIC = Pattern.compile("(?i)voice|\\bmic|audio|صوت|بصمة|ميكروفون|مايك");
    private static final Pattern LENGTH = Pattern.compile("\\d{1,2}:\\d{2}");
    private static final long EVERY_MS = 500;

    private static final WeakHashMap<Activity, ChatLayer> ACTIVE = new WeakHashMap<>();
    private static boolean installed;
    private static String currentChat = "";
    private static final String ROW = "ifl_bg_row";

    /** Name of the chat last seen on screen. */
    public static String currentChat() {
        return currentChat;
    }

    private final Activity activity;
    private final FrameLayout layer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ImageView file;
    private final ImageView trash;
    private final venista.app.dm.ChatTrash.Icon trashIcon = new venista.app.dm.ChatTrash.Icon();
    private final LinearLayout converting;
    private final View mic;
    private final WeakHashMap<View, Object[]> painted = new WeakHashMap<>();
    private View micTarget;
    private final Rect micRect = new Rect();
    private boolean touching;
    private String chat = "";
    private String lastStatus = "";
    /** Compose is only read again when the composer moved or resized, or every few ticks. */
    private int ticks;
    private final Rect composerWas = new Rect();
    private final Rect composerNow = new Rect();
    private ComposeNodes.Node micNode;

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
            if (c.chat.equals(currentChat) && a.isFinishing()) currentChat = "";
            c.handler.removeCallbacks(c.tick);
            if (a.isFinishing()) ChatLock.left();
            VoiceJob.leaving(a);
            ((ViewGroup) a.getWindow().getDecorView()).removeView(c.layer);
        }
    }

    private ChatLayer(Activity a) {
        activity = a;
        layer = new FrameLayout(a);
        layer.setTag("ifl_layer");
        layer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ((ViewGroup) a.getWindow().getDecorView()).addView(layer, new FrameLayout.LayoutParams(-1, -1));
        file = button(Icons.voiceFile(), R.string.ifl_voice_tile_title, v -> openPicker());
        trash = button(trashIcon, R.string.ifl_trash_title, v -> venista.app.dm.ChatTrash.show(activity, chat));
        converting = pill();
        mic = new View(a);
        mic.setOnTouchListener(new Gesture());
        mic.setVisibility(View.GONE);
        layer.addView(mic, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.LEFT));
    }

    private int dp(int v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }

    private ImageView button(Drawable icon, int label, View.OnClickListener click) {
        ImageView b = new ImageView(activity);
        b.setImageDrawable(icon);
        b.setContentDescription(Txt.s(label));
        b.setOnClickListener(v -> {
            Icons.pop(v);
            click.onClick(v);
        });
        b.setElevation(dp(6));
        b.setVisibility(View.GONE);
        layer.addView(b, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP | Gravity.LEFT));
        return b;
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
        int id = MenuExtras.id(activity, name);
        View v = id == 0 ? null : activity.getWindow().getDecorView().findViewById(id);
        return v != null && v.isShown() && v.getGlobalVisibleRect(visible) ? v : null;
    }

    /** For diagnosis: the resource-entry-names of shown views that look like a composer/footer. */
    private String composerCandidates() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        try { collectNames(activity.getWindow().getDecorView(), names, 0); } catch (Throwable ignored) { }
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
            long t0 = venista.app.diag.Perf.begin();
            try {
                if (!touching) update();
            } catch (Throwable t) {
                Diag.note("chat.error", android.util.Log.getStackTraceString(t));
            }
            venista.app.diag.Perf.end("chatlayer.tick", t0);
            // the scan period is tunable from our server (falls back to the built-in default)
            handler.postDelayed(this, venista.app.sec.RemoteConfig.value("chatlayer_interval_ms", EVERY_MS));
        }
    };

    private void hide() {
        file.setVisibility(View.GONE);
        trash.setVisibility(View.GONE);
        converting.setVisibility(View.GONE);
        mic.setVisibility(View.GONE);
    }

    private long lastNoComposerLog;

    private void update() {
        // Always check for the chat info page's theme_section so the background/lock rows appear
        // even when message_composer_bar is hidden on the info screen.
        addBackgroundRow();

        // Fast path first: almost every tick happens OUTSIDE a DM thread (feed, reels, search…).
        View composer = byName("message_composer_bar");
        if (composer == null || byName("bottom_sheet_container_view") != null || byName("reel_viewer_root") != null
                || byName("message_actions_container") != null) {
            if (composer == null && venista.app.trace.Trace.deepFast()) {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - lastNoComposerLog > 4000) {
                    lastNoComposerLog = now;
                    venista.app.trace.Trace.step("chatlayer.nocomposer", "message_composer_bar not found; candidates: " + composerCandidates());
                }
            }
            hide();
            return;
        }
        // in a chat from here on
        int[] at = new int[2];
        composer.getLocationOnScreen(at);
        if (venista.app.trace.Trace.deepFast())
            venista.app.trace.Trace.step("chatlayer.composer", "at=" + at[0] + "," + at[1]
                    + " size=" + composer.getWidth() + "x" + composer.getHeight() + " chat=\"" + venista.app.trace.Trace.cut(chat) + "\"");
        int screenWidth = activity.getWindow().getDecorView().getWidth();

        composer.getGlobalVisibleRect(composerNow);
        boolean moved = !composerNow.equals(composerWas);
        composerWas.set(composerNow);
        boolean reread = moved || ticks++ % 4 == 0;
        if (reread || chat.isEmpty()) {
            chat = chatName();
        }
        // the chat on screen right now, even when its name could not be read
        currentChat = chat;
        VoiceJob.tick(activity, chat);
        venista.app.dm.DmHistory.poke(); // vanish-mode messages are kept before they go
        if (ChatLock.guard(activity, layer, chat)) { file.setVisibility(View.GONE); trash.setVisibility(View.GONE); return; }
        // the chat's trash bin, on the typing bar at the side away from Venista's file button
        int gone = venista.app.dm.ChatTrash.count(activity, chat);
        if (chat.isEmpty()) trash.setVisibility(View.GONE);
        else {
            trashIcon.setCount(Math.max(0, gone));
            put(trash, dp(8), at[1] - dp(42));
        }
        if (VoiceJob.isConverting()) put(converting, dp(96), at[1] - dp(40));
        else converting.setVisibility(View.GONE);
        // the chat's own full-screen background (behind the header, messages and composer);
        // the message list alone covered only part of the chat
        View back = byName("thread_background_view");
        if (back == null) back = byName("message_list_refresh_container");
        View list = byName("message_list_refresh_container");
        if (back != null) paint(back);


        if (reread || micTarget == null) {
            micNode = null;
            for (ComposeNodes.Node n : ComposeNodes.read(composer)) {
                if (MIC.matcher(n.desc + " " + n.text).find() && n.bounds.width() < dp(90) && n.bounds.width() > 0) micNode = n;
            }
        }
        if (micNode != null) {
            if (micTarget == null || reread) micTarget = ComposeNodes.host(composer);
            if (!micRect.equals(micNode.bounds)) {
                micRect.set(micNode.bounds);
                mic.getLayoutParams().width = micRect.width();
                mic.getLayoutParams().height = micRect.height();
                mic.requestLayout();
            }
            put(mic, micRect.left, micRect.top);
            file.setVisibility(View.GONE);
        } else {
            mic.setVisibility(View.GONE);
            put(file, screenWidth - dp(42), at[1] - dp(42));
        }

        String status = "composer=yes mic=" + (micNode != null) + " list=" + (list != null)
                + " chatNamed=" + !chat.isEmpty() + " on " + activity.getClass().getSimpleName();
        if (!status.equals(lastStatus)) {
            lastStatus = status;
            Overlay.say("ChatLayer", status);
        }
    }

    /** The title written in the header, else the avatar's description. */
    private String chatName() {
        ComposeNodes.Node title = null;
        for (ComposeNodes.Node n : ComposeNodes.read(byName("direct_thread_header"))) {
            if (!n.text.isEmpty() && (title == null || n.bounds.top < title.bounds.top)) title = n;
        }
        if (title != null) return title.text;
        View avatar = byName("floating_header_avatar");
        if (avatar != null && avatar.getContentDescription() != null) return avatar.getContentDescription().toString();
        return chat;
    }

    private void openPicker() {
        if (!VoiceBridge.isReady()) {
            Toast.makeText(activity, Txt.s(R.string.ifl_voice_not_ready), Toast.LENGTH_LONG).show();
            return;
        }
        activity.startActivity(new Intent(activity, ifl_a_voice_picker.class));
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

    public static File backgroundFile(Context c, String chat) {
        File stable = new File(c.getFilesDir(), "ifl_bg_" + stableChatKey(chat) + ".jpg");
        if (stable.isFile()) return stable;
        // Preserve any wallpaper saved by older builds using hashCode()
        File legacy = new File(c.getFilesDir(), "ifl_bg_" + Integer.toHexString((chat == null ? "" : chat).hashCode()) + ".jpg");
        if (legacy.isFile()) return legacy;
        return stable;
    }

    public static boolean hasBackground(Context c, String chat) {
        return backgroundFile(c, chat).isFile();
    }

    public static void clearBackground(Context c, String chat) {
        File f = backgroundFile(c, chat);
        if (f.isFile()) f.delete();
        String norm = (chat == null ? "" : chat);
        File legacy = new File(c.getFilesDir(), "ifl_bg_" + Integer.toHexString(norm.hashCode()) + ".jpg");
        if (legacy.isFile()) legacy.delete();
        try {
            c.getSharedPreferences(BG_PREFS, Context.MODE_PRIVATE)
                    .edit().remove("dim_" + stableChatKey(chat)).apply();
        } catch (Throwable ignored) { }
    }

    public static int backgroundDim(Context c, String chat) {
        try {
            int p = c.getSharedPreferences(BG_PREFS, Context.MODE_PRIVATE)
                    .getInt("dim_" + stableChatKey(chat), DEFAULT_DIM_PERCENT);
            return Math.max(0, Math.min(75, p));
        } catch (Throwable ignored) {
            return DEFAULT_DIM_PERCENT;
        }
    }

    public static void setBackgroundDim(Context c, String chat, int percent) {
        int clamped = Math.max(0, Math.min(75, percent));
        try {
            c.getSharedPreferences(BG_PREFS, Context.MODE_PRIVATE)
                    .edit().putInt("dim_" + stableChatKey(chat), clamped).apply();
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
        parent.addView(lock, parent.indexOfChild(theme) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(deleted, parent.indexOfChild(theme) + 1,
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
        final String chosen = name;
        String[] items = {Txt.s(R.string.ifl_chatbg_pick), Txt.s(R.string.ifl_chatbg_remove)};
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Txt.s(chosen.isEmpty() ? Txt.s(R.string.ifl_chatbg_title) : chosen))
                .setItems(items, (d, which) -> {
                    if (chosen.isEmpty()) {
                        Toast.makeText(activity, Txt.s(R.string.ifl_voice_not_ready), Toast.LENGTH_LONG).show();
                    } else if (which == 1) {
                        clearBackground(activity, chosen);
                        painted.clear();
                        View back = byName("thread_background_view");
                        if (back == null) back = byName("message_list_refresh_container");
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
        File f = backgroundFile(activity, chat);
        int dimPct = backgroundDim(activity, chat);
        String stamp = f.isFile() ? f.getName() + ":" + f.lastModified() + ":" + dimPct : "";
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
        Diag.note("chatbg.paint", "applied=" + (b != null) + " dim=" + dimPct + "% on=" + (image ? "thread_background_view" : "list")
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

    // ---- microphone -------------------------------------------------------------------------------

    /** Short tap: record or send a file. Holding or sliding is passed on to Instagram. */
    private final class Gesture implements View.OnTouchListener {
        private MotionEvent down;
        private boolean forwarding;
        private Runnable hold;

        @Override public boolean onTouch(View button, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    touching = true;
                    forwarding = false;
                    down = MotionEvent.obtain(e);
                    hold = () -> begin(button);
                    button.postDelayed(hold, 220);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!forwarding && down != null && Math.hypot(e.getRawX() - down.getRawX(), e.getRawY() - down.getRawY())
                            > ViewConfiguration.get(activity).getScaledTouchSlop()) begin(button);
                    if (forwarding) pass(button, e);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    button.removeCallbacks(hold);
                    if (forwarding) pass(button, e);
                    else if (e.getActionMasked() == MotionEvent.ACTION_UP) menu();
                    forwarding = false;
                    touching = false;
                    break;
                default:
                    if (forwarding) pass(button, e);
            }
            return true;
        }

        private void begin(View button) {
            if (forwarding || down == null) return;
            button.removeCallbacks(hold);
            forwarding = true;
            pass(button, down);
        }

        private void pass(View button, MotionEvent e) {
            if (micTarget == null) return;
            int[] from = new int[2];
            int[] to = new int[2];
            button.getLocationOnScreen(from);
            micTarget.getLocationOnScreen(to);
            MotionEvent copy = MotionEvent.obtain(e);
            copy.offsetLocation(from[0] - to[0], from[1] - to[1]);
            micTarget.dispatchTouchEvent(copy);
            copy.recycle();
        }
    }

    private void menu() {
        String[] items = {Txt.s(R.string.ifl_mic_record), Txt.s(R.string.ifl_voice_tile_title)};
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setItems(items, (d, which) -> {
                    if (which == 1) openPicker();
                    else handler.postDelayed(this::tapMic, 150);
                })
                .show();
    }

    private void tapMic() {
        View target = micTarget;
        if (target == null) return;
        int[] at = new int[2];
        target.getLocationOnScreen(at);
        float x = micRect.centerX() - at[0], y = micRect.centerY() - at[1];
        long t = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        target.dispatchTouchEvent(down);
        down.recycle();
        handler.postDelayed(() -> {
            MotionEvent up = MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0);
            target.dispatchTouchEvent(up);
            up.recycle();
        }, 60);
    }
}
