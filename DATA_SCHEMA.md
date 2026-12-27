# Local data schema

[Room schema v5](app/schemas/dev.msritian.data.AcademicDatabase/5.json) lists the current tables, columns, keys and indexes. Earlier exports document migration history. The sections below describe how local storage evolved, including data stored outside Room.

## Offline resource documents

These files and preferences are device-local, independent of portal accounts, Room and the academic export and restore format. The library is shared by accounts on this installation. Removing an app copy does not delete a source PDF or a copy exported through Android’s document picker.

- `files/syllabus/` holds catalogue PDFs and `pyq-<UUID>.pdf` files. Only a selected document gets a read grant for sharing.
- `files/question-papers/` holds version 1 binary metadata for each PYQ, containing its SHA-256 digest, course code and title, semester, exam year and type. Imports stage both files before publishing. Identical bytes reopen the existing record. Interrupted stages and metadata without a PDF are cleaned on catalogue access.
- The `syllabus` preferences hold reading offsets (zero-based) and syllabus selection. The `resource_library` preferences hold titles, subtitles, favourite flags, bookmark page sets and recent reading order with one-based pages. The ten most recent documents are retained. Removing history preserves favourites and bookmarks.

## Original design proposal

This table describes the planned domain model. Use the linked Room export to check which fields are persisted in the database.

| Entity | Identity and fields |
| --- | --- |
| StudentProfile | Local profile ID, display name, semester, nullable section and optional USN |
| Course | Profile + academic term + course code; name, semester, type and optional credits |
| AttendanceSummary | Course ID, nullable present/absent/conducted counts, separately reported percentage, requirement, counting convention, source update date/time with precision, local import instant |
| AttendanceRecord | Course + stable source slot ID when available; otherwise course/date/start/end for unambiguous slots, present/absent/unknown status, nullable verified weight |
| Assessment | Course + stable component ID, category, label, obtained, maximum, published average when provided, publication/applicability state |
| CourseResult | Course ID, nullable final CIE, course-specific maximum and source-reported eligibility |
| SyncHistory | Local attempt ID, timestamp, source, status, changed-record count and non-sensitive reason code |
| Revision / change event | Source, entity identity, previous/new revision, event type and delivery status; unique event per revision transition |

Never deduplicate solely by a shared label across courses. A correction updates one logical slot while preserving its revision. Ambiguous identities require user review. A missing field in a partial import must not erase a known value. Zero is a valid published score. Keep pending, unavailable and inapplicable as separate states. Flag future-dated slots for review before counting. Export Room schemas and use explicit tested migrations once persistence exists.

The retired Firefox pilot omitted future entries after confirmation. The integrated reader retains future slots as described below. Existing saved history cannot be erased by an incomplete update.

## Embedded accounts in 0.8

The Room schema stays at version 1. Embedded imports use `portal-<account token>-<semester>` for the profile and derive every course and child key from that profile. The account token is the first 128 bits of a device-keyed HMAC over the normalized USN. This lets the same account reuse its records without adding the USN or DOB to Room. Older `portal-<semester>` profiles remain available independently. A missing name label on a subsequent import preserves the previously saved display name for that account and semester. Forgetting a login leaves academic records intact.

## Home and weekly timetable in 0.10.0

[Room schema v2](app/schemas/dev.msritian.data.AcademicDatabase/2.json) adds `timetable_entries` with a stable entry ID, profile and course references, weekday, local start and end minutes, and optional room. The migration leaves academic tables intact. Both the app and standalone course lab register the migration. Entries belong to one account and semester. They repeat weekly and carry no attendance status. Adjacent classes are allowed, overlapping classes are rejected.

Home pools present and conducted counts for compatible courses and shows the coverage. Courses with missing data or conflicting counts do not contribute to that percentage. Below-target counts use each course's own percentage and threshold. The pooled value cannot determine exam eligibility.

## Integrated portal attendance in 0.11.0

Room stays at v2. The integrated portal import keeps future-dated slots with their original dates, times and statuses. The stored counts cover the full portal record. For a complete session history the UI derives counts through the local calendar date, with later sessions shown separately. A date crossing needs no database write. A corrected status replaces the matching session on refresh. Semester matching uses only the configured account. The older Firefox and lab preview rules are independent.

## Room version 3 · Personal planner

The 2 → 3 migration adds `planner_items` without altering academic or timetable rows. Its key is the pair `profileId, id` with cascade deletion from the owning semester profile. Each entry contains a kind, title, ISO local date, optional minute of day (0–1439), optional course ID and completion flag. The repository validates that a linked course belongs to that profile. An unlinked entry is allowed. Sync does not replace these rows. The original 1 → 2 migration remains registered for older installs.

## Room version 5 · Repeated attendance units

The attendance key now includes a zero-based occurrence within each course, date and minute range. Migration 4 → 5 copies every old slot with occurrence zero. A read numbers Present rows before Absent rows for deterministic replay. Occurrence does not imply real period order. Both minutes set to -1 indicate a dated unit without a usable interval. The inferredTime flag identifies estimates from recurring weeks. Never display these units as midnight or derive their weight from duration.

Courses carry countsVerified when both section counts match the parsed rows, attendanceIssue for incomplete detail and marksStale for unavailable CIE detail. Incomplete refreshes may pair a new portal percentage with previous dated history. Suppress automatic calculations for these rows. The backup payload is now version 3. Versions 1 and 2 default to occurrence zero and no quality flags. The encrypted envelope format is unchanged.

## Room version 4 · Portal timetable and Calendar of Events

