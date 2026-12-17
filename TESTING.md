# Testing MSRITian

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

## Phase 0 launcher smoke test

Build and install as described in the [README](README.md). Open the session-check screen from Settings and confirm the instructions and button appear. Opening the portal requires a configured default browser. Verify a browser handoff opens the official HTTPS URL. Where the emulator lacks a browser or shows browser onboarding, record that separately from site availability. Press Back and confirm that reopening the launcher requires a fresh tap. The launcher has no knowledge of session state.

## Phase 1 offline checks

Build the app and instrumentation APK with `./gradlew assembleDebug assembleDebugAndroidTest lintDebug`. On a dedicated Android test device or emulator, `./gradlew connectedDebugAndroidTest` runs the repository tests. They cover duplicate demo replay, corrected and duplicate slots, rejection of future dates without data loss, profile separation, published zero, missing marks and reopening the file-backed database. Schema v1 is the first version with academic data.

For an offline smoke test, enable airplane mode and turn Wi-Fi off on a test device. Open a fresh installation and explore the demo. Check the Attendance and Marks views. Create a personal profile, save a course with optional values blank, force stop and reopen. Verify the selected profile and saved course reopen. Switch back to the demo and check that the personal course stays in its profile. The trial records below used fictional data.

- Galaxy A52s, API 34. Installed the APK over the Phase 0 build and cold-launched the dashboard.
- Pixel 6 emulator, API 37. First launch, demo, tab navigation, profile creation, manual course save, process restart, separation of personal/demo records and manual entry of a published zero passed with networking disabled.
- Both Room instrumentation tests passed on the Pixel 6 emulator.
- Android lint reported zero errors and 11 warnings, covering the API 34 target, newer tool and library versions, and two Kotlin extension suggestions in the browser launcher.

## Offline MVP test plan

- Pure calculation tests cover 33/37 ≈ 89.19% with margin 1 at 85%, exact threshold (17/20), below-target recovery (16/20 needs seven consecutive attended), zero conducted, missing or contradictory counts, and equal counted classes of different duration. Unknown weighting suppresses unqualified estimates.
- Fixture/import tests cover duplicate and corrected slots, unexpected future dates, repeated imports, differing maxima, published zero, unpublished/unavailable/inapplicable marks, and changes in published results. Invalid or partial input must preserve the prior snapshot.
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

## 0.3.1 browser handoff · 13 December 2026

The Galaxy A52s participant reported a browser-only HTTP 403 on the embedded pilot. No authenticated import was verified. After USB reconnection, adb installed the update on the Galaxy A52s, confirmed version 0.3.1 (6) and reported a successful cold launch.

Gradle assembled both APKs and lint finished with 0 errors and 11 warnings. SDK tools verified the debug signature, version 0.3.1 (6) and absence of INTERNET permission in `app/build/outputs/apk/debug/app-debug.apk`. All three instrumentation tests passed on the API 37 emulator. In airplane mode, a cold launch followed by tapping **Open portal in browser** dispatched https://parents.msrit.edu/newparents/ to Chrome. This check covered browser dispatch only. Page loading, login and physical haptics were untested.

## Browser handoff experiment · 13 December 2026

Debug APK at `app/build/outputs/apk/debug/app-debug.apk`. No release receiver. API 37 Pixel emulator, three instrumentation tests passed, debug lint 0 errors and 12 warnings including a hardcoded debug button. Chrome control handed off the exact synthetic text via Android Sharesheet. The debug dialog showed Demo received. An unrelated text intent showed Unrecognized share. Neither stores data. Galaxy unavailable via USB. Firefox and live portal untested.

For historical extension versions 0.1 and 0.2 only, run `python3 -m http.server 8766 --bind 127.0.0.1 --directory lab/firefox` and `adb reverse tcp:8766 tcp:8766`. Chrome control uses http://127.0.0.1:8766/semester.html?control with page-owned JavaScript. For the separate Firefox test load the local development extension from lab/firefox/extension and open http://127.0.0.1:8766/semester.html without the query. For extension 0.2, choose Share original or Share revision then MSRITian demo. Stop the server and remove the reverse mapping after testing.

Galaxy follow-up · Firefox 162.0 was installed. The debug APK update succeeded. Firefox requested the local control page and script over USB, both returning HTTP 200. The extension passed web-ext lint with zero warnings and errors after adding the extension ID and data collection declaration. The control page runs without an extension. Mozilla's temporary Android runner restarts Firefox, so schedule that test with the participant after ending any private session.

