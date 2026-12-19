# Architecture

## Portal session check

The non-exported `SessionCheckActivity` opens the official HTTPS URL in an external browser for the original session study. The application ID remains `dev.acadence.sessioncheck` for in-place upgrades. The browser fallback during sync also opens the portal externally. Neither browser path imports records.

## Dashboard data flow

`Portal, demo or manual entry → validation → Room transaction → Flow → ViewModel → Compose`

The single Android module separates source adapters from calculations and screens. Room holds academic records. Preferences DataStore holds the selected profile and appearance. The dashboard observes saved data offline. The repository compares stable keys and preserves the local save timestamp on unchanged replays.

Attendance calculations take reliable counts and an explicit counting convention. Simulations use transient copies. Marks render the course’s published final independently of individual scores. Prefer nullable values and an explicit availability state. The four destinations are Home, Academics, Planner and Profile. Academics contains Courses and Marks.

## Offline demo

The demo reader consumes a fixed set of bundled XHTML assets on the IO dispatcher. It resolves the semester dashboard's local links, checks each detail page's profile and course identity, and produces one batch only after reading every page. The existing repository validates and commits this batch in one Room transaction. DataStore records the completed sync time separately from per-course change timestamps. Cancellation and simulated expiry are available while reading. A process-local simulated connection has no credentials or cookies.

## Integrated semester sync

Gradle packages `app/src/main/assets/extension/bridge.js` and `parse.js` directly. Debug and release supply their own extension manifests. Keep the existing GeckoView messaging identifiers stable. Node tests load the same scripts from disk.

The synthetic server and HTML pages live in `app/src/androidTest`. JVM and instrumentation tests share the fixture policy under `app/src/sharedTest/java`. None of these test sources belong in the release APK. The offline dashboard demo uses separate assets under `app/src/main/assets/sync_demo`.

Initial setup uses a private GeckoView session. Subsequent refreshes show progress over the dashboard and reveal the portal when input or recovery is needed. The extension reads dashboard-linked pages sequentially after a user action. Its native messaging port sends progress and a JSON batch to the activity. The shared preview validator checks the roster, attendance and assessment fields. The extension compares the dashboard identity with a salted digest of the configured USN. Only a confirmed account can save. The integrated reader retains dated attendance, including advance entries. A valid detected semester takes priority. Without one, the repository requires exactly one saved semester with the same account and exact course-code set. If the app needs semester confirmation, it waits for the student’s selection before saving. The optional display name comes from labelled student information.

The dashboard and sync activity share the same Room repository. A semester refresh checks for missing saved courses inside the write transaction. After commit the app stores the active profile in DataStore and finishes the sync activity. The dashboard observes the saved courses through Room. No lab database is imported. The debug Firefox receiver and pairing service remain separate.

## Portal timetable and Calendar of Events · Phases 7 & 8

User-initiated semester sync sends `includeSchedule = true` to the private GeckoView bridge, which runs sequential Attendance and CIE reads followed by bounded same-origin `Timetable` (depth-1 Previous/Next week navigation) and `Events` reads without network guessing or admission-year semester heuristics. `parse.js` matches exact enrolled course codes on overlapping schemes, separates faculty names from room/batch tokens, parses COE monthly `MONTH-YYYY` headings plus explicit `Events` items, and reports cross-page or header metadata conflicts. `PortalPreview` and `AcademicRepository.resolveAndSavePortalSemester` validate metadata conflicts and commit academic records, `PORTAL` timetable weeks, `PORTAL` COE events, and `portal_sync_status` in one Room transaction while preserving manual entries, prior cached weeks/events on partial or unavailable schedule sections, and account isolation. Home, Planner, and Profile observe Room Flows and display dated portal classes, COE events, branch/section metadata, and read-only detail sheets without mutating imported entries.

## Credits, explicit eligibility, and GPA · Phase 11

The `dev.msritian.credits` package encapsulates credit, explicit examination eligibility (`ELIGIBLE`, `INELIGIBLE`, `UNKNOWN`), SGPA, and CGPA evaluation and persistence without altering Room schemas or portal parsers. `CreditsGpaStore` persists per-account state via `AtomicFile` in `noBackupFilesDir` isolated by `PortalSyncEnvironment.databaseName()` and `resolveCreditAccountKey(profileId)`. Profile masks published results by default and opens a separate Credits & GPA page. Manual credits persist per account and course. SEE scores and manual grade simulations stay on the predictor page. Neither view changes Room course records.

Profile writes the shared display target and a semester-specific lab group to home_display. Home and the widget filter imported timetable entries before resolving smart schedules. Planner Week retains the complete roster. The dashboard checks the existing per-account successful sync timestamp before launching the private browser from any sync gesture or setup. Widget refresh only redraws local data.

## Semester history, Home widget, encrypted backup and PDF export · Phase 12

