package com.cjd.ktaskzj;

import android.content.Context;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The work itself: putting apps to sleep through a
 * {@link PrivBackend}, and checking honestly whether each one
 * really stopped.
 *
 * Hibernate = `am force-stop <pkg>`: Android stops the app and
 * all its background work. It stays asleep until the user opens
 * it again — alarms and messages of a slept app pause too,
 * which the app warns about before the first hibernate.
 *
 * Kill = hibernate + taking the app out of the Recents screen.
 * Recents removal has no one command that works on every
 * Android version, so it is best-effort: the task ids are read
 * from the recents list, the known remove commands are tried,
 * and the recents list is read again to see whether the app is
 * really gone. The result says plainly which part worked.
 *
 * Every method blocks (shell conversations) — call off the main
 * thread. Android-free apart from Context for state.
 */
public final class HibernateEngine {

    /** The outcome for one app. */
    public static final class Outcome {
        public final String pkg;
        public boolean slept;
        /** Kill only: the app is out of the Recents screen. */
        public boolean outOfRecents;
        /** Kill only: this phone answered a remove command. */
        public boolean recentsSupported = true;
        public String note = "";

        public Outcome(String pkg) {
            this.pkg = pkg;
        }
    }

    private static final Pattern PACKAGE_NAME =
            Pattern.compile("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$");
    private static final Pattern TASK_ID = Pattern.compile("#(\\d+)");

    /**
     * Honest per-app progress: {@code onStart} fires right
     * before an app's force-stop is issued, {@code onDone}
     * right after its result is verified. Nothing here is
     * timer-driven — the UI animates exactly as fast as the
     * phone really stops each app. Called on the worker
     * thread; the UI posts to its own thread.
     */
    public interface Progress {
        void onStart(String pkg);
        void onDone(Outcome outcome);
    }

    private HibernateEngine() {
    }

    /** Package names are the only user-shaped input a command is
     *  ever built from, and they must look like package names. */
    public static boolean isPackageName(String pkg) {
        return pkg != null && PACKAGE_NAME.matcher(pkg).matches();
    }

    // ------------------------------------------------------------------
    // Hibernate
    // ------------------------------------------------------------------

    /**
     * Puts every app in {@code pkgs} to sleep, one by one,
     * verifying each. Successful sleeps are remembered in the
     * slept-at times; the caller reports the outcomes (with
     * {@link #summary} when it has the display names).
     */
    public static List<Outcome> hibernate(Context ctx, PrivBackend backend,
                                          List<String> pkgs) {
        return hibernate(ctx, backend, pkgs, null);
    }

    public static List<Outcome> hibernate(Context ctx, PrivBackend backend,
                                          List<String> pkgs, Progress progress) {
        List<Outcome> out = new ArrayList<>();
        // Last line of defence: Safe apps and K-Task itself are
        // never slept, whatever list a caller handed over (a
        // marking could have changed since the list was built).
        java.util.Set<String> safe = ctx == null
                ? java.util.Collections.emptySet() : AppState.safe(ctx);
        String self = ctx == null ? null : ctx.getPackageName();
        for (String pkg : pkgs) {
            if (pkg == null || pkg.equals(self) || safe.contains(pkg)) continue;
            if (progress != null) progress.onStart(pkg);
            Outcome o = hibernateOne(backend, pkg);
            out.add(o);
            if (progress != null) progress.onDone(o);
            if (o.slept && ctx != null) {
                AppState.recordSlept(ctx, pkg, System.currentTimeMillis());
            }
        }
        return out;
    }

    /** Force-stops one app and checks that its process is gone. */
    public static Outcome hibernateOne(PrivBackend backend, String pkg) {
        Outcome o = new Outcome(pkg);
        if (!isPackageName(pkg)) {
            o.note = "that is not a package name";
            return o;
        }
        try {
            ShellProtocol.Result stop = backend.exec("am force-stop " + pkg);
            if (stop.exitCode != 0 || looksLikeError(stop.output)) {
                o.note = firstLine(stop.output);
                return o;
            }
            // The check that counts: is anything of it still
            // running? pidof answers with the process ids, or
            // with nothing (and exit 1) when the app is down.
            ShellProtocol.Result pid = backend.exec("pidof " + pkg);
            // pidof exits 0 with the ids when running, 1 with
            // nothing when down. Anything else (no pidof on
            // this phone, a helper error) proves nothing, so
            // it must never read as "slept".
            if (pid.exitCode == 1 && pid.trimmed().isEmpty()) {
                o.slept = true;
            } else if (pid.exitCode == 0 && !pid.trimmed().isEmpty()) {
                o.note = "still running";
            } else {
                o.note = "could not be checked";
            }
        } catch (IOException e) {
            o.note = e.getMessage() == null ? "the helper stopped answering" : e.getMessage();
        }
        return o;
    }

    // ------------------------------------------------------------------
    // Kill (hibernate + out of Recents)
    // ------------------------------------------------------------------

