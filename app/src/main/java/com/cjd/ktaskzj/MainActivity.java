package com.cjd.ktaskzj;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.animation.ValueAnimator;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import rikka.shizuku.Shizuku;

/**
 * K-Task's one screen: two tabs (Apps, Settings) in the
 * family's iOS style, plus two full-screen overlays — the
 * first-run explanation and the No root run progress.
 *
 * The Access setup and the three setup guides are NOT overlays:
 * they are pages in the same scrolling column as the tabs, so
 * the floating tab bar stays visible and tappable while they
 * are open, the parent tab keeps its highlight, and their Back
 * control is a "‹ Back" row at the top of the page. (They used
 * to be full-screen overlays; the bars' elevation drew them
 * above the overlay and its bottom Back button showed through
 * the frosted bar — ghosted and intercepting taps.)
 *
 * The whole UI is built in code with the family's drawables and
 * theme colours, the way the screens differ per state (no way
 * in yet, no label signal, everything asleep) makes XML copies
 * of every state heavier than building the rows here.
 */
public class MainActivity extends Activity {

    public static final String EXTRA_QS_HIBERNATE = "qs_hibernate";

    private static final int TAB_APPS = 0;
    private static final int TAB_SETTINGS = 1;

    // Sub-screen pages shown in place of a tab page. The parent
    // tab (currentTab) stays selected underneath them.
    private static final int SUB_NONE = 0;
    private static final int SUB_ACCESS = 1;
    private static final int SUB_TUTORIAL = 2;

    private static final int SHIZUKU_REQUEST_CODE = 71;

    private static final int TUT_SHIZUKU = 0;
    private static final int TUT_ROOT = 1;
    private static final int TUT_NOROOT = 2;
    private static final int TUT_HELP = 3;

    /** One row of the Apps tab. Everything about the app is
     *  computed once per load, off the UI thread (see loadApps),
     *  and cached here until the next reload. */
    private static final class AppEntry {
        String pkg;
        String name;
        Drawable icon;
        boolean stopped; // FLAG_STOPPED: the app is hibernated
        int state = AppClassifier.UNKNOWN;
        long pssKb = -1; // -1: no memory figure (no helper data)
        long lastUsed;
        long foregroundMs; // usage-access estimate window (7 days)
        String infoLine = ""; // the line under the name ("" = none)
    }

    /** The live views of one app row, so a sleep run can
     *  animate the exact row of the app being stopped. */
    private static final class RowViews {
        View row;
        ImageView icon;
        TextView status;
        Switch sw;
        ValueAnimator pulse;
        String shownState = "";
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, RowViews> rowViews = new HashMap<>();
    private final Map<String, RowViews> progressRows = new HashMap<>();
    private int runTotal;
    private int runDone;
    private int runSlept;

    private int currentTab = TAB_APPS;
    private int subScreen = SUB_NONE;
    private int tutorialReturnSub = SUB_NONE;
    private boolean accessBackToIntro;
    private boolean activityStarted;
    /** When Back was last pressed at the root (Apps tab,
     *  nothing open): a second press inside BackNav's
     *  window exits; one press only shows the hint. */
    private long lastRootBackMs;

    // Chrome
    private ScrollView scrollMain;
    private LinearLayout pageApps, pageSettings;
    private LinearLayout pageAccess, pageTutorial;
    private LinearLayout overlayIntro, overlayProgress;
    private LinearLayout tabBar;
    private LinearLayout actionBar;
    private Button btnHibernate;
    private ProgressBar pbHibernate;
    private TextView tvActionNote;
    private final TextView[] tabLabels = new TextView[2];
    private final ImageView[] tabIcons = new ImageView[2];
    private final View[] tabPills = new View[2];

    // Apps tab pieces that change
    private MiniMascotView mascot;
    private TextView tvAwakeBig, tvAwakeSmall;
    private Button btnNextStep;
    private LinearLayout updateCard;
    private TextView tvUpdateTitle, tvUpdateWhatsNew, tvUpdateStatus;
    private Button btnUpdateInstall, btnUpdateSkip;
    private ProgressBar pbUpdateDownload;
    private LinearLayout accessBanner;
    private TextView tvAccessBannerBody;
    private LinearLayout labelCard;
    private LinearLayout appListBox, safeListBox;
    private TextView tvSelectAll, tvSafeNote;
    private EditText etSearch;

    // Settings pieces
    private TextView tvAccessMode, tvAutoSleepNote, tvLastAutoSleep, tvAboutVersion,
            tvCheckUpdatesStatus;
    private Switch swAutoSleep, swHaptics, swSchedule;
    private TextView tvScheduleNote, tvLastSchedule, tvCrashNote;
    private Button btnScheduleTime, btnExactAlarm;
    private LinearLayout crashCard;
    private final TextView[] accentLabels = new TextView[5];
    private boolean pendingQsHibernate;
    private boolean animateNextRender;
    private Button btnCheckUpdates;
    private final TextView[] segLabels = new TextView[3];

    // Access page pieces
    private TextView tvRootStatus, tvShizukuStatus, tvNoRootStatus;
    private TextView tvTutorialTitle, tvTutorialBody;
    private Button btnTutorialAction;

    // No root progress overlay pieces
    private MiniMascotView progressMascot;
    private TextView tvProgressLine;
    private ProgressBar pbRunProgress;
    private LinearLayout progressListBox;
    private Dialog noRootSummaryDialog;
    private boolean noRootFinishRendered;
    private boolean progressOverlayDismissed;

    // State
    private final List<AppEntry> apps = new ArrayList<>();
    private final Map<String, AppEntry> byPkg = new HashMap<>();
    private boolean appsLoaded;
    private boolean loadingApps;
    /** True when the last load had an honest label signal
     *  (helper data, or usage access) — the Recommended and
     *  No need labels exist only then. */
    private boolean labelsKnown;
    private int recommendedCount;
    private int hibernatedCount;
    private String searchText = "";
    private boolean hibernating;
    private int lastWillSleepCount;
    private boolean actionBarShown;
    private boolean updateDownloading;
    private UpdateChecker.Entry updateEntry;
    private Dialog updateDialog;
    private CjDialog.Handle updateHandle;
    private int tutorialKind = TUT_SHIZUKU;
    private String tutorialNote;

    private final Shizuku.OnRequestPermissionResultListener shizukuPermissionListener =
            (requestCode, grantResult) -> {
                if (requestCode != SHIZUKU_REQUEST_CODE) return;
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    PrivAccess.setMode(MainActivity.this, PrivAccess.MODE_SHIZUKU);
                    toast("Shizuku is ready.");
                } else {
                    toast("Shizuku permission was not given.");
                }
                refreshAccessPage();
                refreshSettings();
            };

