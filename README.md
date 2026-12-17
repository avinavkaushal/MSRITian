<h1 align="center">MSRITian</h1>

<p align="center">
  <strong>Attendance, CIE marks, and a weekly planner for Ramaiah Institute of Technology students.</strong><br>
  Sync your semester from the student portal and check your saved records offline.
</p>

<p align="center">
  <img alt="Android 14 or newer" src="https://img.shields.io/badge/Android-14%2B-207A55?style=flat-square">
  <img alt="ARM64 only" src="https://img.shields.io/badge/ABI-arm64--v8a-36587D?style=flat-square">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-7F52FF?style=flat-square">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack_Compose-315CB5?style=flat-square">
</p>

<p align="center">
  <a href="#first-sync">First sync</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#build-and-install">Build and install</a> ·
  <a href="#project-guide">Project guide</a>
</p>

MSRITian is an independent student project with no affiliation to Ramaiah Institute of Technology. The official portal remains the source of record for marks and attendance eligibility.

## Inside the app

| Screen | What you can do |
| --- | --- |
| **Home** | See upcoming deadlines and classes, then pick a date on the calendar to plan your day. |
| **Academics → Courses** | Compare attendance across subjects, review individual sessions, and see estimates for the 75% and 85% thresholds. |
| **Academics → Marks** | Compare Continuous Internal Evaluation (CIE) scores and try out scores for pending assessments. Published marks stay locked. |
| **Planner → Week** | Build a recurring timetable from synced courses. Add class times and rooms without changing attendance records. |
| **Planner → Agenda** | Track exams, deadlines, study tasks, and holidays. Enable notifications for timed reminders. |
| **Profile** | Set the attendance target, choose a lab batch, view published results and estimate semester grades. |

## First sync

1. Open **MSRITian** and enter your university seat number (USN) and date of birth during setup.
2. Tap the **Sync icon** in the top right corner.
3. Once the app verifies your account and semester, it saves the complete import and returns to **Home**.

Pull down on **Academics** to refresh. After each successful sync, wait five minutes before syncing this account again. If the app cannot verify your account or semester, your previous records remain available.

> [!TIP]
> **Why does my attendance count differ from the portal?** The portal may already include future sessions. MSRITian preserves the portal percentage and labels those sessions **Recorded in advance**. Each session joins your running count on its local date, even offline.

## Privacy

Academic records stay on your device in a local Room database. MSRITian has no separate server account, advertising, or analytics. Use a personal device and sync only records you have permission to access.

**Signing out** from **Profile** removes saved login details and hides your academic records. The records remain on the device. See [Privacy and security](SECURITY.md) for details on portal access and local storage.

## Build and install

The app requires **Android 14 or newer (API 34+)** and an **ARM64** device or emulator.

Open the repository in Android Studio and install Android SDK Platform **37.2** through SDK Manager. Use Android Studio’s bundled JDK for Gradle. For command-line builds, point `JAVA_HOME` at that JDK and set `ANDROID_HOME` to your SDK directory.

From the repository root, run the included Gradle wrapper. On Windows, use `gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :app:assembleDebug
```

**Debug APK** — `app/build/outputs/apk/debug/app-debug.apk`

To install on one connected device, enable USB debugging, approve the computer on the device, and run the following with Android SDK Platform-Tools on your `PATH`.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Project guide

The Android app and its portal reader live in the single `app` module. Run the JavaScript tests with Node.js, then run the Android checks.

```sh
node --test app/src/test/js/*.mjs
./gradlew :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug
```

Use synthetic data in tests and bug reports. Keep student identifiers, screenshots of personal records, login details, and verification codes out of public issues and pull requests.

| Topic | Documentation |
| --- | --- |
| Development | [Conventions](AGENTS.md) · [Testing](TESTING.md) · [Design system](DESIGN_SYSTEM.md) |
| Implementation | [Architecture](ARCHITECTURE.md) · [Data schema](DATA_SCHEMA.md) · [Portal feasibility](FEASIBILITY.md) |
| Project history and plans | [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md) |
