package venista.app.story;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import venista.app.R;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.WeakHashMap;

import venista.app.diag.Diag;
import venista.app.diag.Perf;
import venista.app.ui.MenuExtras;

/**
 * Shows the user's own fonts in the story text tool, in a row right above Instagram's font row,
 * whenever that row is open. Tapping one puts the font on the text being typed; tapping it again,
 * or tapping one of Instagram's fonts, takes it off.
 */
public final class StoryFontBar {
    private static final long EVERY_MS = 200;
    private static final String PICKER = "text_tool_format_picker_recycler_view";
    private static final String EDIT = "text_overlay_edit_text";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean installed, running;
    private static Activity activity;
    private static FrameLayout layer;
    private static FontStrip strip;
    private static int shownVersion = -1;

    private static WeakReference<EditText> editRef = new WeakReference<>(null);
    private static boolean editShown;
    private static StoryFonts.Span active;
    private static int effect;
    private static LinearLayout effects;
    private static final WeakHashMap<EditText, Boolean> WATCHED = new WeakHashMap<>();
    private static final WeakHashMap<Window, Boolean> WRAPPED = new WeakHashMap<>();
    private static final Rect pickerRect = new Rect();
    private static final Rect visible = new Rect();

    private StoryFontBar() {}

    public static void start(Application application) {
        if (installed) return;
        installed = true;
        StoryFonts.refresh(application, null);
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a.getClass().getName().startsWith("venista.")) return;
                activity = a;
                if (!running) {
                    running = true;
                    MAIN.post(tick);
                }
            }
            @Override public void onActivityPaused(Activity a) {
                if (activity != a) return;
                running = false;
                MAIN.removeCallbacks(tick);
                removeLayer();
            }
            @Override public void onActivityDestroyed(Activity a) {
                if (activity == a) activity = null;
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        });
    }

    private static final Runnable tick = new Runnable() {
        @Override public void run() {
            long t0 = Perf.begin();
            try {
                update();
            } catch (Throwable t) {
                Diag.note("storyfont.error", android.util.Log.getStackTraceString(t));
                hideStrip();
            }
            Perf.end("storyfont.tick", t0);
            if (running) MAIN.postDelayed(this, EVERY_MS);
        }
    };

    private static View byName(String name) {
        Activity a = activity;
        if (a == null || a.isFinishing() || a.isDestroyed() || a.getWindow() == null) return null;
        View decor = a.getWindow().getDecorView();
        if (decor == null) return null;
        int id = MenuExtras.id(a, name);
        View v = id == 0 ? null : decor.findViewById(id);
        return v != null && v.isShown() && v.getGlobalVisibleRect(visible) ? v : null;
    }

    private static void update() {
        Activity a = activity;
        if (a == null) return;
        View e = byName(EDIT);
        EditText edit = e instanceof EditText ? (EditText) e : null;
        session(edit);

        List<File> fonts = StoryFonts.cached();
        View picker = edit == null || fonts.isEmpty() ? null : byName(PICKER);
        if (picker == null) {
            hideStrip();
            return;
        }
        picker.getGlobalVisibleRect(pickerRect);
        wrapWindow(a);
        ensureStrip(a);
        if (shownVersion != StoryFonts.version()) {
            shownVersion = StoryFonts.version();
            strip.setFonts(fonts);
            strip.setSelected(indexOf(fonts, active));
        }
        int[] origin = new int[2];
        layer.getLocationOnScreen(origin);
        int h = strip.preferredHeight();
        int stripTop = pickerRect.top - origin[1] - h - dp(a, 4);
        strip.setTranslationY(stripTop);
        strip.setVisibility(View.VISIBLE);
        View hs = layer.findViewWithTag("ifl_effects");
        if (hs != null) {
            hs.setTranslationY(stripTop - dp(a, 38));
            effects.setVisibility(View.VISIBLE);
            hs.setVisibility(View.VISIBLE);
        }
    }

    /** Notices when the text box opens and closes, and whether the text already carries our font. */
    private static void session(EditText edit) {
        boolean shown = edit != null;
        if (shown && (!editShown || editRef.get() != edit)) {
            editRef = new WeakReference<>(edit);
            watch(edit);
            Editable ed = edit.getText();
            StoryFonts.Span[] spans = ed == null ? new StoryFonts.Span[0] : ed.getSpans(0, ed.length(), StoryFonts.Span.class);
            active = spans.length > 0 ? spans[0] : null;
            effect = active == null ? 0 : active.effect;
            markEffect();
            if (active != null) Diag.note("storyfont.reopened", "text came back with our font: " + new File(active.path).getName());
            if (strip != null) strip.setSelected(indexOf(StoryFonts.cached(), active));
        } else if (!shown && editShown) {
            if (active != null) Diag.note("storyfont.used", new File(active.path).getName());
            active = null;
            if (strip != null) strip.setSelected(-1);
        }
        editShown = shown;
    }

    private static int indexOf(List<File> fonts, StoryFonts.Span span) {
        if (span == null) return -1;
        for (int i = 0; i < fonts.size(); i++) {
            if (fonts.get(i).getAbsolutePath().equals(span.path)) return i;
        }
        return -1;
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private static void ensureStrip(Activity a) {
        if (a == null || a.getWindow() == null) return;
        View rawDecor = a.getWindow().getDecorView();
        if (!(rawDecor instanceof ViewGroup)) return;
        ViewGroup decor = (ViewGroup) rawDecor;
        if (layer != null && layer.getParent() == decor) return;
        removeLayer();
        layer = new FrameLayout(a);
        layer.setTag("ifl_story_font_layer");
        layer.setClipChildren(false);
        // the layer itself never takes touches: only the strip does
        layer.setClickable(false);
        strip = new FontStrip(a, true);
        strip.setListener(StoryFontBar::picked);
        strip.setVisibility(View.GONE);
        layer.addView(strip, new FrameLayout.LayoutParams(-1, strip.preferredHeight()));
        effects = effectRow(a);
        effects.setVisibility(View.GONE);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(effects);
        hs.setTag("ifl_effects");
        hs.setVisibility(View.GONE);
        layer.addView(hs, new FrameLayout.LayoutParams(-1, dp(a, 34)));
        decor.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        shownVersion = -1;
    }

    private static void hideStrip() {
        if (strip != null && strip.getVisibility() != View.GONE) strip.setVisibility(View.GONE);
        View hs = layer == null ? null : layer.findViewWithTag("ifl_effects");
        if (hs != null) hs.setVisibility(View.GONE);
    }

    private static void removeLayer() {
        FrameLayout l = layer;
        layer = null;
        strip = null;
        shownVersion = -1;
        if (l != null && l.getParent() instanceof ViewGroup) ((ViewGroup) l.getParent()).removeView(l);
        StoryFonts.trim();
    }

    // ---- putting the font on the text -------------------------------------------------------------

    private static void picked(final int index, final File font) {
        final EditText edit = editRef.get();
        if (edit == null || activity == null) return;
        if (strip != null && strip.getSelected() == index && active != null) {
            clear(edit);
            return;
        }
        StoryFonts.Loaded l = StoryFonts.peek(font);
        if (l == null) {
            if (StoryFonts.isBad(font)) {
                Toast.makeText(activity, font.getName(), Toast.LENGTH_SHORT).show();
                return;
            }
            StoryFonts.request(font, () -> {
                if (StoryFonts.peek(font) != null) picked(index, font);
            });
            return;
        }
        active = new StoryFonts.Span(l.typeface, font.getAbsolutePath(), effect);
        cover(edit.getText());
        edit.requestLayout();
        edit.invalidate();
        if (strip != null) strip.setSelected(index);
        Diag.note("storyfont.picked", font.getName());
        MAIN.postDelayed(() -> check(edit), 1200);
    }

    private static final int[] EFFECT_NAMES = {R.string.ifl_fx_none, R.string.ifl_fx_shadow, R.string.ifl_fx_outline, R.string.ifl_fx_glow,
            R.string.ifl_fx_neon, R.string.ifl_fx_dark_box, R.string.ifl_fx_light_box, R.string.ifl_fx_gradient, R.string.ifl_fx_3d};

    /** Text effects Instagram does not have: shadow, outline, glow, neon, boxes, gradient, 3D. */
    private static LinearLayout effectRow(Activity a) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 10), 0, dp(a, 10), 0);
        for (int i = 0; i < EFFECT_NAMES.length; i++) {
            final int fx = i;
            TextView chip = new TextView(a);
            chip.setText(venista.app.ui.Txt.s(EFFECT_NAMES[i]));
            chip.setTextColor(0xFFF2F2F5);
            chip.setTextSize(12.5f);
            chip.setSingleLine(true);
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setPadding(dp(a, 12), 0, dp(a, 12), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(a, 30));
            lp.setMarginEnd(dp(a, 6));
            lp.gravity = android.view.Gravity.CENTER_VERTICAL;
            chip.setOnClickListener(v -> pickEffect(fx));
            row.addView(chip, lp);
        }
        effects = row;
        markEffect();
        return row;
    }

    private static void markEffect() {
        LinearLayout row = effects;
        if (row == null) return;
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            float d = child.getResources().getDisplayMetrics().density;
            boolean on = i == effect;
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(d * 15);
            g.setColor(on ? 0xFFF7F7FA : 0xB8141418);
            g.setStroke(Math.max(1, Math.round(d * 0.9f)), on ? 0x40FFFFFF : 0x2EFFFFFF);
            child.setBackground(g);
            if (child instanceof TextView) {
                TextView tv = (TextView) child;
                tv.setTextColor(on ? 0xFF111114 : 0xFFF2F2F5);
                tv.setTypeface(on ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            }
        }
    }

    private static void pickEffect(int fx) {
        final EditText edit = editRef.get();
        if (edit == null) return;
        effect = fx;
        markEffect();
        android.graphics.Typeface tf = active == null ? null : active.typeface;
        String path = active == null ? "" : active.path;
        if (tf == null && fx == 0) { clear(edit); return; }
        active = new StoryFonts.Span(tf, path, fx);
        cover(edit.getText());
        edit.requestLayout();
        edit.invalidate();
        venista.app.trace.Trace.step("storyfont.effect", "effect " + fx + (tf == null ? " on Instagram's font" : " with " + new File(path).getName()));
        MAIN.postDelayed(() -> check(edit), 1200);
    }

    /** For the report: is our font still on the text a moment later, and what else is there. */
    private static void check(EditText edit) {
        try {
            Editable t = edit.getText();
            StringBuilder sb = new StringBuilder();
            for (Object o : t.getSpans(0, t.length(), Object.class)) {
                String n = o.getClass().getName();
                if (n.startsWith("android.text.Selection") || n.contains("SpanWatcher") || n.contains("ChangeWatcher")) continue;
                sb.append(n.substring(n.lastIndexOf('.') + 1)).append(' ');
            }
            Diag.note("storyfont.check", "ours=" + (t.getSpans(0, t.length(), StoryFonts.Span.class).length > 0)
                    + " active=" + (active != null) + " spans=[" + sb.toString().trim() + "]");
        } catch (Throwable ignored) { }
    }

    private static void clear(EditText edit) {
        active = null;
        if (edit == null) return;
        Editable t = edit.getText();
        if (t != null) for (StoryFonts.Span s : t.getSpans(0, t.length(), StoryFonts.Span.class)) t.removeSpan(s);
        edit.requestLayout();
        edit.invalidate();
        if (strip != null) strip.setSelected(-1);
    }

    /** Puts the chosen font over the whole text, and only once. */
    private static void cover(Editable t) {
        StoryFonts.Span want = active;
        if (want == null || t == null) return;
        StoryFonts.Span[] spans = t.getSpans(0, t.length(), StoryFonts.Span.class);
        if (spans.length == 1 && spans[0] == want && t.getSpanStart(want) == 0 && t.getSpanEnd(want) == t.length()) return;
        for (StoryFonts.Span s : spans) t.removeSpan(s);
        t.setSpan(want, 0, t.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        if (venista.app.trace.Trace.deepFast()) {
            boolean emoji = false;
            for (int i = 0; i < t.length(); ) { int cp = Character.codePointAt(t, i); if (cp >= 0x1F000 || (cp >= 0x2600 && cp <= 0x27BF)) { emoji = true; break; } i += Character.charCount(cp); }
            java.util.Set<String> other = new java.util.TreeSet<>();
            for (Object o : t.getSpans(0, t.length(), Object.class)) if (!(o instanceof StoryFonts.Span)) other.add(o.getClass().getSimpleName());
            venista.app.trace.Trace.step("storyfont.cover", "font span over " + t.length() + " chars" + (emoji ? " with emoji" : "") + ", other spans " + other);
        }
    }

    /** Keeps the font on all of the text as the user types, pastes or deletes. */
    private static void watch(EditText edit) {
        if (WATCHED.containsKey(edit)) return;
        WATCHED.put(edit, Boolean.TRUE);
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                try {
                    if (active != null && editRef.get() == edit) cover(s);
                } catch (Throwable t) {
                    Diag.fail("storyfont.watch", t);
                }
            }
        });
    }

    // ---- noticing a tap on one of Instagram's own fonts ------------------------------------------

    private static void wrapWindow(final Activity a) {
        try {
            final Window w = a.getWindow();
            if (w == null || WRAPPED.containsKey(w)) return;
            final Window.Callback orig = w.getCallback();
            if (orig == null) return;
            WRAPPED.put(w, Boolean.TRUE);
            final float[] down = new float[2];
            Window.Callback proxy = (Window.Callback) Proxy.newProxyInstance(
                    Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class},
                    new InvocationHandler() {
                        @Override public Object invoke(Object p, Method m, Object[] args) throws Throwable {
                            if (args != null && args.length == 1 && args[0] instanceof MotionEvent
                                    && "dispatchTouchEvent".equals(m.getName())) {
                                try {
                                    MotionEvent e = (MotionEvent) args[0];
                                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                                        down[0] = e.getRawX();
                                        down[1] = e.getRawY();
                                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP && active != null
                                            && strip != null && strip.getVisibility() == View.VISIBLE
                                            && Math.hypot(e.getRawX() - down[0], e.getRawY() - down[1]) < dp(a, 12)
                                            && pickerRect.contains((int) e.getRawX(), (int) e.getRawY())) {
                                        // one of Instagram's own fonts was chosen: ours steps aside
                                        MAIN.postDelayed(() -> {
                                            try {
                                                EditText edit = editRef.get();
                                                if (edit != null) clear(edit);
                                            } catch (Throwable ignored) { }
                                        }, 60);
                                    }
                                } catch (Throwable ignored) { }
                            }
                            try {
                                return m.invoke(orig, args);
                            } catch (InvocationTargetException ex) {
                                throw ex.getCause() != null ? ex.getCause() : ex;
                            }
                        }
                    });
            w.setCallback(proxy);
        } catch (Throwable t) {
            Diag.fail("storyfont.wrap", t);
        }
    }
}
