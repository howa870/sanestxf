package venista.app.features;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import venista.app.diag.Diag;

/**
 * Turns view-once and replayable media into permanent media while the switch is on.
 *
 * The "view_once" patch passes every parsed media model here. The model's field names are
 * obfuscated and change between Instagram versions, so the view mode is found by its value.
 */
public final class ViewOnce {
    private ViewOnce() {}

    /** Called from Instagram's JSON parsers. Must never throw. */
    public static void keep(Object model) {
        try {
            if (model == null || !Features.keepViewOnce()) return;
            for (Field f : model.getClass().getDeclaredFields()) {
                if (f.getType() != String.class || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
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
