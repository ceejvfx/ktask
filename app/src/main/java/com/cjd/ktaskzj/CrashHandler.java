package com.cjd.ktaskzj;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Saves the last crash locally only. Never sends anything. */
public final class CrashHandler {
    private static boolean installed;

    private CrashHandler() {}

    public static synchronized void install(final Context ctx) {
        if (installed) return;
        installed = true;
        final Context app = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                error.printStackTrace(new PrintWriter(sw));
                String version = "unknown";
                try {
                    PackageInfo info = app.getPackageManager()
                            .getPackageInfo(app.getPackageName(), 0);
                    version = info.versionName + " (" + info.versionCode + ")";
                } catch (Exception ignored) {}
                String device = Build.MANUFACTURER + " " + Build.MODEL
                        + ", Android " + Build.VERSION.RELEASE
                        + " (API " + Build.VERSION.SDK_INT + ")";
                String when = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                        .format(new Date());
                AppState.saveCrashReport(app, FeatureLogic.crashReport(
                        version, device, when, thread.getName(), sw.toString()));
            } catch (Throwable ignored) {
                // Never mask the original crash.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }
}
