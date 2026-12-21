# Testing MSRITian

## Current local checks

Run from the repository root with Node.js, the Android SDK and the Android Studio JDK.

```sh
node --test app/src/test/js/*.mjs
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug
./gradlew :app:assembleRelease :app:lintRelease
```

The instrumentation APK packages synthetic pages under `assets/synthetic/` and `assets/sync_demo/`. The production APK must contain the two portal scripts and the release manifest without either fixture directory. The test package targets `dev.acadence.sessioncheck.debug`. Assembling instrumentation tests does not run them on a device. The default release is unsigned at `app/build/outputs/apk/release/app-release-unsigned.apk`. Follow the [compact packaging and signature checks](RELEASE.md) before considering distribution.

## 1.0.24 (54) · Production signing

Signed local APK at `app/build/verified/1.0.24/MSRITian-v1.0.24.apk`, SHA-256 `567b32e2a58b044dcb30e5fc6346d3334887b4d35aea982369de787a61e29ad5`. Verified the production certificate, package, version, 16 KB alignment, ARM64, compact native libraries, extension contents and fixture exclusion. The historical debug signer failed verification as intended. Signing from the encrypted iCloud backup reproduced the production APK digest. The checksum and R8 mapping are archived alongside the APK.

Passed 163 JVM, 41 JavaScript and six host signing and packaging tests. Both lint variants had zero errors, with 46 debug and 43 release warnings. The offline API 37 ARM64 emulator rejected the archived debug-signed 1.0.23 → production 1.0.24 replacement, then accepted a fresh install. Debug and production had separate UIDs. A discarded lower-code test APK signed with the local recovery copy upgraded in place to production code 54, retained its original installation timestamp and reopened to onboarding offline. Three updater instrumentation tests passed. These were ADB checks. No physical phone, live portal, public release or live in-app download was tested.

## Release reliability phase 1 · local checkout after 1.0.23

- Built from a temporary copy to preserve the archived signed outputs. The local copies are `app/build/phase1/apk/debug/app-debug.apk`, `app/build/phase1/apk/androidTest/debug/app-debug-androidTest.apk` and `app/build/phase1/apk/release/app-release-unsigned.apk`. The last is a 124,074,442-byte **unsigned** compact package for inspection only. The public version and version code did not change.
- Passed 163 JVM tests, 41 JavaScript tests and four verifier tests. Debug lint improved from one error to zero with 40 warnings. Release lint reported zero errors and 37 warnings. Each had two hints. The unsigned package passed the ABI, 16 KB ZIP alignment, native compression, script, manifest and fixture checks. The unmodified archived APK triggered the expected legacy signer warning and failed the new fixture check.
- On an offline disposable ARM64 API 37 emulator, 11 instrumentation tests passed across two runs. These covered DemoPortalTest, BrowserDemoTest, the bounded loopback POST method in SyncLinkTest, AppUpdateTest and AcademicRepositoryTest. Synthetic records reopened with corrections, nulls and published zeroes intact. This was a database reopen check separate from the APK upgrade tests.
- The debug and production packages installed side by side with distinct UIDs. Both sets of widget providers registered. Verified the separate update authority and instrumentation target. The two archived ADB upgrade paths, 1.0.21 → 1.0.23 and 1.0.22 → 1.0.23, preserved their respective first-install timestamps. The adjacent upgrade reopened to onboarding with airplane mode enabled.
- Cancellation at Android's update confirmation preserved 1.0.22. Subsequent attempts through Downloads returned to the file list without confirmation on two disposable emulators, despite a matching on-device APK digest. No completed interactive installation, actual in-app handoff or populated production data upgrade was verified. No API 30–32 images were installed. No physical phone, live account, full instrumentation suite, signer migration or hosted CI run was used.

## Using the historical checks

