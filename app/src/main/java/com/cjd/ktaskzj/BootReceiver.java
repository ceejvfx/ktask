package com.cjd.ktaskzj;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * After a reboot the auto-sleep guard is gone until something
 * restarts it. This receiver asks for that restart when the
 * setting is on; if Android refuses a background foreground
 * start on this phone, SleepGuardService.sync swallows it and
 * the next app open syncs from the foreground instead.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            SleepGuardService.sync(context);
        }
    }
}
