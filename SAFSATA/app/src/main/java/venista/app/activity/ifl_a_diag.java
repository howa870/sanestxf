package venista.app.activity;

import venista.app.ui.Txt;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Map;

import venista.app.R;
import venista.app.call.CallRecorder;
import venista.app.diag.Diag;
import venista.app.diag.Perf;
import venista.app.ui.ComposeNodes;
import venista.app.features.Features;
import venista.app.font.FontManager;

/** A plain screen that shows whether each patched feature is really running on this device. */
public class ifl_a_diag extends Activity {

    private TextView body;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Instagram's own theme lacks attributes plain views need, so use a framework theme.
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#101418"));
        int pad = dp(16);
        root.setPadding(pad, dp(36), pad, pad);

        TextView title = new TextView(this);
        title.setText(Txt.s(R.string.ifl_diag_title));
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.START);
        Button refresh = new Button(this);
        refresh.setText(Txt.s(R.string.ifl_diag_refresh));
        refresh.setOnClickListener(v -> render());
        Button copy = new Button(this);
        copy.setText(Txt.s(R.string.ifl_diag_copy));
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Venista diagnostics", body.getText()));
            Toast.makeText(this, Txt.s(R.string.ifl_diag_copied), Toast.LENGTH_SHORT).show();
        });
        buttons.addView(refresh);
        buttons.addView(copy);
        root.addView(buttons);

        ScrollView scroll = new ScrollView(this);
        body = new TextView(this);
        body.setTextColor(Color.parseColor("#C9D3DC"));
        body.setTextSize(13);
        body.setTypeface(Typeface.MONOSPACE);
        body.setTextIsSelectable(true);
        body.setPadding(0, dp(12), 0, 0);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (body != null) render();
    }

    private void render() {
        StringBuilder sb = new StringBuilder();
        sb.append("FONT\n");
        sb.append("  installed:   ").append(FontManager.isInstalled()).append('\n');
        sb.append("  stopped:     ").append(FontManager.isBroken()).append('\n');
        sb.append("  text font:   ").append(FontManager.textName()).append('\n');
        sb.append("  emoji font:  ").append(FontManager.emojiName()).append('\n');
        sb.append("  typefaces swapped at the source: ").append(Diag.get("font.mapped")).append('\n');
        sb.append("  text views changed:              ").append(Diag.get("font.textview_changed")).append('\n');
        sb.append("\nCALLS\n");
        sb.append("  recording switch:           ").append(CallRecorder.isEnabled()).append('\n');
        sb.append("  mic reads seen:             ").append(Diag.get("call.mic_calls")).append('\n');
        sb.append("  WebRTC speaker writes:      ").append(Diag.get("call.peer_webrtc_calls")).append('\n');
        sb.append("  Instagram call player:      ").append(Diag.get("call.peer_hybrid_calls")).append('\n');
        sb.append("  other players (seen/used):  ").append(Diag.get("call.other_calls")).append(" / ")
                .append(Diag.get("call.other_used")).append('\n');
        sb.append("  frames recorded (mic/peer): ").append(Diag.get("call.frames_mic")).append(" / ")
                .append(Diag.get("call.frames_peer")).append('\n');
        sb.append("  recordings started:         ").append(Diag.get("call.sessions")).append('\n');
        sb.append("\nMEDIA\n");
        sb.append("  links captured so far: ").append(Diag.get("media.urls_seen")).append('\n');
        sb.append("\nPERFORMANCE (scroll smoothness)\n");
        sb.append("  accessibility queries (Compose): ").append(ComposeNodes.queries).append('\n');
        sb.append(Perf.report());
        sb.append("\nSWITCHES\n");
        sb.append("  screenshot shield: ").append(Features.get(this, Features.SCREENSHOT_SHIELD)).append('\n');
        sb.append("  employee mode:     ").append(Features.get(this, Features.EMPLOYEE)).append('\n');
        Map<String, String> notes = Diag.notes();
        if (!notes.isEmpty()) {
            sb.append("\nNOTES\n");
            for (Map.Entry<String, String> e : notes.entrySet()) sb.append("  ").append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        }
        sb.append("\nCounters reset when Instagram restarts.\n");
        body.setText(Txt.s(sb));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
