package com.cjd.ktaskzj;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The small decisions of the Apps tab, kept pure (no Android
 * classes) so the desktop proof can check them:
 *
 *   - which apps a hibernate run will actually put to sleep,
 *   - whether "Select all" should read as Select all or Clear.
 */
public final class SleepLogic {

    private SleepLogic() {
    }

    /**
     * The apps a hibernate run will put to sleep: the ones the
     * user marked, minus the Safe ones, minus the ones already
     * hibernated (the system says they are stopped — there is
     * nothing left to stop), minus this app itself, in the
     * order they appear in {@code allInOrder}.
     */
    public static List<String> willSleep(List<String> allInOrder, Set<String> marked,
                                         Set<String> safe, Set<String> stopped,
                                         String selfPackage) {
        List<String> out = new ArrayList<>();
        for (String pkg : allInOrder) {
            if (pkg == null) continue;
            if (pkg.equals(selfPackage)) continue;
            if (safe.contains(pkg)) continue;
            if (stopped.contains(pkg)) continue;
            if (marked.contains(pkg)) out.add(pkg);
        }
        return out;
    }

    /**
     * True when every selectable app (installed, not Safe, not
     * already hibernated, not this app) is already marked —
     * the moment the "Select all" button should read "Clear"
     * instead.
     */
    public static boolean allSelected(List<String> allInOrder, Set<String> marked,
                                      Set<String> safe, Set<String> stopped,
                                      String selfPackage) {
        boolean any = false;
        for (String pkg : allInOrder) {
            if (pkg == null || pkg.equals(selfPackage)) continue;
            if (safe.contains(pkg)) continue;
            if (stopped.contains(pkg)) continue;
            any = true;
            if (!marked.contains(pkg)) return false;
        }
        return any;
    }
}
