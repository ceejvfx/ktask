package com.cjd.ktaskzj;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The hands of No root mode.
 *
 * Android will not let a normal app force-stop other apps, so
 * this helper does what the user would do by hand, the way
 * Greenify's non-root mode does: for each picked app it opens
 * the app's own settings page (App info), taps "Force stop",
 * taps the confirmation, and moves on to the next app. The
 * decisions — which label counts as Force stop, what a greyed
 * button means, when a page has waited too long — live in
 * {@link NoRootLogic}; this class only looks at the screen and
 * taps.
 *
 * It does NOTHING while no run is going: events are dropped on
 * the floor unless {@link NoRootRun} says a run is active, and
 * it only ever looks for the Force stop and confirmation
 * labels, in Settings pages, during a run the user started.
 * Matching is by label text and content description,
 * case-insensitively — never by screen coordinates.
 *
 * The user turns this service on themselves in the system's
 * Accessibility settings; the app can only ask and check.
 */
public class SleepAccessibilityService extends AccessibilityService {

    private static final String CHANNEL_ID = "sleep_runs";
    private static final int NOTIFICATION_ID = 42;

    private static final long PAGE_TIMEOUT_MS = 7000;
    private static final long DIALOG_TIMEOUT_MS = 4500;
    private static final long SETTLE_DELAY_MS = 650;
    private static final long NEXT_APP_DELAY_MS = 550;
    private static final long TICK_MS = 300;
    private static final int MAX_NODES = 1500;
    private static final int MAX_DEPTH = 40;

    /** Packages whose windows count as "a settings page opened"
     *  even before any button is found (OEMs vary; the app-name
     *  and Force-stop checks cover the rest). */
    private static final Set<String> SETTINGS_PACKAGES = new HashSet<>(Arrays.asList(
            "com.android.settings",
            "com.miui.securitycenter",
            "com.miui.securityadd",
            "com.oplus.settings",
            "com.samsung.android.settings"));

    private static SleepAccessibilityService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final NoRootLogic.Machine machine = new NoRootLogic.Machine();

    private boolean running;
    private int phaseToken;
    private long launchUptime;
    private boolean freshWindowSeen;
    private boolean pageShown;
    private boolean scanPosted;

    // ------------------------------------------------------------------
    // Handing the run over
    // ------------------------------------------------------------------

    public static boolean isConnected() {
        return instance != null;
    }

