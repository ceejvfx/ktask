import com.cjd.ktaskzj.AppClassifier;
import com.cjd.ktaskzj.Catalogue;
import com.cjd.ktaskzj.Friendly;
import com.cjd.ktaskzj.HibernateEngine;
import com.cjd.ktaskzj.MemInfo;
import com.cjd.ktaskzj.NoRootLogic;
import com.cjd.ktaskzj.PrivBackend;
import com.cjd.ktaskzj.ShellClient;
import com.cjd.ktaskzj.ShellProtocol;
import com.cjd.ktaskzj.ShellServer;
import com.cjd.ktaskzj.FeatureLogic;
import com.cjd.ktaskzj.GuideLogic;
import com.cjd.ktaskzj.BackNav;
import com.cjd.ktaskzj.ReportLogic;
import com.cjd.ktaskzj.SleepLogic;

import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Desktop proof for K-Task's core logic:
 *
 *   - SleepLogic: who will sleep, Select all vs Clear.
 *   - AppClassifier: the three labels — the stopped flag wins,
 *     the helper path (running / not running), the usage-stats
 *     path (recent / 3+ days / never), and the no-signal case
 *     where no label may be guessed.
 *   - MemInfo: the by-process section of a meminfo dump is
 *     read, an app's processes are added together, and the
 *     memory figures are worded the way the rows show them.
 *   - The tab set: MainActivity's source declares exactly two
 *     tabs, Apps and Settings (the Wake-ups and History tabs
 *     were removed in v0.3 — this keeps them from creeping
 *     back).
 *   - Catalogue: entry found / entry missing (healthy catalogue)
 *     / not a catalogue at all — the missing-entry case is the
 *     one the update check must treat as "up to date".
 *   - The shell conversation: a real ShellServer on one end of a
 *     pair of pipes, a real ShellClient on the other, running
 *     real commands through the desktop's own shell.
 *   - HibernateEngine against a scripted fake backend: the
 *     force-stop + pidof verification, and the recents task-id
 *     reading that Kill depends on.
 *   - NoRootLogic: the button-label matching, the per-app
 *     settings-page state machine (happy path, already asleep,
 *     page never opens, button missing, question missing, the
 *     no-question phone), and the run queue with its
 *     stop-between-apps rule.
 */
public class TestMain {

    private static int failures = 0;

    private static void check(boolean cond, String label) {
        System.out.println((cond ? "  OK   " : "  FAIL ") + label);
        if (!cond) failures++;
    }

    /** A backend that answers from a script, for the engine tests. */
    private static final class FakeBackend implements PrivBackend {
        final Map<String, ShellProtocol.Result> script = new HashMap<>();
        final List<String> sent = new ArrayList<>();

        @Override
        public ShellProtocol.Result exec(String command) {
            sent.add(command);
            ShellProtocol.Result r = script.get(command);
            return r != null ? r : new ShellProtocol.Result(0, "");
        }

        @Override
        public void ping() {
        }

        @Override
        public void close() {
        }
    }

    public static void main(String[] args) throws Exception {
        testSleepLogic();
        testClassifier();
        testMemInfo();
        testTabSet();
        testCatalogue();
        testShellConversation();
        testShellWatchdog();
        testEngine();
        testNoRootLabels();
        testNoRootMachine();
        testNoRootQueue();
        testNoRootWording();
        testFeatureLogic();
        testGuideLogic();
        testBackNav();
        testReportLogic();
        System.out.println(failures == 0
                ? "ALL CHECKS PASSED"
                : failures + " CHECK(S) FAILED");
        if (failures > 0) System.exit(1);
    }

