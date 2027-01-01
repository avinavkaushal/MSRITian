# MSRITian: UI update

Implementation brief for the Kotlin and Jetpack Compose app, reviewed against `a758250`. Recheck the checkout and working tree before each part. Read AGENTS.md, FEASIBILITY.md, ROADMAP.md, DESIGN_SYSTEM.md and TESTING.md first. Do the parts in order and commit each one separately with its tests and relevant documentation. Stage only your changes. Do not push, publish or bump versions. Keep existing behavior, test tags, haptics and accessibility unless a task says otherwise. Support large font sizes, light and dark themes, and disabled system animations.

## Part 1 — Glass dialogs

Use the dimensions below as the visual reference. Keep Android interaction conventions and existing app tokens.

**Where**
- `ui/ElevatedSurfaces.kt`: rebuild `AppAlertDialog` with `Dialog` and a custom panel instead of Material3 `AlertDialog`.
- `ui/DiagnosticsSettings.kt`: move its two raw `AlertDialog`s to `AppAlertDialog`.
- Migrate every caller, including `portal/PortalSyncActivity.kt` and `AppUpdateDialog.kt`. Preserve ElevatedTheme, dismissal policies, secure window settings, enabled/busy states, focus, Back, outside taps and callback ordering.
- `portal/GeckoPromptHandler.kt`: restyle onAlertPrompt, onButtonPrompt, onTextPrompt and onChoicePrompt to match. These are Android Views. Keep every completion and dismissal path unchanged. Preserve completeOnce, replacement and activity teardown, negative vs cancel responses, text input and keyboard handling, single and multiple choices. Do not change date or unsupported prompts.

**Design**
- Panel: max width 320dp, 24dp screen margin, 34dp corner radius, 0.5dp light rim, dimmed scrim, no tonal elevation.
- Text: left-aligned, title 18sp semibold, message 15sp `textSecondary`, Inter.
- Buttons: equal-width pills, at least 48dp high, 10dp gap, Cancel left, action right, neutral fill. Destructive label in `colors.error`. A single button fills the width.
- Stack buttons when labels don't fit. Scroll long content and keep buttons visible.
- Motion: fade and scale from 0.94 with a spring.
- Use a shared action model or composable with label, role, enabled state, modifier, haptic configuration and callback. Existing slots contain arbitrary styled buttons, so migrate those explicitly. Preserve Clear logs, Done, Copy logs and Share logs with their visibility rules and nested confirmation. Give the logs LazyColumn bounded space without nesting it inside another vertical scroller. Allow scrolling of the entire panel if actions alone exceed available height.

**Glass**
- A Dialog is a separate window, so don't assume `NavigationGlass` can sample the page behind it.
- On API 31+, try window blur-behind with a translucent panel, and check that cross-window blur is enabled.
- When unavailable or disabled, including API 30, use `surfaceElevated` at 94% opacity or more. Handle runtime blur changes and release any listeners on dismissal. Keep the dim scrim and readable contrast in either mode.

**Wording**
- Use “Delete to-do?” in the local Planner to-do editor across its Type choices. There is no TODO enum value. Leave class deletion and portal events unchanged.
- `ArchiveConfirmation`: use Android quantity resources for “Delete 1 completed to-do?” and “Delete 2 completed to-dos?”. Make the body count-neutral or pluralize it too.

**Leave alone in Part 1** — sheet containers, date and time pickers, debug-only screens. Dialogs launched from sheets remain in scope.

## Part 2 — Chips

- Create a shared `AppFilterChip` in `ui/Components.kt` and replace all 10 production Material3 `FilterChip` calls: MarksScreen, TimetableEditorSheet (2), CourseDetailScreen, SmartTimetableUi, AcademicsScreen, HomeScreen, CreditsGpaUi (2), PortalSyncActivity.
- Fully rounded pill, about 38dp visible height, 48dp touch target, 16dp horizontal padding, 8dp gap.
- Selected: `accentContainer` fill, `onAccentContainer` text. Unselected: control fill. No outlines.
- Animate the color change over about 150ms. Let chips grow and wrap.
- Keep all existing `SegmentedControl` instances, including the CIE target presets in MarksScreen and the duration selector in SmartTimetableUi. The Marks scenario chips and duration chips are separate controls. Preserve roles, selection, disabled states, tags and single haptic delivery. Check parent layouts, especially the weighted semester rows in PortalSyncActivity, so labels remain readable at large font scales.

