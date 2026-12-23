package venista.app.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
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
 * The redesigned SAFSATA settings screen: compact ambient hero header with geometric emblem,
 * icon-led search field, 2x2 Quick Controls Bento Grid, 3 grouped category cards with subtitles
 * and quiet counts, and a frosted floating bottom dock (via buildRoot()).
 *
 * All original public method signatures and behaviors are preserved for patcher compatibility.
 */
public final class MenuView extends ScrollView {
    public interface Toggle {
        boolean get();
        void set(boolean on);
    }

    public interface TextProvider {
        String get();
    }

    private final boolean dark;
    private final String version;
    private final int bgColor, textColor, subColor, cardColor, surfaceColor, dividerColor;
    private final int accentColor, rippleColor, switchOnColor, switchOffColor, inactiveDotColor;
    private final Typeface tfRegular, tfMedium;
    private final LinearLayout column;
    private final List<Section> sections = new ArrayList<>();
    private final List<QuickTile> quickTiles = new ArrayList<>();
    private final List<DockItem> dockItems = new ArrayList<>();
    private final List<Runnable> syncCallbacks = new ArrayList<>();
    private final TextView empty;
    private LinearLayout searchContainer;
    private EditText search;
    private LinearLayout quickContainer;
    private LinearLayout landing;
    private View backRow;
    private View dockBar;
    private boolean paginated;

