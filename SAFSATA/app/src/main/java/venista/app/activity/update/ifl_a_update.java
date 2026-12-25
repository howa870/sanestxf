package venista.app.activity.update;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import venista.app.R;
import venista.app.sec.UpdateGate;
import venista.app.ui.GradientHeaderDrawable;
import venista.app.ui.SafsataStyle;

/**
 * The forced-update wall. It cannot be dismissed — back does nothing, and if it is ever left while
 * the app is still out of date the gate puts it straight back. The only way forward is to update
 * through Telegram.
 */
public class ifl_a_update extends Activity {

    @Override protected void onCreate(Bundle b) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(b);

        // if somehow launched when not blocked, step aside
        if (!UpdateGate.isBlocked()) { finish(); return; }

        boolean dark = SafsataStyle.isDark(this);
        SafsataStyle.Palette p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this, p.page, dark);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(p.page);
        root.setPadding(dp(26), dp(26), dp(26), dp(26));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(26), dp(34), dp(26), dp(30));
        card.setBackground(new GradientHeaderDrawable(dp(30)));
        card.setClipToOutline(true);

        ImageView logo = new ImageView(this);
        try { logo.setImageDrawable(getDrawable(R.mipmap.ifl_ic_launcher_round)); } catch (Throwable ignored) { }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(84), dp(84));
        lp.bottomMargin = dp(14);
        card.addView(logo, lp);

        String sTitle = UpdateGate.title();
        String sMsg = UpdateGate.message();
        card.addView(text(sTitle != null ? sTitle : getS("ifl_update_title", "تحديث مطلوب"),
                24, Color.WHITE, true, Gravity.CENTER));
        TextView msg = text(sMsg != null ? sMsg : getS("ifl_update_body",
                "نسختك من SAFSATA قديمة. حدّث التطبيق عبر قناة التلجرام للاستمرار."),
                15, 0xEEFFFFFF, false, Gravity.CENTER);
        msg.setPadding(0, dp(10), 0, dp(22));
        card.addView(msg);

        TextView btn = text(getS("ifl_update_btn", "التحديث عبر تلجرام"), 16, Color.WHITE, true, Gravity.CENTER);
        btn.setPadding(dp(24), dp(14), dp(24), dp(14));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(p.accent);
        bg.setCornerRadius(dp(26));
        btn.setBackground(bg);
        btn.setOnClickListener(v -> openTelegram());
        card.addView(btn);

        root.addView(card, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        setFinishOnTouchOutside(false);

        // On targetSdk 33+ with predictive back, an empty onBackPressed() is never called, which
        // would let the wall be swiped away. Register a platform back callback that eats the gesture
        // (highest priority) so the gate stays undismissable while the install is still blocked.
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                        () -> { /* swallow: the wall cannot be dismissed */ });
            } catch (Throwable ignored) { }
        }
    }

    private void openTelegram() {
        String url = UpdateGate.telegram();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) { }
    }

    @Override public void onBackPressed() {
        // the wall cannot be dismissed
    }

    @Override protected void onResume() {
        super.onResume();
        if (!UpdateGate.isBlocked()) finish();
    }

    private String getS(String name, String fallback) {
        try {
            int id = getResources().getIdentifier(name, "string", getPackageName());
            if (id != 0) return getString(id);
        } catch (Throwable ignored) { }
        return fallback;
    }

    private TextView text(String s, int sp, int color, boolean bold, int gravity) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(gravity);
        t.setLineSpacing(0, 1.2f);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
