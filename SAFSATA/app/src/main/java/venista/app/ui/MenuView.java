package venista.app.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import venista.app.R;

/**
 * The settings screen: an iOS x Instagram styled header, search field, and grouped rounded cards.
 * When paginated, it shows a list of categories first; tapping one opens just that category, with
 * a back row.
 */
public final class MenuView extends ScrollView {
    public interface Toggle {
        boolean get();
        void set(boolean on);
    }

    private final boolean dark;
    private final String version;
    private final int bgColor, textColor, subColor, cardColor, surfaceColor, dividerColor, accentColor, rippleColor, switchOnColor, switchOffColor;
    private final Typeface tfRegular, tfMedium;
    private final LinearLayout column;
    private final List<Section> sections = new ArrayList<>();
    private final TextView empty;
    private EditText search;
    private LinearLayout landing;
    private View backRow;
    private boolean paginated;

    public MenuView(Context c, boolean dark, String version) {
        super(c);
        this.dark = dark;
        this.version = version;

        bgColor = Color.parseColor(dark ? "#000000" : "#F2F2F7");
        cardColor = Color.parseColor(dark ? "#1C1C1E" : "#FFFFFF");
        surfaceColor = Color.parseColor(dark ? "#2C2C2E" : "#E5E5EA");
        dividerColor = Color.parseColor(dark ? "#38383A" : "#C6C6C8");
        textColor = Color.parseColor(dark ? "#FFFFFF" : "#000000");
        subColor = Color.parseColor(dark ? "#98989F" : "#6C6C70");
        accentColor = Color.parseColor(dark ? "#0A84FF" : "#007AFF");
        rippleColor = Color.parseColor(dark ? "#26FFFFFF" : "#1A000000");
        switchOnColor = Color.parseColor(dark ? "#30D158" : "#34C759");
        switchOffColor = Color.parseColor(dark ? "#39393D" : "#E9E9EB");

        Typeface baseReg = Typeface.create("sans-serif", Typeface.NORMAL);
        Typeface baseMed = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Typeface mappedReg = null, mappedMed = null;
        try { mappedReg = venista.app.font.FontManager.map(baseReg); } catch (Throwable ignored) { }
        try { mappedMed = venista.app.font.FontManager.map(baseMed); } catch (Throwable ignored) { }
        tfRegular = mappedReg != null ? mappedReg : baseReg;
        tfMedium = mappedMed != null ? mappedMed : baseMed;

        setBackgroundColor(bgColor);
        setFitsSystemWindows(true);
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);

