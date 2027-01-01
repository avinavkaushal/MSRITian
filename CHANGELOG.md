# Changes

## 1.0.47 · Home agenda, Planner and academic search

- Home now shows your agenda. Planner accepts quick swipes and keeps your latest selection when you switch views while scrolling.
- Published records stay in place while loading. Question Papers keeps results visible while you type, and Syllabus uses the same no-results layout.
- Syllabus covers and navigation labels adapt to larger text. Missing branch and semester selections now show how to get started.
- PDF search highlights matching text on supported devices and explains when only page matches are available.
- To-do widgets refresh together after tasks are saved. Account setup and file export now offer clearer recovery instructions.

- Attendance starts in week view. Switch to a month or swipe the date grid to navigate. The tour now shows the current header, and completing a to-do highlights Archive.
- The empty Favourites screen stays put when Undo disappears. PDF selection messages and actions are easier to read.
- Course filters, GPA options and semester choices now use rounded chips that wrap on smaller screens.
- Confirmations have larger buttons that stack for long labels. Planner uses singular wording when deleting one archived to-do.

## 1.0.45 · Dashboard recovery after unlock

- If your saved login is temporarily unavailable when you unlock your phone, MSRITian retries automatically. If it still cannot read your login, tap Try again without re-entering your USN or date of birth.

## 1.0.44 · Sync cache and dashboard improvements

- Timetable and To-do widgets can refresh after unlock and retry temporary loading failures locally.
- Sync can reuse fresh Events and Exam History when the dashboard omits the semester and exactly one saved semester matches your courses. Blank holiday timetables keep previously saved classes.
- Optional diagnostics now show sync stages, cache decisions and request failures.
- Switch light and dark modes from Settings with the new sun and moon shortcut. The refreshed Quick Tour covers automatic sync, widgets and downloaded PDFs.
- Home and Question Papers have updated loading animations. Haptic feedback and slider controls have been refined.

## 1.0.41 · Accent colours, dashboard and Question Papers

- Choose an accent colour in Settings. The app remembers accent and appearance independently across restarts.
- Dashboard details show the parent page in the Back button. Planner Archive has inline selection controls and a counted delete confirmation.
- Home and attendance calendars use consistent date circles and clearer navigation. Attendance and Marks charts show when more subjects are available.
- Marks combines published components and editable estimates. Published finals have a collapsible target calculator. Credits & GPA explains the SEE scores needed for each grade.
- Question Papers adds subject recommendations, broader archive browsing and offline listing recovery. Favourites retain file formats so external documents open in Drive.
- The shared date picker supports strict typed entry and adapts to shorter screens. Planner has a time picker, and the PDF reader keeps zoom anchored to the page.

## 1.0.40 · Planner, PDF reader and Resources

- Planner uses new To-do, Week and Archive illustrations. An empty To-do list shows a sample row and swipe hints, then gives the row to your first task.
- The PDF reader has floating controls, document search, page thumbnails, contents and bookmarks. Its More menu offers Fit page, Go to page and optional page dimming.
- Resources includes more syllabus editions and branches, question papers and Saved documents. Syllabus coverage varies by branch and study year.
- Profile, Settings and the Home calendar have updated layouts. The marks calculator supports assessments graded out of 50 when the component maxima establish that scheme.

## Unreleased · Improved local CAPTCHA recognition

- Local sign-in CAPTCHA recognition now uses a compact on-device CRNN model on the tight CAPTCHA crop. Low-confidence or invalid readings fall back to manual entry instead of guessing.
- Removed the two older DdddOCR verifier models (~26 MB), cutting packaged assets and simplifying recognition to one local model.
- No changes to sync, credentials, offline records, or network behavior. CAPTCHA images and guesses remain local and are never logged or stored.

## 1.0.29 · Portal visibility during sync

- Fixed a bug that could show portal pages during an in-app sync. You can still swipe back and navigate while sync runs.
- If automatic sign-in stalls or you need to complete verification, the portal opens in the same session so you can enter the details manually.

## 1.0.28 · Navigation during sync and fresh sign-in

