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

Manual portal verification and user-initiated refresh remain part of the supported flow. The earlier WebView route remains stopped.

## Portal session reuse · experiment retired

The participant could reuse the original tab after 30 minutes in another app. After removing Gecko Session Lab 0.2.0 from Recents and choosing Restore saved tab, the portal required sign-in again. This fails the restart requirement. The standalone lab was removed. Retain manual verification for user-initiated sync. No reliable unattended refresh path has been demonstrated. [Test results](TESTING.md#portal-session-reuse--retired-experiment)

## First synthetic dataset

Create a fictional student with three course types. Give a theory course 33 present out of 37 equal-weight units, a lab conflicting reported and count-derived percentages with unknown slot weights, and a third course zero conducted classes. Include 55- and 110-minute slots. Provide published zero, pending and inapplicable assessments, different maxima, an absent class average and an explicit final. Import a second snapshot with one corrected attendance slot and a newly published mark. Replay it, simulate offline and inject a partial failure. Verify changes, freshness, persistence and privacy before adding visual polish.

Keep SGPA and CGPA outside this redesign. Defer library choices for these modules until their requirements and official rules are available.
