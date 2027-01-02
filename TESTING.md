# Testing MSRITian

## Release 1.0.50 · 2 January 2027

Production APK at `app/build/verified/1.0.50/MSRITian-v1.0.50.apk` with SHA-256 `8b0c96377a954058c75ae9ba1ba2094b4944f1b090f6cc534e83e871d8d762f9`. Compact packaging, pinned signer, 410 JVM, 53 JavaScript and 11 Python tests passed. Debug and release lint reported zero errors and 79 and 75 warnings respectively. On a disposable offline Android 17 ARM64 emulator, separate upgrades from 1.0.47 and 1.0.49 preserved first-install time and reopened successfully. Clean install and launch passed. No phone install, live portal or end-to-end updater check for this build.

## Dialog palette and verification slots · 2 January 2027

Check empty, partial and complete input, method changes, keyboard submission, manual mode, large text, matching dark button fills, red contrast, the date picker and secure flags. The compact unsigned release at `app/build/outputs/apk/release/app-release-unsigned.apk` passed packaging checks. Release lint reported zero errors, 75 warnings and 3 hints. The four capture test classes were absent from release DEX files. MainActivity, portal and DOB secure policies were retained. The archived signed 1.0.49 build predates this change. Gemini reported 410 passing JVM tests and zero debug lint errors (79 warnings). Offline Android 17 passed secure first launch, native prompts and dark dialog checks. Initial onboarding run passed 10/12. Two tests targeted DOB instead of verification using accessibility traversal order. The helper now sorts editable nodes by screen position. Gemini’s offline Android 17 rerun passed all 12 onboarding and haptics tests after the field-order fix, plus the dialog test. Both dark buttons measured #303032 across all three alert scenes. Delete measured #FF6961 at 4.67:1 contrast. See captures/portal-dialogs/index.html for synthetic evidence.

## Local 1.0.49 (79) · 2 January 2027

Compact offline build and packaging checks passed. Release lint reported zero errors, 75 warnings and 3 hints. Pinned production signer and checksum verified for `app/build/verified/1.0.49/MSRITian-v1.0.49.apk`, SHA-256 `9b20580fae9b2e71875a9aa22d55b7597273fc332eb08d5606ec28d0d6a9a988`. Mapping archived alongside the APK.

Galaxy A52s, Android 14 · USB update from 1.0.48 succeeded. The installed digest matched and the first-install time and data directory inode stayed unchanged. No launch, sign-out or live sync.

## Animated first sign-in · 2 January 2027

First sign-in regression coverage now checks the missing subtitle, incomplete credentials, manual verification, busy state and haptics. Separate setup validation remains unchanged. Gemini reported 408 JVM tests passed, debug lint had zero errors and 82 warnings, and both debug APKs and the unsigned release built with the new font, license and wordmark packaged. On the disposable offline API 37 guest, 13/13 targeted checks passed at animation scale zero. At normal speed the continuously redrawn gradient coincided with instrumentation idle timeouts. Keyboard, calendar, verification and large-font bounds were checked via accessibility. Secure screens were not captured. After spacing gradient redraws, Gemini reported 13/13 targeted tests plus NavigationGlassTest passed with animations both on and off. 408 JVM tests passed, debug lint had zero errors and 79 warnings. Motion resumed after restoring the system scale. Backgrounding stopped draws. Some scale-zero recreations showed intermittent low-rate redraws of unknown origin. The 60 Hz guest rendered about 30 fps with median GPU time 13 ms and 92–100% missed frame deadlines in sampled windows despite low legacy jank. With a shared softened background Gemini reported 13/13 targeted tests passed in each animation mode, NavigationGlassTest passed with motion, 408 JVM tests passed, lint had zero errors and 79 warnings, and unsigned release packaging retained the font, license and wordmark. Both themes stopped at scale zero and resumed at about 30 fps. Median GPU time of 13–14 ms and 97–99.5% missed deadlines showed no clear performance gain. No sibling overlap or clipping was reported at the measured bounds. Contrast calculations flagged errors and disabled text. Gemini reported three focused emulator tests passed after the text corrections. Source calculations showed validation errors passed on the cards, but the translucent busy button could drop to 2.42:1 dark and 4.03:1 light over bright cyan.

Final color-only recheck · Gemini reported both debug APKs assembled and all 409 JVM tests passed, including the new disabled button opacity and contrast regression. Source calculations for the disabled and busy label and spinner were 5.92:1 light and 9.10:1 dark. The enabled label was 6.04:1. Emulator, lint and release packaging were not repeated after the last color change. The redesign has no physical-device, older API, live portal or protected-screen pixel verification.

## 1.0.48 refinements · 2 January 2027

Gemini reported 38 of 41 distinct offline API 37 debug checks passed first try before the version bump. Course gestures and diagnostics passed in isolation after grouped timeouts. Widget selection failed twice before header assertions. Calendar drags, dialog contrast and onboarding assertions passed. Secure screens were not captured. Gemini observed text bleed in the unblurred Quick Tour fallback. Gemini reported all 23 targeted rechecks passed without retries on a disposable Android 17 API 37 emulator after corrections, including widget header placement, dismissal, both previous timeouts, onboarding and Quick Tour. It reported faint background ghosting and partial header occlusion at the widget tour step. Secure onboarding was not visually captured. No live portal, older emulator or full instrumentation run.

Gemini reported 408 JVM, 53 JavaScript and 11 Python tests passed. Both lint variants had zero errors (79 debug and 75 release warnings). The compact unsigned build matched the reported hash. Production signing and pinned certificate verification passed for `app/build/verified/1.0.48/MSRITian-v1.0.48.apk` (78), SHA-256 `8336c748e19f50becd703fe02db186f01b93997c80fa5b8bcce142b7688a11cc`. R8 mapping archived alongside it.

Physical device observation · The Android 14 Galaxy A52s accepted the USB in-place update from 1.0.47 (77) to 1.0.48 (78). The installed APK digest matched, and the original first-install time and data directory inode remained unchanged. No app content or live sync was inspected.

## Connect your portal · 2 January 2027

Header refinement · Offline debug and instrumentation APK assembly passed after the gradient change. The two-theme HTML mockup is design evidence only. Gemini emulator checks remain pending.

Offline host checks · The debug and instrumentation APKs assembled. All 408 JVM, 53 JavaScript and 11 Python tests passed. Debug lint reported zero errors and 79 warnings. Unsigned release assembly passed and aapt2 confirmed the wordmark survived shrinking. Release lint reported 0 errors, 75 warnings, 3 hints. No device or portal was used for this redesign. The secure onboarding instrumentation now covers fresh sign-in, validation, optional verification, large text, setup cancellation availability and the absence of Edit login in Settings. Execution and visual checks remain pending with Gemini.

## Course calendar and destructive dialogs · 2 January 2027

Offline API 37 emulator · Phase3CoursesUiTest.calendarsSwipeAcrossYearAndLeapDayWithoutLosingSelection passed with synthetic data. Both course grids moved during held drags and retained selection after reversal. Vertical scrolling, year rollover, leap day and arrow navigation passed. This run preceded the dialog color edit.

Before the dark surface revision both debug APKs built and 408 JVM tests passed. Gemini verification of the new dialog palette is pending. No physical phone, older API, live portal or release build checks.

## 1.0.47 physical upgrade

Gemini High verified the signed candidate on an Android 14 ARM64 phone. The installed digest matched the candidate. The in-place upgrade preserved login, records and the data directory through three cold starts (median 254 ms). Profile bounds stayed stable. Question Papers and Syllabus searches cleared correctly. Widget previews and core navigation passed. Sampled jank ranged from 1.15% to 4.76%. No crashes or ANRs were observed. Live sync, PDF search on this phone, task edits, launcher pinning and the in-app updater were not tested.

## 1.0.47 (77) signed candidate · 2 January 2027

The offline API 37 debug run passed 46 distinct targeted tests after a lifecycle fixture correction and one isolated Resources retry. Planner motion passed five consecutive runs. The isolated stop test dispatches lifecycle events via LifecycleRegistry. The separate six-test Planner suite passed unassisted. After adding a bounded wait for Undo to disappear, Resources passed both alone and in a three-test group.

The compact candidate passed 407 JVM, 53 JavaScript and 11 Python tests. Debug and release lint had zero errors, 80 and 76 warnings respectively. AGP 9.3.2 reports tested SDK 37.1 against compile SDK 37.2. R8, package validation and pinned signer checks passed. The signed APK is `app/build/verified/1.0.47/MSRITian-v1.0.47.apk`, SHA-256 `2f3b4a3bdf522396ee2a20c8648a56c86853470afa7ebaae51be9754eb453b63`. Separate disposable API 37 guests verified an in-place 1.0.46 upgrade with unchanged first-install time and a fresh install. Neither guest verified migration of a real account.

## Android 12 audit integration · 2 January 2027

Before the follow-up Planner, reader and attendance edits, 407 JVM tests passed. Debug outputs were `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. On a disposable offline API 31 emulator (360 × 760 dp), 19 targeted and 11 additional regression checks passed. The paper empty-state interaction also passed five consecutive runs. Tour tests exercised Next, Skip and Back during the tour and Done outside it.

Separately, three of five Planner motion checks passed. The fast flick and disposal retry failed. Six Phase6PlannerUiTest cases failed during key generation on the guest without a screen lock, leaving their Planner assertions unverified. No signed build, physical phone, live portal or pinned launcher verification in this run.

## Profile and academic search stability · 2 January 2027

The offline wrapper run with two workers passed 342 JVM tests and built both debug APKs at `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. No distribution.

Six tests passed together in 63.26 s on one read-only Pixel 6 emulator, Android 17 API 37, 1080 × 2400 at 420 dpi. The run used all three PaperEmptyStateTest methods and Phase3CoursesUiTest methods profileKeepsPreferencesInPlaceWhenPublishedRecordsLoad, resourceSetupIllustratesMissingChoicesAndOpensPickerInPlace and resourcesOpenOfflineWithoutPortalCourses. Synthetic checks compared Preferences bounds before and after GPA load, verified masking and reveal, checked the Syllabus action position and clearing search, and observed visible item keys on draw during repeated paper edits. No loading skeleton was observed during those edits. The full offline Resources test exercised both themes. The supplied phone videos are pre-change observations only. Physical phone, older Android, live catalogue, release builds and full instrumentation were not rerun for this patch.

## Academic empty states · 2 January 2027

Built with the project wrapper in offline mode, two workers, `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`. All 342 JVM tests passed. Local APKs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Emulator only, no distribution.

On the Android 13 AOSP ARM64 emulator (360 × 760 dp), `Phase3CoursesUiTest#resourceSetupIllustratesMissingChoicesAndOpensPickerInPlace` passed with captures (24.939 s) and without (3.210 s). The initial test incorrectly assumed Architecture semester 9 had no syllabus. The corrected fixture uses Chemistry. An accessibility lookup timed out once on the setup button and passed on repeat. The final test checks Compose bounds and taps directly. It verifies both missing choices, each missing choice individually, an unavailable syllabus, picker navigation, restored course groups and an unmatched search. Purple light and teal dark at 2× show visible artwork and actions. The shared Question papers header truncates at 2×. Other accents, live archive results, older Android versions and physical hardware were not checked for this patch.

The empty Bookmarks message was visible in a screenshot while the accessibility lookup timed out. After making copy available from the first frame while the art draws, `indexedPdfNavigationAndReadingPosition` passed in 23.585 s, including empty Bookmarks in both themes, adding and navigating to a bookmark, and reopening the synthetic PDF. The earlier lookup failure’s cause remains uncertain. No spoken TalkBack check.

## Home agenda · 1 January 2027

**Option A attendance colour.** Helium ran only `HomeAgendaVerificationTest#attendanceFollowsProfileTargetLowestThreeAndOverflowFilter` with frames enabled on an offline Pixel 6 API 37 emulator. It passed in 8.108 s. Both synthetic captures in `captures/home-agenda/frames/option-a-{light,dark}.png` show neutral rows and amber percentages. Helium measured 5.18:1 light and 7.97:1 dark contrast. The debug and instrumentation APKs built at `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. No other suites or physical devices were tested for this colour change.

**Host.** Used Android Studio’s bundled JBR and the local Android SDK. The focused command was `./gradlew --offline :app:testDebugUnitTest --tests dev.msritian.ui.HomeAgendaTest`. The missing helpers failed compilation before implementation. The subsequent focused runs passed. The full run passed all 342 JVM tests including six Home agenda cases, compiled instrumentation and assembled both debug APKs. The shared output run hit a missing D8 graph file during concurrent builds. The successful run used a temporary Gradle init script setting only the app build directory to `/tmp/msritian-home-verify/app`.

```sh
./gradlew --offline -I /tmp/msritian-home-verify/isolated.gradle --project-cache-dir /tmp/msritian-home-verify/cache --max-workers=2 :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleDebugAndroidTest
```

Verified outputs were `/tmp/msritian-home-verify/app/outputs/apk/debug/app-debug.apk` and `/tmp/msritian-home-verify/app/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Nothing distributed. No dependency or SDK changes.

**Revised Home expectations.** The ascending attendance test failed on the prior schedule-first ordering. After the change, the same isolated wrapper command passed 342/342 JVM tests and assembled both APKs. The updated device tests check for an absent title surface and pane title, no visible in-progress subtitle, four below-target subjects with only three shown in order, and the 75% Academics filter.

**Delegated retest on the offline Pixel 6 ARM64 API 37 emulator.** Helium reported 33 passing runs on the 21:40 build, including all nine Home agenda tests, the header, calendar, navigation, tour and Planner regressions, and five consecutive timetable CRUD runs without the earlier RectList crash.

**Floating sync follow-up.** Helium ran `dev.msritian.ui.HomeAgendaUiTest#scrolledIdleHomeSuppressesTitlePillWhileSyncAndErrorsRemainVisible` against the 22:03 build. The old APK shifted the greeting 179 px. The new APK preserved greeting and calendar bounds during fetching, Updated and dismissal in both themes. See `captures/home-agenda/frames/home-agenda-{light,dark}-sync-top.png`. The debug and instrumentation APKs were under `/tmp/msritian-emu-verify/app/outputs/apk/` in `debug/app-debug.apk` and `androidTest/debug/app-debug-androidTest.apk`.

The same build passed the dashboard header check and four HomeAgendaVerificationTest cases covering transitions, accessible current-class status, calendar sizing and the Profile target with three ascending warnings and filtered overflow. The attendance check required scrolling to offscreen rows. Other suites were not repeated on this build. At 320 dp with double-size RTL text, dates fit but long course names broke mid-word and the Attendance date range reordered. The floating sync button can partly cover the Month chevron while scrolling. Debug median jank was 54.72% on busy-day scrolling and 69.05% on tab return over five measured runs each. Emulator contention prevents a controlled performance comparison. No physical device, older API, spoken TalkBack, live portal or release check.

**Initial delegated emulator run, before header correction.** Helium reported an offline Pixel 6 ARM64 AVD, Android 17 API 37, 1080 × 2400 at 420 dpi with animations at 1×. The nine synthetic HomeAgendaUiTest cases passed, including nested touch and semantic scrolling, clock changes, collapse and expansion, holiday exceptions, exams, Planner completion, profile changes, attendance warnings, idle and syncing headers, 320 dp RTL double-size type, alternate accent, light and dark, reduced motion and offline reopen. QuickTourUiTest passed 2/2. The calendar gesture and collapse cases passed.

The broader run exposed failures. PhysicalHeaderTest passed 2/3 and selected Phase3CoursesUiTest methods passed 2/5. All six Phase6PlannerUiTest cases timed out waiting for greetings. Two of three selected PortalDashboardTest cases also timed out and the timetable CRUD case crashed with a missing Compose RectList node during the greeting alignment-line lookup. NavigationGlassTest missed an intermediate Academics to Planner frame. See `captures/home-agenda/frames/` for synthetic captures. These results predate the correction and do not establish that it resolved the failures.

Helium reported median debug jank of 38.18% for busy-day scrolling and 50.98% for Academics to Home across five runs each. Raw samples are under `captures/home-agenda/perf/`. These are initial implementation measurements, not a comparison against the pre-agenda build. No physical device, spoken TalkBack, live portal or release build.

## Calendar, tour, Planner and reader · 1 January 2027

Same wrapper checks and APK paths as Glass dialogs. All 336 JVM tests passed. Targeted synthetic checks ran on a Pixel 6 ARM64 emulator with the Android 17 API 37.1 image. Results span incremental builds of this phase.

- Favourites held the same title bounds before and after expiry. Bulk remove, Undo, imported PDF expiry and a forced temporary deletion failure followed by successful retry passed.
- Native PDF selection and clipboard copy passed alongside pinch and fit. A separate fixture exercised the unavailable, selected and no-text layouts, including narrow double-font buttons. This does not establish Android 14 runtime behavior.
- Quick Tour passed a synthetic invitation dismissal, skip, replay through all steps including the widget sheet, return to Home, unchanged preferences, courses, plans and GPA, and double-font controls in light and dark themes. Reviewed all 13 captured dark-theme steps and increased the panel opacity after observing background text behind cues. Moved the Home anchor to the whole calendar and supplied matching synthetic widget profile and timetable data. An instrumentation install interrupted a capture run. The isolated replay and captures passed.
- Planner tap and swipe completion passed on expanded and scrolled headers. The test sampled the visible glow layer expanding beyond 44 dp from its 42 dp resting width. With animation scale zero it checked the announcement and absence of the glow. Reduced-motion chip, tour and framework prompt checks passed. Window blur was disabled for the Planner and framework prompt cases and restored after the run.
- The calendar check initially failed on the reverse Attendance swipe and then on Home Today with motion off. After corrections, both modes passed in both calendars with motion on and off, including the December–January boundary, leap day selection, reverse paging, arrows and Today. Course and GPA slide, predictive Back cancellation and header alignment passed. A gesture-navigation run also passed edge Back cancellation and commit. One early debug course entry measured a 533 ms maximum across eight frames. Two edge gesture reruns after deleting the animation scale override recorded only two frames each and failed to show held progress. With animation scale explicitly set to 1.0 the final edge cancellation and commit passed, with a 217 ms maximum across ten course-entry frames. The timing remains a concern. These samples include debug and instrumentation overhead. No optimized frame-time comparison was run. The original normal-speed Home collapse run recorded only three positions in the first case. The unchanged assertion passed all 12 cases after a cold emulator restart.
- Compared four synthetic captures of Home and Attendance, in week and month mode. Moved Attendance week arrows below the grid and repeated the captures. The updated test exercises rapid arrow reversal and vertical scrolling in both calendars. A test-only spacer initially let the accessibility helper scroll during date selection. Restricted it to the vertical gesture, separated scroll states, and waited for month expansion before injecting swipes. The earlier layout passed with animations and blur enabled and disabled. After a repeat failure at 1×, moved the vertical swipe before pager transitions. For the final centered month switcher, ran only calendarsSwipeAcrossYearAndLeapDayWithoutLosingSelection at explicit 1×. It passed and both month captures showed centered navigation and right-aligned actions. The synthetic semester navigation and offline reopening test passed with the new header and Latest control.