    /**
     * Starts driving the run {@link NoRootRun} already holds.
     * Returns false when the helper is not connected (the user
     * has not turned it on, or it has not bound yet) — the
     * caller tells the user instead of pretending.
     */
    public static boolean kick() {
        SleepAccessibilityService s = instance;
        if (s == null) return false;
        s.startRun();
        return true;
    }

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        NotificationManager nm =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Sleep runs", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(
                    "Shows while No root mode is putting apps to sleep, with a Stop button.");
            nm.createNotificationChannel(channel);
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (instance == this) instance = null;
        if (running) endRun();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        if (running) endRun();
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {
        // Nothing to interrupt: between runs this service is idle.
    }

    // ------------------------------------------------------------------
    // The run
    // ------------------------------------------------------------------

    private void startRun() {
        if (running) return;
        NoRootLogic.Queue q = NoRootRun.queue();
        if (q == null || q.current() == null) {
            NoRootRun.finish();
            return;
        }
        running = true;
        showNotification();
        handler.post(tick);
        beginCurrentApp();
    }

    private void beginCurrentApp() {
        if (!running) return;
        NoRootLogic.Queue q = NoRootRun.queue();
        if (q == null || q.current() == null || q.cancelRequested()) {
            endRun();
            return;
        }
        machine.beginApp();
        pageShown = false;
        freshWindowSeen = false;
        launchUptime = SystemClock.uptimeMillis();
        updateNotification();
        String pkg = q.current();
        // Re-checked at its turn, not only when the run was
        // built: a Safe marking (or K-Task itself) is never
        // touched, whatever the queue holds.
        if (pkg.equals(getPackageName()) || AppState.safe(this).contains(pkg)) {
            settle(NoRootLogic.Result.SAFE_SKIPPED);
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            // No settings page is coming for this one.
            settle(NoRootLogic.Result.PAGE_DID_NOT_OPEN);
            return;
        }
        armTimeout(PAGE_TIMEOUT_MS);
    }

    /** Watches for a stop request while an app is still being
     *  waited for, and keeps the notification's count honest. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            NoRootLogic.Queue q = NoRootRun.queue();
            if (q != null && q.cancelRequested() && machine.waitingForPage()) {
                // Nothing has been tapped for this app yet, so
                // stopping here is still "between apps" clean.
                endRun();
                return;
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    private void armTimeout(long ms) {
        final int token = ++phaseToken;
        handler.postDelayed(() -> {
            if (!running || token != phaseToken) return;
            if (machine.onTimeout() == NoRootLogic.Action.APP_FAILED) {
                settle(machine.failure());
            }
        }, ms);
    }

    private void settle(NoRootLogic.Result result) {
        if (!running) return;
        phaseToken++; // every armed timeout for this app is stale now
        NoRootLogic.Queue q = NoRootRun.queue();
        if (q == null || q.current() == null) {
            endRun();
            return;
        }
        NoRootRun.recordResult(this, q.current(), result);
        updateNotification();
        boolean more = q.advance();
        if (pageShown) backFromSettingsPage();
        if (!more) {
            handler.postDelayed(this::endRun, 400);
        } else {
            handler.postDelayed(this::beginCurrentApp, NEXT_APP_DELAY_MS);
        }
    }

    private void endRun() {
        if (!running) return;
        running = false;
        phaseToken++;
        handler.removeCallbacks(tick);
        if (pageShown) {
            backFromSettingsPage();
            pageShown = false;
        }
        NotificationManager nm =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
        NoRootRun.finish();
        // Bring the app back so the user sees how it ended. If
        // the phone refuses the launch, the summary is still
        // waiting on the app's next open (NoRootRun keeps it).
        try {
            Intent open = new Intent(this, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(open);
        } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------
    // Looking at the screen
    // ------------------------------------------------------------------

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!running || event == null) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getEventTime() >= launchUptime) {
            // The settings page we just asked for is arriving;
            // only scans after this count (anything older may be
            // the previous app's page still on screen).
            freshWindowSeen = true;
        }
        if (scanPosted) return;
        scanPosted = true;
        handler.postDelayed(() -> {
            scanPosted = false;
            scan();
        }, 60);
    }

    private void scan() {
        if (!running || !freshWindowSeen) return;
        NoRootLogic.Queue q = NoRootRun.queue();
        if (q == null || q.current() == null) return;
        if (machine.settled()) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (machine.waitingForDialog()) {
            scanForConfirm(root);
        } else if (machine.waitingForPage()) {
            scanPage(root, q.current());
        }
    }

    private void scanPage(AccessibilityNodeInfo root, String pkg) {
        if (root == null) return;
        if (getPackageName().equals(String.valueOf(root.getPackageName()))) return;
        boolean settingsPage = SETTINGS_PACKAGES.contains(
                String.valueOf(root.getPackageName()));
        boolean nameHere = findText(root, NoRootRun.nameOf(pkg)) != null;
        // Only a verified settings page for THIS app may be
        // tapped: a known Settings package, or a page carrying
        // the app's own name. A stray "Force stop" label in
        // some other app's window (the user touched the phone,
        // a notification landed) is never tapped.
        if (!settingsPage && !nameHere) return;
        Found forceStop = findLabeled(root, true);
        machine.noteSettingsPage();
        pageShown = true;
        NoRootLogic.Action action = machine.onForceStop(
                forceStop == null ? null : forceStop.enabled);
        if (action == NoRootLogic.Action.TAP_FORCE_STOP && forceStop != null) {
            click(forceStop);
            armTimeout(DIALOG_TIMEOUT_MS);
        } else if (action == NoRootLogic.Action.APP_ALREADY_ASLEEP) {
            settle(NoRootLogic.Result.ALREADY_ASLEEP);
        }
    }

    private void scanForConfirm(AccessibilityNodeInfo root) {
        // The confirmation is only tapped in a Settings window
        // (or one carrying this app's name): a bare "OK" in an
        // unrelated dialog must never be confirmed for the user.
        Found confirm = confirmIn(root);
        if (confirm == null) {
            // The question may live in its own window.
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo w : windows) {
                    AccessibilityNodeInfo r = w.getRoot();
                    if (r == null || r == root) continue;
                    confirm = confirmIn(r);
                    if (confirm != null) break;
                }
            }
        }
        if (confirm != null) {
            if (machine.onConfirmFound() == NoRootLogic.Action.TAP_CONFIRM) {
                click(confirm);
                final int token = ++phaseToken;
                handler.postDelayed(() -> {
                    if (running && token == phaseToken) {
                        settle(NoRootLogic.Result.SLEPT);
                    }
                }, SETTLE_DELAY_MS);
            }
            return;
        }
        // No question appeared. Some phones stop the app the
        // moment Force stop is tapped — the greyed-out button
        // back on the page is the proof.
        if (root != null && confirmIn(root) == null
                && (SETTINGS_PACKAGES.contains(String.valueOf(root.getPackageName()))
                        || (NoRootRun.queue() != null
                                && NoRootRun.queue().current() != null
                                && findText(root, NoRootRun.nameOf(
                                        NoRootRun.queue().current())) != null))) {
            Found forceStop = findLabeled(root, true);
            if (forceStop != null && !forceStop.enabled) {
                if (machine.onForceStop(Boolean.FALSE) == NoRootLogic.Action.APP_SLEPT) {
                    settle(NoRootLogic.Result.SLEPT);
                }
            }
        }
    }

    /** The confirmation button in one window, or null when the
     *  window is not a Settings window and does not carry the
     *  current app's name. */
    private Found confirmIn(AccessibilityNodeInfo root) {
        if (root == null) return null;
        String pkg = String.valueOf(root.getPackageName());
        if (getPackageName().equals(pkg)) return null;
        NoRootLogic.Queue q = NoRootRun.queue();
        boolean verified = SETTINGS_PACKAGES.contains(pkg)
                || (q != null && q.current() != null
                        && findText(root, NoRootRun.nameOf(q.current())) != null);
        return verified ? findLabeled(root, false) : null;
    }

    /** Back only out of a verified settings page — never out
     *  of whatever app the user may have opened meanwhile. */
    private void backFromSettingsPage() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        String pkg = String.valueOf(root.getPackageName());
        NoRootLogic.Queue q = NoRootRun.queue();
        boolean verified = SETTINGS_PACKAGES.contains(pkg)
                || (q != null && q.current() != null
                        && findText(root, NoRootRun.nameOf(q.current())) != null);
        if (verified) {
            try { performGlobalAction(GLOBAL_ACTION_BACK); } catch (Exception ignored) { }
        }
    }

    // ------------------------------------------------------------------
    // Node hunting — labels and descriptions only, never geometry
    // ------------------------------------------------------------------

    private static final class Found {
        AccessibilityNodeInfo labelNode;
        boolean enabled;
    }

    private interface LabelMatcher {
        boolean matches(String s);
    }

    /**
     * Finds the node carrying a wanted label (as its text or its
     * content description). A Button-class node wins over a
     * plain text one; {@code enabled} is read from the clickable
     * ancestor that a tap would land on.
     */
    private Found findLabeled(AccessibilityNodeInfo root, boolean forceStop) {
        if (root == null) return null;
        if (getPackageName().equals(String.valueOf(root.getPackageName()))) return null;
        LabelMatcher matcher = forceStop
                ? NoRootLogic::isForceStopLabel
                : NoRootLogic::isConfirmLabel;
        Found first = null;
        Found button = null;
        Deque<AccessibilityNodeInfo> stack = new ArrayDeque<>();
        Deque<Integer> depths = new ArrayDeque<>();
        stack.push(root);
        depths.push(0);
        int visited = 0;
        while (!stack.isEmpty() && visited < MAX_NODES) {
            AccessibilityNodeInfo node = stack.pop();
            int depth = depths.pop();
            visited++;
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            if (matcher.matches(text == null ? null : text.toString())
                    || matcher.matches(desc == null ? null : desc.toString())) {
                Found f = new Found();
                f.labelNode = node;
                AccessibilityNodeInfo clickable = clickableAncestor(node);
                f.enabled = clickable != null ? clickable.isEnabled() : node.isEnabled();
                String cls = node.getClassName() == null
                        ? "" : node.getClassName().toString();
                if (cls.contains("Button")) {
                    button = f;
                    break;
                }
                if (first == null) first = f;
            }
            if (depth < MAX_DEPTH) {
                for (int i = node.getChildCount() - 1; i >= 0; i--) {
                    AccessibilityNodeInfo child = node.getChild(i);
                    if (child != null) {
                        stack.push(child);
                        depths.push(depth + 1);
                    }
                }
            }
        }
        return button != null ? button : first;
    }

    /** A node whose visible text is exactly {@code wanted}. */
    private AccessibilityNodeInfo findText(AccessibilityNodeInfo root, String wanted) {
        if (root == null || wanted == null || wanted.isEmpty()) return null;
        Deque<AccessibilityNodeInfo> stack = new ArrayDeque<>();
        Deque<Integer> depths = new ArrayDeque<>();
        stack.push(root);
        depths.push(0);
        int visited = 0;
        while (!stack.isEmpty() && visited < MAX_NODES) {
            AccessibilityNodeInfo node = stack.pop();
            int depth = depths.pop();
            visited++;
            CharSequence text = node.getText();
            if (text != null && wanted.equalsIgnoreCase(text.toString().trim())) {
                return node;
            }
            if (depth < MAX_DEPTH) {
                for (int i = node.getChildCount() - 1; i >= 0; i--) {
                    AccessibilityNodeInfo child = node.getChild(i);
                    if (child != null) {
                        stack.push(child);
                        depths.push(depth + 1);
                    }
                }
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo n = node;
        int hops = 0;
        while (n != null && hops < 6) {
            if (n.isClickable()) return n;
            n = n.getParent();
            hops++;
        }
        return null;
    }

    private void click(Found found) {
        AccessibilityNodeInfo target = clickableAncestor(found.labelNode);
        if (target == null) target = found.labelNode;
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    // ------------------------------------------------------------------
    // The progress notification (with its Stop button)
    // ------------------------------------------------------------------

    private void showNotification() {
        updateNotification();
    }

    private void updateNotification() {
        if (!running) return;
        NotificationManager nm =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPending = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, NoRootStopReceiver.class);
        stop.setAction(NoRootStopReceiver.ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getBroadcast(
                this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_sleep)
                .setContentTitle("K-Task — No root mode")
                .setContentText(NoRootRun.progressLine())
                .setContentIntent(openPending)
                .setOngoing(true)
                .addAction(0, "Stop", stopPending);
        nm.notify(NOTIFICATION_ID, b.build());
    }
}