The participant selected MSRITian demo from the Firefox control and reported “Demo received.” ADB confirmed the receiver in front and the exact success label on the Galaxy. The fixed sample includes a published zero and a pending test. No database writes. All three synthetic script tests passed with `node --test lab/firefox/share.test.mjs`.

Extension-only trial · On the same Galaxy, Mozilla web-ext temporarily installed the local extension after user approval. The USB reverse mapping had to be restored. The participant reported a second successful receipt. Verified the Firefox page showed both the local semester URL without the control query and the share completion message. The browser was restarted to unload the temporary extension. The USB mappings and local test server were stopped. No real portal transfer or durable extension install tested.

## 0.3.2 multi-course handoff · 13 December 2026

Debug APK at `app/build/outputs/apk/debug/app-debug.apk`. Gradle assembled both APKs. Android lint reported 0 errors and 11 warnings. Four Android instrumentation tests passed on the Galaxy A52s, including rejection of incomplete, duplicate-code, altered and stale input, replay, correction and reopening a separate test database. Three Node tests passed and web-ext lint reported zero errors and warnings.

Firefox 162.0 ran temporary extension 0.2 on the local page. The participant reported the three-course preview after sharing the revision. The dashboard was foregrounded before the automated save tap, so the tap itself was not observed. After force-stopping MSRITian and cold launching, Marks displayed three demo courses, 26/30, 27/30, 0/10, 47/50 and 31/40. The phone stayed online. A previously saved demo can contain the same records. The isolated Room test establishes the write and reopen behavior. The temporary extension was unloaded and both USB mappings and the test server stopped. No actual academic records were requested.

## 0.3.3 Firefox multi-page lab · 13 December 2026

Built and installed `app/build/outputs/apk/debug/app-debug.apk` on the Galaxy A52s. Android lint reported 0 errors and 11 warnings. Four instrumentation tests passed. Mozilla web-ext lint passed without warnings. All three tests in `node --test lab/firefox/share.test.mjs` passed, including failed fourth-page retrieval after an earlier complete read.

For the local fixture run `python3 lab/firefox/server.py`, temporarily load lab/firefox/extension in Firefox for Android with Mozilla web-ext, then run `adb reverse tcp:8766 tcp:8766`. Loading the development extension restarts Firefox. Open http://127.0.0.1:8766/courses.html in Firefox. Choose Read revision, Share semester, MSRITian demo, Save demo semester and Open dashboard. The server reported HTTP 200 for the dashboard and six details. Observed the 28.5 preview and “Synced 3 courses”. Force-stopped MSRITian and cold launched. Marks showed 26/30, 28.5/30, 0/10 and both final CIE values (47/50, 31/40). The phone stayed online. The temporary extension, port mappings and server were stopped after testing. No portal pages were accessed.

## Firefox layout check · 13 December 2026

Mozilla web-ext temporarily installed lab/firefox/layout v0.1 on the USB Galaxy A52s with Firefox 162.0. The installed Android build remained 0.3.3. web-ext lint reported no warnings or errors. All five Node tests passed with `node --test lab/firefox/layout.test.mjs lab/firefox/share.test.mjs`. The new synthetic tests exercise output tokenization, user activation, login and denial cases, and the origin check. No automated browser inspection of signed-in academic pages.

## 0.4.0-pilot · one-course Firefox test

The debug APK at `app/build/outputs/apk/debug/app-debug.apk` was updated on the Galaxy A52s. Gradle build and lint passed with 0 errors and 11 warnings. Six instrumentation tests passed, including synthetic encrypted import, tampering, replay, correction, partial refresh rejection, database reopening and deletion. All eleven tests (including stopping at a simulated HTTP 403 before requesting CIE) in `node --test lab/firefox/*.test.mjs` passed. Mozilla web-ext lint passed for the pilot and paired build. The development tool restarted Firefox 162.0 with the temporary pilot. The developer port forwarding was removed before sign-in. No authenticated UI was captured.

Pairing uses the public key generated by PortalImportTest.encryptedHandoffAndTampering under the app UID. Run `python3 lab/firefox/pair.py` with the connected development device to create an unpacked temporary directory, then use Mozilla web-ext for Android on that directory. Do not publish paired builds. The pilot is not installed permanently. The unpaired source manifest is for development only.

Live result · The participant reported “Saved and correct” after the one-course flow on the A52s. This is a participant check. No private values were independently inspected. The pilot was left loaded in Firefox for this session. Real-record offline reopening, other grading schemes, semester-wide import and persistence after browser restart remain untested.