    private static void testSleepLogic() {
        System.out.println("SleepLogic:");
        List<String> all = Arrays.asList(
                "com.facebook.katana", "com.ss.android.ugc.trill",
                "com.gcash", "com.facebook.orca", "com.cjd.ktaskzj");
        Set<String> marked = new HashSet<>(Arrays.asList(
                "com.facebook.katana", "com.ss.android.ugc.trill", "com.facebook.orca"));
        Set<String> safe = new HashSet<>(Arrays.asList("com.facebook.orca"));
        Set<String> stopped = new HashSet<>();

        List<String> will = SleepLogic.willSleep(all, marked, safe, stopped,
                "com.cjd.ktaskzj");
        check(will.equals(Arrays.asList("com.facebook.katana", "com.ss.android.ugc.trill")),
                "willSleep keeps marked, drops Safe and self");
        check(!SleepLogic.allSelected(all, marked, safe, stopped, "com.cjd.ktaskzj"),
                "not all selected while GCash is unmarked");

        marked.add("com.gcash");
        check(SleepLogic.allSelected(all, marked, safe, stopped, "com.cjd.ktaskzj"),
                "all selected once every selectable app is marked (Safe does not count)");
        check(SleepLogic.willSleep(all, marked, safe, stopped,
                "com.cjd.ktaskzj").size() == 3,
                "Select all never pulls in a Safe app");

        stopped.add("com.gcash");
        check(SleepLogic.willSleep(all, marked, safe, stopped,
                "com.cjd.ktaskzj").size() == 2,
                "a hibernated app is never a sleep target, even when marked");
        check(SleepLogic.allSelected(all, marked, safe, stopped, "com.cjd.ktaskzj"),
                "a hibernated app does not block Select all reading Clear");
    }

    private static void testClassifier() {
        System.out.println("AppClassifier:");
        long now = 1700000000000L;
        long hour = 3600L * 1000;
        check(AppClassifier.classify(true, Boolean.TRUE, true, now - hour, now)
                == AppClassifier.HIBERNATED,
                "the stopped flag wins over running and usage evidence");
        check(AppClassifier.classify(true, null, false, 0, now)
                == AppClassifier.HIBERNATED,
                "stopped alone reads Hibernated — no permission, no helper");
        check(AppClassifier.classify(false, Boolean.TRUE, false, 0, now)
                == AppClassifier.RECOMMENDED,
                "helper path: running now reads Recommended");
        check(AppClassifier.classify(false, Boolean.FALSE, true, now - hour, now)
                == AppClassifier.NO_NEED,
                "helper path: not running reads No need (helper data wins over usage)");
        check(AppClassifier.classify(false, null, true, now - hour, now)
                == AppClassifier.RECOMMENDED,
                "usage path: used an hour ago reads Recommended");
        check(AppClassifier.classify(false, null, true, now - 2 * 24 * hour, now)
                == AppClassifier.RECOMMENDED,
                "usage path: used two days ago still counts as recent");
        check(AppClassifier.classify(false, null, true, now - 4 * 24 * hour, now)
                == AppClassifier.NO_NEED,
                "usage path: not used in 3+ days reads No need");
        check(AppClassifier.classify(false, null, true, 0, now)
                == AppClassifier.NO_NEED,
                "usage path: never used reads No need");
        check(AppClassifier.classify(false, null, false, now - hour, now)
                == AppClassifier.UNKNOWN,
                "no helper and no usage access: no label is guessed");
    }

    private static void testMemInfo() {
        System.out.println("MemInfo + memory wording:");
        String dump = "Applications Memory Usage (in Kilobytes):\n"
                + "Uptime: 123456 Realtime: 123456\n"
                + "\n"
                + "Total PSS by process:\n"
                + "    182,340K: com.facebook.katana (pid 12345 / activities)\n"
                + "     95,210K: com.facebook.katana:push (pid 12399 / services)\n"
                + "     45,000K: com.example.small (pid 777)\n"
                + "\n"
                + "Total PSS by OOM adjustment:\n"
                + "    999,999K: com.fake.app (pid 1 / activities)\n";
        Map<String, Long> procs = MemInfo.pssByProcess(dump);
        check(procs.size() == 3 && !procs.containsKey("com.fake.app"),
                "only the by-process section of the dump is read");
        check(MemInfo.packagePssKb(procs, "com.facebook.katana") == 182340L + 95210L,
                "an app's own and sub-process memory are added together");
        check(MemInfo.packagePssKb(procs, "com.example.small") == 45000L,
                "a single-process app reads its own figure");
        check(MemInfo.packagePssKb(procs, "com.not.running") == -1,
                "no process in the dump reads as not running");
        check(MemInfo.pssByProcess("no dump at all").isEmpty()
                && MemInfo.pssByProcess(null).isEmpty(),
                "a dump without the section reads as no data, never as zero");
        check(Friendly.formatMemory(182 * 1024).equals("182 MB")
                && Friendly.formatMemory(512).equals("512 KB")
                && Friendly.formatMemory(1536 * 1024).equals("1.5 GB"),
                "memory is worded in KB, whole MB, or GB with one decimal");
    }

