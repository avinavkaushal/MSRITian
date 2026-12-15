# Proposed local schema

Phase 1 exports [Room schema v1](app/schemas/dev.msritian.data.AcademicDatabase/1.json). `profiles` contains local display names and term metadata. `courses` keys records by profile and normalised course code and holds nullable attendance summaries and final CIE fields. `assessments` uses course plus stable component key. `attendance_slots` uses course, date and time range. Phase 1 stores date/time slots for the demo. The manual editor supports summaries and assessments. Foreign keys constrain records to their parents and enable cascading removal in later phases.

The table documents the larger planned schema. Revisions, synchronisation history, credit metadata, verified weights and official eligibility are later fields. Keep demo data separate from personal profiles.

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

For a Firefox semester import, the portal-reported percentage is authoritative. Present, absent and conducted values count dated entries through the local calendar day. They do not estimate weighting. The import preview lists future-dated entries separately and requires explicit consent to omit them. If there are no completed entries, the three counts are null. Excluded entries are not stored and can return in a later read after their dates. Existing saved history cannot be erased by an incomplete update.

## Embedded accounts in 0.8

The Room schema stays at version 1. Embedded imports use `portal-<account token>-<semester>` for the profile and derive every course and child key from that profile. The account token is the first 128 bits of a device-keyed HMAC over the normalized USN. This lets the same account reuse its records without adding the USN or DOB to Room. Older `portal-<semester>` profiles remain available independently. A missing name label on a subsequent import preserves the previously saved display name for that account and semester. Forgetting a login leaves academic records intact.

## Home and weekly timetable in 0.10.0

[Room schema v2](app/schemas/dev.msritian.data.AcademicDatabase/2.json) adds `timetable_entries` with a stable entry ID, profile and course references, weekday, local start and end minutes, and optional room. The migration leaves academic tables intact. Both the app and standalone course lab register the migration. Entries belong to one account and semester. They repeat weekly and carry no attendance status. Adjacent classes are allowed, overlapping classes are rejected.

Home pools present and conducted counts for compatible courses and shows the coverage. Courses with missing data or conflicting counts do not contribute to that percentage. Below-target counts use each course's own percentage and threshold. The pooled value cannot determine exam eligibility.

## Integrated portal attendance in 0.11.0

Room stays at v2. The integrated portal import keeps future-dated slots with their original dates, times and statuses. The stored counts cover the full portal record. For a complete session history the UI derives counts through the local calendar date, with later sessions shown separately. A date crossing needs no database write. A corrected status replaces the matching session on refresh. Semester matching uses only the configured account. The older Firefox and lab preview rules are independent.

## Room version 3 · Personal planner

The 2 → 3 migration adds `planner_items` without altering academic or timetable rows. Its key is the pair `profileId, id` with cascade deletion from the owning semester profile. Each entry contains a kind, title, ISO local date, optional minute of day (0–1439), optional course ID and completion flag. The repository validates that a linked course belongs to that profile. An unlinked entry is allowed. Sync does not replace these rows. The original 1 → 2 migration remains registered for older installs.
