# Dashboard entry performance implementation plan

**Goal** Reduce work during GPA, Home and Question Papers entry while keeping the current appearance, spring, slide, shimmer and Back behavior.

**Architecture** Keep the dashboard as the navigation owner. Reuse only the default Home composition. Distribute GPA composition over the existing offscreen part of entry. Reuse Resources state and simplify the loading artwork.

**Stack** Kotlin, Jetpack Compose, Android FrameMetrics and the offline Gradle wrapper.

**Evidence** See the 1 January interaction follow-up in FEASIBILITY.md and TESTING.md. Phone results motivate this pass. Use the same API 37 emulator for both sides of the new comparison.

## Scope and review

Keep account and semester data isolated. The phone and installed release are out of scope. Use synthetic offline fixtures. Check restored scroll positions, motion disabled, leaving a selected day or expanded calendar, hidden tab accessibility and stale search results.

## GPA

- [x] Add JVM checks for decimal formatting, grade choices and the offscreen row limit. Reproduce the first-frame cost with the existing eight-course fixture.
- [x] In credits/CreditsGpaUi.kt prepare the summary and one course while a fresh detail page is still entirely offscreen. Include all rows by the start of visible motion. Preserve restored lists, direct opens, Quick Tour and reduced motion.
- [x] Cache course resolution and chip labels by their actual inputs. In credits/CreditsGpaCalculations.kt preserve half-up rounding, zero and missing values.
- [x] Run Phase11CreditsGpaUiTest and Phase3CoursesUiTest.courseAndGpaSlideInAndBack including predictive cancellation.

## Home

- [x] Test eligibility for reusing a visited page. In ui/Dashboard.kt and ui/HomeScreen.kt retain only the ordinary week at today with no sheet or requested date. Drop the page on account, semester, tour or error changes. Keep the original reset behavior after scrolling.
- [x] Reuse today's schedule when it is also the selected day. Check Profile, Planner and Academics returns, header actions, day selection and calendar geometry with PhysicalHeaderTest and Phase3CoursesUiTest.

## Question Papers

- [x] In ui/ResourceLibraryUi.kt, ui/ResourcesSection.kt and ui/PaperArchive.kt share the active Resources library observer, scope file checks by paper and download changes, and move disk checks off the main thread.
- [x] In ui/PaperArchive.kt keep the five-row skeleton, search expansion, theme colors, shared shimmer and reduced motion while reducing layout work. Verify search, Retry, favourites, keyboard and recreation via PaperEmptyStateTest and Phase3CoursesUiTest.

## Validation

- [x] Run `./gradlew --offline --max-workers=1 :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest`. Expect zero failing tests.
- [x] Run the named instrumentation checks only on the isolated emulator. Compare a warm-up plus five measured circuits using the same offline benchmark fixture, recording the longest frame and animation samples. Document mixed results and any remaining risks in TESTING.md and FEASIBILITY.md.

Results and remaining limitations are recorded in the GPA, Home and Question Papers section of [TESTING.md](../../../TESTING.md).