    private static void testTabSet() throws Exception {
        System.out.println("Tab set:");
        String source = null;
        String[] candidates = {
                "app/src/main/java/com/cjd/ktaskzj/MainActivity.java",
                System.getProperty("user.home")
                        + "/workspace/ktaskzj/app/src/main/java/com/cjd/ktaskzj/MainActivity.java",
        };
        for (String path : candidates) {
            try {
                source = new String(java.nio.file.Files.readAllBytes(
                        java.nio.file.Paths.get(path)),
                        java.nio.charset.StandardCharsets.UTF_8);
                break;
            } catch (Exception ignored) {
            }
        }
        check(source != null, "MainActivity source found for the tab-set check");
        if (source == null) return;
        check(source.contains("String[] names = {\"Apps\", \"Settings\"};"),
                "the tab bar declares exactly two tabs: Apps and Settings");
        check(!source.contains("TAB_WAKEUPS") && !source.contains("TAB_HISTORY"),
                "no Wake-ups or History tab remains in the activity");
    }

    private static void testCatalogue() {
        System.out.println("Catalogue:");
        String withApp = "{\"apps\":["
                + "{\"package\":\"com.cjd.ziijhaypack\",\"versionCode\":3},"
                + "{\"package\":\"com.cjd.ktaskzj\",\"versionCode\":2,"
                + "\"versionName\":\"0.2\",\"whatsNew\":\"New things\","
                + "\"downloadUrl\":\"https://example.com/k.apk\","
                + "\"apkSizeBytes\":12345,\"sha256\":\"ab12\"}]}";
        Catalogue.Entry e = Catalogue.entryFor(withApp, "com.cjd.ktaskzj");
        check(e != null && e.versionCode == 2 && "0.2".equals(e.versionName)
                && e.apkSizeBytes == 12345 && "ab12".equals(e.sha256),
                "an entry is read whole");

        String withoutApp = "{\"apps\":[{\"package\":\"com.cjd.ziijhaypack\","
                + "\"versionCode\":3}]}";
        check(Catalogue.entryFor(withoutApp, "com.cjd.ktaskzj") == null
                && Catalogue.isCatalogue(withoutApp),
                "missing entry: no entry, but the catalogue is healthy "
                        + "(the update check reads this as up to date)");

        check(!Catalogue.isCatalogue("{\"nope\":true}")
                && !Catalogue.isCatalogue("not json at all")
                && Catalogue.entryFor("not json at all", "com.cjd.ktaskzj") == null,
                "a non-catalogue body is told apart from a healthy one");
    }

    private static void testShellConversation() throws Exception {
        System.out.println("Shell conversation:");
        System.setProperty("ktaskzj.shell", "/bin/sh");
        PipedInputStream clientIn = new PipedInputStream(64 * 1024);
        PipedOutputStream serverOut = new PipedOutputStream(clientIn);
        PipedInputStream serverIn = new PipedInputStream(64 * 1024);
        PipedOutputStream clientOut = new PipedOutputStream(serverIn);
        Thread server = new Thread(() -> {
            try {
                new ShellServer().serve(serverIn, serverOut);
            } catch (IOException ignored) {
            }
        });
        server.setDaemon(true);
        server.start();

        ShellClient client = new ShellClient(clientIn, clientOut);
        client.ping();
        check(true, "handshake + ping");
        ShellProtocol.Result echo = client.exec("echo hello-from-helper");
        check(echo.exitCode == 0 && echo.trimmed().equals("hello-from-helper"),
                "a command runs and its output comes back");
        ShellProtocol.Result fail = client.exec("exit 3");
        check(fail.exitCode == 3, "exit codes are reported honestly");
        boolean refused = false;
        try {
            client.exec("echo ok; rm -rf /");
        } catch (IOException expected) {
            refused = true;
        }
        check(refused, "shell punctuation a package name cannot contain is refused");
        client.close();
    }

