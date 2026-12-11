package com.cjd.ktaskzj;

import android.app.Application;

/** Offline-first: startup needs no network; online only helps update checks. */
public class KTaskApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        CrashHandler.install(this);
        ScheduleManager.sync(this);
    }
}
