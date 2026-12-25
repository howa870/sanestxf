package venista.app.features;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Local-only storage for SAFSATA Smart Text Shortcuts.
 *
 * <p>Stores all shortcuts and independent per-section toggles inside private SharedPreferences
 * as UTF-8 JSON (preserving Arabic, English, emoji, punctuation, and multiline replacements).
 * Performs zero network calls and keeps an in-memory snapshot for fast main-thread lookups.</p>
 */
public final class TextShortcutsStore {
    public static final String PREFS = "safsata_text_shortcuts";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_ITEMS = "items_json";
    private static final String KEY_SEC_PREFIX = "section_";

    // The 8 independent section identifiers
    public static final String SEC_DM = "dm";
    public static final String SEC_COMMENTS_POST = "comments_post";
    public static final String SEC_COMMENTS_REEL = "comments_reel";
    public static final String SEC_COMMENTS_REPLY = "comments_reply";
    public static final String SEC_STORY_REPLY = "story_reply";
    public static final String SEC_CAPTION = "caption";
    public static final String SEC_SEARCH = "search";
    public static final String SEC_OTHER = "other";

    public static final SectionDef[] SECTIONS = new SectionDef[]{
            new SectionDef(SEC_DM, "الرسائل الخاصة DM", "Direct Messages", true),
            new SectionDef(SEC_COMMENTS_POST, "التعليقات على المنشورات", "Post Comments", true),
            new SectionDef(SEC_COMMENTS_REEL, "التعليقات على الريلز", "Reel Comments", true),
            new SectionDef(SEC_COMMENTS_REPLY, "الردود على التعليقات", "Comment Replies", true),
            new SectionDef(SEC_STORY_REPLY, "الردود على الستوري", "Story Replies", true),
            new SectionDef(SEC_CAPTION, "وصف المنشورات والكابشن", "Post Captions", true),
            new SectionDef(SEC_SEARCH, "حقول البحث", "Search Fields", false),
            new SectionDef(SEC_OTHER, "حقول الإدخال الأخرى", "Other Compatible Fields", false)
    };

    public static final class SectionDef {
        public final String key;
        public final String labelAr;
        public final String labelEn;
        public final boolean defaultEnabled;

        SectionDef(String key, String labelAr, String labelEn, boolean defaultEnabled) {
            this.key = key;
            this.labelAr = labelAr;
            this.labelEn = labelEn;
            this.defaultEnabled = defaultEnabled;
        }

        public String label(boolean ar) {
            return ar ? labelAr : labelEn;
        }
    }

    public static final class Shortcut {
        public final String id;
        public final String trigger;
        public final String normalizedTrigger;
        public final String replacement;
        public final boolean allSections;
        public final Set<String> sections;
        public final long createdAt;
        public final long updatedAt;

        public Shortcut(String id, String trigger, String replacement,
                        boolean allSections, Set<String> sections,
                        long createdAt, long updatedAt) {
            this.id = id;
            this.trigger = trigger;
            this.normalizedTrigger = normalizeTrigger(trigger);
            this.replacement = replacement;
            this.allSections = allSections;
            LinkedHashSet<String> clean = new LinkedHashSet<>();
            if (sections != null) {
                for (String s : sections) {
                    if (isValidSection(s)) clean.add(s);
                }
            }
            this.sections = Collections.unmodifiableSet(clean);
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
        }

        public boolean appliesTo(String sectionKey) {
            if (sectionKey == null) return false;
            return allSections || sections.contains(sectionKey);
        }

        public String sectionsSummary(boolean ar) {
            if (allSections) return ar ? "كل الأقسام المفعّلة" : "All enabled sections";
            if (sections.isEmpty()) return ar ? "بدون أقسام محددة" : "No sections selected";
            StringBuilder sb = new StringBuilder();
            for (SectionDef def : SECTIONS) {
                if (sections.contains(def.key)) {
                    if (sb.length() > 0) sb.append(ar ? "، " : ", ");
                    sb.append(def.label(ar));
                }
            }
            return sb.toString();
        }
    }

    private static final Object LOCK = new Object();
    private static boolean loaded;
    private static boolean cachedEnabled = true;
    private static final boolean[] cachedSections = new boolean[SECTIONS.length];
    private static List<Shortcut> cachedItems = Collections.emptyList();

    private TextShortcutsStore() {}

    public static boolean isValidSection(String key) {
        if (key == null) return false;
        for (SectionDef def : SECTIONS) {
            if (def.key.equals(key)) return true;
        }
        return false;
    }