[Room schema v4](app/schemas/dev.msritian.data.AcademicDatabase/4.json) (`MIGRATION_3_4`, with v1 → v4 and v2 → v4 paths registered across the app and standalone course lab) extends profiles and schedules while keeping all existing manual and academic rows intact:

- `profiles` adds nullable `branch` alongside nullable `section` for verified account/semester metadata.
- `timetable_entries` adds `source` (`MANUAL` or `PORTAL`, defaulting to `MANUAL` on migration), nullable ISO `date` (`YYYY-MM-DD`, required for dated `PORTAL` entries so imported weeks do not repeat indefinitely and `null` for recurring `MANUAL` entries), and nullable `batch`.
- `planner_items` adds `source` (`MANUAL` or `PORTAL`, defaulting to `MANUAL` on migration), nullable `endMinute`, and nullable `location`.
- `portal_sync_status` (keyed by `profileId` with cascade delete from `profiles`) stores `timetableStatus`, `timetableSyncedAt`, `timetableScopeStart`, `timetableScopeEnd`, `eventsStatus`, `eventsSyncedAt`, `eventsStartDate`, and `eventsEndDate`.

`PORTAL` timetable slots and `PORTAL` planner events reject manual edits and deletions (`planner_items.completed` remains toggleable locally). Timetable imports replace only synced week ranges while preserving out-of-scope cached weeks and distinct parallel batches; complete COE imports replace stale `PORTAL` events while preserving completion flags; partial COE imports with parsed events upsert valid events without deleting existing `PORTAL` plans; explicit semester, branch, section, or room conflicts abort before changing Room.

## Credits, eligibility, and GPA storage · Phase 11

Phase 11 keeps credit, explicit eligibility, and GPA state outside Room in `noBackupFilesDir/phase11-credits-v1-<dbhash>.json` via `CreditsGpaStore` (`CreditsGpaJsonCodec`). Records are partitioned by `resolveCreditAccountKey(profileId)` (`acct-<32hex>` across scoped semesters of one portal account; `isolated-<profileId>` for legacy `portal-<sem>`, `demo`, and manual profiles) and further keyed by `profileId` and normalized `courseCode`. `publishedCourses` and `publishedSemesters` store explicitly published metadata separately from `semesterInputs` (student scenarios), `semesterSummaries`, `priorSemesters`, and `scaleMax`, preserving `0.0` distinct from `null` and never inferring eligibility or numeric grades.

## Encrypted backup payload and semester history · Phase 12

- **Semester history**: `SemesterHistorySummary` reads scoped non-demo portal profiles (`!demo && isPortal && portalAccountId == accountId`) directly from Room (`AcademicDatabase` stays at schema v4), ordering newest-first and counting only non-completed personal plans (`source != EntrySource.PORTAL`).
- **Home widget preference**: `HomeWidgetPrefs` stores opt-in visibility (`home_widget_details_enabled_<accountId>`) in DataStore, defaulting to `false` and cleared on sign-out or account replacement.
- **Encrypted local backup schema (`msritian-local-backup` v1)**: Outer JSON envelope carries KDF metadata (`PBKDF2WithHmacSHA256`, `120,000` default iterations, 16-byte salt), AES-256-GCM parameters (12-byte IV, AAD binding envelope metadata), and the gzip-compressed inner JSON payload (`schemaVersion = 2, with v1 read support`). Inner payload includes bounded `exportedAt`, optional `activeSemester`, salted `usnVerifier` (`PBKDF2WithHmacSHA256` over normalized USN, `10,000` iterations), and up to 12 scoped portal semesters (`profile`, `courses` with assessments and attendance slots, `timetable`, `plans`, and `portalSyncStatus`), excluding raw USN, DOB, Keystore material, cookies, and session tokens. Restores validate all semesters and duplicate IDs before executing a single non-destructive Room transaction.

## Local backup coverage

The encrypted envelope stays at version 1. Payload version 2 adds semester changes and account credits. A v1 restore leaves both stores alone. Only semesters for the signed-in account are eligible.

| Source | Included | Left on the device |
| --- | --- | --- |
| Room | Semester profiles, courses, marks and maxima, attendance slots, source dates and save times, weekly and dated timetable entries, planner items, portal section sync status | Demo, legacy and other accounts, change history and notification records |
| Dashboard DataStore | Active semester hint and dated changes including cancellations, moves, holiday exceptions and extra classes | Login state, sync throttles, foreground attempts, onboarding, appearance, reminder choices and schedules |
| GPA file | Credit and grade inputs, target marks, manual grades, scale, prior terms, semester summaries, published metadata and exam history | Other accounts |
| Preferences and caches | None | Attendance target, lab batch, marks display method, widget state, theme cache, update preferences, downloaded APKs and temporary files |
| Login and browser | Salted account verifier for matching the same USN | Login fields, verification values, browser sessions, cookies and Keystore keys |
| User files | None | Existing exports and PDFs stay wherever the user saved them |

Restores map semester numbers and course codes to the destination account, rebuild portal entry IDs and match equivalent timetable rows. Local timetable entries win overlaps for manual entries. A change without a matching source after a conflict is skipped. Local changes win by ID or original class and date. Existing plan IDs win. Newer course snapshots can correct existing data, with safeguards for published results. The active selection stays if valid. Local GPA fields take precedence, prior terms merge by ID and the newest exam history wins.

All sections validate before writes. Room commits first, then DataStore and the GPA file each commit independently. A crash can leave partial results. Re-selecting the same encrypted file safely repeats the merge. No plaintext recovery file or passphrase is saved. A backup reads the stores sequentially, so finish editing before export.
