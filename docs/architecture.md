# Architecture

Focus Tasks is an offline, single-user Android app. One Gradle module (`:app`), Kotlin, Compose,
Material 3 Expressive (`material3` 1.5.0-beta02). `applicationId` = `io.github.hassanaziz0012.focustasks`
(never change it: updates would stop installing), code namespace = `app.focustasks`.
minSdk 26, compileSdk 37.1 (current Compose needs it), targetSdk 36.

## Rules

- **No DI framework.** `AppContainer` (created in `FocusTasksApp`) holds singletons by lazy property. Screens get
  a ViewModel through `appViewModel { container -> FooViewModel(container.x) }`.
- **Pure logic goes in plain Kotlin** with no Android imports (`domain/`), and is unit tested on the JVM.
- **Time is injected**: `TimeSource` (`container.time`) with `nowMillis()`, `elapsedRealtime()`, `bootCount()`, `stamp()`, `zone()`,
  `today()`, `dayOf(millis)`, `startOfDay(day)`. Never call
  `System.currentTimeMillis()` / `LocalDate.now()` elsewhere. The user can set the hour the day starts.
- **Room is the source of truth.** DAOs return `Flow`. Multi-table writes are `@Transaction`/`withTransaction`.
  Timestamps are epoch millis (`Long`), calendar dates are ISO `LocalDate` via converter, ids are `Long` autogenerate.
- **Preferences** are one typed `AppSettings` data class (kotlinx.serialization) in DataStore, through
  `SettingsRepository.settings: StateFlow<AppSettings>` (always loaded) and `update { }`. New fields need defaults. State that is
  not a preference (running timer, updater bookkeeping) goes in its own `container.stores.create(name, serializer, default)`.
- **Alarms and "minutes"**: timers convert minutes with `container.overrides.millisPerMinute`, so end-to-end tests can be fast.
- **UI**: read `.claude/skills/m3-expressive-compose/SKILL.md` first. Theme colours, type, shapes and motion only.
  Each screen = stateful `FooRoute(...)` + stateless `FooScreen(state, callbacks)`; the stateless one is what tests and
  screenshots render. Interactive elements that tests need have `testTag`s from a `FooTags` object in the feature package.
  48dp touch targets, content descriptions, works at 200% font size, in dark mode and in landscape.
- **Strings** live in `res/values/strings_<feature>.xml`, one file per feature.
- **No analytics, no network** except the updater (`feature/update`), which only calls GitHub.
- Every permission is explained in our own UI before Android's prompt or settings page is opened.

## Packages (`app/src/main/java/app/focustasks/`)

| Package | Owns |
|---|---|
| `core/` | `AppContainer`, `FocusTasksApp`, `TimeSource`, `MainActivity`, notification channel ids, dispatchers |
| `core/ui/` | theme, shared components (empty state, colour picker, duration picker, permission explainer sheet, charts) |
| `core/nav/` | destinations, `AppNavHost`, adaptive navigation (bar on phones, rail on wide screens) |
| `data/db/` | Room entities, DAOs, converters, migrations. Schemas exported to `app/schemas` |
| `data/settings/` | `AppSettings`, `SettingsRepository` |
| `data/repo/` | repositories |
| `domain/` | pure logic: recurrence, smart lists, task sorting, timer state machine, report maths, streaks, rewards |
| `feature/tasks` | lists, smart views, task editor, projects, folders, tags, search, bulk edit, calendar, reminders |
| `feature/timer` | timer engine host, foreground service, notification, timer screen, full-screen mode |
| `feature/sound` | white noise player, alarm sounds, sound picker |
| `feature/strict` | app blocking, flip mode, leave detection, permission explainers |
| `feature/rewards` | forest, coins, species |
| `feature/habits` | habits and check-ins |
| `feature/reports` | charts, Gantt, goals |
| `feature/widgets` | Glance widgets |
| `feature/settings` | settings home, appearance; hosts the sections contributed by other features |
| `feature/backup` | export / import |
| `feature/update` | GitHub release updater |

## The timer contract (`domain/timer`)

