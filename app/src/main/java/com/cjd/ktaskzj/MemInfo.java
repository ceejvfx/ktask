package com.cjd.ktaskzj;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the one part of `dumpsys meminfo` K-Task ZJ needs: the
 * "Total PSS by process" list near the top of its output. One
 * call through the Root / Shizuku helper answers two questions
 * for every app at once — is it running, and how much memory
 * (PSS) is it using — instead of a dumpsys per app.
 *
 * Lines in that section look like:
 *
 *     182,340K: com.facebook.katana (pid 12345 / activities)
 *      12,345K: com.example.app:push (pid 678 / services)
 *
 * Only that section is read; the look-alike totals later in
 * the dump (by OOM adjustment, by category) are not processes
 * and are never counted. The helper caps a command's output,
 * which is safe here: this section sits at the top of the
 * dump, long before any cap could bite.
 *
 * Pure (no Android classes) so the desktop proof can check it
 * against a recorded dump.
 */
public final class MemInfo {

    private static final Pattern PSS_LINE = Pattern.compile(
            "^\\s*([0-9][0-9,]*)K:\\s+(\\S+)\\s+\\(pid\\s+\\d+");

    private MemInfo() {
    }

    /** Process name -> PSS in KB, from the by-process section
     *  only. Empty when the dump has no such section — the
     *  caller reads that as "no helper data", never as zero. */
    public static Map<String, Long> pssByProcess(String dump) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (dump == null) return out;
        boolean inSection = false;
        for (String line : dump.split("\n")) {
            if (!inSection) {
                if (line.contains("Total PSS by process:")) inSection = true;
                continue;
            }
            Matcher m = PSS_LINE.matcher(line);
            if (m.find()) {
                try {
                    long kb = Long.parseLong(m.group(1).replace(",", ""));
                    String proc = m.group(2);
                    Long prev = out.get(proc);
                    out.put(proc, (prev == null ? 0L : prev) + kb);
                } catch (NumberFormatException ignored) {
                }
                continue;
            }
            // The first line that is not a process line — a
            // blank line, the next total — ends the section.
            if (line.trim().isEmpty() || line.contains("Total PSS by")
                    || line.contains("Total RAM")) {
                break;
            }
        }
        return out;
    }

    /** One app's total PSS in KB: its own process plus its
     *  sub-processes ("pkg:anything"), added together. -1 when
     *  the app has no process in the dump — it is not running. */
    public static long packagePssKb(Map<String, Long> byProcess, String pkg) {
        long total = -1;
        for (Map.Entry<String, Long> e : byProcess.entrySet()) {
            String proc = e.getKey();
            if (proc.equals(pkg) || proc.startsWith(pkg + ":")) {
                total = (total < 0 ? 0L : total) + e.getValue();
            }
        }
        return total;
    }
}
