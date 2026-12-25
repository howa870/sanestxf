package venista.app.features;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.ui.MenuExtras;

/**
 * SAFSATA Smart Text Shortcuts engine.
 *
 * <p>Attaches lazily to focused classic {@link EditText} fields inside Instagram via
 * {@link ViewTreeObserver.OnGlobalFocusChangeListener} (zero polling, zero leaks).
 * Skips SAFSATA's own activities and all sensitive fields (passwords, OTP, PIN, email,
 * phone, URI). Expands only on space insertion with strict word-boundary checks,
 * re-entrancy guard, RTL/Arabic/emoji preservation, and single-Backspace undo.</p>
 *
 * <p>Honest limitation: Jetpack Compose-only inputs that do not expose an Android
 * {@link EditText} cannot be observed purely via {@link TextWatcher}.</p>
 */
public final class TextShortcutsEngine {
    private static final long UNDO_WINDOW_MS = 2500L;
    private static final int MAX_ANCESTOR_DEPTH = 7;

    private static boolean installed;
    private static final Map<Activity, ViewTreeObserver.OnGlobalFocusChangeListener> FOCUS_LISTENERS =
            new WeakHashMap<>();
    private static final Map<EditText, ShortcutWatcher> WATCHERS = new WeakHashMap<>();

    private TextShortcutsEngine() {}

    /** Result of locating a replaceable token right before a newly inserted space. */
    public static final class MatchResult {
        public final int start;
        public final int end;
        public final String token;
        public final TextShortcutsStore.Shortcut shortcut;

        MatchResult(int start, int end, String token, TextShortcutsStore.Shortcut shortcut) {
            this.start = start;
            this.end = end;
            this.token = token;
            this.shortcut = shortcut;
        }
    }

    private static final class LastExpansion {
        final int start;
        final String trigger;
        final String replacement;
        final long atMs;

        LastExpansion(int start, String trigger, String replacement, long atMs) {
            this.start = start;
            this.trigger = trigger;
            this.replacement = replacement;
            this.atMs = atMs;
        }
    }

    public static void start(Application application) {
        if (installed || application == null) return;
        installed = true;
        TextShortcutsStore.warm(application);
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (shouldSkipActivity(a)) return;
                try {
                    installFocusListener(a);
                    View focused = a.getCurrentFocus();
                    if (focused instanceof EditText) {
                        attach(a, (EditText) focused);
                    }
                } catch (Throwable t) {
                    Diag.note("shortcuts.resume_err", t.toString());
                }
            }

            @Override public void onActivityDestroyed(Activity a) {
                removeFocusListener(a);
            }

            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    private static boolean shouldSkipActivity(Activity a) {
        if (a == null || a.isFinishing()) return true;
        String name = a.getClass().getName();
        return name.startsWith("venista.");
    }

