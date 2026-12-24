# Focus Tasks feature checklist

Offline Android clone of the features of Focus To-Do (SuperElement). Tick an item only when it works and is tested.

- **(FTD)**: present in the original, according to the sources at the bottom. **(FTD?)**: weakly evidenced or inferred.
- **(own)**: our addition, or our concrete definition of something the original does not document.
- Exact behaviour, limits and defaults are our own spec. The original's detailed rules are mostly undocumented.
- All names, icons, art and sounds must be original. Nothing is paywalled.

## Tasks

- [x] T1 (FTD) Quick-add a task by title from any task list; it takes that view's project or due date.
- [x] T2 (FTD) Edit a task's title and project from a task detail screen.
- [x] T3 (FTD) Complete a task with its checkbox and un-complete it again.
- [x] T4 (own) Delete a task with confirmation or undo.
- [x] T5 (FTD) Add, rename, complete and delete subtasks; the parent row shows done/total and can expand or collapse.
- [x] T6 (FTD) Start a timer on a subtask; its time also counts toward the parent.
- [x] T7 (FTD) Add a multi-line note; rows with a note show an indicator.
- [x] T8 (FTD) Set priority None, Low, Medium or High, shown by colour on the checkbox.
- [x] T9 (FTD) Set a due date (Today, Tomorrow, or a date picker) and clear it; overdue dates are highlighted.
- [x] T10 (FTD) Set a reminder date and time on a task (see N1).
- [x] T11 (FTD) Repeat daily, weekly, monthly or yearly; completing creates the next occurrence with due date and reminder advanced.
- [x] T12 (own) Repeat every N days/weeks/months/years, on weekdays only, or on chosen weekdays.
- [x] T13 (FTD) Create tags with colours, assign several to a task, and see them as `#tag` on rows.
- [x] T14 (own) Rename, recolour and delete tags; view all tasks with a tag.
- [x] T15 (FTD) Set an estimated pomodoro count per task.
- [x] T16 (FTD) Completed pomodoros are counted per task and shown against the estimate.
- [x] T17 (FTD) Give a task its own pomodoro length, overriding the global one.
- [x] T18 (FTD) Search tasks by title, note, subtask and tag.
- [x] T19 (FTD) Sort a list by due date, priority, creation date, title or project; the choice persists per view.
- [x] T20 (own) Reorder tasks by drag and drop in manual sort.
- [x] T21 (FTD) Bulk edit: select several tasks, then complete, delete, move, set due date, set priority or add tags.
- [x] T22 (own) Bulk remove tags; select all and range select.
- [x] T23 (FTD) Play button on each row starts focus linked to that task.

## Projects and folders

- [x] P1 (FTD) Create, rename and delete projects.
- [x] P2 (FTD) Choose a project colour, used in lists, calendar and reports.
- [x] P3 (FTD) Group projects into folders that can be created, renamed, collapsed and deleted.
- [x] P4 (own) Choose a folder colour.
- [x] P5 (FTD) A default inbox project ("Tasks") receives tasks with no project.
- [x] P6 (own) Deleting a project or folder asks whether to move or delete its contents.
- [x] P7 (FTD?) Archive or mark a project complete and restore it.
- [x] P8 (own) Reorder projects and folders.
- [x] P9 (FTD) The project list shows each project's remaining task count and estimated time.

## Views

- [x] V1 (FTD) Today: tasks due today plus overdue.
- [x] V2 (FTD) Tomorrow: tasks due tomorrow.
- [x] V3 (FTD) This Week: tasks due within the next 7 days, showing each task's project.
- [x] V4 (FTD) Planned: all open tasks with a due date, grouped by date.
- [x] V5 (own) Someday/Unscheduled: open tasks with no due date.
- [x] V6 (FTD) Completed: finished tasks grouped by completion date.
- [x] V7 (FTD) List header shows estimated time, tasks remaining, elapsed focus time and tasks completed.
- [x] V8 (FTD) Lists group tasks under project headings.
- [x] V9 (FTD) Calendar view: month and week strip with markers; selecting a day shows its tasks and allows adding one.
- [x] V10 (FTD) Day timeline showing scheduled tasks beside completed focus sessions.
- [ ] V11 (own) Show or hide individual smart lists and unused features. (note: lists and tabs honour the choice, tested; the switches are on the General settings screen)