## 0.4.1-pilot · semester sync

Built and installed `app/build/outputs/apk/debug/app-debug.apk` on the Galaxy A52s. Seven Android instrumentation tests passed, including duplicate replay and rollback when a later course lacks a previously saved record. Android lint reported 0 errors and 11 warnings. All 13 tests passed with `node --test lab/firefox/*.test.mjs`. Synthetic tests verify sequential requests, one complete encrypted handoff, cancellation and no partial handoff after rejection. Paired extension 0.2 passed web-ext lint and loaded temporarily in Firefox. Debugger port forwarding was removed before sign-in.

Live attempt with extension 0.2 · The participant reported the generic Encryption failure after course 10 of 10. That label covered semester estimation, cryptographic operations and Base64 encoding. No share was offered. The exact failure was not identified. Extension 0.3 removes large argument lists in the Base64 encoder, does a 64 KiB synthetic encryption check before multi-course reads and distinguishes failure stages without exposing data. An encrypted 10-course synthetic payload over 80 KB round-tripped in Node. The paired extension passed lint and was temporarily installed on the same Galaxy.

Live attempt with extension 0.3 · The participant reported the native receiver's generic verification failure after sharing. The error cannot distinguish truncation, decryption failure, expiry or invalid fields. No batch was saved.

## 0.4.2-pilot · compressed transfer

Installed `app/build/outputs/apk/debug/app-debug.apk` on the Galaxy A52s. Seven Android tests passed including encrypted gzip decoding of ten synthetic courses, rejection of truncated or tampered input and transactional storage. All 13 Node tests passed. A separate ten-course synthetic message with 800 attendance rows encrypted by the JavaScript implementation was sent to the installed receiver via an explicit Android share intent. The preview opened and was dismissed without saving. This isolates the native receiver and excludes the Firefox Sharesheet from this particular test. Extension 0.4 passed web-ext lint and was temporarily installed, then the debugging forward was removed.

The participant reported “Course 1 · future slot” in the live Android preview. This attempt reached course validation and no incoming courses were saved. No private dates were collected.

## 0.4.3-pilot · date review

Android update only. Installed `app/build/outputs/apk/debug/app-debug.apk` on the Galaxy A52s without restarting Firefox. All eight Android tests passed, including past and future slots, all-future counts, malformed time rejection and preservation of the reported percentage. Android lint reported 0 errors and 11 warnings. All 13 Node tests passed. The paired Firefox extension remains at 0.4.

Live result · The participant confirmed “All 10 saved correctly” after the Android update and private review. No academic data or screenshots were collected. Real-record restart, a second full refresh and extension persistence were not tested.

## 0.5.0-pilot · app-initiated sync

Debug APK at `app/build/outputs/apk/debug/app-debug.apk`. Debug compilation, release Kotlin compilation, lint (0 errors, 17 warnings) and installation on the Galaxy A52s succeeded. A first vault test used the instrumentation package's storage context and failed to persist there. The corrected test uses a separate synthetic preference file and key alias in the target test process. Ten Android tests passed, including local framing and synthetic vault encryption. Sixteen Node tests passed, including a simulated paired exchange, tab scoping and visible USN and date selector autofill with synthetic values. These are component checks. The Mozilla validator accepted paired extension 0.5. The first installation timed out on debugger discovery and the retry loaded the temporary extension. Debugging port forwarding was closed before user entry.

## 0.5.1-pilot · Firefox form update

The participant reported that 0.5.0 filled all four visible fields identically to manual entry, but login failed until a page refresh and manual entry. The cause was not independently observed. Public form markup was unavailable from the build host. No credentials, field values, authenticated UI, or login submissions were inspected.

Installed `app/build/outputs/apk/debug/app-debug.apk` on the Galaxy A52s. The 0.5.1 pilot cold launched. Debug and release Kotlin compilation passed. Android lint reported 0 errors and 17 warnings. All ten instrumentation tests passed including case-preserving edits without losing pairing. All 18 Node tests passed, including dependent selector rebuilds, field ordering and detection of a field reset. Mozilla web-ext lint passed and the paired 0.5.1 extension was temporarily installed. USB debugger forwarding was removed before sign-in.

Participant result · After the 0.5.1 private sign-in test, Firefox displayed “Return to MSRITian to review your semester.” This is the paired success response with saved=false. It confirms automatic retrieval and delivery to the native review stage. It does not establish an automatic save, the reason for review, or the precise cause of the previous login failure.