    private static void testShellWatchdog() throws Exception {
        System.out.println("ShellClient watchdog:");
        // A helper that handshakes then never answers: the call
        // must fail in bounded time, not hang the screen.
        PipedInputStream clientIn = new PipedInputStream(65536);
        PipedOutputStream serverOut = new PipedOutputStream(clientIn);
        PipedInputStream serverIn = new PipedInputStream(65536);
        PipedOutputStream clientOut = new PipedOutputStream(serverIn);
        java.io.DataOutputStream handshake =
                new java.io.DataOutputStream(serverOut);
        handshake.writeInt(ShellProtocol.MAGIC);
        handshake.writeInt(ShellProtocol.VERSION);
        handshake.flush();
        ShellClient client = new ShellClient(clientIn, clientOut, 600, 600);
        long started = System.currentTimeMillis();
        boolean failed = false;
        try {
            client.exec("dumpsys meminfo");
        } catch (IOException e) {
            failed = true;
        }
        check(failed && System.currentTimeMillis() - started < 10000,
                "a silent helper fails the call instead of hanging it");
        client.close();
    }

    private static void testEngine() throws Exception {
        System.out.println("HibernateEngine:");
        check(HibernateEngine.isPackageName("com.facebook.katana")
                && HibernateEngine.isPackageName("a.b")
                && !HibernateEngine.isPackageName("facebook")
                && !HibernateEngine.isPackageName("com.x; rm -rf /")
                && !HibernateEngine.isPackageName(""),
                "package names are validated before they reach a command");

        FakeBackend backend = new FakeBackend();
        backend.script.put("am force-stop com.example.app",
                new ShellProtocol.Result(0, ""));
        backend.script.put("pidof com.example.app",
                new ShellProtocol.Result(1, ""));
        HibernateEngine.Outcome slept = HibernateEngine.hibernateOne(backend, "com.example.app");
        check(slept.slept, "force-stop + empty pidof reads as asleep");

        backend.script.put("pidof com.example.app",
                new ShellProtocol.Result(0, "12345"));
        HibernateEngine.Outcome awake = HibernateEngine.hibernateOne(backend, "com.example.app");
        check(!awake.slept, "a living pid reads as could-not-be-stopped, honestly");

        backend.script.put("dumpsys activity recents", new ShellProtocol.Result(0,
                "  * Task{9f2c1 #42 type=standard A=10123:com.example.app U=0 visible=false}\n"
                + "  * Task{77aa0 #7 type=standard A=10098:com.other.app U=0 visible=true}\n"));
        List<Integer> ids = HibernateEngine.taskIdsFor(backend, "com.example.app");
        check(ids.equals(Arrays.asList(42)), "recents task ids are read for the right app");

        // A look-alike package must never be matched: Kill
        // clearing com.example.app2's task for com.example.app
        // would touch an app the user never picked.
        List<Integer> lookalike = HibernateEngine.parseTaskIds(
                "  * Task{a #11 A=1:com.example.app2 U=0}\n"
                + "  * Task{b #12 A=1:com.example.app/.Main U=0}\n"
                + "  * Task{c #13 A=1:xcom.example.app U=0}\n",
                "com.example.app");
        check(lookalike.equals(Arrays.asList(12)),
                "recents matching is exact-package, never a substring");

        backend.script.put("pidof com.example.app",
                new ShellProtocol.Result(127, ""));
        check(!HibernateEngine.hibernateOne(backend, "com.example.app").slept,
                "a pidof that cannot answer never reads as asleep");

        Map<String, String> names = new HashMap<>();
        names.put("com.example.app", "Example");
        names.put("com.other.app", "Other");
        List<HibernateEngine.Outcome> outcomes = Arrays.asList(slept, awake);
        check(HibernateEngine.summary(outcomes, names)
                        .equals("Slept 1 of 2 — 1 could not be stopped: Example"),
                "the run summary says exactly what happened");

        // Sleep-run animation progress: onStart/onDone must
        // bracket each app's real work, in order — the UI
        // pulses a row only between its own pair.
        FakeBackend runBackend = new FakeBackend();
        runBackend.script.put("am force-stop com.example.app",
                new ShellProtocol.Result(0, ""));
        runBackend.script.put("pidof com.example.app",
                new ShellProtocol.Result(1, ""));
        runBackend.script.put("am force-stop com.other.app",
                new ShellProtocol.Result(0, ""));
        runBackend.script.put("pidof com.other.app",
                new ShellProtocol.Result(0, "777"));
        java.util.List<String> events = new ArrayList<>();
        List<HibernateEngine.Outcome> run = HibernateEngine.hibernate(
                null, runBackend,
                Arrays.asList("com.example.app", "com.other.app"),
                new HibernateEngine.Progress() {
                    @Override public void onStart(String pkg) {
                        events.add("start:" + pkg);
                    }
                    @Override public void onDone(HibernateEngine.Outcome o) {
                        events.add("done:" + o.pkg + ":" + o.slept);
                    }
                });
        check(events.equals(Arrays.asList(
                        "start:com.example.app", "done:com.example.app:true",
                        "start:com.other.app", "done:com.other.app:false")),
                "progress brackets each app in order, slept and failed alike");
        check(run.size() == 2 && run.get(0).slept && !run.get(1).slept,
                "progress run outcomes stay honest");
    }

