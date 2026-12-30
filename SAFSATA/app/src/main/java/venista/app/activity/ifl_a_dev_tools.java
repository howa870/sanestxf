package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import venista.app.AppEnv;
import venista.app.R;
import venista.app.activity.about.ifl_a_build_info;
import venista.app.activity.about.ifl_a_patches_info;
import venista.app.activity.crash_manager.ifl_a_crash_reports;
import venista.app.managers.OverridesManager;
import venista.app.managers.OverridesManager.OverrideStore;
import venista.app.managers.PreferenceManager;
import venista.app.ui.Icons;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;
import venista.app.utils.IntegrityGuard;
import venista.app.utils.SignatureGuard;
import venista.app.utils.types.PreferenceKeys;

/**
 * SAFSATA Developer Options hub wired strictly to real, existing local project tools:
 * - MetaConfig Settings & Overrides (ifl_a_mc_browser)
 * - Experiment Editor (ifl_a_experiment_editor)
 * - Standalone Config Files Import/Export (ifl_a_config_files)
 * - Crash Reports, Usage Inspector, Build Info, Patches Info
 * - Debug Mode file path switch (PreferenceKeys.ifl_enable_debug_mode)
 * - App Restart
 *
 * Explicitly does NOT claim or provide internal Instagram employee server privileges.
 */
public class ifl_a_dev_tools extends Activity {
    private boolean dark;
    private SafsataStyle.Palette p;
    private PreferenceManager prefs;
    private OverridesManager overridesManager;

