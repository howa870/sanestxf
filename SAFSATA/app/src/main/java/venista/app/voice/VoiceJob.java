package venista.app.voice;

import venista.app.ui.Txt;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import venista.app.R;
import venista.app.activity.ifl_a_voice_picker;
import venista.app.diag.Diag;

/**
 * One sound file on its way to becoming a voice message. It remembers the chat it was picked in,
 * and is dropped rather than shown in any other chat. Main thread only.
 */
public final class VoiceJob {
    private static int generation;
    private static boolean converting;
    private static VoiceMessageConverter.Result ready;
    private static Object composer;
    private static String chat = "";
    /** Forwarding a voice note: offered in the next chat opened, never in the one it came from. */
    private static boolean forwarding;
    private static Object fromComposer;
    private static AlertDialog dialog;
    private static Activity dialogOwner;
    private static MediaPlayer player;

    private VoiceJob() {}

    public static boolean isConverting() {
        return converting;
    }

    /** Forward a voice note: it is prepared now and offered in the next other chat you open. */
    /** @param direct the original voice note ready to send as it is (read off the main thread), or null */
    public static void startForward(Context context, Uri uri, VoiceMessageConverter.Result direct) {
        // a voice note is already AAC: send the original file as it is, at once and at full length
        if (direct != null) {
            close();
            clear();
            ++generation;
            converting = false;
            ready = direct;
            Diag.note("voice.forward", "original file kept, " + direct.durationMs + " ms, no conversion");
        } else {
            start(context, uri, "");
        }
        forwarding = true;
        fromComposer = VoiceBridge.getController();
        composer = null;
    }

    public static void start(Context context, Uri uri, String chatName) {
        Context app = context.getApplicationContext();
        close();
        clear();
        forwarding = false;
        fromComposer = null;
        int mine = ++generation;
        converting = true;
        composer = VoiceBridge.getController();
        chat = chatName == null ? "" : chatName;
        Diag.note("voice.step", "converting; chat='" + chat + "' composer=" + (composer != null));
        VoiceMessageConverter.convertAsync(app, uri, VoiceMessageConverter.DEFAULT_MAX_DURATION_MS,
                new VoiceMessageConverter.Callback() {
                    @Override public void onSuccess(VoiceMessageConverter.Result result) {
                        if (mine != generation) return;
                        converting = false;
                        ready = result;
                        Diag.note("voice.step", "ready: " + result.durationMs + " ms, waiting for the chat to show the preview");
                    }

                    @Override public void onError(Exception error) {
                        if (mine != generation) return;
                        clear();
                        Diag.note("voice.error", android.util.Log.getStackTraceString(error));
                        Toast.makeText(app, Txt.s(R.string.ifl_voice_convert_error,
                                String.valueOf(error.getMessage())), Toast.LENGTH_LONG).show();
                    }
                });
    }

    /**
     * Called while a chat is on screen; {@code chatName} is empty when it could not be read.
     * The chat is recognised by Instagram's composer object, not by its name: the name often
     * cannot be read, and waiting for it used to keep the finished voice message from ever showing.
     */
    public static void tick(Activity a, String chatName) {
        if (!converting && ready == null) return;
        Object now = VoiceBridge.getController();
        if (forwarding) {
            // wait until a chat other than the one the voice note came from is open
            if (now == null || now == fromComposer) return;
            composer = now;
            chat = chatName;
            if (ready != null && dialog == null) preview(a);
            return;
        }
        if (composer != now) {
            boolean otherName = !chat.isEmpty() && !chatName.isEmpty() && !chat.equals(chatName);
            if (otherName) {
                Diag.note("voice.step", "dropped: picked in '" + chat + "', now in '" + chatName + "'");
                close();
                clear();
                Toast.makeText(a, Txt.s(R.string.ifl_voice_left_chat), Toast.LENGTH_LONG).show();
                return;
            }
            // Instagram rebuilt the composer of this same chat (for example after the picker): follow it.
            composer = now;
        }
        if (chat.isEmpty() && !chatName.isEmpty()) chat = chatName;
        if (ready != null && dialog == null) preview(a);
    }

    /** The activity is going away; the result is kept and offered again on return. */
    public static void leaving(Activity a) {
        if (dialogOwner == a) close();
    }

    private static void clear() {
        generation++;
        converting = false;
        ready = null;
    }

    private static void close() {
        stopPlayer();
        AlertDialog d = dialog;
        dialog = null;
        dialogOwner = null;
        if (d != null) d.dismiss();
    }

    private static void preview(Activity a) {
        VoiceMessageConverter.Result result = ready;
        float density = a.getResources().getDisplayMetrics().density;
        int pad = Math.round(20 * density);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, 0);

        LinearLayout wave = new LinearLayout(a);
        wave.setGravity(Gravity.CENTER);
        wave.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for (int level : result.waveform) {
            View bar = new View(a);
            bar.setBackgroundColor(0xFF8B5CF6);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round((4 + level * 0.44f) * density), 1f);
            lp.setMarginEnd(Math.max(1, Math.round(density)));
            wave.addView(bar, lp);
        }
        box.addView(wave, new LinearLayout.LayoutParams(-1, Math.round(56 * density)));

        long seconds = result.durationMs / 1000;
        TextView time = new TextView(a);
        time.setGravity(Gravity.CENTER);
        time.setText(Txt.s(String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)));
        box.addView(time);

        Button play = new Button(a);
        play.setText(Txt.s(R.string.ifl_voice_play));
        play.setOnClickListener(v -> togglePlay(play, result));
        box.addView(play);

        dialogOwner = a;
        dialog = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Txt.s(chat.isEmpty() ? Txt.s(R.string.ifl_voice_tile_title) : chat))
                .setView(box)
                .setPositiveButton(Txt.s(R.string.ifl_voice_send), (d, w) -> {
                    boolean same = composer == VoiceBridge.getController();
                    stopPlayer();
                    dialog = null;
                    dialogOwner = null;
                    clear();
                    if (same) VoiceBridge.send(a.getApplicationContext(), result);
                    else Toast.makeText(a, Txt.s(R.string.ifl_voice_left_chat), Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(Txt.s(android.R.string.cancel), (d, w) -> discard())
                .setNeutralButton(Txt.s(R.string.ifl_voice_another), (d, w) -> {
                    discard();
                    a.startActivity(new Intent(a, ifl_a_voice_picker.class));
                })
                .setOnCancelListener(d -> discard())
                .show();
    }

    private static void discard() {
        stopPlayer();
        dialog = null;
        dialogOwner = null;
        clear();
    }

    private static void togglePlay(Button play, VoiceMessageConverter.Result result) {
        if (player != null) {
            stopPlayer();
            play.setText(Txt.s(R.string.ifl_voice_play));
            return;
        }
        try {
            player = new MediaPlayer();
            player.setDataSource(result.file.getAbsolutePath());
            player.setOnCompletionListener(mp -> {
                stopPlayer();
                play.setText(Txt.s(R.string.ifl_voice_play));
            });
            player.prepare();
            player.start();
            play.setText(Txt.s(R.string.ifl_voice_stop));
        } catch (Exception e) {
            stopPlayer();
        }
    }

    private static void stopPlayer() {
        if (player == null) return;
        player.release();
        player = null;
    }
}
