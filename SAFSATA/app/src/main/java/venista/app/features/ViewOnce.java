package venista.app.features;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import venista.app.diag.Diag;

/**
 * Turns view-once and replayable media into permanent media while the switch is on.
 *
 * The "view_once" patch passes every parsed media model here. The model's field names are
 * obfuscated and change between Instagram versions, so the view mode is found by its value.
 */
public final class ViewOnce {
    private static final ConcurrentHashMap<Class<?>, Field[]> STRING_FIELDS = new ConcurrentHashMap<>();

    private ViewOnce() {}

    /** Called from Instagram's JSON parsers. Must never throw. */
    public static void keep(Object model) {
        try {
            if (model == null || !Features.keepViewOnce()) return;
            Class<?> c = model.getClass();
            Field[] fields = STRING_FIELDS.get(c);
            if (fields == null) {
                List<Field> found = new ArrayList<>();
                for (Field f : c.getDeclaredFields()) {
                    if (f.getType() != String.class || Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    found.add(f);
                }
                fields = found.toArray(new Field[0]);
                STRING_FIELDS.putIfAbsent(c, fields);
            }
            for (Field f : fields) {
                Object v = f.get(model);
                if ("once".equals(v) || "replayable".equals(v) || "allow_replay".equals(v)) {
                    f.set(model, "permanent");
                    Diag.hit("viewonce.kept");
                }
            }
        } catch (Throwable ignored) {
            // never break Instagram's message parsing
        }
    }
}
