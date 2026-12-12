package com.cjd.ktaskzj;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The pure decisions of the No root mode, kept free of Android
 * classes so the desktop proof can check them.
 *
 * No root mode cannot stop apps directly. It does what the user
 * would do by hand: open each app's own settings page and tap
 * Force stop, one app at a time, driven by the accessibility
 * helper. Three pieces live here:
 *
 *   - the button-label matching (OEMs spell and case the labels
 *     differently, so matching is case-insensitive on the whole
 *     label, never on coordinates),
 *   - the per-app {@link Machine}: what to do with what the
 *     settings page is showing right now,
 *   - the run {@link Queue}: which app is next, and stopping
 *     cleanly between apps when the user cancels.
 */
public final class NoRootLogic {

    private NoRootLogic() {
    }

    // ------------------------------------------------------------------
    // Button labels
    // ------------------------------------------------------------------

    /**
     * Normalizes a visible label for comparison: trimmed,
     * lower-cased, runs of whitespace folded to one space, and a
     * trailing "." or "…" dropped (some pages render the button
     * as "Force stop…").
     */
    public static String normalize(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        while (t.endsWith(".") || t.endsWith("…")) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return t;
    }

    /** The Force stop button on an app's settings page, in any
     *  of its casings ("Force stop", "FORCE STOP", "Force Stop"). */
    public static boolean isForceStopLabel(String s) {
        return normalize(s).equals("force stop");
    }

    /** The button that confirms the Force stop question. Stock
     *  Android says "Force stop", some phones say "OK" or "Stop". */
    public static boolean isConfirmLabel(String s) {
        String t = normalize(s);
        return t.equals("ok") || t.equals("force stop") || t.equals("stop");
    }

    // ------------------------------------------------------------------
    // One app's outcome
    // ------------------------------------------------------------------

    public enum Result {
        /** Force stop was tapped and confirmed. */
        SLEPT,
        /** The Force stop button was already greyed out — the
         *  app was not running. Counts as asleep. */
        ALREADY_ASLEEP,
        /** The settings page never appeared at all. */
        PAGE_DID_NOT_OPEN,
        /** A settings page appeared, but no Force stop button
         *  could be found on it. */
        BUTTON_NOT_FOUND,
        /** Force stop was tapped, but the confirmation question
         *  never appeared (and the button never greyed out). */
        CONFIRM_NOT_FOUND,
        /** Marked Safe (or K-Task itself) by the time its turn
         *  came — never touched. */
        SAFE_SKIPPED
    }

    /** What the helper should do next, decided by the Machine. */
    public enum Action {
        WAIT,
        TAP_FORCE_STOP,
        TAP_CONFIRM,
        APP_SLEPT,
        APP_ALREADY_ASLEEP,
        APP_FAILED
    }

    // ------------------------------------------------------------------
    // The per-app state machine
    // ------------------------------------------------------------------

    /**
     * One app's trip through its settings page. The helper feeds
     * it what the screen shows; it answers with the next action.
     * Timeouts are the helper's job — it calls {@link #onTimeout}
     * when a phase has waited too long.
     */
    public static final class Machine {

        private static final int FOR_PAGE = 0;
        private static final int FOR_DIALOG = 1;
        private static final int SETTLED = 2;

        private int phase = FOR_PAGE;
        private boolean pageSeen;
        private Result failure;

        public void beginApp() {
            phase = FOR_PAGE;
            pageSeen = false;
            failure = null;
        }

        /** A settings page for this app is on screen (with or
         *  without its Force stop button). Only remembered —
         *  it is what tells a page that never opened apart from
         *  a page whose button could not be found. */
        public void noteSettingsPage() {
            if (phase == FOR_PAGE) pageSeen = true;
        }

        public boolean pageSeen() {
            return pageSeen;
        }

