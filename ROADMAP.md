# Phase plan

| Phase | Deliverable | Exit evidence |
| --- | --- | --- |
| 0 · feasibility, completed | Public-source review, permission decision, separate session-check APK, private phone worksheet | Record the browser/device results that can be obtained. Review outstanding operator questions and present decision to the student. |
| 1 · offline foundation, implemented | Kotlin/Compose shell, Room schema, DataStore; synthetic fixtures and manual entry through a shared validation path | Cold and offline launch read the last snapshot. Duplicate imports are idempotent. Missing values and records for separate profiles stay distinct. |
| Before Phase 2 · synthetic sync implemented | Model connect, refresh, reconnect and failure using fictional pages. | Offline fixture tests passed. |
| Firefox lab · verified | Read six local detail pages and save validated values after confirmation to a separate Firefox demo profile. | Galaxy A52s displayed revised demo marks after cold launch. |
| WebView · stopped | A52s participant reported HTTP 403. | Do not retry the embedded route. |
| Firefox one-course pilot · participant verified | Participant reports operator approval for own-account page reads and linked course pages after manual authentication. | Participant reported a correct save for one selected course. Verify other schemes and partial failures before treating a semester as complete. |
| Firefox semester pilot · participant verified | Encrypted batch preview, future-date review and transactional save. | Participant confirmed ten courses saved on A52s. Permanent extension installation remains open. |
| App-initiated Firefox pilot | Paired, time-limited local sync with opt-in login autofill. | Participant confirmed direct delivery for review on the Galaxy. Automatic saving remains unverified. |
| GeckoView prototypes | Separate ARM64 fixture reader and private browser | Synthetic pass on emulator and Galaxy. Participant confirmed rendering, manual sign-in and dashboard access in the private browser. Owner subsequently reported operator approval for manual sign-in and user-initiated read-only retrieval. |
| GeckoView integration phase 1 · synthetic only | Separate private session with a bundled fixture reader | Pixel 6 API 37 emulator confirmed private messaging on two cold launches and rejected changed and malformed marks. Galaxy A52s also passed both cold launches. |
| GeckoView integration phase 2 · one-course checkpoint | After manual sign-in, read one selected course in private GeckoView, review it natively and save through the existing validator and repository in an isolated lab. | Emulator passed offline reopening, duplicate replay, correction and partial rejection. Participant reported a successful live one-course test on Galaxy A52s. |
| GeckoView integration phase 2 · semester checkpoint | Read the full roster on request, review all courses and save together in Gecko Course Lab. | Emulator verified one-course expansion, replay, corrections, future dates, cancellation, late failure and offline reopening. Participant reported a successful live semester import on the Galaxy A52s. |
| GeckoView integration phase 3 · participant verified | Launch Sync Semester from MSRITian, complete manual sign-in and review, save in the existing Room database and return to the selected dashboard profile. | Emulator verified upgrade, discard, failed refresh, automatic profile selection and offline reopening. Participant confirmed successful live use on Galaxy A52s after the 0.6.1 subframe fix. |
| GeckoView integration phase 4 · optimization | Reduce package size, improve loading and error recovery, and preserve private manual sign-in. | APK reduced by 10.4%. Emulator passed expiry, manual recovery, denial, duplicate replay and offline reopening. Galaxy A52s updated to 0.7.0 and launched. Live confirmation pending. |
| Native setup and refresh · 0.8 | Store USN and DOB locally, keep verification manual, import a complete semester automatically and show attendance and marks together. | Synthetic checks passed for setup, account isolation, private sync, refresh, replay, recovery and offline reopening. Installed 0.8.0 on Galaxy A52s. Live confirmation pending. |
## Student experience redesign

