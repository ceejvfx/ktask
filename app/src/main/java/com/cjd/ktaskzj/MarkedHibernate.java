package com.cjd.ktaskzj;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shared marked-apps run for the schedule and the QS tile.
 * Safe apps and K-Task itself are always skipped (SleepLogic +
 * HibernateEngine re-check). Marks are kept, so the schedule /
 * tile can sleep the same set again after apps are reopened.
 * Blocking — call off the main thread. Fully offline.
 */
public final class MarkedHibernate {
    private MarkedHibernate() {}

    public static final class Result {
        public final boolean ran;
        public final String summary;
        Result(boolean ran, String summary) { this.ran = ran; this.summary = summary; }
    }

    public static Result run(Context ctx) {
        Context app = ctx.getApplicationContext();
        List<String> installed = new ArrayList<>();
        Set<String> stopped = new HashSet<>();
        Map<String, String> names = new HashMap<>();
        try {
            PackageManager pm = app.getPackageManager();
            for (ApplicationInfo info : pm.getInstalledApplications(0)) {
                if ((info.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
                installed.add(info.packageName);
                if ((info.flags & ApplicationInfo.FLAG_STOPPED) != 0) {
                    stopped.add(info.packageName);
                }
                names.put(info.packageName, pm.getApplicationLabel(info).toString());
            }
        } catch (Exception ignored) {}
        List<String> targets = SleepLogic.willSleep(installed,
                AppState.marked(app), AppState.safe(app), stopped, app.getPackageName());
        if (targets.isEmpty()) {
            return new Result(false, "Nothing to hibernate — no marked apps are awake "
                    + "(Safe apps are always skipped)");
        }
        String mode = PrivAccess.mode(app);
        if (PrivAccess.MODE_NOROOT.equals(mode)) {
            return new Result(false, "Needs Root or Shizuku for unattended hibernate — "
                    + "No root mode needs the screen on and unlocked");
        }
        if (!PrivAccess.isPrivileged(mode)) {
            return new Result(false, "No way in is set up yet — open K-Task to set up "
                    + "Root, Shizuku or No root");
        }
        try {
            PrivBackend backend = PrivAccess.backend(app);
            List<HibernateEngine.Outcome> outcomes =
                    HibernateEngine.hibernate(app, backend, targets);
            return new Result(true, HibernateEngine.summary(outcomes, names));
        } catch (Exception e) {
            PrivAccess.invalidate();
            return new Result(false, "Could not run — "
                    + (e.getMessage() == null ? "access is not ready" : e.getMessage()));
        }
    }

    public static void notifyResult(Context ctx, String title, String text) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String channel = "ktask_results";
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(channel,
                        "Hibernate results", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("Results of scheduled and Quick Settings hibernate runs.");
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(ctx, MainActivity.class);
            PendingIntent pending = PendingIntent.getActivity(ctx, 7, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(ctx, channel)
                    : new Notification.Builder(ctx);
            nm.notify(42, b.setSmallIcon(R.drawable.ic_stat_sleep)
                    .setContentTitle(title).setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(pending).setAutoCancel(true).build());
        } catch (Exception ignored) {}
    }
}