## Firefox companion 0.5.2

Extension-only change with Android 0.5.1-pilot left installed. All 20 Node tests passed including saved and review handoffs, replay, wrong-tab, wrong-origin and failed acknowledgement cases. Mozilla lint passed for source and paired build. Temporarily installed on Galaxy A52s Firefox 162.0 and removed debugger port forwarding. The participant reported returning to MSRITian automatically. No private page inspection was used.

## GeckoView lab · synthetic only

From the repository root with the Android SDK and Android Studio JDK configured, run `./gradlew -p geckolab assembleDebug lintDebug`. The ARM64 debug APK is `geckolab/build/outputs/apk/debug/geckolab-debug.apk`. On an isolated ARM64 emulator run

```sh
adb -e install -r geckolab/build/outputs/apk/debug/geckolab-debug.apk
adb -e shell am start -S -n dev.msritian.geckolab/.ProbeActivity
```

Expect a fictional table and a native PASS for zero, pending and 28.5. Repeat the launch after force stop. The random loopback port serves the test page once. Marks travel via GeckoView native messaging. No portal or Room writes are part of this check.

14 December · Temporary status-only Gecko Lab build at `/private/tmp/msrit-status/build/outputs/apk/debug/geckolab-debug.apk`, separate package dev.msritian.statuscheck. Verify a local synthetic 403 before the one requested public navigation. Cancel at response headers. No sign-in or data retrieval.

## GeckoView private rendering test · 14 December 2026

Temporary private GeckoView browser test APK built offline with the project wrapper and `geckolab` Gradle configuration at `/private/tmp/msrit-geckoprivate/build/outputs/apk/debug/geckoprivate-debug.apk` (separate package `dev.msritian.geckoprivate`, `206M`). Offline `assembleDebug` and `lintDebug` passed (`0` errors, `3` manifest/ABI warnings; `0` source warnings).

- Safeguards: private session (`usePrivateMode(true)`), `FLAG_SECURE`, default browser identity, fixed `https://parents.msrit.edu/newparents/` URL and navigation allowlist (`HTTPS_ONLY`, external navigation, new windows, and external downloads blocked), zero extensions, zero scripting or page-content inspection, zero logging, autofill and backups disabled, `PromptDelegate` for native choice/dialog controls without credential prompts, and no retries.
- Install/launch status: blocked before installation because no Android device was attached over USB/ADB (`adb devices -l` returned empty). When the Galaxy A52s is connected, install without modifying existing apps and launch `.PrivateBrowserActivity` for owner-only public rendering and manual sign-in confirmation:

```sh
adb -d install /private/tmp/msrit-geckoprivate/build/outputs/apk/debug/geckoprivate-debug.apk
adb -d shell am start -S -n dev.msritian.geckoprivate/.PrivateBrowserActivity
```

14 December follow-up · ADB reconnected to the Galaxy A52s. Installation of Gecko Private Test on the primary profile succeeded. Android reported a successful cold launch and the process remained alive after three seconds. Page rendering and manual sign-in await owner confirmation. No screen or session data inspected.

14 December · Choice prompt regression. Updated private APK at `lab/geckoprivate/build/outputs/apk/debug/geckoprivate-debug.apk`. Separate temporary synthetic test APK at `/private/tmp/msrit-choice-test/build/outputs/apk/debug/geckoprivate-debug.apk` uses a local Alpha/Beta select to exercise three selections and cancellation.

Build with `./gradlew --offline -p lab/geckoprivate assembleDebug lintDebug`. Build passed with zero lint errors and three warnings. The Galaxy A52s synthetic test completed three alternating selections and cancellation with the dialog closed after each. Removed the temporary synthetic test package.

Galaxy A52s reconnected. Updated Gecko Private Test in place and Android confirmed a successful cold launch. USB disconnected before the follow-up process check.
On reconnection the updated app process was still running.

## GeckoView integration phase 1 · private synthetic bridge

Use the repository root, Android Studio JDK, Android SDK and an isolated ARM64 emulator (API 34 or newer). The standalone app is **Gecko Private Bridge**. It launches a fictional table automatically. It needs no credentials, portal session, Firefox setup or dashboard data.

