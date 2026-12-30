package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.dm.ChatList;
import venista.app.features.HiddenChats;
import venista.app.trace.Trace;
import venista.app.ui.HiddenChatsUi;
import venista.app.ui.Icons;
import venista.app.ui.SafsataStyle;
import venista.app.ui.Txt;

/**
 * Hidden chats page styled with SAFSATA ULTRA LUXURY dual-mode Light/Dark tokens.
 * Opened only after the phone's lock check.
 */
public class ifl_a_hidden_chats extends Activity {
    private LinearLayout hiddenBox, allBox;
    private List<ChatList.Chat> chats = new ArrayList<>();
    private String filter = "";
    private boolean dark;
    private boolean warmingNames;
    private SafsataStyle.Palette p;

    @Override protected void onCreate(Bundle b) {
        setTheme(SafsataStyle.activityTheme(this));
        super.onCreate(b);
        if (!venista.app.utils.SignatureGuard.verifyOrDie(this, "hidden_chats")
                || !venista.app.utils.IntegrityGuard.verifyOrDie(this, "hidden_chats")) {
            Toast.makeText(this,
                    venista.app.ui.SafsataStyle.isArabic()
                            ? "تعذّر التحقق من سلامة النسخة"
                            : "App integrity verification failed",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (!venista.app.features.FeatureVisibility.HIDDEN_CHATS_ENABLED) {
            finish();
            return;
        }

        getWindow().setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dark = SafsataStyle.isDark(this);
        p = SafsataStyle.palette(dark);
        SafsataStyle.applySystemBars(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(p.bg);
        SafsataStyle.applySystemBarInsets(root, dp(SafsataStyle.PAD_SCREEN), dp(12), dp(12));

        root.addView(SafsataStyle.header(this, Txt.s(R.string.ifl_hidden_title), null, dark));

        // Controls card (secret code + mute notifications)
        LinearLayout ctrlCard = SafsataStyle.card(this, dark);
        TextView codeRow = SafsataStyle.text(
                this, Txt.s(R.string.ifl_hidden_code_change, HiddenChats.MASKED_CODE), 13.5f, p.accent, true);
        codeRow.setPadding(dp(16), dp(14), dp(16), dp(14));
        codeRow.setBackground(SafsataStyle.ripple(this, SafsataStyle.roundedBg(0, 0, 0, 0), 0, dark));
        codeRow.setOnClickListener(v -> HiddenChatsUi.changeCode(this));
        ctrlCard.addView(codeRow);

        ctrlCard.addView(SafsataStyle.divider(this, dark, 16));

        LinearLayout muteRow = new LinearLayout(this);
        muteRow.setOrientation(LinearLayout.HORIZONTAL);
        muteRow.setGravity(Gravity.CENTER_VERTICAL);
        muteRow.setPadding(dp(16), dp(10), dp(14), dp(10));
        muteRow.addView(SafsataStyle.text(this, Txt.s(R.string.ifl_hidden_notif_mute), 13.5f, p.text, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch mute = new Switch(this);
        mute.setChecked(HiddenChats.mute(this));
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] states = {{android.R.attr.state_checked}, {}};
            mute.setTrackTintList(new ColorStateList(states, new int[]{p.accent, p.switchOff}));
            mute.setThumbTintList(new ColorStateList(states, new int[]{0xFFFFFFFF, 0xFFF4F4F6}));
        }
        mute.setOnCheckedChangeListener((s, on) -> HiddenChats.setMute(this, on));
        muteRow.addView(mute);
        ctrlCard.addView(muteRow);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(12);
        root.addView(ctrlCard, clp);

        // Search box
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setPadding(dp(14), 0, dp(12), 0);
        searchWrap.setBackground(SafsataStyle.cardBg(this, dark, 14));

        ImageView sIcon = new ImageView(this);
        sIcon.setImageDrawable(Icons.searchIcon(p.sub));
        searchWrap.addView(sIcon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        EditText search = new EditText(this);
        search.setHint(Txt.s(R.string.ifl_hidden_search));
        search.setTextColor(p.text);
        search.setHintTextColor(p.sub);
        search.setTextSize(13.5f);
        search.setTypeface(SafsataStyle.typeface(false));
        search.setBackground(null);
        search.setSingleLine(true);
        search.setPadding(dp(10), dp(10), dp(6), dp(10));
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(android.text.Editable e) {
                filter = e.toString().trim().toLowerCase(Locale.ROOT);
                render();
            }
        });
        searchWrap.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        slp.bottomMargin = dp(14);
        root.addView(searchWrap, slp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        list.addView(SafsataStyle.sectionLabel(this, Txt.s(R.string.ifl_hidden_section_hidden), dark));
        hiddenBox = new LinearLayout(this);
        hiddenBox.setOrientation(LinearLayout.VERTICAL);
        list.addView(hiddenBox);

        LinearLayout secAll = new LinearLayout(this);
        secAll.setOrientation(LinearLayout.VERTICAL);
        secAll.setPadding(0, dp(16), 0, 0);
        secAll.addView(SafsataStyle.sectionLabel(this, Txt.s(R.string.ifl_hidden_section_all), dark));
        list.addView(secAll);

        allBox = new LinearLayout(this);
        allBox.setOrientation(LinearLayout.VERTICAL);
        list.addView(allBox);

        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        new Thread(() -> {
            try {
                List<ChatList.Chat> c = ChatList.all(getApplicationContext());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    chats = c;
                    render();
                });
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("hidden.chats", t);
            }
        }, "IflChats").start();
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (SafsataStyle.isDark(this) != dark) {
            recreate();
        }
    }

    private void render() {
        hiddenBox.removeAllViews();
        allBox.removeAllViews();
        if (HiddenChats.isDecryptLocked()) {
            boolean ar = venista.app.ui.SafsataStyle.isArabic();
            TextView warn = SafsataStyle.text(
                    this,
                    ar ? "تعذّر فك تشفير القائمة المحفوظة حالياً. تم قفل التعديل لمنع فقدان محادثاتك المخفية."
                       : "Saved hidden chats cannot be decrypted right now. Changes are locked to protect your data.",
                    12.5f, p.danger, true);
            warn.setPadding(dp(14), dp(10), dp(14), dp(10));
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp.bottomMargin = dp(8);
            warn.setBackground(SafsataStyle.cardBg(this, dark, 12));
            warn.setOnClickListener(v -> {
                warn.setEnabled(false);
                final android.content.Context appCtx = getApplicationContext();
                new Thread(() -> {
                    boolean ok = HiddenChats.retryDecryptNames(appCtx);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        warn.setEnabled(true);
                        Toast.makeText(this,
                                ok ? (ar ? "تم فك تشفير القائمة بنجاح" : "List decrypted successfully")
                                   : (ar ? "لا يزال مفتاح التشفير غير متاح" : "Encryption key is still unavailable"),
                                Toast.LENGTH_SHORT).show();
                        render();
                    });
                }, "IflHiddenRetry").start();
            });
            hiddenBox.addView(warn, wlp);
        }
        java.util.Set<String> loaded = HiddenChats.namesIfLoaded();
        if (loaded == null && !HiddenChats.isDecryptLocked()) {
            if (!warmingNames) {
                warmingNames = true;
                new Thread(() -> {
                    try {
                        HiddenChats.names();
                    } catch (Throwable t) {
                        venista.app.diag.Diag.fail("hidden.warm", t);
                    } finally {
                        runOnUiThread(() -> {
                            warmingNames = false;
                            if (!isFinishing() && !isDestroyed()
                                    && (HiddenChats.namesIfLoaded() != null || HiddenChats.isDecryptLocked())) {
                                render();
                            }
                        });
                    }
                }, "IflHiddenWarm").start();
            }
            return;
        }
        java.util.Set<String> hiddenSnap = loaded != null ? new java.util.HashSet<>(loaded) : java.util.Collections.emptySet();
        java.util.Set<String> hiddenNorm = new java.util.HashSet<>();
        for (String n : hiddenSnap) {
            if (n != null) hiddenNorm.add(HiddenChats.norm(n));
        }
        int hiddenShown = 0;
        for (String n : new ArrayList<>(hiddenSnap)) {
            if (!filter.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(filter)) continue;
            hiddenBox.addView(row(n, true));
            hiddenShown++;
        }
        if (hiddenShown == 0 && !HiddenChats.isDecryptLocked()) {
            hiddenBox.addView(SafsataStyle.emptyState(this, Txt.s(R.string.ifl_hidden_empty), null, dark));
        }

