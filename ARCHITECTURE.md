# Architecture

## Portal session check

One Kotlin Activity displays instructions and a browser-open button. It resolves a general HTTPS browser through Android, pins the launch intent to that package and supplies the single official URL. It handles a missing browser locally. The study Activity delegates browser access to Android. The app now declares Internet access for embedded sync. The study Activity lives in a separate source package and is launched from Settings. The original application ID `dev.acadence.sessioncheck` supports updating existing installations. Android platform views keep this experiment small.

## Phase 1 offline dashboard

`Demo or manual form → validated batch → Room transaction → Flow → ViewModel → Compose`

The Kotlin app uses one Gradle module. Room stores course summaries and child assessments and slots. The repository compares incoming records by stable key, writes changed records atomically, and keeps an unchanged replay from advancing the local save timestamp. Demo and manual records use the same validation code and different profile IDs. The dashboard reads the selected profile and appearance from Preferences DataStore and observes Room with a lifecycle-aware Flow collector.

## Later offline features

Use a single app module with Kotlin package boundaries initially. Compose Material 3 screens consume immutable state from destination ViewModels via lifecycle-aware Flow collection. Room is the source of truth. DataStore holds theme, notification choices and non-sensitive settings. Branding comes from resources.

`Portal session or synthetic fixture → source-labelled batch → validation → Room transaction → Flow → ViewModel → Compose`

Source adapters emit typed records and provenance. Exercise the connected flow with synthetic pages first. The selected live design uses a foreground, student-initiated sync in the normal portal session, subject to operator permission. Add a portal-specific adapter only after the feasibility decision changes. Neither the calculation engine nor the screens depend on a page layout or authentication implementation.

Serialize imports; validate stable keys, completeness, timestamps and numeric ranges before committing. Preserve the last successful snapshot on errors. In one transaction upsert accepted records, append revisions, and create unique change events. Dispatch opt-in notifications afterward. Keep portal freshness, local import time and last attempt separate. Opening a cached screen requires no session. Later, an approved live adapter can refresh on demand with an active session, throttle requests and surface an explicit reconnect action. Challenges, denial and throttling stop requests.

Attendance calculations take reliable counts and an explicit counting convention. Simulations use transient copies. Marks render the course’s published final independently of individual scores. Prefer nullable values and an explicit availability state. The four destinations are Home, Academics, Planner and Profile. Academics contains Courses and Marks.

## Synthetic sync in 0.2.2

The demo reader consumes a fixed set of bundled XHTML assets on the IO dispatcher. It resolves the semester dashboard's local links, checks each detail page's profile and course identity, and produces one batch only after reading every page. The existing repository validates and commits this batch in one Room transaction. DataStore records the completed sync time separately from per-course change timestamps. Cancellation and simulated expiry are available while reading. A process-local simulated connection has no credentials or cookies.

## Integrated semester sync · 0.11.0

Home opens a non-exported private GeckoView activity. The extension reads dashboard-linked pages sequentially after a user action. Its native messaging port sends progress and a JSON batch to the activity. The shared preview validator checks the roster, attendance and assessment fields. The extension compares the dashboard identity with a salted digest of the configured USN. Only a confirmed account can save. The integrated reader retains dated attendance, including advance entries. A valid detected semester takes priority. Without one, the repository requires exactly one saved semester with the same account and exact course-code set. An unresolved semester stops the import before any records change. The optional display name comes from labelled student information.

The dashboard and sync activity share the same Room repository. A semester refresh checks for missing saved courses inside the write transaction. After commit the app stores the active profile in DataStore and finishes the sync activity. The dashboard observes the saved courses through Room. No lab database is imported. The debug Firefox receiver and pairing service remain separate.