No physical device, API 30, Android 14, spoken TalkBack, physical haptics, live portal, full instrumentation suite or release build. The wrapper warning about compile SDK 37.2 exceeding the plugin’s tested SDK 37.1 remains. No tool versions changed.

## Filter chips · 1 January 2027

Same wrapper checks and APK paths as Glass dialogs. All 336 JVM tests passed. Pixel 6 API 37.1 emulator passed course filters and Marks scenarios, offline GPA persistence and the 170 dp wide double-font chip test in light and dark themes. The first chip test assumed the label owned the checkable state. It passed after locating the checkable parent. No physical device, spoken TalkBack or live portal.

## Glass dialogs · 1 January 2027

The wrapper ran `:app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleDebugAndroidTest` offline with two workers. All 336 JVM tests passed. Debug APKs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`.

Pixel 6 API 37.1 emulator passed four synthetic tests covering to-do deletion, single and multiple archived tasks, offline diagnostics with nested Clear, and light input and dark multiple-choice framework prompts. No physical device, API 30, live portal, spoken TalkBack or forced blur transition tested.

## v1.0.46 (76) · 1 January 2027

**Artifacts.** The production candidate is built at `app/build/outputs/apk/release/app-release-unsigned.apk`. The production signing destination is `app/build/verified/1.0.46/MSRITian-v1.0.46.apk`. Keep the matching checksum and R8 mapping privately beside the signed APK. The debug APK and test APK are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`.

**Pre-release performance.** Measured before the course-code and offline-message changes. The same Galaxy A52s ran the temporary offline optimized fixture in `/tmp/msr-perf-0101/deep/app/build/outputs/apk/release/app-release.apk`. One warm-up and five measured circuits per build, compared with the previous skip-guard run. Medians in ms use FrameMetrics samples by intended vsync in the first second after the scripted action. The second-frame estimate is intended vsync plus duration minus the action timestamp. It is not a measurement of when a pixel first changed on the display.

| Route | Median peak before → after | Second frame completion before → after | Missed deadlines before → after |
| --- | ---: | ---: | ---: |
| Course Attendance | 77 → 53 | 92 → 79 | 7 → 10 |
| Syllabus | 78 → 50 | 91 → 82 | 8 → 10 |

The phone recorded 70 of 75 deadline misses in the first 110 ms before the change and 64 of 67 after it. For the two routes above all misses after the change occurred in that interval. GPA peaked at 46 ms versus 44 and Question Papers at 50 ms versus 40. The runs are small and used synthetic data. The temporary package was removed. The separate manual Optimized app was later uninstalled on request. The installed production 1.0.45 update time was unchanged.

On the API 37 ARM64 emulator, median peak frames fell from 33 to 19 ms for Course Attendance and 34 to 19 ms for Syllabus in the fresh normal-speed comparison. Discarded a run with no intermediate pill positions after the reduced-motion test. The course slide test initially missed the final resting position during compilation and passed in isolation and again after restarting with animations enabled.

**Final release checkout.** All 336 JVM, 53 JavaScript and 11 Python tests passed. The compact debug, test and unsigned release APKs built offline. Debug lint reported 0 errors, 66 warnings and 3 hints. Release lint reported 0 errors, 62 warnings and 3 hints. The Android Gradle plugin warned that compile SDK 37.2 is above its tested 37.1. Package, asset, alignment, version, ARM64 and signer checks passed. The signed APK is 113,704,807 bytes with SHA-256 `160155b909ff9b52f5fc30d7a6dc0fa7c95faf4f4950dfd5ea150bb2c0b82b76`.

**API 37 emulator.** All 20 targeted methods passed. Coverage included course headings with a single code and badge spacing on Attendance and Marks, page motion and Back, GPA, calendars, simulations, large text and RTL header geometry, the connection illustration and Retry with keyboard visible, cached search, favourites, offline PDF opening, navigation glass, header actions and the tour. The connection case injected a failed listing into the UI and simulated recovery. No live library outage, personal sign-in, complete instrumentation suite or Android 11 device test. The final UI changes were exercised on the emulator only.

**Signed install gate.** An isolated offline ARM64 emulator launched the production v1.0.45 APK, upgraded in place to v1.0.46 with the first-install timestamp unchanged, and reopened after force-stop. A separate clean install and launch of the same signed v1.0.46 APK also passed. These checks used ADB and did not exercise the public in-app download and Android confirmation flow.

## Final preparation guard and side-by-side test APK · 1 January 2027

The offline benchmark APK is `/tmp/msr-perf-0101/deep/app/build/outputs/apk/release/app-release.apk`. The manual test APK is `/tmp/msr-perf-0101/personal/app/build/outputs/apk/release/app-release.apk`, built from the checkout with application ID `dev.acadence.sessioncheck.optimized` and launcher label **MSRITian Optimized**. Both use R8, resource shrinking and local test signing. The isolated Gradle builds omit release lint. The manual app uses the ordinary release sources, including networking, and has its own storage. Neither APK is a production upgrade.

**Final phone result.** The same Galaxy A52s completed 72 actions with recorded frame metrics across twelve routes, one warm-up and five measured circuits. Across 15 returns to Marks the 600–1,000 ms interval went from 30/225 recorded samples over deadline with the wait-and-retry version to 1/175 with the skip guard. Across the full first second those counts were 47 and 17. The largest sampled pill step stayed at about 7.7% of travel. Median peak frames in ms changed from 47 to 44 for GPA, 43 to 40 for papers, 47 to 43 for Home → Marks, 51 to 41 for Planner → Marks and 50 to 53 for Profile → Marks. GPA missed 6/213 deadlines and papers missed 11/218. The short run cannot establish small differences as repeatable gains. The synthetic app was removed.

**Manual installation.** Verified the separately signed optimized APK, network permission and non-debuggable flag. It launched in the foreground and remained running after the debug app and its instrumentation runner were removed for the primary phone user. The production package remained at 1.0.45 with its last-update timestamp unchanged. No account migration or live portal test was performed.

## Academic page opening on the Galaxy A52s · 1 January 2027

The synthetic optimized control and candidate used `/tmp/msr-perf-0101/{entry,deep}/app/build/outputs/apk/release/app-release.apk`. Each has a separate package, local test signing, minification, and no Internet permission. The Galaxy A52s ran the same eight-course fixture as the emulator, with one warm-up and five measured circuits of each build. The first control recorded FrameMetrics but the trace stream was empty. Repeated the control with the corrected Perfetto stream. Measurements use scripted Compose actions, not physical finger taps.

The debug APK and instrumentation APK are under `app/build/outputs/apk/{debug/app-debug.apk,androidTest/debug/app-debug-androidTest.apk}`. The offline wrapper completed 336 JVM tests. All 18 targeted API 37 emulator cases passed, including new assertions after a pause on Marks and Resources, an immediate GPA reopening, search restoration, cached favourites, navigation, Home and tour checks. Extra runs passed GPA seed and reopen across process stop and two reduced-motion cases. No full instrumentation suite, live portal requests or personal records were used.

**Phone measurements.** Median longest frame in ms from the first second after a tap. FrameMetrics uses whole milliseconds. The first preparation variant still used the static header local and waited 450 ms. The next used observable header controls and 260 ms. The last phone build also waited for an active dock animation to finish.

| Route | Control | Repeated control | Initial preparation | Scoped header | Wait for glide |
| --- | ---: | ---: | ---: | ---: | ---: |
| Credits & GPA | 72 | 75 | 75 | 45 | 47 |
| Question Papers | 58 | 62 | 64 | 44 | 43 |
| Home → Marks | 54 | 53 | 56 | 61 | 47 |
| Planner → Marks | 55 | 56 | 59 | 51 | 51 |
| Profile → Marks | 64 | 63 | 65 | 52 | 50 |

**Perfetto.** In the repeated control, the largest main-thread Compose recomposition and layout slices during the first 350 ms were 38.9 and 23.2 ms for GPA, 36.0 and 18.7 ms for papers. On the last phone run the largest were 24.4 and 6.7 ms for GPA, 28.7 and 9.1 ms for papers. These slices may nest. Only the traced subset of taps is represented. Separately, the largest sampled dock step on all three returns to Marks stayed at about 7.7% of travel.

**Limits.** The last phone run still exceeded the recorded frame deadline on 6/215 GPA and 10/220 papers samples versus 11/215 and 6/220 in the repeated control. Reducing peak latency did not eliminate jank. The three returns to Marks collectively rose from 8 to 47 over-deadline frames. Inspection showed late work after the glide, including a burst about 830 ms after one Home → Marks tap. The final source skips that preparation when scrolling or gliding at the check instead of retrying. This last adjustment has no phone timing result. A fast tap before preparation still takes the ordinary entry path. Test packages were removed and the production 1.0.45 timestamp was unchanged. The last two isolated profiling builds omitted release lint, which ran on the initial profiling build.

**Final guard verification.** On the final source, 16/18 emulator tests passed in the grouped run. The Planner keyboard assertion and a calendar collapse with only three distinct positions failed again separately. Both passed after a no-snapshot emulator restart with the same APKs, normal animation settings and unchanged assertions. This leaves two intermittent results with no proven cause. The 14 focused GPA, navigation, header and resource cases passed together. The extra process restart and reduced-motion tests also passed. The emulator was shut down.

## GPA, Home and Question Papers · 1 January 2027

**Scope.** Offline synthetic API 37 emulator only. The debug artifacts are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Temporary optimized test APKs live under `/tmp/msr-perf-0101/{fix,entry}/app/build/outputs/apk/release/app-release.apk` with separate application IDs, local signing, R8 and no Internet permission. The existing release app and phone were outside this pass.

**Checks.** The project wrapper ran `:app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest` offline with one worker. After cancelling a stalled compiler, the successful build used in-process Kotlin and a temporary 3 GB Gradle heap. All 336 JVM tests passed. The targeted instrumentation groups passed 4 GPA and slide tests, 4 header and navigation tests, 6 papers and resources tests, and 4 calendar, Planner and tour tests. The new assertions cover hidden Home accessibility, week reset after an expanded month and loading shape geometry in both layout directions.

**Timing method.** Each optimized fixture used eight courses, eight timetable entries and sixteen plans. One warm-up and five measured circuits used the same scripted Compose actions on the same emulator. Each cell gives the median first sampled frame, longest frame and highest draw duration in milliseconds for the first second by intended vsync. These whole-millisecond FrameMetrics samples do not measure touch latency. Draw duration excludes GPU work.

| Route | Before · first / peak / draw | After · first / peak / draw |
| --- | ---: | ---: |
| Credits & GPA | 27 / 34 / 12 | 24 / 33 / 6 |
| Academics → Home | 24 / 35 / 6 | 17 / 20 / 2 |
| Planner → Home | 26 / 34 / 5 | 17 / 20 / 1 |
| Profile → Home | 19 / 34 / 6 | 17 / 20 / 2 |
| Question Papers | 31 / 36 / 10 | 33 / 34 / 7 |

The median largest sampled Home pill step stayed at about 14% of travel. Question Papers exceeded the recorded deadline in 5/120 samples after vs 8/120 before. GPA did so in 6/115 vs 7/115. Small changes can be noise. The runs were separated by several hours. There is no evidence of a faster initial Question Papers frame or of smoothness on a physical 120 Hz display.

**Extra passes.** GPA seed and reopen passed across a forced debug app stop. Course/GPA navigation and paper empty search with the keyboard passed again with animator scale zero. Restored settings, removed the temporary benchmark packages and closed the emulator. Live downloads, a long memory soak and physical-device performance remain untested in this pass.

## Interaction fixes and targeted retest · 1 January 2027

The emulator uses `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. The separate synthetic phone variants are built under `/tmp/msr-perf-0101/fix/app/build/outputs/apk/` as `debug/app-debug.apk` and `release/app-release.apk`. The phone packages use the test IDs `dev.msritian.perflabfix.debug` and `dev.msritian.perflabfix`. Both have local test signing and no Internet permission. Only the latter uses R8 and resource shrinking. Neither is a distribution or upgrade APK.

**Phone procedure.** On the same Galaxy A52s (Android 14, 120 Hz), each build ran one warm-up and five measured circuits of twelve routes. The fixture used eight courses, eight timetable slots and sixteen tasks. The earlier debug and optimized results are from the interaction audit. After running the new builds, repeated the pre-fix optimized fixture from `/tmp/msr-perf-0101/opt/app/build/outputs/apk/release/app-release.apk` as a timing control. The first USB install lost the connection. Testing resumed after reconnection. All three temporary phone packages were removed. Read-only checks confirmed release 1.0.45 had the same last-update time before and after. No live portal activity, personal data or production upgrade.

**Median longest frame per activation in ms.** Frames are grouped by intended vsync in the first second after the scripted action. The device emitted whole-ms FrameMetrics samples. Differences of a few milliseconds may reflect ordinary variation.

| Route | Debug before | Debug after | R8 before | R8 after | R8 before repeated |
| --- | ---: | ---: | ---: | ---: | ---: |
| Home → Marks | 290 | 163 | 78 | 49 | 81 |
| Planner → Marks | 285 | 173 | 86 | 50 | 82 |
| Profile → Marks | 315 | 217 | 79 | 59 | 85 |
| Home → Attendance | 332 | 134 | 97 | 55 | 99 |
| Attendance detail | 308 | 269 | 89 | 82 | 96 |
| Credits & GPA | 202 | 299 | 58 | 92 | 57 |
| Syllabus | 186 | 184 | 69 | 65 | 67 |
| Question papers | 151 | 144 | 56 | 59 | 57 |
| Home → Resources | 112 | 108 | 50 | 48 | 54 |
| Academics → Home | 197 | 242 | 65 | 72 | 72 |
| Planner → Home | 213 | 201 | 68 | 65 | 68 |
| Profile → Home | 226 | 232 | 64 | 76 | 71 |

The updated debug and R8 builds showed intermediate pill positions on all 15 measured entries into Marks per build. On R8 the median largest sampled step was 7.7% of the trip from each source. The repeated pre-fix control still measured 43.9% from both Home and Planner. Graphics-layer samples cannot establish what the display actually presented. Whole-run gfxinfo reported 630/8,364 janky frames in debug and 278/9,625 in R8. These runs include startup and navigation between measured windows.

The GPA peak increased. In the optimized runs the median time to the end of the last frame over 32 ms was 113 ms before, 106 ms after and 120 ms for the repeated control. Across five measured windows, 13/195, 5/215 and 10/193 frames respectively exceeded their truncated deadline. This is a change in when work occurs, with a remaining initial pause. Profile to Home and Question papers also had higher peaks than both optimized controls. No claim of universal speedup or sustained 120 Hz.

**Regression coverage.** Offline wrapper build and 333 JVM tests passed. Thirty distinct targeted methods passed on the API 37 emulator across the original run and reruns. These include the glass dock, segmented control, headers, course and GPA navigation, calculator corrections, hidden GPA records, Planner, Archive, offline timetable import, search restoration and Quick Tour. Initial failures included a stale scroll extent, restored header geometry, a GPA visibility assertion, the first task lookup and a selector tap. Retests used placed nodes, waited for the hidden state, followed the growing list extent and avoided injecting scrolling during first-viewport checks. The final drag followed by a tap passed 3/3. The 300 ms calendar motion passed at normal speed using the easing-aware check and at 5× with the original 5 dp bound. Both offline benchmark APKs also completed six emulator circuits each.

For 501 synthetic tasks, the final five debug emulator runs kept all tasks and peaked at 83, 166, 167, 183 and 167 ms. The earlier median was 1,734 ms. The changed first-task lookup no longer scrolls while waiting, so accessibility lookup times are not directly comparable. Five repeated left swipe edits showed the editor in 93, 46, 51, 48 and 76 ms. The final right swipe persisted through activity closure. Large-list stress was emulator-only. Full gesture permutations, old Android versions, real sync, all 118 original audit tests and prolonged heap profiling were outside this targeted rerun.

## Dashboard navigation performance · 1 January 2027

**Phone.** Galaxy A52s (SM-A528B), Android 14, 120 Hz. The installed release and debug apps were left alone. Temporary R8 builds used separate application IDs, local test signing, no Internet permission and a synthetic fixture with eight courses, eight timetable slots and sixteen plans. Temporary APK paths were `/tmp/msr-perf-0101/{old,now,opt}/app/build/outputs/apk/release/app-release.apk`, respectively from v1.0.45 (0d69901), staged sources and the updated checkout. Removed all three test packages and device traces. No live portal or personal records.

**Measurement.** One warm-up then five automated semantics taps per route per pass. The two numbers are separate medians, in ms, of the longest FrameMetrics total duration with intended vsync in the first second after each tap. First pass included a 24 s Perfetto sample, second pass had no trace. Frame timings are truncated to ms. This measures stalls, not complete animation duration, input latency or displayed FPS. The baseline is a rebuilt release with instrumentation. Small differences can be noise.

| Route | v1.0.45 | Staged | Updated |
| --- | ---: | ---: | ---: |
| Academics → Home | 98 / 95 | 105 / 94 | 78 / 79 |
| Planner → Home | 90 / 80 | 91 / 92 | 75 / 72 |
| Profile → Home | 107 / 94 | 105 / 94 | 75 / 74 |
| Course attendance | 89 / 79 | 107 / 100 | 82 / 96 |
| Credits & GPA | 141 / 149 | 127 / 125 | 58 / 60 |
| Syllabus | 48 / 48 | 50 / 51 | 68 / 79 |
| Question papers | 55 / 56 | 59 / 59 | 63 / 59 |

The median largest consecutive sampled pill position change on Planner → Home fell from 56% to 8% of travel in both passes. Academics and Profile were already near 8% on warm runs. These are graphics-layer samples, not video. The Syllabus median time from tap to the end of the last frame exceeding 32 ms (intended vsync plus duration) fell from 103 / 111 to 77 / 86 ms, versus 92 / 99 ms on v1.0.45. Its worst frame grew, and Question Papers still trails the baseline. GPA still has several long frames. These measurements do not demonstrate steady 120 Hz rendering or parity on every route.

**Local checks.** Offline wrapper built `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. All 333 JVM tests passed. Synthetic offline API 37 emulator checks covered course and GPA push/pop, GPA storage and editing, glass navigation from all tabs, headers and 2× font sizing. The first normal-speed calendar run reached the correct height monotonically but exceeded the late-step threshold. The documented 5× calendar run passed on both iterations, including the final build across all 12 theme/date cases. The final normal-speed run also exceeded the late-step threshold, with correct final geometry. No threshold or motion spec was changed. Offline resource navigation and cached search across activity recreation both passed. The opt-in public syllabus download was skipped.