        int shown = 0;
        for (ChatList.Chat c : chats) {
            String titleNorm = HiddenChats.norm(c.title);
            if (!titleNorm.isEmpty() && hiddenNorm.contains(titleNorm)) continue;
            String hay = (c.title + " " + c.usernames).toLowerCase(Locale.ROOT);
            if (!filter.isEmpty() && !hay.contains(filter)) continue;
            if (shown++ > 300) break;
            allBox.addView(row(c.title, false));
        }
    }

    private View row(String name, boolean hidden) {
        LinearLayout l = SafsataStyle.card(this, dark);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(dp(15), dp(12), dp(12), dp(12));

        TextView t = SafsataStyle.text(this, name, 14.5f, p.text, false);
        l.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int actBg = hidden ? p.accentSoft : (dark ? 0x24FF453A : 0x16DC2626);
        int actFg = hidden ? p.accent : p.danger;
        TextView act = SafsataStyle.text(
                this,
                Txt.s(hidden ? R.string.ifl_hidden_show : R.string.ifl_hidden_hide_short),
                12f, actFg, true);
        act.setPadding(dp(12), dp(6), dp(12), dp(6));
        act.setBackground(SafsataStyle.roundedBg(actBg, dpF(10), 0, 0));
        act.setOnClickListener(v -> {
            act.setEnabled(false);
            l.setEnabled(false);
            final android.content.Context appCtx = getApplicationContext();
            new Thread(() -> {
                try {
                    final boolean saved = hidden ? HiddenChats.unhide(appCtx, name) : HiddenChats.hide(appCtx, name);
                    final boolean locked = !saved && HiddenChats.isDecryptLocked();
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (!saved) {
                            act.setEnabled(true);
                            l.setEnabled(true);
                            boolean ar = venista.app.ui.SafsataStyle.isArabic();
                            Toast.makeText(this,
                                    locked
                                            ? (ar ? "تم منع التعديل لحماية البيانات المشفرة القديمة"
                                                  : "Edit blocked to protect existing encrypted data")
                                            : (ar ? "تعذّر حفظ التغييرات بأمان"
                                                  : "Could not save changes securely"),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (hidden) HiddenChatsUi.clearReveal();
                        Trace.event("ACT", "hidden chats page: " + (hidden ? "shown again" : "hidden"));
                        render();
                    });
                } catch (Throwable err) {
                    venista.app.diag.Diag.fail("hidden.save", err);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        act.setEnabled(true);
                        l.setEnabled(true);
                    });
                }
            }, "IflHiddenSave").start();
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.setMarginStart(dp(10));
        l.addView(act, alp);

        if (hidden) l.setOnClickListener(v -> open(name));
        else l.setOnClickListener(v -> act.performClick());
        SafsataStyle.applyPressScale(l);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        l.setLayoutParams(lp);
        return l;
    }

    /** Opens a hidden chat straight from this page, by its thread id. */
    private void open(String name) {
        HiddenChatsUi.reveal(name);
        ChatList.Chat c = null;
        String targetNorm = HiddenChats.norm(name);
        for (ChatList.Chat ch : chats) if (targetNorm.equals(HiddenChats.norm(ch.title))) { c = ch; break; }
        Trace.step("hidden.open", "thread known=" + (c != null && c.id != null));
        try {
            Intent i;
            if (c != null && c.id != null) {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse(venista.app.sec.Vt.g(3) + c.id + "/"));
            } else if (c != null && c.usernames.size() == 1) {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse(venista.app.sec.Vt.g(4) + c.usernames.get(0)));
            } else {
                Toast.makeText(this, Txt.s(R.string.ifl_hidden_open_search), Toast.LENGTH_LONG).show();
                return;
            }
            i.setPackage(getPackageName());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            finish();
        } catch (Throwable t) {
            Trace.step("hidden.open", "failed: " + t);
            Toast.makeText(this, Txt.s(R.string.ifl_hidden_open_search), Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int v) { return SafsataStyle.dp(this, v); }
    private float dpF(float v) { return SafsataStyle.dpF(this, v); }
}