## Timer and focus

- [x] F1 (FTD) Start a pomodoro countdown (default 25 min).
- [x] F2 (FTD) Short break (default 5) after a pomodoro; long break (default 15) after every N pomodoros (default 4).
- [x] F3 (FTD) Set custom pomodoro, short break, long break lengths and the long-break interval.
- [x] F4 (FTD) Separate toggles to auto-start breaks and the next pomodoro (continuous mode).
- [x] F5 (FTD) Pause and resume.
- [x] F6 (FTD) Skip a break; option to disable breaks entirely.
- [x] F7 (FTD) Stop/abandon a pomodoro, with confirmation.
- [x] F8 (own) Finish early and record the elapsed time (keep or discard).
- [x] F9 (FTD) Extend the running timer by extra minutes.
- [x] F10 (FTD?) Count-up (stopwatch) mode that records the elapsed time when stopped.
- [x] F11 (FTD) Link, switch or unlink a task from the timer screen; time goes to the linked task.
- [x] F12 (FTD) Mark the linked task complete from the timer screen.
- [x] F13 (FTD) Full-screen mode with a large clock in portrait and landscape.
- [x] F14 (FTD) Option to keep the screen on during a session.
- [x] F15 (own) Foreground service with a notification showing phase, task and remaining time, with Pause, Resume, Skip and Stop actions.
- [x] F16 (own) Timer state survives process death and swiping the app from recents, with correct remaining time.
- [x] F17 (own) The end alarm fires on time in Doze (exact alarm).
- [x] F18 (own) A running or paused session is restored after reboot; sessions that ended while off are recorded once.
- [x] F19 (FTD) Picture-in-Picture timer when leaving the app.
- [x] F20 (FTD) Floating overlay timer with adjustable opacity.
- [ ] F21 (FTD) Spoken announcement of remaining time (toggle). (built and tested with fakes; speech not heard on a device)
- [x] F22 (FTD) Manually add, edit and delete focus records.
- [x] F23 (own) Changing the clock or time zone does not corrupt the remaining time or records.
- [x] F24 (own) A floating or mini timer bar stays visible on other in-app screens and opens the timer.

## Sound

- [x] S1 (FTD) Selectable alarm sounds for pomodoro end and break end, with preview.
- [x] S2 (FTD) Vibration on finish (toggle).
- [x] S3 (FTD) Adjustable volume for alarm and white noise.
- [x] S4 (FTD) White noise picker with at least: tick-tock, countdown, rain, stream, ocean, wind, crickets, bonfire, cafe, library, classroom, forest.
- [x] S5 (own) Brown, pink and white noise.
- [ ] S6 (FTD) White noise loops without gaps during focus, pauses with the timer and stops when it ends. (built and tested with fakes; audible gapless looping not yet checked on a device)
- [x] S7 (own) Every sound is generated by us or openly licensed, with attribution recorded.
- [x] S8 (own) Silent option (vibration or notification only).

## Strict mode

- [x] X1 (FTD) Strict mode selector with an Off setting, reachable from the timer screen.
- [x] X2 (FTD) Block chosen apps during focus: opening one shows a blocking screen (the original calls its list an app whitelist; ours supports X3 both ways).
- [x] X3 (own) Choose blocklist or allowlist mode from a searchable installed-app list.
- [x] X4 (FTD) Flip phone: focus only proceeds while the phone is face down; turning it over fails or pauses the session after a warned grace period.
- [x] X5 (FTD) Prohibit exit: leaving the app during focus warns, then fails the pomodoro if not back within the grace period.
- [x] X6 (own) Each permission (usage access, overlay, notifications, exact alarm, etc.) is explained before it is requested, with a working fallback if denied.
- [x] X7 (own) Phone calls, alarms, the launcher-less system UI and an emergency exit never trap the user or wrongly fail a session.
- [x] X8 (own) Blocking ends immediately at break, stop or finish, and resumes correctly after process death.