    private static void testNoRootLabels() {
        System.out.println("NoRootLogic labels:");
        check(NoRootLogic.isForceStopLabel("Force stop")
                && NoRootLogic.isForceStopLabel("FORCE STOP")
                && NoRootLogic.isForceStopLabel("Force Stop")
                && NoRootLogic.isForceStopLabel("  force   stop ")
                && NoRootLogic.isForceStopLabel("Force stop…"),
                "the Force stop button is matched in any casing");
        check(!NoRootLogic.isForceStopLabel("Force stopping")
                && !NoRootLogic.isForceStopLabel("Uninstall")
                && !NoRootLogic.isForceStopLabel("Stop")
                && !NoRootLogic.isForceStopLabel("")
                && !NoRootLogic.isForceStopLabel(null),
                "other buttons are not mistaken for Force stop");
        check(NoRootLogic.isConfirmLabel("OK")
                && NoRootLogic.isConfirmLabel("ok")
                && NoRootLogic.isConfirmLabel("Force stop")
                && NoRootLogic.isConfirmLabel("Stop")
                && NoRootLogic.isConfirmLabel("STOP"),
                "the confirmation button is matched in its known wordings");
        check(!NoRootLogic.isConfirmLabel("Cancel")
                && !NoRootLogic.isConfirmLabel("Force")
                && !NoRootLogic.isConfirmLabel("")
                && !NoRootLogic.isConfirmLabel(null),
                "Cancel is never treated as a confirmation");
    }

    private static void testNoRootMachine() {
        System.out.println("NoRootLogic machine:");
        NoRootLogic.Machine m = new NoRootLogic.Machine();

        // The happy trip: page, tap, question, confirm.
        m.beginApp();
        check(m.onForceStop(null) == NoRootLogic.Action.WAIT,
                "no button yet: keep waiting");
        check(m.onConfirmFound() == NoRootLogic.Action.WAIT,
                "a confirmation means nothing before the tap");
        check(m.onForceStop(Boolean.TRUE) == NoRootLogic.Action.TAP_FORCE_STOP,
                "an enabled Force stop button is tapped");
        check(m.onConfirmFound() == NoRootLogic.Action.TAP_CONFIRM
                && m.settled(),
                "the question's button is tapped and the app is done");

        // Already asleep: the button is greyed out on arrival.
        m.beginApp();
        check(m.onForceStop(Boolean.FALSE) == NoRootLogic.Action.APP_ALREADY_ASLEEP
                && m.settled(),
                "a greyed-out Force stop button counts as already asleep");

        // The page never opens at all.
        m.beginApp();
        check(m.onTimeout() == NoRootLogic.Action.APP_FAILED
                && m.failure() == NoRootLogic.Result.PAGE_DID_NOT_OPEN,
                "no page at all: could-not-open failure");

        // A page opens, but there is no Force stop button on it.
        m.beginApp();
        m.noteSettingsPage();
        check(m.onForceStop(null) == NoRootLogic.Action.WAIT
                && m.onTimeout() == NoRootLogic.Action.APP_FAILED
                && m.failure() == NoRootLogic.Result.BUTTON_NOT_FOUND,
                "a page without the button: button-not-found failure");

        // The tap lands but the question never appears.
        m.beginApp();
        check(m.onForceStop(Boolean.TRUE) == NoRootLogic.Action.TAP_FORCE_STOP
                && m.onTimeout() == NoRootLogic.Action.APP_FAILED
                && m.failure() == NoRootLogic.Result.CONFIRM_NOT_FOUND,
                "no question after the tap: confirm-not-found failure");

        // The no-question phone: the tap greys the button out.
        m.beginApp();
        check(m.onForceStop(Boolean.TRUE) == NoRootLogic.Action.TAP_FORCE_STOP
                && m.onForceStop(Boolean.FALSE) == NoRootLogic.Action.APP_SLEPT
                && m.settled(),
                "a button greyed out by the tap reads as slept, no question needed");
    }