    // ==================================================================
    // Life cycle
    // ==================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applyThemeChoice();
        super.onCreate(savedInstanceState);
        buildUi();
        setContentView(buildRoot());
        int startTab = savedInstanceState == null ? TAB_APPS
                : savedInstanceState.getInt("tab", TAB_APPS);
        selectTab(startTab, false);
        wireAfterContent();
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
        if (!AppState.introSeen(this)) {
            showOverlay(overlayIntro);
        }
        // If auto-sleep is on but its guard died (reboot, the
        // phone stopping it), restart it now from the
        // foreground, where Android allows the start.
        SleepGuardService.sync(this);
        ScheduleManager.sync(this);
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_QS_HIBERNATE, false)) {
            pendingQsHibernate = true;
        }
        animateNextRender = true;
        loadApps(false);
        maybeShowWhatsNew();
        UpdateChecker.maybeCheck(this, () -> {
            refreshUpdateCard();
            maybeShowUpdatePopup();
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_QS_HIBERNATE, false)) {
            if (appsLoaded) {
                selectTab(TAB_APPS, false);
                onHibernateTapped();
            } else {
                pendingQsHibernate = true;
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", currentTab);
    }

    @Override
    protected void onStart() {
        super.onStart();
        activityStarted = true;
        if (mascot != null) mascot.setLifecyclePaused(false);
        refreshUpdateCard();
        maybeShowUpdatePopup();
        ui.removeCallbacks(progressPoll);
        ui.post(progressPoll);
    }

    @Override
    protected void onStop() {
        activityStarted = false;
        ui.removeCallbacks(progressPoll);
        if (mascot != null) mascot.setLifecyclePaused(true);
        super.onStop();
    }

    /** Keeps the No root progress overlay and the end-of-run
     *  summary in step with the run, which mostly happens while
     *  Settings pages cover this screen. */
    private final Runnable progressPoll = new Runnable() {
        @Override
        public void run() {
            syncNoRootUi();
            if (activityStarted) ui.postDelayed(this, 400);
        }
    };

    @Override
    protected void onDestroy() {
        try { Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener); }
        catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back from a settings screen (usage access,
        // battery, Shizuku) can change what the tabs can show.
        if (appsLoaded) loadApps(true);
        refreshSettings();
        if (subScreen == SUB_ACCESS) refreshAccessPage();
        syncNoRootUi();
    }

    /**
     * Back walks back inside the app first (v0.14): the
     * watching screen, the first-run screen and the
     * sub-screen pages close to their parent; a running
     * hibernate is never silently killed or abandoned; a
     * search clears; Settings returns to Apps. Only at
     * the root does Back exit, and only on a second press
     * inside BackNav's window. Dialogs dismiss themselves
     * (the system routes Back to them before here).
     */
    @Override
    public void onBackPressed() {
        if (overlayProgress.getVisibility() == View.VISIBLE) {
            // The run keeps going (its notification has the Stop
            // button); only the watching screen goes away.
            progressOverlayDismissed = true;
            hideOverlays();
            return;
        }
        if (overlayIntro.getVisibility() == View.VISIBLE) {
            finishIntro();
            return;
        }
        if (subScreen == SUB_TUTORIAL) {
            backFromTutorial();
            return;
        }
        if (subScreen == SUB_ACCESS) {
            backFromAccess();
            return;
        }
        if (hibernating) {
            // A Root/Shizuku/Kill run is mid-flight on this
            // screen. Back must not exit under it (its
            // finish dialog belongs to this activity) and
            // must not pretend to stop it: say so, stay.
            toast("Hibernating now \u2014 Back does not stop "
                    + "the run. It finishes in a moment.");
            return;
        }
        if (NoRootRun.isActive()) {
            // The watching screen was dismissed but the run
            // is still flipping through Settings pages. The
            // first Back warns (and arms the exit); a second
            // one leaves the app while the run keeps going
            // under its notification, Stop button included.
            long now = System.currentTimeMillis();
            if (BackNav.isExitPress(now, lastRootBackMs)) {
                super.onBackPressed();
                return;
            }
            lastRootBackMs = now;
            toast("The No root run is still going \u2014 its "
                    + "notification has the Stop button. "
                    + "Press Back again to leave anyway.");
            return;
        }
        if (currentTab == TAB_APPS && !searchText.isEmpty()) {
            etSearch.setText("");
            return;
        }
        if (currentTab != TAB_APPS) {
            selectTab(TAB_APPS, true);
            return;
        }
        long now = System.currentTimeMillis();
        if (BackNav.isExitPress(now, lastRootBackMs)) {
            super.onBackPressed();
            return;
        }
        lastRootBackMs = now;
        toast(BackNav.EXIT_HINT);
    }

    // ==================================================================
    // Theme + small helpers
    // ==================================================================

    private void applyThemeChoice() {
        int appearance = AppState.appearance(this);
        boolean dark;
        if (appearance == 1) {
            dark = false;
        } else if (appearance == 2) {
            dark = true;
        } else {
            int night = getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            dark = night == Configuration.UI_MODE_NIGHT_YES;
        }
        int accent = AppState.accent(this);
        int[] light = {R.style.Theme_KTask_Light, R.style.Theme_KTask_Light_Violet,
                R.style.Theme_KTask_Light_Green, R.style.Theme_KTask_Light_Orange,
                R.style.Theme_KTask_Light_Pink};
        int[] darkStyles = {R.style.Theme_KTask_Dark, R.style.Theme_KTask_Dark_Violet,
                R.style.Theme_KTask_Dark_Green, R.style.Theme_KTask_Dark_Orange,
                R.style.Theme_KTask_Dark_Pink};
        setTheme(dark ? darkStyles[accent] : light[accent]);
    }

    private int colorAttr(int attr) {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(attr, tv, true);
        return tv.data;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /** Update popup: only the what's-new text scrolls (capped);
     *  label, download progress and status stay pinned below
     *  it, and the dialog buttons stay on screen. */
    private void scrollPopupWhatsNew(View content, TextView whats) {
        if (!(content instanceof LinearLayout)) return;
        LinearLayout box = (LinearLayout) content;
        int index = box.indexOfChild(whats);
        if (index < 0) return;
        box.removeView(whats);
        ScrollView scroll = CjDialog.cappedScrollView(this, 0.40f);
        scroll.addView(whats);
        box.addView(scroll, index, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    /** Every dialog is the modern CjDialog card (v0.17): it
     *  can be left the same ways — its button, Back, or a
     *  tap outside — and leaving never cancels work that is
     *  already running. */
    private Dialog showDismissible(String title, CharSequence body,
                                   CjDialog.Button... buttons) {
        return CjDialog.showMessage(this, title, body, buttons).dialog;
    }

    private CjDialog.Button primary(String text, Runnable onClick) {
        return new CjDialog.Button(text, CjDialog.Style.PRIMARY, onClick);
    }

    private CjDialog.Button soft(String text) {
        return new CjDialog.Button(text, CjDialog.Style.SOFT, null);
    }

    private CjDialog.Button destructive(String text, Runnable onClick) {
        return new CjDialog.Button(text, CjDialog.Style.DESTRUCTIVE, onClick);
    }

    private TextView text(String s, float sp, int colorAttr, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colorAttr(colorAttr));
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.card_bg);
        c.setElevation(dp(2));
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }

    private Button primaryButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(colorAttr(R.attr.appAccentInk));
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackgroundResource(R.drawable.btn_primary);
        b.setPadding(dp(14), dp(9), dp(14), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        UiAnim.pressable(b);
        return b;
    }

    private Button softButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(colorAttr(R.attr.appInk));
        b.setBackgroundResource(R.drawable.btn_soft);
        b.setPadding(dp(14), dp(7), dp(14), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        b.setLayoutParams(lp);
        UiAnim.pressable(b);
        return b;
    }

    private TextView sectionTitle(String s) {
        TextView t = text(s, 17, R.attr.appInk, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(2);
        t.setLayoutParams(lp);
        return t;
    }

    /** A small caps grey header over a group of app rows, the
     *  way iOS groups its lists. Used for the label sections on
     *  the Apps tab (Settings keeps the bigger sectionTitle). */
    private TextView groupHeader(String s) {
        TextView t = text(s.toUpperCase(), 13, R.attr.appInkSoft, true);
        t.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(2);
        lp.leftMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }


    /** Less scrolling (v0.13): a tappable section header that
     *  expands/collapses its body. Secondary settings start
     *  collapsed; nothing is removed, one tap shows it. */
    private LinearLayout collapsibleSection(LinearLayout parent,
            String title, boolean startExpanded) {
        TextView head = sectionTitle(title + (startExpanded ? "  \u25be" : "  \u25b8"));
        head.setClickable(true);
        UiAnim.pressable(head);
        parent.addView(head);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(startExpanded ? View.VISIBLE : View.GONE);
        parent.addView(body);
        final boolean[] open = {startExpanded};
        head.setOnClickListener(v -> {
            open[0] = !open[0];
            body.setVisibility(open[0] ? View.VISIBLE : View.GONE);
            head.setText(title.toUpperCase() + (open[0] ? "  \u25be" : "  \u25b8"));
        });
        head.setText(title.toUpperCase() + (startExpanded ? "  \u25be" : "  \u25b8"));
        return body;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(colorAttr(R.attr.appLine));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(10);
        v.setLayoutParams(lp);
        return v;
    }

    private void runBg(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    // ==================================================================
    // Building the screens
    // ==================================================================

    private FrameLayout buildRoot() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(colorAttr(R.attr.appBg));

        scrollMain = new ScrollView(this);
        scrollMain.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(168));
        content.addView(pageApps);
        content.addView(pageSettings);
        content.addView(pageAccess);
        content.addView(pageTutorial);
        scrollMain.addView(content);
        root.addView(scrollMain);

        root.addView(buildActionBar());
        root.addView(buildTabBar());
        root.addView(overlayIntro);
        root.addView(overlayProgress);
        return root;
    }

    private View buildActionBar() {
        actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.VERTICAL);
        actionBar.setBackgroundResource(R.drawable.frost_bg);
        actionBar.setElevation(dp(6));
        actionBar.setPadding(dp(16), dp(10), dp(16), dp(10));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.leftMargin = dp(16);
        lp.rightMargin = dp(16);
        lp.bottomMargin = dp(78);
        actionBar.setLayoutParams(lp);

        tvActionNote = text("", 13, R.attr.appInkSoft, false);
        tvActionNote.setGravity(Gravity.CENTER);
        actionBar.addView(tvActionNote);

        btnHibernate = new Button(this);
        btnHibernate.setAllCaps(false);
        btnHibernate.setTextSize(16);
        btnHibernate.setTextColor(colorAttr(R.attr.appAccentInk));
        btnHibernate.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        btnHibernate.setBackgroundResource(R.drawable.btn_primary);
        btnHibernate.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(6);
        btnHibernate.setLayoutParams(blp);
        UiAnim.pressable(btnHibernate);
        btnHibernate.setOnClickListener(v -> onHibernateTapped());
        actionBar.addView(btnHibernate);
        // Honest run progress: fills only as each app's real
        // result lands, never on a timer.
        pbHibernate = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        pbHibernate.setMax(1);
        pbHibernate.setProgress(0);
        pbHibernate.setProgressDrawable(getDrawable(R.drawable.progress_bg));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        pbLp.topMargin = dp(8);
        pbHibernate.setLayoutParams(pbLp);
        pbHibernate.setVisibility(View.GONE);
        actionBar.addView(pbHibernate);
        // Hidden until at least one app is marked; refreshActionBar
        // slides it in and out as the selection changes.
        actionBar.setVisibility(View.GONE);
        actionBar.setAlpha(0f);
        return actionBar;
    }

    private View buildTabBar() {
        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundResource(R.drawable.frost_bg);
        tabBar.setElevation(dp(6));
        tabBar.setPadding(dp(6), dp(6), dp(6), dp(6));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        lp.gravity = Gravity.BOTTOM;
        lp.leftMargin = dp(16);
        lp.rightMargin = dp(16);
        lp.bottomMargin = dp(14);
        tabBar.setLayoutParams(lp);

        String[] names = {"Apps", "Settings"};
        int[] icons = {R.drawable.ic_tab_apps, R.drawable.ic_tab_settings};
        for (int i = 0; i < 2; i++) {
            final int tab = i;
            FrameLayout cell = new FrameLayout(this);
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            cell.setLayoutParams(cellLp);

            View pill = new View(this);
            pill.setBackgroundResource(R.drawable.pill_highlight);
            FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            pill.setLayoutParams(pillLp);
            pill.setVisibility(View.INVISIBLE);
            cell.addView(pill);
            tabPills[i] = pill;

            LinearLayout stack = new LinearLayout(this);
            stack.setOrientation(LinearLayout.VERTICAL);
            stack.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams stackLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            stack.setLayoutParams(stackLp);
            ImageView icon = new ImageView(this);
            icon.setImageResource(icons[i]);
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(24)));
            stack.addView(icon);
            tabIcons[i] = icon;
            TextView label = text(names[i], 11, R.attr.appInkSoft, false);
            label.setGravity(Gravity.CENTER);
            stack.addView(label);
            tabLabels[i] = label;
            cell.addView(stack);

            cell.setClickable(true);
            cell.setOnClickListener(v -> selectTab(tab, true));
            UiAnim.pressable(cell);
            tabBar.addView(cell);
        }
        return tabBar;
    }

    private void selectTab(int tab, boolean animate) {
        // Moving anywhere disarms a pending root exit, so
        // Back-then-tab-then-Back never exits by surprise.
        lastRootBackMs = 0;
        boolean fromRight = tab > currentTab;
        currentTab = tab;
        // Tapping a tab always leaves any sub-screen: the pages
        // are content, not overlays, so nothing is left behind
        // to intercept touches.
        subScreen = SUB_NONE;
        for (int i = 0; i < 2; i++) {
            boolean on = i == tab;
            tabPills[i].setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            if (on && animate) UiAnim.popIn(tabPills[i]);
            tabLabels[i].setTextColor(colorAttr(on ? R.attr.appAccent : R.attr.appInkSoft));
            tabIcons[i].setColorFilter(colorAttr(on ? R.attr.appAccent : R.attr.appInkSoft));
        }
        showContentPage(animate, fromRight);
    }

    /** Shows whichever page is current — a tab page, or the
     *  Access / tutorial sub-screen page — and hides the rest.
     *  While a sub-screen is open the tab pills are untouched:
     *  the parent tab keeps its highlight. */
    private void showContentPage(boolean animate, boolean fromRight) {
        View target = subScreen == SUB_ACCESS ? pageAccess
                : subScreen == SUB_TUTORIAL ? pageTutorial
                : currentTab == TAB_APPS ? pageApps : pageSettings;
        pageApps.setVisibility(target == pageApps ? View.VISIBLE : View.GONE);
        pageSettings.setVisibility(target == pageSettings ? View.VISIBLE : View.GONE);
        pageAccess.setVisibility(target == pageAccess ? View.VISIBLE : View.GONE);
        pageTutorial.setVisibility(target == pageTutorial ? View.VISIBLE : View.GONE);
        scrollMain.scrollTo(0, 0);
        if (animate) UiAnim.slideInPage(target, fromRight);
        if (subScreen == SUB_ACCESS) refreshAccessPage();
        if (subScreen == SUB_NONE && currentTab == TAB_SETTINGS) refreshSettings();
        refreshActionBar();
    }

    /** Opens the Access setup as a page. {@code fromIntro} is
     *  true when the first-run screen sent the user here — its
     *  Back row then returns to that screen. */
    private void openAccess(boolean fromIntro) {
        accessBackToIntro = fromIntro;
        hideOverlays();
        subScreen = SUB_ACCESS;
        showContentPage(true, true);
    }

    /** The Access page's Back row (and the hardware Back key):
     *  back to the first-run screen when that is where the user
     *  came from, otherwise back to the parent tab page. */
    private void backFromAccess() {
        subScreen = SUB_NONE;
        showContentPage(true, false);
        if (accessBackToIntro || !AppState.introSeen(this)) {
            showOverlay(overlayIntro);
        }
        accessBackToIntro = false;
    }

    /** The tutorial page's Back row: back to the Access page
     *  when the guide was opened from there, otherwise back to
     *  the parent tab page. */
    private void backFromTutorial() {
        subScreen = tutorialReturnSub;
        tutorialReturnSub = SUB_NONE;
        showContentPage(true, false);
    }

    /** A "‹ Back" row for the top of a sub-screen page, iOS
     *  style — never a floating control near the tab bar. */
    private TextView backRow(String label, Runnable action) {
        TextView t = text("‹  " + label, 16, R.attr.appAccent, false);
        t.setPadding(dp(2), dp(6), dp(12), dp(10));
        t.setClickable(true);
        t.setOnClickListener(v -> action.run());
        UiAnim.pressable(t);
        return t;
    }

    // ==================================================================
    // The floating Hibernate bar: only while something is marked
    // ==================================================================

    /** The bar belongs to the Apps tab page and only exists
     *  while at least one app is marked to sleep. It slides up
     *  and fades in when the first app is marked, and slides
     *  back down when the selection empties (deselect, Clear,
     *  or a finished run clearing its slept apps' marks). */
    private void refreshActionBar() {
        boolean want = subScreen == SUB_NONE && currentTab == TAB_APPS
                && lastWillSleepCount > 0;
        if (want == actionBarShown) return;
        actionBarShown = want;
        actionBar.animate().cancel();
        if (want) {
            actionBar.setVisibility(View.VISIBLE);
            if (!UiAnim.on()) {
                actionBar.setAlpha(1f);
                actionBar.setTranslationY(0f);
                return;
            }
            float dist = actionBar.getHeight() > 0
                    ? actionBar.getHeight() + dp(88) : dp(120);
            actionBar.setAlpha(0f);
            actionBar.setTranslationY(dist);
            actionBar.animate().alpha(1f).translationY(0f)
                    .setDuration(260).setInterpolator(UiAnim.EASE_OUT).start();
        } else {
            if (!UiAnim.on()) {
                actionBar.setVisibility(View.GONE);
                actionBar.setAlpha(0f);
                return;
            }
            float dist = actionBar.getHeight() > 0
                    ? actionBar.getHeight() + dp(88) : dp(120);
            actionBar.animate().alpha(0f).translationY(dist)
                    .setDuration(220).setInterpolator(UiAnim.EASE_OUT)
                    .withEndAction(() -> {
                        if (!actionBarShown) actionBar.setVisibility(View.GONE);
                    })
                    .start();
        }
    }

    private void wireAfterContent() {
        // The mascot holds still while the list scrolls (weak phones).
        scrollMain.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            if (x == oldX && y == oldY) return;
            if (mascot != null) mascot.setScrollPaused(true);
            ui.removeCallbacks(mascotResume);
            ui.postDelayed(mascotResume, 160);
        });
    }

    private final Runnable mascotResume = () -> {
        if (mascot != null) mascot.setScrollPaused(false);
    };

    private void showOverlay(View overlay) {
        overlayIntro.setVisibility(overlay == overlayIntro ? View.VISIBLE : View.GONE);
        overlayProgress.setVisibility(overlay == overlayProgress ? View.VISIBLE : View.GONE);
        UiAnim.fadeIn(overlay);
    }

    private void hideOverlays() {
        overlayIntro.setVisibility(View.GONE);
        overlayProgress.setVisibility(View.GONE);
    }

    private LinearLayout overlayPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(colorAttr(R.attr.appBg));
        page.setVisibility(View.GONE);
        // Above the floating bars (they carry elevation 6): an
        // overlay must really cover them — drawn above, and
        // clickable so touches never fall through its gaps onto
        // the tab bar underneath.
        page.setElevation(dp(16));
        page.setClickable(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        page.setLayoutParams(lp);
        return page;
    }

    /** Adds a scrolling body to an overlay page and returns the
     *  column views should be added to. */
    private LinearLayout overlayContent(LinearLayout page) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(40));
        scroll.addView(content);
        page.addView(scroll);
        return content;
    }

    // ==================================================================
    // The two tabs + the two sub-screen pages
    // ==================================================================

    private void buildUi() {
        buildAppsPage();
        buildSettingsPage();
        buildIntroOverlay();
        buildAccessPage();
        buildTutorialPage();
        buildProgressOverlay();
    }

    /** The watching screen for a No root run: how far it got,
     *  which app is on screen now, and a big Stop. The run
     *  itself lives in the accessibility helper — this screen
     *  only watches it (through NoRootRun) while it is up. */
    private void buildProgressOverlay() {
        overlayProgress = overlayPage();
        LinearLayout c = overlayContent(overlayProgress);
        c.addView(text("Putting apps to sleep", 28, R.attr.appInk, true));
        c.addView(text("No root mode is doing this the manual way: each app's "
                + "own settings page, Force stop tapped for you.",
                15, R.attr.appInkSoft, false));
        progressMascot = new MiniMascotView(this);
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(dp(120), dp(120));
        progressLp.gravity = Gravity.CENTER_HORIZONTAL;
        progressLp.topMargin = dp(14);
        progressMascot.setLayoutParams(progressLp);
        progressMascot.setMood(MiniMascotView.Mood.WORKING);
        c.addView(progressMascot);

        LinearLayout card = card();
        tvProgressLine = text("", 17, R.attr.appInk, true);
        tvProgressLine.setGravity(Gravity.CENTER);
        card.addView(tvProgressLine);
        pbRunProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbRunProgress.setMax(1);
        pbRunProgress.setProgress(0);
        pbRunProgress.setProgressDrawable(getDrawable(R.drawable.progress_bg));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        pbLp.topMargin = dp(14);
        pbRunProgress.setLayoutParams(pbLp);
        card.addView(pbRunProgress);
        c.addView(card);
        progressListBox = new LinearLayout(this);
        progressListBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(progressListBox);

        LinearLayout warn = card();
        warn.addView(text("Please don't touch your phone", 16, R.attr.appInk, true));
        warn.addView(text("Your screen will flip through Settings pages while this "
                + "works. It stops on its own when the last app is done — or tap "
                + "Stop, here or in the notification, and it stops after the app "
                + "on screen.", 14, R.attr.appInkSoft, false));
        c.addView(warn);

        Button btnStop = primaryButton("Stop");
        btnStop.setOnClickListener(v -> {
            NoRootRun.requestStop();
            toast("Stopping after this app…");
        });
        c.addView(btnStop);
    }

    private void buildAppsPage() {
        pageApps = new LinearLayout(this);
        pageApps.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("K-Task by CJVFX", 26, R.attr.appInk, true);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView helpBtn = text("Help", 15, R.attr.appAccent, true);
        helpBtn.setPadding(dp(12), dp(8), dp(4), dp(8));
        helpBtn.setClickable(true);
        helpBtn.setOnClickListener(v -> showTutorial(TUT_HELP, null));
        UiAnim.pressable(helpBtn);
        titleRow.addView(helpBtn);
        pageApps.addView(titleRow);
        pageApps.addView(text("Put apps to sleep. Works offline.",
                13, R.attr.appInkSoft, false));

        mascot = new MiniMascotView(this);
        LinearLayout.LayoutParams mascotLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        mascotLp.gravity = Gravity.CENTER_HORIZONTAL;
        mascotLp.topMargin = dp(2);
        mascot.setLayoutParams(mascotLp);
        pageApps.addView(mascot);

        // Update card (hidden until a check finds something).
        updateCard = card();
        tvUpdateTitle = text("", 17, R.attr.appInk, true);
        updateCard.addView(tvUpdateTitle);
        TextView whatsLabel = text("What's new", 14, R.attr.appInk, true);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wl.topMargin = dp(10);
        whatsLabel.setLayoutParams(wl);
        updateCard.addView(whatsLabel);
        tvUpdateWhatsNew = text("", 14, R.attr.appInkSoft, false);
        updateCard.addView(tvUpdateWhatsNew);
        pbUpdateDownload = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pbUpdateDownload.setMax(100);
        pbUpdateDownload.setProgressDrawable(getDrawable(R.drawable.progress_bg));
        pbUpdateDownload.setVisibility(View.GONE);
        LinearLayout.LayoutParams pbl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        pbl.topMargin = dp(14);
        pbUpdateDownload.setLayoutParams(pbl);
        updateCard.addView(pbUpdateDownload);
        tvUpdateStatus = text("", 13, R.attr.appInkSoft, false);
        tvUpdateStatus.setVisibility(View.GONE);
        updateCard.addView(tvUpdateStatus);
        btnUpdateInstall = primaryButton("Download and install");
        btnUpdateInstall.setOnClickListener(v -> onUpdateInstallTapped());
        updateCard.addView(btnUpdateInstall);
        btnUpdateSkip = softButton("Skip for now");
        btnUpdateSkip.setOnClickListener(v -> {
            if (updateEntry != null) UpdateChecker.skip(this, updateEntry.versionCode);
            updateEntry = null;
            refreshUpdateCard();
        });
        updateCard.addView(btnUpdateSkip);
        updateCard.setVisibility(View.GONE);
        pageApps.addView(updateCard);

        // The awake card (Design A): moon badge, big count, line.
        LinearLayout awake = card();
        LinearLayout awakeRow = new LinearLayout(this);
        awakeRow.setOrientation(LinearLayout.HORIZONTAL);
        awakeRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout badge = new FrameLayout(this);
        badge.setBackgroundResource(R.drawable.btn_primary);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        badge.setLayoutParams(badgeLp);
        ImageView moon = new ImageView(this);
        moon.setImageResource(R.drawable.ic_moon_badge);
        FrameLayout.LayoutParams moonLp = new FrameLayout.LayoutParams(dp(24), dp(24));
        moonLp.gravity = Gravity.CENTER;
        moon.setLayoutParams(moonLp);
        badge.addView(moon);
        awakeRow.addView(badge);
        LinearLayout awakeTexts = new LinearLayout(this);
        awakeTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        atLp.leftMargin = dp(12);
        awakeTexts.setLayoutParams(atLp);
        tvAwakeBig = text("…", 17, R.attr.appInk, true);
        awakeTexts.addView(tvAwakeBig);
        tvAwakeSmall = text("Loading your apps…", 13, R.attr.appInkSoft, false);
        awakeTexts.addView(tvAwakeSmall);
        awakeRow.addView(awakeTexts);
        awake.addView(awakeRow);
        // One clear next step, always: choose a way in, select
        // the recommended apps, hibernate what is picked, or
        // read the guide. Never a dead button (GuideLogic).
        btnNextStep = primaryButton("Choose a way in to start");
        btnNextStep.setOnClickListener(v -> onNextStepTapped());
        awake.addView(btnNextStep);
        pageApps.addView(awake);

        // Access banner: shown until a way in is ready.
        accessBanner = card();
        accessBanner.addView(text("One more step before sleeping apps",
                16, R.attr.appInk, true));
        tvAccessBannerBody = text("", 13, R.attr.appInkSoft, false);
        tvAccessBannerBody.setVisibility(View.GONE);
        accessBanner.addView(tvAccessBannerBody);
        Button btnAccess = primaryButton("Choose a way in");
        btnAccess.setOnClickListener(v -> openAccess(false));
        accessBanner.addView(btnAccess);
        pageApps.addView(accessBanner);

        // Label explainer: shown while this phone offers no
        // honest signal for the Recommended / No need labels
        // (no helper data, no usage access). Hibernated needs
        // neither — the system itself reports it.
        labelCard = card();
        labelCard.addView(text("See which apps are worth sleeping",
                16, R.attr.appInk, true));
        Button btnLabelAccess = primaryButton("Choose a way in");
        btnLabelAccess.setOnClickListener(v -> openAccess(false));
        labelCard.addView(btnLabelAccess);
        Button btnLabelUsage = softButton("Allow usage access");
        btnLabelUsage.setOnClickListener(v -> openUsageAccessSettings());
        labelCard.addView(btnLabelUsage);
        labelCard.setVisibility(View.GONE);
        pageApps.addView(labelCard);

        // Search + Select all row.
        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams toolsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toolsLp.topMargin = dp(10);
        toolsRow.setLayoutParams(toolsLp);
        etSearch = new EditText(this);
        etSearch.setHint("Search your apps");
        etSearch.setSingleLine(true);
        etSearch.setTextSize(15);
        etSearch.setTextColor(colorAttr(R.attr.appInk));
        etSearch.setHintTextColor(colorAttr(R.attr.appInkSoft));
        etSearch.setBackgroundResource(R.drawable.btn_soft);
        etSearch.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        etSearch.setLayoutParams(searchLp);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                searchText = s.toString().trim().toLowerCase();
                renderAppList();
            }
        });
        toolsRow.addView(etSearch);
        tvSelectAll = text("Select shown", 15, R.attr.appAccent, true);
        tvSelectAll.setPadding(dp(14), dp(8), dp(4), dp(8));
        tvSelectAll.setClickable(true);
        tvSelectAll.setOnClickListener(v -> onSelectAllTapped());
        UiAnim.pressable(tvSelectAll);
        toolsRow.addView(tvSelectAll);
        pageApps.addView(toolsRow);

        // The label sections (Recommended / No need /
        // Hibernated) are built per render — which of them
        // exist depends on the signal this phone offers.
        appListBox = new LinearLayout(this);
        appListBox.setOrientation(LinearLayout.VERTICAL);
        pageApps.addView(appListBox);

        LinearLayout safeSection = collapsibleSection(pageApps, "Safe", false);
        tvSafeNote = text("Never put to sleep. Long-press to change.", 13, R.attr.appInkSoft, false);
        safeSection.addView(tvSafeNote);
        safeListBox = new LinearLayout(this);
        safeListBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams safeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        safeLp.topMargin = dp(8);
        safeListBox.setLayoutParams(safeLp);
        safeSection.addView(safeListBox);
    }

    private void onNextStepTapped() {
        boolean ready = PrivAccess.isSetUp(this)
                && !(PrivAccess.MODE_NOROOT.equals(PrivAccess.mode(this))
                        && !PrivAccess.accessibilityEnabled(this));
        int action = GuideLogic.nextAction(ready, lastWillSleepCount,
                recommendedCount);
        if (action == GuideLogic.SET_UP_ACCESS) {
            openAccess(false);
        } else if (action == GuideLogic.HIBERNATE) {
            onHibernateTapped();
        } else if (action == GuideLogic.SELECT_RECOMMENDED) {
            Set<String> marked = AppState.marked(this);
            Set<String> safe = AppState.safe(this);
            int added = 0;
            for (AppEntry e : apps) {
                if (e.state == AppClassifier.RECOMMENDED && !e.stopped
                        && !safe.contains(e.pkg) && marked.add(e.pkg)) {
                    added++;
                }
            }
            AppState.setMarked(this, marked);
            renderAppList();
            toast(added + (added == 1 ? " app" : " apps")
                    + " selected. Tap Hibernate when you are ready.");
        } else {
            showTutorial(TUT_HELP, null);
        }
    }

    private void buildSettingsPage() {
        pageSettings = new LinearLayout(this);
        pageSettings.setOrientation(LinearLayout.VERTICAL);
        pageSettings.addView(text("Settings", 26, R.attr.appInk, true));
        pageSettings.addView(text("Help first. The rest is optional.", 13, R.attr.appInkSoft, false));
        LinearLayout section = pageSettings;

        section = collapsibleSection(pageSettings, "Help", true);
        LinearLayout help = card();
        Button btnHelp = primaryButton("Help");
        btnHelp.setOnClickListener(v -> showTutorial(TUT_HELP, null));
        help.addView(btnHelp);
        Button btnReport = softButton("Report a problem");
        btnReport.setOnClickListener(v -> startActivity(
                new Intent(this, ReportActivity.class)));
        help.addView(btnReport);
        help.addView(text("Found a bug, or have a suggestion? "
                + "Write it here and send it by email \u2014 "
                + "nothing leaves your phone until you press "
                + "Send in your email app.",
                13, R.attr.appInkSoft, false));
        section.addView(help);

        section = collapsibleSection(pageSettings, "Way in", true);
        LinearLayout access = card();
        tvAccessMode = text("", 14, R.attr.appInk, true);
        LinearLayout.LayoutParams modeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        modeLp.topMargin = dp(10);
        tvAccessMode.setLayoutParams(modeLp);
        access.addView(tvAccessMode);
        Button btnChangeAccess = softButton("Choose a way in");
        btnChangeAccess.setOnClickListener(v -> openAccess(false));
        access.addView(btnChangeAccess);
        Button btnShizukuGuide = softButton("Shizuku setup guide");
        btnShizukuGuide.setOnClickListener(v -> showTutorial(TUT_SHIZUKU, null));
        access.addView(btnShizukuGuide);
        Button btnRootGuide = softButton("How root access works");
        btnRootGuide.setOnClickListener(v -> showTutorial(TUT_ROOT, null));
        access.addView(btnRootGuide);
        Button btnNoRootGuideSettings = softButton("How No root mode works");
        btnNoRootGuideSettings.setOnClickListener(v -> showTutorial(TUT_NOROOT, null));
        access.addView(btnNoRootGuideSettings);
        section.addView(access);

        section = collapsibleSection(pageSettings, "Auto-sleep", false);
        LinearLayout auto = card();
        LinearLayout autoRow = switchRow("Sleep when the screen turns off",
                "Marked apps are put to sleep every time the display goes off.");
        swAutoSleep = (Switch) autoRow.getTag();
        swAutoSleep.setOnCheckedChangeListener((button, checked) -> {
            AppState.setAutoSleep(this, checked);
            if (checked && Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        android.Manifest.permission.POST_NOTIFICATIONS}, 72);
            }
            if (!SleepGuardService.sync(this) && checked) {
                toast("Auto-sleep could not start yet. Open K-Task again "
                        + "and it will try again.");
            }
            refreshSettings();
        });
        auto.addView(autoRow);
        tvAutoSleepNote = text("", 13, R.attr.appInkSoft, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.topMargin = dp(10);
        tvAutoSleepNote.setLayoutParams(noteLp);
        auto.addView(tvAutoSleepNote);
        tvLastAutoSleep = text("", 13, R.attr.appInk, false);
        LinearLayout.LayoutParams lastLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lastLp.topMargin = dp(8);
        tvLastAutoSleep.setLayoutParams(lastLp);
        tvLastAutoSleep.setVisibility(View.GONE);
        auto.addView(tvLastAutoSleep);
        section.addView(auto);

        LinearLayout schedule = card();
        LinearLayout scheduleRow = switchRow("Hibernate on a schedule",
                "Marked apps sleep once a day at the time you pick. "
                        + "Safe apps are always skipped.");
        swSchedule = (Switch) scheduleRow.getTag();
        swSchedule.setOnCheckedChangeListener((button, checked) -> {
            AppState.setScheduleOn(this, checked);
            ScheduleManager.sync(this);
            refreshSettings();
        });
        schedule.addView(scheduleRow);
        btnScheduleTime = softButton("Time: 11:00 PM");
        btnScheduleTime.setOnClickListener(v -> showScheduleTimePicker());
        schedule.addView(btnScheduleTime);
        tvScheduleNote = text("", 13, R.attr.appInkSoft, false);
        schedule.addView(tvScheduleNote);
        btnExactAlarm = softButton("Allow exact timing");
        btnExactAlarm.setOnClickListener(v -> {
            try {
                startActivity(new Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                toast("Exact timing settings could not be opened.");
            }
        });
        schedule.addView(btnExactAlarm);
        tvLastSchedule = text("", 13, R.attr.appInk, false);
        schedule.addView(tvLastSchedule);
        schedule.addView(text("Quick Settings tile: add \u201CHibernate marked\u201D "
                + "from your tile editor to sleep marked apps from anywhere. "
                + "Safe apps are skipped there too.",
                13, R.attr.appInkSoft, false));
        section.addView(schedule);

        section = collapsibleSection(pageSettings, "Battery", false);
        LinearLayout battery = card();
        battery.addView(text("Let K-Task keep running", 16, R.attr.appInk, true));
        battery.addView(text("Some phones stop apps in the background to save battery. "
                + "If auto-sleep or the app list stops working when you leave the app, "
                + "allow K-Task to run without battery limits.",
                14, R.attr.appInkSoft, false));
        battery.addView(text("Battery estimates: with usage access, app rows show "
                + "about how long each app was used in the last 7 days, labelled "
                + "as an estimate. Android does not give apps a true per-app "
                + "battery percentage, so K-Task never invents one.",
                14, R.attr.appInkSoft, false));
        Button btnBattery = softButton("Open battery settings");
        btnBattery.setOnClickListener(v -> openBatterySettings());
        battery.addView(btnBattery);
        Button btnUsage = softButton("Allow usage access");
        btnUsage.setOnClickListener(v -> openUsageAccessSettings());
        battery.addView(btnUsage);
        section.addView(battery);

        section = collapsibleSection(pageSettings, "Appearance", false);
        LinearLayout appearance = card();
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackgroundResource(R.drawable.seg_track);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        String[] segNames = {"System", "Light", "Dark"};
        for (int i = 0; i < 3; i++) {
            final int value = i;
            TextView label = text(segNames[i], 14, R.attr.appInk, false);
            label.setGravity(Gravity.CENTER);
            label.setPadding(dp(6), dp(8), dp(6), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            label.setLayoutParams(lp);
            label.setClickable(true);
            label.setOnClickListener(v -> {
                AppState.setAppearance(this, value);
                recreate();
            });
            UiAnim.pressable(label);
            seg.addView(label);
            segLabels[i] = label;
        }
        appearance.addView(seg);
        appearance.addView(text("Accent colour", 14, R.attr.appInk, true));
        LinearLayout accentRow = new LinearLayout(this);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        int[] accentColors = {0xFF007AFF, 0xFF7C3AED, 0xFF1F9D55, 0xFFE8590C, 0xFFD6336C};
        for (int i = 0; i < FeatureLogic.ACCENT_NAMES.length; i++) {
            final int value = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            View dot = new View(this);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(accentColors[i]);
            if (AppState.accent(this) == i) {
                circle.setStroke(dp(3), colorAttr(R.attr.appInk));
            }
            dot.setBackground(circle);
            dot.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
            cell.addView(dot);
            TextView name = text(FeatureLogic.ACCENT_NAMES[i], 12, R.attr.appInkSoft, false);
            name.setGravity(Gravity.CENTER);
            cell.addView(name);
            accentLabels[i] = name;
            cell.setClickable(true);
            cell.setContentDescription(FeatureLogic.ACCENT_NAMES[i] + " accent");
            cell.setOnClickListener(v -> {
                AppState.setAccent(this, value);
                recreate();
            });
            UiAnim.pressable(cell);
            accentRow.addView(cell);
        }
        LinearLayout.LayoutParams accentLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accentLp.topMargin = dp(10);
        accentRow.setLayoutParams(accentLp);
        appearance.addView(accentRow);
        LinearLayout hapticRow = switchRow("Haptic feedback",
                "A small vibration when you tap buttons and switches.");
        swHaptics = (Switch) hapticRow.getTag();
        swHaptics.setChecked(AppState.haptics(this));
        swHaptics.setOnCheckedChangeListener((button, checked) -> {
            AppState.setHaptics(this, checked);
            if (checked) button.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        });
        LinearLayout.LayoutParams hapticLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hapticLp.topMargin = dp(14);
        hapticRow.setLayoutParams(hapticLp);
        appearance.addView(hapticRow);
        section.addView(appearance);

        section = collapsibleSection(pageSettings, "Offline first", false);
        LinearLayout offline = card();
        offline.addView(text("Works offline \u2014 online just makes it better",
                16, R.attr.appInk, true));
        offline.addView(text("Hibernating, Safe lists, schedules, the Quick Settings "
                + "tile and every setting work with no connection at all. "
                + "Going online only helps K-Task check for a newer version "
                + "(once a day at most) and download an update you choose. "
                + "Offline, that check is simply skipped \u2014 nothing is blocked "
                + "and you are never nagged. The last update found is remembered "
                + "on the phone, so its card still shows offline.",
                14, R.attr.appInkSoft, false));
        section.addView(offline);

        section = collapsibleSection(pageSettings, "About", false);
        LinearLayout about = card();
        about.addView(text("K-Task by CJVFX", 16, R.attr.appInk, true));
        tvAboutVersion = text("", 14, R.attr.appInkSoft, false);
        about.addView(tvAboutVersion);
        about.addView(text("Puts apps to sleep so they stop using your battery in the "
                + "background, and wakes them only when you open them again.",
                14, R.attr.appInkSoft, false));
        btnCheckUpdates = softButton("Check for updates");
        btnCheckUpdates.setOnClickListener(v -> onCheckUpdatesTapped());
        about.addView(btnCheckUpdates);
        tvCheckUpdatesStatus = text("", 13, R.attr.appInkSoft, false);
        about.addView(tvCheckUpdatesStatus);
        about.addView(divider());
        crashCard = new LinearLayout(this);
        crashCard.setOrientation(LinearLayout.VERTICAL);
        crashCard.addView(divider());
        crashCard.addView(text("Last crash report", 15, R.attr.appInk, true));
        tvCrashNote = text("K-Task crashed once and saved a report on this phone only. "
                + "Nothing was sent. Copy or share it only if you want to.",
                13, R.attr.appInkSoft, false);
        crashCard.addView(tvCrashNote);
        Button btnCopyCrash = softButton("Copy crash report");
        btnCopyCrash.setOnClickListener(v -> copyCrashReport());
        crashCard.addView(btnCopyCrash);
        Button btnShareCrash = softButton("Share crash report");
        btnShareCrash.setOnClickListener(v -> shareCrashReport());
        crashCard.addView(btnShareCrash);
        Button btnClearCrash = softButton("Delete crash report");
        btnClearCrash.setOnClickListener(v -> {
            AppState.clearCrashReport(this);
            refreshSettings();
            toast("Crash report deleted.");
        });
        crashCard.addView(btnClearCrash);
        about.addView(crashCard);
        about.addView(divider());
        about.addView(text("Made by Carl Justine Dagohoy", 14, R.attr.appInk, true));
        about.addView(text("CJVFX", 13, R.attr.appInkSoft, false));
        section.addView(about);
    }

    /** A title + line + iOS switch row; the Switch is the row's tag. */
    private LinearLayout switchRow(String title, String line) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        texts.setLayoutParams(textsLp);
        texts.addView(text(title, 15, R.attr.appInk, false));
        if (line != null) texts.addView(text(line, 13, R.attr.appInkSoft, false));
        row.addView(texts);
        Switch sw = new Switch(this);
        sw.setShowText(false);
        sw.setTrackResource(R.drawable.switch_track);
        sw.setThumbResource(R.drawable.switch_thumb);
        sw.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
                    && AppState.haptics(this)) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            }
            return false;
        });
        row.addView(sw);
        row.setTag(sw);
        return row;
    }

    private void buildIntroOverlay() {
        overlayIntro = overlayPage();
        LinearLayout c = overlayContent(overlayIntro);
        c.addView(text("K-Task by CJVFX", 34, R.attr.appInk, true));
        c.addView(text("Put apps to sleep. Save your battery.", 15, R.attr.appInkSoft, false));
        MiniMascotView introMascot = new MiniMascotView(this);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(dp(120), dp(120));
        introLp.gravity = Gravity.CENTER_HORIZONTAL;
        introLp.topMargin = dp(10);
        introMascot.setLayoutParams(introLp);
        c.addView(introMascot);

        LinearLayout start = card();
        start.addView(text("Start here — 3 steps", 16, R.attr.appInk, true));
        start.addView(text("1  Choose a way in below. Most phones: "
                + "No root.\n"
                + "2  Pick the apps to sleep (turn on their switches).\n"
                + "3  Tap Hibernate. Done — they wake when you open them.",
                14, R.attr.appInkSoft, false));
        c.addView(start);

        LinearLayout how = card();
        how.addView(text("How it works", 16, R.attr.appInk, true));
        how.addView(text("You pick the apps. When you tap Hibernate, K-Task "
                + "force-stops them: they stop all background work and stay asleep "
                + "until you open them again. A slept app's messages and alarms "
                + "pause too — apps you need can be marked Safe, and Safe apps "
                + "are never slept.", 14, R.attr.appInkSoft, false));
        c.addView(how);

        LinearLayout needs = card();
        needs.addView(text("Pick one way in", 16, R.attr.appInk, true));
        needs.addView(text("Way in — force-stopping other apps needs Root, the free "
                + "Shizuku helper app, or No root mode, which taps Force stop on "
                + "the apps' own settings pages through an accessibility helper "
                + "you turn on yourself. Without one of them, K-Task can show "
                + "your apps but cannot put them to sleep.\n\n"
                + "Usage access — optional, and only for the labels each app "
                + "carries (Recommended, No need, Hibernated): with it, the "
                + "labels work from each app's recent activity when no helper "
                + "is set up. It is never needed to put an app to sleep, and "
                + "it only adds a labelled usage estimate to each row.", 14, R.attr.appInkSoft, false));
        Button btnSetup = primaryButton("Choose a way in");
        btnSetup.setOnClickListener(v -> openAccess(true));
        needs.addView(btnSetup);
        c.addView(needs);

        LinearLayout battery = card();
        battery.addView(text("One phone setting", 16, R.attr.appInk, true));
        battery.addView(text("Some phones put K-Task itself to sleep in the "
                + "background. If that happens, auto-sleep cannot run. You can allow "
                + "K-Task to run without battery limits.", 14, R.attr.appInkSoft, false));
        Button btnBatteryIntro = softButton("Allow without battery limits");
        btnBatteryIntro.setOnClickListener(v -> requestIgnoreBatteryOptimizations());
        battery.addView(btnBatteryIntro);
        c.addView(battery);

        Button btnGuide = softButton("Read the simple guide");
        btnGuide.setOnClickListener(v -> {
            finishIntro();
            showTutorial(TUT_HELP, null);
        });
        c.addView(btnGuide);
        Button btnSkip = primaryButton("Start using K-Task");
        btnSkip.setOnClickListener(v -> finishIntro());
        c.addView(btnSkip);
    }

    private void finishIntro() {
        AppState.markIntroSeen(this);
        hideOverlays();
    }

    private void buildAccessPage() {
        pageAccess = new LinearLayout(this);
        pageAccess.setOrientation(LinearLayout.VERTICAL);
        LinearLayout c = pageAccess;
        c.addView(backRow("Back", this::backFromAccess));
        c.addView(text("Choose a way in", 34, R.attr.appInk, true));
        c.addView(text("How can K-Task put apps to sleep?", 17, R.attr.appInk, true));
        c.addView(text("Android does not let a normal app stop other apps directly. "
                + "Root and Shizuku can — and without either, the No root way goes "
                + "through the apps' own settings pages. The three ways in are "
                + "equals here: pick the one this phone can use — we will "
                + "remember it.", 15, R.attr.appInkSoft, false));

        LinearLayout noroot = card();
        noroot.addView(text("No root — best for most phones", 17, R.attr.appInk, true));
        noroot.addView(text("You need: nothing extra. K-Task opens each app's own "
                + "settings page and taps Force stop for you, one app at a time — "
                + "the way Greenify works without root. It needs one helper turned "
                + "on in the phone's Accessibility settings.", 14, R.attr.appInkSoft, false));
        tvNoRootStatus = text("", 14, R.attr.appAccent, true);
        LinearLayout.LayoutParams nsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nsLp.topMargin = dp(8);
        tvNoRootStatus.setLayoutParams(nsLp);
        noroot.addView(tvNoRootStatus);
        Button btnNoRoot = primaryButton("Use No root");
        btnNoRoot.setOnClickListener(v -> onUseNoRootTapped());
        noroot.addView(btnNoRoot);
        Button btnNoRootGuide = softButton("How No root mode works");
        btnNoRootGuide.setOnClickListener(v -> showTutorial(TUT_NOROOT, null));
        noroot.addView(btnNoRootGuide);
        c.addView(noroot);
        LinearLayout shizuku = card();
        shizuku.addView(text("Shizuku — fast, no root", 17, R.attr.appInk, true));
        shizuku.addView(text("You need: the free Shizuku helper app, started again "
                + "after each phone restart. Fast like Root.",
                14, R.attr.appInkSoft, false));
        tvShizukuStatus = text("", 14, R.attr.appAccent, true);
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssLp.topMargin = dp(8);
        tvShizukuStatus.setLayoutParams(ssLp);
        shizuku.addView(tvShizukuStatus);
        Button btnShizuku = primaryButton("Use Shizuku");
        btnShizuku.setOnClickListener(v -> onUseShizukuTapped());
        shizuku.addView(btnShizuku);
        Button btnShizukuGuide = softButton("How to set up Shizuku");
        btnShizukuGuide.setOnClickListener(v -> showTutorial(TUT_SHIZUKU, null));
        shizuku.addView(btnShizukuGuide);
        c.addView(shizuku);

        LinearLayout root = card();
        root.addView(text("Root — only for rooted phones", 17, R.attr.appInk, true));
        root.addView(text("You need: a rooted phone (Magisk or similar). Fast, "
                + "strong, and nothing extra to start each time.",
                14, R.attr.appInkSoft, false));
        tvRootStatus = text("", 14, R.attr.appAccent, true);
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rsLp.topMargin = dp(8);
        tvRootStatus.setLayoutParams(rsLp);
        root.addView(tvRootStatus);
        Button btnRoot = primaryButton("Use Root");
        btnRoot.setOnClickListener(v -> onUseRootTapped());
        root.addView(btnRoot);
        Button btnRootGuide = softButton("How root access works");
        btnRootGuide.setOnClickListener(v -> showTutorial(TUT_ROOT, null));
        root.addView(btnRootGuide);
        c.addView(root);

    }

    private void buildTutorialPage() {
        pageTutorial = new LinearLayout(this);
        pageTutorial.setOrientation(LinearLayout.VERTICAL);
        LinearLayout c = pageTutorial;
        c.addView(backRow("Back", this::backFromTutorial));
        tvTutorialTitle = text("", 28, R.attr.appInk, true);
        c.addView(tvTutorialTitle);
        tvTutorialBody = text("", 15, R.attr.appInkSoft, false);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(10);
        tvTutorialBody.setLayoutParams(bodyLp);
        c.addView(tvTutorialBody);
        btnTutorialAction = primaryButton("");
        btnTutorialAction.setOnClickListener(v -> {
            if (tutorialKind == TUT_HELP) {
                backFromTutorial();
                selectTab(TAB_APPS, true);
            } else if (tutorialKind == TUT_SHIZUKU) {
                openShizukuApp();
            } else if (tutorialKind == TUT_NOROOT) {
                openAccessibilitySettings();
            } else {
                backFromTutorial();
                onUseRootTapped();
            }
        });
        c.addView(btnTutorialAction);
    }

    private void showTutorial(int kind, String note) {
        tutorialKind = kind;
        tutorialNote = note;
        // Where Back goes: the Access page when the guide was
        // opened from there, the parent tab page otherwise.
        if (subScreen != SUB_TUTORIAL) tutorialReturnSub = subScreen;
        if (kind == TUT_HELP) {
            tvTutorialTitle.setText("How K-Task works");
            tvTutorialBody.setText(GuideLogic.HELP_TEXT
                    + (note == null ? "" : "\n\n" + note));
            btnTutorialAction.setText("Go to Apps");
        } else if (kind == TUT_NOROOT) {
            tvTutorialTitle.setText("No root mode");
            tvTutorialBody.setText(
                    "No root and no Shizuku? K-Task can still put apps to "
                    + "sleep — the way Greenify does it without root.\n\n"
                    + "It cannot stop apps directly, so it does what you would "
                    + "do by hand: it opens each app's own settings page and "
                    + "taps Force stop for you, one app at a time. For that, "
                    + "Android needs you to turn on K-Task's accessibility "
                    + "helper.\n\n"
                    + "The helper only runs during a sleep run you started. It "
                    + "looks for the Force stop button on settings pages and "
                    + "taps it, then the confirmation — nothing else, at no "
                    + "other time.\n\n"
                    + "1  Tap \u201COpen Accessibility settings\u201D below.\n\n"
                    + "2  Open \u201CInstalled apps\u201D (on some phones "
                    + "\u201CInstalled services\u201D) and tap \u201CK-Task "
                    + "sleep helper\u201D.\n\n"
                    + "3  Turn it on. Android shows a strong warning for every "
                    + "accessibility app — read it, and allow if you agree.\n\n"
                    + "4  Come back here. No root mode is ready.\n\n"
                    + "While a sleep run works, your screen flips through "
                    + "Settings pages by itself. Please don't touch your phone "
                    + "until it finishes — and any run can be stopped from its "
                    + "notification."
                    + (note == null ? "" : "\n\n" + note));
            btnTutorialAction.setText("Open Accessibility settings");
        } else if (kind == TUT_SHIZUKU) {
            tvTutorialTitle.setText("Set up Shizuku");
            tvTutorialBody.setText(
                    "Shizuku is a free helper app. While it is running, it lets "
                    + "K-Task force-stop apps — no root needed. You only need "
                    + "to start it again after the phone restarts.\n\n"
                    + "1  Install the Shizuku app. Tap \u201COpen Shizuku\u201D below — "
                    + "if you do not have it yet, that opens its Play Store page.\n\n"
                    + "2  Turn on Developer options: open Settings, tap \u201CAbout "
                    + "phone\u201D, then tap \u201CBuild number\u201D 7 times.\n\n"
                    + "3  In Settings, open \u201CDeveloper options\u201D and turn on "
                    + "\u201CWireless debugging\u201D.\n\n"
                    + "4  Open Shizuku and tap \u201CStart via Wireless debugging\u201D, "
                    + "then tap \u201CPairing\u201D.\n\n"
                    + "5  Go to \u201CWireless debugging\u201D, tap \u201CPair device with "
                    + "pairing code\u201D, and type the code you see into Shizuku's "
                    + "pairing notification.\n\n"
                    + "6  Back in Shizuku, tap \u201CStart\u201D. When it says Shizuku is "
                    + "running, come back here, tap \u201CShizuku\u201D on the access "
                    + "screen, and tap \u201CAllow\u201D."
                    + (note == null ? "" : "\n\n" + note));
            btnTutorialAction.setText("Open Shizuku");
        } else {
            tvTutorialTitle.setText("Root access");
            tvTutorialBody.setText(
                    "If this phone is rooted — for example with Magisk — K-Task "
                    + "can force-stop apps directly. Nothing on your phone is "
                    + "changed; the app only stops the apps you pick.\n\n"
                    + "1  Tap \u201CRoot\u201D on the access screen.\n\n"
                    + "2  Your root app will ask if K-Task may use root. On "
                    + "Magisk, the question pops up by itself.\n\n"
                    + "3  Tap \u201CAllow\u201D (or \u201CGrant\u201D). If you do not want to be "
                    + "asked every time, choose the option that remembers your "
                    + "answer.\n\n"
                    + "4  That is all — pick your apps and put them to sleep.\n\n"
                    + "No root on this phone? Shizuku does the same job without root."
                    + (note == null ? "" : "\n\n" + note));
            btnTutorialAction.setText("Try root now");
        }
        subScreen = SUB_TUTORIAL;
        showContentPage(true, true);
    }

    private void openShizukuApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(
                PrivAccess.SHIZUKU_PACKAGE);
        if (launch != null) {
            try {
                startActivity(launch);
                return;
            } catch (Exception ignored) { }
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + PrivAccess.SHIZUKU_PACKAGE)));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                        "https://play.google.com/store/apps/details?id="
                                + PrivAccess.SHIZUKU_PACKAGE)));
            } catch (Exception ignored) {
                toast("Shizuku could not be opened.");
            }
        }
    }

    // ==================================================================
    // The app list
    // ==================================================================

    /** (Re)loads the installed user apps on a background
     *  thread; renders when done. Everything the list shows is
     *  computed here, off the UI thread, and cached on the
     *  entries until the next reload:
     *
     *    - the system's stopped flag (the Hibernated label —
     *      free, no permission, no helper);
     *    - when Root or Shizuku is the way in, one meminfo dump
     *      through the helper: which apps are running, and how
     *      much memory each one uses (the only memory figures
     *      the app ever shows — real readings, never estimates);
     *    - when usage access was allowed, each app's last-used
     *      time, which drives the Recommended / No need labels
     *      when there is no helper, plus the labelled 7-day
     *      foreground-time estimate on each row.
     */
    private void loadApps(boolean keepSearch) {
        if (loadingApps) return;
        loadingApps = true;
        final Context app = getApplicationContext();
        runBg(() -> {
            List<AppEntry> found = new ArrayList<>();
            boolean labels = false;
            try {
                PackageManager pm = getPackageManager();
                for (ApplicationInfo info : pm.getInstalledApplications(0)) {
                    // One odd app must not abort the whole list.
                    try {
                        if ((info.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
                        if (info.packageName.equals(getPackageName())) continue;
                        AppEntry e = new AppEntry();
                        e.pkg = info.packageName;
                        CharSequence label = pm.getApplicationLabel(info);
                        e.name = label == null || label.toString().trim().isEmpty()
                                ? info.packageName : label.toString();
                        e.stopped = (info.flags & ApplicationInfo.FLAG_STOPPED) != 0;
                        try {
                            e.icon = pm.getApplicationIcon(info);
                        } catch (Exception ignored) { }
                        found.add(e);
                    } catch (Exception ignored) {
                    }
                }

                // The helper's view, when Root or Shizuku is the
                // way in. A helper that does not answer is not
                // an error here: no memory figures this time,
                // and the labels fall back to the usage stats.
                Map<String, Long> byProcess = null;
                if (PrivAccess.isPrivileged(PrivAccess.mode(app))) {
                    try {
                        PrivBackend backend = PrivAccess.backend(app);
                        ShellProtocol.Result dump = backend.exec("dumpsys meminfo");
                        if (dump.exitCode == 0) {
                            Map<String, Long> parsed = MemInfo.pssByProcess(dump.output);
                            if (!parsed.isEmpty()) byProcess = parsed;
                        }
                    } catch (Exception ignored) {
                    }
                }

                boolean usageAccess = UsageHelper.hasAccess(app);
                Map<String, UsageHelper.Usage> usage = usageAccess
                        ? UsageHelper.query(app,
                                System.currentTimeMillis() - 7L * 24 * 3600 * 1000,
                                System.currentTimeMillis())
                        : new HashMap<>();

                long now = System.currentTimeMillis();
                labels = byProcess != null || usageAccess;
                for (AppEntry e : found) {
                    Boolean running = null;
                    if (byProcess != null) {
                        e.pssKb = MemInfo.packagePssKb(byProcess, e.pkg);
                        running = e.pssKb >= 0;
                    }
                    UsageHelper.Usage u = usage.get(e.pkg);
                    if (u != null) {
                        e.lastUsed = u.lastUsed;
                        e.foregroundMs = u.foregroundMs;
                    }
                    e.state = AppClassifier.classify(e.stopped, running,
                            usageAccess, e.lastUsed, now);
                    e.infoLine = infoLineFor(e, running, usageAccess);
                }
            } catch (Exception ignored) {
            }
            found.sort((a, b) -> {
                int ra = stateRank(a.state), rb = stateRank(b.state);
                if (ra != rb) return Integer.compare(ra, rb);
                if (a.pssKb != b.pssKb) return Long.compare(b.pssKb, a.pssKb);
                if (a.lastUsed != b.lastUsed) return Long.compare(b.lastUsed, a.lastUsed);
                return a.name.compareToIgnoreCase(b.name);
            });
            final boolean labelsFinal = labels;
            ui.post(() -> {
                loadingApps = false;
                apps.clear();
                apps.addAll(found);
                byPkg.clear();
                for (AppEntry e : apps) byPkg.put(e.pkg, e);
                appsLoaded = true;
                labelsKnown = labelsFinal;
                applySafeDefaults();
                renderAppList();
                if (pendingQsHibernate) {
                    pendingQsHibernate = false;
                    selectTab(TAB_APPS, false);
                    onHibernateTapped();
                }
            });
        }, "ktaskzj-load-apps");
    }

    /** Section order on the Apps tab: Recommended first (the
     *  point of the screen), then No need, then the unlabelled,
     *  then Hibernated. */
    private static int stateRank(int state) {
        switch (state) {
            case AppClassifier.RECOMMENDED: return 0;
            case AppClassifier.NO_NEED: return 1;
            case AppClassifier.HIBERNATED: return 3;
            default: return 2;
        }
    }

    /** The line under an app's name. Memory figures come only
     *  from the helper's real readings; a stopped app says it
     *  is asleep; an app the helper sees as not running says
     *  so. On the usage path — and with no signal at all —
     *  there is no line: the label chip carries the state, and
     *  no time or memory figure is ever made up. */
    private static String infoLineFor(AppEntry e, Boolean running, boolean usageAccess) {
        String base;
        if (e.stopped) {
            base = "Asleep \u2014 wakes when you open it";
        } else if (running != null) {
            base = e.pssKb >= 0
                    ? "Using " + Friendly.formatMemory(e.pssKb) + " memory"
                    : "Not running";
        } else {
            base = "";
        }
        // Honest battery-related estimate: foreground time from
        // usage access, labelled an estimate — never a battery %.
        String estimate = usageAccess
                ? FeatureLogic.usageEstimateLine(e.foregroundMs) : "";
        if (estimate.isEmpty()) return base;
        return base.isEmpty() ? estimate : base + " \u00B7 " + estimate;
    }

    /** The packages the system currently reports as stopped. */
    private Set<String> stoppedPkgs() {
        Set<String> out = new HashSet<>();
        for (AppEntry e : apps) {
            if (e.stopped) out.add(e.pkg);
        }
        return out;
    }

    /** First run only: sensible apps start out Safe — the
     *  launcher, the alarm clock, and the texting app — so
     *  nobody sleeps through an alarm or misses a text by
     *  accident. The user can change any of them. */
    private void applySafeDefaults() {
        if (AppState.safeDefaultsDone(this)) return;
        Set<String> safe = AppState.safe(this);
        PackageManager pm = getPackageManager();
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo homeInfo = pm.resolveActivity(home, 0);
            if (homeInfo != null && homeInfo.activityInfo != null) {
                safe.add(homeInfo.activityInfo.packageName);
            }
        } catch (Exception ignored) { }
        try {
            String sms = android.provider.Telephony.Sms.getDefaultSmsPackage(this);
            if (sms != null) safe.add(sms);
        } catch (Exception ignored) { }
        try {
            Intent alarm = new Intent(android.provider.AlarmClock.ACTION_SET_ALARM);
            List<android.content.pm.ResolveInfo> clocks =
                    pm.queryIntentActivities(alarm, 0);
            for (android.content.pm.ResolveInfo ri : clocks) {
                if (ri.activityInfo != null) safe.add(ri.activityInfo.packageName);
            }
        } catch (Exception ignored) { }
        safe.remove(getPackageName());
        AppState.setSafe(this, safe);
        AppState.markSafeDefaultsDone(this);
    }

    private List<String> allPkgsInOrder() {
        List<String> out = new ArrayList<>();
        for (AppEntry e : apps) out.add(e.pkg);
        return out;
    }

    /** One labelled group of app rows under a small caps
     *  header. An empty group shows nothing at all, header
     *  included. */
    private void addAppGroup(String title, List<AppEntry> group) {
        if (group.isEmpty()) return;
        appListBox.addView(groupHeader(title));
        for (AppEntry e : group) appListBox.addView(appRow(e, false));
    }

    private void renderAppList() {
        if (!appsLoaded) return;
        // A sleep run is animating the current rows; rebuilding
        // them mid-run would wipe the per-app states. The run's
        // own finish renders fresh data.
        if (hibernating) return;
        rowViews.clear();
        Set<String> marked = AppState.marked(this);
        Set<String> safe = AppState.safe(this);
        labelCard.setVisibility(labelsKnown ? View.GONE : View.VISIBLE);
        boolean helperOff = PrivAccess.MODE_NOROOT.equals(PrivAccess.mode(this))
                && !PrivAccess.accessibilityEnabled(this);
        accessBanner.setVisibility(!PrivAccess.isSetUp(this) || helperOff
                ? View.VISIBLE : View.GONE);
        tvAccessBannerBody.setText(helperOff
                ? "No root mode is picked, but its accessibility helper is off. "
                        + "Turn it on and this app can do its work."
                : "Putting other apps to sleep needs a way in: Root, Shizuku, "
                        + "or No root. Set one up and this app can do its work.");

        appListBox.removeAllViews();
        safeListBox.removeAllViews();
        List<AppEntry> recommended = new ArrayList<>();
        List<AppEntry> noNeed = new ArrayList<>();
        List<AppEntry> hibernated = new ArrayList<>();
        List<AppEntry> plain = new ArrayList<>();
        int willSleepCount = 0;
        int shown = 0;
        int safeShown = 0;
        for (AppEntry e : apps) {
            if (!searchText.isEmpty()
                    && !e.name.toLowerCase().contains(searchText)
                    && !e.pkg.toLowerCase().contains(searchText)) {
                continue;
            }
            shown++;
            if (safe.contains(e.pkg)) {
                safeListBox.addView(appRow(e, true));
                safeShown++;
                continue;
            }
            switch (e.state) {
                case AppClassifier.RECOMMENDED: recommended.add(e); break;
                case AppClassifier.NO_NEED: noNeed.add(e); break;
                case AppClassifier.HIBERNATED: hibernated.add(e); break;
                default: plain.add(e); break;
            }
        }
        // The Hibernate bar counts every marked app on the
        // phone — the number it will really sleep — never
        // only the ones the search happens to show.
        for (AppEntry e : apps) {
            if (!e.stopped && !safe.contains(e.pkg) && marked.contains(e.pkg)) {
                willSleepCount++;
            }
        }
        if (labelsKnown) {
            addAppGroup("Recommended to hibernate", recommended);
            addAppGroup("No need to hibernate", noNeed);
            for (AppEntry e : plain) appListBox.addView(appRow(e, false));
            addAppGroup("Hibernated", hibernated);
        } else {
            // No honest signal: one plain group with no labels —
            // except Hibernated, which the system itself
            // reports and which needs no signal at all.
            for (AppEntry e : plain) appListBox.addView(appRow(e, false));
            addAppGroup("Hibernated", hibernated);
        }
        if (shown == 0) {
            LinearLayout empty = card();
            empty.addView(text(apps.isEmpty()
                    ? "No apps found yet."
                    : "No apps match \u201C" + searchText + "\u201D.",
                    16, R.attr.appInk, true));
            empty.addView(text(apps.isEmpty()
                    ? "K-Task could not list your apps. Tap Refresh "
                            + "to try again."
                    : "Check the spelling, or clear the search to "
                            + "see every app again.",
                    14, R.attr.appInkSoft, false));
            Button emptyBtn = primaryButton(apps.isEmpty()
                    ? "Refresh app list" : "Clear search");
            emptyBtn.setOnClickListener(v -> {
                if (apps.isEmpty()) {
                    loadApps(false);
                } else {
                    etSearch.setText("");
                }
            });
            empty.addView(emptyBtn);
            appListBox.addView(empty);
        } else if (recommended.isEmpty() && noNeed.isEmpty()
                && hibernated.isEmpty() && plain.isEmpty()) {
            LinearLayout empty = card();
            empty.addView(text("Every app shown is Safe", 16,
                    R.attr.appInk, true));
            empty.addView(text("Safe apps are never put to sleep. "
                    + "Long-press an app below if you want K-Task "
                    + "to sleep it.", 14, R.attr.appInkSoft, false));
            Button emptyBtn = softButton("How Safe works");
            emptyBtn.setOnClickListener(v -> showTutorial(TUT_HELP, null));
            empty.addView(emptyBtn);
            appListBox.addView(empty);
        }
        if (safeShown == 0) {
            safeListBox.addView(text(searchText.isEmpty()
                    ? "Nothing is Safe right now. Long-press any app "
                            + "above and choose Safe to protect it."
                    : "No Safe app matches your search.",
                    14, R.attr.appInkSoft, false));
            Button safeBtn = softButton(searchText.isEmpty()
                    ? "How Safe works" : "Clear search");
            safeBtn.setOnClickListener(v -> {
                if (searchText.isEmpty()) {
                    showTutorial(TUT_HELP, null);
                } else {
                    etSearch.setText("");
                }
            });
            safeListBox.addView(safeBtn);
        }

        // The header card counts the whole phone, not the
        // search: how many apps are worth sleeping, or — with
        // no label signal — how many are already asleep.
        int recTotal = 0, hibTotal = 0;
        for (AppEntry e : apps) {
            if (safe.contains(e.pkg)) continue;
            if (e.state == AppClassifier.RECOMMENDED) recTotal++;
            if (e.state == AppClassifier.HIBERNATED) hibTotal++;
        }
        recommendedCount = recTotal;
        hibernatedCount = hibTotal;

        boolean all = SleepLogic.allSelected(visiblePkgsInOrder(), marked, safe,
                stoppedPkgs(), getPackageName());
        tvSelectAll.setText(all ? "Clear shown" : "Select shown");
        lastWillSleepCount = willSleepCount;
        refreshActionBar();

        if (labelsKnown) {
            tvAwakeBig.setText(recTotal == 0
                    ? "Nothing needs hibernating"
                    : recTotal + (recTotal == 1
                            ? " app recommended to hibernate"
                            : " apps recommended to hibernate"));
            tvAwakeSmall.setText(recTotal == 0
                    ? "No app is bothering your phone right now."
                    : "Worth putting to sleep to save your battery.");
        } else {
            tvAwakeBig.setText(hibTotal == 0
                    ? "Nothing hibernated yet"
                    : hibTotal + (hibTotal == 1
                            ? " app hibernated" : " apps hibernated"));
            tvAwakeSmall.setText(hibTotal == 0
                    ? "Mark apps below and they will sleep when you tap Hibernate."
                    : "Slept apps wake when you open them.");
        }
        boolean accessReady = PrivAccess.isSetUp(this)
                && !(PrivAccess.MODE_NOROOT.equals(PrivAccess.mode(this))
                        && !PrivAccess.accessibilityEnabled(this));
        btnNextStep.setText(GuideLogic.nextLabel(
                GuideLogic.nextAction(accessReady, willSleepCount,
                        recTotal), willSleepCount, recTotal));
        btnHibernate.setText(willSleepCount == 0
                ? "Hibernate"
                : "Hibernate " + willSleepCount + (willSleepCount == 1 ? " app" : " apps"));
        if (PrivAccess.MODE_NOROOT.equals(PrivAccess.mode(this))) {
            tvActionNote.setText(PrivAccess.accessibilityEnabled(this)
                    ? "No root mode: your screen will flip through Settings "
                            + "pages while apps are put to sleep."
                    : "No root mode needs its accessibility helper turned on.");
        } else {
            tvActionNote.setText(PrivAccess.isSetUp(this)
                    ? "Slept apps stay asleep until you open them again."
                    : "Sleeping apps needs a way in first — Root, Shizuku, "
                            + "or No root.");
        }
        updateMascotMood();
        if (animateNextRender) {
            animateNextRender = false;
            UiAnim.staggerIn(appListBox);
        }
    }

    private void updateMascotMood() {
        if (mascot == null || hibernating) return;
        List<String> targets = SleepLogic.willSleep(allPkgsInOrder(),
                AppState.marked(this), AppState.safe(this), stoppedPkgs(),
                getPackageName());
        // The mascot naps when nothing is marked, nothing is
        // recommended, and something is already asleep.
        boolean quiet = recommendedCount == 0
                && (hibernatedCount > 0 || !AppState.sleptAtMap(this).isEmpty());
        if (targets.isEmpty() && quiet) {
            mascot.setMood(MiniMascotView.Mood.SLEEPY);
        } else {
            mascot.setMood(MiniMascotView.Mood.IDLE);
        }
    }

    /** One app row: icon, name, its state chip and honest
     *  line, and — for apps that can sleep — the iOS switch
     *  that marks them. Hibernated apps are already asleep, so
     *  they get no switch; Safe apps keep their own look in
     *  the Safe list. */
    private View appRow(final AppEntry e, boolean isSafe) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.card_bg);
        row.setElevation(dp(2));
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(6);
        row.setLayoutParams(rowLp);

        ImageView icon = new ImageView(this);
        if (e.icon != null) icon.setImageDrawable(e.icon);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        row.addView(icon);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textsLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textsLp.leftMargin = dp(12);
        textsLp.rightMargin = dp(10);
        texts.setLayoutParams(textsLp);
        texts.addView(text(e.name, 15, R.attr.appInk, false));
        if (isSafe) {
            texts.addView(text("Safe — never slept", 13, R.attr.appInkSoft, false));
        } else {
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            strip.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            stripLp.topMargin = dp(4);
            strip.setLayoutParams(stripLp);
            View chip = stateChip(e.state);
            if (chip != null) strip.addView(chip);
            if (!e.infoLine.isEmpty()) {
                TextView info = text(e.infoLine, 13, R.attr.appInkSoft, false);
                LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (chip != null) infoLp.leftMargin = dp(8);
                info.setLayoutParams(infoLp);
                strip.addView(info);
            }
            if (strip.getChildCount() > 0) texts.addView(strip);
        }
        row.addView(texts);

        // Sleep-run status chip ("Sleeping…", "Asleep",
        // "Still awake") — hidden until a run touches this row.
        TextView status = text("", 12, R.attr.appAccent, true);
        status.setBackgroundResource(R.drawable.pill_highlight);
        status.setPadding(dp(10), dp(5), dp(10), dp(5));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.rightMargin = dp(8);
        status.setLayoutParams(statusLp);
        status.setVisibility(View.GONE);
        row.addView(status);

        Switch rowSwitch = null;
        if (isSafe) {
            TextView chip = text("Safe", 12, R.attr.appAccent, true);
            chip.setBackgroundResource(R.drawable.pill_highlight);
            chip.setPadding(dp(10), dp(5), dp(10), dp(5));
            row.addView(chip);
        } else if (!e.stopped) {
            Switch sw = new Switch(this);
            rowSwitch = sw;
            sw.setOnTouchListener((v, ev) -> {
                if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
                        && AppState.haptics(this)) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                }
                return false;
            });
            sw.setShowText(false);
            sw.setTrackResource(R.drawable.switch_track);
            sw.setThumbResource(R.drawable.switch_thumb);
            sw.setChecked(AppState.marked(this).contains(e.pkg));
            sw.setOnCheckedChangeListener((button, checked) -> {
                Set<String> marked = AppState.marked(this);
                if (checked) {
                    marked.add(e.pkg);
                } else {
                    marked.remove(e.pkg);
                }
                AppState.setMarked(this, marked);
                renderAppList();
            });
            row.addView(sw);
        }

        row.setOnLongClickListener(v -> {
            if (hibernating) return true;
            showAppActions(e, isSafe);
            return true;
        });
        UiAnim.pressable(row);
        RowViews rv = new RowViews();
        rv.row = row;
        rv.icon = icon;
        rv.status = status;
        rv.sw = rowSwitch;
        rowViews.put(e.pkg, rv);
        return row;
    }

    // ==================================================================
    // Sleep-run animation (hibernate + kill, every mode)
    //
    // Honest by construction: a row pulses only while that
    // app's force-stop is really being issued and verified,
    // the check lands only on a verified stop, and the bar
    // fills one real result at a time.
    // ==================================================================

    private void setRowStatus(RowViews rv, String label, int bg, int ink) {
        if (rv == null || rv.status == null) return;
        rv.status.setText(label);
        rv.status.setTextColor(colorAttr(ink));
        rv.status.setBackgroundResource(bg);
        rv.status.setVisibility(View.VISIBLE);
    }

    private void beginRunAnimation(List<String> targets, String verb) {
        runTotal = targets.size();
        runDone = 0;
        runSlept = 0;
        if (mascot != null) mascot.setMood(MiniMascotView.Mood.WORKING);
        for (String pkg : targets) {
            RowViews rv = rowViews.get(pkg);
            if (rv == null) continue;
            if (rv.sw != null) rv.sw.setEnabled(false);
            UiAnim.dimTo(rv.row, 0.72f);
            setRowStatus(rv, "Waiting", R.drawable.chip_noneed,
                    R.attr.appInkSoft);
        }
        if (pbHibernate != null) {
            pbHibernate.setMax(Math.max(1, runTotal));
            pbHibernate.setProgress(0);
            pbHibernate.setVisibility(View.VISIBLE);
        }
        btnHibernate.setText(verb + " 0 of " + runTotal + "…");
    }

    private void onRunAppStart(String pkg, String name, String verb) {
        RowViews rv = rowViews.get(pkg);
        if (rv != null) {
            UiAnim.dimTo(rv.row, 1f);
            setRowStatus(rv, "Sleeping…", R.drawable.pill_highlight,
                    R.attr.appAccent);
            if (rv.pulse != null) rv.pulse.cancel();
            rv.pulse = UiAnim.pulse(rv.icon);
            scrollRowIntoView(rv.row);
        }
        btnHibernate.setText(verb + " " + (runDone + 1) + " of " + runTotal
                + " — " + name);
    }

    private void onRunAppDone(HibernateEngine.Outcome o) {
        runDone++;
        if (o.slept) runSlept++;
        RowViews rv = rowViews.get(o.pkg);
        if (rv != null) {
            UiAnim.stopPulse(rv.icon, rv.pulse);
            rv.pulse = null;
            if (o.slept) {
                // Asleep: icon greys and dims, check chip pops.
                ColorMatrix grey = new ColorMatrix();
                grey.setSaturation(0f);
                rv.icon.setColorFilter(new ColorMatrixColorFilter(grey));
                UiAnim.dimTo(rv.icon, 0.45f);
                setRowStatus(rv, "✓ Asleep", R.drawable.chip_hibernated,
                        R.attr.appGood);
                UiAnim.popBadge(rv.status);
                if (AppState.haptics(this)) {
                    rv.row.performHapticFeedback(
                            HapticFeedbackConstants.KEYBOARD_TAP);
                }
            } else {
                UiAnim.shake(rv.row);
                setRowStatus(rv, "Still awake", R.drawable.chip_recommended,
                        R.attr.appWarnInk);
            }
        }
        if (pbHibernate != null) {
            pbHibernate.setProgress(runDone, UiAnim.on());
        }
    }

    private void finishRunAnimation(boolean allSlept) {
        if (mascot != null) {
            mascot.setMood(allSlept ? MiniMascotView.Mood.DONE
                    : MiniMascotView.Mood.IDLE);
            if (allSlept) UiAnim.celebrate(mascot);
        }
        if (pbHibernate != null && runTotal > 0) {
            pbHibernate.setProgress(runTotal, UiAnim.on());
        }
    }

    private void endRunChrome() {
        if (pbHibernate != null) pbHibernate.setVisibility(View.GONE);
    }

    /** Brings the working row on screen if it is off it. */
    private void scrollRowIntoView(View row) {
        if (row == null || scrollMain == null) return;
        row.post(() -> {
            int[] rowLoc = new int[2];
            int[] scrollLoc = new int[2];
            row.getLocationOnScreen(rowLoc);
            scrollMain.getLocationOnScreen(scrollLoc);
            int top = rowLoc[1] - scrollLoc[1];
            int bottom = top + row.getHeight();
            int viewH = scrollMain.getHeight();
            // Leave room for the floating bars at the bottom.
            if (top < dp(70)) {
                scrollMain.smoothScrollBy(0, top - dp(90));
            } else if (bottom > viewH - dp(190)) {
                scrollMain.smoothScrollBy(0, bottom - (viewH - dp(210)));
            }
        });
    }

    /** The small state label on an app row, in family colours
     *  (amber for Recommended, grey for No need, green with a
     *  drawn moon for Hibernated) — or null when the app has
     *  no label, because this phone offered no honest signal.
     *  Drawn shapes only; no emoji anywhere. */
    private View stateChip(int state) {
        String label;
        int bg, ink;
        switch (state) {
            case AppClassifier.RECOMMENDED:
                label = "Recommended";
                bg = R.drawable.chip_recommended;
                ink = R.attr.appWarnInk;
                break;
            case AppClassifier.NO_NEED:
                label = "No need";
                bg = R.drawable.chip_noneed;
                ink = R.attr.appInkSoft;
                break;
            case AppClassifier.HIBERNATED:
                label = "Hibernated";
                bg = R.drawable.chip_hibernated;
                ink = R.attr.appGood;
                break;
            default:
                return null;
        }
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setBackgroundResource(bg);
        chip.setPadding(dp(8), dp(3), dp(8), dp(3));
        if (state == AppClassifier.HIBERNATED) {
            ImageView moon = new ImageView(this);
            moon.setImageResource(R.drawable.ic_moon_badge);
            moon.setColorFilter(colorAttr(R.attr.appGood));
            LinearLayout.LayoutParams moonLp = new LinearLayout.LayoutParams(dp(11), dp(11));
            moonLp.rightMargin = dp(4);
            moon.setLayoutParams(moonLp);
            chip.addView(moon);
        }
        chip.addView(text(label, 11, ink, true));
        return chip;
    }

    private void showAppActions(final AppEntry e, boolean isSafe) {
        List<String> items = new ArrayList<>();
        // A hibernated app is already stopped — there is
        // nothing to kill. Opening it is how it wakes.
        if (!isSafe && !e.stopped) items.add("Kill — stop and remove from Recents");
        items.add(isSafe ? "Take off the Safe list" : "Mark as Safe");
        if (!isSafe) items.add("Open the app");
        CjDialog.Item[] rows = new CjDialog.Item[items.size()];
        for (int i = 0; i < items.size(); i++) {
            final String picked = items.get(i);
            rows[i] = new CjDialog.Item(picked, picked.startsWith("Kill"),
                    () -> {
                        if (picked.startsWith("Kill")) {
                            onKillTapped(e);
                        } else if (picked.startsWith("Mark")) {
                            Set<String> safe = AppState.safe(this);
                            safe.add(e.pkg);
                            AppState.setSafe(this, safe);
                            Set<String> marked = AppState.marked(this);
                            marked.remove(e.pkg);
                            AppState.setMarked(this, marked);
                            renderAppList();
                        } else if (picked.startsWith("Take off")) {
                            Set<String> safe = AppState.safe(this);
                            safe.remove(e.pkg);
                            AppState.setSafe(this, safe);
                            renderAppList();
                        } else if (picked.startsWith("Open")) {
                            openApp(e.pkg);
                        }
                    });
        }
        CjDialog.showList(this, e.name, rows);
    }

    private void openApp(String pkg) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            toast("That app cannot be opened from here.");
            return;
        }
        AppState.forgetSlept(this, pkg);
        try {
            startActivity(launch);
        } catch (Exception e) {
            toast("That app could not be opened.");
        }
    }

    /** Packages the search currently shows, in list order. */
    private List<String> visiblePkgsInOrder() {
        List<String> out = new ArrayList<>();
        for (AppEntry e : apps) {
            if (!searchText.isEmpty()
                    && !e.name.toLowerCase().contains(searchText)
                    && !e.pkg.toLowerCase().contains(searchText)) {
                continue;
            }
            out.add(e.pkg);
        }
        return out;
    }

    private void onSelectAllTapped() {
        // Select all / Clear act on what the search shows, so
        // searching first can never mark (or unmark) apps the
        // user cannot see. Safe and hibernated apps are never
        // pulled in, as before.
        Set<String> marked = AppState.marked(this);
        Set<String> safe = AppState.safe(this);
        List<String> visible = visiblePkgsInOrder();
        boolean all = SleepLogic.allSelected(visible, marked, safe,
                stoppedPkgs(), getPackageName());
        for (String pkg : visible) {
            AppEntry e = byPkg.get(pkg);
            if (e == null || safe.contains(pkg) || e.stopped) continue;
            if (all) {
                marked.remove(pkg);
            } else {
                marked.add(pkg);
            }
        }
        AppState.setMarked(this, marked);
        renderAppList();
    }

    /** The schedule time picker in the modern dialog card
     *  (v0.17): hour/minute steppers and an AM/PM toggle,
     *  12-hour like the old system picker. Save applies the
     *  time exactly as the old picker did. */
    private void showScheduleTimePicker() {
        final int[] hour = {AppState.scheduleHour(this)};
        final int[] minute = {AppState.scheduleMinute(this)};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        final TextView display = text("", 30, R.attr.appInk, true);
        display.setGravity(Gravity.CENTER);
        box.addView(display);

        LinearLayout steppers = new LinearLayout(this);
        steppers.setOrientation(LinearLayout.HORIZONTAL);
        steppers.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stepLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        stepLp.topMargin = dp(12);
        steppers.setLayoutParams(stepLp);

        final TextView amPill = text("AM", 15, R.attr.appInk, true);
        final TextView pmPill = text("PM", 15, R.attr.appInk, true);
        final Runnable paint = () -> {
            int h12 = hour[0] % 12;
            if (h12 == 0) h12 = 12;
            display.setText(String.format("%d:%02d %s", h12, minute[0],
                    hour[0] < 12 ? "AM" : "PM"));
            boolean am = hour[0] < 12;
            amPill.setBackgroundResource(am
                    ? R.drawable.btn_primary : R.drawable.btn_soft);
            amPill.setTextColor(colorAttr(am
                    ? R.attr.appAccentInk : R.attr.appInk));
            pmPill.setBackgroundResource(am
                    ? R.drawable.btn_soft : R.drawable.btn_primary);
            pmPill.setTextColor(colorAttr(am
                    ? R.attr.appInk : R.attr.appAccentInk));
        };

        steppers.addView(stepperGroup("Hour",
                () -> { hour[0] = (hour[0] + 23) % 24; paint.run(); },
                () -> { hour[0] = (hour[0] + 1) % 24; paint.run(); }));
        View gap = new View(this);
        steppers.addView(gap, new LinearLayout.LayoutParams(dp(16), 1));
        steppers.addView(stepperGroup("Minute",
                () -> { minute[0] = (minute[0] + 59) % 60; paint.run(); },
                () -> { minute[0] = (minute[0] + 1) % 60; paint.run(); }));
        box.addView(steppers);

        LinearLayout ampm = new LinearLayout(this);
        ampm.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ampmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ampmLp.topMargin = dp(12);
        ampm.setLayoutParams(ampmLp);
        for (TextView pill : new TextView[]{amPill, pmPill}) {
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(14), dp(10), dp(14), dp(10));
            UiAnim.pressable(pill);
        }
        amPill.setOnClickListener(v -> {
            if (hour[0] >= 12) hour[0] -= 12;
            paint.run();
        });
        pmPill.setOnClickListener(v -> {
            if (hour[0] < 12) hour[0] += 12;
            paint.run();
        });
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ampm.addView(amPill, pillLp);
        LinearLayout.LayoutParams pillLp2 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pillLp2.leftMargin = dp(10);
        ampm.addView(pmPill, pillLp2);
        box.addView(ampm);

        paint.run();
        CjDialog.showPinned(this, "Schedule time", box,
                primary("Save", () -> {
                    AppState.setScheduleTime(this, hour[0], minute[0]);
                    ScheduleManager.sync(this);
                    refreshSettings();
                }),
                soft("Cancel"));
    }

    private LinearLayout stepperGroup(String label, Runnable minus,
                                      Runnable plus) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setGravity(Gravity.CENTER);
        TextView caption = text(label, 13, R.attr.appInkSoft, false);
        caption.setGravity(Gravity.CENTER);
        group.addView(caption);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(6);
        row.setLayoutParams(rowLp);
        row.addView(stepButton("\u2212", minus));
        View gap = new View(this);
        row.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
        row.addView(stepButton("+", plus));
        group.addView(row);
        return group;
    }

    private TextView stepButton(String label, Runnable onClick) {
        TextView b = text(label, 20, R.attr.appInk, true);
        b.setGravity(Gravity.CENTER);
        b.setBackgroundResource(R.drawable.btn_soft);
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        b.setOnClickListener(v -> onClick.run());
        UiAnim.pressable(b);
        return b;
    }

    // ==================================================================
    // Hibernate + Kill
    // ==================================================================

    private List<String> pendingTargets;

    private void onHibernateTapped() {
        if (hibernating) return;
        List<String> targets = SleepLogic.willSleep(allPkgsInOrder(),
                AppState.marked(this), AppState.safe(this), stoppedPkgs(),
                getPackageName());
        if (targets.isEmpty()) {
            toast("Mark at least one app first.");
            return;
        }
        if (!PrivAccess.isSetUp(this)) {
            showDismissible("One more step",
                    "Putting apps to sleep needs a way in: Root, "
                            + "Shizuku, or No root. Set one up first — it only "
                            + "takes a moment.",
                    primary("Choose a way in", () -> openAccess(false)),
                    soft("Not now"));
            return;
        }
        if (PrivAccess.MODE_NOROOT.equals(PrivAccess.mode(this))) {
            startNoRootFlow(targets, "hibernate");
            return;
        }
        if (!AppState.hibernateWarned(this)) {
            pendingTargets = targets;
            showDismissible("Before the first sleep",
                    "Apps you put to sleep stop completely. Their "
                            + "messages, alarms and updates pause until you open "
                            + "them again.\n\nSafe apps are never slept, and you "
                            + "can wake any app just by opening it.",
                    primary("Sleep them", () -> {
                        AppState.markHibernateWarned(this);
                        runHibernate(pendingTargets);
                        pendingTargets = null;
                    }),
                    soft("Cancel"));
            return;
        }
        runHibernate(targets);
    }

    private void runHibernate(final List<String> targets) {
        hibernating = true;
        btnHibernate.setEnabled(false);
        final Context app = getApplicationContext();
        final Map<String, String> names = new HashMap<>();
        for (String pkg : targets) {
            AppEntry e = byPkg.get(pkg);
            names.put(pkg, e != null ? e.name : pkg);
        }
        beginRunAnimation(targets, "Sleeping");
        runBg(() -> {
            List<HibernateEngine.Outcome> outcomes;
            String failure = null;
            try {
                PrivBackend backend = PrivAccess.backend(app);
                outcomes = HibernateEngine.hibernate(app, backend, targets,
                        new HibernateEngine.Progress() {
                            @Override
                            public void onStart(String pkg) {
                                ui.post(() -> onRunAppStart(pkg,
                                        names.get(pkg), "Sleeping"));
                            }

                            @Override
                            public void onDone(HibernateEngine.Outcome o) {
                                ui.post(() -> onRunAppDone(o));
                            }
                        });
            } catch (Exception e) {
                outcomes = null;
                failure = e.getMessage();
                PrivAccess.invalidate();
            }
            final List<HibernateEngine.Outcome> done = outcomes;
            final String failed = failure;
            ui.post(() -> {
                if (done == null) {
                    hibernating = false;
                    btnHibernate.setEnabled(true);
                    endRunChrome();
                    if (mascot != null) mascot.setMood(MiniMascotView.Mood.ERROR);
                    showDismissible("Sleeping did not start",
                            failed == null
                                    ? "The helper could not be reached." : failed,
                            primary("Choose a way in",
                                    () -> openAccess(false)),
                            soft("Close"));
                    renderAppList();
                    return;
                }
                // Slept apps leave the selection — they are
                // asleep now. Apps that could not be stopped
                // stay marked, ready to try again.
                Set<String> marked = AppState.marked(this);
                boolean changed = false;
                boolean allSlept = !done.isEmpty();
                for (HibernateEngine.Outcome o : done) {
                    if (o.slept) changed |= marked.remove(o.pkg);
                    else allSlept = false;
                }
                if (changed) AppState.setMarked(this, marked);
                finishRunAnimation(allSlept);
                if (AppState.haptics(this)) {
                    btnHibernate.performHapticFeedback(
                            HapticFeedbackConstants.CONFIRM);
                }
                btnHibernate.setText(HibernateEngine.summary(done, names));
                // Let the last check chip land before the list
                // rebuilds into its Hibernated group.
                ui.postDelayed(() -> {
                    hibernating = false;
                    btnHibernate.setEnabled(true);
                    endRunChrome();
                    renderAppList();
                    showDismissible("Done",
                            HibernateEngine.summary(done, names)
                                    + ".\n\nSlept apps wake when you open them.",
                            primary("OK", null));
                }, UiAnim.on() ? 900 : 120);
            });
        }, "ktaskzj-hibernate");
    }

    private void onKillTapped(final AppEntry e) {
        if (hibernating) return;
        if (AppState.safe(this).contains(e.pkg) || e.pkg.equals(getPackageName())) {
            toast(e.name + " is Safe — it is never slept.");
            renderAppList();
            return;
        }
        if (!PrivAccess.isSetUp(this)) {
            toast("Killing an app needs a way in first.");
            openAccess(false);
            return;
        }
        if (PrivAccess.MODE_NOROOT.equals(PrivAccess.mode(this))) {
            // No root mode can force-stop, but Recents is beyond
            // it — say so before, not after.
            showDismissible("Kill " + e.name + "?",
                    "In No root mode, Kill can only force-stop "
                            + e.name + " — taking an app out of Recents needs "
                            + "Root or Shizuku. It wakes when you open it again.",
                    destructive("Kill", () -> {
                        List<String> one = new ArrayList<>();
                        one.add(e.pkg);
                        startNoRootFlow(one, "kill");
                    }),
                    soft("Cancel"));
            return;
        }
        showDismissible("Kill " + e.name + "?",
                "This stops " + e.name + " completely and takes it out "
                        + "of your Recents screen. It wakes when you open it again.",
                destructive("Kill", () -> runKill(e)),
                soft("Cancel"));
    }

    private void runKill(final AppEntry e) {
        hibernating = true;
        final Context app = getApplicationContext();
        List<String> one = new ArrayList<>();
        one.add(e.pkg);
        beginRunAnimation(one, "Killing");
        runBg(() -> {
            HibernateEngine.Outcome outcome = null;
            String failure = null;
            try {
                PrivBackend backend = PrivAccess.backend(app);
                outcome = HibernateEngine.kill(app, backend, e.pkg,
                        new HibernateEngine.Progress() {
                            @Override
                            public void onStart(String pkg) {
                                ui.post(() -> onRunAppStart(pkg, e.name,
                                        "Killing"));
                            }

                            @Override
                            public void onDone(HibernateEngine.Outcome o) {
                                ui.post(() -> onRunAppDone(o));
                            }
                        });
            } catch (Exception ex) {
                failure = ex.getMessage();
                PrivAccess.invalidate();
            }
            final HibernateEngine.Outcome done = outcome;
            final String failed = failure;
            ui.post(() -> {
                if (done == null || !done.slept) {
                    hibernating = false;
                    endRunChrome();
                    if (mascot != null) mascot.setMood(MiniMascotView.Mood.ERROR);
                    toast(done == null
                            ? (failed == null
                                    ? "The helper could not be reached." : failed)
                            : e.name + " could not be stopped"
                                    + (done.note.isEmpty() ? "" : " — " + done.note));
                    renderAppList();
                    return;
                }
                // A killed app leaves the selection too.
                Set<String> marked = AppState.marked(this);
                if (marked.remove(e.pkg)) AppState.setMarked(this, marked);
                finishRunAnimation(true);
                ui.postDelayed(() -> {
                    hibernating = false;
                    endRunChrome();
                    toast(done.outOfRecents
                            ? e.name + " was killed and left Recents."
                            : e.name + " is asleep. Recents could not be cleared "
                                    + "on this phone.");
                    renderAppList();
                }, UiAnim.on() ? 800 : 120);
            });
        }, "ktaskzj-kill");
    }

    // ==================================================================
    // No root runs (driven by the accessibility helper)
    // ==================================================================

    /**
     * The gate before any No root run: the helper must be on,
     * and the warnings must have been accepted — the general
     * one (slept apps pause) and the No root one (the screen
     * flips through Settings pages by itself). Then the run
     * starts and the progress overlay watches it.
     */
    private void startNoRootFlow(final List<String> targets, final String type) {
        if (NoRootRun.isActive()) {
            toast("A sleep run is already going.");
            return;
        }
        if (!PrivAccess.accessibilityEnabled(this)) {
            showDismissible("Turn on the sleep helper",
                    "No root mode needs K-Task's accessibility "
                            + "helper: it is what taps Force stop on each app's "
                            + "settings page for you. Android only lets you turn "
                            + "it on yourself, in the system settings.",
                    primary("How to turn it on",
                            () -> showTutorial(TUT_NOROOT, null)),
                    soft("Not now"));
            return;
        }
        if (!AppState.hibernateWarned(this) || !AppState.noRootWarned(this)) {
            showDismissible("Before the first sleep",
                    "Apps you put to sleep stop completely. Their "
                            + "messages, alarms and updates pause until you open "
                            + "them again.\n\nSafe apps are never slept, and you "
                            + "can wake any app just by opening it.\n\n"
                            + "No root mode works by opening each app's Settings "
                            + "page and tapping Force stop for you. Your screen "
                            + "will flip through Settings pages while this works. "
                            + "Please don't touch your phone until it finishes.",
                    primary("Sleep them", () -> {
                        AppState.markHibernateWarned(this);
                        AppState.markNoRootWarned(this);
                        startNoRootRun(targets, type);
                    }),
                    soft("Cancel"));
            return;
        }
        startNoRootRun(targets, type);
    }

    private void startNoRootRun(List<String> targets, String type) {
        // Fresh filter at the moment of starting: Safe and
        // K-Task itself never enter a run.
        Set<String> safeNow = AppState.safe(this);
        List<String> fresh = new ArrayList<>();
        for (String pkg : targets) {
            if (!safeNow.contains(pkg) && !pkg.equals(getPackageName())) {
                fresh.add(pkg);
            }
        }
        if (fresh.isEmpty()) {
            toast("Nothing to sleep — those apps are Safe.");
            return;
        }
        targets = fresh;
        Map<String, String> names = new HashMap<>();
        for (String pkg : targets) {
            AppEntry e = byPkg.get(pkg);
            names.put(pkg, e != null ? e.name : pkg);
        }
        NoRootRun.begin(type, targets, names);
        buildProgressRows(targets);
        noRootFinishRendered = false;
        progressOverlayDismissed = false;
        showOverlay(overlayProgress);
        syncNoRootUi();
        if (!SleepAccessibilityService.kick()) {
            NoRootRun.finish();
            NoRootRun.markSummaryShown();
            hideOverlays();
            toast("The sleep helper is not answering. Turn it off and on "
                    + "again in Accessibility settings.");
        }
    }

    /** One row per app on the No root progress screen, in run
     *  order — the same Waiting / Sleeping… / Asleep language
     *  as the Apps tab rows. */
    private void buildProgressRows(List<String> targets) {
        progressRows.clear();
        if (progressListBox == null) return;
        progressListBox.removeAllViews();
        for (String pkg : targets) {
            AppEntry e = byPkg.get(pkg);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.card_bg);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = dp(8);
            row.setLayoutParams(rowLp);
            ImageView icon = new ImageView(this);
            if (e != null && e.icon != null) icon.setImageDrawable(e.icon);
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
            row.addView(icon);
            TextView name = text(e != null ? e.name : pkg, 15,
                    R.attr.appInk, false);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameLp.leftMargin = dp(12);
            name.setLayoutParams(nameLp);
            row.addView(name);
            TextView status = text("Waiting", 12, R.attr.appInkSoft, true);
            status.setBackgroundResource(R.drawable.chip_noneed);
            status.setPadding(dp(10), dp(5), dp(10), dp(5));
            row.addView(status);
            row.setAlpha(0.72f);
            progressListBox.addView(row);
            RowViews rv = new RowViews();
            rv.row = row;
            rv.icon = icon;
            rv.status = status;
            rv.shownState = "waiting";
            progressRows.put(pkg, rv);
        }
    }

    /** Moves the overlay rows to the run's real state. Called
     *  by the 400 ms poll; each row animates only when its
     *  state actually changes. */
    private void syncProgressRows() {
        if (progressRows.isEmpty()) return;
        Map<String, NoRootLogic.Result> settled = new HashMap<>();
        for (NoRootRun.Done d : NoRootRun.doneList()) {
            settled.put(d.pkg, d.result);
        }
        String current = NoRootRun.isActive() ? NoRootRun.currentPkg() : null;
        for (Map.Entry<String, RowViews> en : progressRows.entrySet()) {
            String pkg = en.getKey();
            RowViews rv = en.getValue();
            String state;
            if (settled.containsKey(pkg)) {
                state = NoRootLogic.isSuccess(settled.get(pkg))
                        ? "asleep" : "awake";
            } else if (pkg.equals(current)) {
                state = "working";
            } else {
                state = "waiting";
            }
            if (state.equals(rv.shownState)) continue;
            rv.shownState = state;
            if ("working".equals(state)) {
                UiAnim.dimTo(rv.row, 1f);
                setRowStatus(rv, "Sleeping…", R.drawable.pill_highlight,
                        R.attr.appAccent);
                if (rv.pulse != null) rv.pulse.cancel();
                rv.pulse = UiAnim.pulse(rv.icon);
            } else if ("asleep".equals(state)) {
                UiAnim.stopPulse(rv.icon, rv.pulse);
                rv.pulse = null;
                UiAnim.dimTo(rv.row, 1f);
                ColorMatrix grey = new ColorMatrix();
                grey.setSaturation(0f);
                rv.icon.setColorFilter(new ColorMatrixColorFilter(grey));
                UiAnim.dimTo(rv.icon, 0.45f);
                setRowStatus(rv, "✓ Asleep", R.drawable.chip_hibernated,
                        R.attr.appGood);
                UiAnim.popBadge(rv.status);
            } else if ("awake".equals(state)) {
                UiAnim.stopPulse(rv.icon, rv.pulse);
                rv.pulse = null;
                UiAnim.dimTo(rv.row, 1f);
                UiAnim.shake(rv.row);
                setRowStatus(rv, "Still awake", R.drawable.chip_recommended,
                        R.attr.appWarnInk);
            }
        }
    }

    /** Keeps the progress overlay honest while a run goes, and
     *  shows the summary once when it ends. Called by the poll
     *  and on resume — the run itself happens behind Settings
     *  pages, so this screen mostly catches up. */
    private void syncNoRootUi() {
        if (NoRootRun.isActive()) {
            boolean otherScreen = overlayIntro.getVisibility() == View.VISIBLE
                    || subScreen != SUB_NONE;
            if (!otherScreen && !progressOverlayDismissed
                    && overlayProgress.getVisibility() != View.VISIBLE) {
                showOverlay(overlayProgress);
            }
            if (overlayProgress.getVisibility() == View.VISIBLE) {
                tvProgressLine.setText(NoRootRun.progressLine());
                pbRunProgress.setMax(Math.max(1, NoRootRun.total()));
                pbRunProgress.setProgress(NoRootRun.doneCount(), UiAnim.on());
                syncProgressRows();
            }
            return;
        }
        if (NoRootRun.summaryPending()) {
            syncProgressRows();
            if (progressMascot != null) {
                progressMascot.setMood(NoRootRun.stoppedEarly()
                        ? MiniMascotView.Mood.IDLE
                        : MiniMascotView.Mood.DONE);
                if (!NoRootRun.stoppedEarly()) {
                    UiAnim.celebrate(progressMascot);
                }
            }
            if (overlayProgress.getVisibility() == View.VISIBLE) hideOverlays();
            if (!noRootFinishRendered) {
                noRootFinishRendered = true;
                renderAppList();
            }
            maybeShowNoRootSummary();
        } else if (overlayProgress.getVisibility() == View.VISIBLE) {
            hideOverlays();
        }
    }

    private void maybeShowNoRootSummary() {
        if (noRootSummaryDialog != null && noRootSummaryDialog.isShowing()) return;
        if (!activityStarted || isFinishing()) return;
        if (overlayIntro.getVisibility() == View.VISIBLE
                || subScreen != SUB_NONE) {
            return; // the poll will try again once these are gone
        }
        // Marked before it goes up, so nothing can show it twice.
        NoRootRun.markSummaryShown();
        Dialog dialog = showDismissible(
                NoRootRun.stoppedEarly() ? "Stopped" : "Done",
                NoRootRun.summary()
                        + ".\n\nSlept apps wake when you open them.",
                primary("OK", null));
        dialog.setOnDismissListener(d -> {
            if (noRootSummaryDialog == dialog) noRootSummaryDialog = null;
        });
        noRootSummaryDialog = dialog;
    }

    // ==================================================================
    // Access page
    // ==================================================================

    private void refreshAccessPage() {
        Boolean root = PrivAccess.rootKnown(this);
        String mode = PrivAccess.mode(this);
        if (PrivAccess.MODE_ROOT.equals(mode)) {
            tvRootStatus.setText("In use");
        } else if (root == null) {
            tvRootStatus.setText("Not checked yet");
        } else {
            tvRootStatus.setText(root ? "Available" : "Not found on this phone");
        }
        if (PrivAccess.MODE_NOROOT.equals(mode)) {
            tvNoRootStatus.setText("In use");
        } else {
            tvNoRootStatus.setText(PrivAccess.accessibilityEnabled(this)
                    ? "Ready" : "Needs the accessibility helper on");
        }
        PrivAccess.ShizukuStatus cached = PrivAccess.shizukuStatusCached();
        tvShizukuStatus.setText(shizukuStatusText(cached, mode));
        final Context app = getApplicationContext();
        runBg(() -> {
            PrivAccess.ShizukuStatus live = PrivAccess.shizukuStatus(app);
            ui.post(() -> tvShizukuStatus.setText(shizukuStatusText(live, PrivAccess.mode(this))));
        }, "ktaskzj-shizuku-status");
    }

    private String shizukuStatusText(PrivAccess.ShizukuStatus status, String mode) {
        if (PrivAccess.MODE_SHIZUKU.equals(mode)) return "In use";
        if (status == null) return "Checking…";
        switch (status) {
            case NOT_INSTALLED: return "Not installed";
            case NOT_RUNNING: return "Installed · not running";
            case NEEDS_PERMISSION: return "Needs permission";
            case READY: return "Available";
            default: return "";
        }
    }

    private void onUseNoRootTapped() {
        PrivAccess.setMode(this, PrivAccess.MODE_NOROOT);
        refreshAccessPage();
        refreshSettings();
        renderAppList();
        if (PrivAccess.accessibilityEnabled(this)) {
            toast("No root mode is ready.");
        } else {
            showTutorial(TUT_NOROOT, "No root mode is picked — one thing is left: "
                    + "turn on the sleep helper. The steps below do it.");
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception e) {
            toast("Accessibility settings could not be opened.");
        }
    }

    private void onUseRootTapped() {
        toast("Checking for root…");
        final Context app = getApplicationContext();
        runBg(() -> {
            boolean ok = PrivAccess.detectRoot(app);
            ui.post(() -> {
                if (ok) {
                    PrivAccess.setMode(this, PrivAccess.MODE_ROOT);
                    toast("Root is ready.");
                    refreshAccessPage();
                    refreshSettings();
                    renderAppList();
                } else {
                    showTutorial(TUT_ROOT, "Root was not found on this phone. If it is "
                            + "rooted, tap Try root now and allow the prompt.");
                }
            });
        }, "ktaskzj-detect-root");
    }

    private void onUseShizukuTapped() {
        final Context app = getApplicationContext();
        runBg(() -> {
            PrivAccess.ShizukuStatus status = PrivAccess.shizukuStatus(app);
            ui.post(() -> {
                switch (status) {
                    case READY:
                        PrivAccess.setMode(this, PrivAccess.MODE_SHIZUKU);
                        toast("Shizuku is ready.");
                        refreshAccessPage();
                        refreshSettings();
                        renderAppList();
                        break;
                    case NEEDS_PERMISSION:
                        try {
                            Shizuku.requestPermission(SHIZUKU_REQUEST_CODE);
                        } catch (Exception e) {
                            showTutorial(TUT_SHIZUKU, "Shizuku did not answer. Open the "
                                    + "Shizuku app, start it, then try again.");
                        }
                        break;
                    case NOT_RUNNING:
                        showTutorial(TUT_SHIZUKU, "Shizuku is installed, but it is not "
                                + "started yet. The steps below start it.");
                        break;
                    case NOT_INSTALLED:
                    default:
                        showTutorial(TUT_SHIZUKU, "Shizuku is not installed yet. Step 1 "
                                + "shows how to get it.");
                        break;
                }
            });
        }, "ktaskzj-shizuku-use");
    }

    // ==================================================================
    // Settings
    // ==================================================================

    private void refreshSettings() {
        String mode = PrivAccess.mode(this);
        tvAccessMode.setText("Way in: " + PrivAccess.modeName(mode));
        boolean auto = AppState.autoSleep(this);
        if (swAutoSleep.isChecked() != auto) {
            swAutoSleep.setChecked(auto);
        }
        if (PrivAccess.MODE_NOROOT.equals(mode)) {
            tvAutoSleepNote.setText("Auto-sleep cannot run in No root mode — "
                    + "sleeping apps that way needs the screen on and unlocked.");
        } else {
            tvAutoSleepNote.setText(!PrivAccess.isSetUp(this)
                    ? "Needs a way in set up first — until then, auto-sleep "
                            + "cannot run."
                    : "A small notification stays while this is on, so Android "
                            + "lets the guard keep listening.");
        }
        long lastAutoWhen = AppState.lastAutoSleepWhen(this);
        if (lastAutoWhen > 0) {
            tvLastAutoSleep.setVisibility(View.VISIBLE);
            tvLastAutoSleep.setText("Last auto-sleep: "
                    + Friendly.formatWhen(lastAutoWhen) + " · "
                    + AppState.lastAutoSleepResult(this));
        } else {
            tvLastAutoSleep.setVisibility(View.GONE);
        }
        int appearance = AppState.appearance(this);
        for (int i = 0; i < 3; i++) {
            boolean on = i == appearance;
            segLabels[i].setBackgroundResource(on ? R.drawable.seg_selected : 0);
            segLabels[i].setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
        }
        if (swHaptics != null && swHaptics.isChecked() != AppState.haptics(this)) {
            swHaptics.setChecked(AppState.haptics(this));
        }
        for (int i = 0; i < accentLabels.length; i++) {
            if (accentLabels[i] != null) {
                boolean on = i == AppState.accent(this);
                accentLabels[i].setTypeface(Typeface.DEFAULT,
                        on ? Typeface.BOLD : Typeface.NORMAL);
                accentLabels[i].setTextColor(colorAttr(
                        on ? R.attr.appAccent : R.attr.appInkSoft));
            }
        }
        if (swSchedule != null) {
            boolean sched = AppState.scheduleOn(this);
            if (swSchedule.isChecked() != sched) swSchedule.setChecked(sched);
            btnScheduleTime.setText("Time: " + FeatureLogic.formatTimeOfDay(
                    AppState.scheduleHour(this), AppState.scheduleMinute(this)));
            boolean exact = ScheduleManager.canExact(this);
            btnExactAlarm.setVisibility(sched && !exact ? View.VISIBLE : View.GONE);
            if (PrivAccess.MODE_NOROOT.equals(mode)) {
                tvScheduleNote.setText("Honest limit: unattended schedule runs need "
                        + "Root or Shizuku. In No root mode the scheduled time is "
                        + "recorded as not run, because that mode needs the screen "
                        + "on and unlocked.");
            } else if (!PrivAccess.isSetUp(this)) {
                tvScheduleNote.setText("Set up Root or Shizuku first \u2014 until then "
                        + "a scheduled run cannot sleep anything and will say so.");
            } else if (sched && !exact) {
                tvScheduleNote.setText("Android has not allowed exact timing, so the "
                        + "run may be delayed a little. Allow exact timing for "
                        + "on-the-minute runs.");
            } else {
                tvScheduleNote.setText(sched
                        ? "Runs daily, offline, even if K-Task is closed. "
                                + "Safe apps are always skipped."
                        : "Off. Turn it on to sleep marked apps daily.");
            }
            long lastSched = AppState.lastScheduleWhen(this);
            tvLastSchedule.setVisibility(lastSched > 0 ? View.VISIBLE : View.GONE);
            if (lastSched > 0) {
                tvLastSchedule.setText("Last scheduled / tile run: "
                        + Friendly.formatWhen(lastSched) + " \u00B7 "
                        + AppState.lastScheduleResult(this));
            }
        }
        if (crashCard != null) {
            crashCard.setVisibility(AppState.crashReport(this).isEmpty()
                    ? View.GONE : View.VISIBLE);
        }
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            tvAboutVersion.setText("Version " + info.versionName);
        } catch (Exception e) {
            tvAboutVersion.setText("");
        }
    }

    // ==================================================================
    // System settings intents
    // ==================================================================

    private void openUsageAccessSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (Exception e) {
            toast("Usage access settings could not be opened.");
        }
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            toast("Battery settings could not be opened.");
        }
    }

    private void requestIgnoreBatteryOptimizations() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            toast("K-Task already runs without battery limits.");
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            openBatterySettings();
        }
    }

    // ==================================================================
    // Updates (see UpdateChecker)
    // ==================================================================

    private void refreshUpdateCard() {
        if (updateDownloading) {
            updateCard.setVisibility(View.VISIBLE);
            return;
        }
        UpdateChecker.Entry e = UpdateChecker.pendingUpdate(this);
        updateEntry = e;
        if (e == null) {
            updateCard.setVisibility(View.GONE);
            return;
        }
        tvUpdateTitle.setText(updateCardTitle(e));
        boolean hasNews = e.whatsNew != null && !e.whatsNew.trim().isEmpty();
        tvUpdateWhatsNew.setVisibility(hasNews ? View.VISIBLE : View.GONE);
        if (hasNews) tvUpdateWhatsNew.setText(e.whatsNew);
        updateCard.setVisibility(View.VISIBLE);
    }

    private String updateCardTitle(UpdateChecker.Entry e) {
        if (e.versionName != null && !e.versionName.trim().isEmpty()) {
            return "Update found — K-Task v" + e.versionName;
        }
        return "Update found — a newer K-Task";
    }

    private void onUpdateInstallTapped() {
        final UpdateChecker.Entry e = updateEntry;
        if (e == null || updateDownloading) return;
        if (e.downloadUrl == null || e.downloadUrl.trim().isEmpty()) {
            if (!UpdateChecker.openHub(this)) {
                toast("Get the update from CJ Hub");
            }
            return;
        }
        updateDownloading = true;
        btnUpdateInstall.setEnabled(false);
        btnUpdateInstall.setText("Downloading…");
        btnUpdateSkip.setVisibility(View.GONE);
        pbUpdateDownload.setVisibility(View.VISIBLE);
        pbUpdateDownload.setIndeterminate(true);
        tvUpdateStatus.setVisibility(View.VISIBLE);
        tvUpdateStatus.setText("Downloading…");
        UpdateChecker.downloadAndInstall(this, e, new UpdateChecker.Progress() {
            @Override
            public void onProgress(long done, long total) {
                if (total > 0) {
                    int pct = (int) Math.min(100, done * 100 / total);
                    pbUpdateDownload.setIndeterminate(false);
                    pbUpdateDownload.setProgress(pct);
                    tvUpdateStatus.setText("Downloading… " + pct + "%  ("
                            + Friendly.formatBytes(done) + " of "
                            + Friendly.formatBytes(total) + ")");
                } else {
                    pbUpdateDownload.setIndeterminate(true);
                    tvUpdateStatus.setText("Downloading… " + Friendly.formatBytes(done));
                }
            }

            @Override
            public void onFailed(String message) {
                finishUpdateDownload();
                toast(message);
            }

            @Override
            public void onInstallLaunched() {
                finishUpdateDownload();
            }
        });
    }

    private void finishUpdateDownload() {
        updateDownloading = false;
        btnUpdateInstall.setEnabled(true);
        btnUpdateInstall.setText("Download and install");
        btnUpdateSkip.setVisibility(View.VISIBLE);
        pbUpdateDownload.setVisibility(View.GONE);
        tvUpdateStatus.setVisibility(View.GONE);
        refreshUpdateCard();
    }

    /** Pops the announcement up if a found update is waiting:
     *  at most once per version, and never over a running
     *  hibernate (then it waits for the next calm moment). */
    private boolean maybeShowUpdatePopup() {
        if (updateDialog != null && updateDialog.isShowing()) return true;
        UpdateChecker.Entry e = UpdateChecker.pendingUpdate(this);
        if (e == null) return false;
        if (UpdateChecker.popupShown(this, e.versionCode)) return false;
        if (!activityStarted || isFinishing()) return false;
        if (hibernating || NoRootRun.isActive()) return false;
        if (overlayIntro.getVisibility() == View.VISIBLE) return false;
        if (overlayProgress.getVisibility() == View.VISIBLE) return false;
        if (subScreen != SUB_NONE) return false;
        showUpdatePopup(e);
        return true;
    }

    private void showUpdatePopup(final UpdateChecker.Entry e) {
        // Marked before it goes up, so nothing can show it twice.
        UpdateChecker.markPopupShown(this, e.versionCode);
        updateEntry = e;

        View content = getLayoutInflater().inflate(R.layout.dialog_update, null);
        boolean hasNews = e.whatsNew != null && !e.whatsNew.trim().isEmpty();
        content.findViewById(R.id.tvPopupWhatsNewLabel).setVisibility(
                hasNews ? View.VISIBLE : View.GONE);
        TextView whats = content.findViewById(R.id.tvPopupWhatsNew);
        whats.setVisibility(hasNews ? View.VISIBLE : View.GONE);
        if (hasNews) whats.setText(e.whatsNew);
        scrollPopupWhatsNew(content, whats);

        String title = e.versionName != null && !e.versionName.trim().isEmpty()
                ? "K-Task v" + e.versionName
                : "K-Task update";
        CjDialog.Handle handle = CjDialog.showPinned(this,
                "Update found — " + title, content,
                primary("Update now",
                        () -> onPopupUpdateNow(e, updateHandle, content))
                        .keepOpen(),
                soft("Later"));
        updateHandle = handle;
        Dialog dialog = handle.dialog;
        dialog.setOnDismissListener(d -> {
            if (updateDialog == dialog) updateDialog = null;
            if (updateHandle == handle) updateHandle = null;
            if (updateDownloading) {
                toast("Download continues in the background.");
            }
        });
        updateDialog = dialog;
    }

    private void onPopupUpdateNow(final UpdateChecker.Entry e,
                                  final CjDialog.Handle handle,
                                  final View content) {
        if (updateDownloading) return;
        if (handle == null) return;
        if (e.downloadUrl == null || e.downloadUrl.trim().isEmpty()) {
            handle.dialog.dismiss();
            if (!UpdateChecker.openHub(this)) {
                toast("Get the update from CJ Hub");
            }
            return;
        }
        updateDownloading = true;
        handle.setButtonEnabled(0, false);
        handle.setButtonText(0, "Downloading…");
        handle.setButtonEnabled(1, false);
        // Back still dismisses the popup (v0.14): the
        // download keeps going and the installer opens
        // when it lands, popup or no popup.
        final ProgressBar bar = content.findViewById(R.id.pbPopupDownload);
        final TextView status = content.findViewById(R.id.tvPopupStatus);
        bar.setVisibility(View.VISIBLE);
        bar.setIndeterminate(true);
        status.setVisibility(View.VISIBLE);
        status.setText("Downloading…");
        refreshUpdateCard();
        UpdateChecker.downloadAndInstall(this, e, new UpdateChecker.Progress() {
            @Override
            public void onProgress(long done, long total) {
                if (total > 0) {
                    int pct = (int) Math.min(100, done * 100 / total);
                    bar.setIndeterminate(false);
                    bar.setProgress(pct);
                    status.setText("Downloading… " + pct + "%  ("
                            + Friendly.formatBytes(done) + " of "
                            + Friendly.formatBytes(total) + ")");
                } else {
                    bar.setIndeterminate(true);
                    status.setText("Downloading… " + Friendly.formatBytes(done));
                }
            }

            @Override
            public void onFailed(String message) {
                finishUpdateDownload();
                bar.setVisibility(View.GONE);
                status.setVisibility(View.VISIBLE);
                status.setText(message);
                handle.setButtonEnabled(0, true);
                handle.setButtonText(0, "Update now");
                handle.setButtonEnabled(1, true);
            }

            @Override
            public void onInstallLaunched() {
                finishUpdateDownload();
                try { handle.dialog.dismiss(); } catch (Exception ignored) { }
            }
        });
    }

    /** Settings → "Check for updates": a check right now, the
     *  daily limit aside. */
    private void onCheckUpdatesTapped() {
        btnCheckUpdates.setEnabled(false);
        btnCheckUpdates.setText("Checking…");
        tvCheckUpdatesStatus.setText("");
        UpdateChecker.checkNow(this, result -> {
            btnCheckUpdates.setEnabled(true);
            btnCheckUpdates.setText("Check for updates");
            if (result == UpdateChecker.RESULT_FOUND) {
                refreshUpdateCard();
                if (!maybeShowUpdatePopup()) {
                    UpdateChecker.Entry e = UpdateChecker.pendingUpdate(this);
                    if (e != null) toast(updateCardTitle(e));
                }
                tvCheckUpdatesStatus.setText("");
            } else if (result == UpdateChecker.RESULT_UP_TO_DATE) {
                refreshUpdateCard();
                tvCheckUpdatesStatus.setText("You have the latest version.");
            } else {
                tvCheckUpdatesStatus.setText(
                        "Could not check \u2014 you may be offline. K-Task keeps "
                                + "working offline; try again when you are online.");
            }
        });
    }

    // ==================================================================
    // What's new after an update + crash report (local only)
    // ==================================================================

    private void maybeShowWhatsNew() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            int code = info.versionCode;
            if (!AppState.introSeen(this)) {
                AppState.setLastSeenVersionCode(this, code);
                return;
            }
            if (!FeatureLogic.shouldShowWhatsNew(
                    AppState.lastSeenVersionCode(this), code, true)) {
                AppState.setLastSeenVersionCode(this, code);
                return;
            }
            Dialog whatsNew = showDismissible(
                    "What's new in " + info.versionName,
                    FeatureLogic.WHATS_NEW_0_17,
                    primary("Nice", null));
            whatsNew.setOnDismissListener(d ->
                    AppState.setLastSeenVersionCode(this, code));
        } catch (Exception ignored) {}
    }

    private void copyCrashReport() {
        String report = AppState.crashReport(this);
        if (report.isEmpty()) { toast("No crash report saved."); return; }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("K-Task crash report", report));
            toast("Crash report copied.");
        }
    }

    private void shareCrashReport() {
        String report = AppState.crashReport(this);
        if (report.isEmpty()) { toast("No crash report saved."); return; }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_SUBJECT, "K-Task crash report");
        share.putExtra(Intent.EXTRA_TEXT, report);
        try {
            startActivity(Intent.createChooser(share, "Share crash report"));
        } catch (Exception e) {
            toast("No app could share the report. Copy it instead.");
        }
    }
}
