package venista.app.activity;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import venista.app.R;
import venista.app.dm.ChatList;
import venista.app.features.HiddenChats;
import venista.app.ui.HiddenChatsUi;
import venista.app.ui.Txt;

/**
 * Its own page for hidden chats: the hidden ones (tap to show again) and every other chat from
 * Instagram's chat list (tap to hide), with a search box, the secret code and the notifications.
 * Opened only after the phone's lock check.
 */
public class ifl_a_hidden_chats extends Activity {
    private static final int BG = 0xFF0C1014, CARD = 0xFF1A1F24, LABEL = 0xFFA8B0B8, BLUE = 0xFF0095F6;
    private LinearLayout hiddenBox, allBox;
    private List<ChatList.Chat> chats = new ArrayList<>();
    private String filter = "";

    @Override protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(40), dp(16), dp(12));

        root.addView(text(Txt.s(R.string.ifl_hidden_title), 22, Color.WHITE, true));
        TextView code = text(Txt.s(R.string.ifl_hidden_code_change, HiddenChats.MASKED_CODE), 14, BLUE, false);
        code.setPadding(0, dp(8), 0, dp(4));
        code.setOnClickListener(v -> HiddenChatsUi.changeCode(this));
        root.addView(code);
        Switch mute = new Switch(this);
        mute.setText(Txt.s(R.string.ifl_hidden_notif_mute));
        mute.setTextColor(LABEL);
        mute.setChecked(HiddenChats.mute(this));
        mute.setOnCheckedChangeListener((s, on) -> HiddenChats.setMute(this, on));
        root.addView(mute);

        EditText search = new EditText(this);
        search.setHint(Txt.s(R.string.ifl_hidden_search));
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(LABEL);
        search.setSingleLine(true);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(android.text.Editable e) { filter = e.toString().trim().toLowerCase(Locale.ROOT); render(); }
        });
        root.addView(search);

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.addView(text(Txt.s(R.string.ifl_hidden_section_hidden), 13, LABEL, true));
        hiddenBox = new LinearLayout(this);
        hiddenBox.setOrientation(LinearLayout.VERTICAL);
        list.addView(hiddenBox);
        list.addView(text(Txt.s(R.string.ifl_hidden_section_all), 13, LABEL, true));
        allBox = new LinearLayout(this);
        allBox.setOrientation(LinearLayout.VERTICAL);
        list.addView(allBox);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        new Thread(() -> {
            List<ChatList.Chat> c = ChatList.all(getApplicationContext());
            runOnUiThread(() -> { chats = c; render(); });
        }, "IflChats").start();
        render();
    }

    private void render() {
        hiddenBox.removeAllViews();
        allBox.removeAllViews();
        for (String n : new ArrayList<>(HiddenChats.names())) {
            if (!filter.isEmpty() && !n.toLowerCase(Locale.ROOT).contains(filter)) continue;
            hiddenBox.addView(row(n, true));
        }
        int shown = 0;
        for (ChatList.Chat c : chats) {
            if (HiddenChats.isHidden(c.title)) continue;
            String hay = (c.title + " " + c.usernames).toLowerCase(Locale.ROOT);
            if (!filter.isEmpty() && !hay.contains(filter)) continue;
            if (shown++ > 300) break;
            allBox.addView(row(c.title, false));
        }
    }

    private View row(String name, boolean hidden) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(12));
        l.setBackground(g);
        TextView t = text(name, 15.5f, Color.WHITE, false);
        l.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView act = text(Txt.s(hidden ? R.string.ifl_hidden_show : R.string.ifl_hidden_hide_short), 14, hidden ? BLUE : 0xFFED4956, true);
        l.addView(act);
        act.setOnClickListener(v -> {
            if (hidden) HiddenChats.unhide(this, name); else HiddenChats.hide(this, name);
            venista.app.trace.Trace.event("ACT", "hidden chats page: " + (hidden ? "shown again" : "hidden"));
            render();
        });
        if (hidden) l.setOnClickListener(v -> open(name)); // a hidden chat opens from here
        else l.setOnClickListener(v -> act.performClick());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        l.setLayoutParams(lp);
        return l;
    }

    /** Opens a hidden chat straight from this page, by its thread id. */
    private void open(String name) {
        HiddenChatsUi.reveal(name);
        ChatList.Chat c = null;
        for (ChatList.Chat ch : chats) if (name.equalsIgnoreCase(ch.title)) { c = ch; break; }
        venista.app.trace.Trace.step("hidden.open", "thread known=" + (c != null && c.id != null));
        try {
            android.content.Intent i;
            if (c != null && c.id != null) {
                i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(venista.app.sec.Vt.g(3) + c.id + "/"));
            } else if (c != null && c.usernames.size() == 1) {
                i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(venista.app.sec.Vt.g(4) + c.usernames.get(0)));
            } else {
                android.widget.Toast.makeText(this, Txt.s(R.string.ifl_hidden_open_search), android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            i.setPackage(getPackageName());
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            finish();
        } catch (Throwable t) {
            venista.app.trace.Trace.step("hidden.open", "failed: " + t);
            android.widget.Toast.makeText(this, Txt.s(R.string.ifl_hidden_open_search), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
