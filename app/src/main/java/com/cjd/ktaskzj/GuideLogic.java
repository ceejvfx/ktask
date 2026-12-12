package com.cjd.ktaskzj;

/** Plain-language guidance (v0.12): the one next step on the
 *  Apps tab, and the simple guide text. Pure logic so the
 *  choice is desktop-tested: the Apps tab always offers one
 *  clear next action, never a dead button. */
public final class GuideLogic {
    public static final int SET_UP_ACCESS = 0;
    public static final int SELECT_RECOMMENDED = 1;
    public static final int HIBERNATE = 2;
    public static final int READ_GUIDE = 3;

    private GuideLogic() {}

    /** Access first (nothing can sleep without a way in), then
     *  sleeping what is already picked, then picking the
     *  recommended apps in one tap, else the guide. */
    public static int nextAction(boolean accessReady, int marked,
                                 int recommended) {
        if (!accessReady) return SET_UP_ACCESS;
        if (marked > 0) return HIBERNATE;
        if (recommended > 0) return SELECT_RECOMMENDED;
        return READ_GUIDE;
    }

    public static String nextLabel(int action, int marked,
                                   int recommended) {
        switch (action) {
            case SET_UP_ACCESS: return "Choose a way in to start";
            case SELECT_RECOMMENDED:
                return "Select " + recommended + " recommended "
                        + (recommended == 1 ? "app" : "apps");
            case HIBERNATE:
                return "Hibernate " + marked + " "
                        + (marked == 1 ? "app" : "apps") + " now";
            default: return "How K-Task works";
        }
    }

    public static final String HELP_TEXT =
            "K-Task puts apps to sleep so they stop using your "
            + "battery in the background. A sleeping app wakes "
            + "when you open it again.\n\n"
            + "Start here\n"
            + "1  Choose a way in (below). You only do this once.\n"
            + "2  On the Apps tab, turn on the switch beside each "
            + "app you want to sleep. Or tap Select recommended.\n"
            + "3  Tap Hibernate. That is all.\n\n"
            + "Which way in should I pick?\n"
            + "No root — best for most phones. No extra app. "
            + "K-Task opens each app's settings page and taps "
            + "Force stop for you. It is slower, and your screen "
            + "flips through Settings pages while it works.\n"
            + "Shizuku — fast, no root. Needs the free Shizuku "
            + "helper app, started again after each restart.\n"
            + "Root — only if your phone is already rooted "
            + "(for example Magisk). Fastest and strongest.\n\n"
            + "Labels\n"
            + "Recommended: worth sleeping. No need: leave it. "
            + "Hibernated: already asleep. Safe: never slept — "
            + "use Safe for chat, alarms and anything you must "
            + "not miss. Long-press an app to make it Safe, or "
            + "to Kill it (stop it and remove it from Recents).\n\n"
            + "Good to know\n"
            + "Sleeping apps cannot send messages or alarms "
            + "until you open them. Works offline — online only "
            + "helps K-Task check for a newer version.";
}
