# Changes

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
