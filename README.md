<h1 align="center">MSRITian</h1>

<p align="center">
  <strong>Attendance, CIE marks, and a weekly planner for Ramaiah Institute of Technology students.</strong><br>
  Sync your semester from the student portal and check your saved records offline.
</p>

<p align="center">
  <img alt="Android 11 or newer" src="https://img.shields.io/badge/Android-11%2B-207A55?style=flat-square">
  <img alt="ARM64 only" src="https://img.shields.io/badge/ABI-arm64--v8a-36587D?style=flat-square">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-7F52FF?style=flat-square">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack_Compose-315CB5?style=flat-square">
</p>

<p align="center">
  <a href="https://github.com/avinavkaushal/MSRITian/releases/latest">Download APK</a> ·
  <a href="https://msritian.vercel.app/">Website</a> ·
  <a href="#first-sync">First sync</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#build-and-install">Build and install</a> ·
  <a href="#license">License</a> ·
  <a href="#project-guide">Project guide</a>
</p>

MSRITian is an independent student project with no affiliation to Ramaiah Institute of Technology. The official portal remains the source of record for marks and attendance eligibility.

## Inside the app

| Screen | What you can do |
| --- | --- |
| **Home** | Check overall attendance and upcoming deadlines. Pick a calendar date and tap a class to adjust or cancel it for that day. |
| **Academics → Attendance** | Filter courses below your attendance target. Open a course to review sessions and see how attending or missing classes affects your percentage. |
| **Academics → Marks** | Open a course to review Continuous Internal Evaluation (CIE) scores and try estimates for pending assessments. Published marks stay locked. Choose the default method under **Profile → Preferences → Marks calculator**. Choosing a method in a course saves it for that course until Reset restores the current Profile preference. |
| **Planner → To-do** | Tap **Add To-do** to create a task. Use the bell to manage notifications or open the archive to review past items. |
| **Planner → Week** | View the full timetable across all lab batches. Use **Add class** to add a recurring class. |
| **Profile** | Check the last sync time, set your attendance target, and choose your lab batch. Tap the eye icon to reveal published GPA records. |
| **Academics → Marks → Credits & GPA** | Choose credits for each course and adjust estimated semester-end exam (SEE) marks to predict grades, SGPA, and CGPA. |

## First sync

1. On **Connect your portal**, enter your **USN** and **Date of birth** (DD/MM/YYYY).
2. Under **Verification**, choose **Enter manually** to complete secondary verification in the portal each time. To save the details on this device, choose **Father’s mobile**, **Mother’s mobile**, or **ABC ID** and enter the last four digits.
3. Tap **Sync semester**. Complete any remaining verification prompts in the portal. The app starts fetching your records automatically when the portal dashboard opens.
4. If **Confirm your semester** appears, check the semester on your portal timetable, select the matching number, and tap the save button showing that semester. Once the import succeeds, the app returns to **Home**.

### How long does sync take?

Two tests on a physical Android phone with saved verification took about 23–24 seconds. The app reads separate portal pages for each course, loading up to two at once with short pauses to limit portal load. Your connection, course count, portal response times and verification prompts can change the total.

### Refresh your records

In the current source build, open **Profile → Settings → Portal sync** to turn automatic sync on or off and see the next eligible time. Automatic sync starts on eligible app opens after the first successful import, at most once every 12 hours. It starts enabled. Manual attempts also delay the next automatic refresh.

Tap the sync icon on **Home** or **Academics**, or pull down on the **Academics** course or marks list. After a successful sync, wait 15 minutes before refreshing the same account. Connection problems can extend the wait. If access is denied or rate limited, automatic sync pauses. Wait for portal access to return and complete a manual sync to resume. The countdown reflects the app's wait policy and cannot predict when the portal will allow access.

Attendance and CIE are checked each sync. Timetables, events and exam history may use recent saved data. Changes to those sections may take longer to appear.

To troubleshoot a future issue, turn on **Profile → Settings → Diagnostics → Record diagnostics**. Use **Mark a glitch** to record when you noticed something unusual. **View and share logs** lets you preview the retained history, then **Copy logs**, **Share logs** or **Clear logs**. Turning recording off stops new entries and keeps existing ones until cleared or expired.

If MSRITian cannot verify the portal’s secure connection, **Continue in browser** opens the official HTTPS address in your default browser. MSRITian sends no saved credentials or session data. If the browser also shows a security warning, wait until the connection is secure before signing in. To refresh the app, return to MSRITian and tap **Try again**.

If sync fails, tap **Copy error details** or take a screenshot of the error screen. The report includes the error code, sync stage, course progress when available, and app and Android versions. Nothing is sent automatically.

### Personalize your dashboard

Open **Profile → Preferences**. The **Attendance target** defaults to 85% and controls the below-target count on Home and the filter in Academics. **Lab batch** defaults to **All**. Choose your batch to filter the Home calendar while keeping all batches visible in **Planner → Week**. Refreshing keeps both preferences.

> [!TIP]
> **Why does my attendance count differ from the portal?** The portal may already include future sessions. MSRITian preserves the portal percentage and labels those sessions **Recorded in advance**. Each session joins your running count on its local date, even offline.

## App updates