```sh
node --test lab/geckoprivatebridge/src/test/js/read.test.mjs
./gradlew --offline -p lab/geckoprivatebridge assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
adb -e install -r lab/geckoprivatebridge/build/outputs/apk/debug/geckoprivatebridge-debug.apk
adb -e install -r lab/geckoprivatebridge/build/outputs/apk/androidTest/debug/geckoprivatebridge-debug-androidTest.apk
adb -e shell am instrument -w dev.msritian.geckoprivatebridge.test/androidx.test.runner.AndroidJUnitRunner
adb -e shell am start -W -S -n dev.msritian.geckoprivatebridge/.PrivateBridgeActivity
```

Repeat the last command for a second cold launch. Expect **PASS · Private bridge received 0, pending and 28.5** on both launches. The instrumentation check also verifies private mode, secure window and disabled autofill. For physical confirmation install only the debug app APK on the target phone, open Gecko Private Bridge twice with a force stop between runs, and report the status text only.

For negative checks, build disposable copies of the lab with one change to the bundled fixture per copy. Replace 28.5 with 29, then separately replace the empty cell with invalid text. Both should display **FAIL · Unexpected fixture payload**. Restore the unmodified build before confirming PASS.

14 December 2026 · Pixel 6 API 37 ARM64 emulator with GeckoView 162 and extension 1.1. Both negative builds displayed the expected failure. The restored debug APK passed instrumentation and two cold launches. Three Node tests and four JVM tests passed. Lint reported zero errors and two warnings for the ARM64-only build and missing launcher icon.

14 December 2026 · Installed the signed debug app APK on the primary profile of the Galaxy A52s (SM-A528B, API 34, ARM64). Both force-stopped launches reported COLD and the native bridge_status read **PASS · Private bridge received 0, pending and 28.5** each time. Instrumentation and modified fixtures were tested only on the emulator. No portal access.

## GeckoView integration phase 2 · one-course acceptance plan

Run fictional data checks first. Verify exact zero and pending marks, fractional scores, maxima, published final, reported percentage and attendance slots. Confirm that cancelling preview leaves storage unchanged. Test duplicate replay, correction, invalid input, partial failure and reopening the saved record without the network. Exercise denial, expiry and rate limiting with synthetic responses only.

For the live check, the participant completes sign-in and verification manually, selects one course and compares the native preview against the portal before saving. Reopen the saved course offline. Report only whether the preview matched and the save and reopen succeeded. Do not collect screenshots, recordings, UI dumps, logs, credentials or academic values from the live session. Stop on rejection and do not retry automatically. Semester testing follows a successful one-course check.

### Phase 2 standalone build and emulator checks

Use the Android Studio JDK and Android SDK from the repository root. The standalone ARM64 APK is `lab/geckocourse/build/outputs/apk/debug/geckocourse-debug.apk` (Gecko Course Lab). Install the instrumentation APK only on a dedicated emulator. The tests use separate test-prefixed databases.

```sh
node --test lab/geckocourse/src/test/js/*.mjs
./gradlew --offline -p lab/geckocourse testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
adb -e install -r lab/geckocourse/build/outputs/apk/debug/geckocourse-debug.apk
adb -e install -r lab/geckocourse/build/outputs/apk/androidTest/debug/geckocourse-debug-androidTest.apk
adb -e shell am instrument -w dev.msritian.geckocourse.test/androidx.test.runner.AndroidJUnitRunner
```

Run the entire suite in one process to cover repeated browser sessions. For the phone check use only Gecko Course Lab. Choose Open live portal, complete sign-in manually, select a course and tap Read course. Check the course, semester, attendance and marks. Discard if anything differs. Save course writes only to this lab’s live database. Verify the record in Saved live after reopening offline.

14 December 2026 · Bundled extension 2.2. Offline build and signature verification passed. The packaged scripts matched source. All 28 Node tests across Firefox and both GeckoView bridges, 6 course policy JVM tests and 3 course instrumentation tests passed. The Pixel 6 API 37 ARM64 emulator ran all three in one invocation. Lint reported zero errors and two warnings for the launcher icon and ARM64-only target. The Room schema matched the main app. Installed only the standalone debug APK on the Galaxy A52s (Android 14, ARM64) and confirmed a cold launch and running process. Live authentication and one-course comparison remain manual. No semester retrieval tested.

### Phase 2 semester acceptance checks

Use the standalone lab build and emulator commands above. Start with a saved fictional course, expand to the complete semester and compare every course after reopening. Check published zeroes, missing marks, differing maxima, finals, attendance times and reported percentages. A duplicate must preserve saved timestamps. A correction must update the intended records only. Exercise incomplete and duplicate rosters, a missing previously saved course, a failure after an earlier course succeeds, cancellation and future-date review. None may cause an unconfirmed or partial save.

