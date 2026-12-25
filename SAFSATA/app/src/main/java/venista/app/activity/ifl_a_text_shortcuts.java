package venista.app.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import venista.app.features.TextShortcutsStore;
import venista.app.ui.Icons;
import venista.app.ui.SafsataStyle;

/**
 * SAFSATA Smart Text Shortcuts management screen.
 *
 * <p>Styled strictly with SAFSATA ULTRA LUXURY dual-mode Light/Dark tokens via
 * {@link SafsataStyle}. Provides a master toggle, 8 independent per-section toggles,
 * search, and full add/edit/delete management with per-shortcut section targeting.</p>
 */
public class ifl_a_text_shortcuts extends Activity {
    private boolean dark;
    private boolean ar;
    private SafsataStyle.Palette p;

    private TextView subtitleView;
    private TextView sectionsHeaderView;
    private LinearLayout listBox;
    private LinearLayout sectionsBox;
    private String searchQuery = "";
    private boolean sectionsExpanded = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(savedInstanceState);

        dark = SafsataStyle.isDark(this);
        ar = SafsataStyle.isArabic();
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);
        TextShortcutsStore.warm(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(16));

        LinearLayout header = SafsataStyle.header(
                this,
                ar ? "اختصارات النصوص الذكية" : "Smart Text Shortcuts",
                statusSummary(),
                dark);
        subtitleView = findSubtitle(header);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        // 1. Master toggle card
        LinearLayout masterCard = SafsataStyle.card(this, dark);
        LinearLayout masterRow = new LinearLayout(this);
        masterRow.setOrientation(LinearLayout.HORIZONTAL);
        masterRow.setGravity(Gravity.CENTER_VERTICAL);
        masterRow.setPadding(dp(16), dp(14), dp(14), dp(14));

        LinearLayout masterTexts = new LinearLayout(this);
        masterTexts.setOrientation(LinearLayout.VERTICAL);
        masterTexts.addView(SafsataStyle.text(
                this,
                ar ? "تفعيل اختصارات النصوص" : "Enable Smart Shortcuts",
                15f, p.text, true));
        TextView masterDesc = SafsataStyle.text(
                this,
                ar ? "اكتب الاختصار ثم مسافة للاستبدال التلقائي" : "Type a shortcut then press space to expand",
                12f, p.sub, false);
        LinearLayout.LayoutParams mdlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mdlp.topMargin = dp(3);
        masterTexts.addView(masterDesc, mdlp);
        masterRow.addView(masterTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch masterSwitch = makeSwitch(TextShortcutsStore.isEnabled(this));
        masterSwitch.setOnCheckedChangeListener((sw, on) -> {
            TextShortcutsStore.setEnabled(this, on);
            refreshMeta();
            renderSections();
        });
        masterRow.addView(masterSwitch);
        masterCard.addView(masterRow);
        addWithBottomGap(content, masterCard, 12);

        // 2. Per-section independent toggles card
        LinearLayout secCard = SafsataStyle.card(this, dark);
        LinearLayout secHeader = new LinearLayout(this);
        secHeader.setOrientation(LinearLayout.HORIZONTAL);
        secHeader.setGravity(Gravity.CENTER_VERTICAL);
        secHeader.setPadding(dp(16), dp(13), dp(14), dp(13));
        secHeader.setBackground(SafsataStyle.ripple(this, SafsataStyle.roundedBg(0, 0, 0, 0), 0, dark));

        sectionsHeaderView = SafsataStyle.text(this, sectionsHeaderText(), 13.5f, p.text, true);
        secHeader.addView(sectionsHeaderView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView toggleHint = SafsataStyle.text(this, sectionsExpanded ? (ar ? "إخفاء" : "Hide") : (ar ? "عرض" : "Show"), 12f, p.accent, true);
        secHeader.addView(toggleHint);
        secCard.addView(secHeader);

        sectionsBox = new LinearLayout(this);
        sectionsBox.setOrientation(LinearLayout.VERTICAL);
        sectionsBox.setVisibility(sectionsExpanded ? View.VISIBLE : View.GONE);
        secCard.addView(sectionsBox);

        secHeader.setOnClickListener(v -> {
            sectionsExpanded = !sectionsExpanded;
            sectionsBox.setVisibility(sectionsExpanded ? View.VISIBLE : View.GONE);
            toggleHint.setText(sectionsExpanded ? (ar ? "إخفاء" : "Hide") : (ar ? "عرض" : "Show"));
        });
        renderSections();
        addWithBottomGap(content, secCard, 14);

        // 3. Add button
        TextView addBtn = SafsataStyle.primaryButton(
                this,
                ar ? "+ إضافة اختصار جديد" : "+ Add New Shortcut",
                dark,
                v -> showEditor(null));
        addWithBottomGap(content, addBtn, 12);

        // 4. Search input
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPadding(dp(14), 0, dp(12), 0);
        searchWrap.setBackground(SafsataStyle.cardBg(this, dark, 14));

        ImageView sIcon = new ImageView(this);
        sIcon.setImageDrawable(Icons.searchIcon(p.sub));
        searchWrap.addView(sIcon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        EditText search = new EditText(this);
        search.setHint(ar ? "ابحث في الاختصارات أو النصوص…" : "Search shortcuts or text…");
        search.setTextColor(p.text);
        search.setHintTextColor(p.sub);
        search.setTextSize(13.5f);
        search.setTypeface(SafsataStyle.typeface(false));
        search.setBackground(null);
        search.setSingleLine(true);
        search.setPadding(dp(10), dp(11), dp(6), dp(11));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable e) {
                searchQuery = e == null ? "" : e.toString();
                renderList();
            }
        });
        searchWrap.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addWithBottomGap(content, searchWrap, 12);

        // 5. Shortcuts section label + list
        content.addView(SafsataStyle.sectionLabel(
                this,
                ar ? "الاختصارات المحفوظة" : "SAVED SHORTCUTS",
                dark));

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(listBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        renderList();

        // Footer privacy note (concise, honest)
        TextView note = SafsataStyle.text(
                this,
                ar
                        ? "تُحفظ جميع الاختصارات محلياً على جهازك فقط. لا يتم الإرسال التلقائي بعد الاستبدال، وتُستثنى حقول كلمات المرور والحقول الحساسة تلقائياً."
                        : "All shortcuts are stored locally on your device. Expansion never auto-sends messages, and password/sensitive fields are always skipped.",
                11.5f, p.sub, false);
        note.setGravity(Gravity.CENTER);
        note.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(14);
        nlp.bottomMargin = dp(10);
        content.addView(note, nlp);

        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
            return;
        }
        refreshMeta();
        renderList();
    }

    private void renderSections() {
        sectionsBox.removeAllViews();
        boolean masterOn = TextShortcutsStore.isEnabled(this);
        for (int i = 0; i < TextShortcutsStore.SECTIONS.length; i++) {
            final TextShortcutsStore.SectionDef def = TextShortcutsStore.SECTIONS[i];
            sectionsBox.addView(SafsataStyle.divider(this, dark, 16));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(10), dp(14), dp(10));
            row.setAlpha(masterOn ? 1f : 0.45f);

            TextView label = SafsataStyle.text(this, def.label(ar), 13.5f, p.text, false);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Switch sw = makeSwitch(TextShortcutsStore.isSectionEnabled(this, def.key));
            sw.setEnabled(masterOn);
            sw.setOnCheckedChangeListener((btn, on) -> {
                TextShortcutsStore.setSectionEnabled(this, def.key, on);
                refreshMeta();
            });
            row.addView(sw);
            sectionsBox.addView(row);
        }
    }

    private void renderList() {
        listBox.removeAllViews();
        List<TextShortcutsStore.Shortcut> items = TextShortcutsStore.search(this, searchQuery);
        if (items.isEmpty()) {
            boolean filtering = searchQuery != null && !searchQuery.trim().isEmpty();
            listBox.addView(SafsataStyle.emptyState(
                    this,
                    filtering
                            ? (ar ? "لا توجد نتائج مطابقة" : "No matching shortcuts")
                            : (ar ? "لا توجد اختصارات بعد" : "No shortcuts yet"),
                    filtering
                            ? (ar ? "جرّب كلمة بحث أخرى" : "Try a different search keyword")
                            : (ar ? "اضغط «إضافة اختصار جديد» لبدء اختصار عباراتك اليومية" : "Tap Add New Shortcut to start saving phrases"),
                    dark));
            return;
        }

        for (final TextShortcutsStore.Shortcut sc : items) {
            LinearLayout card = SafsataStyle.card(this, dark);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));

            // Top row: trigger chip + arrow
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            TextView trigBadge = SafsataStyle.text(this, sc.trigger, 13.5f, p.accent, true);
            trigBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
            trigBadge.setBackground(SafsataStyle.roundedBg(p.accentSoft, dpF(8), 0, 0));
            top.addView(trigBadge);

            TextView arrow = SafsataStyle.text(this, ar ? "  ←  " : "  →  ", 13f, p.sub, false);
            top.addView(arrow);

            TextView spaceHint = SafsataStyle.text(this, ar ? "مسافة" : "space", 11f, p.sub, false);
            top.addView(spaceHint);

            card.addView(top);

            // Replacement preview
            TextView repl = SafsataStyle.text(this, sc.replacement, 14f, p.text, false);
            repl.setMaxLines(4);
            repl.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(8);
            card.addView(repl, rlp);

            // Assigned sections line
            TextView secs = SafsataStyle.text(this, sc.sectionsSummary(ar), 11.5f, p.sub, false);
            secs.setMaxLines(2);
            secs.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(8);
            card.addView(secs, slp);

            // Actions row
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = dp(12);

            TextView editBtn = SafsataStyle.secondaryButton(this, ar ? "تعديل" : "Edit", dark, v -> showEditor(sc));
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.setMarginEnd(dp(8));
            actions.addView(editBtn, elp);

            TextView delBtn = SafsataStyle.dangerButton(this, ar ? "حذف" : "Delete", dark, v -> confirmDelete(sc));
            actions.addView(delBtn);

            card.addView(actions, alp);
            addWithBottomGap(listBox, card, 10);
        }
    }

    private void showEditor(final TextShortcutsStore.Shortcut existing) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(SafsataStyle.roundedBg(p.card, dpF(22), p.stroke, SafsataStyle.strokePx(this)));
        sheet.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView title = SafsataStyle.text(
                this,
                existing == null
                        ? (ar ? "إضافة اختصار جديد" : "Add New Shortcut")
                        : (ar ? "تعديل الاختصار" : "Edit Shortcut"),
                17f, p.text, true);
        sheet.addView(title);

        ScrollView formScroll = new ScrollView(this);
        formScroll.setVerticalScrollBarEnabled(false);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);

        // Trigger label + field
        form.addView(fieldLabel(ar ? "كلمة الاختصار (بدون مسافات)" : "Shortcut trigger (no spaces)"));
        final EditText trigInput = styledInput(
                ar ? "مثال: هلو أو brb" : "Example: brb or هلو",
                false,
                existing == null ? "" : existing.trigger);
        form.addView(trigInput);

        // Replacement label + field
        form.addView(fieldLabel(ar ? "النص البديل" : "Replacement text"));
        final EditText replInput = styledInput(
                ar ? "مثال: هلو حبيبي شلونك؟ أتمنى تكون بخير ❤️" : "Example: Be right back!",
                true,
                existing == null ? "" : existing.replacement);
        form.addView(replInput);

        // Target sections selector
        form.addView(fieldLabel(ar ? "الأقسام المستهدفة لهذا الاختصار" : "Sections for this shortcut"));
        final boolean[] allSelected = {existing == null || existing.allSections};
        final Set<String> chosen = new LinkedHashSet<>();
        if (existing != null) chosen.addAll(existing.sections);

        final TextView allChip = SafsataStyle.chip(
                this,
                ar ? "كل الأقسام المفعّلة" : "All enabled sections",
                allSelected[0],
                dark,
                null);
        LinearLayout.LayoutParams aclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aclp.bottomMargin = dp(8);
        form.addView(allChip, aclp);

        final TextView[] secChips = new TextView[TextShortcutsStore.SECTIONS.length];
        LinearLayout chipsWrap = new LinearLayout(this);
        chipsWrap.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < TextShortcutsStore.SECTIONS.length; i += 2) {
            LinearLayout pair = new LinearLayout(this);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.bottomMargin = dp(6);

            for (int j = 0; j < 2; j++) {
                final int idx = i + j;
                if (idx >= TextShortcutsStore.SECTIONS.length) {
                    pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                    break;
                }
                final TextShortcutsStore.SectionDef def = TextShortcutsStore.SECTIONS[idx];
                boolean on = !allSelected[0] && chosen.contains(def.key);
                final TextView chip = SafsataStyle.chip(this, def.label(ar), on, dark, null);
                chip.setTextSize(11.5f);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                secChips[idx] = chip;
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j == 0) clp.setMarginEnd(dp(6));
                pair.addView(chip, clp);
            }
            chipsWrap.addView(pair, plp);
        }
        form.addView(chipsWrap);

        final Runnable paintChips = () -> {
            styleChip(allChip, allSelected[0]);
            for (int i = 0; i < TextShortcutsStore.SECTIONS.length; i++) {
                String k = TextShortcutsStore.SECTIONS[i].key;
                styleChip(secChips[i], !allSelected[0] && chosen.contains(k));
            }
        };
        allChip.setOnClickListener(v -> {
            allSelected[0] = true;
            paintChips.run();
        });
        for (int i = 0; i < TextShortcutsStore.SECTIONS.length; i++) {
            final String k = TextShortcutsStore.SECTIONS[i].key;
            secChips[i].setOnClickListener(v -> {
                allSelected[0] = false;
                if (chosen.contains(k)) chosen.remove(k);
                else chosen.add(k);
                if (chosen.isEmpty()) allSelected[0] = true;
                paintChips.run();
            });
        }
        paintChips.run();

        formScroll.addView(form, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams fslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fslp.topMargin = dp(8);
        sheet.addView(formScroll, fslp);

        // Save / Cancel row
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brlp.topMargin = dp(16);

        TextView cancelBtn = SafsataStyle.secondaryButton(
                this, ar ? "إلغاء" : "Cancel", dark, v -> dialog.dismiss());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cancelLp.setMarginEnd(dp(8));
        btnRow.addView(cancelBtn, cancelLp);

        TextView saveBtn = SafsataStyle.primaryButton(
                this, ar ? "حفظ" : "Save", dark, v -> {
                    String trig = trigInput.getText().toString();
                    String repl = replInput.getText().toString();
                    if (!TextShortcutsStore.isValidTrigger(trig)) {
                        toast(ar ? "أدخل كلمة اختصار بدون مسافات" : "Enter a trigger without spaces");
                        return;
                    }
                    if (repl.isEmpty()) {
                        toast(ar ? "أدخل النص البديل" : "Enter replacement text");
                        return;
                    }
                    String exId = existing == null ? null : existing.id;
                    if (TextShortcutsStore.hasDuplicateTrigger(this, trig, exId)) {
                        toast(ar ? "هذا الاختصار موجود مسبقاً" : "This shortcut already exists");
                        return;
                    }
                    boolean ok = TextShortcutsStore.save(this, exId, trig, repl, allSelected[0], chosen);
                    if (ok) {
                        dialog.dismiss();
                        refreshMeta();
                        renderList();
                        toast(ar ? "تم حفظ الاختصار" : "Shortcut saved");
                    } else {
                        toast(ar ? "تعذر حفظ الاختصار" : "Could not save shortcut");
                    }
                });
        btnRow.addView(saveBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(btnRow, brlp);

        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(28), dp(460));
            w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.show();
    }

    private void confirmDelete(final TextShortcutsStore.Shortcut sc) {
        new AlertDialog.Builder(this, SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "حذف الاختصار" : "Delete Shortcut")
                .setMessage(ar
                        ? "هل تريد حذف الاختصار «" + sc.trigger + "»؟"
                        : "Delete shortcut \"" + sc.trigger + "\"?")
                .setPositiveButton(ar ? "حذف" : "Delete", (d, w) -> {
                    TextShortcutsStore.delete(this, sc.id);
                    refreshMeta();
                    renderList();
                    toast(ar ? "تم حذف الاختصار" : "Shortcut deleted");
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void styleChip(TextView chip, boolean selected) {
        chip.setTextColor(selected ? Color.WHITE : p.text);
        chip.setTypeface(SafsataStyle.typeface(selected));
        chip.setBackground(SafsataStyle.ripple(
                this,
                selected
                        ? SafsataStyle.roundedBg(p.accent, dpF(SafsataStyle.R_BTN_SM), 0, 0)
                        : SafsataStyle.roundedBg(p.surface, dpF(SafsataStyle.R_BTN_SM), p.stroke, SafsataStyle.hairlinePx(this)),
                SafsataStyle.R_BTN_SM,
                dark));
    }

    private TextView fieldLabel(String text) {
        TextView tv = SafsataStyle.text(this, text, 12f, p.sub, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private EditText styledInput(String hint, boolean multiline, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setTextColor(p.text);
        et.setHintTextColor(p.sub);
        et.setTextSize(14f);
        et.setTypeface(SafsataStyle.typeface(false));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        et.setBackground(SafsataStyle.surfaceBg(this, dark, 12));
        et.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        et.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        if (multiline) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            et.setMinLines(2);
            et.setMaxLines(5);
            et.setGravity(Gravity.TOP | Gravity.START);
        } else {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            et.setSingleLine(true);
        }
        return et;
    }

    private Switch makeSwitch(boolean checked) {
        Switch sw = new Switch(this);
        sw.setChecked(checked);
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setTrackTintList(new ColorStateList(states, new int[]{p.accent, p.switchOff}));
            sw.setThumbTintList(new ColorStateList(states, new int[]{0xFFFFFFFF, 0xFFF4F4F6}));
        }
        return sw;
    }

    private void refreshMeta() {
        if (subtitleView != null) subtitleView.setText(statusSummary());
        if (sectionsHeaderView != null) sectionsHeaderView.setText(sectionsHeaderText());
    }

    private String statusSummary() {
        int count = TextShortcutsStore.all(this).size();
        boolean on = TextShortcutsStore.isEnabled(this);
        if (!on) return ar ? "متوقف مؤقتاً · " + count + " اختصار" : "Paused · " + count + " shortcuts";
        int secs = TextShortcutsStore.enabledSectionCount(this);
        return ar
                ? count + " اختصار · " + secs + "/" + TextShortcutsStore.SECTIONS.length + " أقسام مفعّلة"
                : count + " shortcuts · " + secs + "/" + TextShortcutsStore.SECTIONS.length + " sections active";
    }

    private String sectionsHeaderText() {
        int secs = TextShortcutsStore.enabledSectionCount(this);
        return ar
                ? "التحكم بالأقسام (" + secs + " / " + TextShortcutsStore.SECTIONS.length + ")"
                : "Section Controls (" + secs + " / " + TextShortcutsStore.SECTIONS.length + ")";
    }

    private TextView findSubtitle(LinearLayout header) {
        for (int i = 0; i < header.getChildCount(); i++) {
            View child = header.getChildAt(i);
            if (child instanceof LinearLayout) {
                LinearLayout col = (LinearLayout) child;
                if (col.getChildCount() >= 2 && col.getChildAt(1) instanceof TextView) {
                    return (TextView) col.getChildAt(1);
                }
            }
        }
        return null;
    }

    private void addWithBottomGap(LinearLayout parent, View child, int gapDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(gapDp);
        parent.addView(child, lp);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return SafsataStyle.dp(this, value);
    }

    private float dpF(float value) {
        return SafsataStyle.dpF(this, value);
    }
}
