# Gawi: plan

The single source of truth for this app. If code and this file disagree, this file wins.
To change a decision, edit this file first, then the code.

Status: **version 1.0.1.** Written 2026-12-26. Build order: 4 of 8 (Ipon's utang feature is 3).

## 1. What it is

An Android habit tracker where one missed day does not erase your progress.

**Main loop:** see today's habits → tap done → the streak grows → miss a day → it waits for you instead of going back to zero.

**Why it is worth making:** Most trackers punish one bad day. Gawi keeps the streak and welcomes the user back.

## 2. Decisions

"Chosen" = the user picked it. "Proposed" = a default the user can still change.

| Topic | Decision | State |
|---|---|---|
| Name | Gawi | Chosen |
| Icon | Sprout that bends back up, cream, green and coral (`design/icon.svg`) | Chosen |
| Themes | Light and true black dark, with one accent colour. Follows the phone, can be fixed in Settings | Chosen |
| Account | None. Data stays on the device | Chosen |
| Backup | Export and restore from a file | Chosen |
| Screens | All Android sizes: phones, foldables, tablets, portrait, landscape, split screen | Chosen |
| Updates | From inside the app | Chosen |
| Repo and release | Public `4cesu/Gawi`, APK on GitHub Releases | Chosen |
| Missed days allowed | Streak ends only after 3 planned days missed in a row. Can be changed per habit | Proposed |
| Look | B, The line keeps going (`design/DESIGN.md`) | Chosen |
| Always free | No ads, no tracking | Proposed |
| App ID | `io.github.x4cesu.gawi`. Cannot change after the first release | Proposed |
| Android version | 8.0 (API 26) and up | Proposed |
| Language | English | Proposed |
| Licence | None, same as Ipon | Proposed |

## 3. Rules

Each rule that can be tested gets a test.

1. A done day adds 1. A missed planned day adds 0 and does not reset.
2. The streak ends after the allowed number of planned days is missed in a row. Best streak and total are never lost.
3. Days not planned, skipped or paused never count as missed. Today is not missed until it is over.
   A changed plan counts from the day it is changed. Earlier days keep the plan they had.
4. For "times per week" habits, a week counts as one unit, and streaks are counted in weeks.
5. Records are stored by calendar date, so travel and clock changes do not move them.
6. A new day starts at midnight by default. Can be moved up to 4 am.

## 4. Features in version 1

### 4.1 Habits
- Yes or no habits, and count habits such as "read 10 pages".
- Every day, chosen weekdays, or a number of times per week.
- Colour, optional reminder. Pause and archive keep history. No symbols, because name and colour are enough.
- Extras: ideas to start from, and habits can be put in your own order.

### 4.2 Today
- One tap to finish, tap again to undo. Skip for a planned rest.
- The last 7 days can be corrected.
- Home screen widget with today's habits.

### 4.3 Progress
- Current streak, best streak, total done, and a month calendar.
- A comeback message after a gap. No guilt messages.

### 4.4 Backup and restore
- One file, `Gawi-2026-12-26.gawi`, with all data and settings. Saved with Android's file picker or shared.
- A password is optional. The app says that a forgotten password cannot be recovered.
- Restore checks the whole file first, shows its date and contents, then replaces everything or nothing.
  A safety copy of the current data is made first.
- A backup from a newer app version is refused with a message to update.
- The app suggests a backup when the last one is over 30 days old. Can be turned off.

### 4.5 In-app updates
- Checks GitHub at most once every 12 hours, and from **Check for updates** in Settings.
- Shows what changed, with **Update** and **Later**. Downloads inside the app with a progress bar.
- Before installing, checks SHA-256, app ID, higher version and same signing key. A mismatch is deleted and explained.
- Android asks the user to confirm. Data is kept. The app works normally without internet.
- Must be in the very first release, or that version can never update itself.

### 4.6 Settings and screen sizes
- Theme, reminders where used, backup, updates, about, and **Delete all data** with confirmation.
- Phone: bottom bar. From 700 dp wide: side bar and two columns.
- Rotating, folding or resizing never loses what is being typed.

## 5. Not in version 1

Social features, points, health advice, Health Connect. Also accounts, cloud sync, ads, iOS and Play Store release.

## 6. How it is built

| Part | Choice |
|---|---|
| Language and screens | Kotlin, Jetpack Compose, Material 3 |
| Storage | Room for records, DataStore for settings |
| Reminders | AlarmManager with a restart receiver, where the app has reminders |
| Backup | Versioned JSON. Password: PBKDF2-HMAC-SHA256 and AES-256-GCM, adapted from Ipon |
| Updates | GitHub Releases and PackageInstaller, adapted from Ipon |
| Tests | JUnit, Robolectric, Compose UI tests |
| Versions | Same as MedChime: Gradle 9.4.1, AGP 9.2.1, Kotlin 2.2.10, Compose BOM 2025.10.01, SDK 36 |

**Data**

| Table | Holds |
|---|---|
| `habit` | name, colour, unit, allowed misses, reminder time, order, archived |
| `plan` | habit, start date, weekdays or times per week, target. A new row for every changed plan |
| `record` | habit, date, amount, status. Unique per habit and date |
| `pause` | habit, start date, end date |

- Database upgrades use tested migrations. Never wipe data on update.
- Android's own cloud backup is off, so data does not leave the phone unnoticed.
- Backup files and anything from another app are size-limited and fully checked before use.

**Permissions:** notifications, run after restart, internet and install updates (both only for updates).

## 7. Releases and signing

- Tags like `v1.0.0`, file `Gawi-1.0.0.apk`. The version code goes up every release.
- Own signing key in a private folder outside the project, never in the repo. **If it is lost, installed
  copies can never update.** The user keeps two backups.
- The user approved publishing the repo and `v1.0.0` when the app is complete (2026-12-26).
- Commits use GitHub's private no-reply email.

## 8. Phases

Work in order. A phase is finished only when its "Done when" is true.

- [x] **Phase 0: Plan.** Name, icon and plan.
- [x] **Phase 1: Look.** Phone and tablet mock-ups, light and dark, three looks for the main screen.
      *Done when:* the user picks a look, and colours, fonts and spacing are in `design/DESIGN.md`.
- [x] **Phase 2: Setup.** Project, themes, navigation, tests, public repo with README, About text and topics.
      *Done when:* it opens on phone and tablet emulators in both themes.
- [x] **Phase 3: Streak rules and data.**
      *Done when:* every streak rule has a test, including pauses, schedule edits and time zones.
- [x] **Phase 4: Today, habits and progress.**
      *Done when:* a new user can add and finish a habit in under a minute.
- [x] **Phase 5: Reminders and widget.**
      *Done when:* both stay correct after midnight, restart and changes in the app.
- [x] **Phase 6: Backup and updates.**
      *Done when:* a phone backup restores the same on a tablet, damaged files change nothing, an older
      version updates with data kept, and a wrong key or tampered file is refused.
- [x] **Phase 7: Polish and release.** Accessibility, large text, all sizes, code and security review.
      *Done when:* `v1.0.0` is on GitHub Releases with its APK, and the README has real screenshots.

## 9. Quality bar

- Tests before code for rules, backup and updates. At least 80% of that code covered.
- Checked on small phone, normal phone and tablet sizes, in light and dark.
- Tap targets at least 48 dp. Works at 200% text size and with TalkBack. Status never by colour alone.
- Errors in plain words. Nothing fails silently.
- No secrets or real personal data in the repo, tests or screenshots.
- One app at a time: one Gradle build and one emulator running, both stopped before the next app.

## 10. Needs the user

| When | What |
|---|---|
| Before release | Object to any "Proposed" row in section 2 |
| After release | Copy the signing key folder to two safe places, and try the app on a real phone |