- `dev.msritian.data.SemesterHistory` observes scoped portal profiles and computes per-semester summaries for `DashboardModel.semesterHistory`, surfaced in `PreviousSemesterBanner` (Home/Academics/Planner excluding Archive), `SemesterSwitcherSheet`, and Profile's `SemesterHistorySection`.
- `dev.msritian.widget` (`MsritianHomeWidgetProvider`, `TodoWidgetProvider`, non-exported `TimetableWidgetActionReceiver`/`TimetableWidgetService`, `TodoWidgetService`/`TodoWidgetActionActivity`/`TodoWidgetActionReceiver`, `HomeWidgetManager`, `HomeWidgetPolicy`, `TodoWidgetPolicy`) shares `HomeWidgetManager.loadWidgetAccountData` to build privacy-gated `RemoteViews` collections and `2×2` compact cards using active account state, Phase 9 smart timetable overrides (`SmartTimetableStore`), holiday plans, and open non-portal planner items (`!completed && source != EntrySource.PORTAL`, capped at 30 with `Course.code` joined) without student identity, attendance figures, or marks. `MainActivity` routes timetable taps to Home and To-do taps (`PlannerTapRequest` open/add/item focus) to Planner, ring taps verify account/profile/source before calling `AcademicRepository.setPlanCompleted` and `PlannerReminderManager.reconcile`, and `DashboardModel`, `SmartTimetableStore`, `PlannerReminderManager`, and inexact boundary/midnight alarms trigger refreshes via `notifyAppWidgetViewDataChanged`.
- `dev.msritian.backup` (`BackupJsonCodec`, `LocalBackupEngine`, `LocalBackupStorage`) and `dev.msritian.export` (`AcademicPdfReportBuilder`, `AndroidPdfExporter`) perform all validation, AES-GCM encryption, and `PdfDocument` rendering into memory before opening explicit user-selected SAF streams, wiring into Profile via `Phase12ToolsSection` (`HomeWidgetConfigSheet`, `BackupRestoreSheet`, `PdfExportSheet`).



## Local CAPTCHA recognition (`v1.0.6`–`v1.0.8`)

- **Extension isolation (`2.16`)**: `app/src/main/assets/extension/bridge.js` captures `#cs_cap_box img` inside the top-level incognito `parents.msrit.edu` login document only when live autofill is active (`data:image/*;base64,...` with `image/jpg` normalized to `image/jpeg`, or same-origin `<img>` drawn onto an offscreen `<canvas>`). Generic bridge messages keep `captcha` and `token` in `PortalBridgePolicy.BLOCKED_PAYLOAD_KEYS`; OCR uses a separate memory-only port (`securityCodeProbe` -> `securityCodeReady` / `securityCodeUnavailable` -> `submitSecurityCode` / `securityCodeAbstained`).
- **Pre-processing and decoding (`dev.msritian.portal`)**: `SecurityCodeImageProcessor` validates headers and bounds (`<= 256 KiB`, `<= 1,000,000` px), composites alpha onto solid white (`#FFFFFF`), derives raw and center-crop views (`4.5%` X / `12%` Y), Lanczos-3 resizes to `height = 64` grayscale `[0f..1f]` `[1, 1, 64, width]`, and greedy-CTC-decodes each model's `8,210`-class table (`DdddOcrCharsets`, including space/ideographic-space trim parity with `DdddOcr.classification`). On strict Tier 1 abstention, `normalizeContrast` applies bounded `1%–99%` luminance stretching (skipped when pixel spread `< 16` or already `[4..250]`) before re-running the same 4-of-4 consensus check.
- **ONNX Runtime inference (`1.32.0`)**: `DdddSecurityCodeRecognizer` loads MIT DdddOCR weights `assets/ocr/common_old.onnx` (`13,606,051` B) and `assets/ocr/common_int8.onnx` (`13,602,515` B) with `TelemetryInitializer` stripped from `AndroidManifest.xml`, `setTelemetry(false)`, `System.loadLibrary("onnxruntime")`, and `app/proguard-rules.pro` keeping `ai.onnxruntime.**` JNI classes intact under R8 while retaining `ACCESS_NETWORK_STATE` for `GeckoNetworkManager`. It requires 4-of-4 uppercase `^[A-Za-z0-9]{5}$` agreement and `>= 0.90` softmax confidence on both crop views.
- **Hidden auto sign-in & fallback (`PortalSyncActivity`)**: Live targets (`PortalBridgePolicy.LivePortalTarget.hidePortalDuringAutoSignIn == true`) enter `SyncStage.SIGNING_IN` upfront while `GeckoView` stays attached behind `reviewContainer`. Any Page 1 failure (`fillLogin` false, `securityCodeUnavailable`, OCR abstention/8s timeout, Page 1 reload after OCR guess, or sign-in timeout) reveals `GeckoView` and preserves saved `verification` so Page 2 can still automate; Page 2 (`secondaryReady`) immediately reveals `GeckoView` when `verification == null` or clears `verification` on timeout/`onPause`.

## Planner transitions and batch deletion

Dashboard owns the saveable Archive selection, bottom controls and restore notice. Scope IDs to the current profile and Archive visit, intersect them with loaded archived plans and route View through focusedPlanId. SwipeablePlan serializes gestures and button transitions per row. Room emissions determine which list contains a plan.

AcademicRepository.deletePlans validates every ID against the profile's manual plans before deleting bounded SQL batches inside one Room transaction. DashboardModel reconciles reminders and refreshes widgets once per successful batch. Widget completion uses the existing account-checked write. The launcher checks a native checkbox and dims its parent immediately. A pending profile and item key guards duplicate writes. Collection callbacks read a memory snapshot, with a blank loading view. After the 350 ms hold the receiver removes the row and invalidates the collection once. A failed write reloads authoritative state.

CreditsGpaStore persists optional SEE targets and manual grade names alongside course credits by account, semester and normalized course code. Old records default to an unset target. Exam history stores optional earned credits per period. CGPA forecasts require a prior CGPA and complete prior terms with earned credits, except in semester one. Current credits come from the course cards.
