package com.cjd.ktaskzj;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Daily auto-hibernate schedule. Exact when Android allows it;
 * otherwise an inexact alarm that may be delayed — Settings
 * says so honestly and offers the exact-alarm permission page.
 * Safe apps are respected by MarkedHibernate. Offline.
 */
public final class ScheduleManager {
    private ScheduleManager() {}

    private static PendingIntent pending(Context ctx) {
        Intent intent = new Intent(ctx, ScheduleReceiver.class);
        return PendingIntent.getBroadcast(ctx, 73, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static boolean canExact(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /** (Re)arms or cancels the alarm to match settings. Returns next trigger or 0. */
    public static long sync(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return 0;
            PendingIntent pi = pending(ctx);
            am.cancel(pi);
            if (!AppState.scheduleOn(ctx)) return 0;
            long when = FeatureLogic.nextTriggerMs(System.currentTimeMillis(),
                    AppState.scheduleHour(ctx), AppState.scheduleMinute(ctx));
            if (canExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            }
            return when;
        } catch (Exception e) {
            return 0;
        }
    }
}