1. **Account and navigation · implemented in 0.9.0.** Use the signed-in student's imported identity. Keep previous records on disk and show only the active account. Remove manual profile management, demo controls and the external portal shortcut. Label the third destination Planner and increase the floating bar's opacity.
2. **Home · implemented in 0.10.0.** Replace the semester cover and repeated course list with a weekly calendar, manual timetable and academic summary.
3. **Courses · implemented in 0.11.0.** Add attendance history, targets and simulations with explicit assumptions.
4. **Marks · implemented in 0.12.0.** Show compact final CIE cards, applicable assessments and an interactive goal calculator. Keep student-selected scenarios separate from official results.
5. **Planner · implemented in 0.13.0.** Manage weekly classes, deadlines, exams, study tasks, holidays and in-app reminders. Show upcoming items on Home.
6. **Release checks · packaged in 0.14.0.** The 0.14.1 follow-up simplifies Home, attendance guidance and notification controls. Glass navigation, accessibility, timed reminders and offline checks passed on the emulator across runs. Physical-device checks remain open.
7. **Portal timetable · completed for 0.14.2 checkout (Phases 7–8 verification).** Remove admission-year/month semester estimation from the active parser and flow; read explicit timetable `branch`, `semester`, and `section`, keep exact dated week entries (`DD-MM-YYYY`, `HH:mm - HH:mm`), match exact enrolled course codes across overlapping schemes, follow bounded depth-1 week links, handle conflicts and partial failures safely via Room v4, and display across Home, Planner, and Profile while preserving manual entries and existing Phase 9–12 edits.
8. **Calendar of Events · completed for 0.14.2 checkout (Phases 7–8 verification).** Parse COE `MONTH-YYYY` grids followed by `Events` lists (e.g. `Sep 7th-Orientation`, ranges, ordinal titles, year rollovers) without inventing events from legend text or colored cells, store read-only `PORTAL` events alongside manual Planner items in Room v4, preserve saved state on partial/unavailable syncs or conflicts, and verify offline reopening.

Manual portal verification and user-initiated refresh remain part of the supported flow. The earlier WebView route remains stopped.

## Portal session reuse · experiment retired

