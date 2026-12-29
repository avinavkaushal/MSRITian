# Roadmap

## Open work

- Accent colours have targeted API 37 coverage. Check the Android 11 fallback, spoken TalkBack, physical haptics and reboot persistence when the corresponding environments are available.

- Check widget sizing across launcher layouts and compare grade estimates against the applicable grading scheme.
- Before planning an iPhone client, verify WebKit compatibility and compare parser output with synthetic records. iOS remains untested.

## Historical milestones

These are the original phase goals and exit criteria. See the [changelog](CHANGELOG.md) for shipped changes, [testing notes](TESTING.md) for observed results and [decision log](FEASIBILITY.md) for retired experiments.

| Phase | Deliverable | Exit evidence |
| --- | --- | --- |
| 0 · feasibility, completed | Public-source review, permission decision, separate session-check APK, private phone worksheet | Record the browser/device results that can be obtained. Review outstanding operator questions and present decision to the student. |
| 1 · offline foundation, implemented | Kotlin/Compose shell, Room schema, DataStore; synthetic fixtures and manual entry through a shared validation path | Cold and offline launch read the last snapshot. Duplicate imports are idempotent. Missing values and records for separate profiles stay distinct. |
| Before Phase 2 · synthetic sync implemented | Model connect, refresh, reconnect and failure using fictional pages. | Offline fixture tests passed. |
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

## Phase 9 · Smart timetable

Implemented locally on 16 December 2026. Home and Planner Week share dated changes and holiday pauses. Home shows classes for the selected date. Phone verification remains open.

### 2026-12-16 — UI revision
Academic alerts now live in Profile settings. The Academics History tab was removed. Completed tasks go directly to Archive and restore to Agenda. The participant confirmed sync and event visibility. College events now appear on Home and in Week.

## Phase 10 · Academic history and alerts

Implemented locally on 16 December 2026. The app records successful syncs and changes locally. Academic alerts are optional per account. Android runtime checks remain open.

## Phase 11 · Credits, explicit eligibility, SGPA and CGPA

Implemented locally on 16 December 2026. Added the `dev.msritian.credits` package and additive hooks in `MarksScreen` and `CourseDetailScreen` for explicit examination eligibility, course credits, published vs student-entered SGPA/CGPA scenarios, and account- and semester-isolated local storage without invented grading rules, inferred eligibility, or inferred grade points. Emulator, physical-device, and live portal checks remain open.

## Phase 12 · Semester history, Home widget, encrypted backup/restore and PDF export

Implemented locally on 16 December 2026. See [Architecture](ARCHITECTURE.md) for component boundaries and [Security](SECURITY.md) for widget privacy, restore validation and export controls.
