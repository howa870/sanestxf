package venista.app.trace;

import android.app.Activity;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Writes down what is on screen: classes, id names and positions. Text is never copied, only its
 * length, so messages and names stay out of the report.
 */
final class Screens {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<Integer> SEEN = new HashSet<>();
    private static Runnable pending;

    private Screens() {}

    /** A snapshot once the screen has settled, only when its structure is new. */
    static void later(Activity a, long delay) {
        if (!Trace.enabled()) return;
        if (pending != null) MAIN.removeCallbacks(pending);
        pending = () -> snapshot(a, false);
        MAIN.postDelayed(pending, delay);
    }

    static void snapshot(Activity a, boolean always) {
        Trace.wrapDialogs(a);
        try {
            List<View> roots = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= 29) roots.addAll(WindowInspector.getGlobalWindowViews());
            if (roots.isEmpty()) roots.add(a.getWindow().getDecorView());
            StringBuilder tree = new StringBuilder();
            StringBuilder shape = new StringBuilder();
            int[] count = {0};
            for (View root : roots) walk(root, 0, tree, shape, count);
            if (!SEEN.add(shape.toString().hashCode()) && !always) return;
            Trace.event("SCREEN", a.getClass().getSimpleName() + " windows=" + roots.size() + " views=" + count[0] + "\n" + tree);
        } catch (Throwable t) {
            Trace.event("SCREEN", "snapshot failed " + t);
        }
    }

    private static void walk(View v, int level, StringBuilder tree, StringBuilder shape, int[] count) {
        if (v.getVisibility() != View.VISIBLE || v instanceof RecorderButton.Bubble || "ifl_layer".equals(v.getTag()) || count[0] >= (Trace.deepFast() ? 1500 : 450) || level > 90) return;
        count[0]++;
        // plain unnamed containers add depth but no information
        boolean plain = v instanceof ViewGroup && v.getId() == View.NO_ID && !v.isClickable()
                && (v.getClass().getName().startsWith("android.widget.") || v.getClass().getName().equals("android.view.ViewGroup"));
        if (!plain) {
            for (int i = 0; i < Math.min(level, 24); i++) tree.append(' ');
            tree.append(describe(v)).append('\n');
            shape.append(v.getClass().getName()).append(v.getId());
        }
        if (v.getClass().getName().endsWith("AndroidComposeView")) compose(v, level + 1, tree);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), plain ? level : level + 1, tree, shape, count);
        }
    }

    /** What Compose draws here. Labels are written only for small buttons; the rest as lengths. */
    private static void compose(View host, int level, StringBuilder tree) {
        int max = (int) (90 * host.getResources().getDisplayMetrics().density);
        int listed = 0;
        for (venista.app.ui.ComposeNodes.Node n : venista.app.ui.ComposeNodes.read(host)) {
            if (listed++ >= (Trace.deepFast() ? 150 : 60)) break;
            for (int i = 0; i < Math.min(level, 24); i++) tree.append(' ');
            tree.append("node [").append(n.bounds.left).append(',').append(n.bounds.top).append(' ')
                    .append(n.bounds.width()).append('x').append(n.bounds.height()).append(']');
            if (n.clickable) tree.append(" click");
            boolean deep = Trace.deepFast();
            if (n.text.length() > 0) tree.append(deep ? " text=\"" + cut(n.text) + "\"" : " text(" + n.text.length() + ")");
            if (deep && n.desc.length() > 0) tree.append(" desc=\"").append(cut(n.desc)).append('"');
            else if (n.desc.length() > 0) {
                boolean button = n.clickable && n.bounds.width() <= max && n.bounds.height() <= max && n.desc.length() <= 30;
                if (button) tree.append(" label=").append(n.desc.replace('\n', ' '));
                else tree.append(" desc(").append(n.desc.length()).append(')');
            }
            if ((n.text + n.desc).matches("(?s).*\\d{1,2}:\\d{2}.*")) tree.append(" has-time");
            tree.append('\n');
        }
    }

    /** Words for the trace: one line, at most 60 characters. */
    static String cut(CharSequence c) {
        if (c == null) return "";
        String s = c.toString().replace('\n', ' ').replace('"', '\'');
        return s.length() > 60 ? s.substring(0, 57) + "…" : s;
    }

    static String describe(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        String name = v.getClass().getName();
        name = name.substring(name.lastIndexOf('.') + 1);
        StringBuilder out = new StringBuilder(name).append('#').append(Trace.idName(v))
                .append(" [").append(at[0]).append(',').append(at[1]).append(' ').append(v.getWidth()).append('x').append(v.getHeight()).append(']');
        if (v.isClickable()) out.append(" click");
        if (v.isLongClickable()) out.append(" long");
        boolean deep = Trace.deepFast();
        if (v instanceof TextView && ((TextView) v).length() > 0) {
            if (deep) out.append(" text=\"").append(cut(((TextView) v).getText())).append('"');
            else out.append(" text(").append(((TextView) v).length()).append(')');
        }
        if (v.getContentDescription() != null) {
            if (deep) out.append(" desc=\"").append(cut(v.getContentDescription())).append('"');
            else out.append(" desc(").append(v.getContentDescription().length()).append(')');
        }
        if (deep && v instanceof android.widget.ImageView && ((android.widget.ImageView) v).getDrawable() != null)
            out.append(" img=").append(((android.widget.ImageView) v).getDrawable().getClass().getSimpleName());
        if (deep && v.getTag() instanceof String) out.append(" tag=").append(cut((String) v.getTag()));
        if (v.getAlpha() < 1f) out.append(" alpha=").append(Math.round(v.getAlpha() * 100)).append('%');
        return out.toString();
    }
}