**Moving from v1.0.23 or earlier to v1.0.24 or later requires a one-time reinstall.** The signing certificate changed. First obtain the new production APK and check its version. Once you have it, uninstall the old app and install the new APK. Uninstalling deletes local data, including unsynced planner entries. The older in-app updater cannot perform this migration.

**Already on v1.0.24 or later?** Install future [production updates](https://github.com/avinavkaushal/MSRITian/releases/latest) over the existing app to keep your data. Do not uninstall for routine updates.

The release build checks GitHub for a newer stable version when you open the dashboard, once every 24 hours after a successful check. You can also tap **Profile → Settings → About → Check for updates** at any time. An offline check leaves your saved records available and can retry on a later open.

Choose **Later** to wait a day or **Update now** to download the APK. After verification, allow installs from MSRITian if Android asks, return to the app and tap **Install**. Confirm the update without uninstalling the app to keep your data.

## Privacy

Academic records stay on your device in a local Room database. MSRITian has no separate server account, advertising, or analytics. Use a personal device and sync only records you have permission to access.

Open **Profile → Settings** to edit your login or manage **To-do notifications**. Sign-in details are encrypted on your device. To remove saved secondary verification details, choose **Edit login → Verification → Enter manually** and tap **Save changes**.

**Profile → Settings → Sign out** removes saved login details, resets your attendance target to 85% and lab batch to **All**, and hides your academic records. Records stay on this device. After signing out or switching accounts, complete an online semester sync for that account to see them again. Students who stay signed in can still reopen the app offline. PDFs and backups you already saved remain in their chosen locations. See [Privacy and security](SECURITY.md) for details.

### Moving your records

Create an encrypted local backup from Profile and keep the passphrase separately. On another installation, sync the same account online first, then restore the file. Dated timetable changes, credits and grade scenarios travel with your semesters. Older backups still work. If a restore stops midway, select the same file again. See [backup contents and conflict rules](DATA_SCHEMA.md#local-backup-coverage).

## Build and install

Follow these steps to build and run an unmodified APK locally for noncommercial use under the [student build permission](#license).

The app requires **Android 11 or newer (API 30+)** and an **ARM64** device or emulator.

Open the repository in Android Studio and install Android SDK Platform **37.2** through SDK Manager. Use Android Studio’s bundled JDK for Gradle. For command-line builds, point `JAVA_HOME` at that JDK and set `ANDROID_HOME` to your SDK directory.

From the repository root, run the included Gradle wrapper. On Windows, use `gradlew.bat` in place of `./gradlew`.

```sh
./gradlew :app:assembleDebug
```

**Debug APK** — `app/build/outputs/apk/debug/app-debug.apk`

The debug package `dev.acadence.sessioncheck.debug` installs alongside the GitHub release and starts with separate storage. It does not update an older installation using the production package ID. Keep the original installation if you need its records. See [release checks and upgrade compatibility](RELEASE.md).

To install on one connected device, enable USB debugging, approve the computer on the device, and run the following with Android SDK Platform-Tools on your `PATH`.

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## License

MSRITian’s original code is licensed under [PolyForm Strict License 1.0.0](LICENSE.md). As an additional permission, students may build an APK locally from the unmodified MSRITian source and install and run that APK on their own devices or emulators for noncommercial use.

The additional permission covers local builds and use. For details on viewing and forking the repository on GitHub, see [GitHub’s terms](https://docs.github.com/en/site-policy/github-terms/github-terms-of-service#5-license-grant-to-other-users). Third-party components are subject to their own licenses.

## Project guide

The Android app and its portal reader live in the single `app` module. See [Testing](TESTING.md#current-local-checks) for the JavaScript and JVM suites, Android test packaging, builds and lint.

Use synthetic data in tests and bug reports. Keep student identifiers, screenshots of personal records, login details, and verification codes out of public issues and pull requests.

| Topic | Documentation |
| --- | --- |
| Development | [Conventions](AGENTS.md) · [Testing](TESTING.md) · [Design system](DESIGN_SYSTEM.md) |
| Implementation | [Architecture](ARCHITECTURE.md) · [Data schema](DATA_SCHEMA.md) · [Portal feasibility](FEASIBILITY.md) |
| Project history and plans | [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md) |

## Syllabus catalogue maintenance

`tools/update_syllabus.py` reads public MSRIT department listings and their published PDFs; it does not use student portal credentials. Install Python 3 and Poppler (`pdftotext` on PATH, or pass `--pdftotext /path/to/pdftotext`). Keep source snapshots and audit output outside this repository. Review a dry run before applying changes:

```sh
python3 tools/update_syllabus.py --cache-dir /tmp/msritian-syllabus-cache --dry-run --report /tmp/syllabus-audit.txt
python3 tools/update_syllabus.py --cache-dir /tmp/msritian-syllabus-cache --offline --apply --report /tmp/syllabus-applied.txt
```

The updater retains prior catalogue keys/digests and existing index identities, generates course page and word-to-page indexes, and reports unavailable/ambiguous listings and Unclassified courses. A category is only displayed when supported by the scheme. Review the audit, particularly changed edition/semester mappings and course classifications, before releasing. Cached previous PDF downloads and favourites are not replaced by the updater. Run `python3 -m unittest discover -s tools -p 'test_*.py'` and the app's offline checks before building.
