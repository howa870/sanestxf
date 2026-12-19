package venista.app.voice;

import venista.app.ui.Txt;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.net.Uri;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Toast;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.activity.ifl_a_voice_picker;


/**
 * Glue between Venista's UI and Instagram's own "send voice message" code.
 *
 * Instagram's classes are obfuscated and renamed on every release, so this class never
 * references them. The "send_audio_as_voice" patch generates a small smali class
 * (VoiceGlue) that implements {@link Sender} using the real class names of the build being
 * patched, and registers it here the moment Instagram creates its voice-message controller.
 */
public final class VoiceBridge {

    /** Instagram rejects voice messages shorter than this (checked in its own send handler). */
    public static final int MIN_DURATION_MS = 750;
    public static final int REQUEST_PICK_AUDIO = 4711;

    /** Implemented by the patch-generated VoiceGlue class. Must be called on the main thread. */
    public interface Sender {
        boolean send(String path, int durationMs, float[] levels);
    }

    private static volatile Sender sender;
    // Held strongly: a weak reference was collected while the file picker covered the chat, and
    // send() then found no chat. A new chat replaces it, so at most one old composer is retained.
    private static volatile Object controller;

    private VoiceBridge() {}

    // ---- called from patch-generated smali -------------------------------------------------

    public static void setSender(Sender s) {
        sender = s;
    }

    public static void setController(Object c) {
        controller = c;
    }

    public static Object getController() {
        return controller;
    }

    // ---- called from Venista UI ------------------------------------------------------------

    /** True once Instagram has created a chat composer (i.e. a chat has been opened). */
    public static boolean isReady() {
        return sender != null && controller != null;
    }

    public static void pickAudio(Activity activity) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        activity.startActivityForResult(intent, REQUEST_PICK_AUDIO);
    }

    /**
     * Makes a long press on {@code view} (Instagram's chat gallery button) open the audio picker.
     * Called from smali injected by the patch, so it must never throw and must accept null.
     */
    public static void attachLongPress(final View view) {
        if (view == null) return;
        try {
            view.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    Context ctx = v.getContext();
                    if (!isReady()) {
                        toast(ctx.getApplicationContext(), R.string.ifl_voice_not_ready);
                        return true;
                    }
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    Intent intent = new Intent(ctx, ifl_a_voice_picker.class);
                    if (unwrapActivity(ctx) == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(intent);
                    return true;
                }
            });
        } catch (Throwable ignored) {
            // Never break Instagram's own UI because of this optional shortcut.
        }
    }

    private static Activity unwrapActivity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** @return true if the request code belonged to this feature. */
    public static boolean handleActivityResult(final Activity activity, int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_PICK_AUDIO) return false;
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return true;

        Diag.note("voice.step", "picked file; sender=" + (sender != null) + " controller=" + (controller != null));
        if (!isReady()) {
            toast(activity.getApplicationContext(), R.string.ifl_voice_not_ready);
            return true;
        }

        Uri uri = data.getData();
        // The picker activity may finish right after this returns, so work with the application
        // context and keep read access to the file for as long as the conversion needs it.
        final Context app = activity.getApplicationContext();
        try {
            activity.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable ignored) {
            // Not every provider offers persistable grants; the one-shot grant is enough here.
        }
        toast(app, R.string.ifl_voice_converting);
        VoiceMessageConverter.convertAsync(app, uri, VoiceMessageConverter.DEFAULT_MAX_DURATION_MS,
                new VoiceMessageConverter.Callback() {
                    @Override
                    public void onSuccess(VoiceMessageConverter.Result result) {
                        send(app, result);
                    }

                    @Override
                    public void onError(Exception error) {
                        Diag.note("voice.error", android.util.Log.getStackTraceString(error));
                        toast(app, Txt.s(R.string.ifl_voice_convert_error, String.valueOf(error.getMessage())));
                    }
                });
        return true;
    }

    /** Sends an already converted file to the open chat. Main thread only. */
    public static void send(Context app, VoiceMessageConverter.Result result) {
        Diag.note("voice.step", "converted: " + result.file.getName() + " " + result.file.length()
                + " bytes, " + result.durationMs + " ms, levels=" + (result.levels == null ? -1 : result.levels.length));
        if (result.durationMs < MIN_DURATION_MS) {
            toast(app, R.string.ifl_voice_too_short);
            return;
        }
        Sender s = sender;
        boolean ok = false;
        try {
            ok = s != null && s.send(result.file.getAbsolutePath(), (int) result.durationMs, result.levels);
        } catch (Throwable t) {
            Diag.note("voice.error", android.util.Log.getStackTraceString(t));
            toast(app, Txt.s(R.string.ifl_voice_send_failed, t.getClass().getSimpleName()));
            return;
        }
        Diag.note("voice.step", "send() returned " + ok);
        toast(app, ok ? R.string.ifl_voice_sent : R.string.ifl_voice_not_ready);
    }

    private static void toast(Context c, int resId) {
        toast(c, Txt.s(resId));
    }

    private static void toast(Context c, String msg) {
        Toast.makeText(c, Txt.s(msg), Toast.LENGTH_LONG).show();
    }
}