- Swipe back from a course or switch tabs while sync continues. Fixed a window focus issue that could cause Android to show “MSRITian isn’t responding.”
- Tap the glowing × beside the sync pill to stop a sync before saving begins.
- Sign in immediately after signing out, even on the same account. Manual and automatic resyncs still have a five-minute cooldown per account.

## 1.0.27 · Attendance, GPA and sign-in

- The What-if simulator has its own card below Attendance target.
- Set credits for a subject before adjusting its GPA marks slider. A message explains what to do if credits are missing.
- Quick tour appears after your first successful sign-in, even if you needed to retry.
- The Android Back button can close a course and return to Home while sync continues.
- Preview how recovering missed attendance would affect your percentage without changing saved attendance.
- Sync handles more mixed-clock and misprinted class times and gives more specific attendance errors.
- After signing out or switching accounts, complete an online semester sync to reopen saved records. Signed-in students can still use the app offline.
- Encrypted backups now include dated class changes, manual credits, GPA scenarios, target marks and exam history. Older backups still work. If a restore is interrupted, select the same file again.

## 1.0.24 · Production signing

- The production build now uses a dedicated signing certificate. Moving from 1.0.23 or earlier requires uninstalling once. This clears local data. Future production versions will use the same certificate for in-place updates.
- Developers can install the debug app alongside the production build. Demo pages now ship only in the instrumentation APK.

## 1.0.23 · Sync error reporting

- Take a screenshot of the sync error screen. Other sync screens remain protected.
- Tap **Copy error details** to share the error code, stage, course progress when available, and app and Android versions. The report excludes login details and academic records.

## 1.0.22 · In-app updates and four daily sync windows

- Check for updates in Profile or let the app check GitHub daily. Review release notes and download a verified update inside the app.
- The first eligible app open can sync once per six-hour window, starting at midnight, 6 AM, noon and 6 PM IST.
- The floating pill opens with “Syncing…”. The full semester screen keeps “Signing in…”.

## 1.0.21 · Faster semester sync

- The app prepares the browser when the dashboard opens. Each sync still uses a fresh private session.
- Attendance and CIE marks load together for each course. Timetable and calendar pages can also load together, with at most two requests at once.
- Saved secondary verification now waits three seconds before submitting. Manual verification and the five-minute refresh cooldown remain available as before.

## 1.0.20 · Attendance calendar and Marks refinements

- The course attendance calendar opens on today and stays the same height when you change months. Use the latest-session shortcut to jump back to the most recent recorded class.
- Attendance chart selections show a simpler percentage label. The Marks calculator removes the Imported badge while keeping maximum-score notices.
- Use **Add extra class** to add a class for a single date.
- MSRITian adopts [PolyForm Strict 1.0.0](LICENSE.md) with permission for students to build and run unmodified APKs locally for noncommercial use.

## 1.0.19 · Android 11 support and course preferences

- MSRITian now supports **Android 11 and newer on ARM64**. This update also fixes widget compatibility and browser selection on older Android versions.
- Choose a default Marks method in **Profile → Preferences → Marks calculator**. Automatic uses course data to choose between two and three tests. A zero alone keeps the two-test default. Select a method in a course to save an override. Reset restores the current Profile preference.
- After your first successful sync, opening the app can trigger one foreground sync per window, starting at **midnight and noon IST**. A successful manual sync counts. Failed, interrupted or cooldown-blocked automatic attempts won’t retry in the same window. Certificate and verification checks remain in place.
- Marks and Attendance controls stay in place when Reset appears. Credits & GPA shows each course code, name and CIE score on separate lines.
- The Widgets tour step waits for Next. Finishing the tour returns to Home. Send feedback opens a blank GitHub issue.

## 1.0.18 · Quick Tour and Academics

- Replay the Quick Tour from Settings. Follow the academic calculators and Planner gestures at your own pace using sample data.
- Open **Academics → Attendance** to review attendance by subject and try a personal target.
- Use the CIE target slider in **Academics → Marks** to see what you need on pending assessments.
- Find **Credits & GPA** below the Marks chart to forecast grades, SGPA and CGPA.
- Improved calendar navigation, large-text layouts and light-theme styling.