    private static void testNoRootQueue() {
        System.out.println("NoRootLogic queue:");
        NoRootLogic.Queue q = new NoRootLogic.Queue(
                Arrays.asList("com.a.a", "com.b.b", "com.c.c"));
        check("com.a.a".equals(q.current()) && q.doneCount() == 0 && q.total() == 3,
                "the queue starts on the first app");
        check(q.advance() && "com.b.b".equals(q.current()) && q.doneCount() == 1,
                "advance moves on and counts what is done");
        check(q.advance() && "com.c.c".equals(q.current()),
                "advance reaches the last app");
        check(!q.advance() && q.finished() && q.current() == null,
                "the queue ends after the last app");

        NoRootLogic.Queue stopped = new NoRootLogic.Queue(
                Arrays.asList("com.a.a", "com.b.b", "com.c.c"));
        stopped.advance(); // first app done, second is on screen
        stopped.requestCancel();
        check(!stopped.advance() && "com.b.b".equals(stopped.current()),
                "a stop asked for mid-run is honoured between apps: "
                        + "the next app never starts");
    }

    private static void testNoRootWording() {
        System.out.println("NoRootLogic wording:");
        check(NoRootLogic.isSuccess(NoRootLogic.Result.SLEPT)
                && NoRootLogic.isSuccess(NoRootLogic.Result.ALREADY_ASLEEP)
                && !NoRootLogic.isSuccess(NoRootLogic.Result.PAGE_DID_NOT_OPEN),
                "already asleep counts as asleep; a skip does not");
        check(NoRootLogic.summary(9, 7, 1, new ArrayList<>(), false)
                        .equals("Slept 8 of 9 apps (1 was already asleep)"),
                "the summary counts already-asleep apps as asleep, and says so");
        check(NoRootLogic.summary(2, 1, 0, Arrays.asList("TikTok"), false)
                        .equals("Slept 1 of 2 apps — 1 skipped: TikTok"),
                "the summary names what was skipped");
        check(NoRootLogic.summary(9, 3, 0, new ArrayList<>(), true)
                        .equals("Stopped — Slept 3 of 9 apps"),
                "a stopped run's summary says it stopped");
    }

    private static void testFeatureLogic() {
        System.out.println("FeatureLogic (v0.10):");
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(2026, 11, 12, 22, 30, 0); c.set(java.util.Calendar.MILLISECOND, 0);
        long next = FeatureLogic.nextTriggerMs(c.getTimeInMillis(), 23, 0);
        check(next - c.getTimeInMillis() == 30L * 60 * 1000,
                "schedule: later today stays today");
        c.set(java.util.Calendar.HOUR_OF_DAY, 23); c.set(java.util.Calendar.MINUTE, 30);
        next = FeatureLogic.nextTriggerMs(c.getTimeInMillis(), 23, 0);
        check(next - c.getTimeInMillis() == 23L * 3600 * 1000 + 30L * 60 * 1000,
                "schedule: past time rolls to tomorrow");
        check(FeatureLogic.formatTimeOfDay(23, 0).equals("11:00 PM")
                && FeatureLogic.formatTimeOfDay(0, 5).equals("12:05 AM"),
                "schedule time wording");
        check(!FeatureLogic.shouldShowWhatsNew(0, 10, false),
                "what's-new: never on first install");
        check(FeatureLogic.shouldShowWhatsNew(0, 10, true),
                "what's-new: pre-0.10 upgrade shows once");
        check(FeatureLogic.shouldShowWhatsNew(9, 10, true)
                && !FeatureLogic.shouldShowWhatsNew(10, 10, true),
                "what's-new: upgrade only, not same version");
        check(FeatureLogic.usageEstimateLine(0).isEmpty()
                && FeatureLogic.usageEstimateLine(2L*3600*1000).contains("estimate")
                && !FeatureLogic.usageEstimateLine(3600000).contains("%"),
                "battery estimate labelled, no invented percent");
        String report = FeatureLogic.crashReport("0.10 (10)", "Phone", "now", "main", "stack");
        check(report.contains("not sent automatically") && report.contains("stack"),
                "crash report local-only wording");
        check(FeatureLogic.clampAccent(99) == 0 && FeatureLogic.clampAccent(3) == 3,
                "accent clamp");
        check(FeatureLogic.WHATS_NEW_0_14.contains("Works offline") && FeatureLogic.WHATS_NEW_0_14.contains("Back"),
                "what's-new carries offline-first line");
    }