The participant could reuse the original tab after 30 minutes in another app. After removing Gecko Session Lab 0.2.0 from Recents and choosing Restore saved tab, the portal required sign-in again. This fails the restart requirement. The standalone lab was removed. Retain manual verification for user-initiated sync. No reliable unattended refresh path has been demonstrated. [Test results](TESTING.md#portal-session-reuse--retired-experiment)

## First synthetic dataset

Create a fictional student with three course types. Give a theory course 33 present out of 37 equal-weight units, a lab conflicting reported and count-derived percentages with unknown slot weights, and a third course zero conducted classes. Include 55- and 110-minute slots. Provide published zero, pending and inapplicable assessments, different maxima, an absent class average and an explicit final. Import a second snapshot with one corrected attendance slot and a newly published mark. Replay it, simulate offline and inject a partial failure. Verify changes, freshness, persistence and privacy before adding visual polish.

Keep SGPA and CGPA outside this redesign. Defer library choices for these modules until their requirements and official rules are available.

## Phase 10 · Academic history and alerts

Implemented locally on 16 December 2026. The app records successful syncs and changes locally. Academic alerts are optional per account. Android runtime checks remain open.

## Phase 9 · Smart timetable

Implemented locally on 16 December 2026. Home and Planner Week share dated changes and holiday pauses. Home shows classes for the selected date. Phone verification remains open.

### 2026-12-16 — UI revision
Academic alerts now live in Profile settings. The Academics History tab was removed. Completed tasks go directly to Archive and restore to Agenda. The participant confirmed sync and event visibility. College events now appear on Home and in Week.

## Phase 12 · Semester history, Home widget, encrypted backup/restore and PDF export

Implemented locally and wired into `Dashboard`, `DashboardModel`, `AndroidManifest.xml`, `SmartTimetableStore`, and `PlannerReminderManager` on 16 December 2026:
- **Semester history & safe switching**: Account-isolated `observeAccountSemesterHistory` (`!demo`, `isPortal`, active account only), `PreviousSemesterBanner` on Home/Academics/Planner (excluding Archive), `SemesterSwitcherSheet`, and `SemesterHistorySection` in Profile, validating switch targets through `resolveSafeSemesterSwitchTarget` and counting personal non-completed plans (`source != EntrySource.PORTAL`).
- **Privacy-first Home screen widget**: `MsritianHomeWidgetProvider` declared in `AndroidManifest.xml` (`ACTION_APPWIDGET_UPDATE`), backed by `HomeWidgetPolicy` + `SmartTimetable` schedule resolution, hidden by default per account (`HomeWidgetPrefs`), showing only `PrivateHidden` / `SignedOut` / `DeviceLocked` notices unless explicitly opted in, and never displaying student name, USN, DOB, or assessment scores.
- **Authenticated encrypted local backup & atomic restore**: Explicit SAF export/import of AES-256-GCM + PBKDF2WithHmacSHA256 (`120,000` default iterations, AAD-bound envelope, salted USN verifier) `.msritbak` archives excluding credentials, DOBs, cookies, and sessions; validates structure and USN verifier before non-destructive Room transaction merges and wipes passphrases in memory.
- **User-controlled PDF report export**: Explicit SAF `CreateDocument` A4 summary (`AcademicPdfReportBuilder` + `AndroidPdfExporter`) with USN off by default (`PdfReportOptions(includeUsn = false)`), preserving published zeroes, `Pending`/`Unavailable`, `maxCie`, `sourceDate`, and advance attendance splits without auto-sharing.
- **Verification**: JVM unit tests (`88/88`), debug/androidTest APK assembly, release Kotlin compile, and lint (`0` errors) passed locally; emulator, phone, and live portal verification remain open.

## Phase 11 · Credits, explicit eligibility, SGPA and CGPA

Implemented locally on 16 December 2026. Added the `dev.msritian.credits` package and additive hooks in `MarksScreen` and `CourseDetailScreen` for explicit examination eligibility, course credits, published vs student-entered SGPA/CGPA scenarios, and account- and semester-isolated local storage without invented grading rules, inferred eligibility, or inferred grade points. Emulator, physical-device, and live portal checks remain open.

### 16 December 2026 · Dashboard and lab calculator

Implemented locally. Profile shows compact identity and sync details. Settings contains appearance, alerts, reminders and account actions. Planner and Academics support horizontal section changes. The single-test 30 + 20 scheme uses a 50-point target. Verify physical-device motion, switch feedback and actual lab labels on the next device pass.

### v1.0.3 · Recovered refactoring
Restored the v1.0.0 dashboard and Week follow-ups with the v1.0.2 login record. Check motion on the target phone, launcher widget sizing, secondary verification and the published GPA periods during the next private sync.

### v1.0.4 · APK size

Keep the native GeckoView architecture. Use the compact release for personal APK transfers and retain the uncompressed-native option when installed package size matters. Preserve the v1.0.3 fallback.

### Native HTTP Lab · Phase 2

In progress. Compare offline Kotlin parsing with the existing reader for dashboard courses, attendance, CIE marks, timetables, calendar events and Exam History. Check both APK size and installed package size separately. Authenticated access remains a separate question.


### v1.0.6 · Automated local DdddOCR CAPTCHA entry

- **Status**: Implemented on-device clean-room ONNX dual-model (`common_old.onnx` + `common_int8.onnx`) & dual-view (`raw` + `center crop`) CAPTCHA solver, GeckoView bridge extension `2.15`, memory-only handshake, single-attempt manual fallback, ORT telemetry stripping, and R8 JNI keep rules (`app/proguard-rules.pro`).
- **Pending live validation**: Participant sync test against live `parents.msrit.edu` CAPTCHA & invisible reCAPTCHA flow to confirm real-world solve rate vs abstention and settle timing.


### v1.0.8 · Hidden auto sign-in & robust contrast-normalized DdddOCR

- **Status**: Implemented upfront hidden `SyncStage.SIGNING_IN` across live Page 1 automation + clean manual fallback (`v1.0.7` behavior) alongside `v1.0.8` native DdddOCR upgrades (`1%–99%` percentile contrast normalization fallback on abstention, upstream charset whitespace trim parity, and `image/jpg` data-URL normalization in `bridge.js` `2.16`) without adding Python runtime overhead.
- **Pending live validation**: Participant sync test against live `parents.msrit.edu` on phone (`CPH2467`) to confirm hidden flow, real CAPTCHA hit rate, and fallback feel end-to-end.

### Restored v1.0.8 · UI work baseline

Continue interface improvements on the sequential reader. Keep the speed experiment separate and pause live sync testing while connectivity remains unresolved.

### v1.0.10 · Profile and student tools

Profile owns published results, the grade predictor, attendance target and lab batch. Home and the responsive widget use the selected batch. Planner Week keeps all batches. Both Planner add controls use the navigation glass. Successful sync starts a five-minute account cooldown. Verify widget density and glass legibility on a physical launcher and compare estimates against the applicable grading scheme.

### v1.0.11 · Dashboard refinements

Move published results to Profile and open the predictor as a page. Simplify Home attendance, timetable actions and course filters. Keep Planner header geometry stable. Verify on the requested phone without emulator runs.

### v1.0.12 · Phone review

Participant approved v1.0.12 on the phone. Keep sequential sync and retire the v1.0.9 experiment. Sync timing, redundant reads and local processing are separate future work.