## 1.0.17 · Portal browser fallback

- Choose Continue in browser when the app cannot verify the portal’s HTTPS connection. The browser opens the official portal separately. Browser activity does not import data into MSRITian.
- Updated the on-device security code confidence threshold to 0.90 while retaining agreement across both models and both image views.
- Predictive Back now dismisses detail pages to the right from either edge.

## 1.0.16 · Predictive Back and Planner

- Preview the previous page during Back on course details, Marks, Archive, Settings, Credits & GPA, and account editing or setup. Cancel the gesture to stay on the page. Material sheets use Android's predictive Back support.
- Swipe to edit a to-do without waiting for the row to spring back. Completion and unarchive actions carry through when you switch tabs or leave the app during the animation.

## 1.0.15 · In-app sync

- Restored sequential semester reads after the 1.0.14 pairing trial.
- After the first successful sync, refresh from the current page and follow progress in a floating glass pill. Back cancels before saving. When verification or recovery needs attention, the full portal screen opens.
- Updated appears after a successful save with a strong confirmation on supported devices. This uses Android’s VIBRATE permission. Failures and cancellations use separate feedback.

## 1.0.14 · Planner and predictions

- Academics attendance advice follows the Profile target, with custom percentages from 50 to 100. The glass slider thumb is transparent.
- Screenshots and screen sharing are available on Credits & GPA. Profile remains protected.
- Saved SEE targets and manual grades per course. Each subject has an expanded card. The predictor uses synced earned credits when prior history is complete.
- Added shared glass sliders for SEE marks and attendance goals. Fixed custom attendance submission and the dark Archive confirmation.
- Completing a to-do checks it off before it moves to Archive. Swipe left in Archive to restore a task. The widget checks and dims a completed row before removing it.
- Restore a completed item and choose View to find it in To-do. Long-press completed items to select them for permanent deletion after confirmation.

## 2026-12-13 · Phase 0

- Reviewed the public portal, institute SIS description and available integration guidance. Recorded a no-go for live retrieval.
- Added an independent, permission-free Kotlin browser launcher for participant-led session checks, a pinned Gradle build and a private test worksheet.
- Specified offline architecture, schema, design direction, security boundaries and staged synthetic tests. The attendance and marks dashboard remains in planning.
- Installed and launched the probe on the Galaxy A52s. Recorded participant-reported Chrome refresh, background, new-tab and force-stop outcomes.
- Renamed the app to MSRITian and kept its installed Android application ID for in-place updates.

## 0.2.0 · Phase 1

- Added the offline Compose dashboard with four destinations, local profiles and theme preferences.
- Added Room schema v1, synthetic demo records and manual course, attendance and assessment entry.
- Preserved the manual browser handoff in Settings and excluded local records from backup and device transfer.

## 0.2.1 · Interface redesign

- Introduced tomato branding, bundled Manrope and Newsreader, and an original illustrated semester cover.
- Added a translucent floating navigation dock, a compact course index, and a course summary sheet.
- Redesigned attendance, marks, settings and the portal handoff. Grouped course inputs into three sections.

## 0.2.2 · One-tap sync prototype

- Added a local synthetic portal dashboard and linked attendance and marks pages for three courses.
- Added first connection, course progress, cancellation, simulated expiry, reconnect, correction reporting and last successful demo sync time.
- Restricted fixture results to the demo profile and kept live retrieval disabled.

## 0.3.1 · Browser handoff

- Retired the embedded pilot after the participant reported a browser-only HTTP 403. Home launches the official HTTPS site through the default browser. Removed the Internet permission.
- Retained the floating navigation pill and haptics documented in GEMINI.md. Portal-sourced profiles are read-only.

## 0.3.2 · Firefox semester preview

- Added original and revised fictional semester shares, a confirmation screen and a demo-only save action.
- Prevented an old demo share from reverting published T2 marks. Added device tests for input validation and database reopening.

## 0.3.3 · Linked fictional pages

- Read three attendance and three marks pages on the local test site. Discard incomplete reads.
- Validate shared values before preview and save to Firefox demo separately from personal and bundled demo profiles.

