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
    private final Context mContext;
    private final Thread.UncaughtExceptionHandler mPrevious;

    public AppCrashHandler(Context context) {
        this(context, null);
    }

    public AppCrashHandler(Context context, Thread.UncaughtExceptionHandler previous) {
        this.mContext = context != null ? context.getApplicationContext() : null;
        this.mPrevious = previous;
    }

    public static void install(Context context) {
        if (context == null) return;
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof AppCrashHandler) return;
        Thread.setDefaultUncaughtExceptionHandler(new AppCrashHandler(context, prev));
    }

    @Override
    public void uncaughtException(@NonNull Thread t, @NonNull Throwable e) {
        try {
            android.util.Log.e("INSTAVION", "FATAL CRASH on thread " + (t == null ? "?" : t.getName()), e);
        } catch (Throwable ignored) { }
        String exported = null;
        try {
            if (mContext != null) {
                new CrashManager(mContext).saveLog(e);
            }
        } catch (Throwable ignored) { }
        try {
            if (mContext != null) {
                // Also leave a readable copy in Download/INSTAVION; failure here must not stop the shutdown.
                exported = CrashExporter.export(mContext, t, e);
            }
        } catch (Throwable ignored) { }
        try {
            if (mPrevious != null && mPrevious != this) {
                // Record Trace journal entry without letting previous handler skip process shutdown if it returns.
                mPrevious.uncaughtException(t, e);
            }
        } catch (Throwable ignored) { }
        try {
            if (mContext != null) {
                Toast.makeText(mContext,
                        exported != null ? "INSTAVION crashed. Log saved to " + exported : "INSTAVION crashed, crash log saved.",
                        Toast.LENGTH_LONG).show();
            }
        } catch (Throwable ignored) {
            // The crashing thread may have no Looper; the log is already written.
        }

        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(1);
    }
}