## Rewards (forest)

- [x] R1 (FTD) Completed focus time earns growth points (the original calls them sunlight).
- [x] R2 (FTD) Collect pending points by tapping them on the garden screen.
- [x] R3 (FTD) A plant grows through visible stages and levels as points accumulate.
- [x] R4 (FTD) Completing a task and daily or consecutive-day use earn bonus points.
- [x] R5 (FTD) An activity log lists what earned each award.
- [x] R6 (own) Fully grown plants join a permanent forest; several plant species unlock by level.
- [x] R7 (FTD?) Achievement badges for milestones and streaks.
- [x] R8 (own) Abandoned pomodoros earn nothing; editing records cannot double-award.

## Habits

The original only advertises habit building through recurring tasks ("Habit Tracker" in its listing); a dedicated habit screen is our addition.

- [x] H1 (FTD) A recurring task can be used as a habit (see T11).
- [x] H2 (own) Create, edit, archive and delete habits with name, colour and icon.
- [x] H3 (own) Schedule habits daily, on chosen weekdays, or N times per week.
- [x] H4 (own) Check in or undo, including for past days; support a numeric daily target.
- [x] H5 (own) Show current streak, best streak, completion rate and a calendar heatmap.
- [x] H6 (own) Per-habit reminder notification.
- [x] H7 (own) Link a habit to focus so completed focus time checks it in.

## Reports and analytics

- [x] A1 (FTD) Summary of total focus time, today, this week; pomodoros and tasks completed.
- [x] A2 (FTD) Day, week, month and year reports with previous/next navigation.
- [x] A3 (FTD) Focus time distribution by project (donut with duration and percentage).
- [x] A4 (FTD) Focus time ranking by task.
- [x] A5 (FTD) Gantt chart of focus sessions by time of day, coloured by project.
- [x] A6 (FTD) Focus time and completed-task trend charts, with averages.
- [x] A7 (FTD) Daily focus time goal, with a calendar showing progress and met days.
- [x] A8 (FTD) Chronological pomodoro records history.
- [x] A9 (FTD) Calendar view of tracked time.
- [x] A10 (own) Custom date range and filtering by project or tag.
- [x] A11 (FTD) Share a report or day schedule as an image.
- [ ] A12 (own) Configurable start of week and start of day, applied to all views and reports. (reports apply both and are tested; the settings screen and other views are not covered here)

## Widgets

- [x] W1 (FTD) Task checklist widget for Today or a chosen project; tasks can be completed from it.
- [ ] W2 (own) Quick-add from the widget. (button opens quick add; tick once the quick add screen is in)
- [x] W3 (FTD) Timer widget showing remaining time with start/pause.
- [x] W4 (FTD) Focus statistics widget (today and monthly focus time).
- [x] W5 (own) Widgets update promptly after changes in the app and after reboot, and follow light/dark theme.

## Customisation and theme

- [x] C1 (FTD) Choose among several colour themes.
- [x] C2 (FTD) Choose a timer screen background (original scenic art or gradients).
- [x] C3 (FTD) Light, dark and follow-system modes.
- [x] C4 (own) Material You dynamic colour toggle on Android 12+.
- [x] C5 (FTD) Choose timer clock style (ring, dots, plain or flip digits).
- [x] C6 (own) Settings persist across restarts and updates.
- [ ] C7 (own) Accessibility: TalkBack labels, large font support, and no colour-only meaning. (widgets and settings screens done; the other screens not audited)

## Notifications