## 0.4.0-pilot · Review one course

- Added a temporary Firefox extension for manual sign-in and a user-initiated read of one course's attendance and CIE detail links.
- Encrypt the transfer to the paired device. Preview the course and editable semester estimate before a local save. Settings can delete the imported semester.

## 0.4.1-pilot · Semester sync

- Added Sync all with sequential course progress and cancellation. Individual course reads remain available.
- Review a semester in one encrypted transfer. Expand a course for marks and attendance, then save the batch in one Room transaction.

## 0.4.2-pilot · Smaller transfers

- Compress large payloads before encryption and bound decompressed size on Android. Check for interrupted transfers and give stage-specific errors.
- Keep the encrypted transfer available in the Firefox panel for a repeat share until closure or expiry (15 minutes from starting the read).

## 0.4.3-pilot · Attendance date review

- List future dates privately and require explicit acceptance before saving without those slots. Keep the reported percentage and CIE scores. Counts are unknown if all sessions are future-dated.

## 0.5.0-pilot · Start in MSRITian

- Added opt-in encrypted USN and DOB autofill, one-time Firefox pairing and a five-minute on-device sync service.
- The app can receive semester results directly, with a manual import fallback. Matching course lists can update automatically. Changes to the roster and unapproved date exclusions go to review.

## 0.5.1-pilot · Autofill consistency

- Preserve letter case on new or updated USNs. Manage → Update login details replaces saved login fields without removing pairing or courses.
- Notify the page of the username before selecting the date in form order. Recheck selector options after earlier fields change. No automatic submission or retries.

## Companion 0.5.2 · Automatic return

Close the app-initiated Firefox sync tab after confirmed delivery for review or save. Keep it available if delivery fails. Manual verification and other tabs remain unchanged.

## 0.6.0 · Integrated semester sync

- Open a private GeckoView session from Home and sign in manually without a separate browser installation.
- Review one course or a complete semester, confirm future-date exclusions, then save to Room and return to the selected dashboard profile.
- Preserve previously saved courses on an incomplete refresh. Retain the optional Firefox fallback in debug builds.

## 0.6.1 · Embedded frame handling

- Reject disallowed child frames without stopping the verified portal dashboard or its course reader.

## 0.7.0 · Smaller APK and sync recovery

- Compress DEX while keeping native libraries directly loadable.
- Show progress during startup, page loading, semester retrieval and saving.
- Offer a fresh manual sign-in after expiry. Stop on access denial or rate limiting without retrying.
- Keep an already validated preview available for review if the browser session ends.

## 0.9.0 · Student experience phase 1

- Simplified onboarding and scoped cached records to the configured student. Removed demo, manual profile and portal shortcut controls from the dashboard.
- Added Profile with synced identity, last sync, appearance, edit login and confirmed sign-out. Retained academic records on device.
- Increased floating bar opacity and labelled the third destination Planner. Scheduling remains planned.

## 0.10.0 · Home and timetable

- Replaced the semester cover and course list on Home with an attendance summary, course coverage, calendar, daily schedule and courses below target.
- Added weekly classes with optional rooms, conflict checks and edit and delete controls. Room v2 keeps the timetable separate from imported records.
- Kept the timetable manual. Planner remains reserved for deadlines, exams and reminders.

## 0.11.0 · Academics and portal setup

- Added subject comparisons, attendance benchmarks, course history, personal targets and what-if estimates. Home greets the student by first name.
- Redesigned portal setup and added system-controlled tactile feedback to primary actions, including Save and sync semester. Kept frequently repeated simulation controls silent.
- Removed the integrated semester review step. A verified complete semester saves automatically. Account mismatch, unresolved term and incomplete data preserve the previous records.
- Retained advance attendance as published. The calendar distinguishes advance entries from completed days, and local date changes update the counts offline.

## 0.12.0 · Marks and course details

- Added final CIE rings, a component sheet and a target calculator for alternative grading scenarios. Hid fourth tests and extra assignment slots.
- Tightened chart spacing, removed the duplicate attendance benchmark panel and remaining-class field, and added manual and count-based estimates where appropriate.
- Recognized additional student name layouts and separated numbered test columns from the final CIE.