    private final ExecutorService ioExec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "InstavionDevToolsIO");
        t.setDaemon(true);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private LinearLayout content;
    private volatile boolean loadingStats = true;
    private volatile int dictConfigCount;
    private volatile String dictSource = "none";
    private volatile int ovConfigCount;
    private volatile int ovParamCount;
    private volatile long ovLastMod;
    private volatile long mapLastMod;
    private volatile String sigState = "UNKNOWN";
    private volatile String integrityState = "UNKNOWN";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(savedInstanceState);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        prefs = new PreferenceManager(this);
        overridesManager = new OverridesManager(this);
        SafsataStyle.applySystemBars(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(p.bg);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        SafsataStyle.applySystemBarInsets(content, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(28));
        sv.addView(content);
        setContentView(sv);

        render();
        loadStatsAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
            return;
        }
        overridesManager = new OverridesManager(this);
        loadStatsAsync();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        ioExec.shutdownNow();
        super.onDestroy();
    }

    private boolean isAlive() {
        return !isFinishing() && (Build.VERSION.SDK_INT < 17 || !isDestroyed());
    }

    private void runOnUiIfAlive(Runnable r) {
        mainHandler.post(() -> {
            if (isAlive()) r.run();
        });
    }

    private void loadStatsAsync() {
        loadingStats = true;
        runOnUiIfAlive(this::render);
        ioExec.execute(() -> {
            OverridesManager mgr = new OverridesManager(getApplicationContext());
            JSONArray rawMap = mgr.readEffectiveMappingArray();
            int dCount = rawMap != null ? rawMap.length() : 0;
            String dSrc = mgr.getEffectiveMappingSource();
            long mTs = mgr.getMappingLastModified();

            OverrideStore st = mgr.loadOverrideStore();
            long oTs = mgr.getOverrideLastModified();

            String sState = "UNKNOWN";
            String iState = "UNKNOWN";
            try { sState = String.valueOf(SignatureGuard.verifyState(getApplicationContext())); } catch (Throwable ignored) { }
            try { iState = String.valueOf(IntegrityGuard.getState()); } catch (Throwable ignored) { }

            overridesManager = mgr;
            dictConfigCount = dCount;
            dictSource = dSrc;
            mapLastMod = mTs;
            ovConfigCount = st.getConfigCount();
            ovParamCount = st.getTotalParamCount();
            ovLastMod = oTs;
            sigState = sState;
            integrityState = iState;
            loadingStats = false;
            runOnUiIfAlive(this::render);
        });
    }

    private void render() {
        boolean ar = isArabic();
        content.removeAllViews();

        content.addView(SafsataStyle.header(this,
                ar ? "خيارات المطوّر (SAFSATA)" : "Developer Options",
                ar ? "أدوات حقيقية لإدارة MetaConfig والتجارب والتشخيص داخل المشروع."
                        : "Real local tools for MetaConfig, experiments, and diagnostics.",
                dark));

        // 1. Honest scope notice
        LinearLayout notice = SafsataStyle.card(this, dark);
        notice.setPadding(dp(14), dp(12), dp(14), dp(12));
        notice.addView(SafsataStyle.text(this,
                ar ? "نطاق الأدوات الفعلي" : "Scope Notice",
                12.5f, p.accent, true));
        TextView noteBody = SafsataStyle.text(this,
                ar ? "هذا القسم مرتبط فقط بوظائف SAFSATA الحقيقية الموجودة في المشروع (إدارة قاموس الأسماء، تعديل mc_overrides.json، الاستيراد/التصدير، والتشخيص). لا يمنح صلاحيات موظف إنستغرام الداخلية أو صلاحيات خادم Meta."
                        : "This hub connects strictly to real SAFSATA features (dictionary browser, mc_overrides.json editor, import/export, and diagnostics). It does not grant internal Instagram employee or Meta server privileges.",
                11.5f, p.sub, false);
        LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nbLp.topMargin = dp(4);
        notice.addView(noteBody, nbLp);
        addSpaced(notice, 10);

        // 2. MetaConfig & Experiments Tools Card
        LinearLayout mcCard = SafsataStyle.card(this, dark);
        mcCard.setPadding(dp(14), dp(10), dp(14), dp(10));
        mcCard.addView(SafsataStyle.sectionLabel(this,
                ar ? "METACONFIG والتجارب" : "METACONFIG & EXPERIMENTS", dark));

        String mcDesc = loadingStats
                ? (ar ? "جارٍ قراءة القاموس..." : "Loading dictionary...")
                : (ar ? (dictConfigCount + " إعداد · " + ovConfigCount + " مجموعة معدّلة · المصدر: " + sourceLabel(dictSource, true))
                        : (dictConfigCount + " configs · " + ovConfigCount + " modified · Source: " + sourceLabel(dictSource, false)));
        mcCard.addView(actionRow(
                Icons.of(this, R.string.ifl_mc_title),
                ar ? "إعدادات MetaConfig والتعديلات" : "MetaConfig Settings & Overrides",
                mcDesc,
                () -> startActivity(new Intent(this, ifl_a_mc_browser.class))));

        mcCard.addView(SafsataStyle.divider(this, dark, 10));

        String expDesc = loadingStats
                ? (ar ? "جارٍ تحميل التجارب..." : "Loading overrides...")
                : (ar ? ("تعديل سريع للتجارب داخل mc_overrides.json (" + ovParamCount + " معامل نشط)")
                        : ("Quick edit experiments in mc_overrides.json (" + ovParamCount + " active params)"));
        mcCard.addView(actionRow(
                Icons.defaultTile(),
                ar ? "محرر التجارب (Experiment Editor)" : "Experiment Editor",
                expDesc,
                () -> startActivity(new Intent(this, ifl_a_experiment_editor.class))));

        mcCard.addView(SafsataStyle.divider(this, dark, 10));

        mcCard.addView(actionRow(
                Icons.download(),
                ar ? "استيراد وتصدير ملفات الإعدادات (JSON)" : "Import & Export Config Files (JSON)",
                ar ? "إدارة ملفَي mc_overrides.json و id_name_mapping.json مع النسخ الاحتياطي"
                        : "Manage mc_overrides.json & id_name_mapping.json with backups",
                () -> startActivity(new Intent(this, ifl_a_config_files.class))));
        addSpaced(mcCard, 12);

        // 3. Diagnostics & System Info Card
        LinearLayout diagCard = SafsataStyle.card(this, dark);
        diagCard.setPadding(dp(14), dp(10), dp(14), dp(10));
        diagCard.addView(SafsataStyle.sectionLabel(this,
                ar ? "التشخيص ومعلومات النظام" : "DIAGNOSTICS & SYSTEM INFO", dark));

        diagCard.addView(actionRow(
                Icons.of(this, R.string.ifl_diag_tile),
                ar ? "تقارير الأعطال (Crash Reports)" : "Crash Reports",
                ar ? "عرض وحذف سجلات الأعطال المحلية" : "View and manage local crash logs",
                () -> startActivity(new Intent(this, ifl_a_crash_reports.class))));

        diagCard.addView(SafsataStyle.divider(this, dark, 10));

        diagCard.addView(actionRow(
                Icons.of(this, R.string.ifl_usage_title),
                ar ? "إحصائيات الاستخدام" : "Usage Inspector",
                ar ? "متابعة وقت الاستخدام اليومي والأسبوعي" : "Daily and weekly usage charts",
                () -> startActivity(new Intent(this, ifl_a_usage.class))));

        diagCard.addView(SafsataStyle.divider(this, dark, 10));

        diagCard.addView(actionRow(
                Icons.of(this, R.string.ifl_about_title),
                ar ? "معلومات البناء (Build Info)" : "Build Info",
                ar ? "معرّف البناء، إصدار الباتشر، ونوع التثبيت" : "Generation ID, patcher version & install type",
                () -> startActivity(new Intent(this, ifl_a_build_info.class))));

        diagCard.addView(SafsataStyle.divider(this, dark, 10));

        diagCard.addView(actionRow(
                Icons.defaultTile(),
                ar ? "الباتشات المطبّقة (Applied Patches)" : "Applied Patches Info",
                ar ? "عرض الباتشات الفعلية المدمجة في هذه النسخة" : "Inspect patches actually bundled in this build",
                () -> startActivity(new Intent(this, ifl_a_patches_info.class))));
        addSpaced(diagCard, 12);

        // 4. Paths & Debug Mode Path Switch
        LinearLayout envCard = SafsataStyle.card(this, dark);
        envCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        envCard.addView(SafsataStyle.sectionLabel(this,
                ar ? "المسارات وبيئة التشغيل" : "PATHS & RUNTIME", dark));

        File ovFile = overridesManager.getOverrideFile();
        File mpFile = overridesManager.getMappingFile();
        infoRow(envCard, "Instagram / SAFSATA",
                (safeVer(AppEnv.IG_VERSION) + "  ·  " + safeVer(AppEnv.IFL_VERSION)).trim());
        infoRow(envCard, "Overrides Path", ovFile != null ? ovFile.getAbsolutePath() : "files/mobileconfig/mc_overrides.json");
        infoRow(envCard, "Mapping Path", mpFile != null ? mpFile.getAbsolutePath() : "files/mobileconfig/id_name_mapping.json");
        infoRow(envCard, ar ? "آخر تحديث للملفات" : "Last Updated",
                (ar ? "القاموس: " : "Dict: ") + formatDate(mapLastMod, ar)
                        + "  ·  " + (ar ? "التعديلات: " : "Overrides: ") + formatDate(ovLastMod, ar));
        infoRow(envCard, ar ? "حالة الحماية" : "Guards",
                "Sig: " + sigState + "  ·  Integrity: " + integrityState);

        envCard.addView(SafsataStyle.divider(this, dark, 0));

        boolean dbgOn = prefs.getPreferenceBoolean(PreferenceKeys.ifl_enable_debug_mode, false);
        LinearLayout dbgRow = new LinearLayout(this);
        dbgRow.setOrientation(LinearLayout.HORIZONTAL);
        dbgRow.setGravity(Gravity.CENTER_VERTICAL);
        dbgRow.setPadding(0, dp(10), 0, dp(4));

        LinearLayout dbgText = new LinearLayout(this);
        dbgText.setOrientation(LinearLayout.VERTICAL);
        dbgText.addView(SafsataStyle.text(this,
                ar ? "مسار التصحيح الخارجي (Debug Path)" : "External Debug File Path",
                13.5f, p.text, true));
        dbgText.addView(SafsataStyle.text(this,
                ar ? "ينقل OverridesManager إلى venista_files بدلاً من mobileconfig (صفحة الاستيراد/التصدير تبقى على mobileconfig)."
                        : "Switches OverridesManager to venista_files instead of files/mobileconfig.",
                11f, p.sub, false));
        dbgRow.addView(dbgText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(this);
        sw.setChecked(dbgOn);
        sw.setClickable(false);
        sw.setFocusable(false);
        dbgRow.addView(sw);
        dbgRow.setOnClickListener(v -> toggleDebugMode(!dbgOn));
        envCard.addView(dbgRow);

        TextView btnRestart = SafsataStyle.secondaryButton(this, Txt.s(R.string.ifl_mc_restart), dark,
                v -> confirmRestart());
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rsLp.topMargin = dp(10);
        envCard.addView(btnRestart, rsLp);
        addSpaced(envCard, 12);

        // 5. Honest list of unavailable / excluded capabilities
        LinearLayout missingCard = SafsataStyle.card(this, dark);
        missingCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        missingCard.addView(SafsataStyle.text(this,
                ar ? "وظائف غير مفعّلة (بدون أزرار وهمية)" : "Not Implemented (No Fake Buttons)",
                13f, p.text, true));
        TextView missTxt = SafsataStyle.text(this,
                ar ? "• قائمة موظف إنستغرام الأصلية غير مفعّلة وتتطلب صلاحيات خادم/بايتكود.\n"
                        + "• باتشات فتح وضع المطوّر الأصلي (RageShake) مستبعدة بقواعد المشروع الحالية.\n"
                        + "• أسماء 1 مجموعة و2 معامل فقط لا تزال غير متوفرة في القاموس الرسمي (تُعرض بالمعرّف الأصلي)."
                        : "• Native Instagram employee menu is not enabled (requires server/bytecode hooks).\n"
                        + "• Native Instagram developer-unlock / RageShake patches remain excluded per project policy.\n"
                        + "• 1 config and 2 params remain unnamed placeholders in the upstream dictionary (raw IDs preserved).",
                11.5f, p.sub, false);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtLp.topMargin = dp(6);
        missingCard.addView(missTxt, mtLp);
        addSpaced(missingCard, 12);
    }

    private void toggleDebugMode(final boolean enable) {
        boolean ar = isArabic();
        SafsataStyle.confirm(this,
                enable ? (ar ? "تفعيل مسار التصحيح الخارجي؟" : "Enable debug file path?")
                        : (ar ? "العودة للمسار الافتراضي؟" : "Switch back to default path?"),
                enable ? (ar ? "سيقرأ OverridesManager من external/venista_files/ بدلاً من files/mobileconfig/."
                                : "OverridesManager will read from external/venista_files/ instead of files/mobileconfig/.")
                        : (ar ? "سيعود OverridesManager إلى المسار القياسي files/mobileconfig/."
                                : "OverridesManager will return to files/mobileconfig/."),
                ar ? "تطبيق" : "Apply",
                false,
                () -> {
                    prefs.setPreferenceBoolean(PreferenceKeys.ifl_enable_debug_mode, enable);
                    overridesManager = new OverridesManager(this);
                    Toast.makeText(this, ar ? "تم تحديث المسار" : "Path updated", Toast.LENGTH_SHORT).show();
                    loadStatsAsync();
                });
    }

    private View actionRow(android.graphics.drawable.Drawable iconDrawable, String title, String desc, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));
        row.setBackground(SafsataStyle.ripple(this, null, SafsataStyle.R_BTN_SM, dark));
        SafsataStyle.applyPressScale(row);

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(iconDrawable != null ? iconDrawable : Icons.defaultTile());
        row.addView(iv, new LinearLayout.LayoutParams(dp(34), dp(34)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(12));
        tlp.setMarginEnd(dp(8));
        row.addView(texts, tlp);

        TextView t = SafsataStyle.text(this, title, 13.5f, p.text, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);

        if (desc != null && !desc.isEmpty()) {
            TextView d = SafsataStyle.text(this, desc, 11.5f, p.sub, false);
            d.setMaxLines(2);
            d.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(2);
            texts.addView(d, dlp);
        }

        ImageView chev = new ImageView(this);
        chev.setImageDrawable(Icons.chevron(SafsataStyle.isRtl(this), p.sub));
        row.addView(chev, new LinearLayout.LayoutParams(dp(16), dp(16)));

        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private void infoRow(LinearLayout parent, String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(6), 0, dp(4));
        r.addView(SafsataStyle.text(this, label, 11f, p.sub, false));
        TextView v = SafsataStyle.text(this, value == null ? "-" : value, 11.5f, p.text, true);
        v.setTextDirection(View.TEXT_DIRECTION_LTR);
        v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        r.addView(v);
        parent.addView(r);
    }

    private void addSpaced(View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        content.addView(v, lp);
    }

    private void confirmRestart() {
        SafsataStyle.confirm(this,
                Txt.s(R.string.ifl_mc_restart),
                Txt.s(R.string.ifl_mc_restart_q),
                Txt.s(R.string.ifl_mc_restart),
                false,
                () -> {
                    Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(i);
                    }
                    finishAffinity();
                    android.os.Process.killProcess(android.os.Process.myPid());
                });
    }

    private String safeVer(String v) {
        if (v == null || v.trim().isEmpty() || v.contains("_igver_") || v.contains("_iflver_")) {
            return "-";
        }
        return v.trim();
    }

    private String sourceLabel(String src, boolean ar) {
        if ("local".equals(src)) return ar ? "ملف محلي" : "Local";
        if ("debug_local".equals(src)) return ar ? "مسار تصحيح" : "Debug Local";
        if ("bundled".equals(src)) return ar ? "مدمج" : "Bundled";
        return ar ? "غير متوفر" : "None";
    }

    private String formatDate(long ts, boolean ar) {
        if (ts <= 0L) return ar ? "غير محفوظ" : "n/a";
        return new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(new Date(ts));
    }

    private boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