        /**
         * The Force stop button's state on the page being
         * shown: TRUE enabled, FALSE greyed out, null when no
         * such button is on screen right now.
         */
        public Action onForceStop(Boolean enabled) {
            if (phase == FOR_PAGE) {
                if (enabled == null) return Action.WAIT;
                if (enabled) {
                    phase = FOR_DIALOG;
                    return Action.TAP_FORCE_STOP;
                }
                phase = SETTLED;
                return Action.APP_ALREADY_ASLEEP;
            }
            if (phase == FOR_DIALOG && Boolean.FALSE.equals(enabled)) {
                // No confirmation question on this phone: the
                // tap itself greyed the button out, which is the
                // settings page's own way of saying it worked.
                phase = SETTLED;
                return Action.APP_SLEPT;
            }
            return Action.WAIT;
        }

        /** The confirmation question is on screen. */
        public Action onConfirmFound() {
            if (phase != FOR_DIALOG) return Action.WAIT;
            phase = SETTLED;
            return Action.TAP_CONFIRM;
        }

        /** The current phase waited too long. */
        public Action onTimeout() {
            if (phase == FOR_PAGE) {
                phase = SETTLED;
                failure = pageSeen ? Result.BUTTON_NOT_FOUND : Result.PAGE_DID_NOT_OPEN;
                return Action.APP_FAILED;
            }
            if (phase == FOR_DIALOG) {
                phase = SETTLED;
                failure = Result.CONFIRM_NOT_FOUND;
                return Action.APP_FAILED;
            }
            return Action.WAIT;
        }

        /** The failure behind APP_FAILED (null otherwise). */
        public Result failure() {
            return failure;
        }

        public boolean settled() {
            return phase == SETTLED;
        }

        public boolean waitingForPage() {
            return phase == FOR_PAGE;
        }

        public boolean waitingForDialog() {
            return phase == FOR_DIALOG;
        }
    }

    // ------------------------------------------------------------------
    // The run queue
    // ------------------------------------------------------------------

    /**
     * The apps of one run, in order. Cancellation is honoured
     * between apps: {@link #advance} refuses to move on once a
     * stop has been asked for, so the app on screen always
     * finishes its trip first.
     */
    public static final class Queue {

        private final List<String> pkgs;
        private int index;
        private boolean cancelRequested;

        public Queue(List<String> pkgs) {
            this.pkgs = new ArrayList<>(pkgs);
        }

        /** The app being worked on, or null when the run is over. */
        public String current() {
            return index < pkgs.size() ? pkgs.get(index) : null;
        }

        public int total() {
            return pkgs.size();
        }

        /** The run's apps in order (a copy). */
        public List<String> pkgs() {
            return new ArrayList<>(pkgs);
        }

        /** How many apps are fully done (the one on screen is
         *  number doneCount + 1). */
        public int doneCount() {
            return index;
        }

        /**
         * Moves to the next app. Returns false when there is no
         * next app — or when a stop was asked for, in which case
         * the run ends here, between apps.
         */
        public boolean advance() {
            if (cancelRequested) return false;
            index++;
            return index < pkgs.size();
        }

        public void requestCancel() {
            cancelRequested = true;
        }

        public boolean cancelRequested() {
            return cancelRequested;
        }

        public boolean finished() {
            return index >= pkgs.size();
        }
    }

    // ------------------------------------------------------------------
    // Wording
    // ------------------------------------------------------------------

    public static boolean isSuccess(Result result) {
        return result == Result.SLEPT || result == Result.ALREADY_ASLEEP;
    }

    /**
     * A one-line summary of a no-root run, in plain words.
     * Already-asleep apps count as asleep (they were not
     * running) and are named as such.
     */
    public static String summary(int total, int slept, int alreadyAsleep,
                                 List<String> failedNames, boolean stoppedEarly) {
        int asleep = slept + alreadyAsleep;
        StringBuilder sb = new StringBuilder();
        if (stoppedEarly) sb.append("Stopped — ");
        sb.append("Slept ").append(asleep).append(" of ").append(total);
        sb.append(total == 1 ? " app" : " apps");
        if (alreadyAsleep > 0) {
            sb.append(" (").append(alreadyAsleep)
                    .append(alreadyAsleep == 1 ? " was" : " were")
                    .append(" already asleep)");
        }
        if (!failedNames.isEmpty()) {
            sb.append(" — ").append(failedNames.size()).append(" skipped: ");
            for (int i = 0; i < failedNames.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(failedNames.get(i));
            }
        }
        return sb.toString();
    }
}