        column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(14), dp(16), dp(32));
        addView(column, new LayoutParams(-1, -2));

        column.addView(header());
        column.addView(searchBox());

        empty = text(Txt.s(R.string.ifl_ui_no_results), 15, subColor, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(36), 0, 0);
        empty.setVisibility(GONE);
        column.addView(empty);
    }

    private View header() {
        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(22), dp(26), dp(22), dp(22));
        content.setBackground(new GradientHeaderDrawable(dp(24)));
        content.setClipToOutline(true);

        ImageView logo = new ImageView(getContext());
        try { logo.setImageDrawable(getContext().getDrawable(R.mipmap.ifl_ic_launcher_round)); } catch (Throwable ignored) { }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(62), dp(62));
        lp.bottomMargin = dp(10);
        content.addView(logo, lp);

        TextView title = text("SAFSATA", 30, Color.WHITE, true);
        title.setTypeface(tfMedium, Typeface.BOLD);
        title.setLetterSpacing(-0.01f);
        title.setGravity(Gravity.CENTER);
        title.setOnClickListener(v -> openUrl(venista.app.sec.Vt.g(0)));
        content.addView(title);

        if (version != null && !version.trim().isEmpty()) {
            TextView ver = text(version.trim(), 12, 0xE6FFFFFF, true);
            ver.setGravity(Gravity.CENTER);
            ver.setPadding(dp(12), dp(4), dp(12), dp(4));
            GradientDrawable badge = new GradientDrawable();
            badge.setColor(0x2EFFFFFF);
            badge.setStroke(Math.max(1, dp(1) / 2), 0x40FFFFFF);
            badge.setCornerRadius(dp(99));
            ver.setBackground(badge);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-2, -2);
            vlp.topMargin = dp(8);
            content.addView(ver, vlp);
        }

        TextView salawat = text("اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَآلِ مُحَمَّد", 14, 0xF2FFFFFF, false);
        salawat.setGravity(Gravity.CENTER);
        salawat.setTextDirection(View.TEXT_DIRECTION_RTL);
        salawat.setPadding(0, dp(10), 0, 0);
        salawat.setLineSpacing(dp(2), 1.0f);
        content.addView(salawat);

        return content;
    }

    private void openUrl(String url) {
        try {
            getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) { }
    }

    private View searchBox() {
        search = new EditText(getContext());
        search.setSingleLine(true);
        search.setHint(Txt.s(R.string.ifl_ui_search));
        search.setHintTextColor(subColor);
        search.setTextColor(textColor);
        search.setTextSize(15);
        search.setTypeface(tfRegular);
        search.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        search.setMinimumHeight(dp(46));
        GradientDrawable bg = rounded(dark ? cardColor : surfaceColor, 14);
        bg.setStroke(Math.max(1, dp(1) / 2), dark ? dividerColor : Color.TRANSPARENT);
        search.setBackground(bg);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { onSearch(s.toString()); }
            @Override public void afterTextChanged(Editable s) { }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        search.setLayoutParams(lp);
        return search;
    }

    public Section section(int titleRes) {
        return section(titleRes, null);
    }

    public Section section(int titleRes, Drawable icon) {
        Section s = new Section(Txt.s(titleRes), icon);
        sections.add(s);
        return s;
    }

    /**
     * Turns the screen into a category list: each section becomes an entry that opens on its own,
     * with a back row to return. Call once, after every section has been added.
     */
    public void paginate() {
        if (paginated) return;
        paginated = true;

        backRow = buildBackRow();
        backRow.setVisibility(GONE);
        column.addView(backRow, column.indexOfChild(search) + 1);

        landing = new LinearLayout(getContext());
        landing.setOrientation(LinearLayout.VERTICAL);
        landing.setBackground(cardSurface(20));
        landing.setClipToOutline(true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.topMargin = dp(16);
        column.addView(landing, column.indexOfChild(backRow) + 1, llp);

        for (int i = 0; i < sections.size(); i++) {
            final Section s = sections.get(i);
            if (i > 0) landing.addView(divider(62));
            landing.addView(buildLandingEntry(s));
            s.show(false);
        }
        showLanding();
    }

    private View buildLandingEntry(final Section s) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setMinimumHeight(dp(60));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), null, new ColorDrawable(Color.WHITE)));
        attachPressScale(row);

        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(s.icon != null ? s.icon : Icons.of(getContext(), R.string.ifl_ui_general));
        row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));

        TextView t = text(s.title, 16, textColor, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.setMarginStart(dp(14));
        tlp.setMarginEnd(dp(10));
        row.addView(t, tlp);

        TextView count = text(String.valueOf(s.rows.size()), 12, subColor, true);
        count.setPadding(dp(9), dp(3), dp(9), dp(3));
        count.setBackground(rounded(surfaceColor, 99));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.setMarginEnd(dp(8));
        row.addView(count, clp);

        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        TextView arrow = text(rtl ? "‹" : "›", 22, subColor, false);
        row.addView(arrow);

        row.setOnClickListener(v -> { Icons.pop(icon); showSection(s); });
        return row;
    }

    private View buildBackRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), null, new ColorDrawable(Color.WHITE)));
        attachPressScale(row);
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        TextView t = text((rtl ? "›  " : "‹  ") + Txt.s(R.string.ifl_back), 16, accentColor, true);
        row.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);
        row.setOnClickListener(v -> { search.setText(""); showLanding(); });
        return row;
    }

    /**
     * Handles the device back button: if a category (or a search) is open, go back to the main
     * list instead of leaving the settings. Returns true when it consumed the press.
     */
    public boolean onBack() {
        if (paginated && backRow != null && backRow.getVisibility() == VISIBLE) {
            search.setText("");
            showLanding();
            return true;
        }
        return false;
    }

    private void showLanding() {
        if (!paginated) return;
        landing.setVisibility(VISIBLE);
        backRow.setVisibility(GONE);
        empty.setVisibility(GONE);
        for (Section s : sections) s.show(false);
        scrollTo(0, 0);
    }

    private void showSection(Section target) {
        if (!paginated) return;
        landing.setVisibility(GONE);
        backRow.setVisibility(VISIBLE);
        empty.setVisibility(GONE);
        for (Section s : sections) s.show(s == target);
        scrollTo(0, 0);
    }

    private void onSearch(String query) {
        String q = query.trim().toLowerCase(Locale.getDefault());
        if (paginated && q.isEmpty()) { showLanding(); return; }
        if (paginated) { landing.setVisibility(GONE); backRow.setVisibility(VISIBLE); }
        int shown = 0;
        for (Section s : sections) shown += s.filter(q);
        empty.setVisibility(shown == 0 ? VISIBLE : GONE);
    }

    public final class Section {
        private final String title;
        private final Drawable icon;
        private final TextView label;
        private final LinearLayout card;
        private final List<Row> rows = new ArrayList<>();

        private Section(String title, Drawable icon) {
            this.title = title;
            this.icon = icon;
            label = text(title, 13, subColor, true);
            label.setPadding(dp(12), dp(22), dp(12), dp(8));
            card = new LinearLayout(getContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(cardSurface(20));
            card.setClipToOutline(true);
            column.addView(label);
            column.addView(card);
        }

        private void show(boolean visible) {
            label.setVisibility(visible ? VISIBLE : GONE);
            card.setVisibility(visible ? VISIBLE : GONE);
        }

        public Row action(Drawable icon, int titleRes, int descRes, Runnable run) {
            Row row = new Row(icon, titleRes, descRes);
            row.view.setOnClickListener(v -> {
                Icons.pop(row.icon);
                run.run();
            });
            boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            TextView arrow = text(rtl ? "‹" : "›", 22, subColor, false);
            row.view.addView(arrow);
            return add(row);
        }

        public Row toggle(Drawable icon, int titleRes, int descRes, Toggle toggle) {
            Row row = new Row(icon, titleRes, descRes);
            Switch sw = new Switch(getContext());
            sw.setChecked(toggle.get());
            sw.setClickable(false);
            sw.setFocusable(false);
            sw.setShowText(false);
            sw.setSwitchMinWidth(dp(48));
            int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new ColorStateList(states, new int[]{Color.WHITE, Color.WHITE}));
            sw.setTrackTintList(new ColorStateList(states, new int[]{switchOnColor, switchOffColor}));
            row.view.addView(sw);
            row.view.setOnClickListener(v -> {
                toggle.set(!toggle.get());
                sw.setChecked(toggle.get());
                Icons.pop(row.icon);
            });
            return add(row);
        }

        private Row add(Row row) {
            if (!rows.isEmpty()) {
                View sep = divider(64);
                row.dividerAbove = sep;
                card.addView(sep);
            }
            rows.add(row);
            card.addView(row.view);
            return row;
        }

        private int filter(String q) {
            int shown = 0;
            for (Row r : rows) {
                boolean match = q.isEmpty() || r.haystack().contains(q);
                r.view.setVisibility(match ? VISIBLE : GONE);
                if (r.dividerAbove != null) {
                    r.dividerAbove.setVisibility(match && shown > 0 ? VISIBLE : GONE);
                }
                if (match) shown++;
            }
            int visibility = shown == 0 ? GONE : VISIBLE;
            label.setVisibility(visibility);
            card.setVisibility(visibility);
            return shown;
        }
    }

    public final class Row {
        public final LinearLayout view;
        private final ImageView icon;
        private final TextView title, desc;
        private View dividerAbove;

        private Row(Drawable drawable, int titleRes, int descRes) {
            view = new LinearLayout(getContext());
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(14), dp(12), dp(14), dp(12));
            view.setMinimumHeight(dp(64));
            view.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor),
                    null, new ColorDrawable(Color.WHITE)));
            attachPressScale(view);

            icon = new ImageView(getContext());
            icon.setImageDrawable(drawable != null ? drawable : Icons.defaultTile());
            view.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));

            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(14), 0, dp(10), 0);
            title = text(Txt.s(titleRes), 15, textColor, true);
            texts.addView(title);
            desc = text(descRes == 0 ? "" : Txt.s(descRes), 12, subColor, false);
            if (descRes == 0) desc.setVisibility(GONE);
            else {
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
                dlp.topMargin = dp(2);
                desc.setLayoutParams(dlp);
            }
            texts.addView(desc);
            view.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        }

        public void setDescription(String value) {
            desc.setText(value);
            desc.setVisibility(View.VISIBLE);
        }

        public void setTitle(int res) {
            title.setText(Txt.s(res));
        }

        private String haystack() {
            return (title.getText() + " " + desc.getText()).toLowerCase(Locale.getDefault());
        }
    }

    public Drawable plain(int res) {
        Drawable d = getContext().getDrawable(res).mutate();
        d.setTint(accentColor);
        return d;
    }

    private void attachPressScale(View view) {
        final DecelerateInterpolator interp = new DecelerateInterpolator();
        view.setOnTouchListener((v, e) -> {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).setInterpolator(interp).start();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(interp).start();
            }
            return false;
        });
    }

    private View divider(int startInsetDp) {
        View v = new View(getContext());
        v.setBackgroundColor(dividerColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Math.round(0.6f * getResources().getDisplayMetrics().density)));
        lp.setMarginStart(dp(startInsetDp));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView text(String value, int sp, int color, boolean medium) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(medium ? tfMedium : tfRegular);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2), 1.0f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return t;
    }

    private GradientDrawable cardSurface(int radius) {
        GradientDrawable g = rounded(cardColor, radius);
        g.setStroke(Math.max(1, Math.round(0.6f * getResources().getDisplayMetrics().density)), dark ? 0x26FFFFFF : 0x14000000);
        return g;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