For the Galaxy update, preserve the installed package and its data. Never uninstall or clear storage to resolve an update failure. After manual sign-in, compare the detected count with the dashboard and check every course in the preview before confirming the semester. Reopen offline and verify the same course list. Report only the outcome and any non-sensitive error category.

14 December 2026 · Semester build at `lab/geckocourse/build/outputs/apk/debug/geckocourse-debug.apk`, bundled extension 2.4. The first Android run found a test checking the spinner before its selection callback and an ignored duplicate-roster error before port connection. Corrected both. The final Pixel 6 API 37 ARM64 emulator run passed all 6 instrumentation tests in 46.6 seconds. All 9 JVM tests and 34 Node tests (11 course lab, 3 private bridge, 20 Firefox) passed, including response-body timeout coverage. Lint reported zero errors and two existing warnings for the launcher icon and ARM64-only build. Verified the APK signature, all 25 packaged assets and unchanged Room schema. The Galaxy disconnected before the update could be installed.

Galaxy A52s follow-up · Installed the semester APK in place on the primary profile without uninstalling or clearing data. The installed APK SHA-256 matched the signed debug build with extension 2.4. No live records inspected.

## GeckoView integration phase 3 · acceptance plan

Build the main APK at `app/build/outputs/apk/debug/app-debug.apk` with the project wrapper. Check debug and instrumentation assembly, release compilation, lint, synthetic extension tests and the Room schema. Run instrumentation on a dedicated emulator only. Confirm that an upgrade from 0.5.1-pilot preserves existing fictional records. Exercise the dashboard entry with and without a selected profile. Verify that cancellation, rejection and incomplete reads leave the selected records unchanged. Confirm that saving once returns to the correct native profile and that its records reopen offline. Check the Firefox fallback and separate external-browser study entry.

For the Galaxy A52s install the signed main APK as an update without clearing data. The package ID is dev.acadence.sessioncheck. Preserve Gecko Course Lab while its live semester is needed. It has independent storage. Check the integrated flow with the participant without inspecting authenticated screens or private records.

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

- **Generated APKs**: Debug app APK at `app/build/outputs/apk/debug/app-debug.apk` (`SHA-256: 33822484132898f64a091cac68474fcb304639f77d90ebc64c41da3f5ad0118e`, `apksigner verify` passed) and standalone lab debug APK at `lab/geckocourse/build/outputs/apk/debug/geckocourse-debug.apk` (`SHA-256: ad62ec86ec4d7f81412843ea379d7f7e4c32`). Bundled extension `parse.js` (`bcb36d3e0e65`) and `bridge.js` (`6003f5ce05e8`) in `app/build/generated/extensionAssets/extension/` matched `lab/geckocourse/src/main/assets/extension/` byte-for-byte.
- **Pre-existing merge stabilization**: Restored missing resources/stubs on `main` needed for Kotlin compilation without altering later-phase logic (`parseCustomAttendanceTarget` and `EntrySource`/`formatTimeMinute` imports in `HomeScreen.kt`, `DashboardModel.sharedDatabase`, and `phase10_history.xml` + `ic_academic_history.xml` for `AcademicChangeRuntime.kt`).
- **Node JS checks**: `node --test lab/geckocourse/src/test/js/*.mjs lab/geckoprivatebridge/src/test/js/*.mjs lab/firefox/*.test.mjs` passed 48/48 tests (0 failed, 0 skipped), covering removal of admission-year/month semester estimation, explicit `branch`/`semester`/`section` headers (inline, ordinal, and split table cells), overlapping-scheme exact code matching, faculty vs room/batch parsing, slot room conflicts, COE banners/ordinal titles/ranges/year rollover/grid & legend exclusion, `"Calendar of Events"` dashboard link isolation, partial parses, and bounded depth-1 timetable pagination.
- **JVM & static build checks**: Standalone `-p lab/geckocourse testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug` passed 9/9 JVM tests and lint with 0 errors and 2 warnings. App `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:compileReleaseKotlin :app:lintDebug` passed 59/59 JVM tests, release Kotlin compilation, and app lint with 0 errors, 23 warnings, and 1 hint.
- **Offline Pixel 6 API 37 emulator instrumentation (airplane mode)**:
  - `:app:connectedDebugAndroidTest` passed 40/40 tests (0 failed, 0 skipped), including Room v1/v2/v3 → v4 migrations, partial timetable and partial COE preservation, replay, corrections, conflict rejection (`semester`, `branch`, `section`, slot `room`), account isolation, Home dated schedule + read-only modal + 2-weeks-out non-repeat + Month grid navigation, Planner Agenda/Week/Profile verification, manual entry preservation, and cold offline reopening.
  - `-p lab/geckocourse connectedDebugAndroidTest` passed 6/6 instrumentation tests (0 failed, 0 skipped).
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
- **Skipped / limitations**: Per Phase 12 scope constraints, no emulator runs (`connectedDebugAndroidTest`), no real phone installation or widget launcher test, no live portal sign-in, and no interactive SAF export/import UI execution were run. Standalone `lab/geckocourse` checks remain blocked in this checkout by pre-existing Phase 10 edits in `AcademicRepository.kt` referencing `dev.msritian.history` (preserved untouched). On a future offline emulator/phone check, run `Phase12FeaturesTest`, pin and resize the Home widget in light/dark themes, verify sign-out/lock widget privacy reset, and round-trip a `.msritbak` backup and `.pdf` export via Android's document picker.