`TimerState` is an immutable, serializable snapshot: `phase` (Focus/ShortBreak/LongBreak), `mode` (Pomodoro/CountUp),
`status` (Idle/Running/Paused/AwaitingNext), target length, accumulated millis, the start of the running segment as both
wall clock and elapsedRealtime plus boot count, linked task/subtask/project ids, completed-in-cycle count.
`TimerReducer.reduce(state, command, now, config) -> Transition(state, steps)` is pure; a step is an event plus the session to record.
Every command first catches up with the clocks, so alarm, restore and button presses all end a phase the same way, at the time it
really ended, including phases that auto-started one after the other while the app was dead. No pomodoro auto-starts while the phone is off.

`FocusController` (interface, singleton) = `state: StateFlow<TimerState>` (loaded from disk before first use), `events: SharedFlow<FocusEvent>`,
and commands `start, pause, resume, skip, stop, extend, linkTask, setMode, startFocus`. All are safe in a process that has just started.
The implementation, `feature/timer/engine/FocusEngine`, does for each command: reduce, **save**, publish `state`, alarms and service, and then,
on its own coroutine and in order, records and observers. `timerModule.awaitDelivered()` waits for that last part.

- **Never twice, never lost.** Ended phases are saved in an outbox in the same write as the state and leave it when they are recorded and all
  observers know. After a crash `Completed` / `Abandoned` are delivered again (`Completed` with `late = true`), so handle them idempotently by
  `runId` or `sessionId`. `late` is also set when a phase ended more than two minutes ago or another one ended after it: no alarm then.
- **Observers** get `onStateChanged` with the restored state once per process start. They may call the controller.
- **Records**: completed breaks are recorded too (`kind`), but `sessionId` in events is only set for focus. `stop(keepTime = true)` records PARTIAL,
  or COMPLETED for count-up; otherwise ABANDONED. A stopped or skipped break leaves no record.
- `skip()` is for breaks and does nothing during focus. `stop()` also dismisses a phase that waits to be started. A task that is completed or
  deleted is unlinked when its session ends. A gap of four hours begins a new cycle.
- **Alarms**: `setAlarmClock`, which Doze neither delays nor rations; `setAndAllowWhileIdle` when exact alarms are denied (Android 12). A coroutine
  backs it up while the process lives.
- **Foreground service** type is `specialUse`: no other type fits, it has no time limit and may start at boot. It holds no state. If Android refuses
  to start it, the alarm still works and an ordinary notification is shown. After the last phase it waits for `SoundPlayer.alarmSounding`, 10 s at most.
- **Clock changes**: while the phone stays on, elapsedRealtime counts and saved wall times move along; only over a reboot does the wall clock count.
- `timerModule.upcomingMillis` is the phase's length also while idle; `timerModule.linkedTask` is the linked task for display.

Other features only *observe* `FocusController`: sound, strict mode, rewards, widgets, reports. They register as
`FocusObserver`s through their module's `focusObservers`; the timer never imports them, except for the `alarmSounding` flag.
`FakeFocusController` is for tests.

## Where feature agents plug in

Stay inside your `feature/<x>` package and these files; then branches do not conflict. If you must change a shared file,
keep it to the smallest possible edit and say so in your report.

| You want to | Do this |
|---|---|
| Build a screen | Replace the body of its `XRoute.kt` (each destination already has one, wired in `XNavGraph.kt`). Add `XScreen`, `XViewModel` and `XTags` next to it. When a route needs more arguments, change its class in `core/nav/Destinations.kt` |
| Add a service, scheduler, player | Create it in your `XModule.kt`. Other features reach it as `container.xModule.y`; keep that surface an interface. `SoundModule.player`, `StrictModule.guard` and `UpdateModule.updater` are stubs to replace |
| React to the timer or to tasks | Override `focusObservers` / `taskObservers` in your module. For a "phase ended" reaction use `FocusEvent.Completed`; check `late` before making noise |
| Run at start, boot, app update, clock change | Override `onAppStart()` / `onSystemEvent()` in your module. `SystemEventReceiver` is the only boot receiver |
| Add a row to the More tab | Add it to your module's `moreEntries` |
| Open the app from a notification or widget | `DeepLink.Task(id).pendingIntent(context)` and friends |
| Send the user to another app (settings, file picker, share sheet, browser) | `container.strictModule.guard.openOutside { startActivity(...) }`, or strict mode takes it for leaving the app. False when no app can show it |
| Post a notification | Channel from `Channels`, id from `NotificationIds`, small icon `R.drawable.ic_notification` |
| Ask for special access | `AppPermission.X.isGranted / runtimePermission / settingsIntent`, after `PermissionExplainerSheet`. `rememberPermissionRequester()` (feature/settings) does all of it with the texts in `PermissionInfo.kt` |
| Add a manifest component | Inside your `region feature/x` in `AndroidManifest.xml`. Permissions are already declared |
| Add a setting | Your section's file in `data/settings/`, with a default |
| Read or write data | The repositories on `container`. Write tasks only through `TaskRepository`, so observers hear about it |
| Change the schema | Avoid it before 1.0: ask first. New tables must also go in `DumpDao`, `AppDatabase` and, after 1.0, a migration |
| Show a snackbar / undo | `LocalSnackbar.current`, launched in `container.appScope` or a scope that outlives the screen |
| Add an icon | `scripts/add-icon.sh name [name:fill]` (Material Symbols). Record other assets in `docs/licenses.md` |
| Show the timer everywhere | `feature/timer/MiniTimerBar.kt`; the update dialog is `feature/update/UpdatePromptHost.kt`. Both are already placed in `AppShell` |

