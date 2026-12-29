package venista.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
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
    private final SafsataStyle.Palette pal;
    private final int bgColor, textColor, subColor, cardColor, surfaceColor, dividerColor, strokeColor;
    private final int accentColor, accentSoftColor, rippleColor, switchOnColor, switchOffColor, inactiveDotColor;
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
    private Runnable onExitListener;
    private boolean paginated;
    // Header card references (scoped strictly to the top INSTAVION card for live Light/Dark sync).
    private boolean headerDark;
    private LinearLayout headerCard;
    private LuxuryGoldCardDrawable headerCardBg;
    private LuxuryVBadgeDrawable headerVBadge;
    private TextView headerTitle;
    private TextView headerVersion;
    private ImageView headerExitBtn;
    private View headerDivider;
    private TextView headerTagline;
    private String headerVersionText;

    public MenuView(Context c, boolean dark, String version) {
        super(c);
        this.dark = dark;
        this.version = version;
        this.pal = SafsataStyle.palette(dark);

        bgColor = pal.bg;
        cardColor = pal.card;
        surfaceColor = pal.surface;
        dividerColor = pal.divider;
        strokeColor = pal.stroke;
        textColor = pal.text;
        subColor = pal.sub;
        accentColor = pal.accent;
        accentSoftColor = pal.accentSoft;
        rippleColor = pal.ripple;
        switchOnColor = pal.accent;
        switchOffColor = pal.switchOff;
        inactiveDotColor = dark ? 0xFF47443E : 0xFFC5C0B8;

        tfRegular = SafsataStyle.typeface(false);
        tfMedium = SafsataStyle.typeface(true);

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

        empty = text(Txt.s(R.string.ifl_ui_no_results), 14, subColor, false);
        empty.setGravity(Gravity.CENTER);
        empty.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        empty.setPadding(0, dp(36), 0, 0);
        empty.setVisibility(GONE);
        column.addView(empty);
    }

    private View header() {
        headerDark = dark;
        headerCard = new LinearLayout(getContext());
        headerCard.setOrientation(LinearLayout.VERTICAL);
        headerCard.setPadding(dp(16), dp(16), dp(16), dp(14));
        headerCardBg = new LuxuryGoldCardDrawable(dp(SafsataStyle.R_CARD), dark, SafsataStyle.isRtl(getContext()));
        headerCard.setBackground(headerCardBg);
        headerCard.setClipToOutline(true);

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(getContext());
        headerVBadge = new LuxuryVBadgeDrawable(dark);
        logo.setImageDrawable(headerVBadge);
        logo.setContentDescription("INSTAVION");
        top.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout titleBox = new LinearLayout(getContext());
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tblp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tblp.setMarginStart(dp(12));
        tblp.setMarginEnd(dp(8));
        titleBox.setLayoutParams(tblp);

        headerTitle = text("INSTAVION", 19, dark ? 0xFFF0C649 : 0xFFB8860B, true);
        headerTitle.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        headerTitle.setLetterSpacing(0.09f);
        headerTitle.setSingleLine(true);
        headerTitle.setEllipsize(TextUtils.TruncateAt.END);
        headerTitle.setTextDirection(View.TEXT_DIRECTION_LTR);
        headerTitle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        headerTitle.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                applyTitleGoldShader(headerTitle, headerDark);
            }
        });
        headerTitle.setOnClickListener(v -> openTelegram());
        titleBox.addView(headerTitle);

        headerVersionText = null;
        if (version != null) {
            String vt = version.trim();
            if (!vt.isEmpty() && !vt.contains("_iflver_") && !vt.contains("_igver_")
                    && !vt.toUpperCase(java.util.Locale.ROOT).contains("NOT_PROD_MODE")) {
                headerVersionText = vt;
                headerVersion = text(vt, 11, dark ? 0xFFC8BFA8 : 0xFF524634, false);
                headerVersion.setSingleLine(true);
                headerVersion.setEllipsize(TextUtils.TruncateAt.END);
                headerVersion.setLetterSpacing(0.02f);
                headerVersion.setTextDirection(View.TEXT_DIRECTION_LTR);
                headerVersion.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vlp.topMargin = dp(2);
                titleBox.addView(headerVersion, vlp);
            }
        }
        top.addView(titleBox);

        headerExitBtn = new ImageView(getContext());
        int ePad = dp(9);
        headerExitBtn.setPadding(ePad, ePad, ePad, ePad);
        headerExitBtn.setContentDescription(SafsataStyle.isArabic() ? "رجوع إلى Instagram" : "Back to Instagram");
        headerExitBtn.setOnClickListener(v -> {
            SafsataStyle.applyTapFeedback(v);
            if (onExitListener != null) {
                onExitListener.run();
            } else if (getContext() instanceof android.app.Activity) {
                ((android.app.Activity) getContext()).finish();
            }
        });
        top.addView(headerExitBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        headerCard.addView(top);

        headerDivider = new View(getContext());
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.hairlinePx(getContext()));
        lineLp.topMargin = dp(12);
        headerCard.addView(headerDivider, lineLp);

        headerTagline = text("عالمك، بطريقتك.", 12, dark ? 0xFFDFCFA6 : 0xFF3E311E, true);
        headerTagline.setTextDirection(View.TEXT_DIRECTION_RTL);
        headerTagline.setGravity(Gravity.CENTER);
        headerTagline.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        headerTagline.setSingleLine(true);
        headerTagline.setEllipsize(TextUtils.TruncateAt.END);
        headerTagline.setPadding(0, dp(9), 0, 0);
        headerCard.addView(headerTagline);

        applyHeaderTheme(dark);
        return headerCard;
    }

    /** Applies the luxury Black & Gold / Ivory & Gold theme strictly to the top INSTAVION card. */
    private void applyHeaderTheme(boolean isDark) {
        headerDark = isDark;
        if (headerCardBg != null) {
            headerCardBg.setDark(isDark);
        }
        if (headerVBadge != null) {
            headerVBadge.setDark(isDark);
        }
        if (headerTitle != null) {
            int fallbackGold = isDark ? 0xFFF0C649 : 0xFFB8860B;
            headerTitle.setTextColor(fallbackGold);
            headerTitle.setShadowLayer(
                    dp(isDark ? 6 : 2),
                    0f,
                    isDark ? dp(1) : 1f,
                    isDark ? 0x66000000 : 0x268A6212);
            applyTitleGoldShader(headerTitle, isDark);
        }
        if (headerVersion != null && headerVersionText != null) {
            int verColor = isDark ? 0xFFCAC2B2 : 0xFF4D4231;
            int dotGold = isDark ? 0xFFF0C649 : 0xFFB8860B;
            headerVersion.setTextColor(verColor);
            int dotIdx = headerVersionText.indexOf('•');
            if (dotIdx >= 0) {
                SpannableString span = new SpannableString(headerVersionText);
                span.setSpan(new ForegroundColorSpan(dotGold), dotIdx, dotIdx + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                headerVersion.setText(span);
            } else {
                headerVersion.setText(headerVersionText);
            }
        }
        if (headerExitBtn != null) {
            boolean rtl = SafsataStyle.isRtl(getContext());
            int iconColor = isDark ? 0xFFE8C666 : 0xFF7A5810;
            headerExitBtn.setImageDrawable(Icons.backChevron(rtl, iconColor));
            GradientDrawable btnBg = new GradientDrawable();
            btnBg.setShape(GradientDrawable.RECTANGLE);
            btnBg.setCornerRadius(dp(SafsataStyle.R_BTN_SM));
            btnBg.setColor(isDark ? 0x18D4AF37 : 0x14B88924);
            btnBg.setStroke(SafsataStyle.strokePx(getContext()), isDark ? 0x4DD4AF37 : 0x40A87E24);
            headerExitBtn.setBackground(SafsataStyle.ripple(getContext(), btnBg, SafsataStyle.R_BTN_SM, isDark));
        }
        if (headerDivider != null) {
            GradientDrawable lineBg = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    isDark
                            ? new int[]{0x00D4AF37, 0x66E4BF5A, 0x00D4AF37}
                            : new int[]{0x00B88924, 0x55A87E24, 0x00B88924});
            headerDivider.setBackground(lineBg);
        }
        if (headerTagline != null) {
            headerTagline.setTextColor(isDark ? 0xFFDFCFA6 : 0xFF3E311E);
            headerTagline.setShadowLayer(
                    isDark ? dp(3) : 0f,
                    0f,
                    isDark ? 1f : 0f,
                    isDark ? 0x44000000 : Color.TRANSPARENT);
        }
    }

    private void applyTitleGoldShader(TextView titleView, boolean isDark) {
        if (titleView == null) return;
        int w = titleView.getWidth();
        int h = titleView.getHeight();
        if (w <= 0 || h <= 0) return;
        CharSequence cs = titleView.getText();
        float textW = cs == null ? w : Math.max(1f, titleView.getPaint().measureText(cs, 0, cs.length()));
        int[] colors = isDark
                ? new int[]{0xFFFFF2BC, 0xFFF0C649, 0xFFC99316, 0xFFF8DB73}
                : new int[]{0xFFD49E1A, 0xFF996B04, 0xFFB8860B, 0xFFD19B1C};
        float[] stops = new float[]{0f, 0.38f, 0.72f, 1f};
        LinearGradient shader = new LinearGradient(0f, 0f, textW, h, colors, stops, Shader.TileMode.CLAMP);
        titleView.getPaint().setShader(shader);
        titleView.invalidate();
    }

    private void syncHeaderThemeIfNeeded() {
        boolean nowDark = SafsataStyle.isDark(getContext());
        if (nowDark != headerDark) {
            applyHeaderTheme(nowDark);
        }
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        syncHeaderThemeIfNeeded();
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
        searchContainer.setBackground(SafsataStyle.roundedBg(
                cardColor, dp(SafsataStyle.R_BTN_SM), strokeColor, SafsataStyle.strokePx(getContext())));

        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(Icons.searchIcon(accentColor));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(17), dp(17));
        ilp.setMarginEnd(dp(10));
        searchContainer.addView(icon, ilp);

        search = new EditText(getContext());
        search.setSingleLine(true);
        search.setBackground(null);
        search.setHint(Txt.s(R.string.ifl_ui_search));
        search.setHintTextColor(subColor);
        search.setTextColor(textColor);
        search.setTextSize(13.5f);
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

    /** Sets the action invoked by the header back button to return directly to Instagram. */
    public void setOnExitListener(Runnable listener) {
        this.onExitListener = listener;
    }

    public Section section(int titleRes) {
        return section(titleRes, null);
    }

    public Section section(int titleRes, Drawable icon) {
        return section(Txt.s(titleRes), icon);
    }

    public Section section(String title, Drawable icon) {
        Section s = new Section(title, icon);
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
        syncHeaderThemeIfNeeded();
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

        TextView label = text(safeUiText(R.string.ifl_ui_quick_controls, "QUICK CONTROLS", "التحكم السريع"), 11, accentColor, true);
        label.setPadding(dp(6), 0, dp(6), dp(8));
        label.setLetterSpacing(0.05f);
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

        final GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(SafsataStyle.R_CARD));
        card.setBackground(SafsataStyle.ripple(getContext(), cardBg, SafsataStyle.R_CARD, dark));
        card.setElevation(dp(dark ? 2 : 3));

        final float[] animVal = new float[]{q.toggle != null && q.toggle.get() ? 1f : 0f};
        final ValueAnimator[] animRef = new ValueAnimator[1];
        final Runnable paintState = () -> {
            if (q.toggle != null) {
                float t = animVal[0];
                int bgFill = SafsataStyle.blend(cardColor, accentColor, t * (dark ? 0.16f : 0.10f));
                int stColor = SafsataStyle.blend(strokeColor, accentColor, t * (dark ? 0.85f : 0.72f));
                cardBg.setColor(bgFill);
                cardBg.setStroke(SafsataStyle.strokePx(getContext()), stColor);
                status.setTextColor(SafsataStyle.blend(subColor, accentColor, t));
                dot.setBackground(rounded(SafsataStyle.blend(inactiveDotColor, accentColor, t), 99));
            }
        };

        final Runnable update = () -> {
            if (q.toggle != null) {
                boolean on = q.toggle.get();
                icon.setImageDrawable(on ? q.iconOn : q.iconOff);
                status.setText(on ? q.statusOn : q.statusOff);
                float target = on ? 1f : 0f;
                if (Math.abs(animVal[0] - target) > 0.01f && card.isAttachedToWindow()) {
                    if (animRef[0] != null) animRef[0].cancel();
                    ValueAnimator va = ValueAnimator.ofFloat(animVal[0], target);
                    va.setDuration(200L);
                    va.setInterpolator(new DecelerateInterpolator());
                    va.addUpdateListener(a -> {
                        animVal[0] = (float) a.getAnimatedValue();
                        paintState.run();
                    });
                    animRef[0] = va;
                    va.start();
                } else {
                    animVal[0] = target;
                    paintState.run();
                }
            } else {
                icon.setImageDrawable(q.iconOn);
                String text = q.statusProvider != null ? q.statusProvider.get() : "";
                status.setText(text);
                status.setTextColor(subColor);
                dot.setBackground(rounded(accentColor, 99));
                cardBg.setColor(cardColor);
                cardBg.setStroke(SafsataStyle.strokePx(getContext()), strokeColor);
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
                    TextView header = text(grp, 11, accentColor, true);
                    header.setLetterSpacing(0.05f);
                    header.setPadding(dp(6), dp(18), dp(6), dp(8));
                    container.addView(header);
                } else {
                    View gap = new View(getContext());
                    container.addView(gap, new LinearLayout.LayoutParams(1, dp(16)));
                }
                currentCard = new LinearLayout(getContext());
                currentCard.setOrientation(LinearLayout.VERTICAL);
                currentCard.setBackground(cardSurface(SafsataStyle.R_CARD));
                currentCard.setElevation(dp(dark ? 2 : 3));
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

    /** Calm luxury Telegram channel card matching SAFSATA ULTRA LUXURY. */
    private View buildTelegramCard() {
        boolean ar = isArabic()
                || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(SafsataStyle.ripple(getContext(),
                cardSurface(SafsataStyle.R_CARD), SafsataStyle.R_CARD, dark));
        card.setClipToOutline(true);
        attachPressScale(card);

        final ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(telegramBadgeIcon(dark));
        card.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout meta = new LinearLayout(getContext());
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.setMarginStart(dp(12));
        mlp.setMarginEnd(dp(10));
        meta.setLayoutParams(mlp);

        TextView title = text(ar ? "قناة Telegram الرسمية" : "Official Telegram", 14, textColor, true);
        meta.addView(title);
        TextView handle = text("@llllllz0", 11, subColor, false);
        handle.setTextDirection(View.TEXT_DIRECTION_LTR);
        handle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(2);
        meta.addView(handle, hlp);
        card.addView(meta);

        TextView btn = text(ar ? "انضمام" : "Join", 12, dark ? 0xFF161108 : Color.WHITE, true);
        btn.setPadding(dp(14), dp(7), dp(14), dp(7));
        btn.setBackground(SafsataStyle.goldGradientBg(getContext(), dark, 10, 0, 0));
        card.addView(btn);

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

    /** Calm luxury Instagram card matching buildTelegramCard(). */
    private View buildInstagramCard() {
        boolean ar = isArabic()
                || getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(SafsataStyle.ripple(getContext(),
                cardSurface(SafsataStyle.R_CARD), SafsataStyle.R_CARD, dark));
        card.setClipToOutline(true);
        attachPressScale(card);

        final ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(instagramBadgeIcon(dark));
        card.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout meta = new LinearLayout(getContext());
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        mlp.setMarginStart(dp(12));
        mlp.setMarginEnd(dp(10));
        meta.setLayoutParams(mlp);

        TextView title = text("Instagram", 14, textColor, true);
        meta.addView(title);
        TextView handle = text("@_eufx", 11, subColor, false);
        handle.setTextDirection(View.TEXT_DIRECTION_LTR);
        handle.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(2);
        meta.addView(handle, hlp);
        card.addView(meta);

        TextView btn = text(ar ? "متابعة" : "Follow", 12, accentColor, true);
        btn.setPadding(dp(13), dp(7), dp(13), dp(7));
        btn.setBackground(SafsataStyle.roundedBg(accentSoftColor, dp(10),
                SafsataStyle.withAlpha(accentColor, dark ? 0x55 : 0x35), SafsataStyle.hairlinePx(getContext())));
        card.addView(btn);

        card.setOnClickListener(v -> { Icons.pop(icon); openInstagram(); });

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        card.setLayoutParams(clp);
        return card;
    }

    private static Drawable instagramBadgeIcon(final boolean dark) {
        return new Drawable() {
            final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            final RectF outer = new RectF();
            final RectF inner = new RectF();
            {
                border.setStyle(Paint.Style.STROKE);
                stroke.setStyle(Paint.Style.STROKE);
            }
            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h);
                if (s <= 0f) return;
                bg.setShader(new LinearGradient(0, 0, w, h,
                        dark ? new int[]{0xFF1F1A11, 0xFF0E0C08} : new int[]{0xFFFFFCF3, 0xFFEDE1C5},
                        null, Shader.TileMode.CLAMP));
                border.setColor(dark ? 0x88F0C649 : 0x77B8860B);
                border.setStrokeWidth(Math.max(1f, s * 0.038f));
                int fg = dark ? 0xFFF0C649 : 0xFFB8860B;
                stroke.setColor(fg);
                dot.setColor(fg);
                float pad = s * 0.04f;
                outer.set(pad, pad, w - pad, h - pad);
                c.drawRoundRect(outer, s * 0.28f, s * 0.28f, bg);
                c.drawRoundRect(outer, s * 0.28f, s * 0.28f, border);
                stroke.setStrokeWidth(s * 0.068f);
                inner.set(w * 0.26f, h * 0.26f, w * 0.74f, h * 0.74f);
                c.drawRoundRect(inner, s * 0.15f, s * 0.15f, stroke);
                c.drawCircle(w / 2f, h / 2f, s * 0.135f, stroke);
                c.drawCircle(w * 0.68f, h * 0.32f, s * 0.042f, dot);
            }
            @Override public void setAlpha(int a) { bg.setAlpha(a); border.setAlpha(a); stroke.setAlpha(a); dot.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter cf) { stroke.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /** Crisp luxury gold-framed Telegram paper-plane icon matching INSTAVION identity. */
    private static Drawable telegramBadgeIcon(final boolean dark) {
        return new Drawable() {
            private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path plane = new Path();
            private final Path wing = new Path();
            private float lastSize = -1f;

            {
                border.setStyle(Paint.Style.STROKE);
            }

            @Override public void draw(Canvas c) {
                int w = getBounds().width(), h = getBounds().height();
                float s = Math.min(w, h), cx = w / 2f, cy = h / 2f, r = s / 2f;
                if (s <= 0) return;
                if (s != lastSize) {
                    lastSize = s;
                    bg.setShader(new LinearGradient(0, 0, w, h,
                            dark ? new int[]{0xFF231D12, 0xFF0E0C08} : new int[]{0xFFFFFCF3, 0xFFEDE1C5},
                            null, Shader.TileMode.CLAMP));
                    border.setColor(dark ? 0x88F0C649 : 0x77B8860B);
                    border.setStrokeWidth(Math.max(1f, s * 0.038f));
                    fg.setColor(dark ? 0xFFF0C649 : 0xFFB8860B);
                    shadow.setColor(dark ? 0x44000000 : 0x227A5810);
                    plane.reset();
                    float R = s * 0.75f, T = s * 0.30f;
                    plane.moveTo(R, T);
                    plane.lineTo(s * 0.22f, s * 0.51f);
                    plane.lineTo(s * 0.39f, s * 0.58f);
                    plane.lineTo(s * 0.41f, s * 0.73f);
                    plane.lineTo(s * 0.50f, s * 0.64f);
                    plane.lineTo(s * 0.65f, s * 0.74f);
                    plane.close();
                    wing.reset();
                    wing.moveTo(R, T);
                    wing.lineTo(s * 0.39f, s * 0.58f);
                    wing.lineTo(s * 0.50f, s * 0.64f);
                    wing.close();
                }
                float rad = r - border.getStrokeWidth() * 0.5f;
                c.drawCircle(cx, cy, rad, bg);
                c.drawCircle(cx, cy, rad, border);
                c.drawPath(plane, fg);
                c.drawPath(wing, shadow);
            }

            @Override public void setAlpha(int a) { bg.setAlpha(a); border.setAlpha(a); fg.setAlpha(a); shadow.setAlpha(a); }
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

        final TextView count = text(String.valueOf(s.itemCount()), 11.5f, accentColor, true);
        count.setPadding(dp(8), dp(2), dp(8), dp(2));
        count.setBackground(SafsataStyle.roundedBg(accentSoftColor, dp(99), 0, 0));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginEnd(dp(8));
        row.addView(count, clp);
        syncCallbacks.add(() -> count.setText(String.valueOf(s.itemCount())));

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
        dock.setElevation(dp(8));

        GradientDrawable bg = SafsataStyle.roundedBg(
                dark ? 0xF2141311 : 0xF8FFFFFF,
                dp(22),
                dark ? 0x52D9AD36 : 0x47C69214,
                SafsataStyle.strokePx(getContext()));
        dock.setBackground(bg);

        for (final DockItem item : dockItems) {
            LinearLayout btn = new LinearLayout(getContext());
            btn.setOrientation(LinearLayout.VERTICAL);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(dp(6), dp(7), dp(6), dp(7));
            int itemTint = item.active ? accentSoftColor : Color.TRANSPARENT;
            GradientDrawable pill = rounded(itemTint, 16);
            btn.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), pill, rounded(Color.WHITE, 16)));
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
        row.setPadding(dp(12), dp(9), dp(14), dp(9));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor),
                rounded(accentSoftColor, 12), rounded(Color.WHITE, 12)));
        attachPressScale(row);

        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        ImageView arrow = new ImageView(getContext());
        arrow.setImageDrawable(Icons.backChevron(rtl, accentColor));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(18), dp(18));
        alp.setMarginEnd(dp(6));
        row.addView(arrow, alp);

        TextView t = text(Txt.s(R.string.ifl_back), 14, accentColor, true);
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
            label = text(title, 12.5f, accentColor, true);
            label.setLetterSpacing(0.03f);
            label.setPadding(dp(8), dp(18), dp(8), dp(8));
            card = new LinearLayout(getContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(cardSurface(SafsataStyle.R_CARD));
            card.setElevation(dp(dark ? 2 : 3));
            card.setClipToOutline(true);
            column.addView(label);
            column.addView(card);
        }

        private void show(boolean visible) {
            label.setVisibility(visible ? VISIBLE : GONE);
            card.setVisibility(visible ? VISIBLE : GONE);
        }

        private int itemCount() {
            int n = 0;
            for (Row r : rows) {
                if (r.isHeader) continue;
                if (r.isDependencySatisfied()) n++;
            }
            return n;
        }

        /** Adds a subtle sub-group label inside a section card (never counted as an item). */
        public void subHeader(String subTitle) {
            if (subTitle == null || subTitle.trim().isEmpty()) return;
            Row hdr = new Row(subTitle);
            if (!rows.isEmpty()) {
                View sep = divider(14);
                hdr.dividerAbove = sep;
                card.addView(sep);
            }
            rows.add(hdr);
            card.addView(hdr.view);
        }

        public Row action(Drawable icon, int titleRes, int descRes, Runnable run) {
            Row row = new Row(icon, titleRes, descRes);
            return wireAction(row, run);
        }

        public Row action(Drawable icon, String titleStr, String descStr, Runnable run) {
            Row row = new Row(icon, titleStr, descStr);
            return wireAction(row, run);
        }

        private Row wireAction(final Row row, final Runnable run) {
            row.view.setOnClickListener(v -> {
                Icons.pop(row.icon);
                run.run();
            });
            boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            ImageView arrow = new ImageView(getContext());
            arrow.setImageDrawable(Icons.chevron(rtl, accentColor));
            arrow.setAlpha(0.72f);
            row.view.addView(arrow, new LinearLayout.LayoutParams(dp(16), dp(16)));
            return add(row);
        }

        public Row toggle(Drawable icon, int titleRes, int descRes, final Toggle toggle) {
            Row row = new Row(icon, titleRes, descRes);
            return wireToggle(row, toggle);
        }

        public Row toggle(Drawable icon, String titleStr, String descStr, final Toggle toggle) {
            Row row = new Row(icon, titleStr, descStr);
            return wireToggle(row, toggle);
        }

        private Row wireToggle(final Row row, final Toggle toggle) {
            final boolean initial = toggle.get();
            final Switch sw = new Switch(getContext());
            sw.setSaveEnabled(false);
            sw.setChecked(initial);
            sw.setClickable(false);
            sw.setFocusable(false);
            sw.setShowText(false);
            sw.setSwitchMinWidth(dp(50));
            final int onThumb = dark ? 0xFF161108 : Color.WHITE;
            final int offThumb = dark ? 0xFFE5DED0 : Color.WHITE;
            final int[][] states = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new ColorStateList(states, new int[]{onThumb, offThumb}));
            sw.setTrackTintList(new ColorStateList(states, new int[]{switchOnColor, switchOffColor}));
            row.view.addView(sw);

            // Subtle start-edge gold indicator & animated active background wash.
            final ColorDrawable activeWash = new ColorDrawable(
                    SafsataStyle.withAlpha(accentColor, initial ? (dark ? 0x1E : 0x12) : 0));
            row.view.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(rippleColor), activeWash, new ColorDrawable(Color.WHITE)));

            final float[] animT = new float[]{initial ? 1f : 0f};
            final ValueAnimator[] rowAnim = new ValueAnimator[1];
            final Runnable paintRow = () -> {
                float t = animT[0];
                int washAlpha = Math.round((dark ? 0x1E : 0x12) * t);
                activeWash.setColor(SafsataStyle.withAlpha(accentColor, washAlpha));
                row.title.setTextColor(SafsataStyle.blend(textColor, accentColor, t * (dark ? 0.40f : 0.25f)));
            };
            paintRow.run();

            syncCallbacks.add(() -> {
                boolean now = toggle.get();
                if (sw.isChecked() != now) sw.setChecked(now);
                row.applyDependencyVisibility(now);
                float target = now ? 1f : 0f;
                if (Math.abs(animT[0] - target) > 0.01f && row.view.isAttachedToWindow()) {
                    if (rowAnim[0] != null) rowAnim[0].cancel();
                    ValueAnimator va = ValueAnimator.ofFloat(animT[0], target);
                    va.setDuration(220L);
                    va.setInterpolator(new DecelerateInterpolator());
                    va.addUpdateListener(a -> {
                        animT[0] = (float) a.getAnimatedValue();
                        paintRow.run();
                    });
                    rowAnim[0] = va;
                    va.start();
                } else {
                    animT[0] = target;
                    paintRow.run();
                }
            });

            row.view.setOnClickListener(v -> {
                boolean next = !toggle.get();
                toggle.set(next);
                sw.setChecked(next);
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

        private void refreshDividers() {
            int visibleBefore = 0;
            for (Row r : rows) {
                boolean vis = r.view.getVisibility() == VISIBLE;
                if (r.dividerAbove != null) {
                    r.dividerAbove.setVisibility(vis && visibleBefore > 0 ? VISIBLE : GONE);
                }
                if (vis) visibleBefore++;
            }
        }

        private int filter(String q) {
            int shown = 0;
            for (Row r : rows) {
                if (!r.isDependencySatisfied()) {
                    r.view.setVisibility(GONE);
                    if (r.dividerAbove != null) r.dividerAbove.setVisibility(GONE);
                    continue;
                }
                if (r.isHeader) {
                    boolean showHdr = q.isEmpty();
                    r.view.setVisibility(showHdr ? VISIBLE : GONE);
                    if (r.dividerAbove != null) r.dividerAbove.setVisibility(showHdr && shown > 0 ? VISIBLE : GONE);
                    continue;
                }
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
        private final boolean isHeader;
        private View dividerAbove;
        private Toggle dependencyToggle;

        private Row(String subHeaderTitle) {
            isHeader = true;
            icon = null;
            desc = null;
            view = new LinearLayout(getContext());
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(14), dp(12), dp(14), dp(6));
            view.setBackgroundColor(SafsataStyle.withAlpha(surfaceColor, dark ? 0x80 : 0x99));
            title = text(subHeaderTitle, 11, accentColor, true);
            title.setLetterSpacing(0.04f);
            view.addView(title);
        }

        private Row(Drawable drawable, int titleRes, int descRes) {
            this(drawable, Txt.s(titleRes), descRes == 0 ? "" : Txt.s(descRes));
        }

        private Row(Drawable drawable, String titleStr, String descStr) {
            isHeader = false;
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
            title = text(titleStr == null ? "" : titleStr, 15, textColor, true);
            texts.addView(title);
            String cleanDesc = descStr == null ? "" : descStr;
            desc = text(cleanDesc, 12, subColor, false);
            if (cleanDesc.isEmpty()) desc.setVisibility(GONE);
            else {
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.topMargin = dp(2);
                desc.setLayoutParams(dlp);
            }
            texts.addView(desc);
            view.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        /** Marks this row as dependent on a parent toggle so it hides cleanly whenever the parent is OFF. */
        public Row dependsOn(final Toggle parentToggle) {
            if (parentToggle == null) return this;
            this.dependencyToggle = parentToggle;
            // Subtle indent so parent-child hierarchy reads unmistakably in both RTL and LTR.
            view.setPaddingRelative(dp(28), view.getPaddingTop(), view.getPaddingEnd(), view.getPaddingBottom());
            final boolean show = parentToggle.get();
            view.setVisibility(show ? VISIBLE : GONE);
            if (dividerAbove != null) dividerAbove.setVisibility(show ? VISIBLE : GONE);
            syncCallbacks.add(() -> applyDependencyVisibility(false));
            return this;
        }

        private boolean isDependencySatisfied() {
            return dependencyToggle == null || dependencyToggle.get();
        }

        private void applyDependencyVisibility(boolean ignoredUnused) {
            if (dependencyToggle == null) return;
            boolean show = dependencyToggle.get();
            int nextVis = show ? VISIBLE : GONE;
            if (view.getVisibility() != nextVis) {
                view.setVisibility(nextVis);
                if (dividerAbove != null) dividerAbove.setVisibility(nextVis);
                if (show) {
                    view.setAlpha(0f);
                    view.animate().alpha(1f).setDuration(180L).start();
                }
            }
        }

        public void setDescription(String value) {
            if (desc == null) return;
            String v = value == null ? "" : value;
            desc.setText(v);
            desc.setVisibility(v.isEmpty() ? View.GONE : View.VISIBLE);
        }

        public void setTitle(int res) {
            title.setText(Txt.s(res));
        }

        public void setTitle(String value) {
            title.setText(value);
        }

        private String haystack() {
            String d = desc == null ? "" : String.valueOf(desc.getText());
            return (title.getText() + " " + d).toLowerCase(Locale.getDefault());
        }
    }

    /** Wraps existing vector drawables in a soft rounded squircle badge matching the design system. */
    public Drawable plain(int res) {
        Drawable d = getContext().getDrawable(res);
        return Icons.plainIcon(d, accentSoftColor, accentColor);
    }

    private void attachPressScale(View view) {
        final DecelerateInterpolator interp = new DecelerateInterpolator();
        view.setOnTouchListener((v, e) -> {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(85).setInterpolator(interp).start();
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setDuration(125).setInterpolator(interp).start();
            }
            return false;
        });
    }

    private View divider(int startInsetDp) {
        View v = new View(getContext());
        v.setBackgroundColor(dividerColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, SafsataStyle.hairlinePx(getContext()));
        lp.setMarginStart(dp(startInsetDp));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView text(String value, float sp, int color, boolean medium) {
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
        return SafsataStyle.cardBg(getContext(), dark, Math.min(radius, SafsataStyle.R_CARD));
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

    /**
     * Dual-mode luxury obsidian-gold (Dark) / ivory-gold (Light) card surface used strictly by
     * the top INSTAVION card inside MenuView. Never affects any other card or screen.
     */
    private static final class LuxuryGoldCardDrawable extends Drawable {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint topSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private final float radius;
        private final boolean rtl;
        private boolean isDark;
        private float lastW = -1f;
        private float lastH = -1f;
        private boolean lastShaderDark;

        LuxuryGoldCardDrawable(float radiusPx, boolean dark, boolean rtl) {
            this.radius = radiusPx;
            this.isDark = dark;
            this.rtl = rtl;
            borderPaint.setStyle(Paint.Style.STROKE);
            innerBorderPaint.setStyle(Paint.Style.STROKE);
            lastShaderDark = !dark;
        }

        void setDark(boolean dark) {
            if (this.isDark == dark) return;
            this.isDark = dark;
            lastW = -1f;
            invalidateSelf();
        }

        private void ensureShaders(RectF r) {
            float w = r.width();
            float h = r.height();
            if (w == lastW && h == lastH && lastShaderDark == isDark) return;
            lastW = w;
            lastH = h;
            lastShaderDark = isDark;
            float glowX = r.left + w * (rtl ? 0.84f : 0.16f);

            if (isDark) {
                bgPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFF15120C, 0xFF0A0907, 0xFF050504},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                glowPaint.setShader(new RadialGradient(
                        glowX, r.top + h * 0.34f,
                        Math.max(w * 0.65f, 1f),
                        new int[]{0x2AD4AF37, 0x0CC9A227, 0x00000000},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP));
                topSheenPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.top,
                        new int[]{0x00FFF0B8, 0x45E8C458, 0x00FFF0B8},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0x99F3D37A, 0x558F6A1A, 0x80CFA53B},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                innerBorderPaint.setColor(0x18FFF0B8);
            } else {
                bgPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFFFFDF7, 0xFFFAF3E4, 0xFFF2E7D0},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                glowPaint.setShader(new RadialGradient(
                        glowX, r.top + h * 0.34f,
                        Math.max(w * 0.65f, 1f),
                        new int[]{0x24C99E32, 0x0AB88924, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                topSheenPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.top,
                        new int[]{0x00FFFFFF, 0xB8FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0x99D4AA42, 0x669E741B, 0x8CC59A34},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP));
                innerBorderPaint.setColor(0x45FFFFFF);
            }
        }

        @Override public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            if (rect.width() <= 0 || rect.height() <= 0) return;
            ensureShaders(rect);

            canvas.drawRoundRect(rect, radius, radius, bgPaint);
            canvas.drawRoundRect(rect, radius, radius, glowPaint);

            // Delicate top-edge specular sheen inside the rounded frame.
            float sheenH = Math.max(2f, rect.height() * 0.022f);
            float sheenPad = Math.min(radius * 0.7f, rect.width() * 0.18f);
            canvas.drawRect(rect.left + sheenPad, rect.top + 1f, rect.right - sheenPad, rect.top + 1f + sheenH, topSheenPaint);

            // Double hairline luxury border (outer metallic gold + subtle inner rim).
            float sw = Math.max(1.5f, radius * 0.065f);
            borderPaint.setStrokeWidth(sw);
            float inset = sw * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, radius - inset), Math.max(0f, radius - inset), borderPaint);

            float innerInset = sw + 1.2f;
            innerBorderPaint.setStrokeWidth(1f);
            strokeRect.set(rect.left + innerInset, rect.top + innerInset, rect.right - innerInset, rect.bottom - innerInset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, radius - innerInset), Math.max(0f, radius - innerInset), innerBorderPaint);
        }

        @Override public void setAlpha(int alpha) {
            bgPaint.setAlpha(alpha);
            glowPaint.setAlpha(alpha);
            topSheenPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            innerBorderPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            bgPaint.setColorFilter(cf);
            borderPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Sculptural metallic-gold "V" emblem badge matching the INSTAVION black-and-gold icon
     * identity. Adapts gracefully between obsidian glass (Dark) and champagne enamel (Light).
     */
    private static final class LuxuryVBadgeDrawable extends Drawable {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vLeftPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vRightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint vHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path leftLeg = new Path();
        private final Path rightLeg = new Path();
        private final Path bevelLine = new Path();
        private final Matrix matrix = new Matrix();
        private final Path drawPath = new Path();
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private boolean isDark;
        private float lastW = -1f;
        private boolean lastShaderDark;

        LuxuryVBadgeDrawable(boolean dark) {
            this.isDark = dark;
            this.lastShaderDark = !dark;
            borderPaint.setStyle(Paint.Style.STROKE);
            innerRimPaint.setStyle(Paint.Style.STROKE);
            vHighlightPaint.setStyle(Paint.Style.STROKE);
            vHighlightPaint.setStrokeCap(Paint.Cap.ROUND);
            vHighlightPaint.setStrokeWidth(0.45f);

            // Precision luxury serif "V" centered mathematically at (12, 12) on a 24x24 canvas.
            leftLeg.moveTo(4.6f, 5.6f);
            leftLeg.lineTo(9.85f, 5.6f);
            leftLeg.lineTo(9.85f, 6.4f);
            leftLeg.lineTo(8.65f, 6.55f);
            leftLeg.lineTo(12.2f, 15.1f);
            leftLeg.lineTo(12.2f, 18.4f);
            leftLeg.lineTo(11.45f, 18.4f);
            leftLeg.lineTo(5.95f, 6.55f);
            leftLeg.lineTo(4.6f, 6.4f);
            leftLeg.close();

            rightLeg.moveTo(14.7f, 5.6f);
            rightLeg.lineTo(19.4f, 5.6f);
            rightLeg.lineTo(19.4f, 6.4f);
            rightLeg.lineTo(18.05f, 6.55f);
            rightLeg.lineTo(12.55f, 18.4f);
            rightLeg.lineTo(11.9f, 18.4f);
            rightLeg.lineTo(11.9f, 15.1f);
            rightLeg.lineTo(16.35f, 6.55f);
            rightLeg.lineTo(14.7f, 6.4f);
            rightLeg.close();

            // Subtle specular bevel along the bold descending left stroke.
            bevelLine.moveTo(6.75f, 6.45f);
            bevelLine.lineTo(11.75f, 17.35f);
        }

        void setDark(boolean dark) {
            if (this.isDark == dark) return;
            this.isDark = dark;
            lastW = -1f;
            invalidateSelf();
        }

        private void ensureShaders(RectF r) {
            float w = r.width();
            if (w == lastW && lastShaderDark == isDark) return;
            lastW = w;
            lastShaderDark = isDark;

            if (isDark) {
                bgPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFF1A150D, 0xFF0B0907, 0xFF050403},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                sheenPaint.setShader(new RadialGradient(
                        r.left + w * 0.34f, r.top + w * 0.24f,
                        Math.max(w * 0.72f, 1f),
                        new int[]{0x38F3D37A, 0x10D4AF37, 0x00000000},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFFFEBAA, 0xFFD4AF37, 0xFF7D5A14, 0xFFEAC764},
                        new float[]{0f, 0.38f, 0.72f, 1f},
                        Shader.TileMode.CLAMP));
                innerRimPaint.setColor(0x28FFF2C2);
                vShadowPaint.setColor(0x88000000);
                vLeftPaint.setShader(new LinearGradient(
                        4.6f, 5.6f, 12.2f, 18.4f,
                        new int[]{0xFFFFF2C2, 0xFFEAC458, 0xFFB8861E},
                        new float[]{0f, 0.46f, 1f},
                        Shader.TileMode.CLAMP));
                vRightPaint.setShader(new LinearGradient(
                        11.9f, 18.4f, 19.4f, 5.6f,
                        new int[]{0xFFA57718, 0xFFDCBA52, 0xFFFFF0B8},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                vHighlightPaint.setColor(0x88FFF6D4);
            } else {
                bgPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFFFFDF8, 0xFFF7EFE0, 0xFFEBDEC3},
                        new float[]{0f, 0.58f, 1f},
                        Shader.TileMode.CLAMP));
                sheenPaint.setShader(new RadialGradient(
                        r.left + w * 0.34f, r.top + w * 0.24f,
                        Math.max(w * 0.72f, 1f),
                        new int[]{0x99FFFFFF, 0x22D4AF37, 0x00FFFFFF},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                borderPaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{0xFFD6AC46, 0xFF9C7218, 0xFFB88B28, 0xFFD8B04E},
                        new float[]{0f, 0.4f, 0.72f, 1f},
                        Shader.TileMode.CLAMP));
                innerRimPaint.setColor(0x70FFFFFF);
                vShadowPaint.setColor(0x287A5610);
                vLeftPaint.setShader(new LinearGradient(
                        4.6f, 5.6f, 12.2f, 18.4f,
                        new int[]{0xFFD9AE44, 0xFFA37618, 0xFF6F4D09},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
                vRightPaint.setShader(new LinearGradient(
                        11.9f, 18.4f, 19.4f, 5.6f,
                        new int[]{0xFF6B4A09, 0xFF9F7218, 0xFFD2A43A},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
                vHighlightPaint.setColor(0x66FFF1C4);
            }
        }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            float w = rect.width();
            float h = rect.height();
            if (w <= 0 || h <= 0) return;
            ensureShaders(rect);

            float rad = w * 0.27f;
            canvas.drawRoundRect(rect, rad, rad, bgPaint);
            canvas.drawRoundRect(rect, rad, rad, sheenPaint);

            float sw = Math.max(1.4f, w * 0.036f);
            borderPaint.setStrokeWidth(sw);
            float inset = sw * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, rad - inset), Math.max(0f, rad - inset), borderPaint);

            float innerInset = sw + Math.max(0.8f, w * 0.03f);
            innerRimPaint.setStrokeWidth(Math.max(0.8f, w * 0.015f));
            strokeRect.set(rect.left + innerInset, rect.top + innerInset, rect.right - innerInset, rect.bottom - innerInset);
            canvas.drawRoundRect(strokeRect, Math.max(0f, rad - innerInset), Math.max(0f, rad - innerInset), innerRimPaint);

            float size = Math.min(w, h);
            float scale = (size * 0.80f) / 24f;
            float ox = rect.left + (w - 24f * scale) * 0.5f;
            float oy = rect.top + (h - 24f * scale) * 0.5f;

            canvas.save();
            canvas.translate(ox, oy);
            canvas.scale(scale, scale);

            // Soft embossed shadow underneath the V.
            matrix.setTranslate(0f, 0.6f);
            leftLeg.transform(matrix, drawPath);
            canvas.drawPath(drawPath, vShadowPaint);
            rightLeg.transform(matrix, drawPath);
            canvas.drawPath(drawPath, vShadowPaint);

            // Sculpted two-facet metallic gold V.
            canvas.drawPath(leftLeg, vLeftPaint);
            canvas.drawPath(rightLeg, vRightPaint);
            canvas.drawPath(bevelLine, vHighlightPaint);

            canvas.restore();
        }

        @Override public void setAlpha(int alpha) {
            bgPaint.setAlpha(alpha);
            sheenPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            innerRimPaint.setAlpha(alpha);
            vShadowPaint.setAlpha(alpha);
            vLeftPaint.setAlpha(alpha);
            vRightPaint.setAlpha(alpha);
            vHighlightPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            bgPaint.setColorFilter(cf);
            vLeftPaint.setColorFilter(cf);
            vRightPaint.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
