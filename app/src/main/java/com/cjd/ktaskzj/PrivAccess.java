package com.cjd.ktaskzj;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.view.accessibility.AccessibilityManager;

import java.io.IOException;
import java.util.List;

import rikka.shizuku.Shizuku;

/**
 * Keeps track of HOW K-Task ZJ puts apps to sleep, and — for
 * the two shell modes — hands out the matching {@link PrivBackend}.
 *
 * The user picks one mode on the access screen; it is remembered:
 *
 *   - MODE_ROOT    — the root helper (RootBackend).
 *   - MODE_SHIZUKU — the Shizuku helper (ShizukuBackend).
 *   - MODE_NOROOT  — no shell at all: the accessibility helper
 *     opens each app's settings page and taps Force stop, one
 *     app at a time (see SleepAccessibilityService). It has no
 *     PrivBackend; {@link #backend} refuses it.
 *
 * Force-stopping other apps directly is something Android only
 * allows to the system, to root, and to the shell identity
 * Shizuku lends — that is why the third mode goes through the
 * settings pages instead. Until a mode is picked and working,
 * the app can show its lists but cannot put anything to sleep —
 * and it says so plainly instead of pretending.
 *
 * Backends hold live helpers (a root process, a service binding),
 * so they are cached here and shared between the screens and the
 * auto-sleep service, and dropped whenever one breaks.
 *
 * Android-only.
 */
public final class PrivAccess {

    public static final String MODE_NONE = "none";
    public static final String MODE_ROOT = "root";
    public static final String MODE_SHIZUKU = "shizuku";
    public static final String MODE_NOROOT = "noroot";

    private static final String KEY_MODE = "access_mode";
    private static final String KEY_ROOT_OK = "root_available";
    private static final String KEY_ROOT_AT = "root_checked_at";

