# Gawi

A habit tracker where one missed day does not erase your progress. *Gawi* is Filipino for habit.

**[Download the latest version](https://github.com/4cesu/Gawi/releases/latest)**

<p>
  <img src="design/screenshots/today.png" width="250" alt="Habits drawn as lines through the week. A missed day dips and the line carries on">
  <img src="design/screenshots/progress.png" width="250" alt="A streak of 54 days with a month calendar">
  <img src="design/screenshots/today-dark.png" width="250" alt="The same week in the dark theme">
</p>

## What it does

**Forgives**
- A missed day dips, and then the line carries on. The streak ends only after 3 missed days in a row, or the number you choose
- Skip a day or pause a habit, and nothing counts as missed
- Best streak and total are never lost

**Fits your week**
- Every day, chosen weekdays, or a few times a week
- Simple habits with one tap, or a number such as 10 pages or 8 glasses
- Fill in the last days when you forgot to tick them
- Start your day later than midnight if you stay up late

**Helps you remember**
- A reminder for each habit, only on days it is still open
- A home screen widget to tick today's habits without opening the app

**Yours only**
- No account, ads or tracking. It works without internet
- Backup file for switching devices, with an optional password

Light and dark themes, for phones, foldables and tablets.

The app uses the internet only to check GitHub for new versions and download them. Android may deliver a reminder
some minutes late to save battery, and later while the phone is sleeping.

## Install and update

1. On your Android phone or tablet, open the [latest release](https://github.com/4cesu/Gawi/releases/latest)
   and download the `.apk` file.
2. Open it. Android asks you to allow installing from your browser, because Gawi is not on the Play Store.
   Google Play Protect may say it has not seen the app before. Tap **Scan app** and continue when it finds nothing.
3. Later versions install from inside the app: tap **Update** when Gawi says one is ready.

Requires Android 8.0 or newer.

## Switch to a new device

On the old device: **More**, **Back up now**. Move the file to the new device, install Gawi there and
choose **I have a backup**. A forgotten backup password cannot be recovered.

## Built with

Kotlin, Jetpack Compose, Material 3 and Room. See [plan.md](plan.md) for the full design.

## Build it yourself

Needs JDK 21 and the Android SDK.

```
./gradlew testDebugUnitTest assembleDebug
```
