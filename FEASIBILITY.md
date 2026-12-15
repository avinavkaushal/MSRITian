# MSRITian feasibility decision · 13 December 2026

**Firefox semester import passed by participant report.** The participant confirmed all ten courses saved correctly on the Galaxy A52s with app 0.4.3-pilot and temporary extension 0.4. No private records were independently inspected. Repeat live refresh, other semesters and persistent installation remain unverified.

**Earlier embedded pilot stopped at HTTP 403.** The project owner reported confirmation for personal read-only use, then tested the embedded pilot on the Galaxy A52s. The participant reported that the portal rejected third-party app access and directed them to Safari or Chrome. The message was reported by the participant and was not independently inspected. The app stops at access denial. The test established no authenticated course import. Version 0.3.1 uses the external browser for viewing and synthetic pages for sync demonstrations.

## Evidence and scope

### Better University review · 13 December 2026

The participant reported that MSRIT Social was failing. The [public API documentation](https://api.university.nawaablabs.com/api/docs) describes a push-only desktop session for existing accounts after a first successful scrape. It documents no third-party read or refresh operation for academic records. The [client repository](https://github.com/Nawaab-Labs/university-social-apps) describes foreground retrieval on a desktop using installed Chrome, with a separate optional upload. The repository lists mobile clients as future work. Its [license](https://github.com/Nawaab-Labs/university-social-apps/blob/main/LICENSE) excludes distribution and derivative works from the grant.

The public documentation and [feature switches](https://api.university.nawaablabs.com/api/feature-flags) responded during review. Enabled job processing and outage handling suggest queued retrieval, but establish neither mobile behavior nor service health. No account, portal login or authenticated request was tested. Keep live integration disabled. Reconsider if a supported student-authorized read and refresh interface becomes available.

| Question | Evidence | Consequence |
| --- | --- | --- |
| Who can view the records? | The [public portal](https://parents.msrit.edu/newparents/) identifies RIT students and their parents as its audience. The [institute’s proctorial system page](https://msrit.edu/student-life/proctorial-system) describes account-based attendance and CIE viewing via Contineo. | A student can test their own normal browser session. No institutional endorsement of MSRITian is established. |
| What can be seen before login? | The public page shows a USN field, password/date selectors, and a five-character security-code prompt. The brief identifies DOB as the password and describes a second challenge after sign-in. | The second screen, accepted inputs and challenge frequency have not been independently observed. |
| What is the attendance threshold? | The [login notice](https://parents.msrit.edu/newparents/) gives 85% for CIEs and SEE. The [institute](https://msrit.edu/student-life/proctorial-system) describes attendance per subject. | Start the prototype at 85%. Store the applicable threshold per course. The college’s published eligibility result remains authoritative. |
| Is there an integration policy? | Reviewed the login page including its Terms of Service and Privacy Policy links, institute SIS and IT information, and [Contineo’s public product information](https://contineo.in/). The rendered footer links led back to the login page. Targeted public searches for API, export and third-party integration yielded no applicable terms or developer contract. | The absence of published guidance leaves permission unresolved. Private integrations or policies may exist. |
| Can Android display the portal? | The proof of concept opens the fixed HTTPS address in the phone’s default browser. Android also provides a separate [WebView facility](https://developer.android.com/develop/ui/views/layout/webapps/webview). | Browser testing is possible without exposing the page to MSRITian. Embedded WebView permission, CAPTCHA compatibility, storage behavior and secondary verification remain open. |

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

## Firefox companion feasibility · 13 December 2026

The participant chose Firefox for personal use and reported that the signed-in portal showed academic data. USB checks confirmed Firefox 162.0 on the Galaxy A52s. No protected page or academic record was inspected. Normal viewing does not establish permission for multi-course retrieval. The experimental extension targets only the local fixture. Stop on browser rejection. No live connector enabled.

Galaxy A52s with Firefox 162.0 passed the synthetic extension handoff. The extension supplied a share button on the localhost page, and the debug receiver recognized the exact fictional payload. This establishes transport with user action only. Persistent installation, permission for academic retrieval, multi-page extraction and live record validation remain unverified.

Version 0.3.2 · Firefox on the Galaxy delivered a recognized three-course fictional revision to the preview. The dashboard showed the expected marks after cold launch. The debug receiver compares the summary against two exact projections of bundled data and saves the matching bundled semester after confirmation. This experiment does not demonstrate extraction of previously unknown records or cross-page access.

Version 0.3.3 · Firefox 162 on the Galaxy fetched all six linked local detail pages and shared the values on demand. A fractional 28.5/30 supplied only by the local server persisted in the Firefox demo profile after cold launch. This verifies multi-page transfer for the controlled layout. The extension has no portal permissions. The real layout, authorization for automatic retrieval, and permanent extension installation remain unverified.

## Firefox live layout pilot · 13 December 2026

The participant reports that the operator permits reading their own signed-in academic pages and opening linked course pages from Firefox. This is a participant report, not independently reviewed written terms. The earlier WebView rejection still stands. Scope is manual portal sign-in, user-initiated read-only access on that account, no automated credential submission or verification. Stop on access denial, expiry or rate limiting. The temporary layout checker runs on parents.msrit.edu, classifies table cells locally after a tap, and has no network or persistence code. The layout checker alone did not demonstrate live import.

## One-course pilot · 13 December 2026

The participant supplied tokenized layout panels only. The attendance example has separate present and absent tables with a date, time and status per row. The dashboard example has six columns with links in the attendance and CIE positions. The marks example has assessment columns, final CIE, attendance and an additional text column. The layouts alone do not establish link behavior, page completeness, pagination, date or time conventions, assessment names or how every course is graded.

The participant authorized a one-course Firefox test. The temporary extension limits reads to the signed-in user's selected dashboard links on the same HTTPS origin. The student manually signs in, initiates the read, chooses the share target and confirms the local preview. No retries, embedded login, credentials or session transfer. The optional semester suggestion is based on the participant's academic calendar. It is an estimate and may be wrong for lateral entry, a repeated semester or an unusual academic calendar.

## Semester pilot · 13 December 2026

The participant approved testing a semester update on the A52s. The extension offers one explicit read of all recognized dashboard rows, with single-course reads still available. It suppresses the bulk option for skipped rows in a recognized table, duplicate course codes or more than 24 courses. A participant count check is needed because an unrecognized table or a paginated dashboard could omit courses. Canceled reads, access denial and layout failures do not produce a share. Batch validation and saving are transactional. Existing courses not included in a share are preserved.

Participant report for extension 0.2 · All ten courses reached the transfer stage, where a generic error prevented sharing. The cause was not independently observed. Large spread calls during Base64 encoding were a possible cause, so the 0.3 build uses native byte encoding or a byte-at-a-time fallback.

The operator-approved live trial with extension 0.4 reached Android. The participant reported the receiver's future-slot diagnostic. Successful decryption rules out transfer truncation for this attempt. Device and host calendars both reported 13 December 2026. The cause of the future date was not observed. Require date review and preserve the reported percentage independently from counts. A future slot cannot establish attendance or absence today.

## App-initiated Firefox pilot

The owner chose an encrypted phone-local transfer and saved USN/DOB autofill, with manual CAPTCHA and secondary verification in Firefox. This revises the original no-storage instruction only for these two login fields and the local pairing material. The official site still receives login submissions only through manual user action. The temporary encrypted loopback connection is distinct from the official HTTPS portal. The Android release build does not use this experimental service.

## Login consistency · 0.5.1

Participant report · USN and the three DOB selections looked identical, but 0.5.0 autofill was rejected while manual entry worked on the refreshed page. A synthetic form reproduced a possible mismatch when the username event resets a date selector. This is a hypothesis about the portal, not a verified explanation. The revised extension sends username notifications first and verifies the visible selections. No scripted submit or retry.

0.5.1 result · The participant reached the native review handoff after private authentication. This establishes direct delivery on the tested Galaxy without the manual share sheet. Whether the semester, course roster, future-date preference or repository validation triggered the review is unknown. Automatic background save remains unverified.

## Automatic return · Firefox companion 0.5.2

The Galaxy A52s participant reported an automatic return to MSRITian after the extension update. The extension requests closure of only the initiating sync tab after the paired app confirms a save or receipt for review. Returning to the app does not establish that the user has approved any outstanding review or that the portal session was logged out. Other Android browser task configurations remain unverified.

## GeckoView lab · 13 December 2026

[Mozilla documentation](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/consumer/web-extensions.html) describes built-in extensions and native messaging. On the Pixel 6 API 37 emulator, GeckoView 162 rendered a local fictional table. The first native message failed with an invalid marks property. Encoding the mixed array as JSON text preserved zero, null and 28.5 in the exact payload checked by Kotlin on two cold launches. No separate browser setup or pairing was used.

Keep this a standalone lab. The ARM64 debug APK is about 206 MiB. GeckoView required compile SDK 37.2 and the lab uses Kotlin 2.4.21. AGP 9.3.2 warns about its tested SDK range. Portal acceptance remains a hypothesis. Require explicit operator confirmation for embedded access before live testing. Preserve the Firefox pilot.

Physical device observation · Galaxy A52s (SM-A528B) cold launch displayed the fictional semester and native PASS for 0, pending and 28.5. No live portal access.

## GeckoView public status · 14 December 2026

The owner requested one public status check, revising the synthetic-only scope for this observation. A temporary separate Gecko Lab build on Galaxy A52s reported local HTTP 403 for a controlled denial and HTTP 200 for one default GeckoSession navigation to https://parents.msrit.edu/newparents/. The built-in extension cancelled main-frame loading at response headers. No response body inspection, login, or academic retrieval. HTTP 200 alone cannot exclude a denial page. Embedded integration permission remains unresolved. Keep Firefox unchanged.

## GeckoView private rendering test · 14 December 2026

The owner requested a separate temporary private GeckoView browser test APK to verify public rendering and manual sign-in on the Galaxy A52s, with no authorization for embedded integration or academic retrieval. Built and linted `/private/tmp/msrit-geckoprivate/build/outputs/apk/debug/geckoprivate-debug.apk` (`dev.msritian.geckoprivate`) offline using `geckolab` Gradle config and the project wrapper, with `usePrivateMode(true)`, `FLAG_SECURE`, default browser identity, fixed `https://parents.msrit.edu/newparents/` scoping (`HTTPS_ONLY`), no extensions, no scripting or content inspection, no logging, no autofill, and no retries.

Device observation · Blocked at deployment: `adb devices -l` and USB device enumeration showed no attached Galaxy A52s during this session, so installation, launch, public rendering, and owner-confirmed manual sign-in remain unverified on-device. Preserve existing apps and Firefox unchanged.

14 December follow-up · ADB reconnected to the Galaxy A52s. Installation of Gecko Private Test on the primary profile succeeded. Android reported a successful cold launch and the process remained alive after three seconds. Page rendering and manual sign-in await owner confirmation. No screen or session data inspected.

## Private prompt crash · 14 December 2026

Participant reported a crash when selecting any date dropdown. Galaxy A52s crash frames showed BasePrompt.dismiss from the choice dialog dismissal listener after selection. The old helper evaluated the response before checking its completion guard. The revised handlers check GeckoView prompt completion before confirming or dismissing. A separate local synthetic select on the Galaxy passed three choices and cancellation. Live date selection and authentication still need participant confirmation.

## GeckoView integration phase 1 · 14 December 2026

Participant report · The owner subsequently confirmed portal rendering, manual authentication and dashboard access in the private browser prototype. No authenticated content was inspected independently. Operator permission for embedded academic retrieval remains unresolved.

Decision · Combine private browsing and bundled native messaging in a separate lab using only a fictional loopback page. Keep the existing Firefox and GeckoView prototypes available. A successful test establishes private messaging compatibility only. Live retrieval and dashboard integration remain outside this phase.

Review observation · On the Pixel 6 API 37 emulator, the initial private bridge passed the expected fixture and rejected a changed numeric mark. A separate build with invalid text in the pending cell also displayed PASS. Running the content script separately reproduced the cause. JavaScript converted invalid text to NaN and JSON serialized that value as null. Require a malformed-cell rejection test alongside the valid blank.

Emulator observation · With extension 1.1, only blank text represents pending. The Pixel 6 API 37 ARM64 emulator rejected both modified fixtures and passed the original on two cold launches. The private session and content script exchanged the expected fictional marks. Physical confirmation of the combined lab remains pending. No live retrieval was attempted.

Physical observation · 14 December 2026. The standalone private bridge with extension 1.1 passed on the Galaxy A52s (SM-A528B, Android 14). Android reported two cold launches and the native status confirmed zero, pending and 28.5 each time. This completes the synthetic Phase 1 check. Operator permission for embedded academic retrieval remains unresolved.

## GeckoView integration phase 2 · 14 December 2026

Participant report · The owner confirmed that the operator approved user-initiated, read-only retrieval of their own academic records in embedded GeckoView after manual sign-in, including semester retrieval. This supersedes the earlier unresolved permission status for this workflow. Written terms were not independently reviewed.

Decision · Implement the one-course flow in a standalone private GeckoView lab. The participant signs in and completes verification manually, selects a course, reviews the native preview and decides whether to save. Restrict reads to the official dashboard and its linked academic pages. Stop on denial, expiry or rate limiting. Preserve the Firefox pilot and the existing app database. Verify one live course before expanding to semester retrieval.

Phase 2 emulator observation · Initial course transfer failed with mixed slot and assessment arrays. With extension 2.1 serializing the payload as JSON text, the first synthetic review, explicit save and offline reopening passed on Pixel 6 API 37. Subsequent sessions in the same test process failed before review with a local fixture error. Hold live testing pending a repeated-session fix.

Phase 2 follow-up · The synthetic server now accepts idle connections separately, and each course read uses one validated extension port. With bundled extension 2.2, all three instrumentation tests passed together on Pixel 6 API 37, including repeated sessions and offline reopening. The simulated denial test confirmed a dashboard and attendance request with no subsequent marks request. These changes were tested together, so the original failure cannot be attributed to a single cause.

Physical observation · The standalone Gecko Course Lab debug APK installed on the Galaxy A52s primary profile. Android reported a successful cold launch into the default saved-records flow. The owner must still confirm manual authentication, preview accuracy, save and offline reopening for one real course. No live screen or records were inspected.

## GeckoView integration phase 2 · semester checkpoint · 14 December 2026

Participant report · The owner reported that the live one-course test worked perfectly on the installed lab and requested full-semester import. The individual steps and private values were not independently observed. This satisfies the one-course checkpoint.

Decision · Extend the same standalone lab and keep the one-course option. A semester read must match the entire detected roster. A refresh can add courses to an earlier one-course save, but it must not silently drop an existing course. Review all courses and any excluded future dates before one transactional save. Keep the main MSRITian database and Firefox pilot separate.

Emulator observation · The Pixel 6 API 37 ARM64 emulator passed all six course lab instrumentation tests with bundled extension 2.4. The fictional three-course batch expanded a one-course save, supported cancellation and explicit review, preserved unchanged data on replay, accepted a correction and reopened offline. A duplicate roster now reports an error before a read begins. An incomplete refresh or late access denial left prior data intact. Real semester coverage remains unverified.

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

Owner request · Enter USN and DOB in the app, fill those two fields in the private portal, complete CAPTCHA and secondary verification manually, then import the semester automatically. Pulling down starts a new foreground sync. No background authentication, challenge capture or form submission.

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
