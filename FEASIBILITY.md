# Portal feasibility and decision log

## 1.0.29 (59)

**Participant report.** A manual refresh on 1.0.28 exposed portal pages during sync. Phone logs showed a separate SurfaceView in the refresh activity. The logs did not capture what was on screen.

**Decision.** Configure GeckoView to use TextureView before attaching the floating browser. Its content inherits the hidden decor's alpha while the window keeps input focus. Keep the same session for manual verification. Full-screen onboarding and existing verification safeguards are unchanged.

**Device observation.** Synthetic refresh on the Galaxy A52s used a TextureView with no separate SurfaceView. Android delivered the edge gesture during sync. The same texture was present when secondary verification revealed the portal.

## 1.0.28 (58)

**Device observation.** On the Galaxy A52s running Android 14, the 1.0.27 refresh activity had no focused window during Back attempts. Android recorded an input dispatch timeout. Removing the non-focusable flag alone left the zero-alpha window without input focus in a synthetic test.

**Decision.** Keep the translucent refresh window focusable, hide its content and pass touch through to the dashboard. Forward committed Back to dashboard navigation. Reserve cancellation for the separate glass × until saving begins. Skip the five-minute account timer only for a pending login. Keep the recorded success for ordinary resyncs.

**Verification.** The Android 14 phone granted focus when only the content was hidden. A synthetic sync continued through a SystemUI edge swipe from course detail to the list and standard Back to Home. Tapping × stopped the refresh. Android recorded a Back callback for the refresh activity and no test-app ANR during these checks.

## 1.0.27 (57)

**Decision.** Combine the unpublished changes with a separate What-if simulator card. The attendance goal and simulator share the same local counts. GPA marks and grade shortcuts require a credit selection for that subject. Explicit zero is a selection for a non-credit subject.

**Source review.** The floating sync pill previously installed a Back handler above the page handlers. Limit cancellation to Home and the explicit cancel control. Forward Back from the transparent refresh window to the dashboard while the browser is hidden. Keep visible portal interaction separate. A pending tour invitation now survives a failed initial attempt and is consumed when shown for the imported profile.

**Emulator evidence.** Synthetic failed sign-in followed by retry and reopening offered the tour once. The API 37 emulator reported gesture mode but SystemUI reported its edge handler detached and disabled. A synthetic edge swipe did not return to the list. Physical gesture behavior remains unconfirmed.

## Phase 2 · local 1.0.26 (56)

**Source review.** Account setup previously persisted a reusable identity before the portal confirmed it. The reminder receiver also trusted an account ID in preferences. The new gate keeps a fresh attempt in memory and publishes credentials only after a matching verified import. Existing encrypted logins remain usable offline, including older installs for which past verification cannot be reconstructed. The existing five-minute sync cooldown still applies.

**Retention decision.** Sign-out keeps local records. A separate erase action would require fresh authentication, a confirmation identifying the account and all affected semesters, and recoverable deletion across Room, credits, preferences, change history, reminders and widgets. It could not revoke files saved elsewhere. This phase assesses that option and leaves deletion out of sign-out.