    /** Shizuku states, in the words the access screen uses. */
    public enum ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NEEDS_PERMISSION, READY }

    private static PrivBackend cached;
    private static String cachedMode;

    private PrivAccess() {
    }

    // ------------------------------------------------------------------
    // The remembered choice
    // ------------------------------------------------------------------

    public static String mode(Context ctx) {
        SharedPreferences p = AppState.prefs(ctx);
        return p.getString(KEY_MODE, MODE_NONE);
    }

    public static void setMode(Context ctx, String mode) {
        AppState.prefs(ctx).edit().putString(KEY_MODE, mode).apply();
        if (!mode.equals(cachedMode)) invalidate();
    }

    /** Root and Shizuku: the modes with a shell helper. */
    public static boolean isPrivileged(String kind) {
        return MODE_ROOT.equals(kind) || MODE_SHIZUKU.equals(kind);
    }

    /** True when any of the three ways in has been picked.
     *  Whether it still works is proven per mode: {@link #backend}
     *  connecting, or {@link #accessibilityEnabled} for No root. */
    public static boolean isSetUp(Context ctx) {
        String m = mode(ctx);
        return isPrivileged(m) || MODE_NOROOT.equals(m);
    }

    /** Plain-English name of a mode, for the screens. */
    public static String modeName(String mode) {
        if (MODE_ROOT.equals(mode)) return "Root";
        if (MODE_SHIZUKU.equals(mode)) return "Shizuku";
        if (MODE_NOROOT.equals(mode)) return "No root";
        return "Not set up";
    }

    // ------------------------------------------------------------------
    // Backends
    // ------------------------------------------------------------------

    /**
     * The connected backend for the picked mode, connecting on
     * first use. Blocking — call off the main thread. Throws with
     * a plain-English message when the helper cannot be reached.
     */
    public static synchronized PrivBackend backend(Context ctx) throws IOException {
        String mode = mode(ctx);
        if (MODE_NOROOT.equals(mode)) {
            throw new IOException("No root mode has no shell helper — it "
                    + "sleeps apps through their settings pages instead.");
        }
        if (!isPrivileged(mode)) {
            throw new IOException("No way in is set up yet. Open the access "
                    + "screen and pick Root, Shizuku or No root first.");
        }
        if (cached != null && mode.equals(cachedMode)) return cached;
        invalidate();
        PrivBackend backend;
        if (MODE_ROOT.equals(mode)) {
            backend = new RootBackend(ctx.getApplicationInfo().sourceDir);
        } else {
            backend = new ShizukuBackend(ctx);
        }
        // Prove the helper is alive before anyone depends on it.
        backend.ping();
        cached = backend;
        cachedMode = mode;
        return backend;
    }

    /** Drops the cached backend and its helper, if any. */
    public static synchronized void invalidate() {
        if (cached != null) {
            try { cached.close(); } catch (Exception ignored) { }
            cached = null;
            cachedMode = null;
        }
    }

    // ------------------------------------------------------------------
    // Root status
    // ------------------------------------------------------------------

    /** The last detection result, or null when never checked. */
    public static Boolean rootKnown(Context ctx) {
        SharedPreferences p = AppState.prefs(ctx);
        if (!p.contains(KEY_ROOT_OK)) return null;
        return p.getBoolean(KEY_ROOT_OK, false);
    }

    /**
     * Runs the real root check (may pop the root app's Allow
     * prompt) and remembers the answer. Blocking — call off the
     * main thread.
     */
    public static boolean detectRoot(Context ctx) {
        boolean ok = RootBackend.detectRoot();
        AppState.prefs(ctx).edit()
                .putBoolean(KEY_ROOT_OK, ok)
                .putLong(KEY_ROOT_AT, System.currentTimeMillis()).apply();
        if (!ok && MODE_ROOT.equals(mode(ctx))) {
            // A root that went away must not keep a dead backend.
            invalidate();
        }
        return ok;
    }

    // ------------------------------------------------------------------
    // Shizuku status
    // ------------------------------------------------------------------

    public static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";

    public static boolean shizukuInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    // The last computed status. shizukuStatus() talks to the
    // package manager and to Shizuku's process over the binder —
    // far too heavy for the UI thread on every resume — so the
    // screens show this memory copy at once and re-check behind
    // the scenes.
    private static volatile ShizukuStatus cachedStatus;

    /** The last known Shizuku status, or null when never checked.
     *  Never touches the binder — safe on the UI thread. */
    public static ShizukuStatus shizukuStatusCached() {
        return cachedStatus;
    }

    /** The live status. Blocking — call off the main thread. */
    public static ShizukuStatus shizukuStatus(Context ctx) {
        ShizukuStatus s = computeShizukuStatus(ctx);
        cachedStatus = s;
        return s;
    }

    private static ShizukuStatus computeShizukuStatus(Context ctx) {
        if (!shizukuInstalled(ctx)) return ShizukuStatus.NOT_INSTALLED;
        try {
            if (!Shizuku.pingBinder()) return ShizukuStatus.NOT_RUNNING;
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                return ShizukuStatus.NEEDS_PERMISSION;
            }
            return ShizukuStatus.READY;
        } catch (Exception e) {
            return ShizukuStatus.NOT_RUNNING;
        }
    }

    // ------------------------------------------------------------------
    // No root status
    // ------------------------------------------------------------------

    /**
     * True when the user has turned on K-Task ZJ's accessibility
     * helper in the system settings — the whole of No root mode's
     * setup. Reads the system's own list of enabled accessibility
     * services; cheap enough for the UI thread.
     */
    public static boolean accessibilityEnabled(Context ctx) {
        try {
            AccessibilityManager am = (AccessibilityManager)
                    ctx.getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (am == null) return false;
            List<AccessibilityServiceInfo> enabled =
                    am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            String prefix = ctx.getPackageName() + "/";
            for (AccessibilityServiceInfo info : enabled) {
                String id = info.getId();
                if (id != null && id.startsWith(prefix)) return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
