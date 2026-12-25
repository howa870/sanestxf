package venista.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import venista.app.R;
import venista.app.features.Translator;

/**
 * The text dialog used for captions, bios and comments: the whole text, selectable, so any part
 * can be copied, plus "copy all" and "translate".
 */
public final class TextActions {
    private TextActions() {}

    // One of our text dialogs is on screen. The long-press overlay checks this so that
    // long-pressing the selectable text *inside* our own dialog does not open a second one
    // (which looked like the dialog "appearing more than once").
    private static volatile boolean showing;

    public static boolean isShowing() { return showing; }

    public static void show(Activity activity, String text) {
        if (text == null || text.trim().isEmpty()) {
            Toast.makeText(activity, Txt.s(R.string.ifl_text_none), Toast.LENGTH_SHORT).show();
            return;
        }
        final String all = text.trim();
        AlertDialog d = dialog(activity)
                .setView(selectable(activity, all))
                .setPositiveButton(Txt.s(R.string.ifl_text_copy), (dd, w) -> copy(activity, all))
                .setNeutralButton(Txt.s(R.string.ifl_text_translate, Translator.NAMES[Translator.selected(activity)]),
                        (dd, w) -> translate(activity, all))
                .setNegativeButton(Txt.s(android.R.string.cancel), null)
                .create();
        track(d);
        d.show();
    }

    /** Comment-specific dialog preserving exact Arabic, emoji, and newline formatting. */
    public static void showComment(Activity activity, String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) {
            Toast.makeText(activity, Txt.s(R.string.ifl_comment_no_text), Toast.LENGTH_SHORT).show();
            return;
        }
        String copyLabel = SafsataStyle.isArabic() ? "نسخ التعليق" : "Copy comment";
        AlertDialog d = dialog(activity)
                .setTitle(copyLabel)
                .setView(selectable(activity, rawText))
                .setPositiveButton(copyLabel, (dd, w) -> copy(activity, rawText))
                .setNeutralButton(Txt.s(R.string.ifl_text_translate, Translator.NAMES[Translator.selected(activity)]),
                        (dd, w) -> translate(activity, rawText))
                .setNegativeButton(Txt.s(android.R.string.cancel), null)
                .create();
        track(d);
        d.show();
    }

    /** Keep {@link #showing} true for as long as any of our text dialogs is on screen. */
    private static void track(AlertDialog d) {
        showing = true;
        d.setOnDismissListener(x -> showing = false);
    }

    public static void copy(Context c, String text) {
        ClipboardManager clipboard = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("instagram", text));
        Toast.makeText(c, Txt.s(R.string.ifl_text_copied), Toast.LENGTH_SHORT).show();
    }

    public static void translate(Activity activity, String text) {
        Toast.makeText(activity, Txt.s(R.string.ifl_text_translating), Toast.LENGTH_SHORT).show();
        Translator.translate(activity, text, out -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            if (out == null) {
                Toast.makeText(activity, Txt.s(R.string.ifl_text_translate_failed), Toast.LENGTH_LONG).show();
                return;
            }
            AlertDialog d = dialog(activity)
                    .setView(selectable(activity, out))
                    .setPositiveButton(Txt.s(R.string.ifl_text_copy), (dd, w) -> copy(activity, out))
                    // change the target language and re-translate the same source text
                    .setNeutralButton(Translator.NAMES[Translator.selected(activity)], (dd, w) -> pickLanguage(activity, text))
                    .setNegativeButton(Txt.s(android.R.string.cancel), null)
                    .create();
            track(d);
            d.show();
        });
    }

    /** Lets the user switch the target language, then re-translates the original text. */
    private static void pickLanguage(Activity activity, String source) {
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Txt.s(R.string.ifl_text_translate, ""))
                .setItems(Translator.NAMES, (dd, which) -> {
                    Translator.select(activity, which);
                    translate(activity, source);
                })
                .show();
    }

    /** The text in a scrolling, selectable view: long-press a word and drag to choose any part. */
    private static View selectable(Activity a, String text) {
        float density = a.getResources().getDisplayMetrics().density;
        int pad = Math.round(22 * density);
        TextView t = new TextView(a);
        // links, e-mail addresses and phone numbers are highlighted and open on a tap, while the
        // text stays selectable (TextView handles taps on auto-links in selectable text itself)
        t.setAutoLinkMask(android.text.util.Linkify.WEB_URLS | android.text.util.Linkify.EMAIL_ADDRESSES
                | android.text.util.Linkify.PHONE_NUMBERS);
        t.setLinksClickable(true);
        t.setLinkTextColor(0xFF6EA8FF);
        SafsataStyle.Palette p = SafsataStyle.palette(a);
        t.setText(tagged(a, text));
        t.setTextSize(16);
        t.setTextColor(p.text);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(pad, pad, pad, Math.round(8 * density));
        t.setTextIsSelectable(true);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(t, new ViewGroup.LayoutParams(-1, -2));
        int max = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.55f);
        scroll.setLayoutParams(new ViewGroup.LayoutParams(-1, -2));
        scroll.post(() -> {
            if (scroll.getHeight() > max) {
                ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                lp.height = max;
                scroll.setLayoutParams(lp);
            }
        });
        return scroll;
    }

    private static final java.util.regex.Pattern TAG =
            java.util.regex.Pattern.compile("(?<![\\p{L}\\p{N}_#])#([\\p{L}\\p{N}_]+)");
    private static final java.util.regex.Pattern MENTION =
            java.util.regex.Pattern.compile("(?<![\\p{L}\\p{N}_@.])@([A-Za-z0-9._]{1,30})");

    /** Hashtags and @mentions coloured and tappable; they open inside Instagram. */
    private static CharSequence tagged(Activity a, String text) {
        android.text.SpannableString out = new android.text.SpannableString(text);
        mark(a, out, TAG.matcher(text), "instagram://tag?name=", 0xFF6EA8FF);
        mark(a, out, MENTION.matcher(text), "instagram://user?username=", 0xFF9B87FF);
        return out;
    }

    private static void mark(Activity a, android.text.SpannableString out, java.util.regex.Matcher m, String link, int color) {
        while (m.find()) {
            final String target = link + android.net.Uri.encode(m.group(1));
            out.setSpan(new android.text.style.ClickableSpan() {
                @Override public void onClick(View widget) {
                    try {
                        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(target));
                        i.setPackage(a.getPackageName());
                        a.startActivity(i);
                    } catch (Throwable t) {
                        copy(a, target);
                    }
                }

                @Override public void updateDrawState(android.text.TextPaint ds) {
                    ds.setColor(color);
                    ds.setUnderlineText(false);
                    ds.setFakeBoldText(true);
                }
            }, m.start(), m.end(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** The comment's own text in a comment row: the longest written text, not the name or time. */
    public static String longestText(View v) {
        String best = "";
        if (v == null || v.getVisibility() != View.VISIBLE) return best;
        if (!(v instanceof ViewGroup)) {
            String own = ViewText.firstWritten(v);
            return own;
        }
        ViewGroup g = (ViewGroup) v;
        String own = g.getChildCount() == 0 ? ViewText.firstWritten(v) : "";
        best = own;
        for (int i = 0; i < g.getChildCount(); i++) {
            String s = longestText(g.getChildAt(i));
            if (s.length() > best.length()) best = s;
        }
        return best;
    }

    private static AlertDialog.Builder dialog(Context c) {
        boolean dark = SafsataStyle.isDark(c);
        return new AlertDialog.Builder(c, dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    }
}