## Selector QA corrections · 1 January 2027

The offline wrapper assembled `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. All 333 debug JVM tests passed. Final combined run on an isolated offline Pixel 6 API 37 emulator passed 7/7 in 37.847 s with synthetic data. Coverage included the shortcut endpoints and live wipe, paper contrast and search/filter restoration, Marks preset and custom targets in both themes, accent selection and dashboard dock navigation through GPA. Earlier runs missed a wipe frame, GPA navigation and the paper list's return to the top. The final run used revised sampling and waits for stable geometry and scroll completion. Reviewed both morph directions in the synthetic Settings recording. No physical device, older API, live portal or full instrumentation run.

## Individual course headers · 1 January 2027

Both debug APKs built and 333 JVM tests passed. On an isolated offline API 37 emulator, Phase3CoursesUiTest#courseAndGpaSlideInAndBack passed with one visible course title and 16 dp from Back to the type badge on both pages (19 dp to its text including padding, ±1 dp). Inspected both synthetic captures. No hardware or live portal run.

## Resource subtitles, Home and Archive · 1 January 2027

Offline wrapper build passed 333 JVM tests in 59 suites and assembled both debug APKs. Isolated Pixel 6 API 37 synthetic instrumentation passed 3/3 together. PhysicalHeaderTest checked the Home name shares the Sync row without intersection. Phase6PlannerUiTest measured a 16 dp Archive gap (±1 dp) before selection and after recreation in selection mode. Phase3CoursesUiTest checked both resource heading descriptions, root context, search and reader return. Captures confirm branch and semester under both titles. The scrolled two-line pill was not separately captured. No hardware, portal, release or older API run for this change.

## Header stabilisation · 31 December 2026

Isolated offline API 37 Pixel 6, host GPU, synthetic data. Both debug APKs assembled. PhysicalHeaderTest passed 3/3 with and without preview, including last Marks taps and overflowing Profile. Navigation glass, independent lab 40/50, four loopback refresh tests and eight Planner/GPA tests passed. Paper empty-state rerun passed 2/2 after checking the actual scroll boundary. Broader Phase 3 initially failed PDF toolbar timing and reopening Settings. Original section gesture also missed Marks. Updated those tests, pending full repeat. Node 53/53 and Python 11/11. JVM 331/332 before correcting the new retry fixture (empty responses count as failures).

Local debug comparison, one warm-up then five runs each, no video. Median jank % and p50/90/95/99 ms, PSS MiB before → intermediate build. Home 2.33 17/19/19/20 289 → 2.33 17/19/19/20 287. Academics 3.12 17/19/20/20 294 → 3.79 17/19/20/20 293. Back cancel 6.78 17/19/19/20 303 → 3.23 17/19/19/20 301. Idle sync 0 17/18/19/20 290 → 0 19/21/22/24 288. Active scroll 0 17/19/19/20 290 → 0 20/23/23/24 289. Median valid frame count over 33.3 ms was zero throughout. Removed the experimental dot layer after the slower sync timings. Concurrent host work and different fixtures preclude direct comparison to Desktop retest Home 54.55% and Academics 26.75%. No final speed claim. No hardware, older APIs or live portal.

## Shared selectors and icons · 31 December 2026

**Phase 2 host checks.** The project wrapper assembled debug and instrumentation APKs. The first full JVM run stopped with an EOFException. A forced rerun of `testDebugUnitTest` passed 331 tests across 59 suites with no skips, including three new checks for segment coordinates in both directions, label space and contrast on pages and sheets. The earlier EOF cause is unconfirmed. Both `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` passed ZIP integrity checks. The debug APK contains the new sync vector. A local geometry preview showed the upright crescent and opposing arrows. No Phase 2 emulator or physical-device tests were run. Phase 1 footage covers the earlier Academics preview only.

## Academics selector preview · 31 December 2026

`PortalDashboardTest#semesterFromHomeHidesNonAccountDataNavigatesFourTabsAndReopens` passed after updating obsolete detail Back labels. Pulling down left the synthetic session unchanged. Tapping Sync semester started a new session, preserved the Academics tab and retained the saved data after refresh.

The project wrapper built debug and instrumentation APKs at `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. All 14 UiPolishTest cases passed. Disposable offline Pixel 6 API 37 emulators used synthetic records only.

`Phase3CoursesUiTest#academicSelectorDragAndTap` passed on the updated build, including the host GPU capture run. It drags from Attendance to Marks and taps back. For an interactive recording, optionally pass `-e selectorPreviewSeconds 52` to the runner. The dark-theme capture shows a downward swipe at the top, taps, a drag through the middle tab, settling, vertical scrolling starting on the control and return via the title. Local videos are `captures/academics-phase1/academics.mp4` and `captures/academics-phase1/selector-closeup.mp4`. The close-up is cropped at normal speed. Variable frame timing limits judgments about physical refresh rates. No physical device, API 30, live portal, spoken TalkBack or full regression run.

## Cached recovery follow-up · 31 December 2026

**Host checks.** 322 JVM, 53 JavaScript and 11 Python tests passed. Debug, instrumentation and unsigned R8 release assembly and both lint tasks passed. APK hashes under `app/build/planner-audit/outputs/apk` follow.

- `androidTest/debug/app-debug-androidTest.apk` SHA-256 `2e4448e6c4cd092ba05bf3553d1dfc733f711567670598d704aab65ec784b81e`
- `debug/app-debug.apk` SHA-256 `b11e7a62d79231aab93b0291aba03a5f6b403bad11ba68da78f94b1c59d8688f`
- `release/app-release-unsigned.apk` SHA-256 `a93af3e44e607c162eb371bcfb365827208b00a2e4419d574718fb0cff677a22`

**Issue #2 closure · external PASS.** Antigravity reported seven successful targeted checks on a disposable offline API 37.1 emulator with synthetic data. All three local APK hashes above match the closure report. No further retest is pending for this scope.

- Android restored each missing alarm at the original requested deadline with one operation. Simulated widget exhaustion survived repeated updates and process death. Simulated clock rollback preserved the Planner step, including attempt 98.
- Injected preference and cancellation failures verified error reporting and eventual cleanup. Six Planner tests, two widget tests and the Thursday-to-Friday year-boundary calendar test passed.
- With debug removed, a temporarily signed R8 release copy delivered a private, redacted notification about 95 seconds after its requested time. Evidence was specific to the release package.

Evidence is in the external MSRITian-Planner-Reminder-Closure/FINAL-REPORT.md. API 30/34, physical devices, launcher drag-and-drop and production signing were outside this verification.

## Planner reminder reliability final verification (DEF-REM-002 & DEF-UI-001) · 30 December 2026

**External audit build.** Adaptive deadline-aware recovery (`1, 5, 15`, then `47 × 30 min = 50` attempts, `1,431 min < 24 h`, non-waking `ELAPSED_REALTIME`, strict 1-minute expiry margin before the 24-hour cutoff), `scheduleIfAbsent` receiver pre-arming, persisted non-sensitive `attempt` counter and 1-bit `cleanup_pending` flag, `cancelAlarmOnly` gap-free listener retention, and removal of `hasDelivered` from locked polling. The external report describes fixes following a read-only review. The independent follow-up below supersedes its retry accounting and calendar diagnosis. `PortalDashboardTest#homeCalendarTimetableCrudOverlapRefreshAndIsolation` (`DEF-UI-001`) was updated to match the current UI (`"EEE, d MMM"` / `"EEE, d MMM yyyy"`, separate stacked Home times, `SheetPage("Course")` picker switching from default-checked `CS301` to `CSL302` and back because Compose strips `ACTION_CLICK` from checked `Role.RadioButton`, and `Planner → Week → Edit recurring weekly class`).

**Host and instrumentation results (API 37.1 disposable emulator, airplane mode, synthetic fixtures).** JVM `319/319` passed (`PlannerReminderPolicyTest 13/13`), JS `53/53`, Python `11/11`, debug/release lint `0 errors` (`67` debug / `63` release warnings), R8 release assembly passed. `PlannerRemindersTest 6/6`, `Phase6PlannerUiTest 5/5`, and `Phase11CreditsGpaUiTest 3/3` passed on the post-review build; `DEF-UI-001` passed 4/5 (`pass6`) and 3/5 (`final-5`) with three failures during timetable field readback. The generic timeout message incorrectly named semester sync. Real runtime journeys verified `AppWidgetHost` binding/locking/completion/isolation/sign-out/unbind for both widgets, `adj=900` cached-process deferral and fallback `RETRY` delivery (`+1m → +5m → +15m` progression observed in `dumpsys alarm`), `am kill` process death (`stopped=false`, persistent `RETRY` PendingIntent surviving), real reboot + BFU privacy + `BOOT_COMPLETED` recovery (`12.4 s`), forced Doze/Battery Saver/`RARE` bucket recovery (`29.3 s`), account switching, sign-out, permission toggling, and rapid lock/unlock stress with zero crashes, ANRs, or receiver leaks.

**Limits.** Only `android-37.1/google_apis_ps16k/arm64-v8a` is installed locally; no `sdkmanager` is present, so API 30 and API 34 runtime verification remain pending alongside physical-device fingerprint/Keystore, OEM battery management, and real `NexusLauncher` drag-and-drop widget placement.

**Independent follow-up.** The external pass6 run 1 and final-5 runs 1 and 2 all show setEditableField at line 246 called from line 1579, after successful sync. The exact reason for the failed readback remains unproven. Reacquire editable nodes and retry replacement within the original deadline. Check merged row descriptions for stale content after editing and deletion. Run the calendar test five times on a disposable emulator before closing DEF-UI-001.

**Pending runtime regression.** Exercise the real receiver, including provisional arming, then verify 1, 5, 15 and 30 minute nominal intervals. Send unrelated events before the first and final retry and verify no postponement or budget consumption. Test overlapping deadlines, a new occurrence after exhaustion, reboot, process death and cleanup failures. Verify no extra polling for a visible historical notification alone. The previous emulator evidence predates these changes.

## GPA storage recovery · audit #1

**Regression evidence.** Against 0d69901, the injected initial IOException test failed at the byte comparison after account A wrote over B. The repaired store rejects the edit. Phase11CreditsGpaTest covers missing, empty and historical v1 files, invalid UTF-8, blank, truncated, duplicate, unrecognized and malformed data, wrong ownership, unsupported versions, disappearing files, repeated retries, failed reload and commit, export and merge refusal, cancellation, history corrections, nulls, zeroes, individual picker edits and concurrent edits across reopened handles. The corrupt-store and negative-summary assertions now require rejection.

**Independent review.** Before final verification, added validation before AtomicFile promotes a legacy backup, protected against an ambiguous read followed by absence, captured the target database before dispatch, retained grade points on credit-only changes and limited local slider state to an active drag. Manual grade toggles use the latest stored value. Added a distinct malformed semester, a damaged backup beside a good base, a separate restart check and a synthetic post-commit sync test.

