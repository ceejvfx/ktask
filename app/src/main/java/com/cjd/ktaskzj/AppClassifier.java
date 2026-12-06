package com.cjd.ktaskzj;

/**
 * What the Apps tab can honestly say about one app — the
 * labels Greenify made familiar, computed only from facts the
 * phone itself reports:
 *
 *   HIBERNATED  — the system says the app is stopped
 *                 (ApplicationInfo.FLAG_STOPPED: set by a
 *                 force stop, cleared when the app is opened
 *                 again). True on every phone — no permission,
 *                 no helper.
 *   RECOMMENDED — the app is worth putting to sleep.
 *   NO_NEED     — the app is not bothering the phone.
 *   UNKNOWN     — this phone offers no honest signal, so the
 *                 app carries no label at all. Never guessed.
 *
 * RECOMMENDED and NO_NEED come from the best signal the phone
 * offers, in this order:
 *
 *   1. A Root or Shizuku helper is ready: the app's process is
 *      running right now -> RECOMMENDED; not running -> NO_NEED.
 *   2. Otherwise, when the user allowed usage access: the app
 *      was used within the last 3 days -> RECOMMENDED; not
 *      used in 3+ days, or never -> NO_NEED. (The usage stats
 *      only ever drive the label — their hours are never
 *      shown anywhere.)
 *
 * The stopped state always wins: a stopped app is HIBERNATED
 * whatever the other signals say.
 *
 * Pure (no Android classes) so the desktop proof can check it.
 */
public final class AppClassifier {

    public static final int UNKNOWN = 0;
    public static final int RECOMMENDED = 1;
    public static final int NO_NEED = 2;
    public static final int HIBERNATED = 3;

    /** "Used recently" on the usage-stats path: 3 days. An app
     *  last used inside this window counts as active; anything
     *  older — or never used — does not. */
    public static final long RECENT_MS = 3L * 24 * 3600 * 1000;

    private AppClassifier() {
    }

    /**
     * @param stopped     the system's stopped flag for the app
     * @param running     whether the app's process is running,
     *                    from the helper — or null when no helper
     *                    data is available this refresh
     * @param usageAccess whether usage access is granted
     * @param lastUsedMs  when the usage stats say the app was
     *                    last used (0 = no record)
     * @param nowMs       the current time
     */
    public static int classify(boolean stopped, Boolean running,
                               boolean usageAccess, long lastUsedMs, long nowMs) {
        if (stopped) return HIBERNATED;
        if (running != null) return running ? RECOMMENDED : NO_NEED;
        if (usageAccess) {
            return lastUsedMs > 0 && nowMs - lastUsedMs < RECENT_MS
                    ? RECOMMENDED : NO_NEED;
        }
        return UNKNOWN;
    }
}
