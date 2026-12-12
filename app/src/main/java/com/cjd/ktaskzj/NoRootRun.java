package com.cjd.ktaskzj;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shared state of one No root sleep run, held in statics
 * because three different hands touch it:
 *
 *   - {@link MainActivity} starts the run and shows its
 *     progress (and, at the end, its summary),
 *   - {@link SleepAccessibilityService} drives it, app by app,
 *   - {@link NoRootStopReceiver} cancels it from the
 *     notification's Stop button.
 *
 * The service owns the queue and the per-app machine; this
 * class is only the noticeboard they all read: what is running,
 * how far it got, and what happened to each app. Results are
 * kept in the run's own list (for the end-of-run summary) the
 * moment each app settles, and a slept app's mark is cleared —
 * it is asleep now, so it leaves the "will sleep" selection.
 *
 * Android-only (Context for state).
 */
public final class NoRootRun {

    /** One finished app of the run. */
    public static final class Done {
        public final String pkg;
        public final String name;
        public final NoRootLogic.Result result;

        Done(String pkg, String name, NoRootLogic.Result result) {
            this.pkg = pkg;
            this.name = name;
            this.result = result;
        }
    }

    private static boolean active;
    private static boolean finished;
    private static boolean summaryShown = true;
    private static String type = "hibernate"; // or "kill"
    private static NoRootLogic.Queue queue;
    private static Map<String, String> names = new LinkedHashMap<>();
    private static final List<Done> done = new ArrayList<>();

    private NoRootRun() {
    }

    // ------------------------------------------------------------------
    // Starting and stopping
    // ------------------------------------------------------------------

    public static synchronized void begin(String runType, List<String> pkgs,
                                          Map<String, String> nameMap) {
        type = runType;
        queue = new NoRootLogic.Queue(pkgs);
        names = new LinkedHashMap<>(nameMap);
        done.clear();
        active = true;
        finished = false;
        summaryShown = false;
    }

    /** Asks the run to stop. The app on screen finishes its
     *  trip; the run ends before the next app starts. */
    public static void requestStop() {
        NoRootLogic.Queue q;
        synchronized (NoRootRun.class) {
            q = queue;
        }
        if (q != null) q.requestCancel();
    }

    public static synchronized boolean isActive() {
        return active;
    }

    public static synchronized boolean isFinished() {
        return finished;
    }

    public static synchronized boolean isKill() {
        return "kill".equals(type);
    }

    // ------------------------------------------------------------------
    // Progress, for the progress screen and the notification
    // ------------------------------------------------------------------

    public static synchronized NoRootLogic.Queue queue() {
        return queue;
    }

    public static synchronized String nameOf(String pkg) {
        String n = names.get(pkg);
        return n != null ? n : pkg;
    }

    public static synchronized int total() {
        return queue == null ? 0 : queue.total();
    }

    /** Apps fully done (the one on screen is doneCount + 1). */
    public static synchronized int doneCount() {
        return done.size();
    }

    /** The run's apps in order, for the progress list. */
    public static synchronized List<String> targetPkgs() {
        return queue == null ? new ArrayList<>() : queue.pkgs();
    }

    /** The app on screen right now, or null between apps. */
    public static synchronized String currentPkg() {
        return queue == null ? null : queue.current();
    }

    /** Settled apps so far (a copy), for the progress list. */
    public static synchronized List<Done> doneList() {
        return new ArrayList<>(done);
    }

    public static synchronized String currentName() {
        if (queue == null || queue.current() == null) return "";
        return nameOf(queue.current());
    }

    /** "Putting apps to sleep 3 of 9 — Facebook" (or, for a
     *  kill, "Killing 1 of 1 — Facebook"). */
    public static synchronized String progressLine() {
        if (queue == null) return "";
        int n = Math.min(done.size() + 1, queue.total());
        String verb = isKill() ? "Killing " : "Putting apps to sleep ";
        return verb + n + " of " + queue.total() + " — " + currentName();
    }

    // ------------------------------------------------------------------
    // Recording results
    // ------------------------------------------------------------------

    /**
     * Records one settled app: into the run's own list (for the
     * summary), into the slept-at times when the app really is
     * asleep, and out of the marked selection — a slept app is
     * done, so the Hibernate bar's count drops as runs finish.
     */
    public static synchronized void recordResult(Context ctx, String pkg,
                                                 NoRootLogic.Result result) {
        String name = nameOf(pkg);
        done.add(new Done(pkg, name, result));
        boolean ok = NoRootLogic.isSuccess(result);
        if (ok) {
            AppState.recordSlept(ctx, pkg, System.currentTimeMillis());
            java.util.Set<String> marked = AppState.marked(ctx);
            if (marked.remove(pkg)) AppState.setMarked(ctx, marked);
        }
    }

    /** The run is over. Whether it ended early is worked out
     *  from how many apps were processed. */
    public static synchronized void finish() {
        active = false;
        finished = true;
    }

    public static synchronized boolean stoppedEarly() {
        return finished && queue != null && done.size() < queue.total();
    }

    // ------------------------------------------------------------------
    // The end-of-run summary
    // ------------------------------------------------------------------

    public static synchronized boolean summaryPending() {
        return finished && !summaryShown;
    }

    public static synchronized void markSummaryShown() {
        summaryShown = true;
    }

    public static synchronized String summary() {
        int slept = 0;
        int already = 0;
        List<String> failed = new ArrayList<>();
        for (Done d : done) {
            if (d.result == NoRootLogic.Result.SLEPT) {
                slept++;
            } else if (d.result == NoRootLogic.Result.ALREADY_ASLEEP) {
                already++;
            } else {
                failed.add(d.name);
            }
        }
        return NoRootLogic.summary(total(), slept, already, failed, stoppedEarly());
    }
}