## 0.13.0 · Planner

- Added an offline agenda with course links, exam countdowns, optional times, completion and editing. Show upcoming items and calendar indicators on Home.
- Shared weekly class editing between Home and Planner. Keep personal plans separate from imported marks and attendance.

## 0.14.0 · Navigation and Planner reminders

- Replaced the heavy navigation tint with a translucent glass bar that bends scrolling content around its curved edges. Kept the tab controls sharp and adjusted long labels for larger text.
- Added optional system reminders for timed Planner items, notification tap routing and reminder settings in Planner and Profile. Untimed items stay in the app.

## 2026-12-14 · 0.14.1 (25)

- Home now greets the student by first name when available. Removed the date and semester badges, repeated headings and empty-state instructions.
- Courses show one attendance action for 75% or 85%. Count estimates are marked. A reported shortfall blocks suggested absences even when raw counts appear high enough. Charts show details on selection.
- Planner has an animated bell beside Add item. Profile has the same setting under Reminder Notifications. Both retain Android permission recovery.
- Simplified the course simulator and removed repeated threshold summaries. No storage or portal changes.

## 2026-12-14 · 0.14.2 (26)

- Recognize a student name above the ID in the portal photo block. Home shows the first word and Profile retains the full source name. A normal semester sync can recover the name on an existing account.
- Updated the bundled portal extension to 2.6. Names still require a matching account. Conflicting or missing names leave a previously verified name intact.

## 2026-12-15 · Phases 7 & 8 · Portal timetable and Calendar of Events

- Completed and verified portal timetable and Calendar of Events import through extension 2.7 (`parse.js` / `bridge.js`), `PortalPreview`, `AcademicRepository` (Room v4), Home, Planner, and Profile while keeping admission-year/month semester estimation removed.
- Hardened timetable header detection (`branch`, `semester`, `section` across inline, ordinal, and table headers), exact enrolled course matching across overlapping schemes (including slash-joined cells), explicit room/batch vs faculty classification, COE ordinal titles and split headers without false dashboard-link matches, and non-destructive `PARTIAL` COE event imports alongside preserved manual entries and pre-existing Phase 9–12 code.

## 2026-12-16 · Phase 11 · Credits, explicit eligibility, SGPA and CGPA

- Completed `dev.msritian.credits` calculations, atomic account-and-semester-isolated JSON storage (`CreditsGpaStore`), and Compose sheets/dialogs preserving published zeroes distinct from missing values and never inferring exam eligibility or numeric grades.
- Wired additive Phase 11 hooks into `MarksScreen` (`MarksCreditsGpaEntryHook`, `MarksCourseCreditsAndEligibilityHook`) and `CourseDetailScreen` (`CourseCreditsAndEligibilityCard`) alongside synthetic unit (`Phase11CreditsGpaTest`) and compiled UI instrumentation (`Phase11CreditsGpaUiTest`) suites.

## 2026-12-16 · Phase 12 · Semester history, widget, encrypted backup and PDF export

- Wired `semesterHistory` and `widgetDetailsEnabled` StateFlows plus safe semester switching (`switchSemester`, `chooseProfile`), widget opt-in persistence (`setHomeWidgetDetailsEnabled`), encrypted backup/restore (`exportEncryptedBackup`, `restoreEncryptedBackup`), and PDF export (`exportSemesterPdf`) into `DashboardModel`, and wired `PreviousSemesterBanner`, `SemesterSwitcherSheet`, `SemesterHistorySection`, and `Phase12ToolsSection` into `Dashboard`.
- Registered `MsritianHomeWidgetProvider` in `AndroidManifest.xml`, connected `HomeWidgetManager` refresh/sign-out/lock hooks across `DashboardModel`, `SmartTimetableStore`, and `PlannerReminderManager`, and aligned widget schedule resolution with Phase 9 smart overrides/holidays and personal-only open task counts.
- Hardened `LocalBackupEngine`, `LocalBackupStorage`, and `AndroidPdfExporter` (bounded pre-stream sealing/rendering, strict duplicate ID and control-char validation, dynamic summary block wrapping, and `maxCie` fallback preservation) and added synthetic JVM (`SemesterHistoryTest`, `HomeWidgetPolicyTest`, `AcademicPdfReportTest`, `LocalBackupEngineTest`) and compiled instrumentation (`Phase12FeaturesTest`) test suites.