    /**
     * Kills one app: force-stop, then best-effort removal from
     * the Recents screen, verified against a fresh recents list.
     * Remembers the slept time when the stop worked.
     */
    public static Outcome kill(Context ctx, PrivBackend backend, String pkg) {
        return kill(ctx, backend, pkg, null);
    }

    public static Outcome kill(Context ctx, PrivBackend backend, String pkg,
                               Progress progress) {
        if (ctx != null && (pkg == null || pkg.equals(ctx.getPackageName())
                || AppState.safe(ctx).contains(pkg))) {
            Outcome refused = new Outcome(pkg);
            refused.note = "Safe — never slept";
            return refused;
        }
        if (progress != null) progress.onStart(pkg);
        Outcome o = hibernateOne(backend, pkg);
        if (!o.slept) {
            if (progress != null) progress.onDone(o);
            return o;
        }
        if (ctx != null) {
            AppState.recordSlept(ctx, pkg, System.currentTimeMillis());
        }
        try {
            List<Integer> ids = taskIdsFor(backend, pkg);
            if (ids.isEmpty()) {
                // Nothing in Recents to remove — already out.
                o.outOfRecents = true;
            } else {
                boolean answered = false;
                for (int id : ids) {
                    answered |= removeTask(backend, id);
                }
                o.recentsSupported = answered;
                o.outOfRecents = taskIdsFor(backend, pkg).isEmpty();
            }
        } catch (IOException e) {
            o.recentsSupported = false;
        }
        if (progress != null) progress.onDone(o);
        return o;
    }

    /** The task ids Recents currently holds for one package. */
    public static List<Integer> taskIdsFor(PrivBackend backend, String pkg)
            throws IOException {
        List<Integer> out = new ArrayList<>();
        ShellProtocol.Result dump = backend.exec("dumpsys activity recents");
        if (dump.exitCode != 0) return out;
        return parseTaskIds(dump.output, pkg);
    }

    /** Task ids for exactly this package. A plain substring
     *  match would also catch a look-alike package
     *  (com.example.app2 for com.example.app) and Kill could
     *  clear the wrong app out of Recents, so the package must
     *  stand as its own token: bounded by characters a package
     *  name cannot contain ('/', ':' and whitespace count as
     *  boundaries, for "pkg/.MainActivity" and "pkg:push"). */
    public static List<Integer> parseTaskIds(String dump, String pkg) {
        List<Integer> out = new ArrayList<>();
        if (dump == null || pkg == null) return out;
        for (String line : dump.split("\n")) {
            if (!mentionsPackage(line, pkg)) continue;
            Matcher m = TASK_ID.matcher(line);
            if (m.find()) {
                try {
                    int id = Integer.parseInt(m.group(1));
                    if (!out.contains(id)) out.add(id);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }

    private static boolean mentionsPackage(String line, String pkg) {
        int from = 0;
        while (true) {
            int i = line.indexOf(pkg, from);
            if (i < 0) return false;
            int end = i + pkg.length();
            boolean beforeOk = i == 0 || !isPackageChar(line.charAt(i - 1));
            boolean afterOk = end >= line.length() || !isPackageChar(line.charAt(end));
            if (beforeOk && afterOk) return true;
            from = i + 1;
        }
    }

    private static boolean isPackageChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '_' || c == '.';
    }

    /** Tries the known task-remove commands for one id; true
     *  when one of them was answered without an error. */
    private static boolean removeTask(PrivBackend backend, int id) throws IOException {
        String[] forms = {
                "am stack remove " + id,
                "cmd activity stack remove " + id,
                "cmd activity remove-task " + id,
        };
        for (String form : forms) {
            ShellProtocol.Result r = backend.exec(form);
            if (r.exitCode == 0 && !looksLikeError(r.output)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Small pieces
    // ------------------------------------------------------------------

    private static boolean looksLikeError(String output) {
        if (output == null) return false;
        String s = output.trim();
        return s.startsWith("Error") || s.contains("Exception")
                || s.contains("Unknown command") || s.contains("No such file");
    }

    private static String firstLine(String output) {
        if (output == null) return "";
        String s = output.trim();
        int nl = s.indexOf('\n');
        return nl >= 0 ? s.substring(0, nl).trim() : s;
    }

    /** A one-line summary of a hibernate run, in plain words:
     *  "Slept 8 of 9 — 1 could not be stopped: TikTok". */
    public static String summary(List<Outcome> outcomes, Map<String, String> names) {
        int slept = 0;
        List<String> failed = new ArrayList<>();
        for (Outcome o : outcomes) {
            if (o.slept) {
                slept++;
            } else {
                failed.add(names.getOrDefault(o.pkg, o.pkg));
            }
        }
        if (failed.isEmpty()) {
            return "Slept " + slept + " of " + outcomes.size() + " apps";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Slept ").append(slept).append(" of ").append(outcomes.size());
        sb.append(" — ").append(failed.size()).append(" could not be stopped: ");
        for (int i = 0; i < failed.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(failed.get(i));
        }
        return sb.toString();
    }

    /** Names helper for callers that only have packages. */
    public static Map<String, String> nameMap(List<String> pkgs) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String p : pkgs) out.put(p, p);
        return out;
    }
}
