# Architecture

Focus Tasks is an offline, single-user Android app. One Gradle module (`:app`), Kotlin, Compose,
Material 3 Expressive (`material3` 1.5.0-beta02). `applicationId` = `io.github.hassanaziz0012.focustasks`
(never change it: updates would stop installing), code namespace = `app.focustasks`.
minSdk 26, compileSdk 37, targetSdk 36.

## Rules

- **No DI framework.** `AppContainer` (created in `FocusTasksApp`) holds singletons by lazy property. Screens get
  a ViewModel through `appViewModel { container -> FooViewModel(container.x) }`.
- **Pure logic goes in plain Kotlin** with no Android imports (`domain/`), and is unit tested on the JVM.
- **Time is injected**: `Clock`-like `TimeSource` with `nowMillis()`, `elapsedRealtime()`, `zone()`, `today()`. Never call
  `System.currentTimeMillis()` / `LocalDate.now()` elsewhere. The user can set the hour the day starts.
- **Room is the source of truth.** DAOs return `Flow`. Multi-table writes are `@Transaction`/`withTransaction`.
  Timestamps are epoch millis (`Long`), calendar dates are ISO `LocalDate` via converter, ids are `Long` autogenerate.
- **Preferences** are one typed `AppSettings` data class (kotlinx.serialization) in DataStore, through
  `SettingsRepository.settings: Flow<AppSettings>` and `update { }`. New fields need defaults.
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
`TimerReducer.reduce(state, command, now) -> Transition(newState, events, sessionToRecord?)` is pure.

`FocusController` (interface, singleton) = `state: StateFlow<TimerState>`, `events: SharedFlow<FocusEvent>`, and commands
`start, pause, resume, skip, stop, extend, linkTask, setMode`. Its implementation persists the state **before** acting on it,
arms an exact `AlarmManager` alarm (`setAlarmClock`-class so Doze can't delay it) for the end of the phase, and starts the foreground
service. The countdown is always derived from timestamps, never from ticks. After process death or reboot the state is
reloaded; phases that ended meanwhile are completed at the time they really ended.

Other features only *observe* `FocusController`: sound, strict mode, rewards, widgets, reports. They register as
`FocusObserver`s in `AppContainer.focusObservers`; the timer never imports them.
