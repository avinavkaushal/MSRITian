# Home agenda implementation plan

> For agentic workers, use the executing-plans skill to implement this plan task by task. Check off each step after verification.

**Goal** — Make the next class easy to find on busy days while keeping deadlines and attendance within reach.

**Architecture** — Project Home from the existing Room-backed DashboardState, selected date, device clock and smart timetable. Keep scroll and expansion state local to Home. Reuse Planner, Academics and timetable actions.

**Tech stack** — Kotlin, Jetpack Compose, project Gradle wrapper, JVM and Compose instrumentation tests.

**Spec** — The approved B mockup is summarized below so this plan works without the temporary browser server. This document covers planning only.

## Approved experience

1. Keep the greeting, sync action and app styling. Never show Home as a title or in a tab transition. Keep the dock label. Sync progress remains visible while active.
2. One card contains the week strip, expandable month, slim event band and connected timeline. A seven-class day initially shows the previous, current and next classes. Scroll inside the timeline, use Back to now to recenter, or expand Full day and collapse with Show less.
3. Due soon has a separate heading and See all. Show unfinished deadlines independently of the calendar selection. Omit the section when empty.
4. Attendance has its own heading and one Overall row. A course below target adds an amber row with its name, actual percentage, target and relevant class time today. Remove the benchmark graphic and Classes today count.

## Global constraints

- Read FEASIBILITY.md, ROADMAP.md, TESTING.md and current changes before each phase. Home, calendar, tour and shared header work already exists in this checkout. Preserve concurrent edits.
- No new API, storage, sync scheduling, dependency or version changes. A clock highlight describes the saved schedule. Never imply a fresh portal confirmation.
- Preserve profile and semester boundaries, lab batch, edits, exceptions, source times, nulls and published zeroes. Use synthetic fixtures only.
- Keep the app’s Inter typography, 16 dp cards, semantic colours, chosen accent, glass dock, light/dark and reduced-motion support. Localize new copy in app/src/main/res/values/home_agenda.xml.
- Paths below use UI = app/src/main/java/dev/msritian/ui, JVM = app/src/test/java/dev/msritian/ui and Device = app/src/androidTest/java/dev/msritian/ui.
- For each task, run the named test first and confirm the expected failure, implement, rerun to green, then review the scoped diff. Keep each task independently reviewable. Do not stage unrelated changes.

## Review focus

| Risk | Expected behaviour | Task |
| --- | --- | --- |
| Clock ticks while reading later classes | Preserve the user's position | 1–2 |
| Nested gestures and large type | Reach every row and the outer page without clipping | 2 |
| Missing portal week or holiday exception | Avoid a false free day and preserve retained classes | 2 |
| Browsing another date or switching accounts | Deadlines and warnings stay scoped to today and the active profile | 3–4 |
| Rounded, missing or zero attendance | Match Academics and avoid misleading warnings | 4 |

## 1. Define the timeline focus

Create UI/HomeAgenda.kt and JVM/HomeAgendaTest.kt. Consume the resolved SmartDaySchedule from UI/HomeScreen.kt. Leave data/SmartTimetable.kt authoritative for active classes and statuses.

- [x] Write table tests for homeWindowStart(day: SmartDaySchedule, now: LocalDateTime): Int. Run the JVM command below. Confirm the missing helper or failing window assertions.
- [x] Anchor on the first ongoing class, otherwise the next class. Start one row earlier, clamped to 0 through max(0, size − 3). Before classes or on another selected date start at zero. After the final class today show the last three. Keep simultaneous classes in resolver order.
- [x] Test seven classes at 10:24 with Data Structures third. Expect Mathematics, Data Structures and Networks Lab. Cover zero through three rows, first and last class, exact boundaries, overlaps, breaks, cancelled or moved sessions and midnight.
- [ ] Reuse the dashboard clock and lifecycle refresh. Recenter on initial entry, date change or explicit return. Follow a changed focus only while still following now. Recompute from current time on resume without stealing a manually scrolled position. Rerun JVM tests.

## 2. Combine the calendar and timeline

Modify UI/HomeScreen.kt, create UI/HomeTimeline.kt and Device/HomeAgendaUiTest.kt. Reuse UI/SmartTimetableUi.kt actions and UI/PlannerScreen.kt event details. Keep shared Planner rows unchanged.

