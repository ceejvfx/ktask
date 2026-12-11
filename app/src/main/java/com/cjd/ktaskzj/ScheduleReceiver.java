package com.cjd.ktaskzj;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires the daily schedule, re-arms for tomorrow, reports honestly. */
public class ScheduleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        ScheduleManager.sync(app); // next day, even if this run fails
        if (!AppState.scheduleOn(app)) return;
        final PendingResult pending = goAsync();
        Thread t = new Thread(() -> {
            try {
                MarkedHibernate.Result r = MarkedHibernate.run(app);
                AppState.recordLastSchedule(app, r.summary);
                MarkedHibernate.notifyResult(app, "Scheduled hibernate", r.summary);
            } finally {
                pending.finish();
            }
        }, "ktaskzj-schedule");
        t.setDaemon(true);
        t.start();
    }
}