    private static void installFocusListener(final Activity a) {
        synchronized (FOCUS_LISTENERS) {
            if (FOCUS_LISTENERS.containsKey(a)) return;
            View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor == null) return;
            ViewTreeObserver vto = decor.getViewTreeObserver();
            if (vto == null || !vto.isAlive()) return;
            ViewTreeObserver.OnGlobalFocusChangeListener listener = (oldFocus, newFocus) -> {
                try {
                    if (newFocus instanceof EditText) {
                        attach(a, (EditText) newFocus);
                    }
                } catch (Throwable t) {
                    Diag.note("shortcuts.focus_err", t.toString());
                }
            };
            vto.addOnGlobalFocusChangeListener(listener);
            FOCUS_LISTENERS.put(a, listener);
        }
    }

    private static void removeFocusListener(Activity a) {
        ViewTreeObserver.OnGlobalFocusChangeListener listener;
        synchronized (FOCUS_LISTENERS) {
            listener = FOCUS_LISTENERS.remove(a);
        }
        if (listener == null || a == null || a.getWindow() == null) return;
        try {
            View decor = a.getWindow().getDecorView();
            if (decor == null) return;
            ViewTreeObserver vto = decor.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.removeOnGlobalFocusChangeListener(listener);
            }
        } catch (Throwable ignored) { }
    }

    private static void attach(Activity a, EditText edit) {
        if (a == null || edit == null || isSensitive(edit)) return;
        synchronized (WATCHERS) {
            ShortcutWatcher existing = WATCHERS.get(edit);
            if (existing != null) {
                existing.activityRef = new WeakReference<>(a);
                return;
            }
            ShortcutWatcher watcher = new ShortcutWatcher(a, edit);
            WATCHERS.put(edit, watcher);
            edit.addTextChangedListener(watcher);
        }
    }

    /** Strictly rejects password, PIN, OTP, email, phone, and URI input fields. */
    public static boolean isSensitive(EditText e) {
        if (e == null) return true;
        try {
            if (e.getTransformationMethod() instanceof PasswordTransformationMethod) return true;
            int inputType = e.getInputType();
            int klass = inputType & InputType.TYPE_MASK_CLASS;
            int variation = inputType & InputType.TYPE_MASK_VARIATION;
            if (klass == InputType.TYPE_CLASS_TEXT) {
                if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                        || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                        || variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                        || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
                        || variation == InputType.TYPE_TEXT_VARIATION_URI) {
                    return true;
                }
            } else if (klass == InputType.TYPE_CLASS_NUMBER) {
                if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) return true;
            } else if (klass == InputType.TYPE_CLASS_PHONE) {
                return true;
            }
            String meta = (idName(e) + " " + safeLower(e.getHint()) + " " + safeLower(e.getContentDescription()));
            if (containsAny(meta,
                    "password", "passcode", "passwd", "pin_code", "otp",
                    "one_time", "verification_code", "security_code", "two_factor",
                    "2fa", "cvv", "card_number", "credit_card", "secret",
                    "كلمة المرور", "كلمه المرور", "كلمة السر", "رمز التحقق",
                    "رمز الأمان", "البريد الإلكتروني", "رقم الهاتف")) {
                return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /**
     * Classifies the active Instagram text input into one of the 8 independent sections.
     * Read-only: inspects view IDs, ancestor IDs, hints, IME options, and visible screen markers.
     */
    public static String classify(Activity a, EditText edit) {
        if (a == null || edit == null) return TextShortcutsStore.SEC_OTHER;
        View decor = a.getWindow() == null ? null : a.getWindow().getDecorView();

        String selfId = idName(edit);
        String hint = safeLower(edit.getHint());
        String desc = safeLower(edit.getContentDescription());
        String selfText = selfId + " " + hint + " " + desc;
        String ancestors = ancestorIds(edit);
        String combined = selfText + " " + ancestors;
        String actName = a.getClass().getName().toLowerCase(Locale.ROOT);

        // 1. Search fields (including DM inbox search & Explore search)
        int imeAction = edit.getImeOptions() & EditorInfo.IME_MASK_ACTION;
        if (imeAction == EditorInfo.IME_ACTION_SEARCH
                || containsAny(selfId, "search_edit_text", "action_bar_search", "search_bar", "search_src_text", "direct_inbox_search", "query_edit")
                || containsAny(ancestors, "search_bar", "direct_inbox_search", "action_bar_search", "search_box")) {
            return TextShortcutsStore.SEC_SEARCH;
        }

        // 2. Story replies
        boolean storyOpen = shown(a, decor, "reel_viewer_root")
                || shown(a, decor, "reel_viewer_media_container");
        if (storyOpen
                || containsAny(combined, "story_reply", "reel_viewer_reply", "story_composer", "reply_bar_edit_text")
                || (containsAny(actName, "reelviewer") && containsAny(selfText, "reply", "رد", "رسالة"))) {
            return TextShortcutsStore.SEC_STORY_REPLY;
        }

        // 3. Comments (reply vs reel vs post)
        boolean commentsOpen = shown(a, decor, "comment_composer_edit_text")
                || shown(a, decor, "layout_comment_thread_edittext")
                || shown(a, decor, "layout_comment_thread_edittext_multiline")
                || shown(a, decor, "comment_composer_text_view")
                || shown(a, decor, "comment_list_view")
                || containsAny(combined, "comment_composer", "layout_comment_thread", "comment_edit", "comment_thread");
        if (commentsOpen) {
            boolean isReply = containsAny(combined, "reply_banner", "comment_reply", "replying_to", "reply_to", "replying",
                    "رد على", "ردّ على", "الرد على", "إضافة رد")
                    || hint.startsWith("@")
                    || shown(a, decor, "comment_composer_reply_banner")
                    || shown(a, decor, "reply_to_banner");
            if (isReply) return TextShortcutsStore.SEC_COMMENTS_REPLY;

            boolean isReel = shown(a, decor, "clips_video_container")
                    || shown(a, decor, "clips_viewer_view_pager")
                    || containsAny(actName, "clips")
                    || containsAny(ancestors, "clips_");
            if (isReel) return TextShortcutsStore.SEC_COMMENTS_REEL;
            return TextShortcutsStore.SEC_COMMENTS_POST;
        }

        // 4. Direct Messages (DM)
        boolean dmOpen = shown(a, decor, "message_composer_bar")
                || shown(a, decor, "direct_thread_header")
                || shown(a, decor, "direct_thread_lazy_column_host")
                || shown(a, decor, "message_list_refresh_container")
                || shown(a, decor, "row_thread_composer_edittext");
        if (dmOpen || containsAny(combined, "row_thread_composer", "message_composer", "direct_composer", "thread_composer", "dm_composer")) {
            return TextShortcutsStore.SEC_DM;
        }

        // 5. Post / Reel captions
        if (containsAny(combined, "caption_input", "caption_text", "metadata_caption", "followers_share", "share_caption", "caption_edit", "creation_caption",
                "اكتب شرح", "اكتب وصف", "كابشن", "write a caption")) {
            return TextShortcutsStore.SEC_CAPTION;
        }
        if (containsAny(actName, "creation", "followersshare", "mediascreen")
                && containsAny(selfText, "caption", "وصف", "شرح")) {
            return TextShortcutsStore.SEC_CAPTION;
        }

        // 6. Fallback search marker if search tab is active without other composers
        if (shown(a, decor, "action_bar_search_edit_text") && containsAny(selfText, "search", "بحث")) {
            return TextShortcutsStore.SEC_SEARCH;
        }

        return TextShortcutsStore.SEC_OTHER;
    }

    /**
     * Pure helper: finds a shortcut matching the token ending immediately at {@code spacePos}.
     * Enforces word boundaries so triggers inside longer words are never expanded.
     */
    public static MatchResult findMatchBeforeSpace(Context ctx, String sectionKey,
                                                   CharSequence text, int spacePos) {
        if (ctx == null || text == null || spacePos <= 0 || spacePos > text.length()) return null;

        int start = spacePos;
        while (start > 0 && !isTokenStop(text.charAt(start - 1))) {
            start--;
        }
        if (start >= spacePos) return null;

        String rawToken = text.subSequence(start, spacePos).toString();
        TextShortcutsStore.Shortcut sc = TextShortcutsStore.match(ctx, sectionKey, rawToken);
        if (sc != null) {
            return new MatchResult(start, spacePos, rawToken, sc);
        }

        // Handle leading opening punctuation such as "(هلو" or "«هلو" cleanly without mid-word matching
        int trimmedStart = start;
        while (trimmedStart < spacePos && isOpeningPunct(text.charAt(trimmedStart))) {
            trimmedStart++;
        }
        if (trimmedStart > start && trimmedStart < spacePos) {
            String stripped = text.subSequence(trimmedStart, spacePos).toString();
            sc = TextShortcutsStore.match(ctx, sectionKey, stripped);
            if (sc != null) {
                return new MatchResult(trimmedStart, spacePos, stripped, sc);
            }
        }
        return null;
    }

    private static boolean isTokenStop(char c) {
        return Character.isWhitespace(c) || c == '\n' || c == '\r' || c == '\t' || c == '\u00A0';
    }

    private static boolean isOpeningPunct(char c) {
        return c == '(' || c == '[' || c == '{' || c == '"' || c == '\'' || c == '«' || c == '،' || c == '؛';
    }

    private static boolean isSpaceChar(char c) {
        return c == ' ' || c == '\u00A0';
    }

    private static final class ShortcutWatcher implements TextWatcher {
        WeakReference<Activity> activityRef;
        private final WeakReference<EditText> editRef;
        private boolean replacing;
        private boolean insertedSpace;
        private boolean singleDelete;
        private int changePos;
        private int deletedLen;
        private LastExpansion lastExpansion;

        ShortcutWatcher(Activity activity, EditText edit) {
            this.activityRef = new WeakReference<>(activity);
            this.editRef = new WeakReference<>(edit);
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            if (replacing) return;
            insertedSpace = false;
            singleDelete = false;
            changePos = start;
            deletedLen = count;
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (replacing) return;
            changePos = start;
            deletedLen = before;
            if (before == 0 && count == 1 && s != null && start >= 0 && start < s.length()
                    && isSpaceChar(s.charAt(start))) {
                insertedSpace = true;
            } else if (before == 1 && count == 0) {
                singleDelete = true;
            }
        }

        @Override
        public void afterTextChanged(Editable e) {
            if (replacing || e == null) return;

            EditText edit = editRef.get();
            Activity a = activityRef.get();
            if (edit == null || a == null || a.isFinishing()) {
                lastExpansion = null;
                return;
            }

            // Immediate single-Backspace undo right after expansion (iPhone-style behavior)
            if (singleDelete) {
                LastExpansion last = lastExpansion;
                lastExpansion = null;
                singleDelete = false;
                if (last != null
                        && System.currentTimeMillis() - last.atMs <= UNDO_WINDOW_MS
                        && changePos == last.start + last.replacement.length()
                        && deletedLen == 1
                        && last.start >= 0
                        && last.start + last.replacement.length() <= e.length()) {
                    CharSequence current = e.subSequence(last.start, last.start + last.replacement.length());
                    if (last.replacement.contentEquals(current)) {
                        replacing = true;
                        try {
                            e.replace(last.start, last.start + last.replacement.length(), last.trigger);
                            int cursor = Math.min(last.start + last.trigger.length(), e.length());
                            Selection.setSelection(e, cursor);
                        } catch (Throwable ignored) {
                        } finally {
                            replacing = false;
                        }
                    }
                }
                return;
            }

            if (!insertedSpace) {
                if (lastExpansion != null) lastExpansion = null;
                return;
            }
            insertedSpace = false;

            if (!TextShortcutsStore.isEnabled(a)) {
                lastExpansion = null;
                return;
            }
            if (isSensitive(edit)) {
                lastExpansion = null;
                return;
            }

            int spacePos = changePos;
            if (spacePos <= 0 || spacePos >= e.length() || !isSpaceChar(e.charAt(spacePos))) {
                lastExpansion = null;
                return;
            }

            String section = classify(a, edit);
            if (!TextShortcutsStore.isSectionEnabled(a, section)) {
                lastExpansion = null;
                return;
            }

            MatchResult match = findMatchBeforeSpace(a, section, e, spacePos);
            if (match == null) {
                lastExpansion = null;
                return;
            }

            String replacement = match.shortcut.replacement;
            replacing = true;
            try {
                // Replace only [match.start, match.end) so the user's newly typed space stays right after it.
                e.replace(match.start, match.end, replacement);
                int cursor = Math.min(match.start + replacement.length() + 1, e.length());
                Selection.setSelection(e, cursor);
                lastExpansion = new LastExpansion(match.start, match.token, replacement, System.currentTimeMillis());
            } catch (Throwable t) {
                lastExpansion = null;
                Diag.note("shortcuts.replace_err", t.toString());
            } finally {
                replacing = false;
            }
        }
    }

    private static boolean shown(Activity a, View decor, String name) {
        if (a == null || decor == null) return false;
        int id = MenuExtras.id(a, name);
        if (id == 0) return false;
        View v = decor.findViewById(id);
        return v != null && v.isShown();
    }

    private static String idName(View v) {
        if (v == null) return "";
        int id = v.getId();
        if (id == View.NO_ID || id <= 0) return "";
        try {
            Resources r = v.getResources();
            if (r == null) return "";
            String entry = r.getResourceEntryName(id);
            return entry == null ? "" : entry.toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String ancestorIds(View v) {
        StringBuilder sb = new StringBuilder();
        ViewParent p = v == null ? null : v.getParent();
        int depth = 0;
        while (p instanceof View && depth < MAX_ANCESTOR_DEPTH) {
            String n = idName((View) p);
            if (!n.isEmpty()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(n);
            }
            p = p.getParent();
            depth++;
        }
        return sb.toString();
    }

    private static String safeLower(CharSequence cs) {
        return cs == null ? "" : cs.toString().toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String haystack, String... needles) {
        if (haystack == null || haystack.isEmpty()) return false;
        for (String n : needles) {
            if (n != null && !n.isEmpty() && haystack.contains(n)) return true;
        }
        return false;
    }
}