## v1.0.0 (27)

Combined the dashboard and lab fixes, portal bridge 2.11, credits and GPA, semester history, widget, encrypted backup and PDF export.

## v1.0.1 (28)

Fixed optional secondary verification for the four-box layout while retaining single-field support. Setup is also available after the verification page opens. Extension 2.12.

## v1.0.2 (29)

Login details can optionally remember the verification method and four digits. The private sync waits two seconds before one submission. Select Enter each time and save to remove the saved method and digits.

## v1.0.3 (30)

- Restored the v1.0.0 dashboard follow-up alongside v1.0.2 encrypted login details. Course slides now run only on detail transitions. The compact Settings rows have five-second explanations and the redundant history card is gone.
- Restored the attendance and schedule widget and optional portal Exam History import for dated GPA values. Extension 2.13.
- Changed the single secondary verification pause to five seconds. Stop-on-denial behavior remains unchanged.
- Restored the verification dropdown, account change detection and Week badge cleanup from the later v1.0.0 checkout.

## v1.0.4 (31) · Compact release

Enabled R8 and resource shrinking for release builds. The local compact release uses compressed native libraries and the existing local signing key for in-place updates. Sync remains entirely on-device. The standard release is unsigned unless localUpgrade is requested.

## v1.0.5 (32) · Sign-in feedback

Show a signing-in screen over the active browser when verification is configured. Students can switch to manual verification. The existing five-second pause and dashboard identity checks remain in place. Bridge 2.14.

## v1.0.51 (33) · Unified sign-in and fetching stage

Merged the sign-in overlay into `PortalStageScreen` (`SyncStage.SIGNING_IN`) so authentication and semester fetching share one continuous screen, and removed the `Show portal` button. Cancel and system Back during sign-in stop the session without fetching data, while the 15-second fallback still reveals the live portal underneath if sign-in stalls. Preserved `v1.0.5` under `app/build/verified/1.0.5/`.


## v1.0.6 (34) · Local DdddOCR CAPTCHA automation

- Added clean-room on-device CAPTCHA recognition using MIT-licensed DdddOCR ONNX models (`assets/ocr/common_old.onnx` and dynamically quantized `assets/ocr/common_int8.onnx`, license at `assets/licenses/DdddOCR.txt`) via `com.microsoft.onnxruntime:onnxruntime-android:1.32.0`.
- Added `DdddOcrCharsets.kt`, `SecurityCodeImageProcessor.kt`, and `DdddSecurityCodeRecognizer.kt` in `dev.msritian.portal`: image/MIME/magic validation, alpha-on-white compositing, raw + center-crop views, Lanczos-3 resize (`height = 64`), BT.601 grayscale tensor `[1, 1, 64, width]`, greedy CTC decoding per model charset, 4-of-4 consensus (`^[A-Za-z0-9]{5}$`), and `>= 0.95` crop softmax gate.
- Updated `bridge.js` (`2.15`) and `PortalSyncActivity.kt` with a dedicated memory-only probe/submit handshake (`BLOCKED_PAYLOAD_KEYS` preserved), human-like key-event entry, bounded reCAPTCHA settle wait, and single-attempt manual fallback (no auto-retry loop).
- Stripped `ai.onnxruntime.TelemetryInitializer` from `AndroidManifest.xml`, disabled runtime telemetry via `setTelemetry(false)`, kept `ACCESS_NETWORK_STATE` for `GeckoNetworkManager`, and added `app/proguard-rules.pro` (`-keep class ai.onnxruntime.** { *; }`) so R8 preserves ORT JNI classes.
- Verified APK: `app/build/verified/1.0.6/MSRITian-v1.0.6.apk` (`123,925,256` bytes, compact R8 release build + `mapping.txt.gz`). Live portal CAPTCHA run remains unverified offline and awaits participant testing.


