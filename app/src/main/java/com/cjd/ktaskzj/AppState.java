package com.cjd.ktaskzj;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * K-Task's remembered state, all in one preferences file:
 * the apps the user marked to sleep, the Safe apps, when each
 * app was last put to sleep, the appearance choice, the
 * auto-sleep switch, the last auto-sleep attempt (shown as one
 * line in Settings), and the first-run flags.
 *
 * Android-only (SharedPreferences).
 */
public final class AppState {

    public static final String PREFS = "ktaskzj";

    private static final String KEY_MARKED = "marked_packages";
    private static final String KEY_SAFE = "safe_packages";
    private static final String KEY_SAFE_DEFAULTS_DONE = "safe_defaults_done";
    private static final String KEY_APPEARANCE = "appearance";
    private static final String KEY_AUTO_SLEEP = "auto_sleep_on_screen_off";
    private static final String KEY_LAST_AUTO_WHEN = "last_auto_sleep_when";
    private static final String KEY_LAST_AUTO_RESULT = "last_auto_sleep_result";
    private static final String KEY_INTRO_SEEN = "intro_seen";
    private static final String KEY_WARNED = "hibernate_warned";
    private static final String KEY_NOROOT_WARNED = "noroot_warned";
    private static final String KEY_SLEPT_PREFIX = "slept_at_";
    private static final String KEY_HAPTICS = "haptics_on";
    private static final String KEY_ACCENT = "accent";
    private static final String KEY_LAST_SEEN_VERSION = "last_seen_version_code";
    private static final String KEY_SCHEDULE_ON = "schedule_on";
    private static final String KEY_SCHEDULE_HOUR = "schedule_hour";
    private static final String KEY_SCHEDULE_MINUTE = "schedule_minute";
    private static final String KEY_LAST_SCHEDULE_WHEN = "last_schedule_when";
    private static final String KEY_LAST_SCHEDULE_RESULT = "last_schedule_result";
    private static final String KEY_CRASH_REPORT = "last_crash_report";

    private AppState() {
    }

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------
    // Marked to sleep / Safe
    // ------------------------------------------------------------------

    public static Set<String> marked(Context ctx) {
        Set<String> raw = prefs(ctx).getStringSet(KEY_MARKED, null);
        return raw == null ? new HashSet<>() : new HashSet<>(raw);
    }

    public static void setMarked(Context ctx, Set<String> packages) {
        prefs(ctx).edit().putStringSet(KEY_MARKED, new HashSet<>(packages)).apply();
    }

    public static Set<String> safe(Context ctx) {
        Set<String> raw = prefs(ctx).getStringSet(KEY_SAFE, null);
        return raw == null ? new HashSet<>() : new HashSet<>(raw);
    }

    public static void setSafe(Context ctx, Set<String> packages) {
        prefs(ctx).edit().putStringSet(KEY_SAFE, new HashSet<>(packages)).apply();
    }

