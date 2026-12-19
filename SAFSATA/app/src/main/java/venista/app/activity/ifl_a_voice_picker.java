package venista.app.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import venista.app.ui.ChatLayer;
import venista.app.voice.VoiceBridge;
import venista.app.voice.VoiceJob;

/**
 * Only asks for a sound file, then closes at once so the chat stays usable while it converts.
 */
public class ifl_a_voice_picker extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) VoiceBridge.pickAudio(this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                // keeps the file readable after this activity is gone
                getContentResolver().takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) { }
            VoiceJob.start(this, data.getData(), ChatLayer.currentChat());
        }
        finish();
    }
}
