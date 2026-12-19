package venista.app.activity;

import venista.app.ui.Txt;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

import venista.app.R;
import venista.app.diag.Diag;
import venista.app.ui.ChatLayer;

/** Picks a picture and keeps a screen-sized copy as one chat's background. */
public class ifl_a_chat_bg extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("image/*");
        startActivityForResult(pick, 1);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        String chat = getIntent().getStringExtra("chat");
        Uri uri = data == null ? null : data.getData();
        if (result == RESULT_OK && uri != null && chat != null && android.os.Build.VERSION.SDK_INT >= 28) {
            File target = ChatLayer.backgroundFile(this, chat);
            File temp = new File(target.getPath() + ".tmp");
            try (OutputStream out = new FileOutputStream(temp)) {
                Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
                    int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    if (longest > 2400) decoder.setTargetSampleSize((longest + 2399) / 2400);
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                b.compress(Bitmap.CompressFormat.JPEG, 92, out);
                out.flush();
                target.delete();
                if (!temp.renameTo(target)) throw new java.io.IOException("rename failed");
                Diag.note("chatbg.save", "ok " + target.length() + " bytes");
            } catch (Throwable t) {
                temp.delete();
                Diag.note("chatbg.save", "failed: " + t);
                Toast.makeText(this, Txt.s(R.string.ifl_story_failed), Toast.LENGTH_SHORT).show();
            }
        }
        finish();
    }
}