    public static boolean safeDefaultsDone(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SAFE_DEFAULTS_DONE, false);
    }

    public static void markSafeDefaultsDone(Context ctx) {
        prefs(ctx).edit().putBoolean(KEY_SAFE_DEFAULTS_DONE, true).apply();
    }

    // ------------------------------------------------------------------
    // When each app was last put to sleep
    // ------------------------------------------------------------------

    public static void recordSlept(Context ctx, String pkg, long whenMs) {
        prefs(ctx).edit().putLong(KEY_SLEPT_PREFIX + pkg, whenMs).apply();
    }

    /** Package -> last slept time, for every app ever slept. */
    public static Map<String, Long> sleptAtMap(Context ctx) {
        Map<String, Long> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs(ctx).getAll().entrySet()) {
            if (e.getKey().startsWith(KEY_SLEPT_PREFIX) && e.getValue() instanceof Long) {
                out.put(e.getKey().substring(KEY_SLEPT_PREFIX.length()), (Long) e.getValue());
            }
        }
        return out;
    }

    /** Forgets one app's slept time (it was opened on purpose,
     *  or uninstalled). */
    public static void forgetSlept(Context ctx, String pkg) {
        prefs(ctx).edit().remove(KEY_SLEPT_PREFIX + pkg).apply();
    }

    // ------------------------------------------------------------------
    // The last auto-sleep attempt (one line in Settings)
    // ------------------------------------------------------------------

    /** Remembers one auto-sleep attempt: when it happened and
     *  how it ended, in plain words. Only the latest is kept —
     *  it backs the single "Last auto-sleep" line in Settings. */
    public static void recordLastAutoSleep(Context ctx, String result) {
        prefs(ctx).edit()
                .putLong(KEY_LAST_AUTO_WHEN, System.currentTimeMillis())
                .putString(KEY_LAST_AUTO_RESULT, result)
                .apply();
    }

    /** When the last auto-sleep attempt happened (0 = never). */
    public static long lastAutoSleepWhen(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_AUTO_WHEN, 0);
    }

    /** How the last auto-sleep attempt ended ("" = never). */
    public static String lastAutoSleepResult(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_AUTO_RESULT, "");
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    /** 0 = System, 1 = Light, 2 = Dark. */
    public static int appearance(Context ctx) {
        return prefs(ctx).getInt(KEY_APPEARANCE, 0);
    }

    public static void setAppearance(Context ctx, int value) {
        prefs(ctx).edit().putInt(KEY_APPEARANCE, value).apply();
    }

    public static boolean autoSleep(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO_SLEEP, false);
    }

    public static void setAutoSleep(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_SLEEP, on).apply();
    }

    // ------------------------------------------------------------------
    // First run
    // ------------------------------------------------------------------

    public static boolean introSeen(Context ctx) {
        return prefs(ctx).getBoolean(KEY_INTRO_SEEN, false);
    }

    public static void markIntroSeen(Context ctx) {
        prefs(ctx).edit().putBoolean(KEY_INTRO_SEEN, true).apply();
    }

    /** The plain warning before the first hibernate (messages and
     *  alarms of slept apps pause) has been shown and accepted. */
    public static boolean hibernateWarned(Context ctx) {
        return prefs(ctx).getBoolean(KEY_WARNED, false);
    }

    public static void markHibernateWarned(Context ctx) {
        prefs(ctx).edit().putBoolean(KEY_WARNED, true).apply();
    }

    /** The No root warning (the screen flips through Settings
     *  pages by itself — do not touch the phone) has been shown
     *  and accepted. Separate from the general warning: someone
     *  who first slept apps with root still needs this one before
     *  their first no-root run. */
    public static boolean noRootWarned(Context ctx) {
        return prefs(ctx).getBoolean(KEY_NOROOT_WARNED, false);
    }

    public static void markNoRootWarned(Context ctx) {
        prefs(ctx).edit().putBoolean(KEY_NOROOT_WARNED, true).apply();
    }

    // ------------------------------------------------------------------
    // v0.10: haptics, accent, what's-new, schedule, crash report
    // ------------------------------------------------------------------

    public static boolean haptics(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HAPTICS, true);
    }
    public static void setHaptics(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_HAPTICS, on).apply();
    }
    public static int accent(Context ctx) {
        return FeatureLogic.clampAccent(prefs(ctx).getInt(KEY_ACCENT, 0));
    }
    public static void setAccent(Context ctx, int value) {
        prefs(ctx).edit().putInt(KEY_ACCENT, FeatureLogic.clampAccent(value)).apply();
    }
    public static int lastSeenVersionCode(Context ctx) {
        return prefs(ctx).getInt(KEY_LAST_SEEN_VERSION, 0);
    }
    public static void setLastSeenVersionCode(Context ctx, int code) {
        prefs(ctx).edit().putInt(KEY_LAST_SEEN_VERSION, code).apply();
    }
    public static boolean scheduleOn(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SCHEDULE_ON, false);
    }
    public static void setScheduleOn(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_SCHEDULE_ON, on).apply();
    }
    public static int scheduleHour(Context ctx) {
        return prefs(ctx).getInt(KEY_SCHEDULE_HOUR, 23);
    }
    public static int scheduleMinute(Context ctx) {
        return prefs(ctx).getInt(KEY_SCHEDULE_MINUTE, 0);
    }
    public static void setScheduleTime(Context ctx, int hour, int minute) {
        prefs(ctx).edit().putInt(KEY_SCHEDULE_HOUR, hour)
                .putInt(KEY_SCHEDULE_MINUTE, minute).apply();
    }
    public static void recordLastSchedule(Context ctx, String result) {
        prefs(ctx).edit().putLong(KEY_LAST_SCHEDULE_WHEN, System.currentTimeMillis())
                .putString(KEY_LAST_SCHEDULE_RESULT, result).apply();
    }
    public static long lastScheduleWhen(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_SCHEDULE_WHEN, 0);
    }
    public static String lastScheduleResult(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_SCHEDULE_RESULT, "");
    }
    /** Local only — shown in Settings for copy/share, never sent. */
    public static void saveCrashReport(Context ctx, String report) {
        prefs(ctx).edit().putString(KEY_CRASH_REPORT, report).commit();
    }
    public static String crashReport(Context ctx) {
        return prefs(ctx).getString(KEY_CRASH_REPORT, "");
    }
    public static void clearCrashReport(Context ctx) {
        prefs(ctx).edit().remove(KEY_CRASH_REPORT).apply();
    }
}