    private static void testBackNav() {
        System.out.println("BackNav (v0.14):");
        check(!BackNav.isExitPress(10000, 0),
                "first root Back never exits");
        check(BackNav.isExitPress(10000, 9000)
                && BackNav.isExitPress(10000, 8000),
                "second root Back inside the window exits");
        check(!BackNav.isExitPress(10001, 8000)
                && !BackNav.isExitPress(9000, 10000),
                "stale or future arm never exits");
        check(BackNav.EXIT_HINT.equals("Press Back again to exit")
                && BackNav.EXIT_WINDOW_MS == 2000L,
                "family hint wording and window");
    }

    private static void testGuideLogic() {
        System.out.println("GuideLogic (v0.12):");
        check(GuideLogic.nextAction(false, 3, 5) == GuideLogic.SET_UP_ACCESS,
                "next step: way in first, before anything else");
        check(GuideLogic.nextAction(true, 2, 5) == GuideLogic.HIBERNATE,
                "next step: picked apps sleep next");
        check(GuideLogic.nextAction(true, 0, 5) == GuideLogic.SELECT_RECOMMENDED,
                "next step: one tap selects recommended");
        check(GuideLogic.nextAction(true, 0, 0) == GuideLogic.READ_GUIDE,
                "next step: nothing to do offers the guide, never dead");
        check(GuideLogic.nextLabel(GuideLogic.HIBERNATE, 1, 0).contains("1 app")
                && GuideLogic.HELP_TEXT.contains("No root")
                && GuideLogic.HELP_TEXT.contains("Works offline"),
                "guide labels plain, offline honest");
    }

    private static void testReportLogic() {
        System.out.println("ReportLogic (report a problem):");
        check(ReportLogic.SUPPORT_EMAIL.equals(
                "carljustinedagohoy@gmail.com"),
                "reports addressed to the developer");
        check(!ReportLogic.readyToSend("")
                && !ReportLogic.readyToSend("  ")
                && ReportLogic.readyToSend("It froze"),
                "description required before sending");
        check(ReportLogic.subject("K-Task by CJVFX", "1.2", 0, "",
                "It froze\nmore").equals(
                "[K-Task by CJVFX v1.2] Bug report: It froze"),
                "subject falls back to first line");
        String body = ReportLogic.body("K-Task by CJVFX", 1, "Dark mode",
                "Please add it", "", "", false,
                "App: K-Task by CJVFX 1.2 (3)");
        check(body.contains("Suggestion for K-Task by CJVFX")
                && body.contains("What happened")
                && !body.contains("Steps to reproduce")
                && !body.contains("Screenshot:")
                && !body.contains("Reply to")
                && body.contains("App: K-Task by CJVFX 1.2 (3)"),
                "optional parts omitted when not given");
        String full = ReportLogic.body("K-Task by CJVFX", 0, "", "Broke",
                "1. Tap", "me@example.com", true, "Phone: X");
        check(full.contains("Steps to reproduce")
                && full.contains("Screenshot: attached")
                && full.contains("me@example.com"),
                "optional parts included when given");
    }
}
