package venista.app.ui;

import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Field;

/** The text an Instagram view shows, including views that draw a text Layout themselves. */
public final class ViewText {
    private ViewText() {}

    public static String of(View view) {
        StringBuilder out = new StringBuilder();
        read(view, out);
        return out.toString();
    }

    /** The first written text (not an accessibility label) under this view, or "". */
    static String firstWritten(View v) {
        if (v.getVisibility() != View.VISIBLE) return "";
        CharSequence value = v instanceof TextView ? ((TextView) v).getText() : layoutText(v);
        if (value != null && value.toString().trim().length() > 0) return value.toString().trim();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String found = firstWritten(g.getChildAt(i));
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }

    private static void read(View v, StringBuilder out) {
        if (v.getVisibility() != View.VISIBLE || v instanceof ImageViewMarker) return;
        CharSequence value = null;
        if (v instanceof TextView) value = ((TextView) v).getText();
        if (value == null) value = layoutText(v);
        if (value == null && !(v instanceof android.widget.ImageView)) value = v.getContentDescription();
        if (value != null && value.toString().trim().length() > 0) {
            if (out.length() > 0) out.append('\n');
            out.append(value.toString().trim());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) read(g.getChildAt(i), out);
        }
    }

    private interface ImageViewMarker {}

    private static CharSequence layoutText(View v) {
        for (Class<?> c = v.getClass(); c != null && c != View.class && c != ViewGroup.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Layout.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Layout layout = (Layout) f.get(v);
                    if (layout != null) return layout.getText();
                } catch (Throwable ignored) { }
            }
        }
        return null;
    }
}