**Build isolation.** The shared checkout changed during testing. One early Planner test failed during concurrent edits. A later JVM run passed 318 tests, but Android dex packaging collided with another build. Superseded runs were stopped. For reproducible results the isolated run uses git archive of 0d69901 plus the ten GPA-related Kotlin files, compared byte-for-byte with the checkout. Use the wrapper offline with --max-workers=1 :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:lintDebug :app:lintRelease --continue. Node passed 53/53 with node --test app/src/test/js/*.mjs. Python passed 11/11 with python3 -m unittest discover -s tools -p 'test_*.py'.

**Isolated results.** All 314 JVM tests passed, including 15 Phase11 tests, with no skips. Debug, Android test and unsigned R8 release assemblies passed. Lint reported zero errors, 61 debug warnings and 57 release warnings, with three hints each. Local copies are app/build/gpa-verification/app-debug.apk, app/build/gpa-verification/app-debug-androidTest.apk and app/build/gpa-verification/app-release-unsigned.apk.

**Device evidence.** Six tests passed on a fresh disposable Pixel 6 API 37 ARM64 emulator. Phase11CreditsGpaUiTest exercised profile privacy, credits and SEE edits, offline reopening, switching accounts, temporary file loss and retry, legacy and interrupted AtomicFile recovery. offlineProcessRestart also passed separate seed and reopen invocations with a force-stop between them. Phase12FeaturesTest covered both backup scenarios including unavailable GPA. PortalDashboardTest.committedImportSurvivesUnavailableExamHistoryStore used loopback fixtures, verified the history request, saved courses and sync timestamp and unchanged damaged bytes. Initially its request counter ran only for holiday fixtures. After extending the counter, Android test assembly, debug lint and all six tests passed. No real portal, physical phone, API 30 runtime, power cut or physical disk failure was tested. Corrupt files require separate recovery. No automatic repair or cross-store transaction is claimed.

## Signed 1.0.45 (75) · 30 December 2026

Production APK `app/build/verified/1.0.45/MSRITian-v1.0.45.apk`, SHA-256 `d85a7b6c90ec46845d355a9c37e5a36f5216d6bcfec23f8c67c26dd9f15c69a2`. Verified packaging, production certificate and checksum. Archived matching R8 mapping locally. Compact builds, 308 JVM tests, 53 JavaScript tests and 11 Python tests passed. Lint reported zero errors, 67 debug warnings and 63 release warnings.

**Offline emulator observations.** After stopping a slow concurrent install, sequential installs succeeded on a fresh disposable API 37 Pixel 6. DashboardRecoveryTest and PortalAccountTest passed. A temporarily unreadable synthetic login recovered without another resume, preserving the committed login. A sustained read failure reached the error state and recovered on manual reload after access returned. The signed upgrade from 1.0.44 preserved first-install time. MainActivity regained focus after sleep and wake without a configured account. A clean signed installation launched.

**Limits.** No physical fingerprint or timed lock reproduction, live portal sync, Android 11 run or public in-app installer test. The synthetic test covers the dashboard model, not a hardware Keystore timing failure.

## Signed 1.0.44 (74) · 30 December 2026

Production APK `app/build/verified/1.0.44/MSRITian-v1.0.44.apk`, SHA-256 `90db00c1c9b864a8384e6bc5842aa68c81ebc89e7e140970dc4ac327c070afc1`. Production certificate, assets, alignment and archive checksum passed. The matching R8 mapping is archived locally. Compact builds, 308 JVM tests, 53 JavaScript tests and 11 Python tests passed. Lint reported zero errors, 61 debug warnings and 57 release warnings.

Four widget checks passed offline on a disposable API 37 Pixel 6 emulator, including retry scheduling and cancellation, row controls, privacy defaults, resizing and sign-out. The signed upgrade from 1.0.43 retained the first-install time. Both the upgrade and clean installation launched offline. Physical Android 14 fingerprint unlock, delayed alarm delivery, live portal and the public updater flow remain unverified.

## Targeted UI rerun · 30 December 2026

**Device observation.** The disposable read-only Pixel 6 API 37 emulator ran offline with animator scale 1.0. Final combined instrumentation passed 4/4 in 80.975 seconds. ThemeShortcutTest checked pixels for an off-centre crescent and sun. resourcesOpenOfflineWithoutPortalCourses passed twice with normal motion. After an initial null pill stage during startup, syntheticRefreshCompletionReturnsToHomeAndDismisses passed alone and in the combined run with the loopback request barrier. floatingSyncAllowsCourseAndTabBack also passed.

**Host checks.** Both debug APKs assembled and 307 JVM tests passed. No live portal, physical feedback assessment, OLED contrast evaluation or API 30 run. The full instrumentation suite was not repeated.

## Quick Tour, skeletons, haptics and appearance · 30 December 2026

**Offline checks.** Each phase passed the JVM suite and debug and instrumentation assembly. The combined changes passed 307 JVM tests in 58 suites, 53 JavaScript tests and 11 Python tests. New host cases cover tour ordering, pending versus cached paper states, slider step rounding, throttling and endpoints, the opposite of the rendered theme and farthest-corner geometry. Release Kotlin compilation passed. Debug lint reported 0 errors, 61 warnings, 3 hints. Release lint reported 0 errors, 57 warnings, 3 hints. The host tests do not exercise Android rendering.

**Artifacts.** Debug APK at `app/build/outputs/apk/debug/app-debug.apk` and instrumentation APK at `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. No installation, signing for distribution or publication in this UI pass.

**Deferred device checks.** The disposable Pixel 6 API 37 emulator was stopped before installation. No instrumentation was run. Antigravity should exercise QuickTourUiTest, a delayed synthetic paper archive with cache and error cases, haptic event counts, appearance persistence, rapid switches, both reveal directions, large text, reduced motion, and API 30 fallback. Check a physical phone separately for tactile quality. No live portal or archive checks.

## Roster fallback and holiday weeks · 30 December 2026

All 53 offline JavaScript tests and 11 Python tests passed. Synthetic cases distinguish missing, conflicting and invalid semester labels. With a supplied roster hint, fresh Events and Exam History were skipped while Attendance, CIE and the blank timetable were read. Header-only pages retained explicit term evidence, conflicting fresh evidence produced a conflict and empty pages did not create an absence hint.

**Android follow-up after UI integration.** Offline debug and instrumentation assembly passed. Gradle reused passing results for 307 JVM tests. On a disposable Pixel 6 API 37 emulator with airplane mode enabled, mobile data and Wi-Fi off and zero network routes, all ten PortalImportTest cases and both schedule scenarios passed (12/12). Coverage includes exact and ambiguous roster matching, account isolation, corrections, replay, timetable conflict rejection and offline reopening.

The ten-course holiday scenario passed again independently. The loopback server counted 23 academic requests on the first sync and 21 on the second with no dashboard semester. The second read skipped Events and Exam History, fetched a blank timetable, committed successfully and preserved the earlier classes. At a simulated 25 hours the cache returned no reuse flags. No live portal, phone, API 30, signing or release testing. Lint was not rerun in this follow-up.

## Local signed diagnostics upgrade · 1.0.43 (73)

The verified production APK is `app/build/verified/1.0.43/MSRITian-v1.0.43.apk`. SHA-256 `012a23a7ac8509c28cbf06901a82e8fe647b1e911250ce7ba4922b3e3178401d`. The local signer verified the production certificate and packaged assets. The checksum and R8 mapping are archived alongside the APK. This is a local test build with no publication.

**Phone observation.** The USB Galaxy A52s on Android 14 had a production-signed 1.0.42 (72) with a different checksum from the local 1.0.42 archive. The browser assets matched. Android accepted 1.0.43 in place, retained the original installation timestamp and reported the expected version. The installed APK checksum matched the new archive. The app was left closed. No phone data inspection or live sync was performed. Both builds, instrumentation assembly, 302 JVM tests and debug and release lint passed.

## Session and cache diagnostics · 29 December 2026

**Offline verification.** The Gradle wrapper passed 302 JVM tests in 55 suites, debug assembly, Android test assembly and release Kotlin compilation. The debug APK at `app/build/outputs/apk/debug/app-debug.apk` contains the matching bridge, parser and debug manifest for extension 2.31. The instrumentation APK is `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. All 11 Python tests passed. One existing sequential-read test missed its fixed observation window during concurrent build and emulator startup. All 51 JavaScript tests passed on a separate rerun with unchanged thresholds.

**Lint.** The initial concurrent run hit an internal Kotlin analysis failure. A separate debug lint run completed with 0 errors, 61 warnings and 3 hints.

**Behavior comparison.** The synthetic reader test compares diagnostics enabled and disabled for normal reads, fresh hints, timing repair, late hints and a rejected Exam History fetch. It checks identical request order, configured pacing pauses and returned academic payloads excluding the read timestamp. JVM tests cover cache explanations and bounded timelines. These checks do not measure live latency.

**Android observation.** Six tests passed on a disposable Pixel 6 API 37 emulator with airplane mode enabled, Wi-Fi and mobile data disabled and zero routes. Synthetic fixtures covered session and reader fields, clipboard equality, deletion, opt-in controls, rejected diagnostic content, automatic sync restriction, denial without retry, notification cancellation and background continuation. The emulator was shut down and removed. No physical device, API 30, genuine login, live portal traffic, external sharing or signed upgrade was tested. No release was produced.

## Local sync safeguards and diagnostics · 29 December 2026

**Host checks.** Offline Gradle wrapper checks passed 300 JVM tests in 55 suites, debug and instrumentation assembly and release Kotlin compilation. All 50 Node tests and 11 Python tests passed. Debug lint reported 0 errors, 57 warnings and 3 hints. The debug APK at `app/build/outputs/apk/debug/app-debug.apk` contains the matching bridge and parser and extension 2.30. Instrumentation output is `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. No signed release was produced for this change.

**Synthetic comparison.** A local in-memory bridge harness used ten synthetic courses, five linked optional pages and 100 ms simulated responses. With identical 400 ms group pauses, the interval from first to last request start was 6,085 ms on the parent revision, 6,080 ms with the new bridge and 6,080 ms with diagnostics on. Each read started 25 requests, peaked at two, and produced equal payloads excluding the read timestamp. With all optional hints present the new bridge started 20 requests in 4,544 ms and produced identical course data. This is one controlled comparison of request scheduling, excluding browser login, Room saves and real network variability.

**Offline emulator.** Nineteen distinct scenarios passed across two runs on an isolated Pixel 6 API 37 emulator with airplane mode enabled, mobile data and Wi-Fi disabled and zero network routes. Tests used local synthetic fixtures. The ten PortalImportTest cases covered corrections, replay, partial recovery, account isolation, protected handoff and reopening. Nine PortalDashboardTest cases covered denial, safe error copying, timetable and events, background continuation, notification cancellation, semester refresh and reopening, restriction persistence, diagnostic field filtering and Settings. The diagnostic UI test verified opt-in, a synthetic sync trace, an explicit glitch mark, a simulated error without its message, matching preview and clipboard, visibility of Share logs and confirmed deletion.

**Final rerun.** After switching preference writes to AndroidX helpers, the five affected settings, diagnostic, schedule and cooldown checks passed again. The disposable emulator was shut down.

**Limits.** No portal access, external sharing, user phone, API 30, genuine process crash or induced ANR. The test invoked the crash formatter with a synthetic exception. App diagnostics are limited to instrumented events and cannot reconstruct a past session. Changes to cached optional data can be delayed. Portal limits, exact absence wording and the reported incident remain unconfirmed.

## v1.0.41 (71) · Production release checks

**Offline host checks.** Passed 296 JVM tests in 53 suites, 48 JavaScript tests and 11 Python tests with zero skips. The wrapper assembled the debug, instrumentation and compact release APKs. Debug lint reported 0 errors, 58 warnings and 3 hints. Release lint reported 0 errors, 54 warnings and 3 hints. The APK verifier checked package isolation, bundled assets, version 71 and 16 KB alignment.

**Offline emulator checks.** Sixteen scenarios passed across runs on a disposable Pixel 6 API 37 emulator with airplane mode enabled and Wi-Fi and mobile data disabled. Tested archive cache writes and favourites, offline Resources, theme selection and restart, attendance statuses, Marks, GPA, chart scroll, Archive selection, Home calendar, and synthetic portal timetable and error flows. The Archive test waits for the page to settle and cancels the model before fixture teardown. The Home calendar passed at 5× animation duration after its test accounted for time between sampled frames. Live services and physical devices were outside this run.

**Production output.** The local signing archive for this release is `app/build/verified/1.0.41/MSRITian-v1.0.41.apk` with its SHA-256 checksum and R8 mapping alongside it.

## Dashboard UI polish

**Host checks.** The offline wrapper passed debug and instrumentation APK assembly, release Kotlin compilation and 296 JVM tests in 53 suites with zero skipped. Retried with Kotlin incremental compilation disabled after a cache read failed. Verified both APK signatures. The files are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`.

**Emulator.** Twelve targeted scenarios passed across isolated runs on the Pixel_6 API 37 emulator in airplane mode with synthetic fixtures. Coverage included the Marks estimator and published finals, SEE pass-chip grouping and Profile GPA privacy, rounded attendance copy, chart overflow and end summaries in both modes, and dates at 2× font size. Also checked the Home month collapse in both themes, Planner chevrons and timetable reopening, the shared detail Back transitions, and Archive selection, header position, Cancel, system Back and confirmed deletion.

**Reruns.** An initial combined run hit a closed Room connection. The chart regression now swipes the plot and waits for the model to stop before closing its fixture database. The full Planner test checks arrows after creating a timetable entry and waits for the IME layout to settle before comparing positions. The attendance test waits for the updated class count before checking that the recovery controls disappeared. These scenarios passed on rerun. Physical devices, spoken TalkBack, live portal, lint and release APK packaging were outside this run.

## Accent colours · Phase 7

Offline debug verification passed 296 JVM tests in 53 suites and the 12-test targeted Android run on the existing API 37 emulator. The first combined instrumentation run timed out and later hit a closed Room connection. The tests now await model shutdown before closing the synthetic database. The final combined run passed. For a separate process boundary, run ThemeDurabilityTest with `-e themeRestart seed`, force-stop only the debug emulator package, then run with `-e themeRestart verify`. Three pairs passed using isolated test stores.

Reviewed 18 synthetic GPA and picker renders plus six focused onboarding renders. Dark Monochrome measured 7.08:1 and 6.74:1 against pixels beside the title and subtitle. The test-only capture layout was removed. API 30, physical haptics, spoken TalkBack, live portal and emulator reboot were not checked. The Phase 6 timing demo missed a fixture label and yielded no timing result. No performance claim is made.

## Accent colours · Phases 3 and 4

On the existing API 37 emulator at 420 dpi, Phase3CoursesUiTest.accentPickerSelectsEveryColourAndKeepsAppearanceIndependent passed at 1080×2400 with font scale 1.0 and 840×1920 with 1.6. Restored display settings. Pass instrumentation arguments `-e frames true` for picker captures. Add `-e accentTour true` for the separate eight-screen dark Pink comparison route. Synthetic counts have no reported percentage or published marks. Use a populated fixture for status and chart visual coverage in Phase 6.

Phase 4 passed 294 JVM tests in 53 suites, debug and test APK assembly, release Kotlin compilation, AppearanceTest, DashboardAppearanceTest, the standard picker check and the comparison route. Installed only on the emulator using `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Full accessibility, API 30, secure dialog semantics, reader and portal runtime checks, lint and release packaging remain for Phases 5–7. No real portal or physical device used.

## Accent preferences · Phase 2.2

Two new regressions failed before correction. The final offline wrapper run passed 293 JVM tests in 53 suites with zero skips, including 14 preference tests, and compiled release Kotlin. Built and installed `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` on the already running API 37 emulator. Synthetic AppearanceTest and DashboardAppearanceTest passed (2/2). No phone, live portal, API 30, lint, release packaging or picker visual checks in this pass.

## Question papers · POSTFIX-001

The expanded synthetic regression failed before the change and all 14 relevance tests passed after it. Full offline wrapper verification passed 272 JVM tests in 51 suites with zero skipped. Android instrumentation compiled and both debug APKs assembled. The saved 90-listing replay reproduced the previous 14,902-ID parser output and 154-selection coverage CSV byte for byte, with zero targeted and personal gaps. No Android runtime or live crawl in this pass. Antigravity should repeat the 439 cases and all 42 profiles against the new build.

## Question papers · Final audit phase 3

Offline wrapper tasks :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleDebugAndroidTest passed. All 271 tests in 51 JVM suites passed without skips. Local outputs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`.

Saved replay covered 24 departments, 90 listings and 14,902 IDs. All 154 selections retained their previous counts (66 curriculum, 79 archive only, nine empty). Zero differences in targeted versus exhaustive recommendations with empty and fully mapped synthetic enrollment.

For Antigravity, run both ArchiveCacheTest cases on Android and independently exercise failed publication, cancellation and retry. Check that a failed replacement leaves favourites unchanged, a metadata exception preserves the new cache, and offline reopening retains bookmarks. Repeat numbered subject checks for full and shortened titles, initials, mismatched parts and archive visibility. Compare live coverage and first-year cycles against the previous audit. Record unavailable runtime targets separately.

## Question papers · Final audit phase 2 (FINAL-OBS-002)

Six ArchiveResilienceTest JVM checks passed and Android instrumentation compiled. Run ArchiveCacheTest.favouriteFormatsFollowOnlyCommittedListings on Android to verify interrupted writes, published content at callback time, metadata failure and recovery with favourite and bookmark preservation. Runtime checks deferred to Antigravity.

## Question papers · Final audit phase 1 (FINAL-OBS-001)

The synthetic numbered-title regression failed before the fix. Afterward the offline debug JVM suite passed, instrumentation compiled and debug assembly succeeded. Cases cover omitted and incorrect parts, complete initials, named branches, printed headers, prior links and branch visibility. Android runtime and independent verification remain deferred until after phase 3.

## Question papers · Re-audit remediation phase 5

**Host checks.** Offline wrapper testDebugUnitTest (270 passed, zero skipped), compileDebugAndroidTestKotlin and assembleDebug succeeded. Debug output at `app/build/outputs/apk/debug/app-debug.apk`. Both indexes regenerated identically in temporary storage. The 90 saved pages yielded 14,902 IDs with identical phase 4 parser output. Of 154 branch terms, 66 had curriculum matches including all 34 B.E. first-year terms, 79 had archive rows only and nine had no primary results. The targeted and exhaustive selections agreed with empty and full mapped synthetic enrollment (514 vs 782 planned branch routes). This measures routing consistency under the same matcher.

**Review.** Full mapped synthetic enrollment selected 10 of the original 58 flagged profile/file pairs including four full AL58 titles and six exact variants. The other 48 lack sufficient evidence for promotion. Independently verify headers, original and expanded enrollment profiles, live route drift, device cache migration, offline operation and load behavior in the external rerun. No Android runtime checks in this phase.

## Question papers · Re-audit remediation phase 4

**Host checks.** `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug` passed 268 JVM tests with zero skipped, compiled instrumentation and built `app/build/outputs/apk/debug/app-debug.apk`. New tests cover 100-route bursts with deterministic final order, grouped search/filter equivalence and failure route reporting. Phase 4 parsed rows exactly matched phase 3 on all 14,902 saved IDs across 90 pages. The 154-selection replay matched phase 2 with no additional same-year matches under exhaustive routing.

**Local benchmark.** JBR host with a 512 MiB heap cap, 90 preloaded saved HTML strings, first pass discarded, then five parser passes. Median elapsed times were 87.0 ms before phase 3, 220.9 ms after phase 3 and 83.4 ms after phase 4. Per-pass parser-thread allocation was about 268, 96 and 58 MB respectively (cumulative allocation, not peak heap). Timings are illustrative and include JVM warm-up variability. An additional host run using a 256 MiB heap cap processed 15k, 30k, 75k, 150k and 300k synthetic records in pages of 3,000, retaining parsed rows, selecting an exact synthetic enrollment, grouping and searching by code and year. Every row matched as expected. The synthetic input used a repeated subject and does not measure Android rendering, disk I/O or network latency.

**Deferred.** Run `ArchiveCacheTest.streamingCacheReadsOldArraysAndReopensAfterCorrections` on Android after phase 5. Verify offline cache upgrade, document handoff after format corrections, UI responsiveness and stable search/scroll during incremental updates, cancellation, and retained memory across repeated use. Instrumentation was compiled only. No emulator, live website, Drive or physical-device test was run.

## Question papers · Re-audit remediation phase 3

**Local evidence.** Offline wrapper JVM tests (266 passed, zero skipped), instrumentation compilation and debug assembly passed. Synthetic tests cover markup changes, incomplete and conflicting records, multibyte boundary and malformed encoding, programme corrections, future sessions and saved formats. Replayed 90 saved pages and compared 14,902 raw paper records with the pre-change parser. Differences were confined to whitespace. The 154-selection coverage CSV matched phase 2. No device or live network run. Recheck source changes and native/external transitions in Antigravity after phase 5.

## Question papers · Re-audit remediation phase 2

**Host evidence.** `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug` passed 259 JVM tests, zero skipped, compiled instrumentation and built `app/build/outputs/apk/debug/app-debug.apk`. An earlier assertion assumed manual discovery skipped unchanged departments. The revised test asserts the exact forced year-link requests. Synthetic checks reached 192 healthy departments among 200 in 25 batches across reconstructed discovery instances with the first eight failing. Also covered directory retry timing/reset, weekly same-count Architecture year 5 discovery, incomplete removal evidence, route retirement and reappearance, and learning a personal route without All papers.

**Offline snapshot.** Replayed 24 departments and 90 year links. Phase 1's 154-selection coverage CSV was identical (66 curriculum, 79 archive only, nine empty). No targeted versus exhaustive match differences under the same rules for empty enrollment and full mapped synthetic enrollment. This checks the bundled routes separately from the synthetic discovery tests.

**Antigravity after phase 5.** Check actual network traffic and cancellation in each scope, cold/warm and offline reopening, new departments and year links without All papers, process death between batches, manual retries and confirmed retirements. Confirm selection switching never shows unrelated programmes and discovery outages leave known results usable. No emulator, device or live website run during this phase.

## Question papers · Re-audit remediation phase 1

**Local verification.** `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug` passed 254 JVM tests with zero skipped, compiled instrumentation and produced `app/build/outputs/apk/debug/app-debug.apk`. New checks cover optional directory failure and cancellation, damaged preference types and route identifiers, prior title conflicts and accepted short names, and mixed-term display codes. Saved-page replay reproduced the previous 154-selection coverage table exactly (66 curriculum, 79 archive only, nine empty). Targeted and exhaustive same-year searches produced identical engine matches for empty and full synthetic curriculum enrollment. This does not measure independent relevance accuracy.

**Deferred to Antigravity after phase 5.** Repeat NEW-001–005 including offline cached All papers, genuine partial failures, corrupted Android discovery preferences, 58-character exam labels at 1.6× and 2×, prior-title conflicts and All semesters. Run resourcesOpenOfflineWithoutPortalCourses with Wi-Fi on and off. The synthetic cache now includes its B.E. programme. No device or live network run in this phase.

## Question papers · Post-audit verification and Antigravity rerun · 28 December 2026

**Host checks.** `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug` passed 249 JVM tests with zero skipped, compiled instrumentation and built `app/build/outputs/apk/debug/app-debug.apk`. Both generated indices reproduced byte for byte. Synthetic tests include cancellation contention, count-less HTML rejection, public directory growth and caching, historical MCA, supporting departments, reviewed common headers, code display and partial enrollment.

**Saved website replay.** The directory yielded 24 departments and 90 year links. All 14,902 distinct IDs parsed. Verified 18 programme overrides, 65 historical MCA entries, 10 Soft Skills matches and 34 shared-header matches across selections. Across 154 degree and semester selections without enrollment, 66 had recommendations, 79 had archive only, and nine had neither (ASE 6–8, ARCH 9–10, AIDS/AIML/CSE-AIML/CSE-CS 8). Targeted branch plans totalled 514 route selections versus 782 for broad plans before caching. No extra matches appeared when the same matching rules ran against every same-year listing for either empty enrollment or synthetic enrollment containing each term’s entire mapped curriculum. This measures route completeness against the engine, not independent relevance accuracy.

**Pending Antigravity verification.** Rerun DEF-001 through DEF-017 using the prior audit as baseline. Compare all 58 uncertain profile/file pairs independently and keep unresolved cases separate. Exercise historical MCA, ARCH semester 4, ASE semester 5, standalone departments and first-year cycles. Check directory growth, cached launch, failed discovery, missing counts, cancellation under slow networking, rapid scope changes, and actual request counts. Check current codes, large fonts, long exam labels, refresh feedback, and legacy favourites with and without local files. Repeat offline instrumentation with connectivity explicitly disabled, then run online separately. Recheck live Drive samples and the upstream 404. Include API 30 and physical hardware if available. No emulator, device, live website, Drive or Antigravity run during these changes.

## Seven UI changes · 28 December 2026 · 1.0.40 (70)

**Offline host evidence.** `./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --continue` passed. JVM 241/241 and `node --test app/src/test/js/*.mjs` 48/48 passed, zero skipped. Debug lint reported 0 errors, 53 warnings, 3 hints. UiPolishTest covers shared dock position, intermediate PDF frames and reversal, batch options, Portal stages and failure reassurance, wheel boundaries, input validation and all 1,440 minute round trips.

**Local artifacts.** `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. No installation or distribution.

**External evidence.** Gemini initially reported 9/11 passes. After correcting the Week labels, Gemini reported Settings/calendar passing, Planner passing on retry and a reproducible Monday click timeout in the timetable import test. Its follow-up verified PDF GoTo with an XYZ destination and long Portal errors with scrolling and pinned actions. The Fit destination was absent from renderer results. API 30 was unavailable. The disposable reader Back sentinel and compact Marks return were inconclusive.

**Direct verification · 28 December 2026.** Offline Pixel_6 API 37, synthetic debug fixtures only. Reproduced the redundant Monday click timeout. After correcting the calendar and default-course test steps, PortalDashboardTest.portalTimetableAndEventsImportDisplaysBranchSectionPreservesManualAndReopensOffline passed through Week, manual class, conflict without reassurance and offline reopening. Phase3CoursesUiTest.plannerAgendaHomeAndWeekPersistOffline passed twice after waiting for typed values and PM selection without sending keyboard Back. PortalDashboardTest.onlyFailureAllowsCaptureAndCopiesSafeDetails passed. All four final runs reported OK (1 test). Restored airplane mode, Wi-Fi and mobile data. Physical haptic feel and live sync remain untested.

**Host follow-up.** Both debug APKs assembled at the paths above. Offline testDebugUnitTest --rerun passed 249/249 with zero skipped. lintDebug passed with 0 errors, 55 warnings and 3 hints. Checked 26 recovery strings and the generic save failure for blanket unchanged-records claims.

## Question papers · Phase 4 and combined Antigravity handoff · 28 December 2026

**Host checks.** `./gradlew --offline :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin --max-workers=2` passed 234 JVM tests with zero skipped and compiled Android tests. The first run exposed repeated-ID row leakage and semester filtering in All papers. Both regression checks passed after correction. Replaying 90 saved public listings classified 14,902 IDs by filename (9,502 PDF, 5,386 DOC, 11 DOCX, two images and one unknown) and constructed Drive links. No live downloads, external app launches, device tests or Antigravity run.

**Pending device checks for all four phases** — use synthetic profiles and public papers only.

1. Compare first-year Physics and Chemistry cycles, later engineering semesters and MBA, MCA and Architecture against the website. Check a shared paper, a reviewed prior code, an unrelated branch, an unsupported term and duplicate IDs.
2. Check My subjects with enrollment and Branch papers without it. Switch semesters, change profiles, search by course code, combine exam type and year, clear filters and try All papers including B.E. Unclassified. Verify no personal matches leak across profiles.
3. Try a fresh load, partial network failure, retry, pull to refresh and offline relaunch. Confirm cached listings survive. Check the keyboard, scrolling and scope labels on a narrow screen in both themes and at large font scale.
4. Open, star, bookmark and reopen a PDF offline. Remove its download and reopen it. Star DOC, DOCX, image and unknown entries, restart and open from Favourites. Verify external handoff, missing-handler feedback, no PDF download or reading history for external files, and legacy favourites with and without local files.

## Question papers · Phase 3 relevance · 28 December 2026

`./gradlew --offline :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin` passed 231 JVM tests and compiled the instrumentation tests. Synthetic cases covered profile isolation, normalization, course selection, prior-paper ordering, repeated codes, old schemes, conflicting filenames, multi-code headers, programme/branch/semester mismatches, first-year cycles and archive fallback. Regeneration reproduced the bundled rules byte for byte.

**Host replay.** For all 154 degree/semester selections, the compiled Kotlin engine processed the saved public website snapshot with empty enrollment. After excluding mixed old-scheme groups and conflicting filenames, 58 selections had curriculum results, 86 used the labelled primary archive and 10 lacked both. These were Aerospace 5–8, Architecture 9–10 and semester 8 in AI & DS, AI & ML, CSE (AI & ML) and CSE (Cyber Security). All 34 first-year engineering selections had curriculum results. These counts describe the snapshot without student enrollment, not accuracy on actual accounts. No emulator, physical device, live portal or Antigravity run. Combined device verification remains deferred until Phase 4.

## Question papers · Phase 2 fetching · 28 December 2026

`./gradlew --offline :app:testDebugUnitTest` passed 225 tests with zero skipped. Synthetic archive checks cover independent routes, expanded HTML, partial listing rejection, stale and manual refresh, duplicate IDs, source-group boundaries, cancellation, concurrency, file corrections, legacy offline fallback and storage failures. The Android AtomicFile implementation and on-device network behaviour still need device verification.

An offline host replay of the compiled Kotlin parser and index against 90 saved public pages recovered all 14,902 distinct IDs. Listing, effective programme, semester, codes and title matched the Phase 1 export after trimming whitespace. Regeneration produced a byte-identical index. All 154 degree/semester plans were inspected. Architecture 9–10 have no published listing. The wider year and unclassified routes collectively reach the source pages of all 1,172 previously missed B.E.-labelled files, which include misclassified files. The default plan is narrower. No live downloads, Android device runs or Antigravity tests in Phase 2. Combined Antigravity verification is deferred until after Phase 4.

## DatePicker final verification

**Closed · 28 December 2026.** Antigravity tested the local working tree based on `main` at `9d3344e` using synthetic data on one disposable, read-only Pixel 6 API 37 emulator (420 dpi, en-US, airplane mode, Wi-Fi off). The [final report](captures/datepicker-final/REPORT.md) and 144 supporting files document the results against the [adaptive baseline](captures/datepicker-adaptive/REPORT.md).

| Check | Final result |
| --- | --- |
| Keyboard Done | **24/24 passed** across 1080×1400 and 840×1320, both themes, 1.6× font. Real Gboard taps and `ACTION_IME_ENTER` hid the keyboard without saving or dismissing. The editor preserved drafts and validation. Explicit confirmation saved valid dates and rejected impossible dates. |
| Accessibility | **Passed.** Live TalkBack gave one focus stop per day or year and announced selected and disabled states without repeating numbers. Android exposed selection through `isChecked`. Disabled onboarding dates rejected activation. |
| Dismissal | **Passed.** Outside taps, including the 6 dp and 12 dp margins, cancelled once without saving. Blank areas inside the card, disabled controls, swipes and scrolling kept it open. |
| Calendar | **8/8 passed** at 1080×2400 and 840×1866 in both themes. Heights were 1,331 px at 1.0× and 1,379 px at 1.6×. Height, header, weekday and action positions varied by 0 px across December 2026 and February, March and May 2027. Rows stayed 48 dp tall. All four short-screen configurations kept labels and actions pinned. |
| App flows | **Passed.** Smart Timetable, secure Planner and secure onboarding passed offline smoke checks. No secure windows were captured. |

**Limits.** With Gboard’s one-time banner visible, scrolling exposed every control in 61 dp of available height. Repeated Done presses during the banner were untested. One light-mode TalkBack diagnostic timed out, but the screenshot confirmed the announcement. Physical devices, other locales, RTL and mid-dialog configuration changes were outside scope. Antigravity restored emulator settings, shut down the AVD and removed the temporary test.

## v1.0.40 (70) · Planner empty states · 28 December 2026

The 15 supplied SVG paths matched the Android vector path strings, stroke attributes and rotation pivots. Before the test pause, 210 JVM, 48 JavaScript and 11 Python tests passed. The Pixel 6 API 37 test matched the To-do and Week title positions and found an Archive offset while entering the page. Archive now uses page-local coordinates for placement. The owner deferred the emulator rerun, task lifecycle checks, large-font checks and further tests. The emulator was shut down.

Production APK path: `app/build/verified/1.0.40/MSRITian-v1.0.40.apk`.

## v1.0.40 (70) · Pending emulator verification · 28 December 2026

Verified commit `5d9a8a9` on `codex/profile-reader-calendar-polish` using a single read-only `Pixel_6` emulator (`arm64-v8a`, Android 17 / API `37.1`, `1080×2400` @ `420 dpi`) in airplane mode with Wi-Fi disabled and synthetic fixtures only. No production source edits, commits, pushes or releases were made. Logs, CSV frame traces and screenshots are saved under `captures/v1.0.40-emulator/`.

**APKs reused / rebuilt.** The pre-existing `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` (`00:50`) predated the `00:52` edits to `Dashboard.kt`, `PlannerEmptyState.kt` and `Phase6PlannerUiTest.kt`, so both were rebuilt incrementally offline (`captures/v1.0.40-emulator/build-debug-incremental.log`) before rerunning Planner empty states. The signed production APKs (`app/build/verified/1.0.39/MSRITian-v1.0.39.apk` and `app/build/verified/1.0.40/MSRITian-v1.0.40.apk`) matched their `.sha256` records and were newer than all `app/src/main` files; neither was rebuilt.

**Test-harness change kept.** Updated `Phase3CoursesUiTest#homeCalendarCollapseMovesTimetableToExactWeekHeight` to sample `timetableTop()` directly inside `OnPreDrawListener` with `SystemClock.uptimeMillis()` and write all 12 CSV traces before asserting `maxTailStep`.

**Results.**

| Area | Status | Observations & evidence |
| --- | --- | --- |
| 1. Planner empty states | **PASS** | `emptyPlannerGuideYieldsToFirstTaskAndReturnsAfterCompletionOrDeletion` failed on the stale `00:50` APKs (`expected:<1395> but was:<1309>`, `01-planner-empty-states.log`), then **passed** (`22.449s`, `01-planner-empty-states-fresh.log`) after the incremental rebuild, confirming Archive receives the completed task and widget open count excludes the guide. Across the matrix, art and title tops aligned identically on To-do, Week and Archive for `light-std`, `dark-std` and `light-reduced` (`animator_duration_scale=0`) (`titleTop=1395`, `artTop=1122`, `artH=96.0dp`), `light-largefont` and `dark-largefont` (`1.6×` font: `titleTop=1406`, `artTop=1133`, `artH=96.0dp`), and `light-small` / `dark-small` (`720×1280` @ `320 dpi`: `titleTop=833`, `artTop=638`, `artH=89.5dp`, confirming the art shrinks first on short screens). On `1440×2560` @ `480 dpi` (`light-large-layout`), `artTop=1190/1190/1190` (`artH=96.0dp`) and title tops were `1502/1502/1503` (1 px / `0.33 dp` rounding delta). Hints and arrows stayed clear of text and `Add To-do` in all layouts, and returning to To-do showed the empty state immediately without replaying the draw-in. Screenshots: `captures/v1.0.40-emulator/planner-{light,dark}-std-{todo,week,archive}.png`, `planner-light-largefont-todo.png`, `planner-light-small-{todo,archive}.png`, `planner-light-large-layout-todo.png`, `planner-metrics.txt`. |
| 2. Home calendar (5×) | **PASS with emulator frame-jitter caveat** | Ran `homeCalendarCollapseMovesTimetableToExactWeekHeight` with `calendarSlow=true`, `frames=true` and `animator_duration_scale=5.0` across 4-, 5- and 6-row months (`2027-02`, `2027-03`, `2027-05`), first and last week, light and dark (`02-home-calendar-5x-all12.log`, 12 CSVs at `calendar-{light,dark}-*.csv`). All 12 landed at exact `1285.0px` with `0` reversals and `0` final jumps. Four traces passed the raw `13.125px` (`5dp`) tail step check (`dark 2027-02-01`, `dark 2027-03-31`, `light 2027-02-01`, `light 2027-02-28`); the other 8 exceeded it by `0.875–2.875px` (`14–16px`) solely during `21–34ms` headless emulator frame ticks (`7.3–11.1px/frame` normalized to 60 fps). Compare with ideal `FastOutSlowInEasing` at 5× (`5.23px/frame` @ 60 fps, `10.18px/frame` @ 30 fps). |
| 3. Marks calculator | **PASS** | `Phase4MarksUiTest#twentyPlusThirtyCalculatorUsesOnlyTwoComponentsInBothThemes` passed (`4.558s`, `03-marks-20-30.log`; earlier stale selector did not reproduce). Extended matrix (`03-marks-full-matrix.log`, `marks-{light,dark}-{20-30,zero-pending,theory}.png`) verified 20+30 presets (`30/50`–`50/50`), slider and target explanation staying out of 50 with pending `T2`/`A/Q2`, impossible target (`Max 45/50`), published zero (`Max 20/50 counting zero.` with pending toggle), and standard theory comparison (`Avg 2 tests` / `Best 2 of 3` shown for theory and absent for 20+30) in both themes. |
| 4. PDF reader | **PASS (Android 11 fallback BLOCKED)** | `resourcePdfPinchAndSelectEmbeddedText` with `previewDark=true` passed (`28.68s`, `04-pdf-dark-touch.log`; with `frames=true`, `29.639s`, `04-pdf-dark-touch-frames.log`, `preview-dark-*.png`), verifying pinch, double-tap, text selection/copy, search, touch tap on `Go`, favourites and dim toggle. Additional 6-page dark-mode checks (`04-pdf-extra-rerun.log`, `pdf-extra.txt`, `pdf-dark-*.png`, `pdf-nav-sheet-{half,full}.png`) verified controls hiding during active scroll (`scroll_hidden=true`) and returning after fling settle, viewport-majority counter (`Page 2 / 6`), search next/previous (`1 of 3` → `2 of 3` on page 3 → `1 of 3` on page 1) and `X` clearing highlights, `Dim pages` persisting across close/reopen, half/full navigation-sheet drag with grid scrolled away from top, status-bar restoration on exit (`false` → `false`), Share sheet (`com.android.intentresolver`), Save to phone launch (`pdf-intent-save.png` captured mid-launch blank transition) and `Open with` handoff (`com.google.android.apps.docs`). **Note:** the dark-mode popup menu (`preview-dark-menu.png`) renders slightly translucent over page text. **BLOCKED:** Android 11 fallback (only `android-37.1` system image is installed). |
| 5. Resources | **PARTIAL / Official PDFs BLOCKED** | No offline official syllabus PDF snapshots exist in the checkout or temp directories (only `app/src/androidTest/assets/syllabus/synthetic-preview.pdf`), so multi-branch/year/edition official PDF sampling is **BLOCKED**. Synthetic offline checks passed: `savedPaperCanBeBookmarkedAndReopenedFromLibrary` (`05-06-saved-paper-and-profile-settings.log`), `profileSettingsAndResourcesHomeInBothThemes` (same log), and question-paper spot-check (`05-resources-qp-c.log`, `resources-qp-{grouped,filter-menu}.png`) covering grouping (`25EI51 · 2 papers`), code-alias search (`EI52`), anchored `Exam type` filter menu and blue downloaded tick on `Dec 2025 · SEE`. |
| 6. Settings navigation & pickers | **Nav PASS · DatePicker overlap at 1.6× [resolved in follow-up](#datepicker-final-verification)** | Real system gesture back verified both cancellation (stayed in Settings; predictive-back `<` bubble visible in `settings-gesture-mid.png`) and commit (returned to Profile) (`06-settings-gesture.log`). Three-button mode Back and fast-tap recovery passed (`06-settings-threebutton.log`, `06-settings-slide-5x.log`). The 5× mid-slide frame (`settings-threebutton-mid.png`) confirmed `Sync again` slides in unison with Profile while the bottom dock reveals as Settings slides away. Shared `DashboardTimeSheet` at `1.6×` font rendered cleanly in light and dark (`picker-time-{light,dark}-large.png`). **App defect:** `DashboardDatePicker` (`DashboardDatePicker.kt:28,30`) uses a fixed `Modifier.height(440.dp)`, which causes Material 3 weekday headers (`T`, `W`, `T`, `F`, `S`) to overlap the first week row (`1–5`) at `1.6×` font scale in both light and dark (`picker-date-{light,dark}-large.png`, `06-pickers-largefont-c.log`). Mode toggle is absent and picker height does not jump across months. |
| 7. Signed release smoke check | **PASS (synthetic DB seed N/A on release)** | Verified SHA-256 of `MSRITian-v1.0.39.apk` (`8d3df997…`) and `MSRITian-v1.0.40.apk` (`68677941…`) (`07-release-smoke.log`). Uninstalled pre-existing `v1.0.8 (36)` on the disposable emulator. Clean install of `v1.0.40 (70)` succeeded (`firstInstallTime=2026-12-28 01:25:21`, offline cold launch `1643ms`, force-stop reopen `1000ms`, zero crashes). In-place upgrade `v1.0.39 (69)` → `v1.0.40 (70)` succeeded with `firstInstallTime` preserved (`2026-12-28 01:25:36`), `lastUpdateTime` updated (`01:25:44`), installed `base.apk` SHA-256 matching `68677941…`, offline cold launch `978ms` and zero crashes. Launch/reopen screenshots (`release-v1.0.40-upgraded.png`) show the expected `FLAG_SECURE` black capture on onboarding. Synthetic Room state cannot be injected into the non-debuggable release APK. |

All emulator settings modified during the run (`airplane_mode_on`, `wifi_on`, `animator_duration_scale`, `font_scale`, `navigation_mode`, `wm size`, `wm density`) were restored and verified, and the temporary `Pixel_6` emulator was shut down. The temporary helper test `V1040VerificationTest.kt` was removed after collecting evidence.

## v1.0.39 (69) · Combined local pass continuation · 27 December 2026

Codex reached its usage limit during the syllabus catalogue work. Aru continued on the existing local checkout at the owner's request. The 20+30 assessment calculator and Preview scroll-control changes already passed the focused offline tests before the interruption. No live portal/authentication changes, new worktree, commit or publication were made.

Completed the official-source syllabus catalogue and generated search/course-page indexes using the public snapshots already downloaded locally. Refined explicit elective-table recognition, restricted semester mappings to the department's advertised year and matching cover evidence, preserved historical keys/index identities, and fixed the Edition row's null callback compilation error. Updated `CatalogueTest`, `CourseIndexTest` and the previously stale Quick Tour step expectation; added five focused updater tests and the annual update instructions in README.md. The audit is `captures/syllabus-coverage-v1.0.39.txt`.

Coverage: 75 catalogue entries across 20 degree branches, with 63 distinct PDF digests referenced (65 source digests parsed in the audit). All referenced source bytes, index SHA-256 identities, course-page bounds and search index presence checked locally. Classification metadata includes 309 Core, 98 Electives, 158 Labs, 264 General and 735 Unclassified indexed rows. This is not an exhaustive manual per-course reference audit. Unclassified rows are shown honestly; do not infer scheme category from title alone. Official listing gaps: AIML semesters 7–8 (advertised year-four document cover says semesters 5–6); IEM semesters 1–2; MBA semesters 3–4 (ambiguous listing). Chemistry, Humanities, Mathematics and Physics do not have independently verified degree syllabus listings in the captured public pages. Some advertised documents cover only electives or partial schemes; verify coverage before claiming completeness.

Final incremental offline `:app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleRelease` succeeded. 208 JVM tests passed, 48 JavaScript tests passed and 11 Python tests (six packaging plus five syllabus updater) passed. Debug lint: zero errors, 53 warnings, two hints; release lint: zero errors, 48 warnings, two hints. No emulator or physical-device UI tests were run for this combined pass per owner direction. Pass 1's remaining injected light-mode touch page-jump retest is deferred; accessible Go and dark PDF navigation passed previously. Other deferred manual checks: PDF controls reveal while scrolling, pinch/text/search, 20+30 vs normal theory target behaviour, official syllabus branch/edition/category/page navigation and saved PDF/bookmark retention. User will test the installed app and report feedback.

Production APK: `app/build/verified/1.0.39/MSRITian-v1.0.39.apk`; SHA-256 `8d3df997692aea33f8417cb4392bc3704864e8662fedcc9ca573b2afa4cee12a`. Signed and package/certificate/alignment verified. Installed in place on Galaxy A52s from 1.0.38 (68) to 1.0.39 (69); original first-install timestamp preserved and installed APK hash matched. No uninstall, data clear, portal launch or device UI verification. Keep the existing checkout and avoid repeating this completed build/install.

## Dashboard and reader polish · Pass 1 · 27 December 2026

The incremental offline debug and instrumentation builds succeeded. The APKs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. The focused JVM test passed all ten local greeting boundary cases. Full regression, lint and the release build are deferred to pass 3.

A single read-only Pixel 6 emulator ran Android API 37 ARM64 at standard text size with airplane mode enabled and Wi-Fi disabled. All records and PDFs were synthetic. The reader’s indexed navigation passed in light and dark, resolving the deferred dark rerun. The PDF captures showed the floating controls above unshaded pages. The final inset keeps document text clear of the Android status icons. The reader now dismisses the numeric page-jump sheet before applying the jump, matching the navigation panel’s behavior.

The Resources walkthrough passed in both palettes, including the pinned branch with a matching entry in the alphabetical list, branch search, the anchored exam menu, cached papers, Favourites and Undo. The dashboard navigation check passed the Attendance and Marks gestures, both course-detail Back paths, Settings scroll restoration after Edit login and the Planner tab gestures. Quick Tour replay passed with one Resources stop after Credits & GPA. The Planner check passed after updating its stale Course picker selector. The real software keyboard stayed open, title focus stayed in place, and the Type row kept its position while choosing Exam. The same test saved and reopened the to-do with its selected course.

Profile and Settings passed in both palettes, including protected GPA values, the ready, cooldown and syncing states, the progress pill, fresh Settings opening at the top, sign-out confirmation and dock restoration. The sync states were driven by synthetic local fixtures. Live sync, physical-device behavior, TalkBack speech, reduced-motion behavior and larger text sizes were outside this emulator run.

The final reader checks passed in both palettes. An earlier light-mode run using an injected tap on Go timed out waiting for the expected page. The final light-mode check used the accessible Go action and reached the exact page. The owner paused further verification, and the temporary emulator was shut down.

Application files changed in this pass include `AcademicsScreen.kt`, `AcademicAlertSettings.kt`, `CreditsGpaUi.kt`, `Dashboard.kt`, `GroupedSheet.kt`, `HomeScreen.kt`, `NavigationGlass.kt`, `PaperArchive.kt`, `Phase12ProfileFeatures.kt`, `PlannerScreen.kt`, `ProfileScreen.kt`, `QuickTour.kt`, `ReaderActions.kt`, `ReaderChrome.kt`, `ResourceSaved.kt`, `ResourceSyllabus.kt`, `ResourcesSection.kt`, `SyncPill.kt`, `SyllabusReader.kt` and `onboarding.xml`. Test changes include `HomeGreetingTest.kt`, `HomeGreetingFixture.kt`, `Phase3CoursesUiTest.kt`, `QuickTourUiTest.kt` and the dashboard greeting assertions in `Phase4MarksUiTest.kt`, `Phase6PlannerUiTest.kt`, `Phase11CreditsGpaUiTest.kt`, `PortalDashboardTest.kt` and `PortalOnboardingAndHapticsTest.kt`.

## v1.0.38 (68) · Local phone update

The compact APK built offline and passed the package, production certificate and alignment checks. The signed archive is `app/build/verified/1.0.38/MSRITian-v1.0.38.apk`. Its SHA-256 is `b9779528709af11d1abd56faa2677f5bc61644929f18d09bcebe61e5b8827b3c`.

This build includes the Preview reader and Profile, Settings and Resources changes, including the keyboard-dismissal fix for indexed page jumps. The dark-mode indexed navigation rerun was on hold at this installation and passed later in the local pass 1 checks above.

The Galaxy A52s (Android 14) upgraded over USB from v1.0.37 (67) to v1.0.38 (68). Android retained the first-install timestamp, and the installed base APK matched the signed archive digest. Phone verification covered the package and installation only.

## Targeted Preview reader and dashboard verification · 27 December 2026

One read-only Pixel 6 emulator ran Android API 37 ARM64 in airplane mode with Wi-Fi disabled. The checks used only synthetic records and generated PDFs. The initial run exposed a wrong-page landing after selecting a filtered Contents result with the keyboard open. The reader now clears focus and hides the navigation sheet before applying the jump. The selected thumbnail announces “Current page.”

The light indexed PDF flow passed exact Contents, Pages and Bookmarks jumps, the last-page reopen and Document info. The combined indexed test stopped on the dark fixture’s initial page because the test reused the closed light reader composition. The fixture reset compiled. The owner placed its rerun on hold. The reader pinch, double-tap, hide and show, embedded-text copy, native search and Go to page checks passed in separate light and dark runs. The saved-paper test passed on the updated reader. The Resources walkthrough passed in both themes. The focused Profile, Settings and Resources test passed in both themes at standard and 160% text size, including the hidden GPA accessibility state, Settings dock restoration, sign-out confirmation and Change sheet. The large-text run completed in 59.768 seconds. The emulator was shut down.

The emulator checks covered app screens and synthetic documents. Android 11 fallback, system share and save, external readers and physical-device UI interactions remain outside this run.

## Profile, Settings and Resources home · Local patch

The offline debug, Android test and compact unsigned release APKs built at `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` and `app/build/outputs/apk/release/app-release-unsigned.apk`. Debug and release lint each reported zero errors, with 53 and 48 warnings respectively.

All 201 JVM tests passed offline, including the Profile display-name test for uppercase imports, initials, punctuation and mixed-case names. The Android test APK compiled with updated synthetic UI assertions for the student card, sync label, GPA privacy, the Settings dock and update location, and the Resources context action.

Static checks of the current light and dark theme tokens measured text contrast between 4.69:1 and 16.46:1 for the compact profile details, sync and section labels, Resources Change button and Sign out row. Emulator, ADB and physical-device checks were skipped at the owner's request. Rendered layout, accessibility navigation and touch interactions remain unverified.

Changed application files are `Dashboard.kt`, `ProfileScreen.kt`, `ProfilePreferences.kt`, `CreditsGpaUi.kt`, `AcademicAlertSettings.kt`, `PlannerScreen.kt`, `Phase12ProfileFeatures.kt`, `Components.kt`, `AppUpdateDialog.kt`, `ResourcesSection.kt`, `onboarding.xml` and `phase12_strings.xml`. The test changes are in `Phase1AccountModelTest.kt`, `Phase3CoursesUiTest.kt`, `Phase11CreditsGpaUiTest.kt` and the dashboard UI assertions in `PortalDashboardTest.kt`. `README.md` records the new update location and `FEASIBILITY.md` records the design decisions.

## Preview-style PDF reader · Local patch

The offline debug, Android test and compact unsigned release APKs built at `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` and `app/build/outputs/apk/release/app-release-unsigned.apk`. All 200 JVM, 48 JavaScript and six packaging tests passed. Debug and release lint each reported zero errors, with 54 and 49 warnings respectively. Both reports flag the retained Close and Zoom out icons as unused after the toolbar change.

The updated Android test sources cover the new Contents, Pages and Bookmarks entry points, jumping to the saved page, tap-to-reveal controls, pinch, double-tap and the existing text selection and export actions. These tests were compiled only. The owner requested offline verification and skipped emulator, ADB and physical-device checks. Rendering, gesture behavior, the Android 11 fallback and external-reader interactions remain unverified at runtime. The patch was built locally without an installation or release.

## v1.0.37 (67) · Favourites and PDF reader

The compact production-signed APK is `app/build/verified/1.0.37/MSRITian-v1.0.37.apk`, SHA-256 `c3b2297cd79d9b41b045fd2c2ae977586d0c761573dfce9c0a5c19f036071046`. Debug, instrumentation and release builds completed offline. All 200 JVM, 48 JavaScript and six packaging tests passed, including tests for grouping compatible paper aliases without losing individual papers and keeping exact bookmark pages independent of stars and recent history. Debug and release lint both reported zero errors, with 52 and 47 warnings respectively.

The Galaxy A52s accepted the in-place update from 1.0.36 (66) to 1.0.37 (67). The production signing certificate matched, the first-install timestamp was preserved, and the installed APK matched the archived SHA-256. Phone use was limited to installing and verifying the package. Emulator and device UI tests were skipped at the owner's request, so rendering, touch interaction and gestures in this build remain unverified at runtime.

## v1.0.36 (66) · Resources, sheets and local update

The compact production-signed package is `app/build/verified/1.0.36/MSRITian-v1.0.36.apk`, SHA-256 `a7b4543ec78cb7e1cee0a85d84299f8b3875f4946d670ae2455399bf9269b2f8`. Debug and instrumentation outputs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Debug, instrumentation and release builds passed. All 198 JVM, 48 JavaScript and six packaging tests passed. Debug and release lint reported zero errors, with 52 and 47 warnings respectively.

The temporary read-only Pixel 6 emulator ran Android API 37 in airplane mode. Synthetic tests verified the neutral header over vivid content in both themes, a real two-finger pinch, copying embedded PDF text, the image-only page response, legacy imported PDF reopening with its bookmark and original bytes, and clearing the Planner notice when navigating away. The Resources journey exercised both themes, software keyboard insets, the filter anchor, inline expansion, app-owned import removal after the Undo window and Academics taps and swipes. The first combined run reached all these assertions, then stopped at an invalid Back lookup in Settings. The separate Resources test passed at 160% system text size, in both themes. The Profile test at the same scale checked trailing Done in Marks target calculator, Lab batch and Local backup & restore, and replayed the Quick Tour. Both theme captures showed the translucent glass cue and legible actions. The temporary emulator was shut down.

The Galaxy A52s on Android 14 accepted the in-place USB update from 1.0.35 (65) to 1.0.36 (66). The existing and candidate signing certificates matched, the first-install timestamp stayed the same, and the installed APK matched the archived SHA-256. The phone check covered installation only. Native text selection was tested on API 37. The PDF system-extension and external-reader paths on older Android versions were not device-tested.

The implementation is in `app/src/main/java/dev/msritian/ui/` (`AcademicsScreen.kt`, `CollapsingHeader.kt`, `Components.kt`, `Dashboard.kt`, `GroupedSheet.kt`, `PaperArchive.kt`, `ResourceLibraryUi.kt`, `ResourceSaved.kt`, `ResourceSyllabus.kt`, `ResourcesSection.kt`, `SyllabusReader.kt`, `ReaderActions.kt`, `PlannerArchive.kt`, `ProfilePreferences.kt`, `Phase12ProfileFeatures.kt`, `QuickTour.kt`) and `app/src/main/java/dev/msritian/resources/` (`CourseIndex.kt`, `PaperArchive.kt`, `PapersStore.kt`, `PdfTextSelection.kt`, `ResourceContext.kt`, `ResourceLibrary.kt`, `SavedRemovals.kt`). Bundled syllabus metadata is in `assets/syllabus/courses.txt`, the Papers line icon is `res/drawable/ic_resource_papers.xml`, version metadata is in `app/build.gradle.kts`, and the updated UI tests are in `Phase3CoursesUiTest.kt` and `Phase6PlannerUiTest.kt`.

## Dock glass and Credits & GPA colour follow-up · 27 December 2026

The baseline dashboard test on a temporary read-only Pixel 6 emulator (API 37 ARM64) reproduced the fixed dock pixels while the synthetic Marks page scrolled. The updated dashboard passed in light and dark. The dock sampled scrolling content, the last course card cleared the dock and opened when tapped, and the Credits & GPA entry opened the calculator and returned to Marks. The separate `NavigationGlassTest` passed the blur and refraction pixel probes and selected-pill drag. Synthetic light and dark captures checked the restored card finish and live dock. Physical rendering and the pre-Android 13 fallback remain unverified.

The course and calculator transition test captured only start and end positions during the first run and passed on the standalone rerun after release packaging finished. The temporary emulator was shut down after verification.

The offline debug and unsigned release builds passed. All 198 JVM tests, 48 JavaScript tests and six packaging tests passed. Debug lint reported zero errors and 51 warnings. Release lint reported zero errors and 46 warnings. Local app outputs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/release/app-release-unsigned.apk`.

## v1.0.35 (65) · Local Resources update

The compact ARM64 release built offline and passed package and production certificate verification. The local signed APK is `app/build/verified/1.0.35/MSRITian-v1.0.35.apk`. The build differs from the emulator-verified Resources build by release packaging and version metadata.

The Galaxy A52s on Android 14 updated in place over USB from v1.0.34 (64) to v1.0.35 (65). Android reported the new version and the same first-install timestamp. This pass verified installation only.

## Resources-first redesign · 27 December 2026

The Resources entry point was exercised from the bottom-bar Academics tab on a temporary read-only Pixel 6 emulator, Android API 37 ARM64, with airplane mode enabled. The synthetic fixture covered profile-derived context, branch search and reset, Syllabus and cached Question papers opening locally, predictive Back through the activity dispatcher, recent-file resumption, and Saved removal with Undo. The Resources and legacy-PDF journeys passed at 160% system font scale. The device tests used fictional records and generated two-page PDFs.

The migration check opened a version 1 import from both Recent files and Saved. Page 2, the existing favourite and bookmark, exam metadata and the original PDF bytes were retained. JVM checks covered version 2 imports with absent exam fields, concurrent duplicate imports, rejected inputs and preserving bookmarks when clearing recents.

The shared header check exercised the Sync callback and expansion in both palettes using synthetic coloured stripes beneath a pinned header. The final frames showed a legible title through the collapse, with the theme surface covering the title and actions. The Resources frames confirmed that the Academics segment and dock labels fit at 160% and the branch selection checkmark was visible. The Planner hierarchy and reminder test passed in both palettes with its 160% font fixture. The final APK also passed Credits & GPA, course details and the grouped event sheet Back checks. The first Resources run exposed a test account fixture bound to the wrong database namespace. A later run exposed a race between reader dismissal and the next Back input. The corrected tests wait for the underlying toolbar and exercise the activity Back dispatcher.

The offline debug and unsigned release builds passed. The JVM suite passed 198 tests, the JavaScript suite passed 48, and the packaging helper suite passed six. Debug lint reported zero errors and 51 warnings. Release lint reported zero errors and 46 warnings. Build outputs are `app/build/outputs/apk/debug/app-debug.apk`, `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`, and `app/build/outputs/apk/release/app-release-unsigned.apk`. The temporary emulator was shut down.

The existing source catalogue covers EIE, ECE and CSE syllabus PDFs, with a department website link for other branches. Remote archive refresh, public PDF downloading and Google Drive handoff were not exercised. The system import picker, live portal, physical hardware, and complete device walkthrough of all screens were outside this run.

## Grouped sheets · v1.0.34 (64)

Debug, instrumentation and release builds passed. All 196 JVM, 48 JavaScript and six packaging tests passed. Debug and release lint each reported zero errors, with 47 and 42 warnings respectively. The signed APK passed certificate verification. The in-place USB installation returned success.

Local production APK path is `app/build/verified/1.0.34/MSRITian-v1.0.34.apk`. Physical and emulator tests skipped at the user's request. Device use is limited to installation. The updated instrumentation sources cover the Planner menu and Save label, PDF privacy note and Profile and Settings capture policy. Runtime appearance, picker interaction, backup confirmation and Academics header alignment remain unverified.

## Gaussian collapsing headers · 27 December 2026

The feathered variant initially stopped after one marker with an Android `DeadObjectException`. No app frames appeared in that stack. The full retry passed both cases in 36.874 seconds. Compared synthetic Home, Academics and Planner captures in both palettes. The darker and lighter backdrops both fade at the lower edge. The release candidate path for the local update is `app/build/verified/1.0.33/MSRITian-v1.0.33.apk`.

Built `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Updated both isolated debug packages in place on the Galaxy A52s (Android 14). Both `PhysicalHeaderTest` cases passed with `-e frames true` in 38.829 seconds. Checked all four headers in light and dark mode, including expanded and pinned controls. Profile kept its secure window. Android 11 and software rendering fallbacks were not exercised. All 196 JVM tests passed, release Kotlin compiled and debug lint returned 0 errors, 47 warnings and 2 hints.

## Resources on Galaxy A52s · 27 December 2026

**Physical follow-up.** The isolated debug runner passed `Phase3CoursesUiTest#physicalPdfExportToDownloads` with `-e physicalPdfExport true`. This opt-in test leaves a UUID-named synthetic PDF in Downloads. It verified the provider, filename, saved bytes and return to the reader. The first picker check stopped before Save. The passing check recognizes the Android primary button and verifies the visible location and filename.

Both tests in `PhysicalHeaderTest` passed with `-e frames true`. A Home fixture and the dashboard with synthetic course, plan and exam data exercised light and dark headers. Checks included expanded and compact actions, re-expansion, intercepted Academics refresh, Planner Archive and reminder state, and Profile Settings. The test uses Compose scroll actions and checks reminder state through the model after the tap. Profile remained secure and was excluded from frame capture. These checks do not measure frame rate, send notifications or connect to the portal.

**Initial run.** Six distinct device checks passed. Debug lint reported 0 errors, 47 warnings and 2 hints. The JVM suite passed 196 tests.

`PublicSyllabusTest#publicQuestionPaper` fetched a public EIE archive entry, imported its PDF, reopened it from a fresh store and checked duplicate detection. `Phase3CoursesUiTest#savedPaperCanBeBookmarkedAndReopenedFromLibrary` used a synthetic two-page paper to verify favourites, bookmarking and reopening page 2. `PhysicalHeaderTest` checked the Home greeting, collapsed heading, Sync callback and re-expansion in both palettes. Its first run failed to locate a clickable Sync node. The rerun passed after allowing the test to use the labelled icon's clickable ancestor. Other dashboard headers and visual blur remain unchecked.

Physical Android 14 (API 34), fresh debug package alongside production. The app and instrumentation APKs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Run only on an empty debug installation because the offline fixture resets syllabus preferences. Use the AndroidJUnitRunner class filter and `-e publicSyllabus true` for live public downloads.

Passed `PublicSyllabusTest#publicEiePdf`, `Phase3CoursesUiTest#resourcesOpenOfflineWithoutPortalCourses` and `Phase3CoursesUiTest#publicSyllabusNavigationAndSearch`. The EIE syllabus opened on page 16, indexed search for “amplifier” reached page 20, direct navigation reached page 58 and the course list returned to page 20. Save and Share opened system UI and were cancelled. No file export, recipient selection or portal login was exercised.

## Specialized portal CRNN OCR · 26–27 December 2026

**JVM checks run.** `./gradlew --offline :app:testDebugUnitTest --tests dev.msritian.portal.PortalCrnnProcessorTest :app:assembleDebug :app:assembleDebugAndroidTest` passed `5/5` tests (`0` failed, `0` skipped) in `PortalCrnnProcessorTest`, using the Android Studio JDK and `ANDROID_HOME` from the local Android SDK. The full `:app:testDebugUnitTest` suite and `:app:compileReleaseKotlin` then passed `196/196` JVM tests across `42` classes (`0` failed, `0` errors, `0` skipped) and compiled release Kotlin. Coverage includes the 37-class CRNN charset (`A-Z0-9` plus blank), fixed `[1, 1, 64, 224]` input padding/truncation, CRNN CTC decoding including the five previously unseen characters, confidence bounds, invalid output shapes, the CRNN-only `>= 0.98` decision policy, base64/MIME/magic validation, crop geometry, alpha flattening, and contrast normalization. The packaged debug APK contains only `assets/ocr/portal_crnn_int8.onnx` (plus `assets/licenses/Inter.txt`); the two DdddOCR models and their license are absent.

**Offline model evaluation (separate local workspace).** The private 112-crop dataset stayed outside git. Five-fold out-of-fold fine-tuning reached `111/112` exact with one substitution error and zero abstentions; the final model scored `112/112` in sample. The INT8 ONNX export matched FP32 on those 112 crops with `99.952%` argmax agreement and maximum logit difference `0.2928` (`~4.8 ms/image` CPU at two threads in the Python ORT baseline). Held-out synthetic tests scored `199/200` on a mixed 31/36-character set and `198/200` on a full-36 set. The deployed CRNN-only `0.98` policy scored `109` exact, `1` wrong and `2` abstained on the out-of-fold predictions; re-running it with the final model trained on all 112 crops (in-sample, not an independent estimate) scored `111` exact, `0` wrong and `1` abstained. These are offline Python ORT results, not Android execution evidence.

**Offline emulator instrumentation.** `./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest` succeeded. On a temporary read-only `Pixel_6` API 37 ARM64 emulator in airplane mode, `./gradlew --offline :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.msritian.portal.PortalSecurityCodeRecognizerTest` passed `2/2` tests (`0` failed, `0` errors, `0` skipped; `7.625s` total, `0.513s` test time) after the CRNN-only cleanup. It verified manifest telemetry-provider stripping with `ACCESS_NETWORK_STATE` retention, and real on-device ONNX Runtime inference with only the bundled CRNN asset on the synthetic fixtures (`portal_png_alpha.png` → `NTFJE`, `portal_jpeg.jpg` → `A5W5D`, `portal_faint.png` → `D64JA`) plus blank and invalid-input abstention. Airplane mode was restored and the emulator was shut down afterward.

**Fresh real-sample check · 27 December 2026.** `14` fresh real portal full-frame PNGs in a private local folder (no duplicate hashes with the 112 training crops, labels kept in memory only) were evaluated with the offline Python ORT replica of the then-deployed CRNN + DdddOCR policy: `12` exact, `2` wrong, `0` abstained (all 14 accepted). The CRNN-only policy would have accepted the same 14 with the same `12` exact / `2` wrong result because both wrong readings exceeded `0.98`. FP32 and INT8 models agreed on all 14; both errors were single-character substitutions with high CRNN confidence and both DdddOCR crop models also agreed with the wrong reading. One error involved one of the five characters absent from the original 112 training crops (`0/1/I/O/Q`). File names/prediction strings were not printed or committed. This is a small non-independent timing sample collected after model freeze; live portal outcomes remain unverified and auto-submit risk is not cleared.

**Native portal-size check · 27 December 2026.** `100` manually saved native `160×56` JPEG portal images in a private local folder (unique content hashes, no duplicate hashes with the 112 training crops, labels kept in memory only) were evaluated with the offline Python ORT replica of the deployed CRNN-only policy: `100` exact / `0` wrong / `0` abstained, with primary confidence minimum `0.9805`, median `0.9934` and maximum `0.9999`; no contrast retry was needed. The former hybrid policy scored `99` exact / `0` wrong / `1` abstained before it was removed. All 100 labels were distinct and used the same 31-character alphabet seen in the training set; the user reports that portal CAPTCHAs do not use `0/1/I/O/Q`, so this is the effective alphabet. File names/prediction strings were not printed or committed. Live portal outcomes remain unverified.

**Second native portal-size check · 27 December 2026.** `100` more fresh native `160×56` JPEG images in a private local folder (unique hashes, no overlap with the first native batch or the 112 training crops, labels kept in memory only) were evaluated with the offline Python ORT replica. One initially flagged filename label was corrected by the user; on the corrected labels the deployed CRNN-only policy scored `99` exact / `1` wrong / `0` abstained (remaining error confidence `0.9935`, an image the user reports has an ambiguous first-character pair; primary confidence minimum `0.9842`, no contrast retry needed) and FP32 scored `99` exact with `100/100` INT8 agreement. The former hybrid policy scored `98` exact / `0` wrong / `2` abstained (contrast fallback on `8`, DdddOCR consensus abstaining on `7`) before it was removed. Combined over both native batches (`200` images): deployed CRNN-only `199` exact / `1` wrong / `0` abstained; former hybrid `197` exact / `0` wrong / `3` abstained. File names/prediction strings were not printed or committed.

**Native-format fine-tune check · 27 December 2026.** A five-fold fine-tune on the corrected 200 native images with native augmentation and synthetic `160×56` JPEG (quality 80, 4:2:0) scored `199/200` out-of-fold with the same remaining error as the existing model; a fixed `300`-sample native-format synthetic set scored `300/300` for both old and new folds. Confidence did not clearly improve (minimum correct confidence `0.9705` vs `0.9799`, median `0.9949` vs `0.9939`). Because there was no clear improvement, the bundled model was unchanged; the deployment policy was later simplified separately to CRNN-only.

**Skipped / remaining checks.** Debug/release lint, release signing/packaging, the rest of the connected instrumentation suite and physical-device/live-portal checks were not run. Live `parents.msrit.edu` sign-in and CAPTCHA handling remain unverified. Packaged OCR assets now contain only `portal_crnn_int8.onnx` (`1,066,035` bytes); removing `common_old.onnx` and `common_int8.onnx` drops `27,208,566` bytes of bundled models (plus the `DdddOCR.txt` license).

## Resources phases 3 and 4 · 26 December 2026

Passed 197 JVM, 48 JavaScript and six packaging tests. Debug and instrumentation APKs assembled. Release Kotlin compiled. Debug lint returned zero errors, 47 warnings and two hints. Release lint returned zero errors, 42 warnings and two hints. Debug APK at `app/build/outputs/apk/debug/app-debug.apk`.

Synthetic JVM cases include listing parsing and filtering, allowed redirects, duplicate imports across stores, interrupted or rejected imports, offline reopening, deletion, recents, bookmark retention and changed editions. The host also checked four real public archive listings and one Drive download as described in FEASIBILITY.md. These checks do not establish Android runtime behavior.

No emulator or physical device checks for these phases, by request. On a phone, verify archive loading and Drive fallback, import and reopen offline, share and export, duplicate detection, a final-page bookmark, page resumption after restart, clearing recents while keeping favourites, removal, rotation and narrow-screen toolbar layout. Check both text and scanned papers. Text search for unindexed PDFs depends on Android 15+ and embedded text.

## Dashboard surfaces and collapsing headers · 26 December 2026

Debug and instrumentation APKs assembled and release Kotlin compiled. All 182 JVM, 48 JavaScript and six packaging tests passed. JVM coverage includes exact palette values, overlay and track roles, card borders, Material colour mappings and scroll fraction clamping. Debug lint reported 0 errors, 47 warnings, 2 hints. Release lint reported 0 errors, 42 warnings, 2 hints. Local output at `app/build/outputs/apk/debug/app-debug.apk`.

No emulator or physical device tests for this change, per request. Header animation, actual button interaction, pull-to-refresh and blur rendering remain visually unverified.

## Resources phase 2 · local debug

Debug and instrumentation builds passed, 180 JVM tests passed, debug lint reported zero errors, 47 warnings and two hints. APK at `app/build/outputs/apk/debug/app-debug.apk`.

Temporary Pixel 6 emulator passed the synthetic offline reader test and the opt-in `publicSyllabusNavigationAndSearch` test with `-e publicSyllabus true`. The live EIE year-two PDF opened at page 16 for 25EI31. Searching amplifier reached page 20, manual navigation reached 58 and selecting 25EI32 returned to 20. Both Android pickers opened and returned. An earlier run with `-e saveOnDisposableEmulator true` wrote a Downloads copy matching the source SHA-256 but timed out after the share sheet. The corrected test uses a single Back for sharing. No recipient selected. Actual pinch gestures, older Android versions, physical phones, other departments' reader flows and release builds remain unverified.

## Resources phase 1 · local debug

Passed 177 JVM tests, 48 JavaScript tests and six packaging tests. Debug app and instrumentation assembled. Debug lint had zero errors, 50 warnings and two hints. APK at `app/build/outputs/apk/debug/app-debug.apk`.

Temporary read-only Pixel 6 emulator, two passing checks. `Phase3CoursesUiTest#resourcesOpenOfflineWithoutPortalCourses` used a synthetic saved PDF with no course records, switched departments, opened and zoomed twice, then removed the file. `PublicSyllabusTest` (opt in with instrumentation argument `-e publicSyllabus true`) downloaded the official EIE year-two PDF and reopened it with multiple pages. No portal login. Link recovery tested with synthetic JVM markup only. Other PDFs, external viewer handoff, physical hardware and release build unverified.

## 1.0.32 (62) · Background sync phone upgrade

Release build and JVM tests passed after the version increment. Production signature verified for `app/build/verified/1.0.32/MSRITian-v1.0.32.apk`.

## Local background sync and update controls

Passed 175 JVM, 48 JavaScript, six packaging and eight distinct offline emulator tests. On the temporary Pixel 6 emulator, PortalDashboardTest covered Home completion, notification cancellation and failure-screen privacy. AppUpdateTest covered all five updater cases including retention of partial bytes after notification Pause. Debug and release lint had zero errors. Unsigned local output at `app/build/outputs/apk/release/app-release-unsigned.apk`. No physical install, live account or live download test.

## 1.0.31 (61) · Local sync upgrade

Production signature verified for `app/build/verified/1.0.31/MSRITian-v1.0.31.apk`. Release build and JVM tests passed after the version increment. The sync checks below preceded the version increment.

## Local sync reliability checks

Passed 173 JVM, 48 JavaScript and six packaging tests. The paired synthetic one-course fixture made seven requests without cache reuse and two with all three sections fresh. Late cache messages for a different read were ignored. Network loss stopped optional traffic while preserving courses. Redirects and rate limits stopped the read. These are fixture results. Live latency and the participant's earlier portal warning remain unverified.

Passed 18 airplane-mode tests on a temporary read-only Pixel 6 emulator. Coverage included PortalImportTest, AcademicRepositoryTest and three PortalDashboardTest cases for safe error copying, dashboard navigation and offline reopening, and semester, identity and roster handling. The cooldown storage test exercised account isolation and expiry. Synthetic sessions do not exercise live portal throttling.

Debug and release lint reported zero errors, 45 and 40 warnings respectively and two hints each. Debug, instrumentation and unsigned release packages built and passed package verification. Local unsigned output at `app/build/outputs/apk/release/app-release-unsigned.apk`. No new phone install or distribution.

## 1.0.30 (60) · Local phone upgrade

Production APK path `app/build/verified/1.0.30/MSRITian-v1.0.30.apk`. Includes the attendance changes below.

Passed 170 JVM tests, 47 JavaScript tests and six host packaging tests. On an isolated API 37 ARM64 emulator all 18 tests across AppUpdateTest, PortalImportTest and AcademicRepositoryTest passed. A synthetic complete file with an incorrect digest was rejected and removed by the service. The tests cover archive identity, upgrade version and signer checks, FileProvider isolation, exact range handling, restarting on a full response, short writes, size bounds and corruption of a saved prefix. No live GitHub update, visual notification check, process kill or actual interrupted mobile transfer was exercised.

## Attendance reliability · initial local development

The local debug APK is `app/build/outputs/apk/debug/app-debug.apk`. This initial build used version 1.0.29 (59). The packaged extension version is 2.28.

Passed 168 JVM tests, 47 JavaScript tests and six host packaging tests. The generated test shuffles 2,000 synthetic sets of repeated intervals. On the API 37 ARM64 emulator, AcademicRepositoryTest and PortalImportTest passed all 14 tests including migration, replay, offline reopen, corrections, verified removal, stale component handling and rejection of inconsistent counts. Two synthetic GeckoView dashboard tests passed in the same 16-test run. They checked repeated units with a zero Absent badge, identity failures, semester confirmation, roster isolation, cancellation, offline reopening and five-day rollover. The test claims the later foreground window to simulate a prior offline attempt. No production schedule was changed.

Debug and release lint passed. The unsigned compact build at `app/build/outputs/apk/release/app-release-unsigned.apk` passed packaging verification. Both scripts and the release extension manifest matched the checkout byte for byte. No signed update was produced.

A local Node comparison against abcbc76 used in-memory table objects, 10 warm-ups and 40 alternating timed samples per version. For 10 courses of 100 rows the median moved from 2.84 to 3.04 ms. At 24 courses of 400 rows it moved from 26.57 to 27.62 ms. This excludes HTML decoding, network, Android and Room. The bridge tests check fetch counts, concurrency and pacing. No live portal or physical phone measurements.

## 1.0.29 (59)

Production APK path `app/build/verified/1.0.29/MSRITian-v1.0.29.apk`.

Passed 165 JVM, 44 JavaScript and six packaging tests. On the Galaxy A52s running Android 14 the isolated debug app used synthetic pages and records. The Sync button opened a hidden refresh. An injected edge swipe returned to the course list, Back returned Home, and the × cancelled the sync. Manual verification, synthetic completion and the full-screen sign-in fallback passed. No real account or live portal was used.

All five targeted phone tests passed together. The synthetic completion test holds the server response open so browser load events cannot overwrite the simulated fetch and save stages. A separate unknown form triggered the actual timeout, then accepted a tap and synthetic text confirmed by the loopback server. Debug and release lint had zero errors. Packaging and production signature verification passed. Installed version code 59 over 58 and removed the temporary debug packages.

## 1.0.28 (58)

Production APK path `app/build/verified/1.0.28/MSRITian-v1.0.28.apk`.

Passed 165 JVM, 44 JavaScript and six packaging tests. Both lint tasks finished with zero errors. The signed APK passed the production certificate and packaging checks and upgraded 1.0.27 in place on a Galaxy A52s running Android 14.

The separate debug app used synthetic records. Standard Back and an injected edge swipe returned from a course while the sync pill remained visible. The test returned Home and tapped the separate cancel control. Manual verification handoff and completion passed. After resizing the icon, the edge swipe and cancel test passed again. The sign-in test seeded a recent success before logout, then reached verification and successfully retried a failed login. Live student sync and other Android versions were not tested.

## 1.0.27 (57)

Production APK path `app/build/verified/1.0.27/MSRITian-v1.0.27.apk`. Older local build paths below are historical.

Passed 164 JVM, 44 JavaScript and six packaging tests. Twenty targeted instrumentation tests passed across separate runs, including standard Android Back from course to list and list to Home during sync. The offline API 37 ARM64 emulator used synthetic records. The GPA test tried a drag and a grade shortcut before setting credits, then changed the target after setting credits. The course test exercised both new card headings and attendance recovery. The onboarding test retried a failed first sign-in after relaunch, dismissed the tour and confirmed it stayed dismissed. The edge swipe variant of `floatingSyncAllowsCourseAndTabBack` uses `-e edgeSwipe true` and needs a device with active edge gesture handling. No live portal or physical phone check was performed.

## Phase 2 · local 1.0.26 (56)

Built from an isolated copy including the local feature edits. The development APK is `app/build/phase2/apk/debug/app-debug.apk`. This separate debug package uses its own storage. No production key was used.

Passed 165 JVM tests, 44 JavaScript tests and six host packaging tests. Debug and release lint each reported zero errors and two hints, with 40 and 37 warnings respectively. The unsigned compact APK passed the packaging verifier for version 1.0.26, code 56, including debug package isolation and synthetic fixture exclusion. The offline ARM64 API 37 emulator passed 17 tests across PortalAccountTest, PlannerRemindersTest, Phase12FeaturesTest, AcademicRepositoryTest and the two PortalDashboardTest methods below.

- `profileUsnFallbackThemeSignOutAndOfflineIsolation` checks that retained records stay hidden after login setup and reappear after a successful synthetic import. `onlyFailureAllowsCaptureAndCopiesSafeDetails` checks failed verification and cancellation with an unverified login.
- A temporary two-invocation instrumentation check set up one signed-in and one signed-out synthetic namespace with pending credentials, force-stopped the debug app and reopened both. Only the signed-in record survived.
- `legacyAndCurrentBackupsRestoreAcrossInstallationsAndResumeAfterPartialFailure` uses an encrypted synthetic fixture generated by the pre-Phase 2 writer. Its synthetic passphrase is in the test. Restore into empty Room databases, use a different destination account key for the same synthetic USN, interrupt the second store with an unreadable preferences value, repair that fixture and restore twice. Check published zeroes, pending marks, timestamps, dated changes, manual credits, zero target marks, local corrections and row counts. The JVM suite separately checks moved lab IDs and batches, target grades, account mismatches and orphan references.
- These are isolated store and synthetic browser tests. They do not exercise a physical phone, live portal, interactive Android file picker, actual uninstall and reinstall, or a full instrumentation run.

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

## Local attendance diagnostic · 1.0.25 (55)

Unpublished production-signed APK at `app/build/verified/1.0.25/MSRITian-v1.0.25.apk`. Build, debug and release lint, 164 JVM tests, 42 JS tests, six packaging-tool tests and APK verification passed. Instrumentation built only.

Galaxy A52s, Android 14. In-place installation succeeded. One live sync returned ATT_TIME_ORDER at Attendance 2/10. Successful import remains unverified.

## Local attendance fix · 1.0.26 (56)

Verified signed APK at `app/build/verified/1.0.26/MSRITian-v1.0.26.apk`. Both lint variants, 164 JVM tests, 43 JS tests, six packaging-tool tests and packaging checks passed. Instrumentation built only.

Galaxy A52s confirmed code 56 after in-place upgrade from 55 with unchanged first-install time. No live sync run on this build.

## Local count-only revision · 1.0.26 (56)

The revised signed APK is `app/build/verified/1.0.26/MSRITian-v1.0.26.apk`, SHA-256 `de7cf44df7e6b7705da234f4fcbb703b970a27eae4665df6ba4d668200dea5b1`. The previous unpublished build is preserved under `app/build/verified/1.0.26-before-recovery/`. Both have the same Android version and code. Compare digests to distinguish them.

164 JVM tests, 44 JavaScript tests, six packaging-tool tests, both lint variants and APK checks passed.

API 37 read-only emulator, isolated debug package. Both the focused teacher correction test and broader Phase 3 course test passed. The former simulated 10/15 → 12/15 locally, verified Room stayed at 10/15, imported 11/15 twice, and verified 11/15 with recovery cleared. Also exercised future misses, toggle off, reset, manual counts and offline reopening. The broader test now uses the current chart label and Latest calendar action, and waits for count updates.

Galaxy A52s, Android 14. In-place install succeeded. Installed SHA-256 matched the revised APK and first-install time was preserved. No live portal sync on this revision.

## Planner reminder recovery · audit #2 · 30 December 2026

**Reproduction.** The original account predicate was extracted for a focused JVM test. Injecting an IOException caused failedCredentialReadMustNotRunSignedOutReconciliation to fail at the armed/delivered assertion (one run, one failure). This reproduces the destructive mapping in code. There is no observation of a hardware Keystore failure here.

**Coverage.** PlannerReminderPolicyTest checks the account gate, cancellation, lock short-circuit, invalid credentials, simultaneous deadlines, edits, completion, deletion, time rollback, timezone, bounded backoff, next future alarm and the inclusive 24-hour boundary. PlannerRemindersTest uses synthetic Room data, test DataStore, a controlled clock, alarm and notifier spies and fault injection. It checks locked completion refusal, repeated key failures, failed DataStore reads and writes, Room failure, persisted metadata, concurrent recovery, account mismatch with cleanup failure, locked opt-out and delayed callbacks after sign-out. PendingIntent checks establish identity and cancellation only when executed. Direct manager calls cannot prove Android delivery.

**Pending Android verification.** Hold all emulator runs for the user's instruction. No phone installation. On disposable API 30, 34 and 37 images, run PlannerRemindersTest, Phase6PlannerUiTest, DashboardRecoveryTest, TodoWidgetControlsTest and account isolation tests with synthetic offline fixtures. Check these journeys separately.

1. Arm two timed entries and one untimed entry. Background the app and verify one notification and the next alarm. Edit the title and course, move the date, then complete and delete. Confirm no stale action mutates a changed entry.
2. Securely lock through a due time. Check the generic public version and no completion while locked. Unlock without opening the app, check one eligible delivery and the next alarm. Repeat through Doze, permission or channel denial and regrant, and after the 24-hour cutoff.
3. Kill the background process without force-stop after deferral and during recovery. Verify the explicit retry survives, revalidates local state, releases the listener and cancels the retry on success. Check exhausted backoff separately.
4. While recovery is pending, disable reminders, switch semester, switch account and sign out in separate runs. Replay stale actions and verify no cross-scope post or mutation. Restore a backup and verify only current future timed entries arm.
5. Reboot with pending reminders, check before and after first unlock, then exercise package replacement, date, clock and timezone changes. Inspect only synthetic alarm and notification state. Compare with explicit force-stop as a separate restriction.

Physical follow-up requires independent authorization. Check fingerprint and weak biometric unlock, real Keystore unavailability, OEM battery restrictions and lock-screen settings. Emulator results cannot establish these.

**Host results.** PASS on the isolated Gradle wrapper run with offline mode and one worker. All 141 tasks executed. The 318 JVM tests passed without skips, including 12 reminder and 14 widget policy tests. Node passed 53/53 and Python unittest passed 11/11. Debug, Android test and unsigned release assembly passed with release R8 and mapping output. A compile typo was fixed. A shared-output D8 FileAlreadyExistsException prompted a fresh build with a temporary Gradle init script setting the app build directory to `app/build/planner-audit` and a separate project cache. No project build configuration changed.

Both lint tasks passed with zero errors and three hints each. Warnings changed from 67 to 61 debug and 63 to 57 release. Each variant added two and lost eight version advisories. No new code findings. The merged release manifest retained all 11 permissions, 94 services and four exported components. The sole diff was extractNativeLibs true to false, consistent with default versus compact packaging. The Planner receiver remains private with no exact-alarm access.

Generated under `app/build/planner-audit/outputs/apk/` as `debug/app-debug.apk`, `androidTest/debug/app-debug-androidTest.apk` and `release/app-release-unsigned.apk`. No installation or distribution. Android runtime tests remain NOT TESTED by request.

**Independent review.** Fixed the broadcast timeout race, cancellation between posts, sign-out cleanup after exceptions, stale account selection writes, recovery after Room errors, legacy completion action migration and locked stale callbacks. Follow-up review found that failed cleanup could reuse an obsolete scheduling snapshot. Clear the snapshot before cleanup and retain a bounded retry if private notifications still need cancellation.

### DEF-REM-001 · superseding runtime evidence

Antigravity reported 41/42 instrumentation passes on a disposable offline API 37.1 emulator before the listener fix. Journey B preserved tracking but failed immediate unlock recovery. The unrelated calendar test failed twice waiting for Wed 6 Jan. API 30 and 34 were unavailable. See the external MSRITian-Planner-Reminder-Audit report and 04-journey-locked evidence.

**Post-change regression pending.** Repeat Journey B with a real PIN lock, an active process, an armed due item and a future item. Confirm the unlock listener and pending retry before unlocking. Unlock without opening the app. Record system USER_PRESENT, explicit dev.msritian.reminders.UNLOCK, notification and retry timestamps. Require exactly one delivery within seconds via UNLOCK before RETRY, preserved delivery history, the next future alarm, and removal of the retry and listener. A retry-only delivery fails this check. Repeat with hidden widgets and dashboard recovery. Kill the process separately to verify the fallback. No emulator or phone execution in this follow-up.

**Post-change host results.** Passed 318 JVM tests including 12 reminder tests, debug and instrumentation APK assembly in the isolated planner-audit directory, and debug lint with zero errors, 61 warnings and three hints. The earlier unsigned release APK predates this change.

### DEF-REM-001 external retest · supersedes pending Journey B

Antigravity's MSRITian-Planner-Reminder-Audit-Retest on a disposable offline API 37.1 emulator used debug and test APKs matching the local planner-audit SHA-256 prefixes 5775431d and 19c43fba. Non-cached Journey B passed 5/5 via UNLOCK with no retries or duplicates. Times including PIN entry ranged from 1.734 to 2.374 seconds. The targeted suite passed 29/29, dashboard recovery passed 5/5 and normal process death recovered via retry. Cached immediate delivery failed twice (DEF-REM-002). The separate calendar failure DEF-UI-001 remains reproducible. API 30, API 34 and visual checks of pinned widgets were blocked. No local device execution in this evidence review. Validate short and overnight locks, biometric unlock, cached retry timing and both pinned widgets on hardware before release.

### Independent evidence correction · cached recovery

The external journey-2-cached-recovery log confirms fallback delivery in two of three trials (30.014 and 30.175 seconds). Trial 1 observed zero posts at 162.181 seconds and ended with another retry still pending. This is inconclusive for eventual delivery, not evidence of a third pass or a permanent loss. Observe through the next scheduled alarm and its batching window on retest. The temporary widget host did not establish stock-launcher refresh timing.

**Independent host verification after corrections.** 320 JVM tests including 14 Planner policy tests, 53 JavaScript and 11 Python tests passed. Debug, Android test and unsigned R8 release APKs rebuilt under `app/build/planner-audit/outputs/apk/`. Debug/release lint passed with 61/57 warnings and three hints each. No Android runtime execution in this follow-up.

## Shared header preview · 31 December 2026

Use Antigravity with an isolated offline emulator and synthetic debug installation. Build with the project wrapper and Android Studio JBR using `./gradlew --offline :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`. Expected outputs are `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`. Install only those test builds. Record the display during the following opt-in sequence on the targeted emulator.

```sh
adb -e shell am instrument -w -e headerPreview true -e class 'dev.msritian.ui.PhysicalHeaderTest#dashboardHeadersPinWorkingActionsInBothThemes' dev.acadence.sessioncheck.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The preview injects RefreshHandle stages without portal requests. Verify Home greeting exit and reverse scrolling, Academics tab changes, Syllabus list underlap, single status, cancel, disabled saving, Updated and title recovery in both palettes. Check for duplicate headings, occlusion, flicker and glass recursion. Separately run PhysicalHeaderTest without the preview flag, NavigationGlassTest and the loopback floating refresh tests. Check large fonts, landscape, reduced motion and API 30–32 fallback. Report active display Hz, recorder capability and measured video fps separately. Preserve native frame timing. This section is a procedure, pending runtime evidence.

### Shared header correction retest

Antigravity's initial API 37.1 run passed 322 JVM tests, NavigationGlassTest and four loopback refresh tests. The preview and all three standard PhysicalHeaderTest cases failed. The external showcase used an extended timetable. The revised fixture now supplies eight classes itself. Repeat both commands with and without the preview flag on an isolated debug install. Check that the greeting scrolls away in each theme, the labelled heading itself is clickable and announces stage changes, and the labelled cancel action is disabled during saving and completion. Check the last Marks row and the legacy Home action after a palette change. Review the status icons and header over chips, the outgoing check, reduced motion at native timestamps, and 1.6× and 2× text with Syllabus opened before scrolling. Antigravity subsequently reported a passing preview, NavigationGlassTest and loopback tests. The standard suite reported a one-pixel Profile heading discrepancy and a last-row Marks navigation failure.

### Status fade and Syllabus Back retest

Rebuild both debug APKs. Run the preview and standard PhysicalHeaderTest cases again. On API 34+ record Syllabus at rest and scrolled, then use the Back button, cancel a half swipe and complete a swipe. Inspect intermediate frames as well as the final accessibility nodes. Back and Syllabus should fade together as Academics and Sync appear. Cancellation must reverse the blend. Repeat during sync and confirm one status and one cancel control throughout. Check coloured chart bars behind the clock in both themes for a rectangular edge. With animations off check the first Updated frame for the check mark. At 2× font scale verify Attendance fits. Repeat the last Marks row round trip and Profile scroll restoration. Antigravity verified the smooth fade, first-frame check and Profile restoration. The remaining cases need another emulator run after the follow-up edits.

### Focused header and Marks retest

Use the same offline build and synthetic preview above. In both themes pause predictive Back at 25%, 50%, 55% and 75%, then cancel and commit separately. Check that the titles travel on distinct baselines within one pill. Repeat while syncing. At 1.6× and 2× check uniform segment lettering, clock contrast and Updated padding. Run PhysicalHeaderTest#dashboardDockSamplesScrollingContentInBothThemes. The last Marks card must open from both the title and centre, with Back restoring the last row each time. Preserve the failure coordinates and recording if either physical tap misses. Do not substitute a semantic click for a physical tap.

### Full shared header acceptance · 31 December 2026

Use the offline wrapper build and debug APK paths above on an isolated synthetic emulator. Run the headerPreview sequence followed by PhysicalHeaderTest without the flag, NavigationGlassTest, floating refresh loopback tests and the relevant Phase3CoursesUiTest, Phase6PlannerUiTest and Phase11CreditsGpaUiTest flows. The preview now carries sync through Favourites, Planner Week, Archive, Profile and Settings. Capture failures with the precise case and timestamp.

- Compare the active title and both controls to the table in DESIGN_SYSTEM.md in both themes. Check inset safety, one centred heading, 48 dp targets, accessibility traversal, live announcements and tap to top.
- Verify normal and cancelled Back progress on all detail types. Check the last Marks title and card centre with physical taps and verify the list position after each return.
- Scroll Question papers with populated and empty results, including with the keyboard open. The subtitle, tabs and filters must leave together. Keep Favourites import, paper refresh, course syllabus and Settings theme switching functional after sync.
- Select items in Archive and Favourites. Verify Done, count, Select all, deletion confirmation, system Back and unchanged selection after cancelled predictive Back.
- Verify cancellable reads, disabled saving, Updated, action restoration and error recovery. Inspect motion off, 1.6× and 2× fonts, landscape and API 30–32. Report display Hz, recorder limit and measured frame rate separately with original video evidence.
- Keep the legacy source until the device checks pass. Record skips independently from passes.

### Header follow-up · 31 December 2026

The cached Kotlin and Compose compiler accepted the changed app and instrumentation sources against the debug classpath. JUnitCore passed 328 tests across 58 suites, including cached paper search feedback, greeting opacity and predictive Back glyph separation. The wrapper was blocked by the Gradle lock socket and ADB could not bind its listener. No fresh APK, emulator, phone or post-change performance measurements in this run.

Repeat full shared header acceptance above. Run PaperEmptyStateTest in both scopes, with cached results and a refresh warning, and check both actions above the keyboard. Confirm the warning and retry remain reachable, clearing filters preserves the query, and actual filters scroll away with results. Check the Planner Type menu with a focused title, the separate lab target and maximum, and paper chevron expansion after clearing search. Repeat the combined header and loopback suites before isolated retries. Check Favourites during sync, the selected grade outline, landscape search entry and scrolled contrast in both themes. Compare Home and Academics with recording disabled on the same emulator. Collect a separate predictive Back trace with multiple frames. A passing isolated tap does not resolve an intermittent combined failure.
