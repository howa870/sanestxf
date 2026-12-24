package venista.app.activity;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import venista.app.ui.SafsataStyle;
import venista.app.ui.SafsataThemes;

/**
 * SAFSATA ULTRA LUXURY — Appearance screen (SAFSATA UIs only).
 *
 * Strictly offers three calm options: Auto (synced with Instagram/system night mode),
 * Light, and Dark. Never changes Instagram's native UI or UiModeManager.
 */
public class ifl_a_look extends Activity {
    public static final String PREFS = "ifl_look", THEME = "theme";

    private boolean dark;
    private boolean ar;
    private SafsataStyle.Palette p;
    private String selectedMode;

    private static final class OptionRef {
        final String mode;
        LinearLayout row;
        FrameLayout radio;
        View dot;
        TextView title;
        TextView sub;
        TextView badge;

        OptionRef(String mode) {
            this.mode = mode;
        }
    }

    private OptionRef[] options;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);
        buildUi();
    }

    private void buildUi() {
        dark = SafsataStyle.isDark(this);
        ar = SafsataStyle.isArabic();
        p = SafsataStyle.palette(dark);
        selectedMode = SafsataStyle.getMode(this);
        SafsataStyle.applySystemBars(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(p.bg);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(SafsataStyle.PAD_SCREEN);
        SafsataStyle.applySystemBarInsets(root, pad, dp(12), dp(28));

        // Unified header
        root.addView(SafsataStyle.header(
                this,
                ar ? "مظهر SAFSATA" : "SAFSATA Appearance",
                ar ? "تحكم هادئ في واجهات SAFSATA فقط" : "Calm control for SAFSATA UIs only",
                dark));

        // Mini preview card showing how SAFSATA cards look in the resolved mode
        root.addView(buildPreviewCard());

        // Section: Display Mode (3 options only)
        LinearLayout secTitleWrap = new LinearLayout(this);
        secTitleWrap.setOrientation(LinearLayout.VERTICAL);
        secTitleWrap.setPadding(0, dp(18), 0, 0);
        secTitleWrap.addView(SafsataStyle.sectionLabel(
                this, ar ? "وضع العرض" : "DISPLAY MODE", dark));
        root.addView(secTitleWrap);

        LinearLayout modeCard = SafsataStyle.card(this, dark);
        boolean sysDark = SafsataStyle.isSystemDark(this);
        String sysLabel = sysDark
                ? (ar ? "الوضع الحالي للنظام: ليلي" : "Current system mode: Dark")
                : (ar ? "الوضع الحالي للنظام: نهاري" : "Current system mode: Light");

        String[][] defs = new String[][]{
                {
                        SafsataStyle.MODE_AUTO,
                        ar ? "تلقائي (موصى به)" : "Auto (Recommended)",
                        (ar ? "يتزامن مع وضع Instagram والنظام • " : "Syncs with Instagram & system • ") + sysLabel,
                        ar ? "تزامن" : "Sync"
                },
                {
                        SafsataStyle.MODE_LIGHT,
                        ar ? "نهاري" : "Light",
                        ar ? "سمة نهارية هادئة لواجهات SAFSATA فقط" : "Calm light look for SAFSATA UIs only",
                        null
                },
                {
                        SafsataStyle.MODE_DARK,
                        ar ? "ليلي" : "Dark",
                        ar ? "سمة ليلية فاخرة لواجهات SAFSATA فقط" : "Luxury dark look for SAFSATA UIs only",
                        null
                }
        };

        options = new OptionRef[defs.length];
        for (int i = 0; i < defs.length; i++) {
            if (i > 0) modeCard.addView(SafsataStyle.divider(this, dark, 16));
            OptionRef ref = buildOptionRow(defs[i][0], defs[i][1], defs[i][2], defs[i][3]);
            options[i] = ref;
            modeCard.addView(ref.row);
        }
        root.addView(modeCard);

        // Info card clearly explaining SAFSATA-only scope
        root.addView(buildScopeNoteCard(), topMargin(14));

        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        refreshSelection();
    }

    private View buildPreviewCard() {
        LinearLayout card = SafsataStyle.card(this, dark);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        // Accent icon chip
        FrameLayout chip = new FrameLayout(this);
        chip.setBackground(SafsataStyle.roundedBg(p.accentSoft, dpF(10), 0, 0));
        TextView letter = SafsataStyle.text(this, "S", 16f, p.accent, true);
        letter.setGravity(Gravity.CENTER);
        letter.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        chip.addView(letter, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(36), dp(36));
        clp.setMarginEnd(dp(12));
        top.addView(chip, clp);

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.VERTICAL);
        cols.addView(SafsataStyle.text(this, "SAFSATA ULTRA LUXURY", 13.5f, p.text, true));
        TextView sub = SafsataStyle.text(
                this,
                dark
                        ? (ar ? "الوضع الليلي مفعّل حالياً" : "Currently displaying Dark mode")
                        : (ar ? "الوضع النهاري مفعّل حالياً" : "Currently displaying Light mode"),
                11.5f, p.sub, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        cols.addView(sub, slp);
        top.addView(cols, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Active mode badge
        TextView pill = SafsataStyle.text(this, SafsataStyle.modeLabel(this), 11f, p.accent, true);
        pill.setPadding(dp(10), dp(5), dp(10), dp(5));
        pill.setBackground(SafsataStyle.roundedBg(p.accentSoft, dpF(10), 0, 0));
        top.addView(pill);

        card.addView(top);

        // Two calm preview bars representing light/dark dual identity
        LinearLayout bars = new LinearLayout(this);
        bars.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        blp.topMargin = dp(12);

        View bar1 = new View(this);
        bar1.setBackground(SafsataStyle.roundedBg(p.surface, dpF(5), p.stroke, SafsataStyle.hairlinePx(this)));
        bars.addView(bar1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f));

        View gap = new View(this);
        bars.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));

        View bar2 = new View(this);
        bar2.setBackground(SafsataStyle.roundedBg(p.accent, dpF(5), 0, 0));
        bars.addView(bar2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.5f));

        card.addView(bars, blp);
        return card;
    }

    private OptionRef buildOptionRow(String mode, String titleText, String subText, String badgeText) {
        OptionRef ref = new OptionRef(mode);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(15), dp(16), dp(15));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(SafsataStyle.ripple(this, SafsataStyle.roundedBg(Color.TRANSPARENT, 0, 0, 0), 0, dark));

        // Radio indicator (22dp circle)
        FrameLayout radio = new FrameLayout(this);
        View dot = new View(this);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dp(10), dp(10), Gravity.CENTER);
        radio.addView(dot, dlp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(22), dp(22));
        rlp.setMarginEnd(dp(14));
        row.addView(radio, rlp);

        // Text column
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = SafsataStyle.text(this, titleText, 14.5f, p.text, true);
        titleRow.addView(title);

        TextView badge = null;
        if (badgeText != null) {
            badge = SafsataStyle.text(this, badgeText, 10.5f, p.accent, true);
            badge.setPadding(dp(8), dp(2), dp(8), dp(2));
            badge.setBackground(SafsataStyle.roundedBg(p.accentSoft, dpF(8), 0, 0));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMarginStart(dp(8));
            titleRow.addView(badge, blp);
        }
        texts.addView(titleRow);

        TextView sub = SafsataStyle.text(this, subText, 12f, p.sub, false);
        sub.setLineSpacing(0f, 1.2f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(3);
        texts.addView(sub, slp);

        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(v -> {
            if (mode.equals(selectedMode)) return;
            SafsataStyle.applyTapFeedback(v);
            selectedMode = mode;
            SafsataThemes.apply(this, mode);
            String msg = ar
                    ? ("تم تفعيل الوضع: " + SafsataStyle.modeLabel(this))
                    : ("Mode set to " + SafsataStyle.modeLabel(this));
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            recreate();
        });

        ref.row = row;
        ref.radio = radio;
        ref.dot = dot;
        ref.title = title;
        ref.sub = sub;
        ref.badge = badge;
        return ref;
    }

    private void refreshSelection() {
        for (OptionRef ref : options) {
            boolean active = ref.mode.equals(selectedMode);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(active ? p.accentSoft : Color.TRANSPARENT);
            ring.setStroke(dp(active ? 2 : 1), active ? p.accent : p.sub);
            ref.radio.setBackground(ring);

            GradientDrawable inner = new GradientDrawable();
            inner.setShape(GradientDrawable.OVAL);
            inner.setColor(p.accent);
            ref.dot.setBackground(inner);
            ref.dot.setVisibility(active ? View.VISIBLE : View.INVISIBLE);

            ref.title.setTextColor(active ? p.accent : p.text);
        }
    }

    private View buildScopeNoteCard() {
        LinearLayout card = SafsataStyle.card(this, dark);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.TOP);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        View indicator = new View(this);
        indicator.setBackground(SafsataStyle.roundedBg(p.accent, dpF(2), 0, 0));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(3), dp(36));
        ilp.setMarginEnd(dp(12));
        ilp.topMargin = dp(2);
        card.addView(indicator, ilp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(SafsataStyle.text(
                this,
                ar ? "نطاق هذا الإعداد" : "Scope of this setting",
                12.5f, p.text, true));

        TextView body = SafsataStyle.text(
                this,
                ar
                        ? "هذا الإعداد يخص واجهات SAFSATA فقط ولا يغيّر ألوان Instagram الأصلية أو أزراره أو الصور والفيديوهات."
                        : "This setting applies strictly to SAFSATA UIs and never changes Instagram's native colors, buttons, photos, or videos.",
                12f, p.sub, false);
        body.setLineSpacing(0f, 1.3f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(4);
        texts.addView(body, blp);

        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return card;
    }

    private LinearLayout.LayoutParams topMargin(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private int dp(int v) {
        return SafsataStyle.dp(this, v);
    }

    private float dpF(float v) {
        return SafsataStyle.dpF(this, v);
    }
}
