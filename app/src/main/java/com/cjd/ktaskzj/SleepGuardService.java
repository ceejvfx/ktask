package com.cjd.ktaskzj;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The auto-sleep guard: while the user has "Sleep when the
 * screen turns off" on, this small foreground service listens
 * for the screen going off and puts the marked apps to sleep.
 *
 * It is deliberately simple and honest:
 *
 *   - it only runs while the setting is on (a quiet notification
 *     says so, as Android requires of foreground services),
 *   - if no way in (Root or Shizuku) is ready when the screen
 *     goes off, it does nothing and remembers the attempt —
 *     Settings shows it as one "Last auto-sleep" line — it
 *     never pretends an app slept,
 *   - No root mode can never run here: its settings-page trip
 *     needs the screen on and unlocked, so each screen-off with
 *     No root picked is remembered the same way, saying
 *     auto-sleep needs Root or Shizuku,
 *   - the screen-off broadcast can only be received by a live,
 *     registered receiver, which is why this service exists at
 *     all (a manifest receiver never hears it).
 */
public class SleepGuardService extends Service {

    private static final String CHANNEL_ID = "sleep_guard";
    private static final int NOTIFICATION_ID = 41;

    private BroadcastReceiver screenOffReceiver;
    private volatile boolean working;

    /** Starts or stops the guard to match the setting. Never
     *  throws: Android may refuse a foreground-service start
     *  from the background (after a reboot, say), and that
     *  refusal must not crash the caller — the next app open
     *  syncs again from the foreground. Returns whether the
     *  request was accepted. */
    public static boolean sync(Context ctx) {
        try {
            Intent intent = new Intent(ctx, SleepGuardService.class);
            if (AppState.autoSleep(ctx)) {
                if (Build.VERSION.SDK_INT >= 26) {
                    ctx.startForegroundService(intent);
                } else {
                    ctx.startService(intent);
                }
            } else {
                ctx.stopService(intent);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // The type must be named here as well as in the
        // manifest on Android 14+ (targetSdk 34), or the
        // system refuses the foreground start.
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, buildNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, buildNotification());
        }
        screenOffReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                onScreenOff();
            }
        };
        registerReceiver(screenOffReceiver, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!AppState.autoSleep(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (screenOffReceiver != null) {
            try { unregisterReceiver(screenOffReceiver); } catch (Exception ignored) { }
            screenOffReceiver = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification buildNotification() {
        NotificationManager nm =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Auto-sleep guard", NotificationManager.IMPORTANCE_MIN);
            channel.setDescription(
                    "Stays awake so K-Task can put apps to sleep when the screen turns off.");
            nm.createNotificationChannel(channel);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pending = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_stat_sleep)
                .setContentTitle("K-Task is watching")
                .setContentText("Marked apps will sleep when the screen turns off.")
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
    }

    /** The screen went off: put the marked apps to sleep, on a
     *  worker thread (shell conversations block). */
    private void onScreenOff() {
        if (working) return;
        if (!AppState.autoSleep(this)) return;
        working = true;
        final Context app = getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                runAutoSleep(app);
            } finally {
                working = false;
            }
        }, "ktaskzj-auto-sleep");
        t.setDaemon(true);
        t.start();
    }

    private void runAutoSleep(Context app) {
        // The marked apps, in the phone's own list order.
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
        } catch (Exception ignored) {
        }
        List<String> targets = SleepLogic.willSleep(
                installed, AppState.marked(app), AppState.safe(app), stopped,
                app.getPackageName());
        if (targets.isEmpty()) return;

        String mode = PrivAccess.mode(app);
        if (PrivAccess.MODE_NOROOT.equals(mode)) {
            // The settings-page trip needs the screen on and
            // unlocked — the exact opposite of this moment.
            // Remember the attempt, once per screen-off.
            AppState.recordLastAutoSleep(app, "Auto-sleep needs Root or Shizuku");
            return;
        }

        PrivBackend backend;
        try {
            backend = PrivAccess.backend(app);
        } catch (Exception e) {
            // No way in: remember the attempt, once per
            // screen-off, and stay quiet otherwise.
            AppState.recordLastAutoSleep(app, "Could not run — "
                    + (e.getMessage() == null
                            ? "access is not ready" : e.getMessage()));
            return;
        }
        List<HibernateEngine.Outcome> outcomes =
                HibernateEngine.hibernate(app, backend, targets);
        AppState.recordLastAutoSleep(app, HibernateEngine.summary(outcomes, names));
    }
}
