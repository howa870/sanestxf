package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import venista.app.R;
import venista.app.diag.Diag;

/**
 * A plain, dismissible once-only welcome shown the first time the home feed is reached after
 * signing in, styled like an iOS alert: a rounded card, centered title and message, a hairline
 * divider and a two-action bottom row. Nothing stops the person closing or never seeing it again.
 */
public final class WelcomeDialog {
    private static final String PREFS = "ifl_welcome";
    private static final String KEY = "shown";
    private static final String CHANNEL = "llllllz0";

    private WelcomeDialog() {}

    public static void start(Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a.getClass().getName().startsWith("venista.")) return;
                maybeShow(a);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    private static void maybeShow(Activity activity) {
        try {
            SharedPreferences prefs = activity.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (prefs.getBoolean(KEY, false)) return;
            // the home feed's tab bar or logo is the clearest sign sign-in has finished
            int feedTab = activity.getResources().getIdentifier("feed_tab", "id", activity.getPackageName());
            int logo = activity.getResources().getIdentifier("title_logo", "id", activity.getPackageName());
            View root = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (root == null) return;
            View home = feedTab != 0 ? root.findViewById(feedTab) : null;
            if (home == null && logo != 0) home = root.findViewById(logo);
            if (home == null || !home.isShown()) return;
            prefs.edit().putBoolean(KEY, true).apply();
            show(activity);
            Diag.note("welcome.shown", "ok");
        } catch (Throwable t) {
            Diag.fail("welcome.error", t);
        }
    }

    private static void show(Activity activity) {
        boolean dark = (activity.getResources().getConfiguration().uiMode & 0x30) == 0x20;
        int cardBg = dark ? 0xFF1C1C1E : 0xFFF2F2F7;
        int text = dark ? 0xFFFFFFFF : 0xFF000000;
        int sub = dark ? 0xFFEBEBF5 : 0xFF3C3C43;
        int accent = 0xFF0A84FF;
        int divider = dark ? 0x30FFFFFF : 0x30000000;

        Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar_MinWidth);
        if (dialog.getWindow() != null) dialog.getWindow().requestFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(cardBg);
        shape.setCornerRadius(dp(activity, 14));
        card.setBackground(shape);

        TextView title = new TextView(activity);
        title.setText(Txt.s(R.string.ifl_welcome_title));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setTextSize(17);
        title.setTextColor(text);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(activity, 20), dp(activity, 20), dp(activity, 20), dp(activity, 6));
        card.addView(title);

        TextView message = new TextView(activity);
        message.setText(linked(activity, sub, accent));
        message.setMovementMethod(LinkMovementMethod.getInstance());
        message.setTextSize(13);
        message.setGravity(Gravity.CENTER);
        message.setPadding(dp(activity, 20), 0, dp(activity, 20), dp(activity, 20));
        card.addView(message);

        View hr = new View(activity);
        hr.setBackgroundColor(divider);
        card.addView(hr, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 1) / 2)));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView open = button(activity, R.string.ifl_welcome_open, accent, false);
        open.setOnClickListener(v -> {
            openChannel(activity);
            dialog.dismiss();
        });

        View vr = new View(activity);
        vr.setBackgroundColor(divider);

        TextView close = button(activity, R.string.ifl_welcome_close, text, true);
        close.setOnClickListener(v -> dialog.dismiss());

        row.addView(close, new LinearLayout.LayoutParams(0, dp(activity, 44), 1f));
        row.addView(vr, new LinearLayout.LayoutParams(Math.max(1, dp(activity, 1) / 2), LinearLayout.LayoutParams.MATCH_PARENT));
        row.addView(open, new LinearLayout.LayoutParams(0, dp(activity, 44), 1f));
        card.addView(row);

        dialog.setContentView(card);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(null);
            int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.78f);
            dialog.getWindow().setLayout(Math.min(width, dp(activity, 300)), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        try {
            dialog.show();
        } catch (Throwable ignored) { }
    }

    private static TextView button(Activity activity, int label, int color, boolean bold) {
        TextView b = new TextView(activity);
        b.setText(Txt.s(label));
        b.setTextColor(color);
        b.setTextSize(16);
        if (bold) b.setTypeface(b.getTypeface(), Typeface.NORMAL);
        else b.setTypeface(b.getTypeface(), Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private static Spannable linked(Activity activity, int sub, int accent) {
        String message = Txt.s(R.string.ifl_welcome_message, "@" + CHANNEL);
        SpannableString s = new SpannableString(message);
        s.setSpan(new ForegroundColorSpan(sub), 0, message.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        int at = message.indexOf('@' + CHANNEL);
        if (at >= 0) {
            int end = at + CHANNEL.length() + 1;
            s.setSpan(new ForegroundColorSpan(accent), at, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new StyleSpan(Typeface.BOLD), at, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new android.text.style.ClickableSpan() {
                @Override public void onClick(View widget) { openChannel(activity); }
                @Override public void updateDrawState(android.text.TextPaint ds) {
                    ds.setColor(accent);
                    ds.setUnderlineText(false);
                }
            }, at, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private static void openChannel(Activity activity) {
        try {
            Intent tg = new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=" + CHANNEL));
            if (tg.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(tg);
                return;
            }
        } catch (Throwable ignored) { }
        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(venista.app.sec.Vt.g(6) + CHANNEL)));
    }

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }
}
