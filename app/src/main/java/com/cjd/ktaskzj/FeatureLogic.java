package com.cjd.ktaskzj;

import java.util.Calendar;
import java.util.Locale;

/** Pure decisions for the v0.10 feature wave, desktop-testable. */
public final class FeatureLogic {
    public static final String[] ACCENT_NAMES = {"Blue", "Violet", "Green", "Orange", "Pink"};
    public static final String WHATS_NEW_0_14 =
            "\u2022 The Back button now walks back inside the "
            + "app: sub-screens close to their parent, a search "
            + "clears, Settings returns to Apps, and a running "
            + "hibernate is never stopped or abandoned by "
            + "Back. At the start, Back twice exits.\n"
            + "\u2022 Works offline \u2014 online just makes it better "
            + "(update checks only).";

    public static final String WHATS_NEW_0_15 =
            "\u2022 Help, What's new and the update popup now "
            + "scroll inside their card, so their buttons always "
            + "stay on screen \u2014 even with long text or a "
            + "small phone. Back or tapping outside closes them.\n"
            + "\u2022 Works offline \u2014 online just makes it "
            + "better (update checks only).";

    public static final String WHATS_NEW_0_16 =
            "\u2022 Report a problem is here: Settings -> Help "
            + "opens a feedback form \u2014 describe the bug "
            + "or idea, attach a screenshot if it helps, and "
            + "send it by email or share it. The app/version "
            + "and phone lines it adds are shown first, the "
            + "draft saves offline on your phone, and nothing "
            + "is sent until you press Send in your own app.\n"
            + "\u2022 Works offline \u2014 online just makes it "
            + "better (update checks only).";

    public static final String WHATS_NEW_0_17 =
            "\u2022 Every popup is now a modern card with "
            + "big, easy buttons \u2014 confirmations, "
            + "warnings, the update popup, app actions and "
            + "the schedule time picker. Back or tapping "
            + "outside still closes them, and closing one "
            + "never stops work that is already running.\n"
            + "\u2022 Works offline \u2014 online just makes it "
            + "better (update checks only).";

    private FeatureLogic() {}

    public static int clampAccent(int v) {
        return v < 0 || v >= ACCENT_NAMES.length ? 0 : v;
    }

    /** Next daily trigger strictly after nowMs, local time. */
    public static long nextTriggerMs(long nowMs, int hour, int minute) {
        hour = Math.max(0, Math.min(23, hour));
        minute = Math.max(0, Math.min(59, minute));
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(nowMs);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= nowMs) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    public static String formatTimeOfDay(int hour, int minute) {
        int h = ((hour + 11) % 12) + 1;
        return String.format(Locale.US, "%d:%02d %s", h, minute, hour < 12 ? "AM" : "PM");
    }

    /** Show what's-new only on a real upgrade, never first install. */
    public static boolean shouldShowWhatsNew(int lastSeenCode, int currentCode, boolean introSeen) {
        if (!introSeen) return false;
        if (lastSeenCode == 0) return currentCode > 9; // pre-0.10 installs have no key
        return lastSeenCode < currentCode;
    }

    /** Honest usage wording: foreground time is an estimate, not battery %. */
    public static String usageEstimateLine(long foregroundMs) {
        if (foregroundMs <= 0) return "";
        return "Used about " + Friendly.formatDuration(foregroundMs)
                + " in 7 days (estimate)";
    }

    public static String crashReport(String version, String device, String when,
                                     String thread, String stack) {
        String s = "K-Task by CJVFX crash report\n"
                + "Version: " + safe(version) + "\n"
                + "Device: " + safe(device) + "\n"
                + "When: " + safe(when) + "\n"
                + "Thread: " + safe(thread) + "\n\n"
                + safe(stack) + "\n\n"
                + "This report was not sent automatically. "
                + "It is only shared if you choose to copy or share it.";
        return s.length() > 12000 ? s.substring(0, 12000) + "\n…(truncated)" : s;
    }

    private static String safe(String s) {
        return s == null || s.trim().isEmpty() ? "unknown" : s.trim();
    }
}
