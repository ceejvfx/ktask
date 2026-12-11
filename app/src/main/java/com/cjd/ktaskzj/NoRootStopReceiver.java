package com.cjd.ktaskzj;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The Stop button on a No root run's progress notification.
 * It only asks the run to stop — {@link NoRootRun#requestStop}
 * sets the flag, the app on screen finishes its trip, and the
 * run ends before the next app. Nothing is interrupted
 * mid-tap.
 */
public class NoRootStopReceiver extends BroadcastReceiver {

    public static final String ACTION_STOP = "com.cjd.ktaskzj.NOROOT_STOP";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            NoRootRun.requestStop();
        }
    }
}
