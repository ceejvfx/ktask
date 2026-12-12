# K-Task by CJVFX

Carl's own app hibernator, in the CJVFX family style: pick the
apps, tap **Hibernate**, and they stop completely — no background
work, no battery drain — until you open them again. Original
code and design (the idea is the classic one Greenify made
popular; nothing of Greenify's look, text or code is used).

- Package: `com.cjd.ktaskzj`
- Version: 0.16 (versionCode 16)
- Android 8.0+ (minSdk 26, targetSdk 34)
- Signed with its OWN key — see `signing/keystore-info.txt`.
  K-Task, Hatch by CJVFX, Pack by CJVFX and CJ Hub all have
  different packages AND different signatures, so they install
  side by side and update independently.

## What's new in 0.16

- **Report a problem**: Settings -> Help opens an in-app
  feedback form (bug / suggestion / question / other) with an
  optional screenshot you pick, the exact app/version and
  phone lines shown before sending, and an offline draft that
  stays on the phone. Sending hands the report to your own
  email app (addressed to the developer) or share sheet to
  review first; copy is the fallback. Nothing is uploaded or
  sent from inside K-Task.

## What's new in 0.15

- **Dialogs always fit**: What's new, results and the update
  card scroll their text inside the card (capped at about
  58% of the screen), so the title and buttons always stay
  on screen. Back or a tap outside closes them.

## What's new in 0.14

- **Back stays in the app**: the phone Back button closes
  sub-screens to their parent, clears a search, returns
  Settings to Apps, and never stops or abandons a running
  hibernate. Only at the start does Back exit, on a second
  press ("Press Back again to exit").

## What's new in 0.13

- **Less scrolling**: compact header/mascot and app rows, Safe
  list and secondary Settings sections (Auto-sleep, Battery,
  Appearance, Offline, About) start collapsed behind tappable
  headings, sticky Hibernate bar above the tabs.
- **Help in one place**: one Help button on Apps and in
  Settings opens the full guide; main screens keep only a
  tiny hint, no instruction blocks.
- Works offline — online only helps the update check.

## What's new in 0.12

- **Clearer start**: the Apps tab always shows one next step —
  choose a way in, select the recommended apps in one tap, or
  Hibernate what you picked. Settings now starts with Help,
  then Way in; Appearance moved down.
- **Simple guide**: plain-English "How K-Task works" (first-run,
  Settings → Help, and empty states link to it). Mode cards are
  ordered No root (best for most phones), Shizuku, Root, each
  saying what you need. Consistent labels ("Choose a way in",
  "Select shown").
- **Empty states with a next action**: no search match offers
  Clear search, no apps offers Refresh, empty Safe offers the
  guide — no dead ends.
- **Calmer animation**: the sleep/kill row animation stays
  (pulse, grey-out, Asleep check) with gentler motion.
- Works offline — online only helps the update check.

## What's new in 0.11

- **Sleep-run animation**: while apps are being hibernated or
  killed, each row shows its real state — Waiting, a pulsing
  icon with "Sleeping…" while that app's force-stop is issued
  and verified, then the icon greys out with an "✓ Asleep"
  check that pops in. An app that could not be stopped shakes
  and reads "Still awake". The Hibernate bar counts honestly
  ("Sleeping 3 of 9 — Facebook") with a progress bar that fills
  one verified result at a time — no fake timers. No root mode
  shows the same per-app list on its progress screen. Reduced
  motion (system animator scale off) turns the motion off and
  keeps the labels.

## What's new in 0.10

- **Appearance**: System / Light / Dark (System follows the phone),
  five accent colours (Blue, Violet, Green, Orange, Pink), a
  haptic-feedback toggle, and smoother staggered list animations
  (reduced-motion still respected).
- **What's new after an update**: shown once on the first open
  after upgrading, never on first install.
- **Crash report**: if K-Task crashes, the report is saved on the
  phone only; Settings → About offers Copy / Share / Delete.
  Nothing is ever sent automatically.
- **Scheduled hibernate**: marked apps sleep once a day at a
  picked time. Safe apps are always skipped. Unattended runs
  need Root or Shizuku — No root mode is recorded honestly as
  not run (it needs the screen on and unlocked). Exact timing
  is used when Android allows it, otherwise the run may be
  delayed and Settings says so with a button to allow exact.
- **Quick Settings tile** ("Hibernate marked"): Root/Shizuku
  run straight from the tile; No root opens K-Task instead.
  Safe apps are skipped either way.
- **Honest battery estimates**: with usage access, rows show
  "Used about X in 7 days (estimate)" from foreground time.
  No per-app battery percentage is shown — Android does not
  give one, and K-Task does not invent numbers.
- **Offline first — works offline, online just makes it
  better**: hibernating, Safe lists, schedules, the tile and
  all settings need no connection. Online only helps the
  once-a-day update check and a user-chosen update download;
  offline that check is skipped silently, and the last update
  found is remembered on-device (cache-first).

## What's new in 0.9

Audit-and-fix release. No new features; the safety rules got
harder to break:

- **Safe is enforced at every layer**, not just where a list is
  built: the engine, Kill, and each No root app's turn all
  re-check the Safe list and K-Task itself before touching
  anything.
- **No root mode only taps a verified settings page** (a known
  Settings package, or a page carrying the app's own name) and
  only confirms in a Settings window — a stray "Force stop" or
  "OK" in another app is never tapped, and Back is only pressed
  out of a verified page.
- **Kill's Recents match is exact-package**: a look-alike
  package (com.example.app2) can no longer be cleared for
  com.example.app. A pidof that cannot answer no longer reads
  as "asleep".
- **Search can no longer mislead**: the Hibernate bar always
  counts every marked app it will really sleep, and Select
  all / Clear act only on the apps the search shows.
- **Auto-sleep survives**: the guard restarts after a reboot
  and whenever the app opens, names its foreground-service
  type for Android 14, and asks for notification permission
  when switched on.
- **Update check is fault-isolated**: a broken catalogue home
  falls back to the other, only https downloads are stored,
  downloads are single-flight and size-capped, and no update
  failure can crash a screen or pop over a running sleep.
- **A silent Root/Shizuku helper fails in bounded time**
  (watchdog) instead of hanging the screen.

0.8 was the K-Task by CJVFX rename with the mini-mascot icon;
0.6 brought the family mini mascot in.

## The two tabs

- **Apps** — every installed user app (system apps and K-Task
  itself are never listed) with its real icon, a state label
  (see "The labels" below), and — when a Root or Shizuku helper
  provides the reading — how much memory it is using. The apps
  are grouped under small caps headers in label order:
  **Recommended to hibernate**, **No need to hibernate**,
  **Hibernated**. A switch marks an app to sleep. **Select all**
  (top right) marks everything selectable the search currently
  shows at once — Recommended and No need apps, never Safe or
  Hibernated ones — and turns into **Clear** when all shown are
  marked. Search filters the list.
  The header card counts the Recommended apps ("N apps
  recommended to hibernate"); with no label signal it counts
  the hibernated ones instead. The mini mascot naps — nightcap,
  floating Z marks — when nothing is marked, nothing is
  recommended, and something is already asleep. The floating
  **Hibernate** bar only appears while at least one app is
  marked: it slides up when the first app is marked and slides
  away when the selection empties. A slept app's mark is
  cleared by the run that slept it, so the count — and the
  bar — come down as runs finish; apps that could not be
  stopped stay marked, ready to try again.
- **Settings** — Appearance (System / Light / Dark, accent colour, haptics), the way
  in (Root, Shizuku or No root) with all three setup guides,
  auto-sleep (with a one-line "Last auto-sleep" under the
  switch: when the last screen-off attempt ran and how it
  ended), battery settings, and About with the version, the
  update check, and the credit: Made by Carl Justine Dagohoy /
  CJVFX.

The Access setup and the guides are pages in the same column
as the tabs, not full-screen overlays: the tab bar stays
visible and tappable while they are open, the parent tab keeps
its highlight, and each carries a "‹ Back" row at the top.
(Before v0.3 they were overlays, and the floating bars'
elevation drew them above the overlay — its Back button
showed ghosted through the tab bar and the bar stole taps
meant for the page. The two true overlays that remain — the
first-run screen and the No root progress — now sit above
the bars' elevation and are clickable, so they really cover
the screen.)

## The labels

Like Greenify, every app carries a small chip saying where it
stands — amber **Recommended**, grey **No need**, green
**Hibernated** with a drawn moon — and the list is grouped
under those names. The labels come only from facts the phone
itself reports, through the pure `AppClassifier`:

- **Hibernated** — the system's stopped flag
  (`ApplicationInfo.FLAG_STOPPED`) is set: the app was
  force-stopped and has not been opened since. True on every
  phone — no permission, no helper. Hibernated apps show no
  switch (they are already asleep), are skipped by Select all
  and by hibernate runs, and wake — losing the label — the
  moment the user opens them again.
- **Recommended / No need** — from the best signal the phone
  offers, in this order:
  1. **A Root or Shizuku helper is ready:** one `dumpsys
     meminfo` through the helper (parsed by the pure
     `MemInfo`) says which apps are running and each one's
     total PSS — its own process plus its sub-processes.
     Running -> Recommended, sorted biggest memory first, and
     the row shows the reading ("Using 182 MB memory"); not
     running -> No need, and the row says "Not running".
  2. **Otherwise, when the user allowed usage access:** the
     app was used within the last 3 days -> Recommended; not
     used in 3+ days, or never -> No need. The usage stats
     drive the label and nothing else — their hours are never
     shown anywhere in the app.
  3. **Neither:** non-stopped apps carry no chip and sit in
     one plain group, and a card on the Apps tab offers both
     ways to switch the labels on. No label is ever guessed.

Memory figures are shown **only** when a Root or Shizuku
helper provides them — real readings from the system, never
estimates, and never on a No root phone. No root mode is not
a lesser mode for this: it hibernates exactly the same, and
with usage access its labels work the same; it simply has no
way to read another app's memory, and the app does not
pretend otherwise.

All of it is computed once per load, on a background thread,
and cached on the rows until the next reload — the list never
re-reads the system while it scrolls or while the screen
comes back.

## Hibernate and Kill

- **Hibernate** = `am force-stop <pkg>` through the helper.
  Android stops the app and all its background work. Every app
  is verified afterwards (`pidof` must come back empty), and the
  result is reported exactly: "Slept 8 of 9 — 1 could not be
  stopped: …". The Hibernate button lives in the floating bar
  on the Apps tab, counts the marked apps, and is only on
  screen while something is marked.
- **Kill** (long-press an app) = hibernate **plus** removing the
  app from the Recents screen. Recents removal has no single
  command that works on every Android version, so it is
  best-effort: task ids are read from `dumpsys activity recents`,
  the known remove commands (`am stack remove`,
  `cmd activity stack remove`, `cmd activity remove-task`) are
  tried, and Recents is read again to check. The result says
  plainly if this phone could not clear Recents.
- Before the **first** hibernate, a plain confirmation warns
  what sleeping means: a slept app's messages, alarms and
  updates pause until it is opened again. A first No root run
  adds its own warning: the screen will flip through Settings
  pages by itself — do not touch the phone until it finishes.
- **Kill in No root mode** is force-stop only, and says so
  before it starts: taking an app out of Recents needs Root or
  Shizuku.

## Safe apps

Safe apps are never hibernated, are skipped by Select all, and
show "Safe — never slept". They keep their own **Safe** section
at the bottom of the Apps tab whatever their label state would
be — Safe is the user's own marking, kept apart from the
system-reported labels on purpose. Long-press any app to mark
or unmark it. On first run, sensible defaults start out Safe: the current
launcher, the default texting app, and the clock/alarm apps the
phone offers — so nobody sleeps through an alarm by accident.
K-Task itself can never be slept.

## The way in (Root, Shizuku or No root)

The access screen offers the three ways in as equals, each
with its live status ("In use", "Available · Ready",
"Needs the accessibility helper on"…). The Hibernate and Kill
actions use whichever way is picked.

### Root and Shizuku (the shell ways)

Force-stopping other apps directly is something Android
reserves for the system, root, and the shell identity. For
these two ways K-Task uses the same backend pattern as
Pack by CJVFX:

- A tiny wire protocol (`ShellProtocol`) runs shell lines in a
  helper process and reports exit code + output. The helper
  refuses any command containing characters a package name can
  never contain, and the app validates package names before
  building a command from them.
- **RootBackend** starts the helper (`ShellServer`) through
  `su` + `app_process`, running this app's own code as root.
- **ShizukuBackend** binds the same server as a Shizuku user
  service (official Shizuku API 13.1.5 — the one third-party
  dependency; the Shizuku app itself is installed by the user,
  never bundled) inside Shizuku's shell process.
- The access screen carries both setup guides (Shizuku step
  by step, root explained).

### No root (the settings-page way)

The way Greenify's non-root mode works: no shell, no direct
force-stop. Instead, an accessibility helper
(`SleepAccessibilityService`) does what the user would do by
hand, one app at a time:

1. Open the app's own settings page (App info).
2. Find its **Force stop** button and tap it. Matching is by
   the button's text or content description, case-insensitively
   ("Force stop", "FORCE STOP", "Force Stop") — never by
   screen coordinates. A button that is already greyed out
   means the app was not running: it counts as already asleep
   and is skipped.
3. Tap the confirmation ("OK", "Force stop" or "Stop",
   depending on the phone). A few phones ask nothing — there
   the tap itself greys the button out, which is taken as the
   proof it worked.
4. Go back, and on to the next app.

The decisions live in the pure `NoRootLogic` (label matching,
the per-app state machine, the run queue); the service only
looks at the screen and taps. The user turns the helper on
themselves in the system's Accessibility settings — the app
explains why, checks whether it is on, and links a guide.
During a run, a progress screen ("Putting apps to sleep 3 of
9 — Facebook") and a persistent notification both show where
it got to, and both carry a **Stop** button: the app on
screen finishes its trip, and the run ends before the next
app starts. Each app's result goes into the run's end-of-run
summary, with honest failures ("Could not open the settings
page — skipped") when a page never appears or its button
cannot be found.

**Without one of the three ways in there is no hibernation**
— the app says so plainly and offers the setup screen; it
never fakes a result.

## Auto-sleep

Settings → "Sleep when the screen turns off" (default OFF)
starts a small foreground service (`SleepGuardService`) that
listens for the screen going off and hibernates the marked apps
through the same engine. Every attempt is remembered as one
line — Settings shows it under the switch as "Last auto-sleep:
Today · 9:41 PM · Slept 3 of 4 apps" — whether it slept the
apps or could not run, so the guard never fails silently. A
battery-optimization allow is offered on the first-run screen
and in Settings, so the phone does not put the guard itself to
sleep.

Auto-sleep **cannot run in No root mode**: the settings-page
trip needs the screen on and unlocked, the exact opposite of
the moment the screen turns off. With No root picked, each
screen-off attempt is remembered as "Auto-sleep needs Root or
Shizuku", and the Settings screen says the same next to the
switch.

## Usage access

Optional and asked for, never taken: it powers the
Recommended / No need labels on phones without a Root or
Shizuku helper, from each app's last-used time (used within
the last 3 days counts as active). Since v0.10 it also
powers the honest row estimate ("Used about X in 7 days
(estimate)", from foreground time). Battery percentages per
app are **not** shown — Android does not give them to apps,
and K-Task does not make numbers up.

## Updates

The family's shared system (ported from Hatch/Pack v0.3): once
a day at most, and only while online, the app reads the shared
catalogue at
`https://raw.githubusercontent.com/ceejvfx/ceejvfx-apps/main/catalogue.json`
and compares its own entry against the installed copy. A newer
version becomes a card on the Apps tab and one announcement
popup per version ("Update found", What's new, Update now /
Later); **Skip for now** silences that one version for good.
Downloads are checked against the catalogue's SHA-256 before
the system installer ever sees them. Settings → About has a
manual **Check for updates**.

K-Task by CJVFX is listed in the shared CJVFX catalogue, so a newer
release there is offered in the app on its own.

## Honest limits

- No way in at all (no Root, no Shizuku, accessibility helper
  off) → no hibernation. There is no way around this in
  Android, and the app does not pretend otherwise.
- No root mode is a screen-watching automation, with all that
  implies: it is slower than the shell ways (a second or two
  per app), it needs the screen on and unlocked, and a phone
  whose Settings pages look very unusual can defeat the button
  search — the run then reports that app as skipped instead of
  guessing. Touching the phone mid-run can also lead it
  astray; the warning says not to.
- No root mode cannot clear Recents (Kill is force-stop only
  there) and cannot auto-sleep on screen-off.
- A force-stopped app stays asleep until it is opened again —
  that is the point, but it also means its alarms, messages and
  notifications wait. Use the Safe list for anything time-critical.
- Recents removal (Kill) depends on the phone's Android version;
  where no remove command is answered, Kill is a hibernate and
  the result says so.
- The labels and memory readings are the system's own
  numbers, refreshed when the list reloads — not a live meter.
- The labels are only as live as the last list reload: an app
  opened or stopped since then changes its label on the next
  reload, not mid-scroll. On the helper path, an app whose
  processes run under a custom process name (not its package
  name) can be missed by the memory reading and read as not
  running; on the usage path, "active" means used within the
  last 3 days — an app that runs only in the background and is
  never opened can read No need there. The helper path, when
  available, is always the one believed.

## Building

Gradle cannot run in the sandbox VM (its daemon talks over a
loopback socket the VM intercepts), so the APK is built with
the same tools AGP drives:

```
sh build/manual/build.sh
```

(aidl → aapt2 → javac → d8 → zipalign → apksigner with the
app's own key from `signing/`). The Gradle project is standard
and builds normally on a regular machine. The manual build uses
`build/manual/AndroidManifest.xml`, a copy of the app manifest
with the package name and provider authorities written out
literally (aapt2 does not substitute `${applicationId}` there) —
keep the two in step.

Output: `app/build/outputs/apk/debug/app-debug.apk`.

## Desktop proof

```
sh desktop-test/run-tests.sh
```

71 checks: SleepLogic (who sleeps, Select all/Clear,
hibernated apps never targeted), AppClassifier (the stopped
flag wins over every other signal; the helper path — running
reads Recommended, not running reads No need, and helper data
wins over usage; the usage path — used an hour or two days
ago reads Recommended, 3+ days or never reads No need; no
helper and no usage access reads UNKNOWN, no label guessed),
MemInfo (a recorded meminfo dump: only the by-process section
is read, an app's own and sub-process PSS are added together,
no process reads as not running, a sectionless dump reads as
no data) and the memory wording (KB, whole MB, GB with one
decimal), the tab set (MainActivity's source declares exactly
Apps and Settings — the Wake-ups and History tabs removed in
v0.3 stay removed), Catalogue (entry read whole; missing
entry on a healthy catalogue; non-catalogue told apart), a
real ShellClient ↔ ShellServer conversation over pipes
(handshake, a command's output and exit code, refusal of
shell punctuation), HibernateEngine against a scripted fake
backend (force-stop + pidof verification both ways, recents
task-id reading, the plain-words run summary), and
NoRootLogic (label matching in any casing; the settings-page
state machine — happy path, already asleep, page never opens,
button missing, question missing, the no-question phone; the
run queue honouring a stop between apps; the summary
wording), and FeatureLogic (schedule next-trigger, what's-new
upgrade-only rule, estimate wording with no invented percent,
crash-report local-only wording, accent clamp). All checks pass; the log is in `desktop-test.log`.