## Part 3 — UI fixes

1. **Favourites empty state** (`ui/ResourceSaved.kt`). After the last item is removed, the empty state appears with the "PDF removed · Undo" pill, then shifts down when the pill disappears. It must not move. Dashboard already renders the Undo notice. Reuse it. In ResourceSaved, remove the variable noticeClearance from empty-state sizing and padding. Center the illustration and copy between the header and dock, keeping the import hint anchored. Keep the last row reachable in populated lists. Assert identical settled empty-state bounds before and after expiry, and test Undo, bulk removal and retry.

2. **PDF text selection bar on older Android** (`ui/SyllabusReader.kt`, seen on Android 14). The bar showing "Text selection is unavailable on this Android version" with "Open with" and "Dismiss" is hard to see, its text is too small and its buttons are badly placed. Give it a panel that contrasts with both white PDF pages and the dark theme, with a visible border. Use at least 15sp for the message, on its own line. Put two equal-width buttons below it (Dismiss left, Open with right), at least 48dp high. For “Text selected”, use Dismiss and Copy. For no text, missed selection and errors, keep the appropriate message and a full-width Dismiss. Preserve live announcements, clipboard and clearing behavior. Use the existing capability check. Keep the panel clear of system bars and reader controls. Stack actions if needed.

3. **App tour** (`ui/QuickTour.kt`). The tour previews still show the old UI. Update them to match the current glass header and screens. Start in Dashboard.kt, where `shared = tourStep == null` bypasses the shared header. The tour already uses real screens and sample state. Reuse the current glass header and actions with inert synthetic data, preserving tour input isolation. Move anchors to visible controls, including Archive, Bell and Add. Check every step after transitions and scrolling settle, including sheets, first run, replay, skip and finish. No writes to academic data, live sync or permission prompts during previews.

4. **Archive glow** (`ui/PlannerScreen.kt`). Completing a task should make the Archive button glow and pulse, as it did before, to show where the task went. Trace the shared-header change in `a758250`. PlannerScreen animates the inline icon, while Dashboard passes only the announcement to the visible `header_archive` action in GlassHeader. Confirm at runtime and connect the visible action to completion feedback. Keep a single accessible announcement, handle consecutive completions, and skip motion when disabled. Test tap and swipe with expanded and collapsed headers. No false pulse on initial load, restore, profile switching or failed saves.

5. **Attendance calendar** (`ui/CourseDetailScreen.kt`). Make it collapsible between week and month, with week as the default. Match Home’s toggle and height animation. Share presentation where practical. Start on today and save mode and selection per course. Toggling keeps the selected date visible. Preserve Latest, attendance markers, advance records, day details and month navigation. In week mode, label the summary explicitly as the selected date’s month, including across month boundaries. Keep the existing monthly calculation. Preserve the deferred first layout and check course entry performance.

6. **Calendar swipe** (Home and Attendance). Swipe left for next and right for previous: weeks in week view, months in month view. Home already has separate HorizontalPagers. Verify both and fix only reproduced failures. Preserve Home’s week selection, month browsing, Today and existing month arrows. On Attendance, use one navigation path for swipes and arrows in each mode. Week paging keeps the weekday, month paging follows showMonth. Give week controls accurate accessibility labels and separate tags, retaining month tags in month mode. Test year boundaries, leap days, empty weeks, rapid reversals, day taps, vertical scrolling and edge Back. Avoid duplicate gesture handlers.

## Finish

Update DESIGN_SYSTEM.md for dialogs, chips and calendar behavior. Retain the segmented CIE rule. Record changed evidence in FEASIBILITY.md, separating reports, source findings and device observations. Add an Unreleased CHANGELOG entry and record checks in TESTING.md.

Run applicable TESTING.md checks for each part. Include the following host checks and targeted synthetic instrumentation for changed flows, extending Phase3CoursesUiTest and Phase6PlannerUiTest where appropriate.

```sh
./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:assembleDebug
```

Check light and dark themes, narrow screens, large text, normal and disabled animations, focus and TalkBack. Where available, cover API 30 fallback, API 31+ blur on and off, Android 14 selection fallback and a native-selection-capable reader. Use synthetic documents and fixtures only. Report commands, results, device models/API levels without serials, skipped checks and blockers. Document the APK path before any distribution.
