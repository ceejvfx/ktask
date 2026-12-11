package com.cjd.ktaskzj;

import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the usage stats can honestly say about each app: how long
 * it was used in a window, and when it was last used. That feeds
 * the background lines on the Apps tab. Nothing here invents
 * numbers — without the usage-access permission every query
 * simply returns nothing, and the screen shows the "allow
 * access" row instead.
 *
 * Android-only.
 */
public final class UsageHelper {

    /** One app's usage inside the queried window. */
    public static final class Usage {
        public long foregroundMs;
        public long lastUsed;
    }

    private UsageHelper() {
    }

    /** True when the user has granted usage access. */
    public static boolean hasAccess(Context ctx) {
        try {
            AppOpsManager ops = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null) return false;
            int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), ctx.getPackageName());
            if (mode == AppOpsManager.MODE_DEFAULT && android.os.Build.VERSION.SDK_INT >= 29) {
                // Some phones report DEFAULT while the grant is
                // really there; the proof is in the querying.
                return !query(ctx, startOfToday(), System.currentTimeMillis()).isEmpty()
                        || hasAnyStats(ctx);
            }
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean hasAnyStats(Context ctx) {
        try {
            UsageStatsManager usm =
                    (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return false;
            long now = System.currentTimeMillis();
            List<UsageStats> list = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, now - 24L * 3600 * 1000, now);
            return list != null && !list.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    public static long startOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Usage per package between two times, aggregated over the
     *  system's daily buckets. Empty without usage access. */
    public static Map<String, Usage> query(Context ctx, long beginMs, long endMs) {
        Map<String, Usage> out = new HashMap<>();
        try {
            UsageStatsManager usm =
                    (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return out;
            List<UsageStats> list = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, beginMs, endMs);
            if (list == null) return out;
            for (UsageStats s : list) {
                Usage u = out.get(s.getPackageName());
                if (u == null) {
                    u = new Usage();
                    out.put(s.getPackageName(), u);
                }
                u.foregroundMs += s.getTotalTimeInForeground();
                if (s.getLastTimeUsed() > u.lastUsed) u.lastUsed = s.getLastTimeUsed();
            }
        } catch (Exception ignored) {
            // No access (or a shy OEM build): the screens cope.
        }
        return out;
    }
}
