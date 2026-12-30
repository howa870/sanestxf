/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import venista.app.AppEnv;
import venista.app.R;
import venista.app.activity.ifl_a_metaconfig;
import venista.app.features.Features;
import venista.app.utils.localization.LocalizationUtils;
import venista.app.utils.localization.LocalizedStringGetter;

import java.util.Locale;

public class AppHomeSheet {

    private Activity act;
    private Dialog sheetDialog = null;
    private int sheetThemeMode;
    private Locale iflLocale;

    public AppHomeSheet(Activity act) {
        this.act = act;
        this.sheetThemeMode = GeneralFn.getUiMode(act);
        this.iflLocale = LocalizationUtils.getIflLocale(act);
    }

    public void buildAndShowDialog() {
        try {
            buildSheet();
            sheetDialog.show();
        } catch (Exception e) {
            Toast.makeText(act, "An error occurred while building / showing dialog", Toast.LENGTH_SHORT).show();
        }
    }

    private void buildSheet() {
        boolean dark = venista.app.ui.SafsataStyle.isDark(act);
        Dialog dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(20));
        root.setBackground(venista.app.ui.SafsataStyle.sheetBg(act, dark));
        root.addView(venista.app.ui.SafsataStyle.dialogHandle(act, dark));
        root.addView(buildSheetContent(dark));

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            window.setGravity(Gravity.BOTTOM);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setWindowAnimations(android.R.style.Animation_InputMethod);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = dark ? 0.55f : 0.35f;
            window.setAttributes(lp);
        }
        this.sheetDialog = dialog;
    }

    private LinearLayout buildSheetContent(boolean dark) {
        venista.app.ui.SafsataStyle.Palette p = venista.app.ui.SafsataStyle.palette(dark);
        int mainText = p.text;
        int subText = p.sub;

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), dp(4), dp(4), dp(14));
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        ImageView icon = new ImageView(act);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        icon.setLayoutParams(iconLp);
        icon.setImageResource(R.drawable.ifl_venista);
        icon.setColorFilter(p.accent);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);

        View space = new View(act);
        space.setLayoutParams(new LinearLayout.LayoutParams(dp(12), 1));

        LinearLayout textBox = new LinearLayout(act);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = venista.app.ui.SafsataStyle.text(act,
                sheetLabel("ifl_d5_01", "القائمة السريعة لـ INSTAVION", "INSTAVION Quick-menu"),
                18f, mainText, true);
        title.setTypeface(venista.app.ui.SafsataStyle.typeface(true), Typeface.BOLD);

        textBox.addView(title);
        String iflVer = AppEnv.IFL_VERSION == null ? "" : AppEnv.IFL_VERSION.trim();
        String igVer = AppEnv.IG_VERSION == null ? "" : AppEnv.IG_VERSION.trim();
        boolean validIfl = !iflVer.isEmpty() && !iflVer.contains("_iflver_")
                && !"NOT_PROD_MODE".equalsIgnoreCase(iflVer);
        boolean validIg = !igVer.isEmpty() && !igVer.contains("_igver_");
        if (validIfl) {
            String line = validIg ? ("v" + iflVer + "  •  Instagram v" + igVer) : ("v" + iflVer);
            TextView sub = venista.app.ui.SafsataStyle.text(act, line, 12f, subText, false);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2);
            textBox.addView(sub, subLp);
        }
        header.addView(icon);
        header.addView(space);
        header.addView(textBox);
        root.addView(header);

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(venista.app.ui.SafsataStyle.roundedBg(
                p.surface,
                venista.app.ui.SafsataStyle.dpF(act, venista.app.ui.SafsataStyle.R_CARD),
                p.stroke,
                venista.app.ui.SafsataStyle.strokePx(act)));
        card.setClipToOutline(true);

        card.addView(menuItem(dark, R.drawable.ifl_menu,
                sheetLabel("ifl_d5_03", "فتح قائمة INSTAVION", "Open INSTAVION Menu"),
                mainText, p.accent, v -> {
                    dismissSheetDialog();
                    AppInit.startVenista(act);
                }));
        if (Features.get(act, Features.EMPLOYEE)) {
            card.addView(venista.app.ui.SafsataStyle.divider(act, dark, 14));
            card.addView(menuItem(dark, R.drawable.ifl_metaoverrides,
                    sheetLabel("ifl_d5_04", "خيارات المطوّر (MobileConfig)", "Developer Options (MobileConfig)"),
                    mainText, p.accent, v -> openDeveloperOptions()));
            card.addView(venista.app.ui.SafsataStyle.divider(act, dark, 14));
            card.addView(menuItem(dark, R.drawable.ifl_developer,
                    isArabic() ? "إدارة MetaConfig والـ Mapping" : "MetaConfig & Mapping Tools",
                    mainText, p.sub, v -> openMetaConfig()));
        }
        card.addView(venista.app.ui.SafsataStyle.divider(act, dark, 14));
        card.addView(menuItem(dark, R.drawable.ifl_community_icon,
                sheetLabel("ifl_d5_05", "الانضمام لمجتمع INSTAVION", "Join INSTAVION Community"),
                mainText, p.sub, v -> GeneralFn.openInWebBrowser(act, venista.app.sec.Vt.g(0))));
        card.addView(venista.app.ui.SafsataStyle.divider(act, dark, 14));
        card.addView(menuItem(dark, R.drawable.ifl_sheet_reload,
                sheetLabel("ifl_d5_06", "إعادة تشغيل Instagram", "Restart Instagram"),
                mainText, p.sub, v -> restartInstagram()));

        root.addView(card);
        return root;
    }

    public void restartInstagram() {
        Intent intent = act.getPackageManager().getLaunchIntentForPackage(act.getPackageName());
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK);

        act.startActivity(intent);
        Runtime.getRuntime().exit(0);
    }

    public void dismissSheetDialog() {
        if (sheetDialog != null && sheetDialog.isShowing()) sheetDialog.dismiss();
    }

    public void openDeveloperOptions() {
        /* Replaced at patch time by ChangeHomeLongClick when FragmentNavigator & QuickExperimentCategoriesFragment match. */
        dismissSheetDialog();
        if (act != null) {
            String msg = isArabic()
                    ? "مشغّل خيارات المطوّر الأصلية غير مربوط في هذا البناء بعد. أعد البناء مع باتش unlock_developer_options."
                    : "Native Developer Options launcher is not wired in this build yet. Rebuild with unlock_developer_options.";
            Toast.makeText(act, msg, Toast.LENGTH_LONG).show();
        }
    }

    public void openMetaConfig() {
        try {
            dismissSheetDialog();
            if (act == null) return;
            Intent intent = new Intent(act, ifl_a_metaconfig.class);
            act.startActivity(intent);
        } catch (Throwable ignored) { }
    }

    public void onDeveloperOptionsError(Throwable error) {
        dismissSheetDialog();
        if (act == null) return;
        String msg;
        if (error == null) {
            msg = isArabic()
                    ? "الجلسة غير جاهزة لفتح MobileConfig. اضغط مطوّلاً على زر الرئيسية داخل Instagram أولاً."
                    : "Instagram main session is not bound yet. Long-press Home inside Instagram first.";
        } else {
            msg = (isArabic() ? "تعذّر فتح خيارات المطوّر الأصلية: " : "Failed to open native Developer Options: ")
                    + error.getClass().getSimpleName();
        }
        Toast.makeText(act, msg, Toast.LENGTH_LONG).show();
    }

    private boolean isArabic() {
        if (iflLocale != null && "ar".equals(iflLocale.getLanguage())) return true;
        try {
            return "ar".equals(Locale.getDefault().getLanguage());
        } catch (Throwable t) {
            return false;
        }
    }

    private String sheetLabel(String key, String arFallback, String enFallback, Object... params) {
        boolean ar = isArabic();
        String localized = LocalizedStringGetter.getDialogLocalizedString(act, iflLocale, key, params);
        if (localized == null || localized.trim().isEmpty()) {
            return ar ? arFallback : enFallback;
        }
        if (ar && isPureAscii(localized)) {
            return arFallback;
        }
        return localized;
    }

    private static boolean isPureAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 127) return false;
        }
        return true;
    }

    private View menuItem(boolean dark, int iconRes, String text, int textColor, int iconColor, View.OnClickListener onClickListener) {
        LinearLayout item = new LinearLayout(act);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(14), dp(13), dp(14), dp(13));
        item.setClickable(true);
        item.setFocusable(true);
        item.setBackground(venista.app.ui.SafsataStyle.ripple(act, new ColorDrawable(Color.TRANSPARENT), 0, dark));
        item.setOnClickListener(onClickListener);

        ImageView icon = new ImageView(act);
        icon.setImageResource(iconRes);
        icon.setColorFilter(iconColor);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));

        View spacer = new View(act);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(dp(12), 1));

        TextView tv = venista.app.ui.SafsataStyle.text(act, text, 14.5f, textColor, true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        item.addView(icon);
        item.addView(spacer);
        item.addView(tv);
        return item;
    }

    private static int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                v,
                Resources.getSystem().getDisplayMetrics()
        );
    }
}