**Backup decision.** Keep the original envelope, read both payload versions and support explicit replay after interruption. See [coverage and merge rules](DATA_SCHEMA.md#local-backup-coverage). No live portal assumptions are needed for this change.

**Synthetic emulator observations.** After sign-out, re-entering an account left the dashboard locked. A completed synthetic identity check and import restored offline access. A separate forced process restart discarded an unverified attempt and retained an existing signed-in account. Replaying an interrupted backup on a fresh database completed the missing stores without duplicating plans or classes. These checks used fictional data on API 37.

## Local revision · 1.0.26 (56)

**Owner decision.** Keep the unpublished version and code. Recovery is opt-in, temporary and count-based. It converts up to the existing elapsed absences into projected presents at a fixed conducted count. Only future misses increase that count. The target calculation uses recovered counts, and disabling recovery clears the adjustment. No calendar, Room or portal record changes.

**Timing inference.** Attendance and timetable now share interval parsing. In addition to mixed-clock afternoon corrections, infer 09:55–10:50 for unmarked 09:55–09:50 and 15:35–16:30 for unmarked 03:35–04:30. These are inferred scheduled periods, not confirmed teacher corrections. Explicit AM/PM and valid 50-minute periods retain their source interpretation. Other reversed intervals still fail validation.

**Synthetic checks.** Both parsing paths agree on the observed interval patterns. Recovering two absences from 10/15 gives 12/15 (80%). One future miss then gives 12/16 (75%). Over-recovery is rejected.

## Events cross-check · 1.0.26

**Browser observation.** The visible calendar parsed as AVAILABLE with semester and both date bounds detected. Fourteen matching title lines corresponded to 18 dated entries, including two titles with three dates each. All dates fell within the calendar bounds. Storage and rendering were not checked.

## Exam history cross-check · 1.0.26

**Browser observation.** The parser recognized the overall CGPA and all four visible periods, including SGPA and earned credits for each. Three periods provided a numeric CGPA. The first displayed period had a blank CGPA label before its course table. Preserve that null. This page check did not test storage or app rendering.

## Timetable cross-check · 1.0.26

**Browser observation.** The visible schedule repeats 09:55–09:50 between periods ending at 09:55 and starting at 11:05. Three other day tables show 09:55–10:50. The schedule also contains 15:35–04:30 immediately after a period ending at 15:35.

**Source and inference.** Timetable tryTimeRange rejects both intervals. The schedule supports 10:50 and 16:30 as likely ends but is itself inconsistent. It cannot independently confirm every attendance correction.

## Follow-up · 1.0.26 courses four through ten

**Browser observation.** Individual time checks passed for courses 4–10. Course 9 included one unmarked 03:35–04:30 interval parsed as morning and one mixed-clock interval corrected to 15:35–16:30. All 45 course 10 intervals passed, including 11 lasting 50 minutes and 15 lasting 55 minutes from the same 09:00 start.

**Hypothesis.** The unmarked course 9 interval may be afternoon. Keep it flagged for review. Course 10 shows why a start time alone cannot determine duration. These checks did not validate full imports.

## Follow-up · 1.0.26 course three

**Participant report.** Sync reached course 3/10 and stopped with ATT_TIME_ORDER.

**Browser observation.** Replaying the visible attendance time column through the local parser rejected 16 of 41 intervals. All 16 ended five minutes before their morning start. Twelve valid intervals with that start lasted 55 minutes.

**Hypothesis.** A one-hour end-time error would explain the pattern. The start could also be wrong. The afternoon inference does not apply. Confirm the scheduled period before inferring a correction.

## Current decision · 1.0.26 local update

**Decision.** For attendance only, infer PM for an unmarked end in hours 1–11 after an unmarked 24-hour start from 13:00 onward when the result is exactly 55 or 110 minutes. This inference fits the observed rows. Other reversed ranges remain invalid.

**Synthetic verification.** The regression failed before correction and passed afterward. Duplicate detection runs after correction, and explicit AM/PM markers prevent inference.

## 1.0.25 local diagnostic

**Device observation.** An authorized sync on Galaxy A52s, Android 14, reproduced Attendance 2/10 with ATT_TIME_ORDER after the in-place update. Both times parsed, but the end was less than or equal to the start. No raw row was collected.

**Browser observation.** A subsequent authorized read of the time column found four of 46 ranges with a 24-hour afternoon start and an earlier, unmarked end. The same page also contained 14 instances of the 24-hour equivalent for one of those ranges.

**Hypothesis.** Mixed clock notation explains all four failures. Interpreting the end as PM yields 55 or 110 minutes. Preserve validation until a narrow correction is tested. Do not drop classes.

## 1.0.24

**Participant report.** Attendance failed with `INCOMPLETE_DATA` at 2/10. **Device observation.** USB checks confirmed Android 14 and 1.0.24 (54). **Source and synthetic checks.** Progress precedes the second attendance request. Empty records, duplicate slots, an unsupported status and an extra row cell each triggered the same parser exception. The bridge also maps some response validation failures to this code. The actual cause remains unknown. Keep validation intact pending evidence from the failing response.

**Owner decision.** The small pilot group can reinstall. Replace the former debug signing identity directly with a dedicated production key. Keep the production package ID, retire the local debug signing option and require the same production certificate on future releases. No rotation or transition release. This supersedes the earlier continuity requirement for 1.0.23.

**Local verification.** The new certificate was verified against the APK and independently encrypted recovery copies. macOS reported the iCloud Drive backup uploaded. On an offline ARM64 API 37 emulator, Android rejected replacement of the legacy installation, accepted a clean install and preserved the first-install timestamp on a same-key upgrade. No public release was made. See [release instructions](RELEASE.md).

## 1.0.23

**Participant report.** A student could not screenshot a failed sync. The cause of the sync failure and its connection to course count remain unknown.

**Owner decision and source review.** Allow capture on the dedicated sync error screen and provide a copy action. Semester confirmation shares the failed state, so enable capture only after rendering the sanitized error. Keep the portal, confirmation, cancellation and retry protected. Show the course position when available. A position identifies the current course, not a count of successfully saved records.

### 1.0.23 distribution review

**Artifact observation.** The [published v1.0.23 APK](https://github.com/avinavkaushal/MSRITian/releases/tag/v1.0.23) digest from GitHub matches the archive recorded in TESTING.md. The archived APK has debugging disabled. Its signing certificate and package ID match those of a fresh local debug build. The release contains eight fictional pages under `assets/sync_demo/`. The instrumentation folder `assets/synthetic/` is absent. Earlier statements about excluding synthetic pages need this distinction.

**Source review.** The in-app updater requires identical current signer sets. Changing the certificate without a transition would make the updater reject the candidate. The review did not establish key backup status or test an installer transition. No change to signing or distribution was made.

**Phase 1 local changes.** Give debug builds a separate package ID and keep both fixture directories in the instrumentation APK. The local unsigned compact build passed the [packaging checks](RELEASE.md). Keep signing continuity and production suitability separate. The verifier warns on the historical debug certificate and rejects unknown signers. Secure key recovery remains unconfirmed.

**Emulator observation.** On disposable ARM64 API 37, archived 1.0.21 and 1.0.22 each upgraded to 1.0.23 by ADB with the first-install time retained. The two package IDs and their widget registrations coexisted. Cancelling the Android update dialog kept 1.0.22 installed. Subsequent APK opens through Downloads returned to the file list, including on a second emulator. The cause remains unknown. These tests did not exercise the in-app updater or establish record retention across a production upgrade.

## 1.0.22

**Source review.** Manual and foreground sync use private GeckoView. Daily foreground windows start at midnight, 6 AM, noon and 6 PM IST. The app reads up to two academic pages at a time and waits 400 ms between groups. Saved secondary verification waits three seconds before a single submission. The external browser fallback is for viewing only. See [Architecture](ARCHITECTURE.md) and [Privacy and security](SECURITY.md).

**Participant report.** The owner reported a complete Android semester import. This does not establish institutional endorsement or iPhone compatibility.

**Owner decision · local 1.0.22.** Keep the existing foreground-only sync checks and per-account attempt marker. Change only the opening label in the floating pill to “Syncing…”. The full-screen flow keeps “Signing in…”. Source review found one success haptic when “Updated” appears, with dismissal after 900 ms.

**Source review · app updates.** The public GitHub latest release for v1.0.21 included a SHA-256 digest and a versioned APK. Check stable releases independently of private portal sessions. Require a user action before downloading and Android confirmation for installation. People on 1.0.21 and earlier must install 1.0.22 manually to receive future in-app update prompts.

## Historical evidence and decisions

Entries describe the builds under review at the time. Later decisions supersede earlier experiments.

### Embedded pilot · 13 December 2026

The participant reported HTTP 403 on the Galaxy A52s and a message directing them to Safari or Chrome. The message was not independently inspected. No authenticated import was established. Version 0.3.1 used the browser for viewing and synthetic pages for demonstrations.

### Better University review · 13 December 2026

The participant reported that MSRIT Social was failing. The [public API documentation](https://api.university.nawaablabs.com/api/docs) describes a push-only desktop session for existing accounts after a first successful scrape. It documents no third-party read or refresh operation for academic records. The [client repository](https://github.com/Nawaab-Labs/university-social-apps) describes foreground retrieval on a desktop using installed Chrome, with a separate optional upload. The repository lists mobile clients as future work. Its [license](https://github.com/Nawaab-Labs/university-social-apps/blob/main/LICENSE) excludes distribution and derivative works from the grant.

The public documentation and [feature switches](https://api.university.nawaablabs.com/api/feature-flags) responded during review. Enabled job processing and outage handling suggest queued retrieval, but establish neither mobile behavior nor service health. No account, portal login or authenticated request was tested. Keep live integration disabled. Reconsider if a supported student-authorized read and refresh interface becomes available.

| Question | Evidence | Consequence |
| --- | --- | --- |
| Who can view the records? | The [public portal](https://parents.msrit.edu/newparents/) identifies RIT students and their parents as its audience. The [institute’s proctorial system page](https://msrit.edu/student-life/proctorial-system) describes account-based attendance and CIE viewing via Contineo. | A student can test their own normal browser session. No institutional endorsement of MSRITian is established. |
| What can be seen before login? | The public page shows a USN field, password/date selectors, and a five-character security-code prompt. The brief identifies DOB as the password and describes a second challenge after sign-in. | The second screen, accepted inputs and challenge frequency have not been independently observed. |
| What is the attendance threshold? | The [login notice](https://parents.msrit.edu/newparents/) gives 85% for CIEs and SEE. The [institute](https://msrit.edu/student-life/proctorial-system) describes attendance per subject. | Start the prototype at 85%. Store the applicable threshold per course. The college’s published eligibility result remains authoritative. |
| Is there an integration policy? | Reviewed the login page including its Terms of Service and Privacy Policy links, institute SIS and IT information, and [Contineo’s public product information](https://contineo.in/). The rendered footer links led back to the login page. Targeted public searches for API, export and third-party integration yielded no applicable terms or developer contract. | The absence of published guidance leaves permission unresolved. Private integrations or policies may exist. |
| Can Android display the portal? | The proof of concept opens the fixed HTTPS address in the phone’s default browser. Android also provides a separate [WebView facility](https://developer.android.com/develop/ui/views/layout/webapps/webview). | Browser testing is possible without exposing the page to MSRITian. Embedded WebView permission,|

Only the public landing page and published documentation were consulted. No login submission, authenticated navigation, endpoint discovery or retrieval of academic records took place during public research.

## Data availability

The attachment supplied a textual description of screens. The following is a field inventory to verify on-device, not an inspected authenticated schema.

| Area | Reported in the brief | Still to establish |
| --- | --- | --- |
| Profile and courses | Profile, course names and codes, semester context | Availability of section, credits, course type, stable identifiers and optional fields across semesters |
| Attendance | Reported percentage, present/absent counts, session date and times, attendance status, courses below 85% | Whether conducted count is explicit, corrections, duplicate slots, treatment of labs, cancellations and unequal durations |
| Assessments | Test and assignment/quiz labels, scores, maxima, occasional class average, final CIE and examination eligibility | Publication markers, how blanks differ from zero or inapplicable items, course-specific maxima, weighting and reliable history |
| Freshness | Dashboard last-updated date | Time zone, precision, coverage and lag. Record a date as a date until greater precision is established. |
| Export | The student has seen no export control | Whether the office can provide a student-initiated export and grant local reuse |

A 110-minute slot carries no implied weight of two. Ask about the counting convention for theory and labs separately. The participant described a final CIE shown alongside individual component scores. This observation does not establish a calculation scheme. Preserve the final, maximum and components independently. A successful observation of one course establishes the display for that course only.

## Session evidence

| Scenario | Evidence on 13 December | What remains to measure |
| --- | --- | --- |
| Reload after authentication | Participant reports staying signed in after refreshing on the A52s | Duration and server expiry remain unknown |
| New login | Student reports a four-digit parent-number or ABC ID challenge on each new login | Record whether the challenge is shown, without recording the value |
| Close and reopen browser | Student reports it appears to require login again | Distinguish closing a tab, dismissing Recents and stopping the browser process |
| Dashboard → course → back | Included in the participant exercise; course-to-course navigation was not reported separately | Independently distinguish fresh navigation from a restored page |
| Home → foreground | Participant reports staying signed in after pressing Home and returning on the A52s | Background interval was not supplied |
| Reopen MSRITian and tap portal again | Participant reports Chrome opened a new login tab; the prior tab remained visible | Opening the fixed entry URL is reproducible user navigation, not evidence that a prior session expired. Termination of the MSRITian process was not confirmed. |
| Force stop Chrome and reopen via launcher | Participant reports a new tab opened again and fresh protected navigation in the original tab required login | Reauthentication was necessary in this trial. Its cause and the server timeout are unknown. |
| Idle expiry; explicit logout | Idle interval unmeasured; original tab already required login before logout could be checked | Timed observations during normal use; fresh protected view after a separate explicit logout |
| Android WebView | Participant reported HTTP 403 with a browser-only message | Embedded access blocked. No retry. |

The launcher was installed and cold-launched on the Galaxy A52s at API 34. An API 37 emulator independently verified the exact URL handoff to Chrome and return to MSRITian. Neither launcher test establishes an authenticated session. Actual session expiry is unknown. A cached Back screen can look signed in after server expiry. Use a normal protected navigation for each observation. The [participant worksheet](TESTING.md) captures categorical outcomes only.

**Implication for reconnect UX.** On this Galaxy, tapping the launcher again opened another Chrome tab. For a student returning to a session, direct them to the existing browser tab first. A future dashboard should expose a user-initiated portal action and keep showing cached records on launch.

## Acquisition decision before Phase 2

**Product requirement.** The owner reports no universal export and no authorised API. A new user must be able to populate courses, attendance and CIE without transcribing them. Manual timetable entry is acceptable. The 0.2.2 prototype reads bundled synthetic pages. The official portal still opens separately for manual viewing. Existing personal records should survive the transition to an importer.

The participant reports no authorised API or universal export. The owner declined page-file import. Browser sign-in permits manual viewing and provides no academic data return channel to this app. Direct sync depends on the portal operator enabling a supported read-only route. Reassess scope, rate limits and field coverage if such a route becomes available.

## Privacy and architecture

A browser handoff keeps credentials, challenges, cookies and protected pages in the browser. Sign out using the portal’s control, particularly on a shared device. Browser history and restored tabs follow browser settings. The offline design keeps records in app-private storage, excludes backups, and defaults notifications to private summaries. [Security boundaries](SECURITY.md)

Use a shared validation and snapshot pipeline for the offline sources, with a separate adapter only for a future approved mechanism. Read the last successful local snapshot on launch. Surface pending, unavailable, and contradictory values explicitly. [Architecture](ARCHITECTURE.md) · [Prototype plan](ROADMAP.md)

## GeckoView integration phase 3 · 14 December 2026

Participant report · The owner reported that the full-semester import worked perfectly in Gecko Course Lab on the Galaxy A52s. No academic values or authenticated screens were independently inspected. The owner requested the single-APK integration and cleanup of superseded test apps.

Decision · Add Sync Semester to MSRITian. Keep manual verification, user-initiated read, full review and explicit save. Use the existing dashboard repository and profile selection. A successful save returns to the dashboard. Keep the standalone course lab until the integrated path is verified because its separate Android sandbox can contain the only copy of the tested import. No private database transfer is implied.

Physical observation · The Galaxy A52s primary profile reported successful removal of the original Gecko Lab, Gecko Private Test, Gecko Private Bridge and MSRITian instrumentation package. Package enumeration confirmed that MSRITian 0.5.1-pilot, Gecko Course Lab and Firefox remained installed.

Phase 3 verification · The Pixel 6 API 37 emulator retained three fictional courses after upgrading from 0.5.1-pilot. An isolated instrumentation test exercised the dashboard, private browser, discard, semester save, automatic return and selection with a competing profile, late denial and offline reopening. A missing saved course was rejected. No authenticated page was involved.

Physical observation · The Galaxy A52s accepted the in-place update to MSRITian 0.6.0 (15). The installed APK hash matched the verified debug build and Android reported a cold launch. Live integrated sign-in, semester sync and offline comparison await participant confirmation. Gecko Course Lab remains installed separately.

## Phase 3 subframe correction · 0.6.1

Participant report · The portal opened and manual login succeeded in MSRITian 0.6.0, followed by “Blocked subframe outside the official portal.” No live frame URL or session data was inspected.

Code review · The integrated navigation delegate stopped the entire sync session when denying a child frame. The working lab denied the child request without disconnecting the top-level reader. Retain the same frame allowlist and deny only the rejected child. Keep top-level navigation, message sender and access-denial checks unchanged.

Participant report · The owner confirmed that the integrated flow worked after the 0.6.1 correction. This closes the Phase 3 live checkpoint. Individual records and offline behavior on the phone were not independently inspected.

## GeckoView integration phase 4 · 14 December 2026

Physical observation · Android reported successful removal of Gecko Course Lab for the primary Galaxy A52s profile using the keep-data flag. MSRITian 0.6.1 remained installed. The lab's private data was not inspected or transferred.

Packaging evidence · The 0.6.1 signed ARM64 debug APK was 242,092,144 bytes, including an uncompressed 156,074,248-byte libxul.so. The Pixel 6 API 37 emulator reported 236,356 KiB for the installed code directory. An experimental build compressing both DEX and native libraries produced 116,793,184 bytes but used 292,788 KiB in the installed code directory. These are package directory measurements and exclude user data, cache and separately managed compiler output. Android Gradle Plugin 9.3 documents the packaging choices for [DEX](https://developer.android.com/reference/tools/gradle-api/9.3/com/android/build/api/dsl/DexPackaging) and [native libraries](https://developer.android.com/reference/tools/gradle-api/9.3/com/android/build/api/dsl/JniLibsPackaging). Keep the toolchain versions unchanged.

Decision · Compress DEX by default and keep native libraries uncompressed and page-aligned for direct loading. The first 0.7.0 packaging trial measured 216,172,656 APK bytes and 211,052 KiB in the emulator package directory. Use the optional compactApk Gradle property only for a transfer where the additional installed space is acceptable.

Phase 4 result · The final 0.7.0 APK measured 216,863,007 bytes (206.8 MiB), down 10.4% from 0.6.1. Its installed code directory on the same emulator measured 211,728 KiB. Keep this default because it reduced both measurements. No claim about total storage or startup speed on the phone follows from these measurements.

Device observation · The Galaxy A52s accepted an in-place update from 0.6.1 to 0.7.0. The installed hash matched the verified debug APK and Android reported a successful cold launch. Synthetic tests covered expiry and manual recovery. No authenticated screens were inspected. Live use of the new recovery UI is unverified.

## 0.8 · Native setup and semester refresh

Owner request · Enter USN and DOB in the app, fill those two fields, and secondary verification code in the private portal, then import the semester automatically. Pulling down starts a new foreground sync. No background authentication, challenge capture or form submission.

Source inspection · The previous profile label was a placeholder and the key identified only the semester. The Firefox pilot's form selectors provide a starting point. Their compatibility with the current live GeckoView form and availability of a labelled student name still require participant verification.

Decision · Use a separate Android Keystore AES-GCM login record in noBackupFilesDir. Forget removes the encrypted login and encryption key. Retain an independent, device-local HMAC key to find the same offline account after correcting the date, switching USNs or entering the same USN again. Room holds the opaque account and semester key and optional display name. Existing semester-only records stay separate because their owner cannot be established from their key. There is no credential transfer from the Firefox pilot. Switching accounts preserves local profiles and is not an access control boundary for people sharing the unlocked phone.

Decision · A setup action or refresh authorizes one complete read after verification. Preserve review for ambiguous semesters and excluded future sessions. Stop on conflicting identity, incomplete records, denial or expiry. Keep the existing offline snapshot on unsuccessful reads.

## 0.8 visual design

Owner request · Apply the supplied light and OLED-dark colours across MSRITian, with Apple-style controls and typography.

Source evidence · The [San Francisco license](https://developer.apple.com/fonts/) restricts non-Apple use and embedding. [Inter](https://github.com/google/fonts/tree/main/ofl/inter) is available under the SIL Open Font License.

Decision · Ship variable Inter locally, use scalable type, and keep the Android interaction model and 48 dp touch targets. Scope the palette to app-owned surfaces. Preserve the official portal’s page appearance and verification controls.

Emulator observation · Pixel 6 API 37 passed the 15-test Android suite with fictional records. A labelled student name appeared on Home and in Settings. A matching, complete import returned automatically, and a real pull gesture replay preserved the stored records. Native day and night dashboard rendering and combined attendance and CIE cards were visually checked with demo data. The emulator network and appearance settings were restored.

Device observation · The Galaxy A52s accepted 0.8.0 over 0.7.0 in place. The installed APK hash matched and Android reported a successful cold launch. No live account, verification, name or academic record was inspected. Live form compatibility, portal name availability and the feel of the haptic feedback still require participant confirmation.

## Student experience redesign · Phase 1

Owner decision · Use a single student account in the interface and reserve the third tab for Planner. Keep the timetable and calculations for later phases.

Source review · The 0.8 dashboard exposed manual and demo profiles alongside the saved portal account. Its selection logic could prefer a previously selected profile from another account. Require a matching account before presenting saved records. Keep existing data intact. A portal name may be missing, in which case the USN identifies the account.

Emulator observation · 0.9.0 on Pixel 6 API 37 passed synthetic navigation, account filtering, sign-out and offline reopening checks. Local account selection uses the saved USN-derived identity. Re-entering the same USN with a corrected date can restore cached data before online verification. Sign-out is not a local authentication barrier.

Device observation · The Galaxy A52s accepted 0.9.0 (19) over 0.8.0 without clearing data. The installed APK SHA-256 matched the verified local build and Android confirmed a cold launch. No private app content was inspected.

## Student experience redesign · Phase 2

Owner decision · Start the Home redesign. Use the synced roster for manually entered weekly classes. No verified source of future timetable entries is available. Scheduled times cannot establish whether a class occurred or a student attended. Keep published attendance distinct from derived summaries.

Emulator observation · Pixel 6 API 37 passed the synthetic migration, timetable, refresh and offline tests. The fixture demonstrated that conflicting percentages can leave only one of three courses eligible for pooling. Keep course coverage visible beside the aggregate. No future timetable source was verified.

Device observation · Galaxy A52s upgraded from 0.9.0 to 0.10.0 in place. The installed APK hash matched the signed local build and Android confirmed a cold launch. No student screen or records were inspected.

## Student experience redesign · Phase 3

Owner decision · Begin the Academics and attendance redesign. The Courses view will use saved attendance history. Marks remain accessible while predictions are deferred to Phase 4.

Calculation assumptions · A personal target and what-if projection cannot establish official eligibility. Treat future classes entered by a student as estimates. No timetable entry establishes attendance or academic weight. Show uncertainty where published attendance disagrees with the counts.

Owner clarification · Show both 75% and 85% as attendance benchmarks. No rule establishing which students qualify under which threshold was supplied. Keep estimates separate from official eligibility. Compare published final CIE scores on a 50-point scale and preserve the source score and maximum. Display the first word of the verified portal name on Home, retaining the full name on Profile. If no name is available from the current account's synced semesters, use a neutral greeting.

Owner request · Refine the native portal connection form and provide tactile feedback for Save and sync semester and major app actions. Respect Android haptic settings. Feedback acknowledges the tap, independent of validation and portal success. Keep the secure window and manual verification.

## Automatic semester saves and advance attendance

Participant report · Faculty sometimes record attendance for future class dates near semester end. The participant reports semester detection has generally been accurate in their experience. No other student's records were inspected. Neither report establishes a universal attendance policy.

Source review · The previous integrated flow separated future sessions from retained slots during preview and required acknowledgement before saving the remaining data. The repository rejected future dates in its standard validation path.

Owner decision · Remove the routine semester review page. Keep each published status and date, even if the date is still ahead. Show the published percentage separately from any through-today counts. Use local dates to distinguish entries recorded in advance and include them once when due. Keep ordinary manual validation separate.

Semester resolution · Prefer a valid detected semester on a verified complete import. If no reliable semester is provided, reuse an existing semester only for an unambiguous same-account roster match. If the account, term or completeness cannot be established, preserve the saved data and surface a retry. Keep portal verification manual.

Emulator observation · With synthetic credentials on Pixel 6 API 37, the integrated app saved a complete semester containing advance entries without a review page. It preserved future present and absent statuses, handled a correction, and reopened offline after a simulated five-day change. A unique exact saved roster resolved an ambiguous semester. Unconfirmed identity, mismatched identity, incomplete data and unresolved semesters stopped the import. Testing exposed and corrected database closure during repeated repository access and a saving screen that did not surface resolution errors. Live portal behaviour remains unverified.

Device observation · Galaxy A52s accepted 0.11.0 over 0.10.0 without clearing app data. Verified the installed APK hash and cold launch. Live sync and physical haptics remain unverified.

## Student experience redesign · Phase 4

Participant report · On the Galaxy A52s, 0.11.0 showed “Hi!” and some course simulators were disabled. The participant reports two assignments, two tests for older cohorts and three for newer cohorts, with no fourth test. No cohort boundary, weighting or rounding rule has been verified.

Source review · A missing or ambiguous portal name produced the neutral greeting. The reader previously missed some split labels and student headings. Those layouts are hypotheses for the device report. Accept a single unambiguous name on a verified account, retain the full name in the profile and display only its first word on Home. A refresh is required for older unnamed records. Never infer a name from an identifier.

Owner decision · Simplify course details, keep both chart reference lines, remove the duplicate benchmark panel and remaining-class input. Allow separate count-based attendance estimates when the portal percentage differs. Preserve portal values and show published final CIE on the course list. Treat marks goals as hypothetical scenarios until a grading scheme is verified. Keep GPA calculations deferred.

Synthetic observation · An identity block with the student label, colon and name on separate lines produced a first-name greeting after automatic sync on the offline Pixel 6 API 37 emulator. This does not establish the live portal layout. A synthetic table with numbered CIE components preceding Final CIE required selecting the summary column adjacent to attendance. A numbered component alone is insufficient to infer a final.

## Session reuse investigation · 14 December 2026

Participant follow-up · In Chrome the participant kept authenticated tab A open, opened the same portal link in a new tab B and saw a fresh authentication prompt. Without signing in on B, returning to A and reloading still worked. Closing A was unnecessary to reproduce the prompt. This distinguishes the entry page in B from the active page in A. It does not establish separate server sessions, tab-only storage or a timeout.

Owner decision · Proceed with a standalone Phase 1 private GeckoView experiment. Test both detaching and reattaching A and opening B while A remains open. Keep the main app unchanged. Defer disk persistence and unattended sync.

Participant report · Chrome retained sign-in after immediate reload (T01), five and fifteen minutes minimized (T02–T03), lock and unlock (T04) and network reconnection (T05). Closing the tab and opening a new one showed sign-in again. Fresh protected navigation after each interruption and the new tab's destination were not specified. No corresponding GeckoView result yet.

Source review · PortalSyncActivity.finish() tears down the private session, closes it and requests clearing cookies, caches, DOM storage and authentication state. [Mozilla's GeckoView documentation](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoView.html#releaseSession()) distinguishes detaching a view from closing the session.

Hypothesis and proposed test · Reattaching the same private GeckoSession may permit another user-initiated sync while the process survives. Compare fresh protected navigation with a new tab and test uninterrupted idle intervals separately. The entry page alone cannot establish expiry. Cross-process persistence, server lifetime and permission for unattended sync remain unverified. Keep current behavior pending a pilot decision.

Phase 4 emulator observation · A synthetic three-test course with 24, 26 and a published zero out of 30 plus 19 assignment marks gave a 35.67/50 average-based estimate. The saved 47/50 final was unchanged. This difference illustrates why a projection must remain separate from portal marks. The emulator also confirmed that a course with 8 of 10 recorded classes and an 82.5% portal value can use a count-based simulator without replacing that percentage.

## Student experience redesign · Phase 5

Owner decision · Run Planner after Phase 4. The roadmap assigns notifications to Phase 6. Reminders in this phase appear in the app. Deadlines, exam dates, study tasks, holidays and reminders are personal entries. No holiday or timetable is inferred from attendance, and planner edits do not write to portal records.

Implementation decision · Store plans per student and semester. Use local calendar dates and optional local wall-clock times, matching the timetable. Reuse the same weekly classes in Planner and Home. On today's Home view show the latest overdue deadline or study task and up to three open entries through the next seven days. Selecting another date shows its open items. Agenda retains all entries until marked done or deleted.

Emulator observation · The offline Pixel 6 API 37 emulator preserved the attendance record, final score and weekly class across the Room upgrade. A synthetic exam appeared in Agenda and on Home. Editing, offline reopening, completion and deletion worked. Week opened the shared class editor and saved and removed a weekly class. A separate repository test verified isolation across accounts and semesters and preservation across duplicate imports and corrections.

Device observation · Galaxy A52s (Android 14) accepted the signed 0.13.0 update over 0.11.0 in place. The installed hash matched the verified APK. Android reported a cold launch in 1,929 ms and the process was still running three seconds later. No student content was inspected.

## Student experience redesign · Phase 6

Owner decision · Start Phase 6 with Gemini Extra High. The implementation will target opt-in system reminders for timed Planner items. Keep untimed entries in the app. Avoid exposing personal content on the lock screen, requesting exact-alarm access or starting a portal sync in the background. Notification delivery and accessibility checks remain pending.

Owner refinement · Include a more transparent floating bar in 0.14.0. Refract the scrolling page inside the capsule, keeping tab labels and icons sharp. On unsupported rendering paths use an opaque-enough tint for readability. The glass uses the app's existing page graphics layer and requires no screen capture permission.

Emulator observation · On the offline Pixel 6 API 37, sampling a synthetic red and blue boundary under the bar confirmed inward displacement near the rim and changing content in light and dark themes. At 160% type, Academics initially wrapped its last letter onto another line. The label now fits its tab with adaptive sizing. Physical GPU performance remains unmeasured.

Phase 6 emulator observation · Opt-in reminder behavior, private notification content, scheduling and cancellation, account-scoped tap routing and large-text controls passed with synthetic data. The glass fixture passed in both themes after waiting for rendered frames. No physical delivery or performance conclusions follow from these checks.

## Gecko Session Lab · Phase 1 results

Emulator observation · Pixel 6 API 37, synthetic loopback pages only. The same private GeckoSession survived detach, resume, activity recreation and switching back from a second tab. Tab 1 sent the synthetic session cookie on a fresh GET after returning. During testing a new trial once received the previous cookie after cleanup. The lab now shares one private storage context across the two tabs and rotates it when ending a trial. A cleanup failure blocks reopening until retry succeeds. Two full runs then passed, including fresh opening without the old cookie.

Device observation · Galaxy A52s API 34 accepted the separate signed lab APK and cold-launched. Live sign-in, the second tab's portal behavior and idle lifetime remain participant checks. The synthetic cookie does not establish how the portal authenticates. No cross-process restoration or background sync implemented.

### Gecko Session Lab 0.1.1 · DOB selection

Participant report · The date selection menu did not appear in the lab.

Source review · The compiled 0.1.0 prompt wrapper implemented only repost confirmation. GeckoView's default interface methods handled choice and date requests without forwarding them to the lab dialogs. Register the activity prompt handler directly and route denied reposts to the corresponding tab. Protect dialog windows with FLAG_SECURE.

Emulator observation · On a fictional page with three consecutive native HTML selects, 0.1.0 timed out waiting for the first menu. Version 0.1.1 displayed each menu and the web page received all three changes. Live portal compatibility remains unverified.

### Dashboard refinement · 0.14.1

Owner request · Show the next attendance milestone on each course, keep the numeric percentage and remove repeated band labels. Use 75% first, then 85%. The simulator still supports a personal target. Unknown session weights limit the accuracy of count projections. Keep estimates distinguishable and never replace a portal percentage with a calculated one. Keep reminder permission recovery available without persistent explanatory text.

Emulator observation · The 0.14.1 synthetic course and Planner checks passed on Pixel 6 API 37 in airplane mode. The reminder switch was exercised with simulated Android permission states and 160% font size. Physical delivery and real weighted attendance rules remain unverified.

### Student header recovery · 0.14.2

Participant report · Home showed only Welcome back. The portal displays an uppercase name above the student ID beside a photo, in white on red. No personal records or screenshots were inspected.

Source and fixture observations · The parser extracted from the 0.14.1 APK recognized the fictional ID but returned no name for stacked uppercase text. A verified sync could therefore store the placeholder even when attendance and marks were correct. The existing Room upsert supports a name-only correction on a subsequent sync. GeckoView's bundled ensureBuiltIn compares manifest versions, so increment the extension version for upgrades. Use text and profile structure, independent of theme, and retain the neutral greeting when identity or name is ambiguous.

### Gecko Session Lab · 15 December 2026

Participant report · On the Galaxy A52s, Tab 2 required authentication. The original session resumed and reloaded successfully after 30 minutes detached, then again after a further 30 minutes detached. Locking and unlocking followed by Resume and Safe reload also worked. The participant kept the lab in front and did not deliberately switch apps. No independent lifecycle trace or portal inspection.

Interpretation · Reusing the original tab has live support under these conditions. The intermediate reload could have renewed the server session. A continuous idle hour, background survival, process restoration and 24-hour availability are unverified. A prompt on the second tab's entry page does not establish the server's storage mechanism. Continue Phase 1 with a Home and Recents trial, distinguishing loss of the tab from sign-in requested on a retained tab.

Emulator observation · On Pixel 6 API 37 in airplane mode, two short ActivityScenario stop and resume cycles kept the original private GeckoSession. The loopback server saw no additional request during detachment and return. Each Safe reload sent one fresh GET with the synthetic session cookie. This tests lifecycle callbacks with the process alive. The real Home and Recents trial, extended idle intervals and live portal expiry remain open.

### Gecko Session Lab · 15 December 2026 background follow-up

Participant report · After detaching, using another app for 30 minutes, resuming and reloading, the portal remained authenticated. Process identity and battery settings were not independently measured. The owner expects normal battery settings and no requirement to keep the app in Recents.

Source review · The private lab retains the GeckoSession in process memory and saves only UI metadata. It cannot restore authentication after process death. Android can reclaim a [cached process](https://developer.android.com/guide/components/activities/process-lifecycle). The background result supports short-term reuse only. Proposed next decision point is a fresh protected navigation after confirmed process replacement and reboot using an opt-in browser-managed persistence experiment. This is outside the current in-memory lab scope.

### Persistent Gecko Session Lab · 15 December 2026

Owner decision · Replace private mode in the standalone lab. Aim for reuse after two days even if the app closes or Android reclaims it. Do not require a running service, retention in Recents or an exemption from battery restrictions. Keep the integrated MSRITian flow unchanged during the experiment.

Hypothesis · A persistent browser profile may retain site data after process replacement. The second-tab prompt makes return to the original page important. Test browser profile persistence separately from restored tab state and actual server acceptance. Session-only cookies or tab-local data could be lost before any server timeout. A restored page alone does not establish authentication. No restart result yet.

### Navigation glass refinement · 15 December 2026

Participant report · Page text stretched too far near the dock edge and the active pill stayed inside the dock on hold.

Design decision · Limit the dock's inward displacement to 4 dp plus slight magnification. Clip only the dock surface. Expand the held pill by 10 dp per side across the 5 dp inset. Allow local bending and subtle RGB separation on the icons and labels near the moving rim. Keep the original selectable controls and plain labels on unsupported rendering paths.

### Dashboard polish · 15 December 2026

Participant report · The Home and Academics sync buttons use different icon treatments. The Home average can hide a course below the attendance target, and the Below target label clips.

Participant correction · Needs attention already surfaces the lowest recorded course. Plan the Home card together before changing it. The separate requests are to show the installed build version in Profile and use the same sync icon on Home and Academics.

### Gecko Session Lab 0.2.0 · 15 December 2026

Source review · Normal GeckoView browsing replaces the private lab. The application retains a browser context on disk. It saves an encrypted primary tab snapshot outside the public entry path after checking for form data. Ordinary exit keeps the profile. Explicit End discards the snapshot, changes contexts and requests browser cleanup. No keep-alive, background sync or battery exemption added.

Emulator observation · Initial tests exposed premature readiness on a blank page, an incorrect cleanup retry assertion and a test reading Gecko state off the main thread. Cold restoration then stopped before the fixture saw a request. Increasing the cookie write delay did not help. Treating a newly opened session as uncommitted until it actually reached the allowed page fixed cold restore. The synthetic protected GET succeeded after restart using a persistent cookie. A separate session-only cookie present before close was absent after restart. This makes the type of state used by the portal important even if the server allows long sessions.

Device observation · Updated Gecko Session Lab 0.1.1 to 0.2.0 on the Galaxy A52s. Installed hash matched the signed emulator build. Android reported a successful launch and the lab was running three seconds later. No phone login, private pages or records inspected. The real portal, removal from Recents, reboot and 24/48-hour survival remain unverified.

Additional fixture observation · A tab-local sessionStorage marker confirmed present before closing was also absent on the restored page. The persistent cookie alone authenticated the synthetic request.

Participant decision · Keep Overall attendance. Give the Below target shortcut a user-selected 75% or 85% cutoff and enough room for the full label. Replace the Profile credit with a feedback email link.

### Gecko Session Lab 0.2.0 · Recents removal result

Participant report · On the Galaxy A52s, removing the lab from Recents and choosing Restore saved tab led to a new login prompt. This fails the requirement to resume without signing in. Process replacement, the restore status and the server's reason were not independently observed.

Assessment · The lab can fall back to the public entry page on restore failure. Loss of session-only browser state or server-side invalidation are also plausible. The result establishes no specific cause or expiry interval. Do not rely on this approach for daily unattended sync. Preserve the existing user-initiated flow.

Owner decision · Retire the experiment. Android confirmed removal of Gecko Session Lab from the primary Galaxy A52s profile. The standalone source, test fixtures, scripts and builds were removed. MSRITian remains installed.

### Home layout and attendance filter · 15 December 2026

Participant decision · Keep the overall percentage and both benchmark ticks. Show the selected percentage beside Below target and support a custom cutoff alongside 75% and 85%. This shortcut filters the course list independently of the individual course targets used by Needs attention.

Source review · Overall attendance combines attended and conducted classes from compatible records through today. The course count describes coverage. Advance entries sit outside that calculation.

Participant decision · Place open Planner items for the selected day in the Home calendar alongside its scheduled classes. Retain the calendar dots and the route to Planner. Keep other upcoming and overdue items separate from the selected date.

### Phases 7 & 8 · Portal timetable and Calendar of Events · 15 December 2026

Source review · Admission-year/USN and calendar-month semester estimation remain removed from `app/src/main/assets/extension/parse.js` and the active sync flow (`suggestedSemester` accepts only unambiguous explicit `Semester:` or `Current semester:` labels in `1..12`, and the repository resolves an omitted semester only against a unique same-account exact course-roster match). During user-initiated semester reads, `bridge.js` (extension `2.7`) discovers visible, same-origin timetable and Calendar of Events links, performs bounded depth-1 Next/Previous week timetable pagination, extracts explicit `branch`, `semester`, and `section` metadata (for example `B.E. CS, SEM 03, SEC B`, ordinal headers, or split header cells), retains exact week dates (`DD-MM-YYYY`, `HH:mm - HH:mm`), matches only exact enrolled course codes across overlapping schemes, separates faculty names from room/batch labels, and parses COE monthly `MONTH-YYYY` headings followed by `Events` lists (such as `Sep 7th-Orientation`, date ranges, ordinal titles, and Dec–Jan year rollovers) without inventing events from legend or grid cells. Header, cross-page, saved-profile, or same-slot room conflicts fail closed without modifying Room.

Source review · [Room schema v4](app/schemas/dev.msritian.data.AcademicDatabase/4.json) adds `profiles.branch`, source/date/batch columns on `timetable_entries`, source/endMinute/location columns on `planner_items`, and `portal_sync_status`, with tested v1/v2/v3 → v4 migrations. Partial timetable syncs update covered week ranges and preserve cached weeks; partial COE reads with valid parsed events upsert without deleting prior `PORTAL` plans, while empty partial or unavailable COE reads preserve existing saved portal items and completion flags. `PORTAL` timetable and event records remain read-only on Home, Planner, and Profile alongside editable `MANUAL` items, and pre-existing Phase 9–12 sources/resources on `main` were minimally stabilized without expanding later-phase features.

Device observation · On an offline Pixel 6 API 37 emulator in airplane mode using synthetic fixtures only, `:app:connectedDebugAndroidTest` passed all 40 tests and the retired course prototype passed all 6 instrumentation tests, including Room v1/v2/v3 → v4 migrations, explicit header/conflict fail-closed checks, overlapping-scheme filtering, dated Home navigation (confirming no indefinite weekly repetition), Planner Agenda/Week/Profile display, manual item preservation alongside portal items, replay/corrections, `PARTIAL` timetable/COE reads, account isolation, and cold offline reopening. Generated APK: `app/build/outputs/apk/debug/app-debug.apk`.

Limitations · No live portal authentication, physical Galaxy A52s run, or live student timetable/COE pages were inspected; real portal HTML layout variations outside the synthetic fixtures and parser unit suite remain unverified.


### Galaxy A52s installation · 16 December 2026

Device observation · Android confirmed an in-place update of the debug build with timetable and events support. Live portal extraction remains unverified.

### Phase 10 · 16 December 2026

Owner decision · Complete Phase 10 locally without emulator runs. Source review found a post-commit change detector and history store. The app now connects them directly to successful portal imports, supplies application context for notifications and cancels academic alerts on account removal or replacement. Academics → History shows recent successful syncs for the selected semester. Alerts are off by default and apply across the active account. There is no unattended refresh. History is written separately after Room commits, so a history write failure cannot undo a semester save.

Local evidence · Synthetic JVM tests exercise detection, notification decisions and an in-memory history store. Android permission prompts, system delivery, persistent SQLite reopening and screen interactions remain unverified for this change.

### Phase 9 · 16 December 2026

Source review · Home used dated changes while Planner Week read the original timetable. Both now resolve one schedule from Room records and local profile-scoped adjustments. Only open holiday entries pause ordinary classes. Explicit one-off and moved classes stay active on their target date. No adjustment changes attendance or portal data.

Local evidence · Six synthetic timetable tests passed. The owner requested no emulator runs and will handle phone testing. Actual Android persistence and interaction checks remain open.

### Semester recovery · 16 December 2026

Participant report · Two recent builds stopped after authentication and course loading with the unresolved semester message. The authenticated HTML was not inspected.

Synthetic observation · A timetable with an explicit semester header and no readable day rows returned a null semester. The reader now retains the header while leaving the schedule unavailable. The precise cause on the participant’s phone remains unknown.

Decision · If no explicit term or unique same-account roster resolves a verified import, let the student confirm the term before saving. Never preselect a number. Keep conflicting labels blocked, and recheck the account, freshness, complete roster and existing records before commit. No admission-year or date estimate.

### Planner gestures and refresh · 16 December 2026

Owner report · Toggling reminders made Edit login and Sign out flicker. Source review found a shared saving flag that disabled unrelated controls. Reminder, appearance and completion writes now leave that flag alone. Home retains its explicit sync action. Pull-to-refresh is restricted to Academics.

Interaction decision · A right swipe completes or reopens a plan. A left swipe opens editing for personal items and details for portal items. A threshold tick signals when release will act. Short drags reset, and tap and checkbox controls remain available. Empty Agenda, Week and Done views use a floating vector ghost with different expressions.

Owner clarification · Flicker also occurs in Planner. Plan and timetable editors now use separate saving flags. Device observation · Galaxy A52s installation verified by APK checksum. Visual behavior and haptics await hands-on testing.

### 2026-12-16 — Schedule discovery
The participant reports that term details load while classes and events are missing. Their screenshots show EVENTS and TIME TABLE navigation, dated day badges, separate room and batch columns, and monthly dated event lists. Collapsed navigation is a possible cause. Synthetic checks reproduced skipped links. Extension 2.9 accepts exact schedule labels in collapsed navigation with the existing URL restrictions and retries linked pages when inline results are empty. Live portal results remain unconfirmed.

### 2026-12-16 — Calendar semester conflict
A participant reported that conflicting calendar labels blocked sync. Synthetic associated calendars and event titles reproduced this error. Extension 2.10 scopes semester evidence to the primary header and treats an internally conflicting calendar as unavailable when independent term evidence exists. Dashboard and timetable disagreements still block saving. The live source of the extra label remains unverified.

### 2026-12-16 — Personal tasks and college events
The participant confirmed sync works and college events appeared in Agenda. Home and Week now use dated portal events independently of legacy completion flags. Agenda and Archive use personal items only. Completion in Room determines archive membership, preserving completed items without a database migration. Home adds one-off classes and Week adds recurring classes.

### Phase 11 · Credits, explicit eligibility and GPA · 16 December 2026

Source and policy decision · The live portal has not established an automated credits, grading, or exam-eligibility schema. Phase 11 keeps explicit `PublishedExamEligibility` (`ELIGIBLE`, `INELIGIBLE`, `UNKNOWN`), `PublishedCourseAcademicMeta`, and `PublishedSemesterAcademicMeta` separate from student-entered scenario inputs (`CourseScenarioInput`, `PriorSemesterScenarioEntry`, and scale preference). Eligibility is never inferred from attendance percentages or CIE scores, and numeric grade points are never invented from letter grades, CIE scores, or default credit values. Published zeroes (`0.0` credits, `0.0` grade points, `0.0` SGPA/CGPA, `0.0` earned credits) remain distinct from missing (`null`) values.

Implementation decision · `CreditsGpaStore` stores Phase 11 state in an isolated atomic JSON file inside `noBackupFilesDir` keyed by `PortalSyncEnvironment.databaseName()` and `resolveCreditAccountKey(profileId)` so scoped portal semesters of one account share CGPA history while remaining isolated across accounts, legacy `portal-<sem>` profiles, demo profiles, and manual profiles. Additive hooks wire `MarksCreditsGpaEntryHook` and `MarksCourseCreditsAndEligibilityHook` into `MarksScreen` and `CourseCreditsAndEligibilityCard` into `CourseDetailScreen` with zero inline text inputs on those host screens and without displaying the `"CGPA"` label on the closed Marks card or component sheet. When unmodified by student scenarios, `evaluateCgpa` preserves authoritative published semester SGPA and credits ahead of course-level averages; out-of-scale terms keep inputs intact while blocking estimated SGPA/CGPA until adjusted.

### Phase 12 · Semester history, Home widget, encrypted backup/restore and PDF export · 16 December 2026

Source and policy decision · Partial Phase 12 sources (`SemesterHistory`, `HomeWidgetPolicy`, `MsritianHomeWidgetProvider`, `LocalBackupEngine`, `LocalBackupStorage`, `AcademicPdfReport`, `AndroidPdfExporter`, `Phase12ProfileFeatures`) existed on disk without manifest registration or `Dashboard`/`DashboardModel` hooks. Phase 12 completes local wiring while preserving strict account isolation, exclusion of credentials/DOBs/cookies/sessions from backups and widget views, default privacy on the Home screen widget, validated pre-commit atomic restores, and explicit user-initiated SAF destinations for backups and PDFs.

Implementation decision · `DashboardModel` exposes account-scoped `semesterHistory` and `widgetDetailsEnabled`, validates semester switches via `resolveSafeSemesterSwitchTarget` under `accountMutex`, prepares backup and PDF byte payloads completely before opening SAF streams, zeroes passphrases and compressed buffers in `finally`, and refreshes/resets `HomeWidgetManager` on portal sync, unlock/account switch, sign-out, reminder actions/date broadcasts, and smart timetable edits. `SemesterHistory` and `HomeWidgetPolicy` share the Home/Planner split (`source != EntrySource.PORTAL` for personal open plan counts) and Phase 9 smart schedule resolution.

Local evidence and limitations · Gradle wrapper verification passed `88/88` JVM unit tests (including 10 new Phase 12 tests), assembled debug and instrumentation APKs (`app/build/outputs/apk/debug/app-debug.apk`), compiled release Kotlin, and passed `:app:lintDebug` with 0 errors. Emulator instrumentation, physical device checks, and live portal verification were intentionally excluded.

Local evidence and limitations · Seven synthetic JVM tests in `Phase11CreditsGpaTest` (78 total app unit tests passing), debug and androidTest APK assemblies (including compiled `Phase11CreditsGpaUiTest`), release Kotlin compilation, and debug lint passed locally. No emulator run, physical device test, or live portal inspection was performed for Phase 11.

### 16 December 2026 · Single-test labs and dashboard navigation

Participant report · Some labs have one T1 worth 30 and one A/Q worth 20. No second test or assignment is expected for that scheme.

Decision · When those are the only applicable components with evidence, calculate a total out of 50 and omit the scenario selector. Ignore blank follow-up slots for this calculation. Preserve any published zero, explicit maximum, class average, official final and original imported records. Do not infer this scheme from a course name alone.

Source review · The settings switches used a row-wide press indication. Academic alerts also dimmed the switch during a save. Keep the row tappable, suppress the row indication and preserve the switch colors while saving. Restrict pull-to-refresh to the Academics overview. Keep schedule availability in Profile while removing the Week summary card.

Emulator observation · A synthetic lab with 24/30 and 17/20 showed 41/50 with the official final still pending. The Pixel 6 emulator restored the same row position after both course back actions and after leaving Edit login. This is synthetic evidence only.

### Combined dashboard and Phase 11–12 build
Integrated the completed dashboard changes and subsequent animation, alert loading, lab and optional verification changes. The main checkout retains credits, semester switching and export tools. Synthetic checks do not establish live portal form compatibility.

### 16 December 2026 · Secondary verification

Participant report · v1.0.0 did not fill or submit the supplied digits.
Source review · The bridge required one input. The external scraper (nawaab-code/MSRIT-scraper, b5a4358, src/playwrightSession.js) describes separate digit boxes. The native screen also hid setup on navigation and missed late opt-in.
Decision · Support both layouts with one explicit request per submission. Keep the private origin, form and empty-field checks. Synthetic tests reproduced the layout mismatch. Live markup and acceptance remain unconfirmed.

### 16 December 2026 · v1.0.2
Participant report · In v1.0.1 preconfigured submission reached a denial page, while entering details on the second page completed sync. The reason for denial is unknown.
Decision · Offer explicit per-account encrypted storage. Pause two seconds before the single verification attempt on a recognized page. This duration is provisional.

### 16 December 2026 · v1.0.3 integration
Participant report · v1.0.2 still encountered access denial after two seconds. The requested five-second interval is unverified. No retries. The reason for denial remains unknown.
Source review · Recovered the separate dashboard follow-up from its saved v1.0.0 patch, keeping the v1.0.2 credential reader. The recording shows horizontal movement entering Academics. The recovered transition is gated on a change between the overview and a course.
The optional Exam History read uses one matching link and retains dated published values separately from current-semester estimates. Missing GPA values stay unavailable. Live HTML compatibility is unverified.

### v1.0.3 · Participant sync report
The participant reported successful sync with the five-second pause on the Galaxy A52s. This is a single reported success. The cause of earlier denials and live Exam History completeness remain unconfirmed.

### 16 December 2026 · Compact v1.0.4
Decision · For APK transfer size, keep GeckoView, enable release R8 and resource shrinking, and use compactApk for the personal build. No backend. The default native packaging remains uncompressed.
Measurement · APK bytes fell from 219058019 to 96918644 (55.8%). On the offline ARM64 emulator v1.0.3 occupied 213868 KiB in the package directory. The optimized release base APK plus extracted native libraries occupied 94652 + 178720 KiB. Separate app data and inaccessible optimized runtime code are excluded. This trades about 58 MiB of installed space for the smaller transfer.

### v1.0.4 · Installed-size correction
Owner requirement · Android Settings → App must show under 100 MB before data and cache. Keep sync on-device. APK transfer size alone does not meet this requirement.
Participant screenshot · Galaxy A52s Settings shows 286 MB for App and zero for Data and Cache. This does not establish whether saved records are present.
Device observation · Base APK 94744 KiB and extracted libraries 178815 KiB. Artifact inspection · libxul.so alone is 156074248 bytes. Direct loading would remove duplication but the current GeckoView build still exceeds the target. No phone changes.

### v1.0.5 · Sign-in progress
Decision · Keep the portal attached during user-requested verification. Show signing-in status during authentication, then the existing account and course progress only after the dashboard appears. A form submission signal contains no form values. The secondary page can start the overlay independently if the portal navigates without a submit event.

### v1.0.51 · Unified sign-in and fetching stage
Decision · Replace the separate `PortalSignInScreen` and its `Show portal` button with a `SyncStage.SIGNING_IN` phase inside `PortalStageScreen`, keeping `GeckoView` attached behind `reviewContainer` while secondary verification is configured (`verification != null`). Pressing Cancel or system Back during `SIGNING_IN` tears down the browser session and cancels without fetching records; if sign-in does not reach the dashboard or reload the login form within 15 seconds (or on `onPause`), the fallback clears `verification` and reveals the hidden `GeckoView` portal underneath. Preserved `app/build/verified/1.0.5/` as the fallback build.

Emulator observation · Pixel 6 API 37 (airplane mode) passed all 5 `PortalOnboardingAndHapticsTest` checks, 7 of 8 `PortalDashboardTest` checks (pre-existing `homeCalendarTimetableCrudOverlapRefreshAndIsolation` timed out on `Wed 23 Dec` week swipe), and an in-place compact release upgrade from `v1.0.5` (`32`) to `v1.0.51` (`33`).

Device observation · Galaxy A52s accepted the in-place update of `app/build/verified/1.0.51/MSRITian-v1.0.51.apk` over `v1.0.5` (`versionCode=33`, `versionName=1.0.51`), matching SHA-256 and staying alive 3 s after launch. Live portal sign-in and student records were not inspected.

Participant report · The participant confirmed `v1.0.51` is working on the Galaxy A52s. Individual authentication screens, timing, cancel/fallback paths, and private records were not independently inspected.


### v1.0.6 · Local DdddOCR CAPTCHA recognition (clean-room ONNX)

- **Source & license separation**: Studied `nawaab-code/MSRIT-scraper` (`PolyForm-Strict-1.0.0`) only for portal behavior and high-level OCR strategy; implemented clean-room against MIT-licensed upstream `sml2h3/ddddocr` (`1.6.1`, license bundled at `app/src/main/assets/licenses/DdddOCR.txt`) using `com.microsoft.onnxruntime:onnxruntime-android:1.32.0`.
- **Verified model & preprocessing findings**:
  - `common_old.onnx` (`13,606,051` B, already INT8) uses `CHARSET_OLD` (`8,210` classes) whereas quantized `common_int8.onnx` (`13,602,515` B from `common.onnx`) uses a distinct `CHARSET_BETA` (`8,210` classes). Both output `[seq_len, 1, 8210]`.
  - Requiring 4-of-4 agreement across both models and both raw + center-crop views (`4.5%` X, `12%` Y) with Lanczos-3 resize (`height = 64`) and `>= 0.95` crop softmax confidence gave `0` false positives across a 250-sample synthetic distortion benchmark prior to integration while cleanly abstaining on ambiguous cases (`fp32_lanczos: ok=206, wrong=0, abstain=44`; `int8_lanczos: ok=205, wrong=0, abstain=45`).
- **Device & build observations**:
  - Stripping `ACCESS_NETWORK_STATE` broke `GeckoRuntime.create()` -> `GeckoNetworkManager` (`SecurityException` on `Pixel_6` emulator), so `ACCESS_NETWORK_STATE` stayed merged while `ai.onnxruntime.TelemetryInitializer` was removed (`tools:node="remove"`), `setTelemetry(false)` was configured, and `System.loadLibrary("onnxruntime")` was called directly.
  - `onnxruntime-android:1.32.0`'s consumer ProGuard file only kept telemetry classes, causing R8 to inline/rename JNI classes such as `TensorInfo` and `OrtException` in `mapping.txt`; `app/proguard-rules.pro` now keeps `ai.onnxruntime.**`.
  - Compact release APK (`-PcompactApk=true -PlocalUpgrade=true`) grew from `96,921,828` B (`v1.0.51`) to `123,925,256` B (`v1.0.6`), attributable to `common_old.onnx` (`6.8 MB` zipped), `common_int8.onnx` (`6.3 MB` zipped), and `libonnxruntime.so` (`13.7 MB` zipped / `36.3 MB` raw arm64-v8a).
- **Open hypothesis (unverified live)**: Live `parents.msrit.edu` CAPTCHA hit rate and reCAPTCHA settle timing (`#g-recaptcha-response` / `textarea[name="g-recaptcha-response"]`, bounded to `2,500 ms` empty / `1,200 ms` absent) were verified only against synthetic harness fixtures and offline emulator tests; live university portal validation awaits participant testing.


### v1.0.8 · Hidden auto sign-in & reference OCR parity/contrast upgrade

- **Participant reference comparison (`recognition.py` / `app.py` / `__main__.py`, `ddddocr==1.6.1`)**:
  - Compared the desktop Starlette/Uvicorn Python reference (`DdddOcr(beta=False)` + `DdddOcr(beta=True)` + Pillow Lanczos + `[0.045, 0.12]` center crop + `>= 0.95` crop confidence) directly against our native Kotlin ONNX engine (`common_old.onnx` + `common_int8.onnx`).
  - Measured `max_pix_diff = 0.00392` (`1 / 255` integer quantization LSB) between Pillow `LANCZOS`+`convert('L')` and Kotlin `SecurityCodeImageProcessor`, confirming pixel-level equivalence without bundling Python/CPython/Pillow into the Android APK.
  - Across a 250-sample noisy synthetic benchmark, FP32 `recognition.py` scored `ok=170, wrong=1, abstain=79` vs native INT8 `ok=169, wrong=1, abstain=80`.
- **Empirical OCR improvements evaluated across 400 noisy/low-contrast/JPEG synthetic CAPTCHAs**:
  - Adopting `DdddOcr` whitespace token mapping (`5162`/`7554` in `OLD`, `982`/`4088` in `BETA` + `trim(Char::isWhitespace)`) closed edge-space parity with `recognition.py`'s `text.strip()` while still rejecting internal whitespace.
  - Adding bounded `1%–99%` luminance contrast stretching (`normalizeContrast`) strictly as a fallback when Tier 1 abstains raised solves from `261/400` to `320/400` (`wrong` stayed `1`, cutting abstentions from `138` to `79`).
  - Rejected candidates benchmarked and intentionally omitted: 3×3 median blur increased false positives (`wrong=1 -> 5`), and a relaxed `2.5%/6%` crop added a `Q`/`O` false positive (`wrong=1 -> 2`).
- **Hidden sign-in & fallback UX (`v1.0.7` scope folded into `v1.0.8`)**:
  - `LivePortalTarget.hidePortalDuringAutoSignIn = true` starts `PortalSyncActivity` in `SyncStage.SIGNING_IN` (`reviewContainer` covering live attached `GeckoView`), regardless of whether secondary verification is configured.
  - Any Page 1 failure (`fillLogin` false, `securityCodeUnavailable`, OCR abstention/8s timeout, Page 1 reload after OCR guess, or sign-in timeout / 4s settled-unrecognized cap) reveals `GeckoView` while preserving `verification` for Page 2; Page 2 (`secondaryReady`) immediately reveals `GeckoView` when `verification == null`.
  - Release build verified: `app/build/verified/1.0.8/MSRITian-v1.0.8.apk` (`123,927,104` bytes). Live `parents.msrit.edu` sign-in and real CAPTCHA hit rate remain unverified offline and await participant testing.

## Restored v1.0.8 · 17 December 2026

The participant reported one successful sync followed by refused connections on the ISP network. The Mac also failed to establish a connection. The cause remains unknown. Retain sequential reads, 500 ms pacing and the five-second secondary delay. The restored release uses build 38 for Android replacement and extension 2.18 for browser refresh. The reader and parser match the original build 36 assets.

## 17 December 2026 · v1.0.10 Profile and refresh policy

The [MSRIT examination system](https://msrit.edu/assets/examination/examination-system.pdf#page=10) lists BE minima of 40% CIE, 35% SEE and 40% overall. The participant chose the documented 40% CIE threshold. For a 50+50 assessment, the predictor uses 20 CIE, 17.5 scaled SEE and 40 combined. [BE regulations 2024–25](https://msrit.edu/storage/circular-alerts/regulations-be-barch-2024-25.pdf) sections 8 and 9 inform absolute-grade estimates and credit weighting. Actual relative grading and eligibility can differ. Title-based identification of CIE-only subjects is a heuristic. Preserve published scores and explicit denial.

Participant request · Make repeat sync unavailable for five minutes. Count from successful portal save for the current account, including across semester switches and reopens. A blocked gesture shows a short Toast without opening the browser. This is a local product decision, not a statement about server policy. Retain the sequential reader.

## 17 December 2026 · v1.0.11

Participant preference · Offer whole course credits from zero to four. This is a picker range, not an institutional maximum. Keep previously stored values and the cumulative passed-credit input. Replace hidden GPA records with blurred placeholders so assistive technologies cannot read hidden scores. Hide records on pause or when leaving Profile. Use the Profile target on a display copy of the course and retain the original stored threshold. Leave sync behavior unchanged.

## 18 December 2026 · Unreleased navigation changes

Participant request · Open date adjustments directly from a class and keep permanent edits for manual entries inside that editor. Course details and Credits & GPA now use one sliding page transition. Header controls use the same glass shader, rim and tint as the floating add control over a local background, since sampling the containing page would create a recursive draw.

Participant follow-up · Marks course details use the same dashboard slide and back navigation as attendance details in the same v1.0.12 build number.

Participant follow-up · Reset attendance and batch on sign-out and fresh account setup. Ordinary sync and same-account edits retain both preferences.

Settings uses the dashboard page transition, with separate Profile and Settings scroll positions.

Participant report · The updated v1.0.12 phone build works and was approved for main. Retire the local parallel sync experiment.

### Planner archive and widget feedback · 18 December 2026

Source review · Both Planner lists can share the swipe exit. The To-do widget uses a launcher-hosted RemoteViews collection, so it requests discrete checked, faded and collapsed states after the validated completion write. Hypothesis · Launchers may coalesce intermediate states. Verify timing separately on each launcher.

### Course targets, widget feedback and Planner springs

Source review · History previously discarded labeled earned credits. Keep them when present and withhold estimated CGPA for incomplete history. Actual portal label placement still needs verification. Widget collection refreshes now use a native checked state and one removal notification. Cold caches and failed writes still need authoritative data.

Device observation · A temporary app on the Galaxy A52s rendered the Planner with synthetic rows and invoked the button semantics at 120 Hz. Across two ten-action samples all tasks changed lists correctly. Android FrameMetrics reported 17 of 1,121 and 12 of 1,138 frames exceeding their deadlines. This measures Planner content with an in-memory callback. It excludes live storage, the launcher and physical swipe input.

### 1.0.14 in-place attendance and privacy update

Source review · Academics passed the configured threshold to each course but its subtitle chose a fixed benchmark by attendance band. Use the course threshold for both the count and the label. Older targets below 50% now resolve to 50%. Dashboard uses the page transition state to avoid exposing Profile while opening Credits & GPA.

### 1.0.14 semester sync integration

Prior phone observations from the experimental handoff · One sequential refresh took 32.919 s and one paired refresh took 26.714 s for the same 25 academic document reads. Network variability limits the comparison. The three-request trial failed on adjacent weeks for an unconfirmed reason and remains retired.

Source review · Adopt the two-request ceiling for attendance and CIE, schedule landing pages and adjacent weeks. Keep pacing, verification, cooldown and sequential Exam History. The bridge differs from the verified paired APK only by allowing the three pairing flags without profiling. Room batches course snapshots and reloads changed courses within the import transaction. The merged build has no new device timing evidence.

### In-app refresh · 19 December 2026

Source review · The portal opens a new private Gecko session for each sync. Automatic sign-in can cover the browser, but manual verification, Gecko dialogs, cancellation, failures and unresolved semesters require interaction. Use the existing activity with a translucent refresh subclass after a successful import. Share only stage and cancellation with Dashboard. Restore the same window for prompts and keep the ordinary first-sync activity. A missing local handle defaults to full UI.

Design reference · The supplied recording shows dots clustered at 1 s, then separating as the text sharpens and dims through 2.5 s. The implementation uses one canvas and soft concentric highlights. Actual frame pacing and vibration strength need physical device measurements.

Phone observation · On the Galaxy A52s (Android 14), the original nearly empty test host was reported as black. The revised test used a populated synthetic Dashboard. A physical input event reached Academics while the pill was visible, manual verification restored the same portal window and closing it returned to the course. The pill now sits below the header. Three two-second samples on Home during the steady fetching animation measured 111.7, 119.8 and 120.3 fps from intended vsync timestamps before the final check icon refinement. These are window frame callbacks, not display presentation guarantees or live portal measurements.

Final 1.0.15 phone check · With the 64 dp pill and revised confirmation icon, the same two-second steady Home measurement was 118.4 fps. The synthetic success result dismissed and the navigation and manual verification test passed again. No real account, live sync, TalkBack session or physical haptic strength assessment was used.

Installation · The Galaxy A52s accepted the signed in-place update from v1.0.14 (44) to v1.0.15 (45). Android confirmed the installed version. No live sync was started.

### 1.0.15 · Sequential semester refresh

Participant report · A refresh stopped with a connection error. The portal was then unreachable in another browser too. The cause is unconfirmed. There is no evidence establishing a specific server rule or recovery time.

Decision · Restore one academic document request at a time for normal sync, including attendance, CIE, schedule pages and adjacent weeks. Keep the existing pauses and stop on network failures or redirects even for optional sections. Only explicit profiling can select paired reads. Keep login, cooldown, Room batching and in-app refresh unchanged.

### 1.0.15 · Theme-aware sync pill

Participant feedback and phone observation · The original fixed dark glass looked gray over light cards. Follow the dashboard theme with black content on light glass and white content on dark glass. Keep the 20% extra tint in dark mode only.

Reference recording · Six dots change size as they move and cluster briefly during a label transition. The implementation approximates the motion using a three-second orbit and a one-second opposing wave. Synthetic phone captures show the cluster and subsequent expansion in both themes.

Participant follow-up · Leave one of the six positions empty and fade the tail into the gap. Phone captures showed the gap moving in both themes.

Light mode glow · Phone captures showed a broad halo in the first pass. The final black halo uses a radius of 2.2 times the dot radius and a 0.62 opacity multiplier. The white dark-mode glow and success icon remain unchanged.

### Predictive Back and Planner gestures · 19 December 2026

Source review · The 2026.09.00 BOM resolves Material3 1.4.0. The local AAR contains the sheet dialog's progress, cancellation and dismissal callbacks and size-dependent scale calculations. [AndroidX release notes](https://developer.android.com/jetpack/androidx/releases/compose-material3) document support on Android 14 and later. Keep all nine Material sheet call sites on the framework path. The library controls their scale and return motion.

Decision · Opt in at the application level. Keep page motion local to each destination. Retain parent and child compositions during preview and defer navigation until exit completes. Protect Profile during its reveal, including behind Credits & GPA. Archive selection consumes Back before navigation. Leave the portal Activity's sign-in cancellation, browser history and save guards intact.

Source review · The edit callback waited for the return spring. Completion depended on a coroutine scoped to a row that can disappear on navigation. Start Edit on release. Arm completion synchronously and use one guard for animation completion, disposal and lifecycle stop. Finish an accepted Room update and reminder/widget reconciliation during Activity teardown. Room sets a target derived from the captured item and skips identical writes. This does not guarantee persistence if the process is killed before the transaction commits.

Owner decision · For v1.0.16, both predictive Back edges move the detail page right. Source review confirmed Dashboard and account pages share PageMotion. No gesture tests requested or run on hardware.

### DdddOCR crop confidence threshold · 19 December 2026

Synthetic benchmark · Evaluated wrapper consensus policies on 1,200 deterministic synthetic 5-character images (600 dev / 600 held-out test across eight conditions including border frames, tight edges, crossing lines, low contrast, alpha transparency, rotation, and confusable glyphs) using the unmodified bundled `common_old.onnx` and `common_int8.onnx` models. Dropping the uncropped `full` view (`tight`-crop 2-model agreement at `>= 0.95`) increased wrong acceptances from 40 to 68 (precision `95.68%` to `93.39%`). Keeping 4-of-4 (`full` + `tight`) consensus and lowering `MIN_CROP_CONFIDENCE` from `0.95` to `0.90` increased exact solves from `885/1200` (`73.75%`) to `960/1200` (`80.00%`), reduced abstentions from `275` to `198`, and raised accepted precision on both splits (`95.13%` to `95.34%` dev; `96.25%` to `96.30%` held-out test; `95.68%` to `95.81%` overall; `0.85` matched `0.90`).

Offline emulator observation · On the user-supplied 112-file local PNG evaluation set run inside an isolated, temporary offline `Pixel_6` ARM64 emulator probe (no images viewed or retained, probe uninstalled and deleted afterward), `0.95` scored `96` exact / `1` wrong / `15` abstained (`98.97%` accepted precision) and `0.90` scored `99` exact / `1` wrong / `12` abstained (`99.00%` accepted precision). In comparison, RapidOCR 1.4.4 `ch_PP-OCRv4` on macOS reached at most `89/112` (`79.46%`) with `12` wrong without a confidence gate and `28–34/112` at `>= 0.95`. Both bundled DdddOCR files are inference-only quantized ONNX graphs (`onnx.quantize` / `torch-jit-export`) and were not fine-tuned.

Decision · Keep the bundled DdddOCR models and 4-of-4 (`full` + `tight`) dual-model/dual-view consensus unchanged, and promote `MIN_CROP_CONFIDENCE = 0.90` to `main`. Live portal confirmation remains pending.

### 1.0.17 · Browser fallback

Source review · The portal maps several HTTPS failures to the same security error. Offer the existing default-browser launcher from that error screen using only the fixed official HTTPS URL. Leave certificate checks enabled and keep browser cookies and credentials separate from in-app sync. No browser activity imports records into Room.

### Academic screen forecast entry

Decision · Move the existing Credits & GPA route to the top of Academics Marks. Use static blue glass styling for the entry and separate neutral cards for the attendance courses. Profile retains the published GPA records and their existing privacy controls.

Participant report · An open subject detail remained selected after switching away from Academics and returning. Source review found the tab switch cleared the selection only during an active Back transition. Clear academic detail selections whenever the user leaves Academics and retain the selected Courses or Marks section.

Participant preference · Place Credits & GPA immediately below the Marks chart and reduce its minimum height to 96 dp, with flexible text wrapping.

### 1.0.18 · Accessibility and Quick Tour

Source review · Home calendar cells exposed duplicate selection text. Academics chart scales exposed bare tick values, and marks estimate fields repeated a generic label. Use the calendar's selected state, expose the chart's named subject values, and label each estimate with its component. Keep the inline Show math control and the course-specific calculation rules.

Product decision · Offer the tour once per fresh onboarding journey, including sign-in after explicit sign-out. Only the fresh onboarding screen arms it. Wait for a successful import, the matching semester and resumed Home. Consume at presentation and keep Settings replay independent. Existing sessions and login edits start no journey.

Source review · Marks previously offered presets and a numeric field. The slider shares that target input. The three demonstrations use fictional course values in the regular screens. Planner uses a temporary row with no commit path. The dialog clips its scrim around measured screen coordinates and places a translucent monochrome card in the larger free space.

Design references · [Apple HIG Motion](https://developer.apple.com/design/human-interface-guidelines/motion) and [WWDC23 Animate with springs](https://developer.apple.com/videos/play/wwdc2023/10158/) informed the brief one-shot examples, static cues and low-bounce Planner return. Motion uses existing Compose APIs.

Device observation · The first dark card blended into black content on the Galaxy A52s. Reusing the dock’s NavigationGlass renderer, 30 dp corners and reflective rim with a 50% monochrome tint made the boundary visible while leaving underlying calendar dates softly visible. The preview row now suppresses the competing empty-agenda message.

### 1.0.18 · Tour navigation follow-up

Participant feedback · A temporary Skip-only pill was visible between steps. Planner should wait for Next after each cue, including after the single swipe example. The first Academics tab now reads Attendance.

Source review · The overlay now measures and places a guide only when its target is ready. The Academics overview shows a press on the example attendance or marks row, or the GPA entry, before opening the demo. Settings retains its scroll position across the two tools and uses the actual modal sheets with the guide above them. The widget preview remains timed when motion is enabled and touch exploration is off.

### 1.0.18 · Credits & GPA light theme

Participant report · Blue light extended below the card. Source review found an explicit 12 dp accent-colored shadow in both themes. Light mode now has zero external elevation on this card. The dark shadow, border and interior highlights remain unchanged.

### 1.0.19 local follow-ups · 20 December 2026

**Documentation review.** No independently documented approval was found for a verification-preserving automatic refresh on foreground entry. The initial follow-up therefore left sync student-initiated.

**Device observation.** On a Samsung SM-A528B running Android 14, 11 synthetic instrumentation tests passed across Quick Tour, Credits & GPA, Marks and Courses in a separate debug package without Internet permission. This run did not exercise live refresh or open GitHub.

**Owner decision.** The owner subsequently superseded the earlier restriction and requested foreground use of the existing Sync action in two daily windows beginning at midnight and noon IST. The existing verification and cooldown still apply. A successful manual sync satisfies the window. A separate per-account DataStore marker consumes the automatic attempt before dispatch, including failure or interruption. This change does not establish institutional approval.

**Offline and device evidence.** Five fake-clock tests with temporary DataStore files passed, including simultaneous opens and reopening after interruption. The SM-A528B accepted the signed local 1.0.19 update from `app/build/outputs/apk/release/app-release.apk` in place. Installed SHA-256 matched `8f71c516dc27ed65710588800551f75b7240907a718698d3af0e2785d6b0dace`. The archived verified build remains separate. No live foreground sync was exercised.

### Marks calculator preferences · 1.0.19 local update

**Decision.** A published T3 zero alone cannot establish whether the course uses T3. Automatic uses three tests when a supported course reports a positive T3 score, a positive maximum or a class average. Otherwise it uses two where applicable. This is a calculator default, not a conclusion about the course. Published zeros remain visible. Profile overrides apply only to supported methods. Lab totals still use their component maxima internally.

**Device observation.** The SM-A528B passed the isolated offline Marks test with synthetic courses. Best 2 of 3 persisted through an activity and database reopen, the published 0/30 remained visible, and the lab retained its 31/40 total without a Sum option.

### Per-course methods · local 1.0.19

**Decision and device observation.** A calculator method selected explicitly stays with the profile, semester and course until Reset restores the current Profile preference. The isolated SM-A528B test used two synthetic courses and verified independent selections after reopening, a changed Profile preference and resetting one course without losing the other selection.

**Participant report.** The owner reported that portal advisors permitted syncing despite an expired or invalid certificate. The certificate condition was not independently checked. The app still requires valid server authentication before sync.

### Source licensing · 1.0.20

**Owner decision.** Adopt PolyForm Strict 1.0.0 and grant students permission to build an APK from the unmodified source for their own noncommercial use. The [license](LICENSE.md) contains the official text and the [README](README.md#license) records the additional permission.

### 1.0.21 · Semester sync

**Participant report.** The owner estimated about 34 seconds for the earlier sequential sync. Early paired tests also included a login failure before academic reads started and a manual verification fallback. The cause of the failure was not established.

**Device observation.** On a Galaxy A52s, two runs with a 400 ms pause between groups and a four-second secondary delay took 24.678 s and 23.988 s. With a three-second delay the two runs took 23.916 s and 23.082 s. Both completed on the first attempt. Portal response times varied. These measurements come from the instrumented test builds and cannot predict performance for every student.

**Decision.** Keep the three-second delay, bounded paired reads, runtime warm-up and five-minute cooldown. Remove experimental timing and failure logs from the release. The browser still starts each sync with a fresh private session. Retain manual verification and stop on denial or connection failure.

### Local app updater · 1.0.22

**Device observation.** An isolated API 37 emulator using the new updater with a temporary older debug version detected, downloaded and verified the public v1.0.21 APK. Android resolved the installer intent. The final user confirmation was not exercised. A separate USB upgrade on the Galaxy A52s installed the signed local 1.0.22 APK with a matching checksum.