    public MenuView(Context c, boolean dark, String version) {
        super(c);
        this.dark = dark;
        this.version = version;

        if (dark) {
            bgColor = Color.parseColor("#000000");
            cardColor = Color.parseColor("#18181B");
            surfaceColor = Color.parseColor("#242428");
            dividerColor = Color.parseColor("#2C2C30");
            textColor = Color.parseColor("#FFFFFF");
            subColor = Color.parseColor("#98989F");
            accentColor = Color.parseColor("#0A84FF");
            rippleColor = Color.parseColor("#2E0A84FF");
            switchOnColor = Color.parseColor("#30D158");
            switchOffColor = Color.parseColor("#39393D");
            inactiveDotColor = Color.parseColor("#48484A");
        } else {
            bgColor = Color.parseColor("#F2F2F7");
            cardColor = Color.parseColor("#FFFFFF");
            surfaceColor = Color.parseColor("#E5E5EA");
            dividerColor = Color.parseColor("#C6C6C8");
            textColor = Color.parseColor("#000000");
            subColor = Color.parseColor("#6C6C70");
            accentColor = Color.parseColor("#007AFF");
            rippleColor = Color.parseColor("#1A000000");
            switchOnColor = Color.parseColor("#34C759");
            switchOffColor = Color.parseColor("#E9E9EB");
            inactiveDotColor = Color.parseColor("#C7C7CC");
        }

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
        column.setPadding(dp(16), dp(14), dp(16), dp(36));
        addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        content.setPadding(dp(18), dp(18), dp(18), dp(15));
        content.setBackground(new GradientHeaderDrawable(dp(24)));
        content.setClipToOutline(true);

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(getContext());
        logo.setImageDrawable(Icons.emblem());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
        top.addView(logo, lp);

        LinearLayout titleBox = new LinearLayout(getContext());
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tblp.setMarginStart(dp(13));
        titleBox.setLayoutParams(tblp);

        TextView title = text("SAFSATA", 22, Color.WHITE, true);
        title.setTypeface(tfMedium, Typeface.BOLD);
        title.setLetterSpacing(0.01f);
        title.setOnClickListener(v -> openTelegram());
        titleBox.addView(title);

        if (version != null) {
            String vt = version.trim();
            if (!vt.isEmpty() && !vt.contains("_iflver_") && !vt.contains("_igver_")) {
                TextView ver = text(vt, 12, 0xD9FFFFFF, false);
                ver.setTextDirection(View.TEXT_DIRECTION_LTR);
                ver.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vlp.topMargin = dp(2);
                titleBox.addView(ver, vlp);
            }
        }

        top.addView(titleBox);
        content.addView(top);

        View line = new View(getContext());
        line.setBackgroundColor(0x28FFFFFF);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2));
        lineLp.topMargin = dp(12);
        content.addView(line, lineLp);

        TextView salawat = text("اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَآلِ مُحَمَّد", 12, 0xEBFFFFFF, false);
        salawat.setTextDirection(View.TEXT_DIRECTION_RTL);
        salawat.setGravity(Gravity.CENTER);
        salawat.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        salawat.setPadding(0, dp(10), 0, 0);
        content.addView(salawat);

        return content;
    }

    private void openUrl(String url) {
        try {
            getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) { }
    }

    private View searchBox() {
        searchContainer = new LinearLayout(getContext());
        searchContainer.setOrientation(LinearLayout.HORIZONTAL);
        searchContainer.setGravity(Gravity.CENTER_VERTICAL);
        searchContainer.setPadding(dp(13), 0, dp(13), 0);
        searchContainer.setMinimumHeight(dp(44));
        GradientDrawable bg = rounded(dark ? cardColor : surfaceColor, 14);
        bg.setStroke(Math.max(1, Math.round(0.6f * getResources().getDisplayMetrics().density)),
                dark ? 0x26FFFFFF : Color.TRANSPARENT);
        searchContainer.setBackground(bg);

        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(Icons.searchIcon(subColor));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(18), dp(18));
        ilp.setMarginEnd(dp(10));
        searchContainer.addView(icon, ilp);

        search = new EditText(getContext());
        search.setSingleLine(true);
        search.setBackground(null);
        search.setHint(Txt.s(R.string.ifl_ui_search));
        search.setHintTextColor(subColor);
        search.setTextColor(textColor);
        search.setTextSize(14);
        search.setTypeface(tfRegular);
        search.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        search.setPadding(0, dp(10), 0, dp(10));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { onSearch(s.toString()); }
            @Override public void afterTextChanged(Editable s) { }
        });
        searchContainer.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        searchContainer.setLayoutParams(lp);
        return searchContainer;
    }

    public Section section(int titleRes) {
        return section(titleRes, null);
    }

    public Section section(int titleRes, Drawable icon) {
        Section s = new Section(Txt.s(titleRes), icon);
        sections.add(s);
        return s;
    }

    /** Assigns a section to a visual group header and 1-line subtitle on the landing screen. */
    public void setSectionMeta(Section s, int groupTitleRes, int subtitleRes) {
        if (s == null) return;
        s.groupTitle = groupTitleRes == 0 ? null : Txt.s(groupTitleRes);
        s.subtitle = subtitleRes == 0 ? null : Txt.s(subtitleRes);
    }

    /** Direct string overload so labels never vanish when host resources lack new IDs. */
    public void setSectionMeta(Section s, String groupTitle, String subtitle) {
        if (s == null) return;
        s.groupTitle = (groupTitle == null || groupTitle.isEmpty()) ? null : groupTitle;
        s.subtitle = (subtitle == null || subtitle.isEmpty()) ? null : subtitle;
    }

    private static boolean isArabic() {
        try {
            return "ar".equals(Locale.getDefault().getLanguage());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String safeUiText(int res, String en, String ar) {
        try {
            if (TxtTable.has(res)) {
                String v = Txt.s(res);
                if (v != null && !v.isEmpty()) return v;
            }
        } catch (Throwable ignored) { }
        return isArabic() ? ar : en;
    }

    /** Adds a live toggle tile to the 2x2 Quick Controls Bento Grid above the category groups. */
    public void addQuickToggle(Drawable iconOn, Drawable iconOff, int accentHex,
                               String title, String statusOn, String statusOff, Toggle toggle) {
        quickTiles.add(new QuickTile(iconOn, iconOff, accentHex, title, statusOn, statusOff, toggle, null, null, false));
    }

    /** Adds a quick navigation tile (e.g., Hidden Chats) to the 2x2 Quick Controls Bento Grid. */
    public void addQuickLink(Drawable icon, int accentHex, String title,
                             TextProvider statusProvider, boolean ltrStatus, Runnable onClick) {
        quickTiles.add(new QuickTile(icon, icon, accentHex, title, null, null, null, statusProvider, onClick, ltrStatus));
    }

    /** Adds a destination item to the frosted floating bottom dock. */
    public void addDockItem(String iconKey, String label, boolean active, Runnable onClick) {
        dockItems.add(new DockItem(iconKey, label, active, onClick));
    }

    /**
     * Turns the screen into a category dashboard: renders Quick Controls (if added), then groups
     * sections into rounded cards with subtitles and quiet row counts. Call once after setup.
     */
    public void paginate() {
        if (paginated) return;
        paginated = true;

        int insertAt = column.indexOfChild(searchContainer) + 1;

        backRow = buildBackRow();
        backRow.setVisibility(GONE);
        column.addView(backRow, insertAt++);

        if (!quickTiles.isEmpty()) {
            quickContainer = buildQuickGrid();
            column.addView(quickContainer, insertAt++);
        }

        landing = buildLandingGroups();
        column.addView(landing, insertAt);

        for (Section s : sections) s.show(false);
        showLanding();
    }

    /**
     * Returns the root view hosting this ScrollView and the frosted floating bottom dock (if any
     * dock items were added). Preserves MenuView's ScrollView inheritance for backward compatibility.
     */
    public View buildRoot() {
        if (dockItems.isEmpty()) return this;
        setFitsSystemWindows(false);
        final int basePadH = dp(16), basePadTop = dp(14), basePadBot = dp(120), baseDockBot = dp(14);
        column.setPadding(basePadH, basePadTop, basePadH, basePadBot);

        FrameLayout frame = new FrameLayout(getContext());
        frame.setBackgroundColor(bgColor);
        frame.addView(this, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dockBar = buildDock();
        final FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dlp.setMargins(dp(16), 0, dp(16), baseDockBot);
        frame.addView(dockBar, dlp);

        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0, bot = 0;
            try {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets sb = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                    top = sb.top;
                    bot = sb.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bot = insets.getSystemWindowInsetBottom();
                }
            } catch (Throwable ignored) { }
            column.setPadding(basePadH, basePadTop + top, basePadH, basePadBot + bot);
            dlp.bottomMargin = baseDockBot + bot;
            dockBar.setLayoutParams(dlp);
            return insets;
        });
        return frame;
    }

    /** Refreshes live toggle switches and Quick Control states (e.g., on Activity resume). */
    public void syncState() {
        for (Runnable r : syncCallbacks) {
            try { r.run(); } catch (Throwable ignored) { }
        }
    }

    private LinearLayout buildQuickGrid() {
        LinearLayout wrap = new LinearLayout(getContext());
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = dp(16);
        wrap.setLayoutParams(wlp);

        TextView label = text(safeUiText(R.string.ifl_ui_quick_controls, "QUICK CONTROLS", "التحكم السريع"), 11, subColor, true);
        label.setPadding(dp(6), 0, dp(6), dp(8));
        label.setLetterSpacing(0.04f);
        wrap.addView(label);

        LinearLayout row = null;
        for (int i = 0; i < quickTiles.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = dp(10);
                wrap.addView(row, rlp);
            }
            View tile = buildQuickTile(quickTiles.get(i));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 2 == 0) tlp.setMarginEnd(dp(5));
            else tlp.setMarginStart(dp(5));
            row.addView(tile, tlp);
        }
        return wrap;
    }

    private View buildQuickTile(final QuickTile q) {
        final LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        card.setClipToOutline(true);
        attachPressScale(card);

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        final ImageView icon = new ImageView(getContext());
        top.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));

        View spacer = new View(getContext());
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        final View dot = new View(getContext());
        top.addView(dot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        card.addView(top);

        TextView title = text(q.title, 13, textColor, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(10);
        card.addView(title, tlp);

        final TextView status = text("", 11, subColor, false);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        if (q.ltrStatus) {
            status.setTextDirection(View.TEXT_DIRECTION_LTR);
            status.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        card.addView(status, slp);

        final Runnable update = () -> {
            if (q.toggle != null) {
                boolean on = q.toggle.get();
                icon.setImageDrawable(on ? q.iconOn : q.iconOff);
                status.setText(on ? q.statusOn : q.statusOff);
                status.setTextColor(on ? q.accentHex : subColor);
                dot.setBackground(rounded(on ? q.accentHex : inactiveDotColor, 99));
                int tintBg = on ? blendAlpha(q.accentHex, dark ? 0x29 : 0x16) : cardColor;
                int stroke = on ? blendAlpha(q.accentHex, dark ? 0x70 : 0x55) : (dark ? 0x26FFFFFF : 0x14000000);
                GradientDrawable bg = rounded(tintBg, 18);
                bg.setStroke(Math.max(1, Math.round(0.9f * getResources().getDisplayMetrics().density)), stroke);
                card.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), bg, rounded(Color.WHITE, 18)));
            } else {
                icon.setImageDrawable(q.iconOn);
                String text = q.statusProvider != null ? q.statusProvider.get() : "";
                status.setText(text);
                status.setTextColor(subColor);
                dot.setBackground(rounded(q.accentHex, 99));
                GradientDrawable bg = rounded(cardColor, 18);
                bg.setStroke(Math.max(1, Math.round(0.6f * getResources().getDisplayMetrics().density)),
                        dark ? 0x26FFFFFF : 0x14000000);
                card.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), bg, rounded(Color.WHITE, 18)));
            }
        };
        syncCallbacks.add(update);
        update.run();

        card.setOnClickListener(v -> {
            Icons.pop(icon);
            if (q.toggle != null) {
                q.toggle.set(!q.toggle.get());
                syncState();
            } else if (q.onClick != null) {
                q.onClick.run();
            }
        });
        return card;
    }

    private LinearLayout buildLandingGroups() {
        LinearLayout container = new LinearLayout(getContext());
        container.setOrientation(LinearLayout.VERTICAL);

        String lastGroup = "\0";
        LinearLayout currentCard = null;
        int indexInGroup = 0;

        for (Section s : sections) {
            String grp = s.groupTitle;
            if (currentCard == null || !TextUtils.equals(grp, lastGroup)) {
                lastGroup = grp;
                indexInGroup = 0;
                if (grp != null && !grp.isEmpty()) {
                    TextView header = text(grp, 11, subColor, true);
                    header.setLetterSpacing(0.04f);
                    header.setPadding(dp(6), dp(18), dp(6), dp(8));
                    container.addView(header);
                } else {
                    View gap = new View(getContext());
                    container.addView(gap, new LinearLayout.LayoutParams(1, dp(16)));
                }
                currentCard = new LinearLayout(getContext());
                currentCard.setOrientation(LinearLayout.VERTICAL);
                currentCard.setBackground(cardSurface(20));
                currentCard.setClipToOutline(true);
                container.addView(currentCard, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            if (indexInGroup > 0) currentCard.addView(divider(66));
            currentCard.addView(buildLandingEntry(s));
            indexInGroup++;
        }
        container.addView(buildTelegramCard());
        container.addView(buildInstagramCard());
        return container;
    }

    /** Opens @llllllz0 directly in Telegram when installed, otherwise falls back to Vt.g(0). */
    private void openTelegram() {
        try {
            Intent tg = new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=llllllz0"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (tg.resolveActivity(getContext().getPackageManager()) != null) {
                getContext().startActivity(tg);
                return;
            }
        } catch (Throwable ignored) { }
        openUrl(venista.app.sec.Vt.g(0));
    }

    /** Styled Telegram channel card matching SAFSATA's dark UI, blue accents, and SF-style font. */
    private View buildTelegramCard() {
        boolean ar = isArabic()
                || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        int[] gradColors = dark ? new int[]{0xFF0E1D31, 0xFF0A1424} : new int[]{0xFFEBF5FF, 0xFFDCEEFF};
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, gradColors);
        bg.setCornerRadius(dp(20));
        bg.setStroke(Math.max(1, Math.round(0.9f * getResources().getDisplayMetrics().density)),
                dark ? 0x552AABEE : 0x440088CC);
        card.setBackground(new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x262AABEE : 0x1A0088CC), bg, rounded(Color.WHITE, 20)));
        card.setClipToOutline(true);
        attachPressScale(card);

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        final ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(telegramBadgeIcon());
        top.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout meta = new LinearLayout(getContext());
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.setMarginStart(dp(13));
        meta.setLayoutParams(mlp);

        TextView title = text(
                ar ? "قناة Telegram الرسمية" : "Official Telegram Channel",
                15, dark ? Color.WHITE : 0xFF0B192C, true);
        title.setTypeface(tfMedium, Typeface.BOLD);
        meta.addView(title);

        TextView handle = text("@llllllz0", 12, dark ? 0xFF58C4FF : 0xFF0077B6, false);
        handle.setTextDirection(View.TEXT_DIRECTION_LTR);
        handle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(2);
        meta.addView(handle, hlp);

        top.addView(meta);
        card.addView(top);

        TextView desc = text(
                ar ? "تابع آخر التحديثات والإصدارات الجديدة مباشرة" : "Follow the latest updates and releases directly",
                12, dark ? 0xFFB8CDE0 : 0xFF425B76, false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(10);
        card.addView(desc, dlp);

        TextView btn = text(
                ar ? "انضم إلى قناتنا على Telegram" : "Join our Telegram Channel",
                14, Color.WHITE, true);
        btn.setTypeface(tfMedium, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable btnBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF2AABEE, 0xFF007AFF});
        btnBg.setCornerRadius(dp(14));
        btn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), btnBg, rounded(Color.WHITE, 14)));
        attachPressScale(btn);
        btn.setOnClickListener(v -> { Icons.pop(icon); openTelegram(); });

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(14);
        card.addView(btn, blp);

        card.setOnClickListener(v -> { Icons.pop(icon); openTelegram(); });

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(18);
        card.setLayoutParams(clp);
        return card;
    }

    /** Opens @_eufx inside the host app when possible, else falls back to full Vt.g(1) URL. */
    private void openInstagram() {
        String url = venista.app.sec.Vt.g(1); // https://www.instagram.com/_eufx?jplx=YTB5NXE2bGppMmQ=
        String pkg = getContext().getPackageName();
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            return;
        } catch (Throwable ignored) { }
        try {
            String path = url;
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            String user = path.substring(path.lastIndexOf('/') + 1);
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("instagram://user?username=" + user))
                    .setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            return;
        } catch (Throwable ignored) { }
        openUrl(url);
    }

    /** Styled Instagram card matching buildTelegramCard() dimensions, spacing, radius, and font. */
    private View buildInstagramCard() {
        boolean ar = isArabic()
                || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        int[] gradColors = dark ? new int[]{0xFF231326, 0xFF140D1B} : new int[]{0xFFFFF1F6, 0xFFF7E9FF};
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, gradColors);
        bg.setCornerRadius(dp(20));
        bg.setStroke(Math.max(1, Math.round(0.9f * getResources().getDisplayMetrics().density)),
                dark ? 0x55DD2A7B : 0x44C13584);
        card.setBackground(new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x26DD2A7B : 0x1AC13584), bg, rounded(Color.WHITE, 20)));
        card.setClipToOutline(true);
        attachPressScale(card);

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        final ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(instagramBadgeIcon());
        top.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout meta = new LinearLayout(getContext());
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.setMarginStart(dp(13));
        meta.setLayoutParams(mlp);

        TextView title = text("Instagram", 15, dark ? Color.WHITE : 0xFF2B1126, true);
        title.setTypeface(tfMedium, Typeface.BOLD);
        meta.addView(title);

        TextView handle = text("@_eufx", 12, dark ? 0xFFFF8BB3 : 0xFFB02266, false);
        handle.setTextDirection(View.TEXT_DIRECTION_LTR);
        handle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(2);
        meta.addView(handle, hlp);

        top.addView(meta);
        card.addView(top);

        TextView desc = text(
                ar ? "تواصل وتابع حسابنا الرسمي على Instagram" : "Follow our official Instagram account",
                12, dark ? 0xFFD9C0CE : 0xFF6B4157, false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(10);
        card.addView(desc, dlp);

        TextView btn = text(
                ar ? "تابعنا على Instagram" : "Follow on Instagram",
                14, Color.WHITE, true);
        btn.setTypeface(tfMedium, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable btnBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFFF58529, 0xFFDD2A7B, 0xFF8134AF});
        btnBg.setCornerRadius(dp(14));
        btn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), btnBg, rounded(Color.WHITE, 14)));
        attachPressScale(btn);
        btn.setOnClickListener(v -> { Icons.pop(icon); openInstagram(); });

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(14);
        card.addView(btn, blp);

        card.setOnClickListener(v -> { Icons.pop(icon); openInstagram(); });

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(12);
        card.setLayoutParams(clp);
        return card;
    }

    private static Drawable instagramBadgeIcon() {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                stroke.setStyle(Paint.Style.STROKE);
                stroke.setColor(Color.WHITE);
                dot.setColor(Color.WHITE);
            }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h);
                android.graphics.RadialGradient g = new android.graphics.RadialGradient(
                        w * 0.30f, h * 0.82f, s * 0.95f,
                        new int[]{0xFFFEDA77, 0xFFF58529, 0xFFDD2A7B, 0xFF8134AF, 0xFF515BD4},
                        new float[]{0f, 0.25f, 0.50f, 0.75f, 1f},
                        android.graphics.Shader.TileMode.CLAMP);
                p.setShader(g);
                c.drawRoundRect(new RectF(w * 0.04f, h * 0.04f, w * 0.96f, h * 0.96f),
                        s * 0.28f, s * 0.28f, p);
                stroke.setStrokeWidth(s * 0.075f);
                c.drawRoundRect(new RectF(w * 0.25f, h * 0.25f, w * 0.75f, h * 0.75f),
                        s * 0.16f, s * 0.16f, stroke);
                c.drawCircle(w / 2f, h / 2f, s * 0.145f, stroke);
                c.drawCircle(w * 0.70f, h * 0.30f, s * 0.045f, dot);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** Crisp circular Telegram paper-plane icon with blue gradient and subtle sheen. */
    private static Drawable telegramBadgeIcon() {
        return new Drawable() {
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path plane = new Path();
            private final Path wing = new Path();
            private float lastSize = -1f;

            {
                fg.setColor(Color.WHITE);
                shadow.setColor(0x30000000);
            }

            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h), cx = w / 2f, cy = h / 2f, r = s / 2f;
                if (s <= 0) return;
                if (s != lastSize) {
                    lastSize = s;
                    bg.setShader(new LinearGradient(0, 0, 0, h, 0xFF37BBFE, 0xFF0088CC, Shader.TileMode.CLAMP));
                    sheen.setShader(new LinearGradient(0, 0, 0, h * 0.55f,
                            new int[]{0x40FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                    plane.reset();
                    float R = s * 0.77f, T = s * 0.30f;
                    plane.moveTo(R, T);
                    plane.lineTo(s * 0.21f, s * 0.52f);
                    plane.lineTo(s * 0.39f, s * 0.59f);
                    plane.lineTo(s * 0.41f, s * 0.74f);
                    plane.lineTo(s * 0.50f, s * 0.65f);
                    plane.lineTo(s * 0.66f, s * 0.76f);
                    plane.close();
                    wing.reset();
                    wing.moveTo(R, T);
                    wing.lineTo(s * 0.39f, s * 0.59f);
                    wing.lineTo(s * 0.50f, s * 0.65f);
                    wing.close();
                }
                c.drawCircle(cx, cy, r, bg);
                c.drawCircle(cx, cy, r, sheen);
                c.drawPath(plane, fg);
                c.drawPath(wing, shadow);
            }

            @Override public void setAlpha(int a) { bg.setAlpha(a); sheen.setAlpha(a); fg.setAlpha(a); shadow.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter cf) { fg.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private View buildLandingEntry(final Section s) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setMinimumHeight(dp(62));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), null, new ColorDrawable(Color.WHITE)));
        attachPressScale(row);

        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(s.icon != null ? s.icon : Icons.of(getContext(), R.string.ifl_ui_general));
        row.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout texts = new LinearLayout(getContext());
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(14));
        tlp.setMarginEnd(dp(10));
        row.addView(texts, tlp);

        TextView t = text(s.title, 15, textColor, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);

        if (s.subtitle != null && !s.subtitle.isEmpty()) {
            TextView sub = text(s.subtitle, 12, subColor, false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(2);
            texts.addView(sub, slp);
        }

        TextView count = text(String.valueOf(s.rows.size()), 12, subColor, false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginEnd(dp(6));
        row.addView(count, clp);

        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        ImageView arrow = new ImageView(getContext());
        arrow.setImageDrawable(Icons.chevron(rtl, subColor));
        row.addView(arrow, new LinearLayout.LayoutParams(dp(16), dp(16)));

        row.setOnClickListener(v -> { Icons.pop(icon); showSection(s); });
        return row;
    }

    private View buildDock() {
        LinearLayout dock = new LinearLayout(getContext());
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(6), dp(6), dp(6), dp(6));
        dock.setElevation(dp(10));

        GradientDrawable bg = rounded(dark ? 0xF21C1C1E : 0xF5FFFFFF, 26);
        bg.setStroke(Math.max(1, Math.round(0.7f * getResources().getDisplayMetrics().density)),
                dark ? 0x33FFFFFF : 0x1A000000);
        dock.setBackground(bg);

        for (final DockItem item : dockItems) {
            LinearLayout btn = new LinearLayout(getContext());
            btn.setOrientation(LinearLayout.VERTICAL);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(6), dp(7), dp(6), dp(7));
            int itemTint = item.active ? blendAlpha(accentColor, dark ? 0x33 : 0x1C) : Color.TRANSPARENT;
            GradientDrawable pill = rounded(itemTint, 20);
            btn.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), pill, rounded(Color.WHITE, 20)));
            attachPressScale(btn);

            int fg = item.active ? accentColor : subColor;
            ImageView ic = new ImageView(getContext());
            ic.setImageDrawable(Icons.dockIcon(item.iconKey, fg, item.active));
            btn.addView(ic, new LinearLayout.LayoutParams(dp(20), dp(20)));

            TextView lbl = text(item.label, 10, fg, item.active);
            lbl.setSingleLine(true);
            lbl.setGravity(Gravity.CENTER);
            lbl.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = dp(3);
            btn.addView(lbl, llp);

            btn.setOnClickListener(v -> {
                Icons.pop(ic);
                if (item.onClick != null) item.onClick.run();
            });
            dock.addView(btn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return dock;
    }

    private View buildBackRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor),
                rounded(dark ? 0x1F0A84FF : 0x14007AFF, 12), rounded(Color.WHITE, 12)));
        attachPressScale(row);

        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        ImageView arrow = new ImageView(getContext());
        arrow.setImageDrawable(Icons.backChevron(rtl, accentColor));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(18), dp(18));
        alp.setMarginEnd(dp(6));
        row.addView(arrow, alp);

        TextView t = text(Txt.s(R.string.ifl_back), 15, accentColor, true);
        row.addView(t);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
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

    /** Resets search and returns to the main grouped category list. */
    public void goHome() {
        if (!paginated) return;
        if (search != null && search.getText().length() > 0) search.setText("");
        showLanding();
    }

    private void showLanding() {
        if (!paginated) return;
        landing.setVisibility(VISIBLE);
        if (quickContainer != null) quickContainer.setVisibility(VISIBLE);
        backRow.setVisibility(GONE);
        empty.setVisibility(GONE);
        for (Section s : sections) s.show(false);
        scrollTo(0, 0);
    }

    private void showSection(Section target) {
        if (!paginated) return;
        landing.setVisibility(GONE);
        if (quickContainer != null) quickContainer.setVisibility(GONE);
        backRow.setVisibility(VISIBLE);
        empty.setVisibility(GONE);
        for (Section s : sections) s.show(s == target);
        scrollTo(0, 0);
    }

    private void onSearch(String query) {
        String q = query.trim().toLowerCase(Locale.getDefault());
        if (paginated && q.isEmpty()) { showLanding(); return; }
        if (paginated) {
            landing.setVisibility(GONE);
            if (quickContainer != null) quickContainer.setVisibility(GONE);
            backRow.setVisibility(VISIBLE);
        }
        int shown = 0;
        for (Section s : sections) shown += s.filter(q);
        empty.setVisibility(shown == 0 ? VISIBLE : GONE);
    }

    public final class Section {
        private final String title;
        private final Drawable icon;
        private String groupTitle;
        private String subtitle;
        private final TextView label;
        private final LinearLayout card;
        private final List<Row> rows = new ArrayList<>();

        private Section(String title, Drawable icon) {
            this.title = title;
            this.icon = icon;
            label = text(title, 12, subColor, true);
            label.setLetterSpacing(0.03f);
            label.setPadding(dp(8), dp(18), dp(8), dp(8));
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
            ImageView arrow = new ImageView(getContext());
            arrow.setImageDrawable(Icons.chevron(rtl, subColor));
            row.view.addView(arrow, new LinearLayout.LayoutParams(dp(16), dp(16)));
            return add(row);
        }

        public Row toggle(Drawable icon, int titleRes, int descRes, Toggle toggle) {
            Row row = new Row(icon, titleRes, descRes);
            final Switch sw = new Switch(getContext());
            sw.setChecked(toggle.get());
            sw.setClickable(false);
            sw.setFocusable(false);
            sw.setShowText(false);
            sw.setSwitchMinWidth(dp(48));
            int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new ColorStateList(states, new int[]{Color.WHITE, Color.WHITE}));
            sw.setTrackTintList(new ColorStateList(states, new int[]{switchOnColor, switchOffColor}));
            row.view.addView(sw);
            syncCallbacks.add(() -> sw.setChecked(toggle.get()));
            row.view.setOnClickListener(v -> {
                toggle.set(!toggle.get());
                syncState();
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
            view.setMinimumHeight(dp(62));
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
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.topMargin = dp(2);
                desc.setLayoutParams(dlp);
            }
            texts.addView(desc);
            view.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        public void setDescription(String value) {
            desc.setText(value);
            desc.setVisibility(View.VISIBLE);
        }

        public void setTitle(int res) {
            title.setText(Txt.s(res));
        }

        public void setTitle(String value) {
            title.setText(value);
        }

        private String haystack() {
            return (title.getText() + " " + desc.getText()).toLowerCase(Locale.getDefault());
        }
    }

    /** Wraps existing vector drawables in a soft rounded squircle badge matching the design system. */
    public Drawable plain(int res) {
        Drawable d = getContext().getDrawable(res);
        int bgTint = dark ? 0x240A84FF : 0x16007AFF;
        return Icons.plainIcon(d, bgTint, accentColor);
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(0.6f * getResources().getDisplayMetrics().density)));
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
        g.setStroke(Math.max(1, Math.round(0.6f * getResources().getDisplayMetrics().density)),
                dark ? 0x26FFFFFF : 0x14000000);
        return g;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private static int blendAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static final class QuickTile {
        final Drawable iconOn, iconOff;
        final int accentHex;
        final String title, statusOn, statusOff;
        final Toggle toggle;
        final TextProvider statusProvider;
        final Runnable onClick;
        final boolean ltrStatus;

        QuickTile(Drawable iconOn, Drawable iconOff, int accentHex, String title,
                  String statusOn, String statusOff, Toggle toggle,
                  TextProvider statusProvider, Runnable onClick, boolean ltrStatus) {
            this.iconOn = iconOn;
            this.iconOff = iconOff;
            this.accentHex = accentHex;
            this.title = title;
            this.statusOn = statusOn;
            this.statusOff = statusOff;
            this.toggle = toggle;
            this.statusProvider = statusProvider;
            this.onClick = onClick;
            this.ltrStatus = ltrStatus;
        }
    }

    private static final class DockItem {
        final String iconKey, label;
        final boolean active;
        final Runnable onClick;

        DockItem(String iconKey, String label, boolean active, Runnable onClick) {
            this.iconKey = iconKey;
            this.label = label;
            this.active = active;
            this.onClick = onClick;
        }
    }
}
