# Development conventions

Begin each phase by reading FEASIBILITY.md and ROADMAP.md and inspecting the current checkout. Keep changes scoped to the approved phase. Update the decision log when evidence changes, and distinguish source documentation, participant reports, device observations and hypotheses.

- Use Kotlin, Gradle Kotlin DSL and the project wrapper. Check installed tools and official compatibility notes before changing versions.
- Keep the session-check package isolated. The dashboard reads domain data from Room. The study activity opens the portal in the browser. Prefer small package boundaries before splitting Gradle modules.
- Use synthetic fixtures in tests and examples. Never use real student screenshots, identifiers, device serials, session headers, DOBs or verification values in commits or logs.
- Preserve nulls, published zeroes, course-specific maxima, source times and source-provided final scores. Exercise corrections, duplicate imports and offline reopening when changing storage.
- Run the checks for the phase in TESTING.md. Report actual devices, observations, skipped checks and blockers. Document the generated APK path before distributing a build.
