<p align="center">
  <img src="assets/logo.png" width="128" alt="FoundList logo">
</p>

<h1 align="center">FoundList</h1>

<p align="center">A calm todo app for brains that need less noise, not more.</p>

FoundList is a native Android app (Kotlin + Jetpack Compose) built for ADHD and autistic users - low cognitive load, no streaks, no guilt. Just your tasks, and exactly as much game as you ask for.

## <img src="assets/icons/checkbox.svg" width="22"> Tasks

- **Today** - what needs you now, soonest due first. Everything else waits in a collapsed **Later** list, and "Not today" hides a task until tomorrow without touching its due date. Search (tasks *and* steps), energy filters, and a "Just one thing" mode when everything is too much.
- **Subtasks** - break big scary tasks into small steps with a progress bar. Add steps while creating a task, tick them off, reorder them with the arrows.
- **Priorities, categories & energy tags** - organize when it helps, skip it when it doesn't.
- **Templates** - one tap to re-add common chores, steps included.
- Nothing is lost on the way out: leaving the editor saves, deleting offers an undo, and recurring tasks carry their steps into the next round.

## <img src="assets/icons/calendar.svg" width="22"> Dates that understand you

Type it like you'd say it: `next christmas`, `in 3 days`, `freitag abend`, `tomorrow 18:00`. English and German. Classic pickers still there if you prefer.

## <img src="assets/icons/bell.svg" width="22"> Reminders that actually work

- System alarms, survive reboots.
- Varied, kind notification texts - never the same nag twice.
- **Done / Snooze / Tomorrow** buttons right on the notification - the snooze length is yours to pick (15 min to 2 h).
- Recurring tasks (daily, weekly, monthly) quietly schedule the next round, keep their steps, and can skip a single round.
- Settings shows whether notifications are allowed, offers a **test reminder**, and links to the exact-alarm setting when Android is holding alarms back.

## <img src="assets/icons/gamepad.svg" width="22"> Choose your own gamification

All modes are opt-in and none of them can punish you:

| Mode | What it does |
|------|-------------|
| Off | Nothing. Silence. |
| Gentle | Kind words and small milestones |
| XP & levels | Tasks give XP, levels grow slowly |
| HP bar | Overdue bites, done heals - you never die |
| Garden | Every done task grows your garden 🌱 |

## <img src="assets/icons/widget.svg" width="22"> Everywhere you are

- **Home-screen widget** with your open tasks, their step progress, and a checkbox you can tap right there. Follows light/dark, and each row opens the task it shows.
- **Share text** from any app straight into a task.
- **Quick-settings tile** and long-press app shortcut for instant capture.

## <img src="assets/icons/sparkle.svg" width="22"> Looks

- **Material You** - wallpaper colors on Android 12+, plus five hand-picked palettes (calm teal, lavender, forest, sunset, mono).
- Light / dark / system, themed icon on Android 13+.
- Hand-drawn doodle icons all through the app - same pencil as the logo.

## <img src="assets/icons/heart.svg" width="22"> Your data

Everything stays on your device. No accounts, no tracking, and no network calls except the one you trigger yourself with **Settings → Check for updates**, which asks GitHub for the latest release and opens its download page if there is something newer. JSON export/import for backups - tasks, steps and templates - and importing the same file twice is harmless: it skips what's already there. Settings tells you how long ago your last backup was. Pick a folder under **Settings → Automatic backup** and FoundList rewrites `foundlist-backup.json` there after changes and whenever you leave the app, so a reinstall or a dead phone is recoverable; point it at a folder your own cloud syncs and that is your backup, no server involved. On a fresh install with an empty list it offers to restore it. Streak-free statistics, numbers without guilt.

## <img src="assets/icons/flower.svg" width="22"> Tech

- Kotlin, Jetpack Compose, Material 3, Glance
- Room for storage, AlarmManager for reminders (re-armed on boot, clock/timezone change, app update and exact-alarm permission change)
- minSdk 29 (Android 10), targetSdk 35, compileSdk 37.2

## Building

```
./gradlew test assembleRelease      # unit tests + APK
./gradlew connectedDebugAndroidTest  # needs a device or emulator
```

APK lands in `app/build/outputs/apk/release/`. CI runs unit tests, lint, an instrumented smoke test on an emulator, and attaches an APK to every release.

Release builds are signed with a stable key so each APK installs over the last one. Locally, point `SIGNING_KEYSTORE_PATH`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` at your keystore; on CI the same values come from `SIGNING_KEYSTORE_BASE64` and the other `SIGNING_*` secrets. Without them the build falls back to the debug key, and a release run fails on purpose rather than ship an APK that cannot be updated.

## License

MIT