## v1.0.8 (36) · Hidden auto sign-in & contrast-normalized DdddOCR

- Kept the portal hidden behind the unified `Signing in…` overlay (`SyncStage.SIGNING_IN`, with `GeckoView` live underneath) from the start of a live portal sync—including when secondary verification is set to manual—and added clean manual fallback on any Page 1 failure (`fillLogin` false, `securityCodeUnavailable`, OCR abstention/timeout, Page 1 reload after guess, or unrecognized settled page) while preserving saved Page 2 verification (`PortalBridgePolicy.kt`, `PortalSyncActivity.kt`).
- Automatically reveals `GeckoView` on Page 2 (`secondaryReady`) with `"Secondary verification required · enter your code below to sign in."` when secondary verification is not saved in the app, and reveals with verification cleared on Page 2 timeout or backgrounding.
- Upgraded the native DdddOCR pipeline based on benchmarking against the reference Python `DdddRecognizer`: added bounded `1%–99%` luminance contrast normalization fallback on strict Tier 1 abstention (`SecurityCodeImageProcessor.normalizeContrast`, `DdddSecurityCodeRecognizer`), added upstream `DdddOcr` whitespace-trimming parity (`DdddOcrCharsets`), raised OCR timeout budget (`8_000L` ms), and bumped the built-in extension to `2.16` normalizing `data:image/jpg` data URLs (`bridge.js`).
- Verified release build: `app/build/verified/1.0.8/MSRITian-v1.0.8.apk` (`123,927,104` bytes + `mapping.txt.gz`).

## v1.0.10 (39)

- Moved credits and GPA to Profile. Check published SGPA and CGPA by term, enter course credits, and try SEE marks or grade targets.
- Set the attendance target in Profile for Home, Academics and the widget. Choose your lab batch for Home while keeping all groups in Planner Week.
- Updated the Agenda and Week add buttons and added five widget layouts for different launcher sizes.
- Added a five-minute wait after successful sync. Early taps and refresh gestures show the remaining time.

## v1.0.11 (40)

- Profile shows masked published GPA history with an eye toggle. Credits & GPA opens a separate predictor page with a 0–4 credit picker for each course. Removed the Portal summary.
- Course details use the Profile attendance target. At 75%, the duplicate filter disappears. Removed the count comparison panel and the Home attendance status and coverage lines.
- Home groups its timetable in a tinted inset with slider icons for class adjustments. Planner keeps the Agenda and Week headers aligned.

## v1.0.12 (41)

- Moved the reader and fixture checks into the app module and retired the standalone prototypes and Profile preview.
- Tap a timetable entry to adjust it for that date. Cancel and Save now span the same width.
- Renamed Agenda to To-do, updated notification labels and glass controls, and increased contrast in the credit picker.
- Added shared sliding navigation for course details, Marks details, Settings and Credits & GPA.
- Signing out clears the attendance target and all semester batch choices. New logins start at 85% and All batches. Sync retains selections.

## v1.0.13 (43)

- Home shows the timetable in its own card with previous and next day arrows. Start and end times sit on the left of each class, and the class in progress gets an accent bar.
- Removed the Needs attention card from Home. The Below target figure still opens the filtered course list.
- Redesigned the home screen widget (`MsritianHomeWidgetProvider`) as a minimal, scrollable daily timetable widget (`4×2+` list with day chevrons and `"Now"` / faded past states, plus a `2×2` `NOW` / `NEXT` compact card) with zero attendance figures, marks, or pills, per-widget `-1..+6` day stepping that resets at midnight, row taps opening Home on the selected date, and inexact class-boundary/midnight refresh alarms.
- Added the `To-do` home screen widget (`TodoWidgetProvider`) with a scrollable `4×2+` list (`30`-item cap, fading bottom edge, inset hairlines, red `Overdue` status + ring on past-due deadlines/study tasks) and `2×2` compact mode, one-tap ring completion with account/profile/non-portal verification, row/header/`+`/empty-button Planner navigation (`PlannerTapRequest`), midnight rollover refresh, and a `Timetable | To-do` selector in Profile's widget sheet.