The worksheets and results below refer to specific builds. Older screen names, prototype commands and local APK paths may no longer apply. See the [1.0.17 checks](#1017-47--browser-fallback) for the browser fallback. Keep device tests isolated on a disposable ARM64 emulator with synthetic data.

## Recorded Phase 0 checks · 13 December 2026

| Check | Observed result |
| --- | --- |
| Assemble and lint | Gradle built the debug APK. Lint completed with zero errors and five warnings covering the API 34 target, two newer build-tool versions, backup-rule declaration and launcher icon. |
| Packaged APK | Verified the APK signature, expected package ID and zero requested permissions with SDK Build Tools. |
| Emulator | Fresh launch succeeded on an API 37 Pixel emulator. Tapping the button dispatched the exact official HTTPS URL to Chrome; Back returned to the launcher. |
| Physical target | USB installation and cold launch succeeded on the Galaxy A52s (SM-A528B, API 34). Private browser/session outcomes are recorded separately below. |

## Private Galaxy A52s session worksheet

Run these checks on your own Android 14 phone using the normal browser profile you usually use. Record the browser name/version and Android version. Use the official portal logout at the end. Enter USN, DOB, security code and secondary verification only on the official HTTPS page. Share only outcomes such as “retained”, “login required”, “challenge shown”, “unavailable” or “not tested”, and approximate elapsed time. Keep screenshots, identifiers, marks, cookies and page contents out of test reports.

| Check | Action | Result on target |
| --- | --- | --- |
| Initial sign-in | Tap **Open official portal**, verify the browser address, sign in manually and record which challenge types appeared. | Signed-in browser reached according to participant; challenge sequence unreported. |
| Navigation | Open a course, go back, open another protected view, then reload. | Participant reports refresh retained sign-in. Course navigation not reported separately. |
| Background | Press Home, wait a recorded interval, resume the browser and open a protected view. | Participant reports Home/return retained sign-in. Duration unreported. |
| Launcher process | From Android App info, force stop **MSRITian**, reopen it and tap the portal button. Record landing-page behavior and whether a protected view can be opened. | On tapping the button again, Chrome opened a new login tab and the old tab remained. Force-stopping MSRITian itself was not confirmed. |
| Tab and browser lifecycle | Close the portal tab and reopen the portal. Separately dismiss the browser from Recents and try again. If convenient, separately force stop the browser via App info and retry. Record each action distinctly. | After force-stopping Chrome, the participant observed a new tab on reopening from the launcher. A fresh course request in the original tab prompted for login. Tab close and Recents dismissal of Chrome were not individually tested. |
| Idle | Leave a signed-in tab idle for an ordinary break, record the time, then open a protected view. Repeat during normal use if useful. | Pending |
| Logout | Use the portal’s logout control, revisit a protected view and check whether fresh navigation asks for authentication. | Skipped; original tab already required login after the browser force stop. |

Where a step ends the session, sign in again manually before the next independent check. Record a newly loaded page separately from stale content shown by Back. One idle interval gives a bound for that trial only. Do not poll the portal to find a timeout.

While signed in, check for field labels and export controls on one theory and one practical course if available. Report field availability, explicitly displayed counting rules and differences in maxima only. An apparent numerical fit does not establish an official formula.

## Phase 1 offline checks

Build the app and instrumentation APK with `./gradlew assembleDebug assembleDebugAndroidTest lintDebug`. On a dedicated Android test device or emulator, `./gradlew connectedDebugAndroidTest` runs the repository tests. They cover duplicate demo replay, corrected and duplicate slots, rejection of future dates without data loss, profile separation, published zero, missing marks and reopening the file-backed database. Schema v1 is the first version with academic data.

For an offline smoke test, enable airplane mode and turn Wi-Fi off on a test device. Open a fresh installation and explore the demo. Check the Attendance and Marks views. Create a personal profile, save a course with optional values blank, force stop and reopen. Verify the selected profile and saved course reopen. Switch back to the demo and check that the personal course stays in its profile. The trial records below used fictional data.

- Galaxy A52s, API 34. Installed the APK over the Phase 0 build and cold-launched the dashboard.
- Pixel 6 emulator, API 37. First launch, demo, tab navigation, profile creation, manual course save, process restart, separation of personal/demo records and manual entry of a published zero passed with networking disabled.
- Both Room instrumentation tests passed on the Pixel 6 emulator.
- Android lint reported zero errors and 11 warnings, covering the API 34 target, newer tool and library versions, and two Kotlin extension suggestions in the browser launcher.

## Offline MVP test plan

Use a fictional three-course snapshot with 33/37 attendance in theory, conflicting lab counts and percentages with unknown weights, and zero classes in the third course. Include 55- and 110-minute slots, a missing class average and a published final. Correct one slot and publish a mark, then replay the update, reopen offline and inject a partial failure.

- Pure calculation tests cover 33/37 ≈ 89.19% with margin 1 at 85%, exact threshold (17/20), below-target recovery (16/20 needs seven consecutive attended), zero conducted, missing or contradictory counts, and equal counted classes of different duration. Unknown weighting suppresses unqualified estimates.
- Fixture/import tests cover duplicate and corrected slots, advance attendance counted only as each local date arrives, repeated imports, differing maxima, published zero, unpublished/unavailable/inapplicable marks, and changes in published results. Invalid or partial input must preserve the prior snapshot.
- Room migration tests open the previous version’s populated schema, migrate and check relationships and deduplication. Transaction tests cover rollback, concurrent triggers, change-event creation and notification deduplication.
- UI tests cover first launch, demo, offline cached launch, manual/sample import, pull-to-refresh, failure, navigation, system/light/dark themes, text scaling, reduced motion and local deletion. Use fake sources for login-required, expired, maintenance, denied, throttled and network-unavailable states. A fake authorised success exercises presentation only.
- On the A52s, exercise rotation, font scaling, gesture insets, cold launch, chart scrolling and simulation with airplane mode enabled. Reassess live cases only against a permitted mechanism.

## 0.2.1 redesign verification

The Galaxy A52s reported version 0.2.1 and the dashboard Activity was foregrounded. API 37 emulator checks used fictional records to exercise all four tabs, the course detail sheet and the light/dark appearance switch. Both Room instrumentation tests passed. The signed debug APK built successfully and lint reported zero errors and 11 warnings.
At 140% text size on the emulator, the navigation labels remained accessible, a course saved with inputs from all three editor sections, and Marks displayed its published 0 / 20 after saving.

## 0.2.2 demo sync

API 37 emulator, fictional assets only. A fresh connect read the dashboard and six subject pages, saved three courses, and showed the new semester. Refresh corrected CS301 T1 to 26/30 and published T2 at 27/30. Replaying the same revision reported up to date. Simulated expiry offered reconnect, and force-stopping and reopening retained the saved semester. All three instrumentation tests passed, including the interrupted fixture read and repository persistence tests. The APK passed signature verification. Lint reported zero errors and 11 warnings.

Installed and cold-launched 0.2.2 on the Galaxy A52s. Official sign-in, authenticated reading, operator permission and real session expiry are outside the synthetic trial. The demo session ends on process death; this models a reconnect case and does not predict real portal behavior.
Cancelling an in-progress refresh through the emulator UI preserved the previous successful sync timestamp.

## GeckoView integration phase 3 · acceptance plan

Build the main APK at `app/build/outputs/apk/debug/app-debug.apk` with the project wrapper. Check debug and instrumentation assembly, release compilation, lint, synthetic extension tests and the Room schema. Run instrumentation on a dedicated emulator only. Confirm that an upgrade from 0.5.1-pilot preserves existing fictional records. Exercise the dashboard entry with and without a selected profile. Verify that cancellation, rejection and incomplete reads leave the selected records unchanged. Confirm that saving once returns to the correct native profile and that its records reopen offline. Check the separate external-browser study entry.

For the Galaxy A52s install the signed main APK as an update without clearing data. The package ID is dev.acadence.sessioncheck. Check the integrated flow with the participant without inspecting authenticated screens or private records.

14 December 2026 · MSRITian 0.6.0 (15), ARM64 debug APK at `app/build/outputs/apk/debug/app-debug.apk` (231 MiB). Debug and instrumentation assembly, release Kotlin compilation, release asset merge and debug lint passed. Lint reported 0 errors and 18 warnings. The Room schema matched 0.5.1-pilot. All 34 JavaScript checks and 9 course lab JVM tests passed. The standalone course lab also built after a clean rebuild.

Pixel 6 API 37 emulator · Verified three demo courses after an in-place update. All 11 main app instrumentation tests passed. PortalDashboardTest uses a test-only loopback server and isolated Room and preference files. It verifies explicit review and discard, profile selection, automatic return, rejection of a missing course, late 403 preservation and database reopen. The release extension matches only the official HTTPS portal.

Galaxy A52s API 34 · Verified the installed APK hash and cold launch after updating in place. No live records or session screens inspected. Remaining participant check is Home → Sync semester → manual verification → Read semester → review and Save semester → automatic dashboard return and offline comparison. The standalone lab should remain until the participant confirms the records are available in MSRITian.

0.6.1 · Debug APK at `app/build/outputs/apk/debug/app-debug.apk`. A synthetic dashboard attempted a child-frame request before the explicit read. On the Pixel 6 API 37 emulator, 0.6.0 timed out waiting for Read semester. On 0.6.1 the test observed the denied frame callback and no corresponding server request before the read. Semester review, save, automatic return and late 403 handling passed. All 11 Android tests and the course lab JVM suite passed. Debug assembly, release Kotlin compilation and lint passed with 0 lint errors and 18 warnings.

Galaxy A52s · Updated 0.6.0 to 0.6.1 in place. Installed APK hash matched the debug build and cold launch succeeded. Live sign-in and semester read after the fix await participant confirmation.

0.6.1 follow-up · Participant confirmed successful live use after the fix. ADB could not detect the Galaxy during the final standalone lab cleanup attempt.

## Phase 4 · packaging and reliability

On a dedicated ARM64 emulator compare the signed debug APK size and installed package directory before and after a replacement install. The default build compresses DEX only. Compare with `./gradlew --offline -PcompactApk=true :app:assembleDebug` and rebuild without this property before installing on the phone. Do not infer total storage use from APK size.

Run the main instrumentation suite with airplane mode enabled on the emulator, leaving the phone unchanged. The fictional loopback portal returns an HTTP 200 session-expired page during the second course and a separate late 403. Assert that neither reaches the third course, that neither changes Room, and that a successful replay preserves every timestamp. Reopen the database and check the active semester. Restore the emulator network setting after testing.

14 December 2026 · MSRITian 0.7.0 (17) ARM64 debug APK at `app/build/outputs/apk/debug/app-debug.apk` (216,863,007 bytes). Verified signature, bundled scripts, compression settings, exclusion of the synthetic GeckoView server pages and unchanged Room schema. Debug assembly, instrumentation assembly and release Kotlin compilation passed. Debug lint reported 0 errors and 18 warnings. All 34 JavaScript tests and 9 course lab JVM tests passed. The final Android suite passed all 12 tests on the Pixel 6 API 37 emulator with airplane mode enabled. After simulated expiry, Sign in again opened a new session and allowed a read and discard. The original three-course demo also reopened on cold launch offline. Restored airplane mode to off.

Galaxy A52s API 34 · Installed 0.7.0 over 0.6.1 on the primary profile, compared the installed APK hash and verified a cold launch and running process. No phone network settings were changed. Live verification is participant-led.

## Native setup and pull-to-refresh

0.8.0 (18) ARM64 debug output at `app/build/outputs/apk/debug/app-debug.apk`. Use the primary package for in-place upgrades. Run instrumentation only on a dedicated emulator with fictional records and isolated storage. Exercise setup, date corrections, switching and forgetting accounts, rejection of modified ciphertext, legacy profile preservation, duplicate delivery, incomplete reads, expiry and offline reopening.

Participant check on the Galaxy · Verify only USN and DOB are populated. Complete both verification steps manually. Check that the browser yields to native progress, the correct semester opens, and the profile name matches the portal if present. Pull down to repeat and check the haptic feedback. Do not share screenshots, login fields, verification codes or academic data.

14 December 2026 · Signed 0.8.0 (18) ARM64 debug APK at `app/build/outputs/apk/debug/app-debug.apk` (217,403,111 bytes). Debug and instrumentation assembly, release Kotlin compilation and lint passed with 0 lint errors and 18 warnings. Verified the bundled extension scripts match source, the Inter font and OFL ship together and the previous fonts are absent. The 40 JavaScript tests, 9 course lab JVM tests and all 15 Android tests passed. The Pixel 6 API 37 emulator ran the Android suite in airplane mode. Synthetic tests covered secure onboarding and the date picker under both appearance preferences, palette and contrast, encrypted credential changes and forgetting, extracted name, profile edit access, automatic save, pull gesture replay, cancel, future session discard, denial, expiry, restart and offline reopening. The official login form and physical haptics remain participant checks.

Galaxy A52s API 34 · Installed 0.8.0 over 0.7.0 on the primary profile without clearing data. SHA-256 matched the verified APK and Android reported a successful cold launch. The emulator returned to light mode with airplane mode off before shutdown.

## Student experience redesign · Phase 1

The main debug build is at `app/build/outputs/apk/debug/app-debug.apk`. Upgrade the dedicated Pixel emulator from 0.8.0 without clearing app storage. Target instrumentation explicitly at the emulator. Check first launch, saved account selection, hidden legacy and demo records, synced name and USN fallback, refresh, offline reopening, profile actions, sign-out and the four navigation destinations. Use only synthetic fixtures. Earlier manual profile and external portal shortcut exercises are historical.

14 December 2026 · 0.9.0 (19). Pixel 6 API 37 upgraded from 0.8.0 with data retained. The first run exposed an incorrect hardcoded semester assertion in the unnamed-student fixture. The revised test checks the saved semester against the UI and verifies that the fallback USN appears once. All 16 instrumentation tests then passed in airplane mode. Restored emulator connectivity. Five account model tests and 40 JavaScript tests passed. Gradle reused the nine passing course lab JVM tests. Debug builds, release Kotlin compilation and APK signature verification passed. Debug lint reported 0 errors and 18 warnings. No physical install or live login performed.

Galaxy A52s · Updated in place from 0.8.0 to 0.9.0. APK hash matched and cold launch succeeded. Preserved the installed build at `app/build/verified/0.9.0/app-debug.apk`.

## Student experience redesign · Phase 2

Target the dedicated emulator with synthetic records. Check upgrade from the previous schema, preservation of attendance and marks, scheduling and overlap handling, calendar navigation, account and semester separation, duplicate imports, corrections and offline reopening. Verify the standalone course lab still builds because it consumes the main app's Room sources. The main debug build path is `app/build/outputs/apk/debug/app-debug.apk`.

0.10.0 (20) · Signed debug APK at `app/build/outputs/apk/debug/app-debug.apk`. Pixel 6 API 37 passed all 19 instrumentation tests in airplane mode after correcting the test's accessibility labels, calendar gesture timing, keyboard handling and synthetic semester context. The migration test created a version 1 database, opened it with version 2 and verified saved records. The UI suite exercised weekly swipes, month selection, adding, editing and deleting classes, overlap validation, refresh, offline reopening and account isolation. Airplane mode was restored to off. Release Kotlin compilation, debug assembly, signature verification, 12 app JVM tests and 40 JavaScript tests passed. The standalone course lab built and its nine passing JVM results were up to date. Lint reported 0 errors and 18 warnings. Physical upgrade to 0.10.0 and live portal behaviour remain untested.

Galaxy A52s · 0.10.0 (20) installed over 0.9.0 without clearing app data. SHA-256 matched and Android confirmed cold launch. Local copy at `app/build/verified/0.10.0/app-debug.apk`. Live portal and private data were not inspected.

## Student experience redesign · Phase 3

Use synthetic records on the dedicated emulator. Exercise Home links, Courses and Marks navigation, attendance filtering, multiple sessions per day, calendar navigation and offline reopening. Check exact boundary arithmetic including 17 of 20 at 85%, a 100% target with prior absences, missing counts, zero conducted, incompatible weights and unreachable goals. Verify changing a simulation leaves academic records and the timetable intact. Main debug output at `app/build/outputs/apk/debug/app-debug.apk`.

Phase 3 chart check · Pixel 6 API 37 in airplane mode passed the ten-subject synthetic UI test. It checked the first-name greeting, attendance bar selection, pending marks and horizontal scrolling to the tenth subject with both the original and scaled score. JVM checks covered 75% and 85% boundaries, missing values, published zeroes and differing maxima. No private student information was inspected.

### Portal connection and haptics

Check the native connection form with synthetic inputs in both appearances. Verify secure windows, calendar dismissal, empty submission validation and no saved account on invalid input. Check major enabled actions for single feedback and disabled controls for silence. Hardware feel and the system haptic preference require physical confirmation. Do not capture login screens or actual portal data.

### Automatic semester saves and advance entries

Use fictional portal fixtures. Verify a complete, confirmed import returns to Home without a review step even with future attendance. Verify future present and absent statuses, same-day slots, all-future courses, date rollover without network access, corrections, duplicate imports, published percentages and timetable preservation. Test missing and conflicting semesters, identity mismatch, incomplete data and late denial with no replacement of previous records. Recheck manual date validation and the standalone lab build.

Phase 3 course UI checkpoint · Both Phase3CoursesUiTest scenarios passed on the offline Pixel 6 API 37 emulator with synthetic records before the subsequent wording change from official threshold to default target. They covered course type filters, both attendance benchmarks, session history, goal projections, reset, offline reopening and account separation. Repeat on the combined build.

Pixel 6 API 37 · Four targeted onboarding and haptic instrumentation checks passed in airplane mode after giving each form mode its own scroll position and supporting upward test scrolling. Covered 160% font scaling, light and dark modes, invalid submit, secure window, date picker, enabled and disabled taps, feedback opt-out and no additional feedback on recomposition. These checks observe haptic dispatch. The physical sensation remains unverified.

0.11.0 (21) · Verified debug APK at `app/build/verified/0.11.0/app-debug.apk`, identical to the build at `app/build/outputs/apk/debug/app-debug.apk`. Signature verified and SHA-256 matched the Pixel 6 API 37 emulator. The combined offline run passed 27 of 28 tests. The week swipe test was sensitive to month collapse animation. Moving the gesture before expansion passed the remaining test on a separate rerun with the same app APK. No subsequent single full run. Airplane mode was restored to off. Automatic saves, advance sessions, rollover, replay, corrections, failed resolution, identity and incomplete roster handling passed. Main and lab JVM suites passed 31 and 9 tests respectively. All 40 JavaScript checks passed. Debug assembly, release Kotlin compilation and app lint passed with 0 errors and 18 warnings. The standalone lab built. No live login, physical haptic check or Galaxy install of this build.

Galaxy A52s · Updated 0.10.0 to 0.11.0 (21) in place. The installed SHA-256 matched the verified APK. Android reported a successful cold launch and a running process. No live account or haptic testing performed.

## Student experience redesign · Phase 4

Use fictional accounts only. Check a split student name label through automatic sync and reopening, ambiguous names and account isolation. Check both graphs through the tenth course. Verify that the calendar, target presets and what-if controls remain reachable without a benchmark panel or remaining-class field. Compare an estimated result with the original portal percentage after reopening. Check pending, zero and published finals, numbered test columns, two and three test scenarios, assignments, unsupported components and unreachable targets. Retain the original maximum on non-50 courses. Build output at `app/build/outputs/apk/debug/app-debug.apk`.

0.12.0 greeting checkpoint · Pixel 6 API 37 emulator in airplane mode passed the synthetic automatic semester resolution test with a split student label and first-name greeting. The check also exercised identity failures, corrections and failed imports. The app passed 31 JVM tests after a nonincremental rebuild. The lab passed nine JVM tests, debug assembly and lint before the numbered CIE parser adjustment. All 42 JavaScript checks passed including numbered components, missing finals and unambiguous name layouts. These checks precede combined UI verification.

Phase 4 resume checkpoint · Pixel 6 API 37, airplane mode. The synthetic marks detail and ten-subject chart checks passed. Verified two and three tests, best two of three, direct sum, published zero, assignment estimates, an unreachable target and unchanged saved data after reopening. An older test tapped the Theory badge on a course instead of the filter. Restricting the selector to checkable filters passed both course tests on rerun, including conflicting percentages, missing counts, zero classes, calendar and offline isolation. All 42 JavaScript tests passed.

Phase 4 · 0.12.0 (22) at `app/build/verified/0.12.0/app-debug.apk`. The offline Pixel 6 API 37 run passed 28/29 before updating a stale component assertion. On the final build, both that portal navigation test and Phase4MarksUiTest passed. The final marks adjustments passed 41 app JVM tests. Lab assembly, lint and nine JVM tests passed. Release compilation and app lint (0 errors, 21 warnings and one hint) preceded the last marks refinements. No physical install or live account check.

## Student experience redesign · Phase 5

Build 0.13.0 (23) at `app/build/outputs/apk/debug/app-debug.apk`. Upgrade over 0.12.0 on a dedicated offline emulator. Verify Room migration, duplicate writes, edits, offline reopening, completion, deletion, invalid dates and times, foreign-course rejection and isolation after duplicate and corrected imports. Exercise Agenda, Week, Done and Home with fictional items. Check today's upcoming window and explicit date selection across a year boundary. Rerun lab compilation and tests because it shares Room. System notifications are deferred.

0.13.0 (23) · Signed debug copy at `app/build/verified/0.13.0/app-debug.apk`. APK signature verified and the installed Pixel 6 API 37 emulator SHA-256 matched. Passed 42 app and 9 lab JVM tests, 42 JavaScript checks, app and standalone lab assembly, release Kotlin compilation and lint. App lint reported 0 errors, 21 warnings and one hint. The full airplane-mode run passed 27/30, including the expanded Week save and delete scenario and both Room upgrades. Portal cancellation, timetable refresh and attendance detail checks timed out. No physical install, physical haptic verification or live account access.

All three timeouts passed together on an isolated rerun with the same installed APK after the builds finished. All 30 tests passed across runs. No single clean 30-test run.

Galaxy A52s · Installed `app/build/verified/0.13.0/app-debug.apk` over 0.11.0 without clearing app data. Confirmed version 0.13.0 (23), matching SHA-256, successful cold launch and a running process. No live sync, screen inspection or physical haptic check.

## Student experience redesign · Phase 6

Target 0.14.0 (24). Use a dedicated emulator with synthetic plans. Check opt-in, permission denial and disabled channels, timed versus untimed items, edits, completion, deletion, reboot and clock changes, account switches and sign-out. Check notification taps, lock-screen privacy, offline reopening, large fonts, accessible labels and reduced motion. Repeat JVM, Android, release compilation and lint checks. Record physical delivery and haptic results separately if tested.

### 0.14.0 (24) · Navigation glass and timed reminders

Debug output `app/build/outputs/apk/debug/app-debug.apk`. Distribution copy `app/build/verified/0.14.0/app-debug.apk`. Verified the app signature, package version and SHA-256 against the Pixel 6 API 37 emulator. All 51 JVM tests and seven focused Android checks passed. The glass test uses a generated color boundary behind the dock. A pixel 4 dp from the rim sampled the region below a 9 dp boundary and switched back after moving the boundary to 26 dp, in both light and dark themes. Visually inspected the synthetic Home page with text beneath the bar and the Planner at 160% font size. The UI tests use simulated notification permission states. The alarm test checks Android pending-intent creation and cancellation. No real sleep, reboot, lock-screen, live account, physical vibration or physical GPU test.

Final check · The full offline suite passed 36/37. The synthetic glass test read a neutral pixel before rendering settled. Replaced its accessibility-idle wait with a measured-layout and rendered-frame check in the instrumentation APK only. It passed standalone and in an 11/11 rerun including preceding onboarding, reminder and appearance tests plus the Phase 6 UI tests. All 37 passed across runs on the same app APK. Release Kotlin compilation, debug lint (0 errors, 21 warnings, 1 hint) and 42 JavaScript checks passed. No phone install of this version.

### 0.14.1 (25) · Dashboard refinement

Use synthetic accounts with and without a first name. Check the greeting appears once, the semester remains in Profile and the chart detail appears on selection. For 14/20, 16/20 and 33/37 expect 4 attendances to reach 75%, 7 to reach 85% and 1 permitted absence at 85%, respectively. Check 75% and 85% exactly, conflicting percentages, missing counts and future entries. Confirm Planner and Profile share one notification setting in light and dark themes, with larger text and with permission denied.

Verification · Debug and Android test APKs built, release Kotlin compiled, 55 JVM tests and 42 JavaScript tests passed. Debug lint reported 0 errors, 21 warnings and 1 hint. The offline Pixel 6 API 37 emulator passed 35/37 on the first run. The course test timed out after changing tabs and the Planner test could locate the bell but failed to click its exact label. Added a wait for the attendance chart and activated the accessible switch directly. Removed the redundant band from course detail and an unused hint resource. All five course and Planner tests passed on the rebuilt APK. The other 32 tests were not repeated on that build. Notification permissions were simulated. No live portal, physical device, vibration or real alarm delivery test.

Signed debug APK at `app/build/outputs/apk/debug/app-debug.apk`, preserved as `app/build/verified/0.14.1/app-debug.apk`. SHA-256 matched the installed emulator package, `797745a82e63ec00803857978dcde93f9df12be7fbc3c6f95bce593f609dfe8d`.

### 0.14.2 (26) · Student name recovery

On the offline Pixel 6 emulator, run PortalDashboardTest with the synthetic account. First save an unnamed semester. Replay the same courses with an uppercase student name stacked above its ID next to an image. Check that the greeting shows only the first name, Profile shows the full name and Room preserves the course records. Verify a later labelled correction, missing names, ambiguous headers, failed identity checks and offline reopening. Do not collect photos, identifiers, student screenshots or page logs. Verify the APK contains extension 2.6 and the same parser as the shared course lab.

Signed debug APK for phone update at `app/build/verified/0.14.2/app-debug.apk`, generated from `app/build/outputs/apk/debug/app-debug.apk`.

### Navigation glass · 15 December 2026

Debug APK `app/build/outputs/apk/debug/app-debug.apk`. Debug and instrumentation assembly, release Kotlin compilation, 55 JVM tests and 43 JavaScript tests passed. Debug lint reported 0 errors, 17 warnings and 1 hint before the final test-only changes.

Offline Pixel 6 API 37 emulator observation · NavigationGlassTest passed three consecutive times. The synthetic page switched from blue at 6 dp to red at 9 and 26 dp in both themes. A synthetic black/white boundary showed a blue fringe that moved away with the lens. The dark-theme hold and drag test detected the pill 2 dp above Home, then Academics, and confirmed retraction and Academics selection. The initial red-channel probe was unreliable under shadows. The final probe measures green and blue over red. No full Android suite, physical GPU, performance or live account checks.

### Sync icon and Profile footer · 15 December 2026

Debug APK `app/build/outputs/apk/debug/app-debug.apk`. Debug and instrumentation assembly and JVM tests passed. On the offline Pixel 6 API 37 emulator, the synthetic Profile test verified the footer against the installed package version and checked the credit line. The two Sync semester buttons share the same icon code. Physical layout and the full Android suite were not checked for this build.

### Home attendance shortcut and feedback · 15 December 2026

Debug APK `app/build/outputs/apk/debug/app-debug.apk` assembled successfully and installed as an update on the Galaxy A52s. ADB confirmed package version 0.14.2 and the updated installation timestamp. Emulator runs and UI tests were skipped at the user's request. The label layout, cutoff interaction and Gmail handoff were not exercised on the phone.

## Portal session reuse · retired experiment

Gecko Session Lab 0.2.0 passed 19 JVM tests, 10 Android tests and four restart phases on the offline Pixel 6 API 37 emulator. Only the synthetic persistent cookie survived the restart. The Galaxy A52s participant reported successful reuse after 30 minutes in another app and a login prompt after removing the lab from Recents and restoring the tab. The standalone project and phone installation were removed. See [the decision log](FEASIBILITY.md) for the evidence and limitations.

### Home layout and custom target · 15 December 2026

Debug APK `app/build/outputs/apk/debug/app-debug.apk`. The project wrapper built debug and Android test APKs, passed 57 JVM tests, and reported 0 lint errors, 18 warnings and 1 hint. Six debug previews compiled for light and dark at 1.0, 1.3 and 2.0 font scales. Source palette check found muted text against card surfaces at 4.83:1 light and 4.85:1 dark. Small Home actions use the lighter blue foreground token in dark mode. Preview rendering, physical-device interactions and emulator tests were not performed.

## Phases 7 & 8 · Portal timetable and Calendar of Events · 15 December 2026

- **Pre-existing merge stabilization**: Restored missing resources/stubs on `main` needed for Kotlin compilation without altering later-phase logic (`parseCustomAttendanceTarget` and `EntrySource`/`formatTimeMinute` imports in `HomeScreen.kt`, `DashboardModel.sharedDatabase`, and `phase10_history.xml` + `ic_academic_history.xml` for `AcademicChangeRuntime.kt`).
- **Offline Pixel 6 API 37 emulator instrumentation (airplane mode)**:
  - `:app:connectedDebugAndroidTest` passed 40/40 tests (0 failed, 0 skipped), including Room v1/v2/v3 → v4 migrations, partial timetable and partial COE preservation, replay, corrections, conflict rejection (`semester`, `branch`, `section`, slot `room`), account isolation, Home dated schedule + read-only modal + 2-weeks-out non-repeat + Month grid navigation, Planner Agenda/Week/Profile verification, manual entry preservation, and cold offline reopening.
  - Airplane mode was disabled and connectivity restored before emulator shutdown.
- **Skipped / limitations**: No live portal login, live student portal HTML check, physical Galaxy A52s installation, or post-phase 9–12 UI feature work was performed.


### Galaxy A52s update · 16 December 2026

Built the current checkout with the project wrapper. All 59 app JVM tests passed and the signature of `app/build/outputs/apk/debug/app-debug.apk` verified. ADB reported a successful in-place update on the Galaxy A52s at 00:46:16 local time. Version remained 0.14.2 (26). No live sync or phone UI testing was performed during installation.

### Phase 10 · 16 December 2026

The project wrapper passed :app:testDebugUnitTest, :app:assembleDebug, :app:compileReleaseKotlin and :app:lintDebug (0 errors, 23 warnings, 1 hint). Four synthetic history tests cover initial sync, replay, published zero, corrections, notification gating, account and semester isolation, duplicate writes and acknowledgement. Debug APK at `app/build/outputs/apk/debug/app-debug.apk`.

No emulator runs by owner request. No physical device install or live login. On a future device check, verify permission grant and denial, alert cancellation on sign-out, history across offline reopening, and visibility of changes under Academics → History.

### Phase 9 · 16 December 2026

The project wrapper passed :app:testDebugUnitTest (69 tests), :app:assembleDebug, :app:compileReleaseKotlin and :app:lintDebug (0 errors, 23 warnings, 1 hint). Verified the signature of `app/build/outputs/apk/debug/app-debug.apk`. Identical phone test copy at `app/build/outputs/apk/phase9/MSRITian-phase9-debug.apk`. Six synthetic timetable tests cover cancellation, corrected moves, serialization, holiday exceptions, countdown boundaries, simultaneous starts, overlap validation and profile isolation.

No emulator or phone runs. On the phone, cancel a single occurrence in Planner Week and check Home plus the following week. Restore it, reschedule to another day and reopen offline. Check that an open holiday pauses ordinary classes and that keeping one class restores its countdown.

### Semester recovery · 16 December 2026

Debug APK `app/build/outputs/apk/semester-fix/MSRITian-debug.apk` copied from `app/build/outputs/apk/debug/app-debug.apk`. Verified signature and packaged bridge/parser bytes with extension 2.8. All 49 JavaScript and 69 JVM tests passed. Debug and Android test APKs built, release Kotlin compiled and lint returned 0 errors, 23 warnings and 1 hint. Android test coverage for cancellation, confirmation and later roster reuse was compiled only. No emulator, live login or physical phone test.

### Planner gestures and refresh · 16 December 2026

Debug APK `app/build/outputs/apk/debug/app-debug.apk`. Manual checks include Academics-only pull-to-refresh, independent reminder controls, empty views in both themes, short and committed swipes, haptic feedback and read-only portal details.

All 72 JVM tests passed including three swipe tests. Debug and Android test APKs built, release Kotlin compiled, lint reported 0 errors, 23 warnings and 1 hint. Installed in place on the Galaxy A52s at 01:23:47 IST, version 0.14.2. The installed APK SHA-256 matched the signed local build. No emulator or interactive device tests ran.

### 2026-12-16 — Phone verification
Use `app/build/outputs/apk/debug/app-debug.apk` for the in-place update. Refresh Academics, check Profile timetable and event counts, compare Planner Week with the published dates and Agenda with listed events, then reopen offline. In Done swipe right, open Archive beside the bell, unarchive and verify the item returns to Done. Check Profile academic alerts and dark switch contrast. Synthetic fixture coverage includes collapsed links, desktop columns and repeated-month exam ranges.

Calendar conflict regression build at `app/build/outputs/apk/debug/app-debug.apk` includes extension 2.10. Test associated calendar references, conflicting primary labels, cached-event preservation and continued timetable sync. Confirm the live outcome via Profile after a manual refresh.

### Calendar and Archive revision
APK at `app/build/outputs/apk/debug/app-debug.apk`. Check Home date selection, event-only days in Week, event details, personal task completion by tap and swipe, and restore to Agenda. Check one-off Home classes separately from recurring Week classes. Confirm offline reopening and that imported events never trigger task reminders.

### Phase 11 · Credits, explicit eligibility, SGPA and CGPA · 16 December 2026

- **Generated APKs**: Debug APK at `app/build/outputs/apk/debug/app-debug.apk` (`apksigner verify` passed with debug cert) and instrumentation APK at `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`.
- **JVM unit tests**: `./gradlew :app:testDebugUnitTest` passed 78/78 tests (0 failed, 0 skipped), including 7 synthetic tests in `dev.msritian.credits.Phase11CreditsGpaTest` covering account/semester key isolation (scoped accounts, legacy `portal-<sem>`, `demo`, manual), non-inference of eligibility/grades from attendance/CIE/letter grades, preservation of published `0.0` vs `null`, partial vs complete published credits, BigDecimal SGPA/CGPA evaluation, out-of-scale blocking and recovery, replay/corrections, JSON codec bounds/tamper sanitization, and offline file store reopening.
- **Builds and lint**: `:app:assembleDebug`, `:app:assembleDebugAndroidTest` (compiling `Phase11CreditsGpaUiTest`, `Phase3CoursesUiTest`, and `Phase4MarksUiTest`), `:app:compileReleaseKotlin`, and `:app:lintDebug` passed with 0 lint errors, 37 warnings, and 1 hint (zero lint errors in `dev.msritian.credits`, `CourseDetailScreen.kt`, or `phase11_credits.xml`).
- **Skipped / limitations**: No emulator or physical device instrumentation runs, no live portal sign-in or record inspection, and no runtime Compose UI execution of `Phase11CreditsGpaUiTest` were performed per local-only verification scope. On a future offline emulator run, execute `Phase3CoursesUiTest`, `Phase4MarksUiTest`, and `Phase11CreditsGpaUiTest` to verify UI hook placement, dialog editing, scale switching, offline reopening, and account isolation at runtime.

### Phase 12 · Semester history, Home widget, encrypted backup/restore and PDF export · 16 December 2026

- **Generated APKs**: Debug APK at `app/build/outputs/apk/debug/app-debug.apk` (`SHA-256: 5390de688bc246b6f2896fd7e056f2e9e2b365514363597ab9efc2df35344fa6`, `apksigner verify` passed with debug cert `08d91a5f...`) and instrumentation APK at `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` (`SHA-256: 10af05c6014e1ae4533fdc3c72f0c2d87bf5ff3810015db9ce123f91d77cc66e`).
- **JVM unit tests**: `./gradlew --offline :app:testDebugUnitTest` passed **88/88** tests (`0` failed, `0` skipped), including **10 new synthetic Phase 12 tests**:
  - `dev.msritian.data.SemesterHistoryTest` (3): newest-first ordering, active/latest markers, strict account isolation (`!demo`, `isPortal`, active account token), personal-only open plan count excluding `EntrySource.PORTAL`, stale/foreign selection fallback, and `resolveSafeSemesterSwitchTarget` enforcement.
  - `dev.msritian.widget.HomeWidgetPolicyTest` (2): `DeviceLocked`/`SignedOut`/`PrivateHidden` defaults, account isolation, exclusion of `EntrySource.PORTAL` from open plan counts, omission of name/USN/DOB/marks from widget copy, and Phase 9 holiday/override countdown integration.
  - `dev.msritian.export.AcademicPdfReportTest` (2): USN excluded by default (`PdfReportOptions(includeUsn = false)`), opt-in USN inclusion, preservation of published zeroes/`Pending`/`Unavailable`/inapplicable filtering/advance attendance partition/class averages, disclaimer footer, and foreign/demo rejection.
  - `dev.msritian.backup.LocalBackupEngineTest` (3): passphrase length/blank/mismatch validation, authenticated multi-semester round-trip (`PBKDF2WithHmacSHA256` + AES-256-GCM + AAD), verification that plaintext envelopes and decrypted JSON payloads exclude USN/DOB/cookies/sessions (carrying only salted `usnVerifier`), and rejection of wrong passphrase, ciphertext tampering, AAD tampering, foreign USN, and demo/foreign profiles.
- **Builds and lint**: `./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest :app:compileReleaseKotlin :app:lintDebug` passed (`0` lint errors, `37` warnings, `1` hint), compiling `app/src/androidTest/java/dev/msritian/ui/Phase12FeaturesTest.kt` (Room backup/non-destructive restore & foreign rejection, valid Android `%PDF-1.` generation, manifest `MsritianHomeWidgetProvider` receiver resolution, widget opt-in isolation, and Room `observeAccountSemesterHistory`).

### 16 December 2026 · Dashboard, Settings and lab targets

Debug APK at `app/build/outputs/apk/debug/app-debug.apk`. Debug and instrumentation assembly and release Kotlin compilation passed. All 72 JVM tests and 49 JavaScript tests passed. Debug lint reported 0 errors, 34 warnings and 1 hint.

Pixel 6 API 37 emulator in airplane mode, synthetic records and loopback fixtures only. Seven focused Android tests passed across runs. Covered course filtering, attendance simulation, marks scenarios, the 30 + 20 lab, Profile and Settings, theme and sign-out, reminders at larger text sizes, swipes, Archive, agenda date selection, dated events, recurring classes and offline reopening. An early position assertion read the outgoing course title during the slide. The final check waits for the detail header to disappear and compares row positions without scrolling. Both Android Back and the course back button restored the tenth course. Edit login returned to the same Settings position.

No full instrumentation run, physical-device or live portal checks. Check switch feedback and slide smoothness on hardware, especially with reduced motion. Confirm pulling down on course details does not sync and the overview still refreshes. Verify the live lab labels and that date overrides still save with the revised action spacing.

### Combined dashboard and Phase 11–12 build
The combined debug artifact is saved at `app/build/verified/1.0.0/MSRITian-v1.0.0.apk`. The app version is 1.0.0 (27), with extension 2.11. Prior device results cover separate builds. Recheck the Settings tools, course transitions, lab with unavailable components and optional secondary verification on the combined build.

## v1.0.1 (28) · Optional secondary verification

Debug APK at `app/build/verified/1.0.1/MSRITian-v1.0.1.apk`. Extension 2.12.
Private device check pending. Confirm the selected method, one submission and dashboard arrival. Do not record digits or page content. Test cancellation separately. No unattended retries.

Local checks passed for 31 JavaScript tests, JVM tests, debug and instrumentation APK assembly, release Kotlin compilation and APK signature. Lint completed on rerun. No device or live portal verification for this build.

## v1.0.2 (29) · Saved verification details

Debug APK at `app/build/verified/1.0.2/MSRITian-v1.0.2.apk`. Check upgrade from a two-field account, saving, reopening, removal, cancellation during the pause and account isolation. Live portal acceptance remains a private check. Report only the outcome.

Passed 91 JVM and 31 JavaScript tests, release Kotlin compilation, debug APK signing verification and lint. Offline Pixel 6 API 37 passed two focused instrumentation checks for encrypted account storage, reopening and clearing, and onboarding at large font size. Physical sync and delayed submission remain unverified.

## v1.0.3 (30) · Merged dashboard and sync

Debug APK at `app/build/verified/1.0.3/MSRITian-v1.0.3.apk`, extension 2.13. On device check Academics tab entry, course transitions, widget sizing and cancellation before five seconds. Live portal verification and Exam History require a user-initiated sync. Record outcomes only.

Final build passed 92 JVM tests and 54 JavaScript tests across the labs. Seven offline Pixel 6 API 37 instrumentation tests passed across encrypted accounts, onboarding, backup, PDF, widget, Settings and Academics navigation. Release Kotlin compiled and debug lint completed with 0 errors, 42 warnings and 2 hints. APK signature and bundled bridge verified. No physical install or live login performed.

Participant report · Sync succeeded with the five-second pause on v1.0.3. Older APKs and intermediate builds were removed. Earlier build paths are historical.

## v1.0.4 (31) · Compact on-device release

Build a personal upgrade using `./gradlew -PcompactApk=true -PlocalUpgrade=true :app:assembleRelease`. The local signing flag is only for the same local signing key used by the previous personal installs. Leave it unset for an unsigned release. Keep v1.0.3 available. Do not clear data for upgrade tests.
Verified APK path: `app/build/verified/1.0.4/MSRITian-v1.0.4.apk`. Compare application ID, certificate, extension, package directory and startup on the ARM64 emulator. Use only offline synthetic login data.

Pixel 6 API 37 ARM64 emulator, airplane mode. Package directory via du -sk was 213868 KiB for v1.0.3 and 294592 KiB for compact debug v1.0.4 after an in-place update. These measurements exclude separate app data.

Verified the APK at the path above. Release build, debug instrumentation assembly, 92 JVM tests and release lint (0 errors, 40 warnings and 2 hints) passed. Signature matches v1.0.3, alignment passed and the release extension and shared scripts matched source. On the offline Pixel 6 API 37, compact debug passed denial recovery. The semester test timed out during the build and passed on isolated rerun. The optimized release replaced compact debug, retained the synthetic account from v1.0.3, opened Home and launched private portal sync offline. Release base APK and extracted libraries occupied 273372 KiB excluding oat and app data. No live sync, phone installation or full instrumentation suite.

## v1.0.5 (32) · Portal sign-in feedback

Compact local APK path: `app/build/verified/1.0.5/MSRITian-v1.0.5.apk`.
Check the sign-in screen and Show portal action using synthetic UI tests. Private follow-up: confirm an opted-in login covers the waiting period, a returned login form is visible, Show portal cancels pending submission, and manual-only verification remains visible. Expect the existing verified-account and academic read screens after dashboard arrival. Do not capture credentials or portal content.

Release build, signature, alignment and packaged extension verified. 92 JVM and 31 bridge/parser tests passed. Release lint reported 0 errors, 40 warnings and 2 hints. Offline Pixel 6 API 37 initially had a system UI ANR blocking both tests. On rerun the sign-in composable and manual exit test and the synthetic semester-sync/navigation test passed. No live authentication or phone installation.

Galaxy A52s · v1.0.5 installed over v1.0.4, confirmed version code 32. Live sign-in overlay behavior unverified.

## v1.0.51 (33) · Unified sign-in stage

Compact local APK path: `app/build/verified/1.0.51/MSRITian-v1.0.51.apk` (`SHA-256: eb3930e760b806d7095795db43996f7c2a484330762c253bad4a2db956892df9`). Fallback `v1.0.5` build remains preserved at `app/build/verified/1.0.5/MSRITian-v1.0.5.apk`.
Debug APK path: `app/build/outputs/apk/debug/app-debug.apk`.

Checks observed:
- JavaScript bridge/parser tests (`node --test app/src/test/js/*.mjs`): 31/31 passed (before final Kotlin test-only edit; no JS files changed afterward).
- App JVM unit tests (`:app:testDebugUnitTest`): 92/92 passed, 0 failed, 0 skipped.
- Lint: `:app:lintRelease` reported 0 errors, 42 warnings, 2 hints; `:app:lintDebug` reported 0 errors, 38 warnings, 2 hints.
- Release APK (`./gradlew --offline -PcompactApk=true -PlocalUpgrade=true :app:assembleRelease`): `apksigner` matched `v1.0.5` cert (`08d91a5f...`), `zipalign -c -v 4` passed, packaged `assets/extension/{bridge.js,parse.js,manifest.json}` matched source byte-for-byte.
- Offline Pixel 6 API 37 emulator (airplane mode):
  - `PortalOnboardingAndHapticsTest`: 5/5 passed, covering `signingInUsesUnifiedStageScreenWithoutShowPortal` (verifying `PortalStageScreen` `SIGNING_IN` → `VERIFYING_ACCOUNT` → `READING`, absence of `Show portal`, and `Cancel`) and `portalSyncActivitySignInCancelBackAndFallback` (verifying live `PortalSyncActivity` `SIGNING_IN` keeps `GeckoView` attached behind the overlay, system Back and `Cancel` stop the session into `PortalCancelledScreen`, and the timeout fallback reveals the hidden `GeckoView` portal).
  - `PortalDashboardTest`: 7/8 passed; `homeCalendarTimetableCrudOverlapRefreshAndIsolation` failed waiting for `Wed 23 Dec` after the Home week-pager swipe both in the combined run and in isolation.
  - Compact signed release upgrade `v1.0.5` (`32`) → `v1.0.51` (`33`): installed in place and cold-launched cleanly (`TotalTime: 744 ms`, process alive after 3 s).
- Galaxy A52s (SM-A528B): installed `app/build/verified/1.0.51/MSRITian-v1.0.51.apk` in place over `v1.0.5` (`32`), confirmed `versionCode=33` / `versionName=1.0.51`, matching installed `base.apk` SHA-256 (`eb3930e760b806d7095795db43996f7c2a484330762c253bad4a2db956892df9`), `am start` succeeded (`WaitTime: 3051`), and process remained alive after 3 s. No live portal sign-in or screen content was inspected. Participant subsequently reported that `v1.0.51` is working on the phone (live screens and cancel/fallback paths were not independently inspected).
- Skipped / blockers: Live portal authentication was not independently verified, and non-portal instrumentation suites (`Phase*`, `PortalImportTest`) were not run in this session.

## v1.0.6 (34) · Local DdddOCR CAPTCHA automation

Verified offline on `Pixel_6` AVD (`sdk_gphone16k_arm64`, airplane mode enabled) and macOS host after final code edits:

- **GeckoView extension & parser tests** (`node --test app/src/test/js/*.mjs`): **32/32 passed** (`0` failed, `0` skipped), including `securityCodeProbe extracts data URL or canvas PNG and submitSecurityCode types human-like and submits once`.
- **Kotlin JVM unit tests** (`./gradlew --offline :app:testDebugUnitTest`): **97/97 passed** (`0` failed, `0` errors, `0` skipped) across 20 test classes, including `DdddOcrProcessorTest` (`5/5`).
- **Android Lint** (`./gradlew --offline :app:lintDebug` and `-PcompactApk=true -PlocalUpgrade=true :app:lintRelease`): **0 Errors**, **0 Fatal** (`38` warnings, `2` hints; `0` issues in new OCR files).
- **Offline `Pixel_6` emulator instrumentation**:
  - `DdddSecurityCodeRecognizerTest`: **2/2 passed** (`0.552s`) — verified `TelemetryInitializer` removal, `ACCESS_NETWORK_STATE` retention, and real on-device dual-model ONNX inference on synthetic PNG, JPEG, transparent-alpha PNG, and abstention on blank/invalid/tiny inputs.
  - `PortalAccountTest`: **1/1 passed** (`0.222s`).
  - `PortalOnboardingAndHapticsTest`: **5/5 passed** (`31.425s`).
  - `PortalDashboardTest`: **7/8 passed**, `1` failure (`homeCalendarTimetableCrudOverlapRefreshAndIsolation`: timed out waiting for `Thu 24 Dec`).
- **Compact R8 release build & upgrade verification** (`-PcompactApk=true -PlocalUpgrade=true :app:assembleRelease`):
  - Generated APKs: `app/build/outputs/apk/release/app-release.apk` (copied to `app/build/verified/1.0.6/MSRITian-v1.0.6.apk`, `123,925,256` bytes, matching `mapping.txt.gz`) and `app/build/outputs/apk/debug/app-debug.apk` (`268,767,547` bytes).
  - `apksigner verify --print-certs`: signer SHA-256 `08d91a5f0ab6c29eb5d5b3ba5c68548c522d53c27e3d22b6e486256b615b4bef` (matches `v1.0.51`); `zipalign -c -v 4` passed.
  - Merged release manifest contains no `TelemetryInitializer`; `mapping.txt` preserves all ORT JNI classes (`ai.onnxruntime.TensorInfo`, `NodeInfo`, `OrtException`, `OnnxTensor`, etc.).
  - Packaged `assets/extension/{bridge.js,parse.js,manifest.json}`, `assets/ocr/{common_old.onnx,common_int8.onnx}`, and `assets/licenses/DdddOCR.txt` verified byte-identical to source prior to final Kotlin-only lint cleanup; asset files unchanged afterward.
  - In-place `adb install -r` upgrade from `app/build/verified/1.0.51/MSRITian-v1.0.51.apk` to `MSRITian-v1.0.6.apk` (`versionCode=34`) and cold launch of `.MainActivity` succeeded on the Pixel 6 emulator (airplane mode restored off afterwards).
- **Unverified / Blocked offline**: Live `parents.msrit.edu` authentication against real portal CAPTCHA and invisible reCAPTCHA fields (not run offline).


## v1.0.8 (36) · Hidden auto sign-in & contrast-normalized DdddOCR

Verified offline on `Pixel_6` AVD (`sdk_gphone16k_arm64`, airplane mode enabled) and macOS host after final code edits:

- **GeckoView extension & parser tests** (`node --test app/src/test/js/*.mjs`): **32/32 passed** (`0` failed, `0` skipped), including `data:image/jpg` normalization in `securityCodeProbe`.
- **Kotlin JVM unit tests** (`./gradlew --offline :app:testDebugUnitTest`): **99/99 passed** (`0` failed, `0` errors, `0` skipped), including `DdddOcrProcessorTest` (`6/6`, covering whitespace trim and `normalizeContrast`) and `PortalBridgePolicyTest` (`3/3`, covering `LivePortalTarget.hidePortalDuringAutoSignIn`).
- **Android Lint** (`./gradlew --offline :app:lintDebug` and `-PcompactApk=true -PlocalUpgrade=true :app:lintRelease`): **0 Errors**, **0 Fatal** (`38` warnings, `2` hints; `0` issues in `Dddd*` / `SecurityCode*` files).
- **Offline `Pixel_6` emulator instrumentation**:
  - `DdddSecurityCodeRecognizerTest`: **2/2 passed** (`1.264s`) — added low-contrast faint gray synthetic CAPTCHA (`185` on `218` background) passing real on-device dual-model ONNX inference via contrast-normalization fallback.
  - `PortalAccountTest`: **1/1 passed** (`0.226s`).
  - `PortalOnboardingAndHapticsTest`: **6/6 passed** (`57.745s`) — added `portalSyncActivityHiddenOcrAndSecondaryFallbackFlow` verifying upfront `SIGNING_IN` without secondary verification, auto-reveal timeout on settled loopback page, OCR match -> manual Page 2 reveal, OCR abstention/rejection/`securityCodeUnavailable` reveal preserving saved verification, and Page 2 timeout clearing verification.
  - `PortalDashboardTest`: **7/8 passed**, `1` failure (`homeCalendarTimetableCrudOverlapRefreshAndIsolation`: timed out waiting for `Thu 24 Dec`).
- **Compact R8 release build & upgrade verification** (`-PcompactApk=true -PlocalUpgrade=true :app:assembleRelease`):
  - Generated APKs: [app-release.apk](app/build/outputs/apk/release/app-release.apk) (copied to `app/build/verified/1.0.8/MSRITian-v1.0.8.apk`, `123,927,104` bytes + `mapping.txt.gz`) and `app/build/outputs/apk/debug/app-debug.apk` (`268,765,145` bytes).
  - `apksigner verify --print-certs` (`08d91a5f0ab6c29eb5d5b3ba5c68548c522d53c27e3d22b6e486256b615b4bef`), `zipalign -c -v 4`, manifest `TelemetryInitializer` removal, `mapping.txt` ORT JNI class preservation, and `v1.0.6 -> v1.0.8` (`versionCode=36`) in-place upgrade + cold `.MainActivity` launch all passed on the Pixel 6 emulator.
- **Unverified / Blocked offline**: Live `parents.msrit.edu` login with live portal CAPTCHA image and reCAPTCHA submission (not run offline).

## Restored v1.0.8 (38)

Compact APK at `app/build/verified/1.0.8-restored/MSRITian-v1.0.8.apk`. Verified matching signer, alignment and identical bridge.js and parse.js to archived build 36. The extension manifest advances to 2.18 to refresh the installed bridge. All 32 Node tests passed. Release lint reported zero errors, 39 warnings and two hints.

101 JVM tests passed and Android test sources compiled. Galaxy A52s rejected the original lower build number. In-place installation of build 38 succeeded and the launcher opened. No portal sync or instrumentation was run during restoration.

## v1.0.10 (39) · Profile, planner, widget and cooldown

- Signed compact release at `app/build/verified/1.0.10/MSRITian-v1.0.10.apk` (123,908,268 bytes). Verified alignment and signer against v1.0.8. Packaged reader and parser match restored sources. The experimental branch was not merged.
- Offline wrapper with `-PcompactApk=true -PlocalUpgrade=true` passed debug and release assembly, Android test APK assembly, JVM tests (107 passed, zero skipped) and both lint variants (zero errors, 41 warnings and two hints each). Boundary checks cover 299,999 ms versus 300,000 ms, no prior sync, manual and batch schedules, eligibility and weighted forecasts.
- Manual follow-up on a physical device: resize the widget across launcher sizes, check glass contrast, compare the selected group on Home to the full Week view, and verify the countdown Toast after a successful user-initiated sync. No live portal access. The initial offline Pixel 6 run passed both focused GPA and Profile tests after correcting the test database reopen. The final Profile styling revision skipped emulator testing at the participant’s request.
- Galaxy A52s accepted the final v1.0.10 build 39 in place over v1.0.8 build 38. Verified installed version, successful main activity launch and running process. No private screens captured.

## v1.0.11 (40)

Signed compact release at `app/build/verified/1.0.11/MSRITian-v1.0.11.apk` (123,906,536 bytes). Offline release assembly, 107 JVM tests and Android test source compilation passed. Release lint reported zero errors, 41 warnings and two hints. Verified alignment, package version, unchanged portal scripts and matching v1.0.10 signing certificate. No emulator or instrumentation runs requested. Header alignment, icon appearance and GPA visibility transitions remain visual checks.
Galaxy A52s accepted the in-place update from 1.0.10. Verified installed version 1.0.11 (40), successful MainActivity launch and running process. No portal sync initiated.

## 18 December 2026 · Unreleased animation-only check

Compiled debug and Android test APKs only. The offline read-only Pixel 6 emulator ran only Phase3CoursesUiTest#courseAndGpaSlideInAndBack with synthetic data. An initial pre-draw sample saw the unplaced page at zero. Sampling after drawing and retaining repeated positions verified both directions for both pages twice (10.664 s and 10.202 s). This checks travel, direction and resting position, not physical frame pacing. No other emulator tests, phone installation, live sync, version change or release assembly.

## v1.0.12 (41) — 2026-12-18

Signed release at `app/build/verified/1.0.12/MSRITian-v1.0.12.apk`. All 107 debug unit tests passed. Release lint reported 0 errors, 41 warnings and 2 hints. Alignment and signing checks passed. Certificate and packaged bridge.js and parse.js match v1.0.11.
Galaxy A52s in-place upgrade from v1.0.11 succeeded. Android confirmed v1.0.12 (41), successful launch and running process after two seconds. No emulator or live sync checks in this phase. UI review pending.
Marks page revision uses the same signed APK path and version above. All 107 unit tests passed and Android test sources compiled. No emulator run.
Marks revision installed in place on Galaxy A52s. Launch succeeded and the process remained running after two seconds. Animation not visually checked.
Settings transition and sign-out preference revision uses the same verified v1.0.12 APK path above. 107 unit tests passed. Signing and alignment verified.
Installed in place on Galaxy A52s and confirmed successful launch. No emulator, live sign-out, sync or visual transition checks.

## Standalone project cleanup · Android 1.0.12

Local checks passed with 32 Node tests and 116 JVM tests, including nine fixture policy tests. Release lint and both APK assemblies completed. The compact local upgrade build at `app/build/outputs/apk/release/app-release.apk` contained the same extension scripts and manifest as the verified 1.0.12 build. All 22 synthetic HTML pages were present in `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` and absent from the release. Tests specific to the retired standalone activities are no longer part of the checkout. No emulator, phone, portal or iOS checks were run.

## v1.0.13 (43) — 2026-12-18

Participant phone screenshots on One UI Home (`5×6` grid) showed the **To-do** widget rendering cleanly in both `4×2` empty (`"All caught up"`) and populated (`"7 open"`, overdue row in red) states, while **MSRITian timetable** showed `"Couldn't add widget."` at `4×2` and rendered only when resized to `2×2` (`renderCompact`) because `renderListWidget` and `bindTimetableRowRemoteViews` called non-`@RemotableViewMethod` `setClickable` / `View.setAlpha(float)` (plus nullable chevron `PendingIntent`). Replaced those with `setBoolean("setEnabled", ...)`, `ImageView.setImageAlpha(int)`, no-op `delta = 0` disabled `PendingIntent`s, and `TextView.setTextColor` dimming (45% alpha), and bumped `versionCode` to `43`.

Signed compact release built at `app/build/verified/1.0.13/MSRITian-v1.0.13.apk` (from `app/build/outputs/apk/release/app-release.apk`, `123,949,345` bytes, SHA-256 `568edd237ad9fa6333f91219ec129ed6e9029a2d9b92cf3e808b9c326053f74e`, `mapping.txt.gz` archived alongside) with `versionCode='43'` and `versionName='1.0.13'`. Passed `32/32` Node.js tests, `129/129` JVM unit tests (including `TodoWidgetPolicyTest` and `HomeWidgetPolicyTest`), debug Android test assembly (`app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`, `873,347` bytes, SHA-256 `edeab37cf2a744ca1cf827201c5905705917295841e8217c865b07c84d3f4200`), R8 release assembly, `apksigner` (`08d91a5f0ab6c29eb5d5b3ba5c68548c522d53c27e3d22b6e486256b615b4bef`), `zipalign -c 4`, and `:app:lintRelease` (`0` errors, `41` warnings, `2` hints). `:app:connectedDebugAndroidTest`, on-device verification of the fixed `4×2` Timetable widget, and live portal checks remain open pending phone update.

## Planner completion and Archive · 18 December 2026

Local checks passed for 32 JavaScript and 131 JVM tests, Android test assembly, release assembly and release lint (0 errors, 44 warnings, 2 hints). The two widget row parents flagged by lint let the launcher keep its list child while RemoteViews shrinks the inner row. Generated APKs are at `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` and `app/build/outputs/apk/release/app-release-unsigned.apk`.

Offline Pixel 6 API 37 emulator · Synthetic Room batch and widget preview tests passed. The Planner UI test timed out on the initial Home greeting before reaching Planner. Changed the launch wait to target the tab and rebuilt the tests. Further emulator runs were skipped at the owner's request. Launcher animation, physical haptics, TalkBack and reduced motion remain unverified.

Planner phone upgrade · Signed compact 1.0.13 (43) at `app/build/outputs/apk/release/app-release.apk` with SHA-256 `fdcfec00a4e2b1a4ff582c47fa1cc132b813248dd219d40f6009fe45a2f3d668`. Signing certificate matches the earlier 1.0.13 build. Alignment verified.

### Forecast persistence and Planner springs

Run the JavaScript and JVM suites, Android test assembly, release assembly and lint. The synthetic history parser checks labeled earned credits. The store test reopens SEE marks including zero and verifies course credit edits and account isolation. Phase11CreditsGpaUiTest now targets an already expanded course and checks that the selected SEE goal reopens.

Phone check · Built a temporary isolated APK at `/private/tmp/ms-motion/probe.apk` with a synthetic Planner activity. The final two ten-action samples at 120 Hz alternated completion and restore through Compose accessibility actions. All toggles succeeded, with 29 of 2,259 frames exceeding their individual Android deadlines. Removed the temporary package. The regular phone installation was unchanged. No emulator runs. Physical swipes, reduced motion, the custom target dialog, dark delete dialog, live history and launcher feedback still need end-to-end checks.

### 1.0.14 (44) · Phone upgrade

Signed compact APK at `app/build/verified/1.0.14/MSRITian-v1.0.14.apk` with SHA-256 `83def266dce0ff8fe48a02ab9d0bf78212159543e9b6d11226141cc0461324d6`. Alignment and signature verified against the previous local signing certificate.

### 1.0.14 (44) · Attendance and capture update

Signed compact APK at `app/build/verified/1.0.14/MSRITian-v1.0.14-update.apk` with SHA-256 `5b2fe6958b226380563f9c9e3f19f6802729a5529e24cc17a52bfc34e8142851`. Verified alignment and signing certificate. 134 JVM tests and 32 JavaScript tests passed. Android test APK assembled. Emulator tests skipped at owner request.

### 1.0.15 (45) · In-app sync

Signed compact APK at `app/build/verified/1.0.15/MSRITian-v1.0.15.apk` with SHA-256 `71f4a608a50c5ea7ce90204d6415ea2cee9487645dc63459ee68d900d8a3dcbc`. Verified 16 KB alignment, signature and matching certificate with the v1.0.14 update. The packaged extension contains bridge.js, parse.js and manifest.json. No synthetic fixture directory was present. 137 JVM and 41 JavaScript tests passed. Android test APK assembly and release lint passed with 0 errors, 42 warnings and 2 hints.

Galaxy A52s, Android 14 · Separate temporary debug package with synthetic data and loopback only. Verified Home to Academics touch during refresh, manual verification in the same session, close and return, synthetic success and dismissal, first-sync cancel and timeout, haptic settings, navigation glass and reminder manifest. The final 64 dp pill averaged 118.4 fps over two seconds on Home using intended vsync timestamps. The completion test injects stages and a successful activity result. It does not exercise a live save. No live account, TalkBack, reduced-motion device run, sustained frame benchmark or tactile strength verification. Removed test packages. Subsequently installed the signed upgrade over v1.0.14 in place. Android reported v1.0.15 (45).

### 1.0.15 (45) · Sequential sync fix

Signed compact APK at `app/build/verified/1.0.15/MSRITian-v1.0.15-sequential.apk` with SHA-256 `fc0d726bf7e7318e22b9504af8eafe9833bc52cb89208d9cb0b349f1228f6870`. Verified 16 KB alignment, original signing certificate, version and packaged bridge. The original APK remains unchanged.

41 JavaScript and 137 JVM tests passed. Synthetic reads peaked at one active request with legacy pairing flags. A simulated timetable disconnect stopped subsequent requests. Android test APK and release assembly passed. Release lint reported 0 errors, 36 warnings and 2 hints. No installation, device tests or live portal requests.

### 1.0.15 (45) · Glass pill and sequential sync

Signed compact APK at `app/build/verified/1.0.15/MSRITian-v1.0.15-glass.apk` with SHA-256 `25a606be0b51b64bee9d68c0e2689fa6ade4cae89f07d9347e66c4146dae3d84`. Verified version, signature, matching certificate, 16 KB alignment and packaged sequential bridge. 41 JavaScript and 137 JVM tests passed. Release lint reported 0 errors, 36 warnings and 2 hints.

Galaxy A52s, Android 14 · After intermittent USB disconnects, the final isolated debug app passed synthetic refresh completion and dismissal in light and dark mode via ADB. Reviewed ten synthetic dashboard frames per theme, including the transition to CIE. Removed both temporary packages. No release install or live portal sync.

### 1.0.15 (45) · Fading dot trail

Signed APK at `app/build/verified/1.0.15/MSRITian-v1.0.15-trail.apk` with SHA-256 `d4d184068962aac3dc1bb71b6ad0ed18c7d613e2d06dda0a1e710c8e9e3a4fe8`. Alignment, certificate, version and sequential bridge verified. 41 JS and 137 JVM tests passed. Release lint reported 0 errors, 36 warnings and 2 hints. Synthetic refresh completion and dismissal passed in light and dark mode on the Galaxy A52s with Android 14. Reviewed captured frames and removed temporary packages. No live sync or release installation.

### 1.0.15 (45) · Soft black glow

Signed compact APK at `app/build/verified/1.0.15/MSRITian-v1.0.15-soft-glow.apk` with SHA-256 `7cb5797ab52c703352c5fc0cbaf5ea6f2f1019c579f3fc2835012a036dd42963`. Verified alignment, version, certificate, sequential bridge and compiled glow settings. The earlier wide-glow packaging attempt failed during overlapping builds. The final soft-glow release assembled successfully. Synthetic light and dark refresh and dismissal passed on the Galaxy A52s, Android 14. Temporary packages removed. No live sync.

ADB in-place installation succeeded. Android reported 1.0.15 (45), and the installed base APK hash matched the signed artifact above.

### Predictive Back and Planner regression checks

Use a separate debug application ID and synthetic fixtures only. In Phase3CoursesUiTest run courseAndGpaSlideInAndBack (pass instrumentation argument `-e edge true` only on a gesture device), profileSettingsCalendarAndSectionGestures, portalEventSheetOwnsBack and plannerAgendaHomeAndWeekPersistOffline. Verify partial Back, quick cancellations, both edges, Back during entry and exit, toolbar Back, scroll restoration, Archive selection, the secure Edit form and all four Planner sheets. Repeat with the animator duration scale set to zero and with three-button navigation. Check keyboard cancellation, sheet drag and scrim taps separately. Restore device settings afterward.

Run PlanSwipeTest and Phase6PlannerUiTest.pendingRowsCommitWhenLeavingPlannerAndStoppingActivity. Verify independent rapid taps, an ignored repeated tap, a tab switch before the springs finish, restored tasks and notice, widget counts, immediate swipe edit and an Activity finish during completion. Check reminder reconciliation with PlannerRemindersTest. Do not infer a physical widget redraw or process-death recovery from a database assertion.

### 1.0.16 (46) · Predictive Back and Planner

Signed release path `app/build/verified/1.0.16/MSRITian-v1.0.16.apk`. Release assembly only after the version bump, at the owner's request.

Before the version bump, the synthetic Galaxy A52s (Android 14) rerun passed seven tests with predictive Back enabled, including injected edge input, cancellation, sheet dismissal, secure-window checks, Planner, widget snapshots and reminder lifecycle. After moving gesture collection directly into the handler for lint, 139 JVM tests passed and release lint reported 0 errors, 36 warnings and 2 hints. The JS suite passed 41 tests. The last phone run recorded 435 ms from release to the edit dialog appearing and passed the Planner case. Stopped instrumentation at the owner's request before the final suite completed. Removed temporary packages and restored the original predictive Back setting. Three-button, disabled-animation, physical widget redraw, separate keyboard, sheet drag and scrim checks remain unverified. No live portal request.

ADB in-place update succeeded on the Galaxy A52s. Android reported version 1.0.16 (46). APK SHA-256 `36da70b01a0f6d50dd4e59b90d6cfe5286e649ca20696b3270321c7efd3bf203`. No post-install app launch or testing.

### 1.0.16 (46) · Rightward Back from either edge

Signed update `app/build/verified/1.0.16/MSRITian-v1.0.16-right-back.apk` matched the prior signing certificate and passed alignment. 139 JVM and 41 JS tests passed. Release lint reported 0 errors, 42 warnings and 2 hints. In-place installation succeeded. No device or emulator tests or app launch.

### 1.0.17 (47) · Browser fallback

Signed compact APK at `app/build/verified/1.0.17/MSRITian-v1.0.17.apk`. SHA-256 `0fce51e1b2f4e0dac9142763c2144f9d62c2c00efdae8ce78fe74f5d6cc546ce`. Verified alignment, matching signing certificate with the v1.0.16 rightward Back update, both OCR model files, both portal scripts, the browser action label and absence of synthetic fixture paths.

139 JVM and 41 JavaScript tests passed. Android test APK assembled. Release lint reported 0 errors, 42 warnings and 2 hints. No emulator, device, external browser or live portal test. For an offline device check, simulate a security failure and confirm the browser receives only the official HTTPS URL. Verify missing-default-browser feedback and that returning leaves saved records intact.

### Academics forecast entry and attendance cards

141 JVM and 41 JavaScript tests passed. The updated Android instrumentation sources compiled, including the new Marks entry, Back navigation and Profile record checks. APK assembly and device or emulator execution were skipped at the owner's request. The visual appearance requires device verification.

Academics tab return · After clearing open course details on tab navigation, 141 JVM and 41 JavaScript tests passed. The updated UI regression checks for returning from Home and Profile to the Courses and Marks overviews compiled. APK assembly and device execution were skipped at the owner's request.

Forecast card placement · After moving the compact entry below the Marks chart, 141 JVM and 41 JavaScript tests passed and Android UI tests compiled. No APK assembly or device execution.

### 1.0.18 (48) · Quick Tour and accessibility

Local signed APK destination `app/build/verified/1.0.18/MSRITian-v1.0.18.apk`. Check the certificate and package against the existing installation before using an in-place upgrade.

Run `QuickTourUiTest` in an isolated debug application ID with synthetic data. Exercise Not now, reopen, Settings replay, dialog window isolation, calendar selection and paging, the fictional GPA slider, and leaving the tour. Check the card and Skip at 200% Compose font scale in both themes. Run the focused Phase 3 course and large-text checks, Phase 4 marks calculator and Phase 11 GPA checks. A live first login and assistive-service speech and gestures require separate verification.

Verification · 141 JVM and 41 JavaScript tests passed. Debug and instrumentation APKs assembled. The signed release assembled and lint reported 0 errors, 31 warnings and 2 hints. Verified the production package ID `dev.acadence.sessioncheck`, version 1.0.18 (48), 16 KB alignment, the installed signer and the expected extension assets. The production APK excludes synthetic fixtures.

Galaxy A52s, Android 14 · The primary user upgraded in place from 1.0.17 (47). The installed APK matched SHA-256 `7ad8e92630132e15aa5bedfef2ab49c797128edc24d89c50a93b029139ae8fe7`. Android retained the original first-install timestamp. The production app was left unopened. All UI testing used a separate application ID and fictional records.

Synthetic phone verification · All six focused checks passed across runs on the same debug app APK. They covered course filters and attendance, calendar selection and month paging, compact cards at 200% text, the Marks calculator and inline Show math, the existing Credits & GPA route, and the Quick Tour dismissal, replay, modal accessibility window, slider progress action and untouched saved GPA scenarios. The first-import offer state was seeded for the test. TalkBack was off, so speech, screen-reader gestures and focus order were not verified with that service. No live portal was used.

### 1.0.18 (48) · Quick Tour refinement

The earlier signed APK and installation notes above predate this refinement. The isolated build uses the debug application ID suffix `.phase4check`. Verify the target and instrumentation IDs before running QuickTourUiTest. APK paths are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`.

Offline checks · 146 JVM tests and 41 JavaScript tests passed. Debug, instrumentation and release builds passed. Debug lint reported 26 warnings and release lint reported 30 warnings, each with two hints and zero errors. Synthetic JVM events cover eligibility, failed onboarding, retry, matching semester, edit and repeated results. No live sign-in was attempted.

Galaxy A52s · Both isolated QuickTourUiTest cases passed. The tests cover invitation dismissal, replay, calendar interaction, the ordered cues, Next, Skip, automatic Planner and widget steps, and both themes at 200% text. Courses, plans, home preferences and saved GPA state matched before and after. Captures showed the calendar cutout, changing example values, the glass rim, both swipe directions and the return to rest. Profile and Settings use secure windows and were checked through the test’s accessible labels. TalkBack speech, gesture focus and the system reduced-motion setting were not exercised. No emulator or normal installation was used.

The four additional isolated checks passed on the Galaxy A52s for course detail, large text, Marks and Credits & GPA. This brings the phone total for the refinement to six passing tests. The requested in-place upgrade uses the separately preserved compact, locally signed APK at `app/build/verified/1.0.18/MSRITian-v1.0.18-tour.apk`. The existing phone APK matched the previous signed v1.0.18 file before the update.

Upgrade observation · The certificate matched, 16 KB alignment passed, and the in-place install retained the original first-install time. The installed APK matched SHA-256 `f2d50ed522456f97c061eccb6a355f5588e46edc7358a401c8cf2349ac0b1b16`. The upgraded regular app was left unopened.

### 1.0.18 (48) · Guided navigation and Attendance tab

The local upgrade path is `app/build/verified/1.0.18/MSRITian-v1.0.18-guided.apk`. The previous tour APK is retained separately. The isolated tour now opens the Academics overview before each calculator and uses the Settings modal sheets. On the Galaxy A52s, the Attendance tab build passed all six focused checks using synthetic data. After the Planner pacing change, the revised test explicitly waits beyond the old advance interval before checking each Planner cue and pressing Next.

Final checks · Both updated tour tests passed on the isolated phone installation. All 146 JVM and 41 JavaScript tests passed. Debug and release lint had zero errors. Verified certificate and 16 KB alignment before the in-place update. Installed SHA-256 matched `24304050a5701840e14ea744d55e8162aa7e436d53778a1434ca7c3cce408575` and the first-install timestamp remained unchanged.

### 1.0.18 (48) · Credits & GPA light card

The compact signed update path is `app/build/verified/1.0.18/MSRITian-v1.0.18-light-card.apk`. Verification for this visual change uses local checks only. ADB is reserved for the requested in-place upgrade and installed APK comparison.

### Course method overrides · local 1.0.19

The isolated Samsung test uses `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` built with the offline manifest and application ID suffix `.offlineui19`. Confirm the separate package, instrumentation target and absence of INTERNET before use. The regular signed local update uses `app/build/outputs/apk/release/app-release.apk`.

The signed 1.0.19 release APK installed on the Galaxy A52s has SHA-256 `6d6da170f6b22998a7d196f230c8f654136787422e66870f8ffeabd3b17a9c23`. The isolated Marks test passed after the course override changes. The release build passed 154 JVM tests, 41 JavaScript tests, signature verification and 16 KB alignment checks. Release lint reported 0 errors, 37 warnings and 2 hints. The last debug lint run reported a separate API 33 compatibility error in debug-only SyncService. No live portal sync was exercised for this release check.

### 1.0.20 (50) · Attendance calendar and Marks refinements

Signed APK at `app/build/verified/1.0.20/MSRITian-v1.0.20.apk` with SHA-256 `1afe60cdc6e1f3ed5ff3fdae46133e0ba20bdb779df7a772f1a240b435bca1f6`. It matches the Gradle release output and the v1.0.19 signing certificate. Verified 16 KB alignment, ARM64, minimum SDK 30, target SDK 34 and the packaged portal scripts. The release APK excludes synthetic fixtures.

154 JVM and 41 JavaScript tests passed. Debug, instrumentation and release APKs assembled. Release lint reported 0 errors, 37 warnings and 2 hints. Debug lint reproduced the existing API 33 `InputStream.readNBytes` error in debug-only `SyncService`. No physical-device, emulator or live sync checks were run for this release.

### 1.0.21 (51) · Faster semester sync

Signed compact APK at `app/build/verified/1.0.21/MSRITian-v1.0.21.apk` with SHA-256 `4d679dcf054d0483224723ad38567bb4553df6dd57cb28ef17eebeb455b09b22`. Verified the upgrade certificate, 16 KB alignment, ARM64, minimum SDK 30 and target SDK 34. Checked the compiled three-second secondary delay, pairing flags, 400 ms pacing and packaged extension 2.27 against source. No timing logger, profiling payloads or synthetic assets were found in the release APK.

154 JVM and 41 JavaScript tests passed, including concurrency, pacing, cancellation and failure handling. Debug, instrumentation and release APKs assembled. Release lint reported 0 errors, 37 warnings and 2 hints. Debug lint reproduced the existing API 33 issue in debug-only `SyncService`.

**Device evidence.** On a Galaxy A52s running Android 14, two instrumented test syncs with saved verification and the final settings completed on the first attempt in 23.916 s and 23.082 s. The release removes those diagnostics. Device instrumentation and a new live sync with the release APK were not run.

### 1.0.22 (52) · In-app updates and foreground sync

Signed compact APK at `app/build/verified/1.0.22/MSRITian-v1.0.22.apk` with SHA-256 `b566a1f0131449ab4276cf4e5aac32c1c53bea21aab364bdd56ab7093e200169`. The signing certificate matches 1.0.21. Verified 16 KB alignment, package ID, ARM64, minimum SDK 30, target SDK 34, the install permission, both portal scripts and absence of synthetic assets.

158 JVM and 41 JavaScript tests passed. Debug, instrumentation and release APKs assembled. Release lint reported 0 errors, 38 warnings and 2 hints. The new warning suggests using the KTX URI helper in the installer settings link.

**Device observations.** An in-place installation on the Galaxy A52s (Android 14) reports 1.0.22, code 52. The installed base APK matches the SHA-256 above. No live sync or physical vibration check was triggered on the phone. Debug lint reproduced the existing API 33 issue in debug-only `SyncService`.

**Isolated emulator.** Six focused instrumentation checks passed on an ARM64 API 37 emulator after dismissing a system UI timeout dialog. They covered synthetic release metadata, installed-package and archive comparisons, provider access, haptic settings, the “Syncing…” pill with manual fallback and synthetic completion through “Updated” and dismissal.

**Public release check on the isolated emulator.** A temporary debug version override (1.0.20, code 50) exercised the new updater against the public v1.0.21 release. The manual check found the correct release, reported progress through 100%, verified the APK and resolved the Android installer. The downloaded SHA-256 matched the v1.0.21 record above. Installation confirmation and replacement through the Android installer were not exercised. The version override and network test were external to the checkout.

### 1.0.23 (53) · Sync error reporting

Signed compact APK at `app/build/verified/1.0.23/MSRITian-v1.0.23.apk` with SHA-256 `eca83ad3f316357a873202736482b9cb6c4a56fa381eb28171b4e28f1a0ad365`. Verified the package, version, ARM64 ABI, 16 KB alignment, both portal scripts, absence of synthetic pages and matching signing certificate with the verified 1.0.22 APK.

160 JVM and 41 JavaScript tests passed. Debug, instrumentation and release APKs assembled. Release lint reported 0 errors, 43 warnings and 2 hints. Debug lint reproduced the existing API 33 readNBytes error in debug-only SyncService.

On an isolated Pixel 6 API 37 emulator, the focused synthetic session-expiry test passed after two timeouts during compilation. It checked the secure window flag on entry, error, retry and cancellation, and read back the copied error code, stage and course position. No physical phone, live portal, full instrumentation suite or hardware screenshot shortcut was tested.
