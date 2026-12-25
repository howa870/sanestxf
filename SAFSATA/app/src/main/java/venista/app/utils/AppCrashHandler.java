/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;

import venista.app.managers.CrashManager;

public class AppCrashHandler implements Thread.UncaughtExceptionHandler {
    
    private Context mContext;
    public AppCrashHandler(Context context) {
        mContext = context;
    }
    
    @Override
    public void uncaughtException(@NonNull Thread t, @NonNull Throwable e) {
        CrashManager crashManager = new CrashManager(mContext);
        crashManager.saveLog(e);
        // Also leave a readable copy in Download/Venista; failure here must not stop the shutdown.
        String exported = CrashExporter.export(mContext, t, e);
        try {
            Toast.makeText(mContext,
                    exported != null ? "INSTAVION crashed. Log saved to " + exported : "INSTAVION crashed, crash log saved.",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
            // The crashing thread may have no Looper; the log is already written.
        }

        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(1);
    }
}
