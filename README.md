# MSRITian

An independent personal academic tracker for Ramaiah Institute of Technology students. MSRITian stores profiles, attendance and CIE marks on the device.

### Sync a semester

Enter your USN and date of birth during setup. Complete the CAPTCHA and secondary verification yourself on the official portal. Once MSRITian confirms the account and semester, it saves the complete import automatically and returns to Home. If it cannot identify the semester or confirm the account, the previous records stay available while you retry.

Future attendance entries appear as **Recorded in advance** in the course calendar. The app keeps the portal percentage and the original status for each session. Counts through today include each entry once its local date arrives, even offline.

Pull down on Home or Academics to refresh. Open **Profile** to check your student details, change appearance, update login details or sign out. Signing out hides saved records and removes the saved login details.

### Try a marks target

Open **Academics → Marks** and tap a course. Choose a calculation method, enter a target and try scores for outstanding work. These are estimates. Published scores stay locked, and the portal final remains visible.

### Plan your semester

In **Planner → Agenda**, add a deadline, exam, reminder, study task or holiday. Pick a local date and optionally a time and course. Tap an item to edit or delete it. Check it off to move it to **Done**, where you can reopen it. Home shows upcoming items and marks their dates on the calendar. Turn on **Timed item reminders** in Planner or Profile and allow notifications for Android alerts. Android may delay delivery. Untimed items stay in the app.

### Schedule a class

After syncing, select a date on Home or open **Planner → Week** to add a class from your courses. Choose the weekday and times, optionally enter a room, then save. Tap a scheduled class to edit or delete its weekly slot. Swipe between weeks or expand the month to choose a date. The timetable is stored locally and does not mark attendance.

See the [feasibility decision](FEASIBILITY.md), [test procedures](TESTING.md) and [phase plan](ROADMAP.md).

## Build the debug APK

On this Apple Silicon Mac, inspection found macOS 27.2.1, Android Studio with JBR 25.0.3, Android SDK platform 37.2, Build Tools 36.0.0, and SDK platform-tools 37.0.1. The system Java installation is 11. Use the Studio runtime for Gradle. The pinned AGP 9.3.2 uses built-in Kotlin with Gradle 9.5.0. The ARM64 app uses GeckoView 162, Kotlin and Compose compiler 2.4.21, and targets Android 14 (minimum and target API 34). [Android build compatibility](https://developer.android.com/build/releases/agp-9-3-0-release-notes) · [Gradle Java compatibility](https://docs.gradle.org/current/userguide/compatibility.html) · [Gradle checksums](https://gradle.org/release-checksums/)

From the project root on macOS, using the default Android Studio installation:

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
./gradlew assembleDebug
./gradlew lintDebug
```

Allow the wrapper and Android plugin to resolve pinned build tooling on the first build. The generated APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Install on the phone

Enable USB debugging on the phone and approve the computer’s debugging prompt. With one authorised device attached:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n dev.acadence.sessioncheck/dev.msritian.MainActivity
```

If both an emulator and one USB phone are attached, use `adb -d install -r app/build/outputs/apk/debug/app-debug.apk` and `adb -d shell am start -n dev.acadence.sessioncheck/dev.msritian.MainActivity`. Open **MSRITian** and tap **Sync semester**. The existing application ID supports an in-place update of the Phase 0 installation. To use the sign-in study, open **Settings**, tap **Open official portal** and follow the participant worksheet.

## Project notes

[Architecture](ARCHITECTURE.md) · [Data schema](DATA_SCHEMA.md) · [Design system](DESIGN_SYSTEM.md) · [Security](SECURITY.md) · [Development conventions](AGENTS.md) · [Changelog](CHANGELOG.md)

### Compare subjects

In Academics, Courses shows attendance with 75% and 85% reference lines. Marks compares published final CIE scores on a 50-point scale. Swipe horizontally through subject codes and tap a column to see the course and original score. A dash indicates that no comparable value is available. The portal determines eligibility.

Home uses the first part of the synced student name. If the portal has not supplied a name, Home displays “Hi!” and Profile identifies the account by USN.
