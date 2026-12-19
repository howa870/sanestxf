package venista.app.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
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
 * The settings screen: an animated header, a search box, and rounded cards. When paginated, it
 * shows a list of categories first; tapping one opens just that category, with a back row.
 */
public final class MenuView extends ScrollView {
    public interface Toggle {
        boolean get();
        void set(boolean on);
    }

    private final boolean dark;
    private final int textColor, subColor, cardColor;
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
        textColor = Color.parseColor(dark ? "#F4F5F7" : "#14161A");
        subColor = Color.parseColor(dark ? "#9AA3AF" : "#6B7280");
        cardColor = Color.parseColor(dark ? "#1A1D23" : "#FFFFFF");
        setBackgroundColor(Color.parseColor(dark ? "#0E1013" : "#F1F3F7"));
        setFitsSystemWindows(true);
        setFillViewport(true);

        column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(14), dp(14), dp(14), dp(28));
        addView(column, new LayoutParams(-1, -2));

        column.addView(header());
        column.addView(searchBox());

        empty = text(Txt.s(R.string.ifl_ui_no_results), 14, subColor);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(32), 0, 0);
        empty.setVisibility(GONE);
        column.addView(empty);
    }

    private View header() {
        // The animated gradient is the background of the content itself, so the header is exactly
        // as tall as the logo + title + salawat — it never stretches to fill the screen.
        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(22), dp(26), dp(22), dp(24));
        content.setBackground(new GradientHeaderDrawable(dp(26)));
        content.setClipToOutline(true);

        ImageView logo = new ImageView(getContext());
        // the real app icon, not the plain "V" monogram
        try { logo.setImageDrawable(getContext().getDrawable(R.mipmap.ifl_ic_launcher_round)); } catch (Throwable ignored) { }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(60), dp(60));
        lp.bottomMargin = dp(8);
        content.addView(logo, lp);

        TextView title = text("Venista", 30, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setOnClickListener(v -> openUrl(venista.app.sec.Vt.g(0)));
        content.addView(title);

        TextView salawat = text("اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَآلِ مُحَمَّد", 15, Color.WHITE);
        salawat.setGravity(Gravity.CENTER);
        salawat.setTextDirection(View.TEXT_DIRECTION_RTL);
        salawat.setPadding(0, dp(8), 0, 0);
        try {
            Typeface mapped = venista.app.font.FontManager.map(salawat.getTypeface());
            if (mapped != null) salawat.setTypeface(mapped);
        } catch (Throwable ignored) { }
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
        search.setPadding(dp(18), dp(13), dp(18), dp(13));
        search.setBackground(rounded(cardColor, 18));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { onSearch(s.toString()); }
            @Override public void afterTextChanged(Editable s) { }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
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
        landing.setBackground(rounded(cardColor, 20));
        landing.setClipToOutline(true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.topMargin = dp(16);
        column.addView(landing, column.indexOfChild(backRow) + 1, llp);

        for (final Section s : sections) {
            landing.addView(buildLandingEntry(s));
            s.show(false);
        }
        showLanding();
    }

    private View buildLandingEntry(final Section s) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        row.setMinimumHeight(dp(60));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.parseColor("#338B5CF6")), null, new ColorDrawable(Color.WHITE)));
        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(s.icon != null ? s.icon : Icons.of(getContext(), R.string.ifl_ui_general));
        row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView t = text(s.title, 16, textColor);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = dp(14); tlp.rightMargin = dp(10);
        row.addView(t, tlp);
        TextView count = text(String.valueOf(s.rows.size()), 13, subColor);
        row.addView(count);
        TextView arrow = text(" ›", 22, subColor);
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) arrow.setText(" ‹");
        row.addView(arrow);
        row.setOnClickListener(v -> { Icons.pop(icon); showSection(s); });
        return row;
    }

    private View buildBackRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(10), dp(8), dp(10));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.parseColor("#338B5CF6")), null, null));
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        TextView t = text((rtl ? "›  " : "‹  ") + Txt.s(R.string.ifl_back), 16, Color.parseColor("#8B5CF6"));
        t.setTypeface(Typeface.DEFAULT_BOLD);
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
            label = text(title, 13, subColor);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setPadding(dp(10), dp(22), dp(10), dp(8));
            card = new LinearLayout(getContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(rounded(cardColor, 20));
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
            TextView arrow = text("›", 22, subColor);
            if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) arrow.setText("‹");
            row.view.addView(arrow);
            return add(row);
        }

        public Row toggle(Drawable icon, int titleRes, int descRes, Toggle toggle) {
            Row row = new Row(icon, titleRes, descRes);
            Switch sw = new Switch(getContext());
            sw.setChecked(toggle.get());
            sw.setClickable(false);
            sw.setFocusable(false);
            int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new ColorStateList(states, new int[]{Color.parseColor("#8B5CF6"), Color.parseColor("#C9CDD4")}));
            sw.setTrackTintList(new ColorStateList(states, new int[]{Color.parseColor("#808B5CF6"), Color.parseColor("#806B7280")}));
            row.view.addView(sw);
            row.view.setOnClickListener(v -> {
                toggle.set(!toggle.get());
                sw.setChecked(toggle.get());
                Icons.pop(row.icon);
            });
            return add(row);
        }

        private Row add(Row row) {
            rows.add(row);
            card.addView(row.view);
            return row;
        }

        private int filter(String q) {
            int shown = 0;
            for (Row r : rows) {
                boolean match = q.isEmpty() || r.haystack().contains(q);
                r.view.setVisibility(match ? VISIBLE : GONE);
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

        private Row(Drawable drawable, int titleRes, int descRes) {
            view = new LinearLayout(getContext());
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(14), dp(12), dp(14), dp(12));
            view.setMinimumHeight(dp(64));
            view.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.parseColor("#338B5CF6")),
                    null, new ColorDrawable(Color.WHITE)));

            icon = new ImageView(getContext());
            // every row gets an icon: fall back to a neutral tile glyph when none was supplied
            icon.setImageDrawable(drawable != null ? drawable : Icons.defaultTile());
            view.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));

            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(14), 0, dp(10), 0);
            title = text(Txt.s(titleRes), 15, textColor);
            texts.addView(title);
            desc = text(descRes == 0 ? "" : Txt.s(descRes), 12, subColor);
            if (descRes == 0) desc.setVisibility(GONE);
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
        d.setTint(Color.parseColor(dark ? "#C4B5FD" : "#6D28D9"));
        return d;
    }

    private TextView text(String value, int sp, int color) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return t;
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