### 16 December 2026 · Dashboard, Settings and lab targets

Debug APK at `app/build/outputs/apk/debug/app-debug.apk`. Debug and instrumentation assembly and release Kotlin compilation passed. All 72 JVM tests and 49 JavaScript tests passed. Debug lint reported 0 errors, 34 warnings and 1 hint.

Pixel 6 API 37 emulator in airplane mode, synthetic records and loopback fixtures only. Seven focused Android tests passed across runs. Covered course filtering, attendance simulation, marks scenarios, the 30 + 20 lab, Profile and Settings, theme and sign-out, reminders at larger text sizes, swipes, Archive, agenda date selection, dated events, recurring classes and offline reopening. An early position assertion read the outgoing course title during the slide. The final check waits for the detail header to disappear and compares row positions without scrolling. Both Android Back and the course back button restored the tenth course. Edit login returned to the same Settings position.

No full instrumentation run, physical-device or live portal checks. Check switch feedback and slide smoothness on hardware, especially with reduced motion. Confirm pulling down on course details does not sync and the overview still refreshes. Verify the live lab labels and that date overrides still save with the revised action spacing.

### Combined dashboard and Phase 11–12 build
The combined debug artifact is saved at `app/build/verified/1.0.0/MSRITian-v1.0.0.apk`. The app version is 1.0.0 (27), with extension 2.11. Prior device results cover separate builds. Recheck the Settings tools, course transitions, lab with unavailable components and optional secondary verification on the combined build.

## Android System WebView retest · 0.1

Build with `./gradlew -p lab/webview assembleDebug lintDebug`. APK at
`lab/webview/build/outputs/apk/debug/webview-debug.apk` (package `dev.msritian.webview`).
Open Portal WebView with the default System WebView user agent. Record only whether
the official login page appears, HTTP 403 returns, or another error appears.
“Page loaded” alone does not establish that sign-in is available. Sign out through
the portal if testing a private login. Uninstall the separate lab to clear its data.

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

## Native HTTP Lab 0.1

Build with `./gradlew -p lab/nativehttp assembleDebug testDebugUnitTest lintDebug`.
APK at `lab/nativehttp/build/outputs/apk/debug/nativehttp-debug.apk` under the independent package `dev.msritian.nativehttp`. Tap Check portal once. Record only the response status and whether the public form was recognized. No credential input, redirects or retries. A recognized form does not establish authenticated access.

## v1.0.5 (32) · Portal sign-in feedback

Compact local APK path: `app/build/verified/1.0.5/MSRITian-v1.0.5.apk`.
Check the sign-in screen and Show portal action using synthetic UI tests. Private follow-up: confirm an opted-in login covers the waiting period, a returned login form is visible, Show portal cancels pending submission, and manual-only verification remains visible. Expect the existing verified-account and academic read screens after dashboard arrival. Do not capture credentials or portal content.

Release build, signature, alignment and packaged extension verified. 92 JVM and 31 bridge/parser tests passed. Release lint reported 0 errors, 40 warnings and 2 hints. Offline Pixel 6 API 37 initially had a system UI ANR blocking both tests. On rerun the sign-in composable and manual exit test and the synthetic semester-sync/navigation test passed. No live authentication or phone installation.

Galaxy A52s · v1.0.5 installed over v1.0.4, confirmed version code 32. Live sign-in overlay behavior unverified.

## Native HTTP Lab 0.2 · Offline parser
APK at `lab/nativehttp/build/outputs/apk/debug/nativehttp-debug.apk`. Test only the synthetic semester and rejection buttons in airplane mode. Public page access is independent of this demo.