- [x] N1 (FTD) Task reminders notify at the set time, open the task, and survive reboot.
- [x] N2 (FTD) Pomodoro and break end notifications.
- [x] N3 (FTD) Optional warning shortly before a pomodoro ends.
- [x] N4 (own) Reminder notifications offer Complete, Snooze and Start focus.
- [ ] N5 (own) Optional daily plan/review reminder. (note: scheduling and switches are both done; needs a combined test)
- [x] N6 (own) Separate notification channels; denied notification or exact-alarm permission is explained in-app.

## Backup

- [x] B1 (FTD) Export all data (tasks, projects, folders, tags, records, habits, rewards, settings) to a user-chosen file.
- [x] B2 (own) Import that file, after confirmation, restoring an identical state.
- [x] B3 (own) Invalid, corrupt or newer-version files are rejected without changing existing data.
- [x] B4 (own) Export focus records and tasks as CSV.
- [x] B5 (own) Database migrations keep all data when the app is updated. (only schema version 1 exists; a test fails if it changes without a migration)

## Updater

All (own); the original updates through app stores.

- [x] U1 (own) Check GitHub Releases for a newer version at launch.
- [x] U2 (own) Check daily in the background and notify when an update exists.
- [x] U3 (own) Manual "Check for updates" and an auto-check toggle; show the current version.
- [x] U4 (own) Show version and changelog before downloading; allow Later and Skip this version.
- [x] U5 (own) Download the APK with progress, cancel and retry.
- [x] U6 (own) Verify the published checksum; refuse and delete on mismatch.
- [x] U7 (own) Verify package name, higher version code and the same signing certificate as the installed app before install.
- [x] U8 (own) Offline: fail quietly on automatic checks, show a clear message on manual ones.
- [x] U9 (own) GitHub rate limit: back off until the reset time and say so on manual checks.
- [x] U10 (own) Missing "install unknown apps" permission: explain, open the setting, and resume installing afterwards.

## Out of scope

Present in the original (or its other editions) but deliberately excluded:

- Accounts, login and cloud sync.
- Study groups and leaderboards/rankings.
- Payments, premium tier and ads.
- Other platforms: iOS, iPadOS, macOS, Windows, browser extensions, Apple Watch, iOS Live Activity, Dynamic Island and lock screen widgets.
- Wear OS app, tile and complication (the Android original has these).

## Not confirmed

- No official help centre or Android changelog was found. Version history evidence is mostly from the iOS app.
- Count-up mode (F10): the original has a "Timer Mode" button, but its options were not seen.
- Project archiving (P7), achievement badges (R7): weak evidence.
- Exact strict-mode, flip-phone, whitelist, forest point and repeat rules are undocumented.
- Which features are free or premium: sources conflict (irrelevant here).
- The App Store screenshots used as evidence are older than the current release; the current UI may differ.

## Sources

Retrieved 2026-12-24.

- Google Play listing and reviews (updated 2026-12-13): https://play.google.com/store/apps/details?id=com.superelement.pomodoro
- App Store listing, screenshots, version history (9.0, 2026-12-17): https://apps.apple.com/us/app/id966057213
- App Store data and reviews: https://itunes.apple.com/lookup?id=966057213&country=us and https://itunes.apple.com/us/rss/customerreviews/id=966057213/sortBy=mostRecent/json
- Mac release notes (mini window, events): https://itunes.apple.com/lookup?id=1258530160&country=us
- Official site: https://www.focustodo.cn/
- Chrome Web Store: https://chromewebstore.google.com/detail/ngceodoilcgpmkijopinlkmohnfifjfb
- Microsoft Store: https://www.microsoft.com/en-us/p/focus-to-do/9n8gpb2tk8gb
- MakeUseOf review: https://www.makeuseof.com/free-focus-to-do-app/
- Tooltivity review: https://tooltivity.com/extensions/focus-to-do-pomodoro-timer-and-to-do-list
- Uptodown (18.3, 2026-12-23): https://focus-to-do.en.uptodown.com/android