    public static SectionDef sectionDef(String key) {
        for (SectionDef def : SECTIONS) {
            if (def.key.equals(key)) return def;
        }
        return SECTIONS[SECTIONS.length - 1];
    }

    public static String sectionLabel(String key, boolean ar) {
        return sectionDef(key).label(ar);
    }

    /** Normalizes a trigger token for deterministic matching across Arabic & Latin scripts. */
    public static String normalizeTrigger(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        try {
            t = Normalizer.normalize(t, Normalizer.Form.NFC);
        } catch (Throwable ignored) { }
        return t.toLowerCase(Locale.ROOT);
    }

    /** Validates whether a user-entered trigger is non-empty and contains no whitespace. */
    public static boolean isValidTrigger(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        if (t.isEmpty()) return false;
        for (int i = 0; i < t.length(); i++) {
            if (Character.isWhitespace(t.charAt(i))) return false;
        }
        return true;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void ensureLoaded(Context ctx) {
        synchronized (LOCK) {
            if (loaded || ctx == null) return;
            reloadLocked(ctx);
        }
    }

    private static void reloadLocked(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        cachedEnabled = sp.getBoolean(KEY_ENABLED, true);
        for (int i = 0; i < SECTIONS.length; i++) {
            SectionDef def = SECTIONS[i];
            cachedSections[i] = sp.getBoolean(KEY_SEC_PREFIX + def.key, def.defaultEnabled);
        }
        List<Shortcut> list = new ArrayList<>();
        String json = sp.getString(KEY_ITEMS, "[]");
        try {
            JSONArray arr = new JSONArray(json == null ? "[]" : json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                String trigger = o.optString("trigger", "");
                String replacement = o.optString("replacement", "");
                if (!isValidTrigger(trigger) || replacement.isEmpty()) continue;
                if (id.isEmpty()) id = UUID.randomUUID().toString();
                boolean all = o.optBoolean("allSections", true);
                Set<String> secs = new LinkedHashSet<>();
                JSONArray sa = o.optJSONArray("sections");
                if (sa != null) {
                    for (int j = 0; j < sa.length(); j++) {
                        String s = sa.optString(j, "");
                        if (isValidSection(s)) secs.add(s);
                    }
                }
                long created = o.optLong("createdAt", System.currentTimeMillis());
                long updated = o.optLong("updatedAt", created);
                list.add(new Shortcut(id, trigger.trim(), replacement, all, secs, created, updated));
            }
        } catch (Throwable ignored) { }
        cachedItems = Collections.unmodifiableList(list);
        loaded = true;
    }

    private static void persistLocked(Context ctx, List<Shortcut> items) {
        JSONArray arr = new JSONArray();
        for (Shortcut sc : items) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", sc.id);
                o.put("trigger", sc.trigger);
                o.put("replacement", sc.replacement);
                o.put("allSections", sc.allSections);
                JSONArray sa = new JSONArray();
                for (String s : sc.sections) sa.put(s);
                o.put("sections", sa);
                o.put("createdAt", sc.createdAt);
                o.put("updatedAt", sc.updatedAt);
                arr.put(o);
            } catch (Throwable ignored) { }
        }
        prefs(ctx).edit().putString(KEY_ITEMS, arr.toString()).commit();
        cachedItems = Collections.unmodifiableList(new ArrayList<>(items));
    }

    public static void warm(Context ctx) {
        ensureLoaded(ctx);
    }

    public static boolean isEnabled(Context ctx) {
        ensureLoaded(ctx);
        synchronized (LOCK) {
            return cachedEnabled;
        }
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ensureLoaded(ctx);
        synchronized (LOCK) {
            cachedEnabled = enabled;
            prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).commit();
        }
    }

    public static boolean isSectionEnabled(Context ctx, String sectionKey) {
        ensureLoaded(ctx);
        synchronized (LOCK) {
            for (int i = 0; i < SECTIONS.length; i++) {
                if (SECTIONS[i].key.equals(sectionKey)) return cachedSections[i];
            }
            return false;
        }
    }

    public static void setSectionEnabled(Context ctx, String sectionKey, boolean enabled) {
        if (ctx == null || !isValidSection(sectionKey)) return;
        ensureLoaded(ctx);
        synchronized (LOCK) {
            for (int i = 0; i < SECTIONS.length; i++) {
                if (SECTIONS[i].key.equals(sectionKey)) {
                    cachedSections[i] = enabled;
                    break;
                }
            }
            prefs(ctx).edit().putBoolean(KEY_SEC_PREFIX + sectionKey, enabled).commit();
        }
    }

    public static int enabledSectionCount(Context ctx) {
        ensureLoaded(ctx);
        synchronized (LOCK) {
            int n = 0;
            for (boolean b : cachedSections) if (b) n++;
            return n;
        }
    }

    public static List<Shortcut> all(Context ctx) {
        ensureLoaded(ctx);
        synchronized (LOCK) {
            return cachedItems;
        }
    }

    public static List<Shortcut> search(Context ctx, String query) {
        List<Shortcut> all = all(ctx);
        if (query == null || query.trim().isEmpty()) return all;
        String q = normalizeTrigger(query);
        List<Shortcut> out = new ArrayList<>();
        for (Shortcut sc : all) {
            if (sc.normalizedTrigger.contains(q)
                    || normalizeTrigger(sc.replacement).contains(q)) {
                out.add(sc);
            }
        }
        return out;
    }

    /**
     * Checks if a normalized trigger already exists (excluding the specified shortcut ID when editing).
     */
    public static boolean hasDuplicateTrigger(Context ctx, String rawTrigger, String excludeId) {
        String norm = normalizeTrigger(rawTrigger);
        if (norm.isEmpty()) return false;
        for (Shortcut sc : all(ctx)) {
            if (excludeId != null && excludeId.equals(sc.id)) continue;
            if (sc.normalizedTrigger.equals(norm)) return true;
        }
        return false;
    }

    /**
     * Saves a new shortcut or updates an existing shortcut by ID.
     *
     * @return {@code true} on success, {@code false} if invalid or duplicate trigger.
     */
    public static boolean save(Context ctx, String existingId, String rawTrigger, String replacement,
                               boolean allSections, Set<String> sections) {
        if (ctx == null || !isValidTrigger(rawTrigger) || replacement == null || replacement.isEmpty()) {
            return false;
        }
        ensureLoaded(ctx);
        String cleanTrigger = rawTrigger.trim();
        try {
            cleanTrigger = Normalizer.normalize(cleanTrigger, Normalizer.Form.NFC);
        } catch (Throwable ignored) { }
        String norm = normalizeTrigger(cleanTrigger);
        synchronized (LOCK) {
            List<Shortcut> next = new ArrayList<>(cachedItems);
            int replaceIdx = -1;
            long now = System.currentTimeMillis();
            long created = now;
            for (int i = 0; i < next.size(); i++) {
                Shortcut cur = next.get(i);
                if (existingId != null && existingId.equals(cur.id)) {
                    replaceIdx = i;
                    created = cur.createdAt;
                } else if (cur.normalizedTrigger.equals(norm)) {
                    return false;
                }
            }
            String id = (existingId != null && !existingId.isEmpty())
                    ? existingId : UUID.randomUUID().toString();
            Shortcut saved = new Shortcut(id, cleanTrigger, replacement, allSections, sections, created, now);
            if (replaceIdx >= 0) {
                next.set(replaceIdx, saved);
            } else {
                next.add(0, saved);
            }
            persistLocked(ctx, next);
            return true;
        }
    }

    public static boolean delete(Context ctx, String id) {
        if (ctx == null || id == null || id.isEmpty()) return false;
        ensureLoaded(ctx);
        synchronized (LOCK) {
            List<Shortcut> next = new ArrayList<>(cachedItems.size());
            boolean removed = false;
            for (Shortcut sc : cachedItems) {
                if (id.equals(sc.id)) removed = true;
                else next.add(sc);
            }
            if (removed) persistLocked(ctx, next);
            return removed;
        }
    }

    /**
     * Fast in-memory match used by {@link TextShortcutsEngine} on space insertion.
     * Respects global toggle, per-section toggle, and per-shortcut section targeting.
     */
    public static Shortcut match(Context ctx, String sectionKey, String token) {
        if (ctx == null || sectionKey == null || token == null || token.isEmpty()) return null;
        ensureLoaded(ctx);
        String norm = normalizeTrigger(token);
        if (norm.isEmpty()) return null;
        synchronized (LOCK) {
            if (!cachedEnabled) return null;
            boolean sectionOn = false;
            for (int i = 0; i < SECTIONS.length; i++) {
                if (SECTIONS[i].key.equals(sectionKey)) {
                    sectionOn = cachedSections[i];
                    break;
                }
            }
            if (!sectionOn) return null;
            for (Shortcut sc : cachedItems) {
                if (sc.normalizedTrigger.equals(norm) && sc.appliesTo(sectionKey)) {
                    return sc;
                }
            }
            return null;
        }
    }
}