## v1.0.51 (33) · Unified sign-in stage

Compact local APK path: `app/build/verified/1.0.51/MSRITian-v1.0.51.apk` (`SHA-256: eb3930e760b806d7095795db43996f7c2a484330762c253bad4a2db956892df9`). Fallback `v1.0.5` build remains preserved at `app/build/verified/1.0.5/MSRITian-v1.0.5.apk`.
Debug APK path: `app/build/outputs/apk/debug/app-debug.apk`.

Checks observed:
- JavaScript bridge/parser tests (`node --test lab/geckocourse/src/test/js/*.mjs`): 31/31 passed (before final Kotlin test-only edit; no JS files changed afterward).
- App JVM unit tests (`:app:testDebugUnitTest`): 92/92 passed, 0 failed, 0 skipped.
- Lint: `:app:lintRelease` reported 0 errors, 42 warnings, 2 hints; `:app:lintDebug` reported 0 errors, 38 warnings, 2 hints.
- Release APK (`./gradlew --offline -PcompactApk=true -PlocalUpgrade=true :app:assembleRelease`): `apksigner` matched `v1.0.5` cert (`08d91a5f...`), `zipalign -c -v 4` passed, packaged `assets/extension/{bridge.js,parse.js,manifest.json}` matched source byte-for-byte.
- Offline Pixel 6 API 37 emulator (airplane mode):
  - `PortalOnboardingAndHapticsTest`: 5/5 passed, covering `signingInUsesUnifiedStageScreenWithoutShowPortal` (verifying `PortalStageScreen` `SIGNING_IN` → `VERIFYING_ACCOUNT` → `READING`, absence of `Show portal`, and `Cancel`) and `portalSyncActivitySignInCancelBackAndFallback` (verifying live `PortalSyncActivity` `SIGNING_IN` keeps `GeckoView` attached behind the overlay, system Back and `Cancel` stop the session into `PortalCancelledScreen`, and the timeout fallback reveals the hidden `GeckoView` portal).
  - `PortalDashboardTest`: 7/8 passed; `homeCalendarTimetableCrudOverlapRefreshAndIsolation` failed waiting for `Wed 23 Dec` after the Home week-pager swipe both in the combined run and in isolation.
  - Compact signed release upgrade `v1.0.5` (`32`) → `v1.0.51` (`33`): installed in place and cold-launched cleanly (`TotalTime: 744 ms`, process alive after 3 s).
- Galaxy A52s (SM-A528B): installed `app/build/verified/1.0.51/MSRITian-v1.0.51.apk` in place over `v1.0.5` (`32`), confirmed `versionCode=33` / `versionName=1.0.51`, matching installed `base.apk` SHA-256 (`eb3930e760b806d7095795db43996f7c2a484330762c253bad4a2db956892df9`), `am start` succeeded (`WaitTime: 3051`), and process remained alive after 3 s. No live portal sign-in or screen content was inspected. Participant subsequently reported that `v1.0.51` is working on the phone (live screens and cancel/fallback paths were not independently inspected).
- Skipped / blockers: Live portal authentication was not independently verified, and non-portal instrumentation suites (`Phase*`, `PortalImportTest`) were not run in this session.

Native HTTP Lab 0.2 · 13 JVM tests passed. Offline emulator package directory measured 3244 KiB. Emulator UI checks deferred at owner request after system UI instability. No live academic access tested.


## v1.0.6 (34) · Local DdddOCR CAPTCHA automation

Verified offline on `Pixel_6` AVD (`sdk_gphone16k_arm64`, airplane mode enabled) and macOS host after final code edits:

- **GeckoView extension & parser tests** (`node --test lab/geckocourse/src/test/js/*.mjs`): **32/32 passed** (`0` failed, `0` skipped), including `securityCodeProbe extracts data URL or canvas PNG and submitSecurityCode types human-like and submits once`.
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

- **GeckoView extension & parser tests** (`node --test lab/geckocourse/src/test/js/*.mjs`): **32/32 passed** (`0` failed, `0` skipped), including `data:image/jpg` normalization in `securityCodeProbe`.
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
- Chrome synthetic sample in `docs/profile-v1.0.10.html` opened the predictor, changed an O target to 49 SEE for 41 CIE, recalculated SGPA from 8.08 to 8.75 and CGPA from 8.32 to 8.40, and saved 75% within the preview. This preview stores no portal data.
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
