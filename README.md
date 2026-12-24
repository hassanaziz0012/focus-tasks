# Focus Tasks

A task tracker and focus (Pomodoro) timer for Android. Offline, no account, no ads, nothing paid.
Written in Kotlin with Jetpack Compose and Material 3 Expressive. It is an independent app, not
affiliated with Focus To-Do, whose feature set inspired it; name, icon, art and sounds are its own.

| Tasks | Timer | Reports |
|---|---|---|
| ![Task list](docs/screenshots/tasks.png) | ![Focus timer](docs/screenshots/timer.png) | ![Reports](docs/screenshots/reports.png) |

| Forest | Habits | Updates |
|---|---|---|
| ![Forest](docs/screenshots/forest.png) | ![Habits](docs/screenshots/habits.png) | ![Updates](docs/screenshots/updates.png) |

## Features

[docs/features.md](docs/features.md) is the checklist: a ticked item works and is tested, an unticked
one is missing or untested.

- **Tasks**: projects and folders, subtasks, notes, priorities, due dates, reminders, repeats, tags,
  pomodoro estimates, search, sorting, bulk edit, smart lists and a calendar.
- **Timer**: pomodoro and count-up modes, breaks, custom lengths, auto-start, full screen, linked
  tasks, notification controls. Keeps time across process death, Doze and reboot.
- **Sound**: alarm sounds and white noise.
- **Strict mode**: block apps, keep the phone face down, or stay in the app while focusing.
- **Motivation**: a forest that grows with focus time, habits, goals and reports.
- **Also**: home screen widgets, themes, dark mode, dynamic colour, backup to a file.

## Install

Needs Android 8.0 or newer.

1. Download `focus-tasks-X.Y.Z.apk` from the [latest release](https://github.com/hassanaziz0012/focus-tasks/releases/latest).
2. Optionally check it against `focus-tasks-X.Y.Z.apk.sha256`: `sha256sum -c focus-tasks-X.Y.Z.apk.sha256`.
3. Open it and let your browser or file manager install it when Android asks.

## Updates

The app asks GitHub for the latest release when you open it (at most hourly) and once a day. If there
is a newer version it shows the changelog; you choose to download it, wait, or skip that version.
Before Android's installer opens, the app checks the file's SHA-256, its package name, that it is
newer, and that it is signed with the same key as the installed app. Anything else is deleted.
You can turn automatic checks off under More, Updates.

## Privacy

Your data stays on the device. There are no accounts, analytics or sync. The only network use is the
update check and download, which go to GitHub without any token or information about you (GitHub sees
your IP address, as with any web request). Export a backup from the app to move your data.

Android's own device backup may include the app's data, depending on your settings.

## Permissions

The app explains each special permission before Android asks, and works without the ones you refuse,
minus that feature.

| Permission | Why |
|---|---|
| Notifications | Timer, reminders, update notices |
| Exact alarms | End a session and remind you on time |
| Run at startup | Restore timers and reminders after a reboot |
| Foreground service, wake lock | Keep the timer and sounds running with the screen off |
| Ignore battery optimisation (optional) | Stops aggressive phones from killing the timer |
| Vibrate | Vibrate when a session ends |
| Usage access, display over other apps | Strict mode's app blocking; floating timer |
| Internet, network state | Update check and download only |
| Install unknown apps | Open the installer for a downloaded update |

## Build

You need JDK 21 and Linux or macOS.

```sh
scripts/setup-sdk.sh     # once: installs the Android SDK
scripts/test.sh          # unit and Robolectric tests
scripts/screenshot.sh    # renders screens to build/screenshots/
scripts/build.sh         # lint, debug APK and release APK
```

The release APK is unsigned unless the `SIGNING_*` variables are set. Developer notes, including how to
release, are in [CLAUDE.md](CLAUDE.md) and [docs/architecture.md](docs/architecture.md).

## Credits

Third-party icons, fonts and other assets, with their licences, are listed in
[docs/licenses.md](docs/licenses.md). The Material 3 Expressive guidance in `.claude/skills/` is by its
own authors, under the licence in that folder. No licence has been chosen for this app's code yet.