Shared UI is in `core/ui/components` (`AppScaffold`, `EmptyState`, `SectionHeader`, `RowGroup` with `SwitchRow` / `LinkRow` /
`BoxRow`, `ChoiceGroup`, `NumberStepper`, `ColorPicker`, `IconPicker`, `ConfirmDialog`, date / time / duration dialogs,
`PermissionExplainerSheet`), `core/ui/charts` and `core/ui/Formatting.kt`. Do not make your own version of these.

## Data notes

- "Today" on a screen comes from `container.todayFlow()`, which follows midnight and the day start setting. Focus time that crosses the
  end of a day is shared between both days, its pomodoro counts for the first (`splitByDay`, `SessionRepository.observeTotals`). Habits
  and points use whole sessions: habits the day it began, points the day it ended.
- Task deletion is soft (`deletedAt`, purged after a day), so undo is `TaskRepository.restore`.
- Completing a repeating task inserts the next occurrence; reopening removes it. The rules are in `domain/tasks/RecurrenceRule.kt`.
- Focus sessions outlive their task and project: ids become null, the snapshot names and colour stay. `runId` is unique, so
  recording twice is harmless. Only `COMPLETED` + `POMODORO` counts as a pomodoro; `ABANDONED` time is not focus time.
- `handled_runs` remembers per consumer which focus runs it has dealt with, for effects without a unique key of their own (habit credit,
  withered plants). Mark and effect go in one transaction.
- Reward entries have a unique `key` naming their cause, which is what prevents double awards.
- Goals are rows with a start day, so changing one does not rewrite the past (`goalOn`).
- `DumpDao.dump()` / `replaceAll()` read and replace the whole database for backup.
- A schema change also raises `BackupFormat.DB_VERSION`. An import sends `SystemEvent.BEFORE_RESTORE` (cancel alarms)
  and then `DATA_RESTORED` (schedule and refresh again) to every module.

## Testing

- `TestContainer`: a real container with in-memory database and settings, `FakeTimeSource` and `FakeFocusController`.
- `ScreenTest`: `show { }` to test a screen, `screenshot("x_name") { }` to render it on phone (light, dark, 200% text, landscape)
  and tablet. `scripts/screenshot.sh '*XTest'` writes `build/screenshots/<name>_<variant>.png`; plain test runs render without
  writing. Prefix names with your feature.
- `seedTestData()` fills a container with believable data (also usable in end-to-end tests).
- `androidTest/.../e2e/E2eTest`: base class for emulator tests. They run the real app through `TestApp` with a cleared database, timers
  where a minute lasts 200 ms, `TestApp.clock.use(...)` to fake dates, and the updater pointed at `http://127.0.0.1:8099`.
- `integration/WholeAppTest` runs all real modules with the real timer in one container; add to it when features touch each other.
  `integration/AccessibilityTest` visits every screen: names and sizes of what can be tapped, and no cut-off text at 200%. Add new screens to its list.
- Robolectric runs on SDK 36.

## Building

`scripts/gw <tasks>` is `./gradlew` with a machine-wide lock: one build at a time over all worktrees, others wait. Always use it (or
`scripts/test.sh`, `build.sh`, `screenshot.sh`). `scripts/setup-sdk.sh` installs the SDK on a new machine. Release builds are signed
when `SIGNING_KEYSTORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` are set. The version is in
`version.properties`.