- [x] Add a failing seven-class test for one calendar, three initially visible classes, scrolling to the last, Back to now, Full day and Show less. Assert displayed bounds and visible text rather than the number of composed nodes.
- [x] Replace the separate TimetableCard shell with HomeTimeline inside CalendarScheduleCard. Keep the existing selectedDate, requested widget date, guarded Today jump, month pager and week swipes. Remove duplicate date controls. Preserve adjust, restore, paused/cancelled/moved details and Add extra even on empty dates.
- [x] Render college events in a separate tinted band with detail access. Deduplicate manual and portal holiday display by stable item identity. Keep all events reachable through an overflow action. Prioritize explicit exams with available time and location, including personal exams. Never infer exam week or suppress valid classes from an exam title.
- [x] Use a bounded LazyColumn with stable session keys and row snapping for long days. Measure three rows at normal type, targeting 68 dp each. Allow larger text and wrapping to increase height. Keep time ranges, connecting rail, muted past, accented ongoing marker with screen-reader state only, room when known and break text when end times permit. Never mark past classes as attended.
- [x] Leave calendar and events outside the inner list. Let unconsumed vertical movement pass to Home at either end. Show Back to now only when displaced on today. Full day renders all rows in the outer scroll, with one vertical scroll owner. Show less restores the focused window and keeps the card visible. Hide unnecessary controls for short days.
- [ ] Test touch flings in both directions, TalkBack scroll actions, interruptions, horizontal week paging, date/profile resets and reduced motion. Verify a known free day, unavailable data, holiday with retained class and an exam. Where coverage is unknown, say “No classes listed” and keep cached data visible. Rerun Device tests.

## 3. Add Due soon

Modify UI/HomeAgenda.kt, UI/HomeScreen.kt and UI/Dashboard.kt. Extend JVM/HomeAgendaTest.kt and Device/HomeAgendaUiTest.kt.

- [x] Pin the proposed default in failing tests for homeDeadlines(items: List<PlanItem>, today: LocalDate): List<PlanItem>. Show the next two incomplete DEADLINE items dated today or later, including untimed items. Leave overdue items in Planner. No arbitrary cutoff or course matching.
- [x] Use active-profile plans. Order by date, then known minute before untimed, then stable ID. Exclude invalid dates, completed items, study, reminders, exams and holidays. Avoid duplicate presentation of a portal deadline in the event band and preview.
- [x] Render the heading, See all and compact title/date rows after the schedule. Open Planner agenda via existing navigation. Keep editing and completion in Planner. Verify completion removes a row on return, zero hides the section, another calendar date leaves the preview unchanged and a profile switch clears old content. Rerun both suites.

## 4. Show the actual attendance warning

Modify UI/HomeScreen.kt and UI/HomeAgenda.kt. Reuse UI/AcademicsScreen.kt filtering and existing course percentage formatting. Extend both test files.

- [x] Write a failing fixture with overall 87.4%, Data Structures 72.5%, target 75% and a 10:00 class. Assert separate Attendance heading, Overall 87.4%, divider, Data Structures with right-aligned 72.5%, and “Below 75% target · Today at 10:00”. Assert the warning remains even when overall is healthy.
- [x] Keep computeOverallAttendanceSummary(state.courses, today) for Overall. Use partitionAttendance(today).throughTodayCourse and Course.isBelowHomeTarget(target) for each course. Use shownPercent for the subject itself. Compare before rounding, match Academics precision and handle near-threshold rounding without claiming equality is below target.
- [x] Match by course ID against todaySmartDay.activeClasses. Prefer ongoing, then next, and omit the time when no relevant session remains. Exclude cancelled, paused and other-batch sessions. Browsing another date must never change today's warning.
- [x] Revised overflow rule. Use the Profile target. Show up to three subjects in ascending order of actual attendance, with stable ID ties. Open the Academics “Below target X%” filter for the remaining subjects.
- [x] Test user-selected targets, exact equality, 0%, null/non-finite values, unavailable overall, future records, multiple warnings and changed attendance after sync. Missing values show an unavailable state. Use semantic warning colour plus text and a unified spoken description. Rerun both suites.

## 5. Integrate header and verify the complete flow

Modify UI/Dashboard.kt, UI/GlassHeader.kt, UI/HomeSkeleton.kt and UI/QuickTour.kt where needed. Extend Device/HomeAgendaUiTest.kt.

- [ ] Write failing assertions for scrolled idle Home, active sync, completion and failure. Omit the Home title, pane title and idle pill at all scroll positions and during transitions. Preserve sync action, status, locked/error messaging, semester context and other tabs.
- [ ] Match skeleton geometry and tour anchors to the new order. Recheck default Home retention and invisible tab semantics. Avoid rebuilding the full timeline on each minute tick.
- [ ] Run the wrapper commands below and existing calendar, header, Planner, Academics, timetable, widget-date and tour regressions in TESTING.md. Check narrow screens, large text, RTL, TalkBack, light/dark, alternate accent, reduced motion, offline reopening and returning from Planner.
- [ ] Compare synthetic busy-day scrolling and tab return performance with the current baseline. Record commands, tested environments, observations, skipped checks and blockers in TESTING.md. Update FEASIBILITY.md with confirmed decisions and evidence. Document APK paths before any distribution.

## Verification commands

Run from the repository root. Use a disposable emulator with synthetic data for connected tests.

```sh
./gradlew --offline :app:testDebugUnitTest --tests 'dev.msritian.ui.HomeAgendaTest'
./gradlew --offline :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.msritian.ui.HomeAgendaUiTest
./gradlew --offline --max-workers=2 :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleDebugAndroidTest
```

Expected result after implementation is passing host tests, successful builds and passing targeted instrumentation. No implementation or device result is claimed by this plan.
