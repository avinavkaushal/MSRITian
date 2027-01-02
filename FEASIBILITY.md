# Portal feasibility and decision log

## Release 1.0.50 · 2 January 2027

Stable 1.0.50 (80) follows public 1.0.47 and local 1.0.49. The update dialog suppresses the trailing Material progress marker in both themes. The production certificate is unchanged.

## Dialog palette and verification slots · 2 January 2027

User decision · Use the same neutral fill on both dark alert actions. Only destructive labels use red. Use the shared dialog palette for app alerts, pickers and native portal prompts. Preserve light mode, sheet styling and the glass tour overlay. Use a single masked numeric editor with four empty slots. Automatic methods require all four digits before button or keyboard submission. Keep manual entry available without digits. Capture synthetic previews in a test host only, with production secure windows unchanged.

Emulator evidence · In the synthetic delete-to-do screenshot, the dominant interior color of both actions was #303032. An earlier Cancel sample of #454547 did not recur. The offline rerun measured #303032 for both actions over the screen and both sheet variants. The native Gecko date picker retains platform header styling. Production window protection stayed enabled.

## Local 1.0.49 · 2 January 2027

The signed 1.0.48 archive and phone installation predated the animated redesign. Used 1.0.49 (79) for the requested in-place USB update. Installed digest verified. No publication or physical sign-in test.

## Animated first sign-in · 2 January 2027

Use the resting composite color as an opaque fill for disabled and busy first sign-in buttons. This keeps the text and spinner contrast independent of scrolling, including short keyboard viewports. Gemini verified the opaque colors in source and reported 5.92:1 light and 9.10:1 dark for the label and spinner.

Gemini found no measurable GPU improvement on the emulator. Keep the single softened layer for isolation from the navigation shader and consistent card shapes. Physical performance remains unknown. Use higher-contrast text for validation and busy states when scrolling over the bright gradient.

Performance experiment · The dock shader version passed Gemini’s functional recheck but missed many emulator frame deadlines. Test one shared softened gradient at quarter width and height on hardware, with translucent cards and a shaped rim. Only the background is scaled. API 31+ uses platform blur with hardware acceleration. API 30 and software rendering use tint over the gradient. Increase the dark fade for contrast at the brightest cyan. The shared dock radius is unchanged.

Gemini observed about 60 gradient frames per second alongside idle timeouts, plus inconsistent animation resumption after changing the system setting. Space redraws apart while preserving elapsed-time motion, and observe Compose’s duration scale without a second potentially stale animator check. Use button content color for the busy spinner, strengthen contrast over cyan, and match the lens radius to the 20 dp cards. Other glass callers retain 30 dp.

User decision · Change Connect your portal only. Preserve setup, authentication, sync progress, error and dashboard behavior. The initial design used the dock shader on API 33+ and platform blur on API 31–32. Plus Jakarta Sans is bundled with its OFL license. Motion follows the resumed lifecycle and system animator scale. A nonempty USN and eight DOB digits enable both button and IME submission. Existing validation still checks the date, USN and optional verification.

## 1.0.48 refinements · 2 January 2027

Gemini reported all 23 targeted rechecks passed after corrections. The widget tour cue still partly obscures the sheet header, but its copy is readable. The signed upgrade was installed locally on the Galaxy A52s with the original data directory retained. No publication.

Gemini reported visible text behind the Quick Tour in separate windows and a repeatable failure detecting the selected widget option. Keep live glass at 16% tint with 8 dp blur, raise only the unblurred fallback to 94%, and expose widget choices as radio options with decorative checkmarks. The exact original accessibility text was not captured. Also match picker Cancel labels and increase contrast for the light portal subtitle and dark status bar based on estimated composited colors.

### Connect your portal · 2 January 2027

Design decision · Fresh sign-in layers cyan and indigo over blue and fades to the theme background before the fields. The gradient follows the capped form width so opening the keyboard does not compress it. Setup retains its plain background.

User decision · Redesign initial sign-in using the website wordmark, grouped fields and a single Sync semester action. Remove Edit login from Settings and remove the onboarding info button and sheet. Keep the separate setup route and Cancel action, the locked-account retry path and the existing sign-out and offline access rules.

Source review · Both remaining form modes already requested sync on submission. They still use the same account configuration and portal launch functions. The shared fields stack at larger font scales and narrow widths. The wordmark is a transparent image rendered locally from the mockup’s Inter and Instrument Serif Italic fonts. No browser or downloaded fonts are needed at runtime.

### Quick Tour glass · 2 January 2027

User decision · Restore the 16% monochrome tint over live glass. Apply an 8 dp blur to the sampled backdrop only, retaining the 1.65 dp default for navigation. Separate sheet windows and devices without live glass use a translucent fallback (62% black or 76% white) because the earlier captures showed text behind cues. These values are design choices pending Gemini review.

### Home widget sheet · 2 January 2027

User decision · Reserve the physical right edge for Add and place Done on the left for both widget previews. Keep other sheets unchanged.

### Destructive dialog actions · 2 January 2027

User decision · Keep destructive color on the label only. Apple’s Dark Mode guidance describes brighter elevated surfaces above dimmer base layers. The exact colors here are app choices. Dark alerts use #343436 above #2C2C2E sheets, neutral #404042 buttons, #C0C0C6 body text and an 18% white rim. Preserve blur and dimming. Destructive labels use #FF8C80 in dark mode and #CD0000 in light mode. Date and time pickers use the raised dark surface. The full-screen PDF reader retains its own background.

### Course attendance calendar · 2 January 2027

Participant report · The calendar felt unresponsive during a drag. Source review of v1.0.47 confirmed that sectionSwipe accumulated horizontal distance and navigated only on release after 48 dp. Use HorizontalPager for both periods so the grid tracks the finger. Commit the selected date and attendance summary when scrolling settles. Keep the existing weekday and monthly date selection rules.

### Android UI audit integration · 2 January 2027

**Source review.** Commit section changes before resetting scroll so cancellation cannot discard a selection. For widget completion, wait for confirmed Room writes before removing rows and reload shared data for all affected instances. Slow writes may keep a checked row visible longer. A launcher test is still needed to assess the visual timing.

**Emulator evidence.** Android 12 showed the paper search warning overlapping the search area with the keyboard open. Flowing the actions across the available width cleared the overlap. Indexed PDF search navigated to the expected page on this guest, where native highlighting was unavailable.

**Follow-up.** Two isolated Planner checks failed. A stationary release sample can distort velocity, and idle instrumentation does not guarantee Compose has disposed a row. Ignore stationary release samples, control the synthetic flick timestamps and observe actual disposal. These explanations still need device verification. Preserve PDF zoom debouncing except when clearing painted matches, and use an inclusive label at the 75% attendance boundary.

### Profile and academic search stability · 2 January 2027

**Participant evidence and source.** Two private screen recordings show a Profile layout jump and repeated loading placeholders during Question Papers search. ProfileGpa used a one-line loading state until its asynchronous store emitted. The paper filter discarded its last result on each query change and classified pending local work as archive loading.

**Decision.** Keep the masked Published records layout mounted while loading and disable Show until the account is ready. Preserve error recovery and the existing reveal lifetime. Publish filtered rows together with the request that produced them, retaining the previous matches only for the same prepared source. Keep initial loading, failures and offline cache paths distinct. Share the no-match layout between Syllabus and Question papers, keeping the Syllabus cover and department link. No account, sync or persistence changes.

### Academic empty states · 2 January 2027

**Report and source.** The user reported text alone when branch or semester was missing. Both Syllabus and Question papers had that fallback. A complete selection can also lack a verified syllabus. Offer the existing branch and semester sheet in place and hide search until the destination has a usable context. Favourites remains independent. Keep the department link on Syllabus and distinguish an empty paper listing from a connection failure.

**Decision.** Use Planner’s stroke renderer, accent mapping and motion preference for the new open book and bookmark vectors. Reuse the paper search illustration for unmatched courses and branches. Keep explanations and actions as accessible text. Inline data gaps, loading states and failures retain their specific messages. No storage changes.

### Home agenda · 1 January 2027

**Source and implementation.** Home projects the active profile’s Room data through the existing batch filter, smart schedule resolver and through-today attendance partition. The clock marks scheduled time only. Re-resolve on day, data or class boundary changes. A manually displaced timeline keeps its position. No reliable coverage flag establishes a free day for arbitrary dates, so an empty schedule says “No classes listed”. Explicit exams do not pause classes. Keep archived personal items out of the event band and suppress deadlines already shown below the calendar.

**Decisions.** Show two upcoming unfinished deadlines. Per the revised brief, use the target set in Profile and show up to three below-target subjects in ascending order of unrounded attendance, with stable ID ties. Today’s class time supplies context only. Open Academics at the top of the same target filter for the remaining subjects. Use unrounded course percentages for filtering, with a less-than sign when normal formatting rounds up to the target. Keep the app’s Inter type and semantic colours. The connecting rail, accent dot and highlighted time and course identify the current class. Keep its state description for screen readers only. The selected Option A keeps the card surface neutral. Use primary text for subject names, muted text for target details and contrast-adjusted amber only for below-target percentages. The tour highlights the calendar controls because a full day can extend past the viewport.

**Review and host evidence.** A moved weekly occurrence can share its original entry ID with a regular class on the destination date. Key the override separately. A nested class can end before an earlier one, so calculate gaps from the latest occupied minute. Synthetic JVM cases exercise both. Device verification is tracked separately in TESTING.md.

**Delegated emulator evidence and correction.** The initial API 37 run showed a visually intact greeting but clipped accessibility bounds beneath the full-width header. The revised brief removes the Home pane title altogether. Keep the dock label for navigation and omit the idle center surface from composition so no Home text can animate into another tab. Preserve active sync, locked and error states. The timetable CRUD crash stack included the page-wide greeting alignment-line lookup. Remove that lookup and derive the greeting fade from the title’s own position plus scroll offset. The stack identifies the failing path, not a confirmed underlying Compose cause. The new header test also requires the greeting to be accessible. Use 24-hour times throughout the Home preview, retain Planner’s formatting on its detail sheet, and resolve break text direction from its content.

**Temporary sync overlay.** The supplied light-theme capture shows overlap after the test scrolls the page. Source inspection also showed that starting sync changed the top inset and greeting width at rest. Per the revised brief, keep the same Home geometry through fetching, completion and dismissal. The existing glass provides the overlay. There is no sync-specific greeting fade. Normal scroll fading and semester-banner clearance remain unchanged. Helium reported a 179 px greeting shift on the earlier API 37 build and unchanged greeting and calendar bounds on the corrected build in both themes. Overlap with the greeting is intentional.

**Calendar sizing.** Measure the seven weekday abbreviations against equal column widths. Switch the entire row to narrow names if any label would overflow. Week and month share the same two-digit sizing reference. Calendar actions can wrap independently at large text sizes. These controls are also shared with the Attendance calendar.

### Shared header feedback and calendars · 1 January 2027

Source review of a758250 showed that the shared header received the Archive announcement while only the inline icon read the pulse. Publish the pulse to the visible button and trigger it on an open-to-archived transition for the same task and profile. The tour now uses the glass header, preview scroll positions and a sample dashboard. Favourites already draws Undo in the scaffold. Its variable clearance belongs only to populated results.

Use one calendar header and weekday row across Home and Attendance. Omit the redundant Attendance calendar title. In month view, center the month and both arrows across the card and align Today or Latest and Week to the right on the next row. Keep Latest for recorded sessions and show Today for an empty calendar. Use the actual weeks in the displayed month. The first shared-header preview wrapped controls when week arrows flanked the title. Place those arrows next to the week range below the grid to match Home’s compact week heading. Keep Home’s two pagers. Attendance uses the same height transition, a single date for the visible month and selected day, and one navigation path for arrows and swipes. The emulator caught a reversed swipe using a stale date. Read the selection when committing navigation. Week paging keeps the weekday and month paging preserves the existing latest-session rule. With motion disabled, returning from leap day to Today also failed on Home. Two paths moved the week pager. Let the guarded date effect own the jump so a settled-page callback cannot carry the former weekday into the target week.

### Filter chips · 1 January 2027

Ten Material chip call sites now share one checkable control. Let GPA options and semester numbers wrap so long labels stay legible. The CIE scenario options are chips while target presets keep the segmented selector.

### Alert windows · 1 January 2027

Compose dialogs own a separate window. Use system blur behind that window when available and a nearly opaque elevated surface otherwise. Retain secure flags for sign-out and restore. Gecko prompts keep framework input, list and completion handling. Style the existing buttons after showing the prompt and exclude the date picker.

### Course headers, library failure and entry timing · 1 January 2027

**Decision.** Course codes belong under the subject title in the shared header and its scrolled pill. Reserve the subtitle height without moving the underlying overview. Keep the type and update date below the header and omit empty metadata rows. A failed listing or discovery request without local papers shows a connection illustration, a message covering the network and library site, and Retry. Keep cached results usable and keep malformed or oversized listing errors distinct.

**Entry tradeoff.** Most recorded deadline misses on the Galaxy A52s were near activation. The previous course overview measured the summary and calendar in one lazy item. Syllabus measured its cover and initial rows together. On fresh, fully offscreen entries, measure each summary or cover first and add the remaining items on the next frame. Keep the same motion, restored lists and reduced-motion path. Reuse the same first-layout guard for GPA and compile resource title patterns once. The second frame finished earlier for both routes, but the first two frames still missed deadlines. See TESTING.md for the comparison and limitations.

### Final phone verification of idle preparation · 1 January 2027

**Observation and decision.** Keep the skip guard. In the same Galaxy A52s fixture, over-deadline frames 600–1,000 ms after switching into Marks fell from 30/225 to 1/175 across 15 returns. GPA and papers median peaks were 44 and 40 ms. The Profile → Marks median peak rose by 3 ms and some frames still missed deadlines. These are short synthetic trials. See TESTING.md for the separate manual APK and phone cleanup.

### Physical follow-up on academic entry · 1 January 2027

**Evidence.** Perfetto on the Galaxy A52s showed substantial Compose recomposition and layout during both pushes. Preparing the GPA layout alone reduced its measured layout time but left the peak at 75 ms. The 450 ms preparation delay missed the scripted papers tap following a 270 ms Syllabus exit. A changing static composition local for header handlers also invalidated its entire provider subtree. Switching it to a reader-tracked local and preparing sooner reduced the peak for both routes in the same fixture. The individual contribution of each change was not isolated.

**Decision.** Limit preparation to a single unplaced viewport on Marks or Resources after 260 ms. Keep hidden content out of input, drawing and accessibility. Defer paper listing requests, shimmer and refresh actions until navigation. Keep slide and spring specifications intact. The phone run that waited for a dock glide still showed extra work after settling, so skip preparation when the dock or scroll is active at the check. This last guard was only tested on the emulator. Preparation trades some memory and idle CPU for shorter entry, and cannot help an immediate tap. See TESTING.md for timing, deadline misses and coverage.

### Dashboard entry costs · 1 January 2027

**Decision.** Use the existing offscreen frame for the GPA summary and first course, then expose all rows as motion begins. Keep full lists for restored positions and visible entry. Cache course calculations and grade labels. Retain Home unplaced only in the ordinary today view at the top, with account, semester, date, tour and error guards. This trades some retained composition memory for lower return cost. Share the Resources library observer with Question Papers, check PDF availability on an I/O dispatcher and combine each loading row into a single mirrored shimmer shape. Preserve animation timing.

**Emulator evidence.** On API 37 with offline optimized fixtures the median longest Home return frame fell from 34–35 ms to 20 ms across three origins. Peak draw duration dropped for GPA and Question Papers, but the longest frame barely changed for either. The first sampled Question Papers frame rose from 31 to 33 ms. Keep these two routes open for physical profiling. See TESTING.md for the sample sizes and functional coverage.

### Navigation and interaction follow-up · 1 January 2027

**Implementation.** Start the Academics tap spring after the initial layout. Keep one visited Attendance or Marks overview unplaced while a different tab is active, scoped to the account and semester. Discard it for Resources, the tour and load errors. Compose course, agenda and Archive rows in batches ahead of scrolling so the shared selector, header, swipe transactions and scroll owner stay intact. The approach retains rows already visited until disposal. Very deep restoration or a distant reminder can still require many rows. Course simulations now use a second lazy item with recovery state owned by the detail page. The Marks page subscribes to the existing account-scoped GPA flow before entry. The papers empty state measures the warning before placing the message. No spring or transition duration was shortened.

**Evidence and tradeoffs.** The same Galaxy A52s completed both offline builds plus a repeated pre-fix R8 control. R8 returns to Marks from Home and Planner peaked at medians of 49 and 50 ms versus 81 and 82 ms in the repeated control. The largest sampled step fell from about 44% to 8% in both directions. The first GPA frame now does more work, while fewer measured frames missed their deadlines during entry. Retain the timing change for the slide, with GPA first-frame cost, Profile to Home and Question papers still open for profiling. On the API 37 emulator, five large-agenda runs fell from a median peak of 1,734 to 167 ms. See TESTING.md for the exact comparison and test limitations.

### Interaction audit · 1 January 2027

**Report and phone evidence.** The user reported slow debug navigation and a missing glide into Academics. All 12 tab directions were exercised on the installed debug app. The first full circuit into Marks from Home, Planner and Profile peaked at 314, 309 and 339 ms. Separate offline synthetic debug builds reproduced a complete jump in sampled pill position from Home and Planner in 5/5 entries each. In the non-debuggable minified build both routes skipped over 40% of travel in 3/5 trials each. The prior improvements to Home and GPA do not generalize to all academic screens.

**Decision.** Report first. No product implementation changes in this audit. A temporary diagnostic build waiting a frame before starting the Academics spring restored intermediate samples in 10/10 entries from Home and Planner. Peak debug frames still took a median 268 and 280 ms. Treat animation timing and constructing offscreen content as separate follow-up candidates. The cost of individual components remains unproven.

**Offline checks.** API 37 emulator first pass yielded 111 passes, five failures and two opt-in skips. Test-only Back label and cross-month date corrections passed. Keyboard visibility passed with software keyboard enabled. Retry positioning passed four reruns and a settled bounds probe. Calendar collapse exceeded the normal-speed tail bound in 10/12 cases and passed the documented 5× check. A disposable 501-task long-title fixture produced a 1.58–1.80 s peak frame on each of five debug emulator runs. One of five repeated edit/cancel sequences found a disabled row. Neither result establishes a release-phone defect. Thirty open/Back cycles each for GPA and Attendance on the minified synthetic phone build showed no sustained PSS growth.

### Dashboard motion · 1 January 2027

**Report.** The debug app felt slower than the installed release, especially returning Home and opening academic pages. The Credits & GPA slide sometimes looked absent.

**Device evidence.** Separate offline, minified builds with eight synthetic courses on a Galaxy A52s reproduced long frames. In the pre-change trace, an academic course opening included approximately 44 ms in recomposition and 42 ms in measurement/layout. GPA reached 58 ms and 42 ms respectively. These are slice maxima, not additive costs. The Home pill sometimes skipped over half its travel between sampled positions. Debug overhead alone cannot account for these observations.

**Source and decision.** Home measured the hidden month pager alongside the week. Keep pager state and both layers throughout expansion and collapse, but omit the invisible grid at rest. The GPA forecast still uses every course. Compose visible cards on demand, keep drafts above the list, and create the disabled-control hint only on use. Retain the tour's measured column. Start the Home spring and academic entry tween on a subsequent frame so initial work is less likely to consume the motion. This can delay movement by a frame. Leave easing, durations, gesture handling, glass and theme effects unchanged. Calendar numbers now try the full size before falling back to the same step-based sizing. Reuse parsed APK course and paper indexes across visits. Enrollment, downloaded files, search results and network jobs remain outside those caches. Syllabus exchanges two phases of layout for a heavier initial frame. The device comparison supports faster settling there, with no consistent improvement on Question Papers. See TESTING.md for limits of the comparison.

### Detail spacing · 1 January 2027

Match Archive’s 16 dp resting gap on Credits & GPA, Settings and populated Favourites. Only the first Favourites heading drops its extra section padding. Inspected all three synthetic API 37 captures. The three targeted Phase 3 tests passed together.

### Selector QA corrections · 1 January 2027

**External evidence.** The Phase 2 Marks screenshot shows preset labels directly on the dark calculator card. The Settings frame sequence shows the old sun covering the reverse morph. The supplied reference places both stars in the upper-left opening, superseding the earlier upright crescent description.

**Decision.** Give the calculator presets their own control surface, including when no target preset is selected. Clear the measured circular shortcut from the saved theme layer while keeping the page reveal and the appearance selector origin intact. Close the central outline before the rays finish extending. Keep the two stars and the reverse transition on the same spring.

**Local observation.** The API 37 synthetic Settings capture shows the moon forming inside the shortcut while the old dark surface is still visible. The first combined run missed an intermediate wipe frame and the Credits & GPA transition. Both passed in isolation. Timing is a plausible contributor, not a confirmed production navigation defect.

### Course detail titles · 1 January 2027

The supplied capture and both detail composables showed a second course title below the shared header. Keep one accessible title and register the syllabus action without an empty layout row. Use the Archive spacing for the code and type row. Keep legacy header behavior.

### Resource and dashboard spacing · 1 January 2027

The supplied emulator captures show crowded Archive cards and a vacant Home title row. Share the idle row with the greeting, reserving separate space for sync and semester history. Use the shared header for resource context so scrolling and Back move both lines together. Omit year from the displayed context only. Antigravity reported 332/332 JVM tests on the preceding checkout and intermittent instrumentation failures in paper scroll, Settings and accent picker tests.

### Header and cached archive follow-up · 31 December 2026

**Source decisions.** Measure the Home greeting inside the scroll content. Reuse a tab effect only when every input matches. Keep the search field outside the layer it samples and move it with the detail page. Keep dock frost at 1.0 and retain legacy headers. Capture the old Settings surface on demand. Keep catalogue snapshots and search preparation in Compose retention, with account, profile, selection and enrollment boundaries. Keep UI choices saveable. Profile and Settings allow capture by design.

**Evidence.** The Desktop retest reported 49 Home recompositions versus three in Academics. Matched atrace begin/end markers put the reported shader and Create Sync events outside the app process. Their counts cannot diagnose app shader allocation. The synthetic emulator returned 11 px short after one accessibility page scroll. Check the actual start boundary and exact chip positions. The section selector and chart both own horizontal gestures, so exercise page swipes on headings.

### Shared segmented controls and header icons · 31 December 2026

**Decision.** Apply the approved Academics interaction to the six remaining controls. Replace the standalone paper scope implementation, keep the PDF sheet’s own layout and preserve the Settings reveal origin. Value changes and haptic confirmation occur on selection, never while dragging through intermediate presets. Keep the dock implementation and the paper refresh glyph independent of the new semester sync vector. Center the Settings crescent by its visible bounds and rotate only the sun rays.

**Source evidence.** Dark overlays set both control and surface to the selected tab color. Use the elevated surface as the selector track there. A custom CIE target can be null in preset coordinates and a timetable duration can fall outside the available options. Neither case should animate toward a negative position. No Phase 2 device run was requested.

### Academics selector preview · 31 December 2026

**Decision.** The requested Phase 1 changes only the Academics selector. Keep the existing section transition and scrolling layout. Share the dock spring specifications and moving label lens, with a neutral solid resting thumb and a non-shader highlight on older Android versions. This avoids sampling the page from inside its own backdrop. Other selectors and dock behavior remain unchanged.

**Emulator observation and follow-up.** The initial offline recording showed a refresh indicator covering Marks. A downward swipe then attempted to launch sync and tripped the synthetic test guard. The cause of the earlier indicator is uncertain. By request, remove manual pull-to-refresh from Academics, including the hint, indicator and threshold feedback. Preserve header sync, foreground scheduling and the separate paper catalogue refresh.

### Dashboard header follow-up · 31 December 2026

**External emulator evidence.** Antigravity’s API 37.1 debug run found a covered Clear filters action, missing cached search feedback during a failed refresh, an incorrect Favourites hint during sync and text showing through the header. The combined header suite failed three cases. An isolated last-row tap retry and independent taps worked. The no-recorder debug samples reported 46.77% janky frames on Home and 62.37% on Academics. These measurements predate the corrections.

**Source review and decision.** Deduct measured controls and insets when placing the empty state. Keep cached search feedback and the refresh warning. Exempt the Planner Type menu from the sheet’s outside-tap focus dismissal. Keep Profile and Settings capture policy unchanged. Synchronize test observations with settled geometry and preserve one physical tap per target. The missed tap’s cause remains uncertain.

**Performance hypothesis.** Fading a fixed blur avoids rebuilding the lens effect for each scroll fraction. Compare frame timings under matched conditions before attributing jank or claiming improvement. Keep legacy headers pending device evidence.

### Dashboard header migration · 31 December 2026

**Decision and source evidence.** Extend the verified status gradient and existing navigation lens to all dashboard destinations. The overlay reads the same scroll states as the pages. Local controls expose paper refresh, file import and syllabus actions without transferring ownership of downloads or readers. Archive Select all moves to the bottom with counted deletion. Settings retains the theme shortcut. Keep the guided tour and standalone legacy fixtures separate until device verification. No change to the dock, portal recovery, reader or onboarding flow.

**Local verification.** The Kotlin and Compose compiler accepted the changed application and instrumentation sources against cached debug dependencies. JUnitCore reported 325 passing tests across 58 suites. Gradle could not create its lock socket in the restricted environment. The preceding emulator observations apply to the preview build only. Device verification of the full migration remains outstanding.

### Shared header preview · 31 December 2026

**Source review and decision.** Existing page headers sit inside the recorded dashboard layer. Render the shared header as a sibling of that layer, outside the keyed tab and detail transitions. Retain old components until migration and testing finish. Scope the first recording to Home, Academics and Syllabus. Antigravity reported a 60 Hz API 37.1 emulator, a 60 fps recorder ceiling and 58.97 active fps in its extended synthetic preview. It observed status-icon collisions, text bleed, a rectangular ripple, split accessibility nodes and transition artifacts. These are pre-correction emulator findings.

**Follow-up decision.** Raise only the header frost from 1.0 to 1.4. Preserve dock transparency and refraction. Blur the status inset independently to avoid a tall gradient. Give the controls single actionable text nodes and bypass animated content for disabled motion. Retest before extending the rollout.

**Correction retest and revised decision.** Antigravity's light and dark comparison frames show a hard boundary at the bottom of the blurred inset. The header labels are readable at frost 1.4. Replace the inset blur with a theme background fade ending 12 dp below the inset and retain existing lens and dock settings. Source review found that the header selected its destination only at navigation commit. Drive the visible title and actions from the page transition, retaining accessibility and click ownership until commit. The next Antigravity run confirmed the fade, sync recovery and Profile restoration on API 37.

**Predictive Back and Marks follow-up.** Antigravity recorded overlapping titles at partial Back progress, unequal segment sizes at enlarged font scales, and a missed last-course tap in the light theme. Its video establishes that the card cleared the dock and no detail appeared. The tap position and cause remain unconfirmed. Separate the two title baselines, use one measured segment size and keep large text from competing with the clock. For the Marks regression, use live Compose coordinates for independent physical taps on the title and card centre. Keep the dock and navigation handlers unchanged pending device evidence.

### Cached recovery follow-up · 31 December 2026

**External emulator observations.** Antigravity's Ultimate Retest on API 37.1 observed 5/5 prompt unlock deliveries and 5/5 cached deliveries initiated by RETRY. The extended-lock trial took about 26 min 11 s from scheduling and 26 min 8 s from unlock. Android batched a requested 15-minute interval by about 75% beyond its nominal duration. The app clamps requested delays only. Delivery within the 24-hour window is not guaranteed. The chart passed six times. Calendar navigation failed across a non-Monday month boundary.

**Follow-up decisions.** Reinstall the same alarm identity at the saved elapsed deadline on ordinary updates because a surviving PendingIntent does not establish an active alarm. Android may apply minimum delay or batching again. Suspend an unconsumed Planner step on full clock rollback. Check synchronous metadata writes and keep the live fallback on disk failure. Retry failed primary alarm cancellation even when opt-out already cleared tracking. Limit widgets to one four-step chain per continuous hidden episode per boot. After exhaustion, ordinary updates still attempt to render and listen for unlock but do not renew polling. Recovery, removing the last widget or reboot permits a new budget. Antigravity reported all seven closure checks passed on the API 37.1 emulator. The targeted tests included simulated rollback and retry steps, injected failures and actual alarm restoration. The isolated R8 build delivered a private notification. This supports closing Issue #2 for the verified builds. Android batching and the interruption limit below still apply.

**Decision superseding the previous cadence.** Request 1, 5, 5, then 95 intervals of 15 minutes for an ongoing overdue budget (98 attempts, 1,436 nominal minutes). Keep the deadline clamp, immediate unlock path and non-waking alarms. This shortens the third requested delay by ten minutes and halves the later cap. It permits up to 48 additional attempts per budget during prolonged failure. Android can defer delivery beyond these intervals. Physical power impact is unmeasured. Limit widget recovery to four attempts per chain. Retain the chart's separate visible and accessibility labels.

**Interruption limit.** The receiver releases its pending result at eight seconds even if a non-cancellable post and write is still finishing. If killed between them, a matching active notification suppresses reposting. A dismissal before recovery can still permit a duplicate. Pre-marking a notification as delivered could lose it entirely. Retain post-first ordering and the bounded watchdog.

### Planner reminder cached-app recovery (DEF-REM-002) · 30 December 2026

**Observed runtime evidence (API 37.1 emulator).** After ~70–100 s in the background, Android 17 demotes the live process from `adj=700` to `adj=900` (cached) and `BroadcastQueue` defers dynamic `ACTION_USER_PRESENT` broadcasts. Previously, the fixed 8-step ladder (`1, 5, 15, 60, 180, 360, 360, 458 min`) left worst-case locked-to-unlock fallback latency at 7.6 hours and risked batching the last retry beyond the 24-hour delivery-lag window.

**Decision.** Replace the fixed ladder with an adaptive, deadline-aware non-waking (`AlarmManager.ELAPSED_REALTIME`) recovery schedule: `1, 5, 15`, then `47 × 30 min` (`MAX_RECOVERY_ATTEMPTS = 50`, `1,431 min` total < 24 h). Clamp delays to the remaining delivery window of the earliest overdue armed token with enough time for a retry with a strict 1-minute expiry margin (returning `null` when `< 2 min` remain or expired). Skip locked retries when no overdue armed token or unresolved storage/cleanup failure remains, while keeping the zero-alarm live `ACTION_USER_PRESENT` listener registered when locked with armed items. Persist the backoff index, latest due time, elapsed retry deadline and 1-bit `cleanup_pending` flag in `planner_recovery_state` so non-`RETRY` broadcasts cannot reset backoff, dismissed historical `deliveredReminders` do not force polling, and unsynchronized `onReceive` pre-arming uses `scheduleIfAbsent` to avoid clobbering adaptive/clamped alarms. Preserve `setUnlockedDeviceRequired(true)`, `RECEIVER_EXPORTED` strictly for `ACTION_USER_PRESENT`, non-exported downstream receivers, and zero exact-alarm permissions.

**Independent review.** The initial receiver watchdog counted a provisional alarm as a scheduled attempt before reconciliation. Repeated events could also postpone delivery or exhaust retries without an alarm firing. Track the pending deadline separately and consume the step on retry receipt. Re-arm after reboot because elapsed time resets. A newer overdue trigger renews the budget so an older occurrence cannot exhaust it. When deadlines overlap, protect the earliest one that allows a minute of delay and a minute of margin. The cap applies to requested delays per occurrence, not Android delivery times. A user unlocking near expiry can still miss the 24-hour window.

### GPA storage recovery · audit #1

**Source evidence before changes (0d69901).** Initial load and reload catch every exception and publish an empty account map. Blank input, missing accounts and skipped invalid nested rows can also yield incomplete snapshots. The base-file existence check bypasses legacy AtomicFile backup recovery. Every edit, history refresh and backup merge rewrites the entire cached map. Serialization alone therefore permits a later successful save to erase unrelated semesters and accounts. Export can seal an empty record. Room commits before history persistence, but both shared one failure handler. This establishes a loss path without evidence of actual student data loss.

**Reproduction.** With a synthetic saved account B and an injected initial IOException, saving a target for A changed the original bytes on the unpatched checkout. The same test now rejects the save and recovers B after a successful read.

**Decision.** Keep v1 and the existing account keys. Distinguish missing, valid empty, populated, unavailable, malformed, unsupported and unconfirmed writes. Verify UTF-8, JSON structure, account ownership and a lossless decode/encode comparison before mutation. Historical writers c517f62 and 3a0c0d7 permit absent SEE targets, out-of-scale flags and earned credits in exam terms. Reject duplicate keys, invalid nested rows and unknown fields. A previously seen or uncertain store cannot become writable merely because its path disappears.

Serialize fresh reads, edits and checked AtomicFile commits in process. Validate legacy backups before promotion. Preserve a lone .new for recovery. Keep the last good snapshot on failure, withhold editing, retry transient reads once after 300 ms on observation and offer manual reload. Picker changes touch only the edited field. Export requires a verified snapshot. Restore preflights GPA before Room when applicable and rechecks at merge. A later cross-store failure still requires replay of the backup. A failed history save reports a partial sync after the Room commit. Request logic, cooldowns and GPA formulas remain unchanged.

### Dashboard recovery after unlock · 30 December 2026

**Participant report.** Returning to the dashboard after screen-off showed “Portal details locked”. Going Home and reopening the app restored access without entering credentials.

**Source review and hypothesis.** Resume reads the encrypted account. A read exception previously persisted as a load error until another reload. A race with Android unlocking the key is plausible. The exception on the participant’s phone is unknown.

**Decision.** Preserve unlocked-device protection. While the device is locked or the saved account read fails, hide account content and retry locally after 200, 500, 1000 and 2000 ms. Release the account mutex between attempts. A new reload or completed account change supersedes pending reads. Listen for user presence during recovery and offer a local retry after exhaustion. An absent record on an unlocked device still follows normal setup. Recovery never rewrites saved credentials.

### Widget recovery · 30 December 2026

**Participant report.** Both widgets could remain hidden after fingerprint unlock on Android 14. The original exception was not captured. A refresh while locked is a plausible cause. Account and database failures previously produced the same display.

**Decision.** Keep the protected account key. Hide rows on lock or read failure and distinguish the messages. While hidden, listen for user presence in the running process and schedule one inexact, non-waking local retry after one minute per ordinary failed refresh. A retry cannot schedule another retry. A successful refresh removes the listener and cancels the pending alarm. Android can defer alarms and a stopped process can miss unlock broadcasts. No portal traffic is required. Opt-in events record only the failure category or recovery.

### UI verification follow-up · 30 December 2026

**Reported evidence and source review.** Antigravity observed a filled disc in place of the crescent and missing sun rays. The shortcut's root position shadowed the canvas centre. Keep root coordinates for the wipe only. Raise the shared dark shimmer highlight from #3A3A3C to #48484A, apply selection feedback to paper filter chips and dispatch failure or cancellation feedback from the common sync header.

**Test design.** The synthetic pill test previously wrote a display stage while the activity was still signing in. An initial emulator run also caught the stage clearing on startup. Wait for the loopback login request before injecting progress through the activity state. Keep production navigation and timeout behavior unchanged. For keyboard checks, require matching keyboard and focused field bounds across two samples with full height and clearance.

### Dashboard interactions and appearance · 30 December 2026

**Owner decision.** Keep System, Light and Dark in Settings. Add a sun or moon shortcut for the opposite of the displayed theme. Selecting System restores OS control. Keep accent selection independent. Quick Tour demonstrates the Profile gear, Automatic sync, Widgets and Downloaded PDF cache in screen order. A read-only empty cache row is available during the demonstration. PDF export remains available outside the tour.

**Source references.** [Telegram Android](https://github.com/DrKLO/Telegram/blob/master/TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java#L7383-L7392) uses a soft circular boundary, farthest-corner radius and 450 ms quadratic timing. The Compose implementation uses a temporary in-memory frame of the Settings scaffold. Entering dark expands from the control, leaving dark shrinks toward it. Automatic OS changes and disabled animations apply directly. A new choice interrupts an active animation.

**Interaction decisions.** Share a 1.4 second diagonal sweep between Home and Question Papers while preserving their different layouts. Keep results visible during refresh. Following [Android haptic guidance](https://developer.android.com/develop/ui/views/haptics/haptics-principles), group tactile feedback by interaction, keep frequent slider ticks light, and reserve click plus thud for successful sync on capable hardware. Physical strength and visual smoothness require device observation.

### Missing dashboard semester and holiday timetable · 30 December 2026

**Offline emulator evidence.** A ten-course synthetic dashboard without a semester label produced 23 academic requests on the first sync and 21 on the next. Fresh Events and Exam History were reused. The blank holiday timetable was still requested and saved classes were preserved. The result repeated on API 37. This does not establish the portal's access policy or live cache hit rate.

**Phone observation.** The 1.0.43 report showed 23 completed HTTP 200 requests, an unknown dashboard semester, no reuse hints, available Events and present Exam History. Timetable was unavailable despite successful transport. The participant reports unpublished weeks during holidays. The page contents were not captured.

**Source and decision.** When no explicit dashboard semester label was recognized, use the same exact, unique same-account course roster comparison as the save path. Reject multiple matches, conflicting or out-of-range labels and stale or mismatched hints. Recheck identity before sending reuse hints. A roster match is never published semester evidence. When reusing timetable or event hints, conflicting fresh semester evidence stops the import. Extension 2.32 adds the missing-label signal and distinguishes blank timetable pages from pages with no recognized dated rows. Neither proves publication status.

**Holiday handling.** The parser returns unavailable for an empty or header-only landing and stops adjacent-week discovery there. Preserve saved classes. Keep the explicit-absence rule, cache durations, pacing, concurrency and retries unchanged.

### Sync diagnostics follow-up · 29 December 2026

**Decision.** Extend the existing opt-in report only. Keep sync scheduling, pacing, network calls, retries, cache lifetimes, persistence and cooldowns unchanged. Bump the bundled extension to 2.31 so installed browsers can pick up the diagnostic fields.

**Reading the report.** Session offsets begin at browser setup. The existing sync duration starts at navigation. Academic request offsets start at the semester read. Page starts and redirects describe top-level navigation and do not count browser subresources. A generic fetch exception without an HTTP status cannot establish a portal restriction.

**Cache evidence.** Cache explains local eligibility before reading. Reader reports the hints available when choosing optional pages. A late hint may still apply to adjacent weeks. Eligible means a linked request was possible. The request rows show whether it actually ran. Parsed describes the incoming payload only. A reused section may be unavailable in that payload while still present locally. A recorded hint does not prove a durable write or future eligibility. An interrupted session can retain milestones even if the browser never returned its request trace.

### Exam History fetch failures · 29 December 2026

**Participant evidence.** Two shared 1.0.42 (72) traces on Android 34 show ten Attendance and ten CIE requests plus Timetable and Events completing with HTTP 200 per run. Exam History was last in both runs and failed during fetch after 4.687 and 5.765 seconds with no recorded HTTP status. Both saves were partial. The participant recalls a timetable warning. Neither trace records that warning. A separate interrupted attempt has no request trace.

**Source interpretation.** The save toast and diagnostic warning use the same preview field. Local connection backoff explains the 30 and 60 minute waits. Neither trace shows an explicit denial, rate limit or server-directed delay.

**Participant follow-up.** The whole portal was reportedly inaccessible in Chrome on the same network for roughly 30–60 minutes. After access returned, Exam History loaded normally in Chrome. Earlier days reportedly had no similar disruption.

**Source comparison.** Versions 1.0.40 through 1.0.42 retain the 400 ms inter-course delay and conditional Exam History fetch. Earlier successful sessions have no comparable traces here. Both failing traces share section and position. Neither identifies a request threshold or distinguishes a shared network issue, a portal outage or filtering. Keep safeguards in place pending independent evidence.

### Sync safeguards and optional diagnostics · 29 December 2026

**Decision after participant approval.** Supersede the earlier hold on request changes. Retain the existing two-read ceiling, 400 ms group spacing and full attendance and CIE reads. No additional network retry. Record an interrupted attempt before live navigation. Apply a 15-minute success wait, a five-minute interruption or ordinary failure wait and 30, 60 or 120 minutes for successive connection problems within a day. Explicit denial and rate limiting require at least an hour and pause automatic attempts pending successful manual recovery. Longer observed Retry-After values take precedence. These are local policy choices. No server threshold was measured.

**Implementation.** The foreground opportunity is tied to India midnight and noon windows and a rolling 12-hour interval. The device-wide toggle starts enabled. Scoped timetable hints use imported date ranges and matching course rosters. Current and upcoming coverage lasts 12 hours. Previous week evidence lasts up to seven days. Missing attendance timing bypasses timetable hints. Complete in-scope events and history use 24 hours. Explicit whole-page absence messages can suppress optional reads for six hours or until India midnight. There is no negative cache for transport failures, ambiguous pages or blank HTML. The recognized wording is synthetic and unverified against live pages.

**Offline observation.** An isolated HTTP 500 on an adjacent week should preserve completed data and allow independent events. A regression test caught a broader stop rule. Optional connection loss, timeouts, gateway failures, service unavailability and explicit server delay instructions now stop subsequent optional reads. Hard access denials, rate limits and redirects remain fatal. In-app diagnostics are opt-in and sanitized. A stall marker cannot identify a rendering defect on its own.

### Portal sync warning · 29 December 2026

**Participant report.** On 1.0.40 a completed sync reportedly showed a timetable network warning followed by loss of portal access. Exact wording and server response are unknown.

**Device observation.** Two sync service runs ended within milliseconds of Toast events. The event records did not establish the message text. The main log no longer covered the first run. No live reproduction was attempted.

**Offline evidence.** The 48 JavaScript tests passed. Additional synthetic paired reads using the unchanged 1.0.40 bridge produced the same Timetable (NETWORK) warning for a rejected fetch and an interrupted response body. A blank HTML fixture produced no warning, HTTP 503 produced HTTP_ERROR, and visible 403 and 429 responses stopped the read. These results do not establish the cause of the reported access loss.

**Decision.** Leave request behavior unchanged pending better evidence. Future opt-in diagnostics could distinguish fetch from body failures, record coarse status and timing, and allow review before sharing without retaining portal content or identifiers.

### Accent colours · Final remediation

Phase 6 reported a cache miss after force-stop despite a successful DataStore edit. The original temporary harness was removed, so its precise cause is unconfirmed. Completed selections now wait for outstanding cache writes on the IO dispatcher outside the field lock. The immediate in-memory selection is unchanged. Three isolated process-restart checks on API 37 restored both values and their matching write IDs before collection. Abrupt termination before a save finishes can still interrupt it.

Dark GPA cards use an opaque base and softer highlights to avoid a shadow seam. Onboarding uses the theme focus ring. Unselected swatches receive an edge only when their contrast against the card is below 3:1. Theme edits preserve unrelated validation messages.

### Dashboard UI polish

Share the labelled Back button across dashboard detail pages. The Planner Archive uses the same button for Cancel, with Select all in the header and a counted delete confirmation. A published CIE keeps the component list visible and opens its estimator on demand. The expanded estimator pairs assessments and calculator slots by component key, preserving read-only marks, source maxima and class averages.

Compare attendance against the rounding precision of the displayed portal percentage for the detail note. Keep forecasting eligibility and the attendance target logic in the domain layer. The scrolling chart counts attendance below the course target and Marks below the existing default CIE target (40/50 on the normalized chart). The grade predictor shows the highest grade attainable at the 17.5 SEE pass minimum in the combined chip.

### Accent colours · Settings and app integration

Settings uses a radio group under Appearance. The active name stacks at large text sizes so longer names do not shift the swatches. Inline links and icons use accentText. Filled selections use accent and onAccent. Attendance rings use fixed success, warning and error roles so a red accent cannot make a successful attendance result look like a warning. The reader inherits the chosen preset while keeping its light surface. Portal and session-check windows resolve the preset on creation. Widgets, notifications, launcher, splash, exported documents and semantic status colours remain independent. Planner and Resources vectors map their blue source stroke at draw time.

### Accent preferences · Phase 2.2

Synthetic JVM tests reproduced a missed update when DataStore published before edit returned and a pending selection that failed to reach DataStore on reopen. Controllers now share one current selection per field and store. A matching write ID is accepted during persistence. Older snapshots cannot replace a local selection. Retry transient write failures three times, then retain the pending cache for recovery when observation starts again. A sudden process kill before either store reaches disk can still lose the last change. No palette changes.

### Question papers · POSTFIX-001

The external audit found four synthetic cases where an abbreviated enrollment omitted a number before an academic descriptor. Treat a standalone Roman or decimal part immediately before Lab, Laboratory, Theory, Practical or Project like a final part. Preserve it in initials and disable prefix inference for those subjects. Keep ordinary unnumbered prefixes and branch browsing available.

**Release emulator evidence.** The v1.0.41 offline check passed both Android archive-cache cases and the synthetic Resources flow, including local favourites. The live catalogue, Drive handoff and independent relevance audit remain open.

### Question papers · Final audit phase 3

Saved catalogue replay after the two final fixes reproduced the earlier parser output and 154-row coverage matrix byte for byte. Targeted and exhaustive matching agreed under the same rules. This checks routing consistency only. Android publication ordering and live source drift still require independent verification.

### Question papers · Final audit phase 2 (FINAL-OBS-002)

Publish the atomic listing and verify its device and inode against the written file before refreshing favourites. Keep both steps ordered under the archive mutex. Metadata exceptions cannot roll back a committed listing. Cancellation propagates. A future successful listing write retries format reconciliation. The two stores remain separate.

### Question papers · Final audit phase 1 (FINAL-OBS-001)

The final audit reported that a shortened enrollment title could match a numbered prior subject. A synthetic regression reproduced it. Disable prefix matching for trailing Roman (I, V, X) or decimal part numbers and preserve the entire part in initials. Keep exact titles, existing blank-title handling, reviewed aliases and branch browsing unchanged.

### Question papers · Re-audit remediation phase 5

**Decision.** Route reviewed prior files by successor code too. For direct matches, a branch label alone cannot settle conflicting titles. Check reviewed printed codes against enrollment titles. Accept three exact B.E. listing variants only with the corresponding curriculum title and term (CSE semester 3 CS32 and CSAEC39, semester 5 AL58). Leave unresolved historical code changes available for archive browsing. No general truncation rule or title-only migration.

**Evidence limits.** The original 58 flags include 56 files. None had a matching entry in the saved header review. These three title variants are catalogue inferences pending independent document checks. In particular the AL58 listing from Chemical Engineering now contributes one match each to 15 required-course selections. Review any printed branch restriction before release. The expanded external reaudit was unavailable for this replay.

### Question papers · Re-audit remediation phase 4

**Decision.** Keep per-route atomic JSON files. Stream reads and writes one record at a time, keeping the previous array schema and pre-programme cache fallback. Three workers and a bounded result channel constrain outstanding listing data. Publish the first usable result promptly, coalesce bursts over 100 ms and always publish final state in route order. Reuse normalized titles within a matching pass, reuse compiled patterns and group corrections by route. Prepare groups, filters and search results on the default dispatcher. Do not store a student-specific search index. Discovery continues to persist only public data.

**Tradeoffs.** Individual HTML responses remain byte bounded and decoded into strings. The selected rows are still in memory. Reduced host allocations do not establish Android heap use. No database migration or new Android dependency was introduced.

### Question papers · Re-audit remediation phase 3

**Decision.** Read public markup with a Kotlin scanner that ignores scripts and comments, recognizes class tokens and reordered attributes, and extracts only expected catalogue fields. Require complete course groups, advertised counts, supported programme metadata and unique validated Drive IDs before replacing cached listings. Incomplete directory evidence cannot retire routes. Limit decompressed response bodies to 8,000,000 bytes with strict UTF-8 decoding. Show distinct oversized and incomplete listing messages. Apply reviewed programme corrections to new IDs only for specific page, term, title and code combinations. Refresh saved format metadata from accepted listings while retaining page data and favourites.

### Question papers · Re-audit remediation phase 2

**Decision.** Run optional directory maintenance in the Question Papers screen job after known listings load, regardless of scope. No persistent background service. Public codes and programme labels learned from a listing can guide later routing. Enrollment comparison stays local. Discovery works within the existing programme, department slug and year 1–5/other rules. Curriculum equivalences still require review.

**Scheduling.** Check totals daily, inspect changed departments and reconcile year links weekly even with equal totals. Manual refresh forces directory reconciliation and bypasses cooldowns. Persist pending names, target counts and attempt order across screen visits. Process at most eight department pages and eight additional requested-year listings per pass. Rotate older attempts ahead of recent failures. Failed directory, department and optional listing checks back off for 5 minutes, 15 minutes, 1 hour, 6 hours and then 24 hours. Normal known listings retain their own cache and refresh policy. The directory has no 128-entry truncation. The existing response-size boundary remains.

**Removal policy.** Retire a route only after two complete absence observations at least a day apart. For year pages require the year counts to sum to the directory count. Preserve cached listing files, downloaded documents and favourites. Reappearing links can reactivate routes. Changes to published counts, detection on a later visit and the per-pass bound mean additions and removals are eventually reflected, not guaranteed on the first opening.

### Question papers · Re-audit remediation phase 1

**Reported evidence.** Gemini reported NEW-001–005 and an online-only failure in the synthetic offline Resources test. The audit identified the missing programme on the fixture as the reason the app refreshed it.

**Decision.** Treat optional directory I/O failures separately from listing errors. Keep successful content usable, offer discovery retry when there is no content, and preserve genuine listing errors. Validate stored route identifiers and preference types, mark discovery schema 1, and discard invalid entries. A corrupt year index invalidates learned department counts for rechecking while retaining valid routes and the listing cache. Allow exam labels to wrap, and use each group's actual terms for year-wide code display. Require compatible enrollment titles for reviewed prior recommendations, including shared headers. Accept blank titles, normalized matches, shortened prefixes, initials and the reviewed calculus and physics aliases. A conflicting title can still appear in broader curriculum browsing. Discovery scheduling remains unchanged.

### Question papers · Post-audit changes · 28 December 2026

**External evidence.** Antigravity reported four high, eight medium and five low findings. Its 58 uncertain comparisons involved 56 files, including old groups in which the same code identifies different subjects. The audit sampled headers for the mathematics groups. The individual M.Tech classifications rely on that group evidence. No blanket historical equivalence was inferred.

**Catalogue and relevance.** Keep the current MCA programme at two years. All papers offers Historical year 3 separately. Correct 17 mathematics entries to M.Tech and AR408 to B.Arch by file ID. Include Architecture supporting listings and keep standalone science and humanities departments on their own listings in Branch papers. Add reviewed common and named prior links, repair AL58 and UHV38 titles, and retain the curriculum science cycle when partial enrollment lacks a science code. Required codes can route across departments. Mixed old-code groups still require positive evidence.

**Fetching.** Use the bundled catalogue as the baseline. All papers checks the website directory after loading known pages, normally once per 24 hours or on refresh. Inspect up to eight changed or new departments per pass. Persist public year links and listing codes locally. A discovered route can inform subsequent searches after the listing has been fetched. Keep course matching local. Limit concurrent listing reads to three, disconnect cancelled sockets off the UI thread, and reject missing or inconsistent listing counts before caching. A reshuffle with unchanged department totals may escape discovery. Website markup, new programmes and curriculum relationships still need review.

**Interface.** Use the existing header refresh glyph, a scope menu and extra filter row on small or enlarged layouts, wrapping examination labels, and a shared Drive decision for legacy favourites. Prefer enrolled and curriculum codes on subject cards. No device observations were made during remediation.

### Seven UI changes · 28 December 2026

**Source review and decision.** Credits opens from Marks. Reuse the Settings header with Marks as parent. Keep Profile’s dock behind Settings and share the pill position and stretch with the Scaffold dock. Calculate PDF zoom frames from a single anchor and hold raster resolution until completion or interruption. Choose batch defaults before merging the saved preference. Keep Planner time as minutes since midnight, with 9 AM as the initial picker value for an untimed item. Keep the timetable’s separate 1440 option.

**Portal boundary.** Account changes can be detected after the semester write. Only explicitly recognized pre-save failures receive the unchanged-records pill. Existing failure callbacks, diagnostic data and capture policy remain in place. Gemini’s API 37 follow-up exposed unconditional recovery text that bypassed this distinction. Removed that claim from recovery messages, including generic save failures. The pill alone carries the reassurance. No save or recovery logic changed.

**Device observation.** On the offline API 37 Pixel_6, Monday was already selected with Orientation and the imported classes visible. The redundant accessibility click timed out. The timetable test passed after selecting Monday only when it differs from today and checking the editor’s default course by name.

### Question papers · Phase 4 browsing and formats · 28 December 2026

**Decision.** Keep the existing website as the only catalogue. Default to My subjects when the active profile has courses for the selected branch and semester. Changing to another term or both terms switches personal results to Branch papers. Branch browsing puts recommended groups first and includes the primary archive, so a visible paper need not be a confirmed course match. All papers widens to the programme and study year. B.E. also offers the website’s unclassified listings across years.

**File handling.** The listing filename determines the action. Only PDF files use the native reader and offline download path. Other formats open the website’s file ID through a Google Drive HTTPS link. Favourites retain the format. Legacy favourites without format, local file or page history use Drive to avoid attempting to render unknown files. Extensions cannot verify file content or access permissions.

### Question papers · Phase 3 relevance · 28 December 2026

**Source evidence.** Department headings can combine earlier codes and old-scheme variants. The same code can describe different subjects. The first-year teaching tables describe the 2026 intake. The reviewed 2025-scheme exam headers sometimes name a different set of branches. Keep each paper's printed branch restrictions.

**Decision.** Use Room enrollment only for the active profile and matching branch and semester. Keep normalization, cycle detection, course-code routing and ranking local. Prioritize direct course matches over individually reviewed prior papers for the same subject. Never infer course equivalence by stripping the year. Require enrollment for choices and open electives. Rebuild the offline rules with `python3 tools/archive_curriculum.py <reviewed-export-directory>` from the Phase 1 Curriculum, Headers and First-year CSVs. The rules include 1,471 course rows, 34 cycle records, 33 reviewed prior-paper links and 12 explicit multi-code headers. No tentative semester, disputed heading or year-only row supplies a default recommendation.

**Fallback.** Without reliable enrollment, use applicable curriculum subjects. If no match is available, distinguish the primary semester archive from recommendations. Search and the existing all-semesters filter can still reach other fetched papers. Scope controls and document UI remain in Phase 4.

### Question papers · Phase 2 fetching · 28 December 2026

**Public source evidence.** The Phase 1 website snapshot has 90 populated department/year pages. A departmental first-year URL is distinct from the shared `fy` listing. Some short listings use an already-open course element. A published group can include several codes or semesters. The 62 reviewed 2026 first-year paper headers provide per-file corrections, including two files belonging only to other programmes. No independent Drive crawl is needed for fetching.

**Decision.** Keep the website as the listing source. Cache raw pages as separate lists of paper metadata for 24 hours and apply corrections on read, including offline. The public index is generated with `python3 tools/archive_index.py <reviewed-export-directory>` from the Phase 1 Catalogue, Headers and Code-routing CSVs. Refresh that asset after reviewing new routes or correcting headers. Existing pages can supply new papers immediately on refresh. Old caches without programme metadata are provisional on the original primary page until a successful refresh.

**Scope.** The current screen consumes a branch/year plan and filters semesters locally. Explicit course-code routing, whole-year browsing and unclassified pages are engine options. Do not treat a fetched listing as proof of enrollment, equivalence or applicability. Ranking, enrollment integration, scope controls and document handling remain separate phases.

### First-year question papers · 28 December 2026

**Live source and host JVM check.** Keep the shared [first-year archive](https://msrit-question-papers.vercel.app/?dept=fy&year=1) for supported branches. The debug parser reproduced 49 groups and all 160 Drive links in order. The listing assigns 50 papers to semester 1 alone, 13 to semester 2 alone and 97 to both. The app's download helper returned PDF headers for entries 1, 80 and 160. This check did not exercise Android rendering or validate every PDF.

### Shared DatePicker · 28 December 2026

**Prior emulator evidence.** The v1.0.40 light and dark captures show weekdays touching the first week at 1.6× font. The wrapper imposed 440 dp and disabled input mode.

**Reported emulator evidence.** Antigravity's prior Pixel 6 API 37 run (captures/datepicker-regression/REPORT.md) found zero height change across four-, five- and six-week months after removing the fixed height. The stock input saved invalid dates as month-end dates. At 320 dp the dialog touched both screen edges.

**Reported follow-up.** Antigravity's strict run (captures/datepicker-strict/REPORT.md) confirmed invalid input rejection and equal month heights. Gboard obscured controls on both short configurations. Scaling the entire calendar reduced compact targets to about 39 dp and left little space inside year pills.

**Implementation decision.** Retain Material date state, UTC conversion, strict parsing and the same selectable dates. Render 42 Monday-first cells with fixed weekday labels and six 48 dp rows, using a two-column year list on narrow or large-font layouts. At 320 dp, 12 dp margins leave about 42 dp per day horizontally. Use dialog-specific colours, editable date separators and explicit system bar and IME insets. Allow the whole editor to scroll when the visible area is under 150 dp. Antigravity's adaptive run confirmed equal heights across all eight configurations (captures/datepicker-adaptive/REPORT.md).

**Final interaction follow-up.** The adaptive report found missed taps in the outer margins, one inconclusive Done result with the keyboard still visible, and an unselected Android flag on the visually selected date. The local Compose UI 1.12.1 accessibility delegate maps selection to Android checked state for non-tab roles. The probe did not record that flag. Use selectable cells with a single label, explicitly hide the keyboard and clear focus on Done, and position the dismissal layer outside the padded content.

**Decision · Closed 28 December 2026.** Retain the current calendar and interaction design. Antigravity’s [final offline emulator report](captures/datepicker-final/REPORT.md) confirmed 24/24 Done actions, one live TalkBack focus stop per date or year, correct outside-tap dismissal and zero month-to-month height change in all eight configurations. Planner, Smart Timetable and onboarding passed. No further DatePicker changes are planned. See [testing scope and limitations](TESTING.md#datepicker-final-verification).

### Planner empty states · 28 December 2026

**Participant direction.** Use the supplied clipboard, chai and archive art. Keep the guide in the first To-do row and align the art and title across all three views.

**Decision.** Store the artwork as Android vectors with the original path data, strokes and pivots. Reveal the vector strokes once per view during the Planner session. The guide uses the same card and row geometry as a task and stays outside the Planner data model.

### Dashboard and reader polish · Pass 1 · 27 December 2026

**Participant direction.** Remove the document-wide reader shading, use the standard action blue for the named controls, tighten Resources and Settings, and add one Resources stop to the Quick Tour. Keep the work on the local UI and verify it with synthetic data before the calculator and syllabus passes.

**Decision.** Confine reader blur to floating controls and reserve the Android status inset for legible system icons. Keep question-paper filters anchored to their labels and the profile branch pinned above the alphabetical list. Use the existing sync action and cooldown for Profile, and the existing foreground clock for both the local greeting and the next cooldown check. Reuse the Academics slide for sibling Planner views and reset the destination scroll on explicit sibling switches.

### Targeted PDF and dashboard emulator verification · 27 December 2026

**Emulator observation.** On the read-only Pixel 6 in airplane mode, synthetic PDF pages scrolled behind the top and bottom controls. A tap on a filtered Contents result with the keyboard open could expose the destination page below the previous page while the counter still showed the previous page.

**Decision.** Apply jumps from Contents, Pages and Bookmarks after the navigation sheet gives up text focus and hides. Announce the selected thumbnail as the current page. Read and verify the test-only course index through the normal syllabus reader with a generated three-page PDF. Keep the Profile fixture’s foreground sync window claimed so it can display yesterday’s timestamp without launching a browser session.

**Device observation.** The Galaxy A52s upgraded in place to the local production-signed v1.0.38 build. The first-install timestamp and installed APK digest matched expectations. [Installation record](TESTING.md#v1038-68--local-phone-update)

### Profile, Settings and Resources home · 27 December 2026

**Participant direction.** Simplify the student card, use a relative sync date, and keep hidden published records legible with masked values. Group Settings by purpose, hide its dock, and place the branch and semester selector immediately above the Resources destinations.

**Decision.** Format names and timestamps for display from the existing profile and sync state. Keep the private GPA reveal and reset behavior, and render only mask characters while hidden. Use the existing Settings actions and permission flows in grouped rows. Move the manual update action to Settings under About. Keep Resources context and saved-file behavior on their existing data paths.

### Preview-style PDF reader · 27 December 2026

**Participant direction.** Give PDF pages the width of the reader and float the document controls over the page. Combine course contents, page thumbnails and bookmarks in one navigation panel. Keep the verification run offline and skip Android runtime checks for this patch.

**Source review.** The existing reader renders read-only local PDFs and verifies syllabus editions against their bundled course index. Its library record already keeps favourites, last page and bookmarks independently. Apple’s Preview guide describes revealing controls with a tap, opening thumbnails from the page count and using More for page jumps. Android exposes link bounds and destinations on API 35 and through S SDK extension 13. [Apple’s Preview guide](https://support.apple.com/en-in/guide/iphone/iph7a0cdad0c/ios) · [Android PDF extension reference](https://developer.android.com/reference/android/graphics/pdf/PdfRendererPreV.Page)

**Decision.** Keep the existing PDF renderer, validated course index, search and library records. Place the full-width document beneath the MSRITian glass controls and move Fit, Go to page, info, external opening and the favourite action to More. Render thumbnails as their grid cells enter view. Use the Android link and selection APIs where available and retain the local external-reader handoff on older devices.

### Resources dock, Favourites and PDF controls · 27 December 2026

**Participant report.** The Resources subpages ended in a hard line above the dock. Expanded paper rows had an uneven dark inset. The owner requested Favourites with separate page bookmarks, a clearer Import action and more room in the PDF reader.

**Source review.** The three subpages subtracted the dock inset from the scroll viewport, so the backdrop layer contained no list content behind the dock. The Resources landing page already used the dashboard's scroll-content inset. The PDF reader allocated a second header row on narrow displays and reserved a full-width footer.

**Decision.** Apply dock clearance to the subpage lists' scroll content and retain the keyboard inset on the viewport. Use equal margins and a subtle surface for expanded papers. Merge title variants only where normalised titles, valid course codes and semesters agree, keeping individual PDF keys. Keep Favourites, page bookmarks and imported PDFs independently visible in the same screen. Preserve the existing document records and removal journal. Use a single PDF header with an actions menu and floating page and zoom controls.

### Resources follow-up and sheet polish · 27 December 2026

**Participant report.** Opening the software keyboard clipped the Resources search fields and raised the dock. The Exam type menu opened away from its chip. Pinch zoom jumped, bitmap pages could not select text, deleted imports could reappear, and the Planner restore notice could return after a tab change. The owner asked for a longer neutral header fade, trailing Done actions in three Profile and Settings sheets, and a clearer Quick Tour lens.

**Source review.** The official [EIE year-three scheme](https://msrit.edu/storage/syllabus/eie/be-in-electronics-instrumentation-engineering-year-3-2024-scheme-and-syllabus.pdf) matches the bundled index hash. Its semester tables support the EIE year-three Core, Electives and Labs metadata. Course indexes with no verified classification retain a General section. The Android PDF text layer is available on API 35 and newer or where the S SDK extension is at least 13. [Android PDF renderer](https://developer.android.com/reference/android/graphics/pdf/PdfRendererPreV)

**Decision.** Derive the academic year from the selected semester and retain legacy year-only context in the same catalogue volume. Saved remains independent of branch and semester. Journal pending removals before hiding rows, then unstar or delete the app-owned imported copy after the Undo window. Preserve imported metadata, bookmarks and position during Undo. Keep offline reading on older Android versions with a read-only local PDF handoff for text selection if a compatible reader is installed.

**Decision.** Keep Academics mounted for all three segmented choices and use the same timing for the selection and content slide. The neutral header fade extends to 108 dp while the existing 52 dp action row remains. Clear the Planner restore notice when its tab or page changes. Use matching sheet action typography and trailing Done for Marks calculator, Lab batch and Local backup & restore.

### Dock glass and Credits & GPA colour follow-up · 27 December 2026

**Participant report.** The dock appeared opaque after the redesign. The editorial Credits & GPA layout was approved with the earlier blue finish requested.

**Source review.** Padding the scroll viewport above the dock kept the recorded page layer clear beneath the lens. The theme tint, blur, refraction and movable selection were still available in the dock renderer.

**Decision.** Put the dock clearance back in the scrolling content so the lens can sample the page while the last row can clear the dock. Apply the original tinted surface, gradient, highlight, rim and dark-mode glow to the current Credits & GPA layout.

**Emulator observation.** The baseline dock sample stayed fixed while the synthetic Marks page moved. After the change, the dock sampled moving content in both themes and the last card opened from above the dock. The calculator entry stayed the same measured size in the captured layout and opened in both themes.

### Resources-first navigation and header surfaces · 27 December 2026

**Participant direction.** Use three Resources destinations with a shared academic context. Keep the top bar neutral over coloured content, use the same icon tint during Sync, and emphasize the Credits & GPA entry with typography and spacing.

**Source review.** Branch choices and department URLs come from the [MSRIT department directory](https://msrit.edu/departments). The existing syllabus catalogue supplies mapped PDFs and selected page indexes for EIE, ECE and CSE. Other department rows link to their official pages when an in-app PDF is unavailable. The question paper archive supplies its own department keys and exam metadata.

**Decision.** Use the profile branch and semester when available. Persist missing context selections per account and keep deliberate overrides for a complete profile in the current session. Store only public listings in the archive cache. Keep PDF files, document keys and bookmark records from the previous Library. Version 1 paper metadata remains readable, and new file imports can omit exam metadata. Upgrade legacy bookmark-only syllabus entries in place so the bookmarks remain reachable from Saved. Remove a downloaded archive copy independently of its star and page bookmarks.

**Decision.** A fixed theme surface covers the shared title and action region when collapsed and fades below the header. The large and compact titles take turns as the heading during scroll. The screen viewport ends above the bottom dock, and Planner form pages share the grouped sheet.

**Emulator observation.** Synthetic light and dark header frames retained the theme surface over coloured content. At 160% font scale, the final Academics segment labels and dock labels fit, and the branch selection mark remained visible. The cached paper flow and the version 1 PDF fixture reopened offline with the saved page and bookmark. Full device coverage and live downloads remain open.

### Grouped sheets and capture preferences · 27 December 2026

**Participant report.** The user could not reproduce the earlier Planner Archive return timeout by hand. Its automated reproduction remains unresolved.

**Decision.** Planner and the three Settings tools share a grouped sheet. The restore flow asks for confirmation after file selection, before the existing restore callback. Profile and Settings allow screenshots at the user's request. Login, portal and backup passphrase windows keep their capture protection. The Academics header reserves a noninteractive Sync slot on Resources so switching sections preserves the same dimensions.

### Feathered Gaussian headers · 27 December 2026

**Decision.** Use a 22 dp Gaussian backdrop on hardware-accelerated Android 12+ with a 65% light or dark tint. Mask the backdrop from 36 dp to 62 dp, keeping the title, action hit areas and 52 dp row unchanged. Android 11 and software rendering use a masked surface. Bottom navigation retains its existing lens.

**Device observation.** Compared the Galaxy A52s frames with the earlier glass and uniform Gaussian variants. Chart and task labels no longer compete with the collapsed title, and the content blends into the bottom edge. The secure Profile screen was tested by interaction only.

### Resources and Home · 27 December 2026

**Physical follow-up.** The Galaxy A52s saved a synthetic PDF through Android DocumentsUI and returned identical bytes. Expanded and pinned header actions worked in both themes. Visual inspection of 18 synthetic Home, Academics and Planner frames showed the blur and centred collapsed titles, with some underlying text still legible through the Academics and Planner bars, especially in light mode. Consider a stronger backdrop for title contrast. Profile retained its secure window. Static samples cannot establish animation frame pacing.

**Device observation.** On a Galaxy A52s running Android 14, the debug app could retrieve the public EIE syllabus and a public question paper without student credentials. Indexed syllabus search worked on API 34. The saved paper reopened from local storage and the app detected a duplicate. Keep live archive checks opt-in because remote listings and download links can change. These observations do not establish future link availability or search coverage for unindexed PDFs.

### Specialized portal CRNN OCR · 26 December 2026

**Local evaluation data.** The user-supplied 112-image local crop dataset stays private outside the repository; no real CAPTCHA images, labels or identifiers are committed. Offline experiments ran in a separate local workspace. Synthetic training and evaluation images came from a local generator covering the observed 31-character alphabet and, to exercise the full output alphabet, all 36 alphanumerics with varied fonts, noise, lines, rotations and contrast.

**Model and preprocessing.** A compact `SecurityCodeCRNN` (about 1.04M parameters: CNN + BiLSTM + CTC) predicts 37 classes (CTC blank followed by `A-Z0-9`) from fixed input `[1, 1, 64, 224]`. The app feeds the existing tight center crop (4.5% horizontal, 12% vertical margins), Lanczos-3 resized to height 64 preserving aspect ratio, ITU-R BT.601 grayscale in `[0, 1]`, then right-padded with white (`1.0`) or truncated to width 224. The INT8 ONNX export is bundled at `app/src/main/assets/ocr/portal_crnn_int8.onnx` (`1,066,035` bytes; SHA-256 `f83a18ff19ba7f9b67aadb8e0aee8379210bd869266b45057a1a1e0ac6737b2f`). The former DdddOCR assets (`common_old.onnx`, `common_int8.onnx`) and their `DdddOCR.txt` license were removed when the app moved to the CRNN-only pipeline, so the only bundled OCR weight is this `1,066,035`-byte file.

**Offline results.** Five-fold out-of-fold fine-tuning on the private 112 crops reached `111/112` exact with one substitution error and zero abstentions; the final model trained on all crops plus synthetic data scored `112/112` in sample. The INT8 ONNX export matched the FP32 export on those 112 crops (`112/112`) with `99.952%` argmax agreement and maximum logit difference `0.2928`; CPU latency in the Python ORT baseline was about `4.8 ms/image` with two threads. On held-out synthetic all-character tests the final INT8 model scored `199/200` on a mixed 31/36-character set and `198/200` on a full-36 set. These are offline crop results, not Android or live-portal accuracy.

**Deployed decision policy.** The app uses the tight-crop CRNN alone, removing the previous full-frame/dual-view four-run consensus and both below-described DdddOCR verifier models. It accepts a valid 5-character `[A-Za-z0-9]{5}` CRNN reading at confidence `>= 0.98`; if the primary crop is invalid or below that threshold, it may retry at most once on the contrast-normalized crop and keeps the higher-confidence valid reading, otherwise abstains for manual entry. A wrong CAPTCHA submission only fails the sign-in attempt and falls back to manual entry, so the extra `26 MB` of DdddOCR assets and the false abstentions they caused were not worth keeping for a small reduction in wrong accepted readings. On the 112-crop out-of-fold predictions this CRNN-only policy produced `109` exact, `1` wrong and `2` abstained; re-running with the final model (trained on all 112 crops, so in-sample) returned `111` exact, `0` wrong and `1` abstention. The `0.98` threshold is provisional from a small out-of-fold confidence distribution and still needs validation on more real crops. Saving later native samples as `160×56` JPEG matched the portal bytes and became the preferred format over the earlier Safari screenshot crops.

**Fresh local real-sample check · 27 December 2026.** On 14 fresh real portal full-frame PNGs supplied locally (no duplicate hashes against the 112 training crops; labels kept in memory only), the then-deployed CRNN + DdddOCR policy accepted all 14 and scored `12` exact, `2` wrong, `0` abstained. The CRNN-only policy would have accepted the same 14 with the same `12` exact / `2` wrong result because both wrong readings exceeded `0.98`; the DdddOCR verifier did not reject them. FP32 and INT8 models agreed on all 14, so quantization was not the cause. Both errors were single-character substitutions with CRNN confidence `0.9898` and `0.9916`, and both bundled DdddOCR crop models also agreed with the wrong reading, so the former agreement policy could not reject them. One error involved a character outside the 31-character set observed in training; the user later reported that portal CAPTCHAs do not use `0/1/I/O/Q` (so that filename label may have been a transcription error). The other error involved the observed alphabet. Assuming the filenames are the true labels, this small fresh set does not support treating the out-of-fold estimate as live accuracy. Before live auto-submit is relied on, collect more fresh samples and retrain or evaluate independently seeded checkpoints; the `0.98` threshold was insufficient for these cases.

**Native portal-size check · 27 December 2026.** On `100` manually saved native `160×56` JPEG portal images supplied locally (direct browser image saves, unique hashes, no duplicate hashes against the 112 training crops, all distinct 5-character labels, same 31-character alphabet as the training set, labels kept in memory only), the offline Python ORT replica scored the deployed CRNN-only policy `100` exact / `0` wrong / `0` abstained, with primary confidence minimum `0.9805`, median `0.9934` and maximum `0.9999`; every reading cleared `0.98`, so no contrast retry was needed. The user reports that portal CAPTCHAs do not use `0/1/I/O/Q`, so the observed 31-character set is treated as the effective alphabet; the model still keeps 37 output classes because synthetic pretraining exercises the full `A-Z0-9` set. The former hybrid policy scored `99` exact / `0` wrong / `1` abstained before it was removed. These are native bytes matching the size the app receives, unlike the `322×114` Safari screenshot captures used for the 112-crop training set; this remains a local, user-labelled sample rather than a live-portal outcome.

**Second native portal-size check · 27 December 2026.** On another `100` fresh native `160×56` JPEG images (unique hashes, no overlap with the first native batch or the 112 training crops, distinct 5-character labels, same 31-character effective alphabet, labels kept in memory only), the original evaluation reported `2` CRNN errors, one of which was traced to a filename transcription error that the user corrected after inspecting the two flagged files. On the corrected labels the deployed CRNN-only policy scored `99` exact / `1` wrong / `0` abstained; the remaining error is a single-character substitution with confidence `0.9935`, on an image the user reports has an ambiguous first-character pair. Primary confidence minimum was `0.9842`, so no contrast retry was needed. FP32 also scored `99` exact with `100/100` INT8–FP32 prediction agreement, so quantization was not the cause. The former hybrid policy scored `98` exact / `0` wrong / `2` abstained: its DdddOCR verifier rejected the single wrong CRNN reading but also caused false abstentions. Across both native batches (`200` images), the deployed CRNN-only policy scored `199` exact / `1` wrong / `0` abstained; the former hybrid scored `197` exact / `0` wrong / `3` abstained. A confidence threshold of `0.995` would have rejected the wrong native result but also abstained on 52/100 of the second batch, so the `0.98` threshold does not cleanly separate this error, and the compact local model remains preferable to the two extra `26 MB` verifier assets given that a wrong CAPTCHA submission just falls back to manual entry.

**Native-format retraining check · 27 December 2026.** Five-fold fine-tuning from the bundled checkpoint mixed native real crops, native-size augmentation and synthetic `160×56` JPEG images saved with the portal's JPEG quality (`80`, 4:2:0) then cropped through the same center-crop path. Out-of-fold on the corrected 200 native images it scored `199/200` exact with the same single remaining error as the existing model (`199/200`), and a fixed `300`-sample native-format synthetic check scored `300/300` for both old and fine-tuned folds. Confidence did not improve clearly: minimum correct confidence `0.9705` for the fine-tuned folds vs `0.9799` for the existing model, median `0.9949` vs `0.9939`, and the remaining wrong reading's confidence `0.9834` vs `0.9931`. Because the retrain did not clearly beat the current model, the bundled `portal_crnn_int8.onnx` was left unchanged; the fold checkpoints remain local experiment artifacts only. Separately, the deployment policy was later simplified to CRNN-only as recorded above.

**Privacy and integration.** Recognition remains local and in-memory: one OCR attempt per sync session, no retry loop, no logging or persistence of images or guesses, explicit `System.loadLibrary("onnxruntime")`, ONNX telemetry initializer removed from the manifest and `setTelemetry(false)` retained. Offline API 37 ARM64 `Pixel_6` emulator instrumentation verified the bundled ONNX Runtime path on synthetic PNG/JPEG/faint fixtures; live `parents.msrit.edu` and physical-device checks remain unverified. The packaged OCR assets now total only the `1,066,035`-byte CRNN model after removing both DdddOCR models and their license.

## Resources phases 3 and 4 · 26 December 2026

**Public source review.** [MSRIT Central Library](https://www.msritlibrary.org/) links to the [question paper archive](https://msrit-question-papers.vercel.app/). Public listings group papers by subject and may list several semester numbers, historical codes and exam labels. The library links to Google Drive. The listing is HTML and its structure or availability can change.

**Decision.** Use on-demand department and study-year requests with a shared first-year listing. Apply search and filters locally. Keep course rosters and portal data off these requests. Show original references when reviewing metadata. Restrict PDF downloads to the two observed HTTPS Drive hosts with bounded redirects and a 50 MiB limit. Keep browser links and local PDF import available for missing listings, unsupported programmes and Drive confirmation pages. Use the same reader for saved papers and syllabuses. A changed syllabus clears stale page references after successful replacement and keeps its favourite.

**Host observations.** The parser returned 243 second-year EIE and 160 shared first-year listings. Compiled JVM network code returned 371 third-year CSE and 184 fourth-year ECE papers. A sample EIE Drive download matched the library link byte for byte. No Android runtime or student portal was used for these checks.

## Dashboard surfaces and scroll titles · 26 December 2026

**Design decision.** Use the requested light and dark neutral roles across Compose, launch windows, dialogs and widgets. Disable Material tonal elevation. Keep accent colours, illustration colours, search highlighting and glass effects. Printed academic reports use the light palette.

**Source review.** The main tabs share a vertical scroll container. Measure each title and its original actions separately so the optional semester banner can scroll away first. Move the same actions into the compact header and sample a separate page layer with the existing navigation glass. Home retains the greeting at rest and uses “Home” when collapsed. Existing pull-to-refresh eligibility, Week and Resources action visibility, nested pages and guided-tour behavior are unchanged by design. No runtime observation was requested.

## Resources phase 2 · course links and reader

**Public PDF review, 26 December 2026.** Eleven distinct URLs in the three BE catalogues yielded ten unique files. The first-year copies are identical. Extracted 277 course headings using PDFKit, checking codes against pypdf text. PDF positions can differ from printed numbers. ECE third year has two different subjects under ECE642 on PDF pages 65 and 67.

**Decision.** Match whole course codes within the study year, preserve scheme digits and offer a choice for ambiguous matches. Verify the downloaded SHA-256 against the index before jumping. In assets/syllabus, courses.txt groups PDF positions, codes and titles under document ID and digest. Each .idx maps lowercase ASCII alphanumeric words to one-based page numbers, sorted and deduplicated. Regenerate and review both when changing a PDF. Multiple words intersect on a page. No query or roster goes to the website. [Android PDF search](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page#searchText(java.lang.String)) adds on-page highlighting and unindexed document search on API 35+. Older devices use the bundled search index for known editions. Saving a separate copy uses the system document picker. Sharing grants read access to the chosen document.

## Resources phase 1 · 26 December 2026

**Public source review.** The MSRIT [EIE](https://msrit.edu/departments/electronics-instrumentation-engineering), [CSE](https://msrit.edu/departments/computer-science-engineering) and [ECE](https://msrit.edu/departments/electronics-communication-engineering) BE tables list one PDF per study year. EIE uses batch labels, CSE shows 2026–2027 and ECE repeats 2026. ECE first year currently points to the EIE first-year file. No expiry schedule is established.

**Decision.** Bundle those twelve references and request public PDFs only on user action. A failed PDF read allows one lookup on the department page and one attempt at a changed official syllabus path with the same year column and edition. Layout changes and new editions may need a catalogue update. Stage downloads privately, check the first page with Android's PDF renderer and atomically replace only on success. Store documents independently of accounts, portal imports and backups. Course indexing and question papers remain future work.

**Background sync decision.** Keep sign-in and manual verification foreground-only. A private data sync service promotes the existing process during account verification, reads and saving. The activity retains the private browser session. Cancel targets the current attempt through its existing cancellation path and is unavailable during commit. No new requests, credentials, persisted portal sessions or automatic restarts. Task removal, process death and Android restrictions can interrupt a sync. Notification visibility requires system permission. The updater keeps its separate resumable transfer and verification path.

**Emulator observation.** A synthetic delayed read completed after Home. A second read cancelled via the notification after Home left the pending account uncommitted. Physical device power management and live portal behavior remain unverified.

**Sync reliability decision · local changes.** The participant could not distinguish access denial from rate limiting. Neither cause is confirmed. Use manual redirect handling without following redirects. Keep access, rate, verification and redirect stops fatal. After verified course reads, stop further optional traffic on a connection failure or individual timeout and preserve completed sections. Apply the same five-minute wait to failed live attempts separately from successful import times. Overlap local cache checks with verification. For a matching account, explicit term and roster, reuse complete current timetable coverage for one hour and event coverage and exam history for six hours. Missing timing evidence bypasses the timetable shortcut. Cache misses use the normal request path.

**Mac session check · 26 December 2026.** Playwright launched installed Chrome in a fresh context. The participant reported a third-party app restriction directing them to Chrome or Safari. The test was stopped before dashboard detection. No six-hour interval started. The cause of the restriction and session lifetime remain unknown. Use a manual browser session for a baseline.

**Participant report · portal access.** A 1.0.29 read also stopped at Timetable 10/10. The user reported being flagged when opening the portal afterward. The exact warning and cause are unknown. Source review shows at most one timetable landing request and two distinct adjacent weeks per semester read. Missing data does not trigger an indefinite retry. Redirects and network failures stop the read. A new manual sync can repeat earlier requests because the cooldown tracks successful saves.

**Participant report · late sync failure.** Repeated REDIRECT_OR_NETWORK at READING 10/10 on 1.0.29 over two to three days, followed by success on 1.0.30. Source review confirms the network failure policy is unchanged. Exam History runs after course reads when linked and its stage falls back to READING in error details. This is a possible explanation only. No failing request was captured.

## 1.0.30 (60) · Background updates

**Source review.** The former download lived in the activity ViewModel and removed unfinished files. Android documents the [data sync foreground service type](https://developer.android.com/develop/background-work/services/fgs/service-types) and [notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission). An app can run a foreground service when notifications are denied. The notification drawer may hide progress.

**Decision.** Start a private data sync service on user request. Retain a bounded partial APK in private cache keyed by release version, size and SHA-256. Reissue the original GitHub request with a range after interruption. Append only on an exact partial response, restart on full response, and reject inconsistent ranges. Four delayed retries cover temporary I/O failures. Pause and process recovery retain release metadata for resumption. Cache eviction can require restarting. Force-stop and platform limits can interrupt work.

Before promotion into the FileProvider directory, verify the entire file size and digest, then require the installed package name, increasing version code, matching release name and identical nonempty signer set. Only the user can launch installation. Keep the rolling automatic check interval unchanged.

## Attendance reliability · local development

**Participant report.** A semester read stopped at ATT_DUPLICATE. The supplied portal view shows both identical and mixed-status units sharing a time range. Published section counts include repeated rows. The user confirmed that the portal only publishes Present and Absent. Only these full labels are accepted, ignoring whitespace and case. No student records or images are included here.

**Hypothesis.** A combined class may represent multiple periods. The view does not establish how many periods a duration represents or whether faculty made an error.

**Decision.** Keep each published row. Compare section badges when present, isolate recognized malformed components and keep account, roster, semester, size and network failures terminal. Previous rows may disappear only in a scoped full-roster import with nonempty badge-verified detail and a compatible dashboard percentage, including rounded and truncated integers. Preserve the previous history on unexplained loss. Do not invent attendance statuses or weights.

**Timing.** Keep existing clock corrections. For other reversed unmarked intervals, require a unique 50, 55 or 110 minute pattern across three other dates with the same weekday and start. Two dates suffice with a matching timetable entry. Conflicting ends or explicit clock markers prevent inference. Retain the date and status even when the time is unresolved. No new network requests, retries or delay changes.

## 1.0.29 (59)

**Participant report.** A manual refresh on 1.0.28 exposed portal pages during sync. Phone logs showed a separate SurfaceView in the refresh activity. The logs did not capture what was on screen.

**Decision.** Configure GeckoView to use TextureView before attaching the floating browser. Its content inherits the hidden decor's alpha while the window keeps input focus. Keep the same session for manual verification. Full-screen onboarding and existing verification safeguards are unchanged.

**Device observation.** Synthetic refresh on the Galaxy A52s used a TextureView with no separate SurfaceView. Android delivered the edge gesture during sync. The same texture was present when secondary verification revealed the portal.

## 1.0.28 (58)

**Device observation.** On the Galaxy A52s running Android 14, the 1.0.27 refresh activity had no focused window during Back attempts. Android recorded an input dispatch timeout. Removing the non-focusable flag alone left the zero-alpha window without input focus in a synthetic test.

**Decision.** Keep the translucent refresh window focusable, hide its content and pass touch through to the dashboard. Forward committed Back to dashboard navigation. Reserve cancellation for the separate glass × until saving begins. Skip the five-minute account timer only for a pending login. Keep the recorded success for ordinary resyncs.

**Verification.** The Android 14 phone granted focus when only the content was hidden. A synthetic sync continued through a SystemUI edge swipe from course detail to the list and standard Back to Home. Tapping × stopped the refresh. Android recorded a Back callback for the refresh activity and no test-app ANR during these checks.

## 1.0.27 (57)

**Decision.** Combine the unpublished changes with a separate What-if simulator card. The attendance goal and simulator share the same local counts. GPA marks and grade shortcuts require a credit selection for that subject. Explicit zero is a selection for a non-credit subject.

**Source review.** The floating sync pill previously installed a Back handler above the page handlers. Limit cancellation to Home and the explicit cancel control. Forward Back from the transparent refresh window to the dashboard while the browser is hidden. Keep visible portal interaction separate. A pending tour invitation now survives a failed initial attempt and is consumed when shown for the imported profile.

**Emulator evidence.** Synthetic failed sign-in followed by retry and reopening offered the tour once. The API 37 emulator reported gesture mode but SystemUI reported its edge handler detached and disabled. A synthetic edge swipe did not return to the list. Physical gesture behavior remains unconfirmed.

## Phase 2 · local 1.0.26 (56)

**Source review.** Account setup previously persisted a reusable identity before the portal confirmed it. The reminder receiver also trusted an account ID in preferences. The new gate keeps a fresh attempt in memory and publishes credentials only after a matching verified import. Existing encrypted logins remain usable offline, including older installs for which past verification cannot be reconstructed. The existing five-minute sync cooldown still applies.

**Retention decision.** Sign-out keeps local records. A separate erase action would require fresh authentication, a confirmation identifying the account and all affected semesters, and recoverable deletion across Room, credits, preferences, change history, reminders and widgets. It could not revoke files saved elsewhere. This phase assesses that option and leaves deletion out of sign-out.

**Backup decision.** Keep the original envelope, read both payload versions and support explicit replay after interruption. See [coverage and merge rules](DATA_SCHEMA.md#local-backup-coverage). No live portal assumptions are needed for this change.

**Synthetic emulator observations.** After sign-out, re-entering an account left the dashboard locked. A completed synthetic identity check and import restored offline access. A separate forced process restart discarded an unverified attempt and retained an existing signed-in account. Replaying an interrupted backup on a fresh database completed the missing stores without duplicating plans or classes. These checks used fictional data on API 37.

## Local revision · 1.0.26 (56)

**Owner decision.** Keep the unpublished version and code. Recovery is opt-in, temporary and count-based. It converts up to the existing elapsed absences into projected presents at a fixed conducted count. Only future misses increase that count. The target calculation uses recovered counts, and disabling recovery clears the adjustment. No calendar, Room or portal record changes.

**Timing inference.** Attendance and timetable now share interval parsing. In addition to mixed-clock afternoon corrections, infer 09:55–10:50 for unmarked 09:55–09:50 and 15:35–16:30 for unmarked 03:35–04:30. These are inferred scheduled periods, not confirmed teacher corrections. Explicit AM/PM and valid 50-minute periods retain their source interpretation. Other reversed intervals still fail validation.

**Synthetic checks.** Both parsing paths agree on the observed interval patterns. Recovering two absences from 10/15 gives 12/15 (80%). One future miss then gives 12/16 (75%). Over-recovery is rejected.

## Events cross-check · 1.0.26

**Browser observation.** The visible calendar parsed as AVAILABLE with semester and both date bounds detected. Fourteen matching title lines corresponded to 18 dated entries, including two titles with three dates each. All dates fell within the calendar bounds. Storage and rendering were not checked.

## Exam history cross-check · 1.0.26

**Browser observation.** The parser recognized the overall CGPA and all four visible periods, including SGPA and earned credits for each. Three periods provided a numeric CGPA. The first displayed period had a blank CGPA label before its course table. Preserve that null. This page check did not test storage or app rendering.

## Timetable cross-check · 1.0.26

**Browser observation.** The visible schedule repeats 09:55–09:50 between periods ending at 09:55 and starting at 11:05. Three other day tables show 09:55–10:50. The schedule also contains 15:35–04:30 immediately after a period ending at 15:35.

**Source and inference.** Timetable tryTimeRange rejects both intervals. The schedule supports 10:50 and 16:30 as likely ends but is itself inconsistent. It cannot independently confirm every attendance correction.

## Follow-up · 1.0.26 courses four through ten

**Browser observation.** Individual time checks passed for courses 4–10. Course 9 included one unmarked 03:35–04:30 interval parsed as morning and one mixed-clock interval corrected to 15:35–16:30. All 45 course 10 intervals passed, including 11 lasting 50 minutes and 15 lasting 55 minutes from the same 09:00 start.

**Hypothesis.** The unmarked course 9 interval may be afternoon. Keep it flagged for review. Course 10 shows why a start time alone cannot determine duration. These checks did not validate full imports.

## Follow-up · 1.0.26 course three

**Participant report.** Sync reached course 3/10 and stopped with ATT_TIME_ORDER.

**Browser observation.** Replaying the visible attendance time column through the local parser rejected 16 of 41 intervals. All 16 ended five minutes before their morning start. Twelve valid intervals with that start lasted 55 minutes.

**Hypothesis.** A one-hour end-time error would explain the pattern. The start could also be wrong. The afternoon inference does not apply. Confirm the scheduled period before inferring a correction.

## Current decision · 1.0.26 local update

**Decision.** For attendance only, infer PM for an unmarked end in hours 1–11 after an unmarked 24-hour start from 13:00 onward when the result is exactly 55 or 110 minutes. This inference fits the observed rows. Other reversed ranges remain invalid.

**Synthetic verification.** The regression failed before correction and passed afterward. Duplicate detection runs after correction, and explicit AM/PM markers prevent inference.

## 1.0.25 local diagnostic

**Device observation.** An authorized sync on Galaxy A52s, Android 14, reproduced Attendance 2/10 with ATT_TIME_ORDER after the in-place update. Both times parsed, but the end was less than or equal to the start. No raw row was collected.

**Browser observation.** A subsequent authorized read of the time column found four of 46 ranges with a 24-hour afternoon start and an earlier, unmarked end. The same page also contained 14 instances of the 24-hour equivalent for one of those ranges.

**Hypothesis.** Mixed clock notation explains all four failures. Interpreting the end as PM yields 55 or 110 minutes. Preserve validation until a narrow correction is tested. Do not drop classes.

## 1.0.24

**Participant report.** Attendance failed with `INCOMPLETE_DATA` at 2/10. **Device observation.** USB checks confirmed Android 14 and 1.0.24 (54). **Source and synthetic checks.** Progress precedes the second attendance request. Empty records, duplicate slots, an unsupported status and an extra row cell each triggered the same parser exception. The bridge also maps some response validation failures to this code. The actual cause remains unknown. Keep validation intact pending evidence from the failing response.

**Owner decision.** The small pilot group can reinstall. Replace the former debug signing identity directly with a dedicated production key. Keep the production package ID, retire the local debug signing option and require the same production certificate on future releases. No rotation or transition release. This supersedes the earlier continuity requirement for 1.0.23.

**Local verification.** The new certificate was verified against the APK and independently encrypted recovery copies. macOS reported the iCloud Drive backup uploaded. On an offline ARM64 API 37 emulator, Android rejected replacement of the legacy installation, accepted a clean install and preserved the first-install timestamp on a same-key upgrade. No public release was made. See [release instructions](RELEASE.md).

## 1.0.23

**Participant report.** A student could not screenshot a failed sync. The cause of the sync failure and its connection to course count remain unknown.

**Owner decision and source review.** Allow capture on the dedicated sync error screen and provide a copy action. Semester confirmation shares the failed state, so enable capture only after rendering the sanitized error. Keep the portal, confirmation, cancellation and retry protected. Show the course position when available. A position identifies the current course, not a count of successfully saved records.

### 1.0.23 distribution review

**Artifact observation.** The [published v1.0.23 APK](https://github.com/avinavkaushal/MSRITian/releases/tag/v1.0.23) digest from GitHub matches the archive recorded in TESTING.md. The archived APK has debugging disabled. Its signing certificate and package ID match those of a fresh local debug build. The release contains eight fictional pages under `assets/sync_demo/`. The instrumentation folder `assets/synthetic/` is absent. Earlier statements about excluding synthetic pages need this distinction.

**Source review.** The in-app updater requires identical current signer sets. Changing the certificate without a transition would make the updater reject the candidate. The review did not establish key backup status or test an installer transition. No change to signing or distribution was made.

**Phase 1 local changes.** Give debug builds a separate package ID and keep both fixture directories in the instrumentation APK. The local unsigned compact build passed the [packaging checks](RELEASE.md). Keep signing continuity and production suitability separate. The verifier warns on the historical debug certificate and rejects unknown signers. Secure key recovery remains unconfirmed.

**Emulator observation.** On disposable ARM64 API 37, archived 1.0.21 and 1.0.22 each upgraded to 1.0.23 by ADB with the first-install time retained. The two package IDs and their widget registrations coexisted. Cancelling the Android update dialog kept 1.0.22 installed. Subsequent APK opens through Downloads returned to the file list, including on a second emulator. The cause remains unknown. These tests did not exercise the in-app updater or establish record retention across a production upgrade.

## 1.0.22

**Source review.** Manual and foreground sync use private GeckoView. Daily foreground windows start at midnight, 6 AM, noon and 6 PM IST. The app reads up to two academic pages at a time and waits 400 ms between groups. Saved secondary verification waits three seconds before a single submission. The external browser fallback is for viewing only. See [Architecture](ARCHITECTURE.md) and [Privacy and security](SECURITY.md).

**Participant report.** The owner reported a complete Android semester import. This does not establish institutional endorsement or iPhone compatibility.

**Owner decision · local 1.0.22.** Keep the existing foreground-only sync checks and per-account attempt marker. Change only the opening label in the floating pill to “Syncing…”. The full-screen flow keeps “Signing in…”. Source review found one success haptic when “Updated” appears, with dismissal after 900 ms.

**Source review · app updates.** The public GitHub latest release for v1.0.21 included a SHA-256 digest and a versioned APK. Check stable releases independently of private portal sessions. Require a user action before downloading and Android confirmation for installation. People on 1.0.21 and earlier must install 1.0.22 manually to receive future in-app update prompts.

## Historical evidence and decisions

Entries describe the builds under review at the time. Later decisions supersede earlier experiments.

### Embedded pilot · 13 December 2026

The participant reported HTTP 403 on the Galaxy A52s and a message directing them to Safari or Chrome. The message was not independently inspected. No authenticated import was established. Version 0.3.1 used the browser for viewing and synthetic pages for demonstrations.

### Better University review · 13 December 2026

The participant reported that MSRIT Social was failing. The [public API documentation](https://api.university.nawaablabs.com/api/docs) describes a push-only desktop session for existing accounts after a first successful scrape. It documents no third-party read or refresh operation for academic records. The [client repository](https://github.com/Nawaab-Labs/university-social-apps) describes foreground retrieval on a desktop using installed Chrome, with a separate optional upload. The repository lists mobile clients as future work. Its [license](https://github.com/Nawaab-Labs/university-social-apps/blob/main/LICENSE) excludes distribution and derivative works from the grant.

The public documentation and [feature switches](https://api.university.nawaablabs.com/api/feature-flags) responded during review. Enabled job processing and outage handling suggest queued retrieval, but establish neither mobile behavior nor service health. No account, portal login or authenticated request was tested. Keep live integration disabled. Reconsider if a supported student-authorized read and refresh interface becomes available.

| Question | Evidence | Consequence |
| --- | --- | --- |
| Who can view the records? | The [public portal](https://parents.msrit.edu/newparents/) identifies RIT students and their parents as its audience. The [institute’s proctorial system page](https://msrit.edu/student-life/proctorial-system) describes account-based attendance and CIE viewing via Contineo. | A student can test their own normal browser session. No institutional endorsement of MSRITian is established. |
| What can be seen before login? | The public page shows a USN field, password/date selectors, and a five-character security-code prompt. The brief identifies DOB as the password and describes a second challenge after sign-in. | The second screen, accepted inputs and challenge frequency have not been independently observed. |
| What is the attendance threshold? | The [login notice](https://parents.msrit.edu/newparents/) gives 85% for CIEs and SEE. The [institute](https://msrit.edu/student-life/proctorial-system) describes attendance per subject. | Start the prototype at 85%. Store the applicable threshold per course. The college’s published eligibility result remains authoritative. |
| Is there an integration policy? | Reviewed the login page including its Terms of Service and Privacy Policy links, institute SIS and IT information, and [Contineo’s public product information](https://contineo.in/). The rendered footer links led back to the login page. Targeted public searches for API, export and third-party integration yielded no applicable terms or developer contract. | The absence of published guidance leaves permission unresolved. Private integrations or policies may exist. |
| Can Android display the portal? | The proof of concept opens the fixed HTTPS address in the phone’s default browser. Android also provides a separate [WebView facility](https://developer.android.com/develop/ui/views/layout/webapps/webview). | Browser testing is possible without exposing the page to MSRITian. Embedded WebView permission,|

Only the public landing page and published documentation were consulted. No login submission, authenticated navigation, endpoint discovery or retrieval of academic records took place during public research.

## Data availability

The attachment supplied a textual description of screens. The following is a field inventory to verify on-device, not an inspected authenticated schema.

| Area | Reported in the brief | Still to establish |
| --- | --- | --- |
| Profile and courses | Profile, course names and codes, semester context | Availability of section, credits, course type, stable identifiers and optional fields across semesters |
| Attendance | Reported percentage, present/absent counts, session date and times, attendance status, courses below 85% | Whether conducted count is explicit, corrections, duplicate slots, treatment of labs, cancellations and unequal durations |
| Assessments | Test and assignment/quiz labels, scores, maxima, occasional class average, final CIE and examination eligibility | Publication markers, how blanks differ from zero or inapplicable items, course-specific maxima, weighting and reliable history |
| Freshness | Dashboard last-updated date | Time zone, precision, coverage and lag. Record a date as a date until greater precision is established. |
| Export | The student has seen no export control | Whether the office can provide a student-initiated export and grant local reuse |

A 110-minute slot carries no implied weight of two. Ask about the counting convention for theory and labs separately. The participant described a final CIE shown alongside individual component scores. This observation does not establish a calculation scheme. Preserve the final, maximum and components independently. A successful observation of one course establishes the display for that course only.

## Session evidence

| Scenario | Evidence on 13 December | What remains to measure |
| --- | --- | --- |
| Reload after authentication | Participant reports staying signed in after refreshing on the A52s | Duration and server expiry remain unknown |
| New login | Student reports a four-digit parent-number or ABC ID challenge on each new login | Record whether the challenge is shown, without recording the value |
| Close and reopen browser | Student reports it appears to require login again | Distinguish closing a tab, dismissing Recents and stopping the browser process |
| Dashboard → course → back | Included in the participant exercise; course-to-course navigation was not reported separately | Independently distinguish fresh navigation from a restored page |
| Home → foreground | Participant reports staying signed in after pressing Home and returning on the A52s | Background interval was not supplied |
| Reopen MSRITian and tap portal again | Participant reports Chrome opened a new login tab; the prior tab remained visible | Opening the fixed entry URL is reproducible user navigation, not evidence that a prior session expired. Termination of the MSRITian process was not confirmed. |
| Force stop Chrome and reopen via launcher | Participant reports a new tab opened again and fresh protected navigation in the original tab required login | Reauthentication was necessary in this trial. Its cause and the server timeout are unknown. |
| Idle expiry; explicit logout | Idle interval unmeasured; original tab already required login before logout could be checked | Timed observations during normal use; fresh protected view after a separate explicit logout |
| Android WebView | Participant reported HTTP 403 with a browser-only message | Embedded access blocked. No retry. |

The launcher was installed and cold-launched on the Galaxy A52s at API 34. An API 37 emulator independently verified the exact URL handoff to Chrome and return to MSRITian. Neither launcher test establishes an authenticated session. Actual session expiry is unknown. A cached Back screen can look signed in after server expiry. Use a normal protected navigation for each observation. The [participant worksheet](TESTING.md) captures categorical outcomes only.

**Implication for reconnect UX.** On this Galaxy, tapping the launcher again opened another Chrome tab. For a student returning to a session, direct them to the existing browser tab first. A future dashboard should expose a user-initiated portal action and keep showing cached records on launch.

## Acquisition decision before Phase 2

**Product requirement.** The owner reports no universal export and no authorised API. A new user must be able to populate courses, attendance and CIE without transcribing them. Manual timetable entry is acceptable. The 0.2.2 prototype reads bundled synthetic pages. The official portal still opens separately for manual viewing. Existing personal records should survive the transition to an importer.

The participant reports no authorised API or universal export. The owner declined page-file import. Browser sign-in permits manual viewing and provides no academic data return channel to this app. Direct sync depends on the portal operator enabling a supported read-only route. Reassess scope, rate limits and field coverage if such a route becomes available.

## Privacy and architecture

A browser handoff keeps credentials, challenges, cookies and protected pages in the browser. Sign out using the portal’s control, particularly on a shared device. Browser history and restored tabs follow browser settings. The offline design keeps records in app-private storage, excludes backups, and defaults notifications to private summaries. [Security boundaries](SECURITY.md)

Use a shared validation and snapshot pipeline for the offline sources, with a separate adapter only for a future approved mechanism. Read the last successful local snapshot on launch. Surface pending, unavailable, and contradictory values explicitly. [Architecture](ARCHITECTURE.md) · [Prototype plan](ROADMAP.md)

## GeckoView integration phase 3 · 14 December 2026

Participant report · The owner reported that the full-semester import worked perfectly in Gecko Course Lab on the Galaxy A52s. No academic values or authenticated screens were independently inspected. The owner requested the single-APK integration and cleanup of superseded test apps.

Decision · Add Sync Semester to MSRITian. Keep manual verification, user-initiated read, full review and explicit save. Use the existing dashboard repository and profile selection. A successful save returns to the dashboard. Keep the standalone course lab until the integrated path is verified because its separate Android sandbox can contain the only copy of the tested import. No private database transfer is implied.

Physical observation · The Galaxy A52s primary profile reported successful removal of the original Gecko Lab, Gecko Private Test, Gecko Private Bridge and MSRITian instrumentation package. Package enumeration confirmed that MSRITian 0.5.1-pilot, Gecko Course Lab and Firefox remained installed.

Phase 3 verification · The Pixel 6 API 37 emulator retained three fictional courses after upgrading from 0.5.1-pilot. An isolated instrumentation test exercised the dashboard, private browser, discard, semester save, automatic return and selection with a competing profile, late denial and offline reopening. A missing saved course was rejected. No authenticated page was involved.

Physical observation · The Galaxy A52s accepted the in-place update to MSRITian 0.6.0 (15). The installed APK hash matched the verified debug build and Android reported a cold launch. Live integrated sign-in, semester sync and offline comparison await participant confirmation. Gecko Course Lab remains installed separately.

## Phase 3 subframe correction · 0.6.1

Participant report · The portal opened and manual login succeeded in MSRITian 0.6.0, followed by “Blocked subframe outside the official portal.” No live frame URL or session data was inspected.

Code review · The integrated navigation delegate stopped the entire sync session when denying a child frame. The working lab denied the child request without disconnecting the top-level reader. Retain the same frame allowlist and deny only the rejected child. Keep top-level navigation, message sender and access-denial checks unchanged.

Participant report · The owner confirmed that the integrated flow worked after the 0.6.1 correction. This closes the Phase 3 live checkpoint. Individual records and offline behavior on the phone were not independently inspected.

## GeckoView integration phase 4 · 14 December 2026

Physical observation · Android reported successful removal of Gecko Course Lab for the primary Galaxy A52s profile using the keep-data flag. MSRITian 0.6.1 remained installed. The lab's private data was not inspected or transferred.

Packaging evidence · The 0.6.1 signed ARM64 debug APK was 242,092,144 bytes, including an uncompressed 156,074,248-byte libxul.so. The Pixel 6 API 37 emulator reported 236,356 KiB for the installed code directory. An experimental build compressing both DEX and native libraries produced 116,793,184 bytes but used 292,788 KiB in the installed code directory. These are package directory measurements and exclude user data, cache and separately managed compiler output. Android Gradle Plugin 9.3 documents the packaging choices for [DEX](https://developer.android.com/reference/tools/gradle-api/9.3/com/android/build/api/dsl/DexPackaging) and [native libraries](https://developer.android.com/reference/tools/gradle-api/9.3/com/android/build/api/dsl/JniLibsPackaging). Keep the toolchain versions unchanged.

Decision · Compress DEX by default and keep native libraries uncompressed and page-aligned for direct loading. The first 0.7.0 packaging trial measured 216,172,656 APK bytes and 211,052 KiB in the emulator package directory. Use the optional compactApk Gradle property only for a transfer where the additional installed space is acceptable.

Phase 4 result · The final 0.7.0 APK measured 216,863,007 bytes (206.8 MiB), down 10.4% from 0.6.1. Its installed code directory on the same emulator measured 211,728 KiB. Keep this default because it reduced both measurements. No claim about total storage or startup speed on the phone follows from these measurements.

Device observation · The Galaxy A52s accepted an in-place update from 0.6.1 to 0.7.0. The installed hash matched the verified debug APK and Android reported a successful cold launch. Synthetic tests covered expiry and manual recovery. No authenticated screens were inspected. Live use of the new recovery UI is unverified.

## 0.8 · Native setup and semester refresh

Owner request · Enter USN and DOB in the app, fill those two fields, and secondary verification code in the private portal, then import the semester automatically. Pulling down starts a new foreground sync. No background authentication, challenge capture or form submission.

Source inspection · The previous profile label was a placeholder and the key identified only the semester. The Firefox pilot's form selectors provide a starting point. Their compatibility with the current live GeckoView form and availability of a labelled student name still require participant verification.

Decision · Use a separate Android Keystore AES-GCM login record in noBackupFilesDir. Forget removes the encrypted login and encryption key. Retain an independent, device-local HMAC key to find the same offline account after correcting the date, switching USNs or entering the same USN again. Room holds the opaque account and semester key and optional display name. Existing semester-only records stay separate because their owner cannot be established from their key. There is no credential transfer from the Firefox pilot. Switching accounts preserves local profiles and is not an access control boundary for people sharing the unlocked phone.

Decision · A setup action or refresh authorizes one complete read after verification. Preserve review for ambiguous semesters and excluded future sessions. Stop on conflicting identity, incomplete records, denial or expiry. Keep the existing offline snapshot on unsuccessful reads.

## 0.8 visual design

Owner request · Apply the supplied light and OLED-dark colours across MSRITian, with Apple-style controls and typography.

Source evidence · The [San Francisco license](https://developer.apple.com/fonts/) restricts non-Apple use and embedding. [Inter](https://github.com/google/fonts/tree/main/ofl/inter) is available under the SIL Open Font License.

Decision · Ship variable Inter locally, use scalable type, and keep the Android interaction model and 48 dp touch targets. Scope the palette to app-owned surfaces. Preserve the official portal’s page appearance and verification controls.

Emulator observation · Pixel 6 API 37 passed the 15-test Android suite with fictional records. A labelled student name appeared on Home and in Settings. A matching, complete import returned automatically, and a real pull gesture replay preserved the stored records. Native day and night dashboard rendering and combined attendance and CIE cards were visually checked with demo data. The emulator network and appearance settings were restored.

Device observation · The Galaxy A52s accepted 0.8.0 over 0.7.0 in place. The installed APK hash matched and Android reported a successful cold launch. No live account, verification, name or academic record was inspected. Live form compatibility, portal name availability and the feel of the haptic feedback still require participant confirmation.

## Student experience redesign · Phase 1

Owner decision · Use a single student account in the interface and reserve the third tab for Planner. Keep the timetable and calculations for later phases.

Source review · The 0.8 dashboard exposed manual and demo profiles alongside the saved portal account. Its selection logic could prefer a previously selected profile from another account. Require a matching account before presenting saved records. Keep existing data intact. A portal name may be missing, in which case the USN identifies the account.

Emulator observation · 0.9.0 on Pixel 6 API 37 passed synthetic navigation, account filtering, sign-out and offline reopening checks. Local account selection uses the saved USN-derived identity. Re-entering the same USN with a corrected date can restore cached data before online verification. Sign-out is not a local authentication barrier.

Device observation · The Galaxy A52s accepted 0.9.0 (19) over 0.8.0 without clearing data. The installed APK SHA-256 matched the verified local build and Android confirmed a cold launch. No private app content was inspected.

## Student experience redesign · Phase 2

Owner decision · Start the Home redesign. Use the synced roster for manually entered weekly classes. No verified source of future timetable entries is available. Scheduled times cannot establish whether a class occurred or a student attended. Keep published attendance distinct from derived summaries.

Emulator observation · Pixel 6 API 37 passed the synthetic migration, timetable, refresh and offline tests. The fixture demonstrated that conflicting percentages can leave only one of three courses eligible for pooling. Keep course coverage visible beside the aggregate. No future timetable source was verified.

Device observation · Galaxy A52s upgraded from 0.9.0 to 0.10.0 in place. The installed APK hash matched the signed local build and Android confirmed a cold launch. No student screen or records were inspected.

## Student experience redesign · Phase 3

Owner decision · Begin the Academics and attendance redesign. The Courses view will use saved attendance history. Marks remain accessible while predictions are deferred to Phase 4.

Calculation assumptions · A personal target and what-if projection cannot establish official eligibility. Treat future classes entered by a student as estimates. No timetable entry establishes attendance or academic weight. Show uncertainty where published attendance disagrees with the counts.

Owner clarification · Show both 75% and 85% as attendance benchmarks. No rule establishing which students qualify under which threshold was supplied. Keep estimates separate from official eligibility. Compare published final CIE scores on a 50-point scale and preserve the source score and maximum. Display the first word of the verified portal name on Home, retaining the full name on Profile. If no name is available from the current account's synced semesters, use a neutral greeting.

Owner request · Refine the native portal connection form and provide tactile feedback for Save and sync semester and major app actions. Respect Android haptic settings. Feedback acknowledges the tap, independent of validation and portal success. Keep the secure window and manual verification.

## Automatic semester saves and advance attendance

Participant report · Faculty sometimes record attendance for future class dates near semester end. The participant reports semester detection has generally been accurate in their experience. No other student's records were inspected. Neither report establishes a universal attendance policy.

Source review · The previous integrated flow separated future sessions from retained slots during preview and required acknowledgement before saving the remaining data. The repository rejected future dates in its standard validation path.

Owner decision · Remove the routine semester review page. Keep each published status and date, even if the date is still ahead. Show the published percentage separately from any through-today counts. Use local dates to distinguish entries recorded in advance and include them once when due. Keep ordinary manual validation separate.

Semester resolution · Prefer a valid detected semester on a verified complete import. If no reliable semester is provided, reuse an existing semester only for an unambiguous same-account roster match. If the account, term or completeness cannot be established, preserve the saved data and surface a retry. Keep portal verification manual.

Emulator observation · With synthetic credentials on Pixel 6 API 37, the integrated app saved a complete semester containing advance entries without a review page. It preserved future present and absent statuses, handled a correction, and reopened offline after a simulated five-day change. A unique exact saved roster resolved an ambiguous semester. Unconfirmed identity, mismatched identity, incomplete data and unresolved semesters stopped the import. Testing exposed and corrected database closure during repeated repository access and a saving screen that did not surface resolution errors. Live portal behaviour remains unverified.

Device observation · Galaxy A52s accepted 0.11.0 over 0.10.0 without clearing app data. Verified the installed APK hash and cold launch. Live sync and physical haptics remain unverified.

## Student experience redesign · Phase 4

Participant report · On the Galaxy A52s, 0.11.0 showed “Hi!” and some course simulators were disabled. The participant reports two assignments, two tests for older cohorts and three for newer cohorts, with no fourth test. No cohort boundary, weighting or rounding rule has been verified.

Source review · A missing or ambiguous portal name produced the neutral greeting. The reader previously missed some split labels and student headings. Those layouts are hypotheses for the device report. Accept a single unambiguous name on a verified account, retain the full name in the profile and display only its first word on Home. A refresh is required for older unnamed records. Never infer a name from an identifier.

Owner decision · Simplify course details, keep both chart reference lines, remove the duplicate benchmark panel and remaining-class input. Allow separate count-based attendance estimates when the portal percentage differs. Preserve portal values and show published final CIE on the course list. Treat marks goals as hypothetical scenarios until a grading scheme is verified. Keep GPA calculations deferred.

Synthetic observation · An identity block with the student label, colon and name on separate lines produced a first-name greeting after automatic sync on the offline Pixel 6 API 37 emulator. This does not establish the live portal layout. A synthetic table with numbered CIE components preceding Final CIE required selecting the summary column adjacent to attendance. A numbered component alone is insufficient to infer a final.

## Session reuse investigation · 14 December 2026

Participant follow-up · In Chrome the participant kept authenticated tab A open, opened the same portal link in a new tab B and saw a fresh authentication prompt. Without signing in on B, returning to A and reloading still worked. Closing A was unnecessary to reproduce the prompt. This distinguishes the entry page in B from the active page in A. It does not establish separate server sessions, tab-only storage or a timeout.

Owner decision · Proceed with a standalone Phase 1 private GeckoView experiment. Test both detaching and reattaching A and opening B while A remains open. Keep the main app unchanged. Defer disk persistence and unattended sync.

Participant report · Chrome retained sign-in after immediate reload (T01), five and fifteen minutes minimized (T02–T03), lock and unlock (T04) and network reconnection (T05). Closing the tab and opening a new one showed sign-in again. Fresh protected navigation after each interruption and the new tab's destination were not specified. No corresponding GeckoView result yet.

Source review · PortalSyncActivity.finish() tears down the private session, closes it and requests clearing cookies, caches, DOM storage and authentication state. [Mozilla's GeckoView documentation](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoView.html#releaseSession()) distinguishes detaching a view from closing the session.

Hypothesis and proposed test · Reattaching the same private GeckoSession may permit another user-initiated sync while the process survives. Compare fresh protected navigation with a new tab and test uninterrupted idle intervals separately. The entry page alone cannot establish expiry. Cross-process persistence, server lifetime and permission for unattended sync remain unverified. Keep current behavior pending a pilot decision.

Phase 4 emulator observation · A synthetic three-test course with 24, 26 and a published zero out of 30 plus 19 assignment marks gave a 35.67/50 average-based estimate. The saved 47/50 final was unchanged. This difference illustrates why a projection must remain separate from portal marks. The emulator also confirmed that a course with 8 of 10 recorded classes and an 82.5% portal value can use a count-based simulator without replacing that percentage.

## Student experience redesign · Phase 5

Owner decision · Run Planner after Phase 4. The roadmap assigns notifications to Phase 6. Reminders in this phase appear in the app. Deadlines, exam dates, study tasks, holidays and reminders are personal entries. No holiday or timetable is inferred from attendance, and planner edits do not write to portal records.

Implementation decision · Store plans per student and semester. Use local calendar dates and optional local wall-clock times, matching the timetable. Reuse the same weekly classes in Planner and Home. On today's Home view show the latest overdue deadline or study task and up to three open entries through the next seven days. Selecting another date shows its open items. Agenda retains all entries until marked done or deleted.

Emulator observation · The offline Pixel 6 API 37 emulator preserved the attendance record, final score and weekly class across the Room upgrade. A synthetic exam appeared in Agenda and on Home. Editing, offline reopening, completion and deletion worked. Week opened the shared class editor and saved and removed a weekly class. A separate repository test verified isolation across accounts and semesters and preservation across duplicate imports and corrections.

Device observation · Galaxy A52s (Android 14) accepted the signed 0.13.0 update over 0.11.0 in place. The installed hash matched the verified APK. Android reported a cold launch in 1,929 ms and the process was still running three seconds later. No student content was inspected.

## Student experience redesign · Phase 6

Owner decision · Start Phase 6 with Gemini Extra High. The implementation will target opt-in system reminders for timed Planner items. Keep untimed entries in the app. Avoid exposing personal content on the lock screen, requesting exact-alarm access or starting a portal sync in the background. Notification delivery and accessibility checks remain pending.

Owner refinement · Include a more transparent floating bar in 0.14.0. Refract the scrolling page inside the capsule, keeping tab labels and icons sharp. On unsupported rendering paths use an opaque-enough tint for readability. The glass uses the app's existing page graphics layer and requires no screen capture permission.

Emulator observation · On the offline Pixel 6 API 37, sampling a synthetic red and blue boundary under the bar confirmed inward displacement near the rim and changing content in light and dark themes. At 160% type, Academics initially wrapped its last letter onto another line. The label now fits its tab with adaptive sizing. Physical GPU performance remains unmeasured.

Phase 6 emulator observation · Opt-in reminder behavior, private notification content, scheduling and cancellation, account-scoped tap routing and large-text controls passed with synthetic data. The glass fixture passed in both themes after waiting for rendered frames. No physical delivery or performance conclusions follow from these checks.

## Gecko Session Lab · Phase 1 results

Emulator observation · Pixel 6 API 37, synthetic loopback pages only. The same private GeckoSession survived detach, resume, activity recreation and switching back from a second tab. Tab 1 sent the synthetic session cookie on a fresh GET after returning. During testing a new trial once received the previous cookie after cleanup. The lab now shares one private storage context across the two tabs and rotates it when ending a trial. A cleanup failure blocks reopening until retry succeeds. Two full runs then passed, including fresh opening without the old cookie.

Device observation · Galaxy A52s API 34 accepted the separate signed lab APK and cold-launched. Live sign-in, the second tab's portal behavior and idle lifetime remain participant checks. The synthetic cookie does not establish how the portal authenticates. No cross-process restoration or background sync implemented.

### Gecko Session Lab 0.1.1 · DOB selection

Participant report · The date selection menu did not appear in the lab.

Source review · The compiled 0.1.0 prompt wrapper implemented only repost confirmation. GeckoView's default interface methods handled choice and date requests without forwarding them to the lab dialogs. Register the activity prompt handler directly and route denied reposts to the corresponding tab. Protect dialog windows with FLAG_SECURE.

Emulator observation · On a fictional page with three consecutive native HTML selects, 0.1.0 timed out waiting for the first menu. Version 0.1.1 displayed each menu and the web page received all three changes. Live portal compatibility remains unverified.

### Dashboard refinement · 0.14.1

Owner request · Show the next attendance milestone on each course, keep the numeric percentage and remove repeated band labels. Use 75% first, then 85%. The simulator still supports a personal target. Unknown session weights limit the accuracy of count projections. Keep estimates distinguishable and never replace a portal percentage with a calculated one. Keep reminder permission recovery available without persistent explanatory text.

Emulator observation · The 0.14.1 synthetic course and Planner checks passed on Pixel 6 API 37 in airplane mode. The reminder switch was exercised with simulated Android permission states and 160% font size. Physical delivery and real weighted attendance rules remain unverified.

### Student header recovery · 0.14.2

Participant report · Home showed only Welcome back. The portal displays an uppercase name above the student ID beside a photo, in white on red. No personal records or screenshots were inspected.

Source and fixture observations · The parser extracted from the 0.14.1 APK recognized the fictional ID but returned no name for stacked uppercase text. A verified sync could therefore store the placeholder even when attendance and marks were correct. The existing Room upsert supports a name-only correction on a subsequent sync. GeckoView's bundled ensureBuiltIn compares manifest versions, so increment the extension version for upgrades. Use text and profile structure, independent of theme, and retain the neutral greeting when identity or name is ambiguous.

### Gecko Session Lab · 15 December 2026

Participant report · On the Galaxy A52s, Tab 2 required authentication. The original session resumed and reloaded successfully after 30 minutes detached, then again after a further 30 minutes detached. Locking and unlocking followed by Resume and Safe reload also worked. The participant kept the lab in front and did not deliberately switch apps. No independent lifecycle trace or portal inspection.

Interpretation · Reusing the original tab has live support under these conditions. The intermediate reload could have renewed the server session. A continuous idle hour, background survival, process restoration and 24-hour availability are unverified. A prompt on the second tab's entry page does not establish the server's storage mechanism. Continue Phase 1 with a Home and Recents trial, distinguishing loss of the tab from sign-in requested on a retained tab.

Emulator observation · On Pixel 6 API 37 in airplane mode, two short ActivityScenario stop and resume cycles kept the original private GeckoSession. The loopback server saw no additional request during detachment and return. Each Safe reload sent one fresh GET with the synthetic session cookie. This tests lifecycle callbacks with the process alive. The real Home and Recents trial, extended idle intervals and live portal expiry remain open.

### Gecko Session Lab · 15 December 2026 background follow-up

Participant report · After detaching, using another app for 30 minutes, resuming and reloading, the portal remained authenticated. Process identity and battery settings were not independently measured. The owner expects normal battery settings and no requirement to keep the app in Recents.

Source review · The private lab retains the GeckoSession in process memory and saves only UI metadata. It cannot restore authentication after process death. Android can reclaim a [cached process](https://developer.android.com/guide/components/activities/process-lifecycle). The background result supports short-term reuse only. Proposed next decision point is a fresh protected navigation after confirmed process replacement and reboot using an opt-in browser-managed persistence experiment. This is outside the current in-memory lab scope.

### Persistent Gecko Session Lab · 15 December 2026

Owner decision · Replace private mode in the standalone lab. Aim for reuse after two days even if the app closes or Android reclaims it. Do not require a running service, retention in Recents or an exemption from battery restrictions. Keep the integrated MSRITian flow unchanged during the experiment.

Hypothesis · A persistent browser profile may retain site data after process replacement. The second-tab prompt makes return to the original page important. Test browser profile persistence separately from restored tab state and actual server acceptance. Session-only cookies or tab-local data could be lost before any server timeout. A restored page alone does not establish authentication. No restart result yet.

### Navigation glass refinement · 15 December 2026

Participant report · Page text stretched too far near the dock edge and the active pill stayed inside the dock on hold.

Design decision · Limit the dock's inward displacement to 4 dp plus slight magnification. Clip only the dock surface. Expand the held pill by 10 dp per side across the 5 dp inset. Allow local bending and subtle RGB separation on the icons and labels near the moving rim. Keep the original selectable controls and plain labels on unsupported rendering paths.

### Dashboard polish · 15 December 2026

Participant report · The Home and Academics sync buttons use different icon treatments. The Home average can hide a course below the attendance target, and the Below target label clips.

Participant correction · Needs attention already surfaces the lowest recorded course. Plan the Home card together before changing it. The separate requests are to show the installed build version in Profile and use the same sync icon on Home and Academics.

### Gecko Session Lab 0.2.0 · 15 December 2026

Source review · Normal GeckoView browsing replaces the private lab. The application retains a browser context on disk. It saves an encrypted primary tab snapshot outside the public entry path after checking for form data. Ordinary exit keeps the profile. Explicit End discards the snapshot, changes contexts and requests browser cleanup. No keep-alive, background sync or battery exemption added.

Emulator observation · Initial tests exposed premature readiness on a blank page, an incorrect cleanup retry assertion and a test reading Gecko state off the main thread. Cold restoration then stopped before the fixture saw a request. Increasing the cookie write delay did not help. Treating a newly opened session as uncommitted until it actually reached the allowed page fixed cold restore. The synthetic protected GET succeeded after restart using a persistent cookie. A separate session-only cookie present before close was absent after restart. This makes the type of state used by the portal important even if the server allows long sessions.

Device observation · Updated Gecko Session Lab 0.1.1 to 0.2.0 on the Galaxy A52s. Installed hash matched the signed emulator build. Android reported a successful launch and the lab was running three seconds later. No phone login, private pages or records inspected. The real portal, removal from Recents, reboot and 24/48-hour survival remain unverified.

Additional fixture observation · A tab-local sessionStorage marker confirmed present before closing was also absent on the restored page. The persistent cookie alone authenticated the synthetic request.

Participant decision · Keep Overall attendance. Give the Below target shortcut a user-selected 75% or 85% cutoff and enough room for the full label. Replace the Profile credit with a feedback email link.

### Gecko Session Lab 0.2.0 · Recents removal result

Participant report · On the Galaxy A52s, removing the lab from Recents and choosing Restore saved tab led to a new login prompt. This fails the requirement to resume without signing in. Process replacement, the restore status and the server's reason were not independently observed.

Assessment · The lab can fall back to the public entry page on restore failure. Loss of session-only browser state or server-side invalidation are also plausible. The result establishes no specific cause or expiry interval. Do not rely on this approach for daily unattended sync. Preserve the existing user-initiated flow.

Owner decision · Retire the experiment. Android confirmed removal of Gecko Session Lab from the primary Galaxy A52s profile. The standalone source, test fixtures, scripts and builds were removed. MSRITian remains installed.

### Home layout and attendance filter · 15 December 2026

Participant decision · Keep the overall percentage and both benchmark ticks. Show the selected percentage beside Below target and support a custom cutoff alongside 75% and 85%. This shortcut filters the course list independently of the individual course targets used by Needs attention.

Source review · Overall attendance combines attended and conducted classes from compatible records through today. The course count describes coverage. Advance entries sit outside that calculation.

Participant decision · Place open Planner items for the selected day in the Home calendar alongside its scheduled classes. Retain the calendar dots and the route to Planner. Keep other upcoming and overdue items separate from the selected date.

### Phases 7 & 8 · Portal timetable and Calendar of Events · 15 December 2026

Source review · Admission-year/USN and calendar-month semester estimation remain removed from `app/src/main/assets/extension/parse.js` and the active sync flow (`suggestedSemester` accepts only unambiguous explicit `Semester:` or `Current semester:` labels in `1..12`, and the repository resolves an omitted semester only against a unique same-account exact course-roster match). During user-initiated semester reads, `bridge.js` (extension `2.7`) discovers visible, same-origin timetable and Calendar of Events links, performs bounded depth-1 Next/Previous week timetable pagination, extracts explicit `branch`, `semester`, and `section` metadata (for example `B.E. CS, SEM 03, SEC B`, ordinal headers, or split header cells), retains exact week dates (`DD-MM-YYYY`, `HH:mm - HH:mm`), matches only exact enrolled course codes across overlapping schemes, separates faculty names from room/batch labels, and parses COE monthly `MONTH-YYYY` headings followed by `Events` lists (such as `Sep 7th-Orientation`, date ranges, ordinal titles, and Dec–Jan year rollovers) without inventing events from legend or grid cells. Header, cross-page, saved-profile, or same-slot room conflicts fail closed without modifying Room.

Source review · [Room schema v4](app/schemas/dev.msritian.data.AcademicDatabase/4.json) adds `profiles.branch`, source/date/batch columns on `timetable_entries`, source/endMinute/location columns on `planner_items`, and `portal_sync_status`, with tested v1/v2/v3 → v4 migrations. Partial timetable syncs update covered week ranges and preserve cached weeks; partial COE reads with valid parsed events upsert without deleting prior `PORTAL` plans, while empty partial or unavailable COE reads preserve existing saved portal items and completion flags. `PORTAL` timetable and event records remain read-only on Home, Planner, and Profile alongside editable `MANUAL` items, and pre-existing Phase 9–12 sources/resources on `main` were minimally stabilized without expanding later-phase features.

Device observation · On an offline Pixel 6 API 37 emulator in airplane mode using synthetic fixtures only, `:app:connectedDebugAndroidTest` passed all 40 tests and the retired course prototype passed all 6 instrumentation tests, including Room v1/v2/v3 → v4 migrations, explicit header/conflict fail-closed checks, overlapping-scheme filtering, dated Home navigation (confirming no indefinite weekly repetition), Planner Agenda/Week/Profile display, manual item preservation alongside portal items, replay/corrections, `PARTIAL` timetable/COE reads, account isolation, and cold offline reopening. Generated APK: `app/build/outputs/apk/debug/app-debug.apk`.

Limitations · No live portal authentication, physical Galaxy A52s run, or live student timetable/COE pages were inspected; real portal HTML layout variations outside the synthetic fixtures and parser unit suite remain unverified.


### Galaxy A52s installation · 16 December 2026

Device observation · Android confirmed an in-place update of the debug build with timetable and events support. Live portal extraction remains unverified.

### Phase 10 · 16 December 2026

Owner decision · Complete Phase 10 locally without emulator runs. Source review found a post-commit change detector and history store. The app now connects them directly to successful portal imports, supplies application context for notifications and cancels academic alerts on account removal or replacement. Academics → History shows recent successful syncs for the selected semester. Alerts are off by default and apply across the active account. There is no unattended refresh. History is written separately after Room commits, so a history write failure cannot undo a semester save.

Local evidence · Synthetic JVM tests exercise detection, notification decisions and an in-memory history store. Android permission prompts, system delivery, persistent SQLite reopening and screen interactions remain unverified for this change.

### Phase 9 · 16 December 2026

Source review · Home used dated changes while Planner Week read the original timetable. Both now resolve one schedule from Room records and local profile-scoped adjustments. Only open holiday entries pause ordinary classes. Explicit one-off and moved classes stay active on their target date. No adjustment changes attendance or portal data.

Local evidence · Six synthetic timetable tests passed. The owner requested no emulator runs and will handle phone testing. Actual Android persistence and interaction checks remain open.

### Semester recovery · 16 December 2026

Participant report · Two recent builds stopped after authentication and course loading with the unresolved semester message. The authenticated HTML was not inspected.

Synthetic observation · A timetable with an explicit semester header and no readable day rows returned a null semester. The reader now retains the header while leaving the schedule unavailable. The precise cause on the participant’s phone remains unknown.

Decision · If no explicit term or unique same-account roster resolves a verified import, let the student confirm the term before saving. Never preselect a number. Keep conflicting labels blocked, and recheck the account, freshness, complete roster and existing records before commit. No admission-year or date estimate.

### Planner gestures and refresh · 16 December 2026

Owner report · Toggling reminders made Edit login and Sign out flicker. Source review found a shared saving flag that disabled unrelated controls. Reminder, appearance and completion writes now leave that flag alone. Home retains its explicit sync action. Pull-to-refresh is restricted to Academics.

Interaction decision · A right swipe completes or reopens a plan. A left swipe opens editing for personal items and details for portal items. A threshold tick signals when release will act. Short drags reset, and tap and checkbox controls remain available. Empty Agenda, Week and Done views use a floating vector ghost with different expressions.

Owner clarification · Flicker also occurs in Planner. Plan and timetable editors now use separate saving flags. Device observation · Galaxy A52s installation verified by APK checksum. Visual behavior and haptics await hands-on testing.

### 2026-12-16 — Schedule discovery
The participant reports that term details load while classes and events are missing. Their screenshots show EVENTS and TIME TABLE navigation, dated day badges, separate room and batch columns, and monthly dated event lists. Collapsed navigation is a possible cause. Synthetic checks reproduced skipped links. Extension 2.9 accepts exact schedule labels in collapsed navigation with the existing URL restrictions and retries linked pages when inline results are empty. Live portal results remain unconfirmed.

### 2026-12-16 — Calendar semester conflict
A participant reported that conflicting calendar labels blocked sync. Synthetic associated calendars and event titles reproduced this error. Extension 2.10 scopes semester evidence to the primary header and treats an internally conflicting calendar as unavailable when independent term evidence exists. Dashboard and timetable disagreements still block saving. The live source of the extra label remains unverified.

### 2026-12-16 — Personal tasks and college events
The participant confirmed sync works and college events appeared in Agenda. Home and Week now use dated portal events independently of legacy completion flags. Agenda and Archive use personal items only. Completion in Room determines archive membership, preserving completed items without a database migration. Home adds one-off classes and Week adds recurring classes.

### Phase 11 · Credits, explicit eligibility and GPA · 16 December 2026

Source and policy decision · The live portal has not established an automated credits, grading, or exam-eligibility schema. Phase 11 keeps explicit `PublishedExamEligibility` (`ELIGIBLE`, `INELIGIBLE`, `UNKNOWN`), `PublishedCourseAcademicMeta`, and `PublishedSemesterAcademicMeta` separate from student-entered scenario inputs (`CourseScenarioInput`, `PriorSemesterScenarioEntry`, and scale preference). Eligibility is never inferred from attendance percentages or CIE scores, and numeric grade points are never invented from letter grades, CIE scores, or default credit values. Published zeroes (`0.0` credits, `0.0` grade points, `0.0` SGPA/CGPA, `0.0` earned credits) remain distinct from missing (`null`) values.

Implementation decision · `CreditsGpaStore` stores Phase 11 state in an isolated atomic JSON file inside `noBackupFilesDir` keyed by `PortalSyncEnvironment.databaseName()` and `resolveCreditAccountKey(profileId)` so scoped portal semesters of one account share CGPA history while remaining isolated across accounts, legacy `portal-<sem>` profiles, demo profiles, and manual profiles. Additive hooks wire `MarksCreditsGpaEntryHook` and `MarksCourseCreditsAndEligibilityHook` into `MarksScreen` and `CourseCreditsAndEligibilityCard` into `CourseDetailScreen` with zero inline text inputs on those host screens and without displaying the `"CGPA"` label on the closed Marks card or component sheet. When unmodified by student scenarios, `evaluateCgpa` preserves authoritative published semester SGPA and credits ahead of course-level averages; out-of-scale terms keep inputs intact while blocking estimated SGPA/CGPA until adjusted.

### Phase 12 · Semester history, Home widget, encrypted backup/restore and PDF export · 16 December 2026

Source and policy decision · Partial Phase 12 sources (`SemesterHistory`, `HomeWidgetPolicy`, `MsritianHomeWidgetProvider`, `LocalBackupEngine`, `LocalBackupStorage`, `AcademicPdfReport`, `AndroidPdfExporter`, `Phase12ProfileFeatures`) existed on disk without manifest registration or `Dashboard`/`DashboardModel` hooks. Phase 12 completes local wiring while preserving strict account isolation, exclusion of credentials/DOBs/cookies/sessions from backups and widget views, default privacy on the Home screen widget, validated pre-commit atomic restores, and explicit user-initiated SAF destinations for backups and PDFs.

Implementation decision · `DashboardModel` exposes account-scoped `semesterHistory` and `widgetDetailsEnabled`, validates semester switches via `resolveSafeSemesterSwitchTarget` under `accountMutex`, prepares backup and PDF byte payloads completely before opening SAF streams, zeroes passphrases and compressed buffers in `finally`, and refreshes/resets `HomeWidgetManager` on portal sync, unlock/account switch, sign-out, reminder actions/date broadcasts, and smart timetable edits. `SemesterHistory` and `HomeWidgetPolicy` share the Home/Planner split (`source != EntrySource.PORTAL` for personal open plan counts) and Phase 9 smart schedule resolution.

Local evidence and limitations · Gradle wrapper verification passed `88/88` JVM unit tests (including 10 new Phase 12 tests), assembled debug and instrumentation APKs (`app/build/outputs/apk/debug/app-debug.apk`), compiled release Kotlin, and passed `:app:lintDebug` with 0 errors. Emulator instrumentation, physical device checks, and live portal verification were intentionally excluded.

Local evidence and limitations · Seven synthetic JVM tests in `Phase11CreditsGpaTest` (78 total app unit tests passing), debug and androidTest APK assemblies (including compiled `Phase11CreditsGpaUiTest`), release Kotlin compilation, and debug lint passed locally. No emulator run, physical device test, or live portal inspection was performed for Phase 11.

### 16 December 2026 · Single-test labs and dashboard navigation

Participant report · Some labs have one T1 worth 30 and one A/Q worth 20. No second test or assignment is expected for that scheme.

Decision · When those are the only applicable components with evidence, calculate a total out of 50 and omit the scenario selector. Ignore blank follow-up slots for this calculation. Preserve any published zero, explicit maximum, class average, official final and original imported records. Do not infer this scheme from a course name alone.

Source review · The settings switches used a row-wide press indication. Academic alerts also dimmed the switch during a save. Keep the row tappable, suppress the row indication and preserve the switch colors while saving. Restrict pull-to-refresh to the Academics overview. Keep schedule availability in Profile while removing the Week summary card.

Emulator observation · A synthetic lab with 24/30 and 17/20 showed 41/50 with the official final still pending. The Pixel 6 emulator restored the same row position after both course back actions and after leaving Edit login. This is synthetic evidence only.

### Combined dashboard and Phase 11–12 build
Integrated the completed dashboard changes and subsequent animation, alert loading, lab and optional verification changes. The main checkout retains credits, semester switching and export tools. Synthetic checks do not establish live portal form compatibility.

### 16 December 2026 · Secondary verification

Participant report · v1.0.0 did not fill or submit the supplied digits.
Source review · The bridge required one input. The external scraper (nawaab-code/MSRIT-scraper, b5a4358, src/playwrightSession.js) describes separate digit boxes. The native screen also hid setup on navigation and missed late opt-in.
Decision · Support both layouts with one explicit request per submission. Keep the private origin, form and empty-field checks. Synthetic tests reproduced the layout mismatch. Live markup and acceptance remain unconfirmed.

### 16 December 2026 · v1.0.2
Participant report · In v1.0.1 preconfigured submission reached a denial page, while entering details on the second page completed sync. The reason for denial is unknown.
Decision · Offer explicit per-account encrypted storage. Pause two seconds before the single verification attempt on a recognized page. This duration is provisional.

### 16 December 2026 · v1.0.3 integration
Participant report · v1.0.2 still encountered access denial after two seconds. The requested five-second interval is unverified. No retries. The reason for denial remains unknown.
Source review · Recovered the separate dashboard follow-up from its saved v1.0.0 patch, keeping the v1.0.2 credential reader. The recording shows horizontal movement entering Academics. The recovered transition is gated on a change between the overview and a course.
The optional Exam History read uses one matching link and retains dated published values separately from current-semester estimates. Missing GPA values stay unavailable. Live HTML compatibility is unverified.

### v1.0.3 · Participant sync report
The participant reported successful sync with the five-second pause on the Galaxy A52s. This is a single reported success. The cause of earlier denials and live Exam History completeness remain unconfirmed.

### 16 December 2026 · Compact v1.0.4
Decision · For APK transfer size, keep GeckoView, enable release R8 and resource shrinking, and use compactApk for the personal build. No backend. The default native packaging remains uncompressed.
Measurement · APK bytes fell from 219058019 to 96918644 (55.8%). On the offline ARM64 emulator v1.0.3 occupied 213868 KiB in the package directory. The optimized release base APK plus extracted native libraries occupied 94652 + 178720 KiB. Separate app data and inaccessible optimized runtime code are excluded. This trades about 58 MiB of installed space for the smaller transfer.

### v1.0.4 · Installed-size correction
Owner requirement · Android Settings → App must show under 100 MB before data and cache. Keep sync on-device. APK transfer size alone does not meet this requirement.
Participant screenshot · Galaxy A52s Settings shows 286 MB for App and zero for Data and Cache. This does not establish whether saved records are present.
Device observation · Base APK 94744 KiB and extracted libraries 178815 KiB. Artifact inspection · libxul.so alone is 156074248 bytes. Direct loading would remove duplication but the current GeckoView build still exceeds the target. No phone changes.

### v1.0.5 · Sign-in progress
Decision · Keep the portal attached during user-requested verification. Show signing-in status during authentication, then the existing account and course progress only after the dashboard appears. A form submission signal contains no form values. The secondary page can start the overlay independently if the portal navigates without a submit event.

### v1.0.51 · Unified sign-in and fetching stage
Decision · Replace the separate `PortalSignInScreen` and its `Show portal` button with a `SyncStage.SIGNING_IN` phase inside `PortalStageScreen`, keeping `GeckoView` attached behind `reviewContainer` while secondary verification is configured (`verification != null`). Pressing Cancel or system Back during `SIGNING_IN` tears down the browser session and cancels without fetching records; if sign-in does not reach the dashboard or reload the login form within 15 seconds (or on `onPause`), the fallback clears `verification` and reveals the hidden `GeckoView` portal underneath. Preserved `app/build/verified/1.0.5/` as the fallback build.

Emulator observation · Pixel 6 API 37 (airplane mode) passed all 5 `PortalOnboardingAndHapticsTest` checks, 7 of 8 `PortalDashboardTest` checks (pre-existing `homeCalendarTimetableCrudOverlapRefreshAndIsolation` timed out on `Wed 23 Dec` week swipe), and an in-place compact release upgrade from `v1.0.5` (`32`) to `v1.0.51` (`33`).

Device observation · Galaxy A52s accepted the in-place update of `app/build/verified/1.0.51/MSRITian-v1.0.51.apk` over `v1.0.5` (`versionCode=33`, `versionName=1.0.51`), matching SHA-256 and staying alive 3 s after launch. Live portal sign-in and student records were not inspected.

Participant report · The participant confirmed `v1.0.51` is working on the Galaxy A52s. Individual authentication screens, timing, cancel/fallback paths, and private records were not independently inspected.


### v1.0.6 · Local DdddOCR CAPTCHA recognition (clean-room ONNX)

- **Source & license separation**: Studied `nawaab-code/MSRIT-scraper` (`PolyForm-Strict-1.0.0`) only for portal behavior and high-level OCR strategy; implemented clean-room against MIT-licensed upstream `sml2h3/ddddocr` (`1.6.1`, license bundled at `app/src/main/assets/licenses/DdddOCR.txt`) using `com.microsoft.onnxruntime:onnxruntime-android:1.32.0`.
- **Verified model & preprocessing findings**:
  - `common_old.onnx` (`13,606,051` B, already INT8) uses `CHARSET_OLD` (`8,210` classes) whereas quantized `common_int8.onnx` (`13,602,515` B from `common.onnx`) uses a distinct `CHARSET_BETA` (`8,210` classes). Both output `[seq_len, 1, 8210]`.
  - Requiring 4-of-4 agreement across both models and both raw + center-crop views (`4.5%` X, `12%` Y) with Lanczos-3 resize (`height = 64`) and `>= 0.95` crop softmax confidence gave `0` false positives across a 250-sample synthetic distortion benchmark prior to integration while cleanly abstaining on ambiguous cases (`fp32_lanczos: ok=206, wrong=0, abstain=44`; `int8_lanczos: ok=205, wrong=0, abstain=45`).
- **Device & build observations**:
  - Stripping `ACCESS_NETWORK_STATE` broke `GeckoRuntime.create()` -> `GeckoNetworkManager` (`SecurityException` on `Pixel_6` emulator), so `ACCESS_NETWORK_STATE` stayed merged while `ai.onnxruntime.TelemetryInitializer` was removed (`tools:node="remove"`), `setTelemetry(false)` was configured, and `System.loadLibrary("onnxruntime")` was called directly.
  - `onnxruntime-android:1.32.0`'s consumer ProGuard file only kept telemetry classes, causing R8 to inline/rename JNI classes such as `TensorInfo` and `OrtException` in `mapping.txt`; `app/proguard-rules.pro` now keeps `ai.onnxruntime.**`.
  - Compact release APK (`-PcompactApk=true -PlocalUpgrade=true`) grew from `96,921,828` B (`v1.0.51`) to `123,925,256` B (`v1.0.6`), attributable to `common_old.onnx` (`6.8 MB` zipped), `common_int8.onnx` (`6.3 MB` zipped), and `libonnxruntime.so` (`13.7 MB` zipped / `36.3 MB` raw arm64-v8a).
- **Open hypothesis (unverified live)**: Live `parents.msrit.edu` CAPTCHA hit rate and reCAPTCHA settle timing (`#g-recaptcha-response` / `textarea[name="g-recaptcha-response"]`, bounded to `2,500 ms` empty / `1,200 ms` absent) were verified only against synthetic harness fixtures and offline emulator tests; live university portal validation awaits participant testing.


### v1.0.8 · Hidden auto sign-in & reference OCR parity/contrast upgrade

- **Participant reference comparison (`recognition.py` / `app.py` / `__main__.py`, `ddddocr==1.6.1`)**:
  - Compared the desktop Starlette/Uvicorn Python reference (`DdddOcr(beta=False)` + `DdddOcr(beta=True)` + Pillow Lanczos + `[0.045, 0.12]` center crop + `>= 0.95` crop confidence) directly against our native Kotlin ONNX engine (`common_old.onnx` + `common_int8.onnx`).
  - Measured `max_pix_diff = 0.00392` (`1 / 255` integer quantization LSB) between Pillow `LANCZOS`+`convert('L')` and Kotlin `SecurityCodeImageProcessor`, confirming pixel-level equivalence without bundling Python/CPython/Pillow into the Android APK.
  - Across a 250-sample noisy synthetic benchmark, FP32 `recognition.py` scored `ok=170, wrong=1, abstain=79` vs native INT8 `ok=169, wrong=1, abstain=80`.
- **Empirical OCR improvements evaluated across 400 noisy/low-contrast/JPEG synthetic CAPTCHAs**:
  - Adopting `DdddOcr` whitespace token mapping (`5162`/`7554` in `OLD`, `982`/`4088` in `BETA` + `trim(Char::isWhitespace)`) closed edge-space parity with `recognition.py`'s `text.strip()` while still rejecting internal whitespace.
  - Adding bounded `1%–99%` luminance contrast stretching (`normalizeContrast`) strictly as a fallback when Tier 1 abstains raised solves from `261/400` to `320/400` (`wrong` stayed `1`, cutting abstentions from `138` to `79`).
  - Rejected candidates benchmarked and intentionally omitted: 3×3 median blur increased false positives (`wrong=1 -> 5`), and a relaxed `2.5%/6%` crop added a `Q`/`O` false positive (`wrong=1 -> 2`).
- **Hidden sign-in & fallback UX (`v1.0.7` scope folded into `v1.0.8`)**:
  - `LivePortalTarget.hidePortalDuringAutoSignIn = true` starts `PortalSyncActivity` in `SyncStage.SIGNING_IN` (`reviewContainer` covering live attached `GeckoView`), regardless of whether secondary verification is configured.
  - Any Page 1 failure (`fillLogin` false, `securityCodeUnavailable`, OCR abstention/8s timeout, Page 1 reload after OCR guess, or sign-in timeout / 4s settled-unrecognized cap) reveals `GeckoView` while preserving `verification` for Page 2; Page 2 (`secondaryReady`) immediately reveals `GeckoView` when `verification == null`.
  - Release build verified: `app/build/verified/1.0.8/MSRITian-v1.0.8.apk` (`123,927,104` bytes). Live `parents.msrit.edu` sign-in and real CAPTCHA hit rate remain unverified offline and await participant testing.

## Restored v1.0.8 · 17 December 2026

The participant reported one successful sync followed by refused connections on the ISP network. The Mac also failed to establish a connection. The cause remains unknown. Retain sequential reads, 500 ms pacing and the five-second secondary delay. The restored release uses build 38 for Android replacement and extension 2.18 for browser refresh. The reader and parser match the original build 36 assets.

## 17 December 2026 · v1.0.10 Profile and refresh policy

The [MSRIT examination system](https://msrit.edu/assets/examination/examination-system.pdf#page=10) lists BE minima of 40% CIE, 35% SEE and 40% overall. The participant chose the documented 40% CIE threshold. For a 50+50 assessment, the predictor uses 20 CIE, 17.5 scaled SEE and 40 combined. [BE regulations 2024–25](https://msrit.edu/storage/circular-alerts/regulations-be-barch-2024-25.pdf) sections 8 and 9 inform absolute-grade estimates and credit weighting. Actual relative grading and eligibility can differ. Title-based identification of CIE-only subjects is a heuristic. Preserve published scores and explicit denial.

Participant request · Make repeat sync unavailable for five minutes. Count from successful portal save for the current account, including across semester switches and reopens. A blocked gesture shows a short Toast without opening the browser. This is a local product decision, not a statement about server policy. Retain the sequential reader.

## 17 December 2026 · v1.0.11

Participant preference · Offer whole course credits from zero to four. This is a picker range, not an institutional maximum. Keep previously stored values and the cumulative passed-credit input. Replace hidden GPA records with blurred placeholders so assistive technologies cannot read hidden scores. Hide records on pause or when leaving Profile. Use the Profile target on a display copy of the course and retain the original stored threshold. Leave sync behavior unchanged.

## 18 December 2026 · Unreleased navigation changes

Participant request · Open date adjustments directly from a class and keep permanent edits for manual entries inside that editor. Course details and Credits & GPA now use one sliding page transition. Header controls use the same glass shader, rim and tint as the floating add control over a local background, since sampling the containing page would create a recursive draw.

Participant follow-up · Marks course details use the same dashboard slide and back navigation as attendance details in the same v1.0.12 build number.

Participant follow-up · Reset attendance and batch on sign-out and fresh account setup. Ordinary sync and same-account edits retain both preferences.

Settings uses the dashboard page transition, with separate Profile and Settings scroll positions.

Participant report · The updated v1.0.12 phone build works and was approved for main. Retire the local parallel sync experiment.

### Planner archive and widget feedback · 18 December 2026

Source review · Both Planner lists can share the swipe exit. The To-do widget uses a launcher-hosted RemoteViews collection, so it requests discrete checked, faded and collapsed states after the validated completion write. Hypothesis · Launchers may coalesce intermediate states. Verify timing separately on each launcher.

### Course targets, widget feedback and Planner springs

Source review · History previously discarded labeled earned credits. Keep them when present and withhold estimated CGPA for incomplete history. Actual portal label placement still needs verification. Widget collection refreshes now use a native checked state and one removal notification. Cold caches and failed writes still need authoritative data.

Device observation · A temporary app on the Galaxy A52s rendered the Planner with synthetic rows and invoked the button semantics at 120 Hz. Across two ten-action samples all tasks changed lists correctly. Android FrameMetrics reported 17 of 1,121 and 12 of 1,138 frames exceeding their deadlines. This measures Planner content with an in-memory callback. It excludes live storage, the launcher and physical swipe input.

### 1.0.14 in-place attendance and privacy update

Source review · Academics passed the configured threshold to each course but its subtitle chose a fixed benchmark by attendance band. Use the course threshold for both the count and the label. Older targets below 50% now resolve to 50%. Dashboard uses the page transition state to avoid exposing Profile while opening Credits & GPA.

### 1.0.14 semester sync integration

Prior phone observations from the experimental handoff · One sequential refresh took 32.919 s and one paired refresh took 26.714 s for the same 25 academic document reads. Network variability limits the comparison. The three-request trial failed on adjacent weeks for an unconfirmed reason and remains retired.

Source review · Adopt the two-request ceiling for attendance and CIE, schedule landing pages and adjacent weeks. Keep pacing, verification, cooldown and sequential Exam History. The bridge differs from the verified paired APK only by allowing the three pairing flags without profiling. Room batches course snapshots and reloads changed courses within the import transaction. The merged build has no new device timing evidence.

### In-app refresh · 19 December 2026

Source review · The portal opens a new private Gecko session for each sync. Automatic sign-in can cover the browser, but manual verification, Gecko dialogs, cancellation, failures and unresolved semesters require interaction. Use the existing activity with a translucent refresh subclass after a successful import. Share only stage and cancellation with Dashboard. Restore the same window for prompts and keep the ordinary first-sync activity. A missing local handle defaults to full UI.

Design reference · The supplied recording shows dots clustered at 1 s, then separating as the text sharpens and dims through 2.5 s. The implementation uses one canvas and soft concentric highlights. Actual frame pacing and vibration strength need physical device measurements.

Phone observation · On the Galaxy A52s (Android 14), the original nearly empty test host was reported as black. The revised test used a populated synthetic Dashboard. A physical input event reached Academics while the pill was visible, manual verification restored the same portal window and closing it returned to the course. The pill now sits below the header. Three two-second samples on Home during the steady fetching animation measured 111.7, 119.8 and 120.3 fps from intended vsync timestamps before the final check icon refinement. These are window frame callbacks, not display presentation guarantees or live portal measurements.

Final 1.0.15 phone check · With the 64 dp pill and revised confirmation icon, the same two-second steady Home measurement was 118.4 fps. The synthetic success result dismissed and the navigation and manual verification test passed again. No real account, live sync, TalkBack session or physical haptic strength assessment was used.

Installation · The Galaxy A52s accepted the signed in-place update from v1.0.14 (44) to v1.0.15 (45). Android confirmed the installed version. No live sync was started.

### 1.0.15 · Sequential semester refresh

Participant report · A refresh stopped with a connection error. The portal was then unreachable in another browser too. The cause is unconfirmed. There is no evidence establishing a specific server rule or recovery time.

Decision · Restore one academic document request at a time for normal sync, including attendance, CIE, schedule pages and adjacent weeks. Keep the existing pauses and stop on network failures or redirects even for optional sections. Only explicit profiling can select paired reads. Keep login, cooldown, Room batching and in-app refresh unchanged.

### 1.0.15 · Theme-aware sync pill

Participant feedback and phone observation · The original fixed dark glass looked gray over light cards. Follow the dashboard theme with black content on light glass and white content on dark glass. Keep the 20% extra tint in dark mode only.

Reference recording · Six dots change size as they move and cluster briefly during a label transition. The implementation approximates the motion using a three-second orbit and a one-second opposing wave. Synthetic phone captures show the cluster and subsequent expansion in both themes.

Participant follow-up · Leave one of the six positions empty and fade the tail into the gap. Phone captures showed the gap moving in both themes.

Light mode glow · Phone captures showed a broad halo in the first pass. The final black halo uses a radius of 2.2 times the dot radius and a 0.62 opacity multiplier. The white dark-mode glow and success icon remain unchanged.

### Predictive Back and Planner gestures · 19 December 2026

Source review · The 2026.09.00 BOM resolves Material3 1.4.0. The local AAR contains the sheet dialog's progress, cancellation and dismissal callbacks and size-dependent scale calculations. [AndroidX release notes](https://developer.android.com/jetpack/androidx/releases/compose-material3) document support on Android 14 and later. Keep all nine Material sheet call sites on the framework path. The library controls their scale and return motion.

Decision · Opt in at the application level. Keep page motion local to each destination. Retain parent and child compositions during preview and defer navigation until exit completes. Protect Profile during its reveal, including behind Credits & GPA. Archive selection consumes Back before navigation. Leave the portal Activity's sign-in cancellation, browser history and save guards intact.

Source review · The edit callback waited for the return spring. Completion depended on a coroutine scoped to a row that can disappear on navigation. Start Edit on release. Arm completion synchronously and use one guard for animation completion, disposal and lifecycle stop. Finish an accepted Room update and reminder/widget reconciliation during Activity teardown. Room sets a target derived from the captured item and skips identical writes. This does not guarantee persistence if the process is killed before the transaction commits.

Owner decision · For v1.0.16, both predictive Back edges move the detail page right. Source review confirmed Dashboard and account pages share PageMotion. No gesture tests requested or run on hardware.

### DdddOCR crop confidence threshold · 19 December 2026

Synthetic benchmark · Evaluated wrapper consensus policies on 1,200 deterministic synthetic 5-character images (600 dev / 600 held-out test across eight conditions including border frames, tight edges, crossing lines, low contrast, alpha transparency, rotation, and confusable glyphs) using the unmodified bundled `common_old.onnx` and `common_int8.onnx` models. Dropping the uncropped `full` view (`tight`-crop 2-model agreement at `>= 0.95`) increased wrong acceptances from 40 to 68 (precision `95.68%` to `93.39%`). Keeping 4-of-4 (`full` + `tight`) consensus and lowering `MIN_CROP_CONFIDENCE` from `0.95` to `0.90` increased exact solves from `885/1200` (`73.75%`) to `960/1200` (`80.00%`), reduced abstentions from `275` to `198`, and raised accepted precision on both splits (`95.13%` to `95.34%` dev; `96.25%` to `96.30%` held-out test; `95.68%` to `95.81%` overall; `0.85` matched `0.90`).

Offline emulator observation · On the user-supplied 112-file local PNG evaluation set run inside an isolated, temporary offline `Pixel_6` ARM64 emulator probe (no images viewed or retained, probe uninstalled and deleted afterward), `0.95` scored `96` exact / `1` wrong / `15` abstained (`98.97%` accepted precision) and `0.90` scored `99` exact / `1` wrong / `12` abstained (`99.00%` accepted precision). In comparison, RapidOCR 1.4.4 `ch_PP-OCRv4` on macOS reached at most `89/112` (`79.46%`) with `12` wrong without a confidence gate and `28–34/112` at `>= 0.95`. Both bundled DdddOCR files are inference-only quantized ONNX graphs (`onnx.quantize` / `torch-jit-export`) and were not fine-tuned.

Decision · Keep the bundled DdddOCR models and 4-of-4 (`full` + `tight`) dual-model/dual-view consensus unchanged, and promote `MIN_CROP_CONFIDENCE = 0.90` to `main`. Live portal confirmation remains pending.

### 1.0.17 · Browser fallback

Source review · The portal maps several HTTPS failures to the same security error. Offer the existing default-browser launcher from that error screen using only the fixed official HTTPS URL. Leave certificate checks enabled and keep browser cookies and credentials separate from in-app sync. No browser activity imports records into Room.

### Academic screen forecast entry

Decision · Move the existing Credits & GPA route to the top of Academics Marks. Use static blue glass styling for the entry and separate neutral cards for the attendance courses. Profile retains the published GPA records and their existing privacy controls.

Participant report · An open subject detail remained selected after switching away from Academics and returning. Source review found the tab switch cleared the selection only during an active Back transition. Clear academic detail selections whenever the user leaves Academics and retain the selected Courses or Marks section.

Participant preference · Place Credits & GPA immediately below the Marks chart and reduce its minimum height to 96 dp, with flexible text wrapping.

### 1.0.18 · Accessibility and Quick Tour

Source review · Home calendar cells exposed duplicate selection text. Academics chart scales exposed bare tick values, and marks estimate fields repeated a generic label. Use the calendar's selected state, expose the chart's named subject values, and label each estimate with its component. Keep the inline Show math control and the course-specific calculation rules.

Product decision · Offer the tour once per fresh onboarding journey, including sign-in after explicit sign-out. Only the fresh onboarding screen arms it. Wait for a successful import, the matching semester and resumed Home. Consume at presentation and keep Settings replay independent. Existing sessions and login edits start no journey.

Source review · Marks previously offered presets and a numeric field. The slider shares that target input. The three demonstrations use fictional course values in the regular screens. Planner uses a temporary row with no commit path. The dialog clips its scrim around measured screen coordinates and places a translucent monochrome card in the larger free space.

Design references · [Apple HIG Motion](https://developer.apple.com/design/human-interface-guidelines/motion) and [WWDC23 Animate with springs](https://developer.apple.com/videos/play/wwdc2023/10158/) informed the brief one-shot examples, static cues and low-bounce Planner return. Motion uses existing Compose APIs.

Device observation · The first dark card blended into black content on the Galaxy A52s. Reusing the dock’s NavigationGlass renderer, 30 dp corners and reflective rim with a 50% monochrome tint made the boundary visible while leaving underlying calendar dates softly visible. The preview row now suppresses the competing empty-agenda message.

### 1.0.18 · Tour navigation follow-up

Participant feedback · A temporary Skip-only pill was visible between steps. Planner should wait for Next after each cue, including after the single swipe example. The first Academics tab now reads Attendance.

Source review · The overlay now measures and places a guide only when its target is ready. The Academics overview shows a press on the example attendance or marks row, or the GPA entry, before opening the demo. Settings retains its scroll position across the two tools and uses the actual modal sheets with the guide above them. The widget preview remains timed when motion is enabled and touch exploration is off.

### 1.0.18 · Credits & GPA light theme

Participant report · Blue light extended below the card. Source review found an explicit 12 dp accent-colored shadow in both themes. Light mode now has zero external elevation on this card. The dark shadow, border and interior highlights remain unchanged.

### 1.0.19 local follow-ups · 20 December 2026

**Documentation review.** No independently documented approval was found for a verification-preserving automatic refresh on foreground entry. The initial follow-up therefore left sync student-initiated.

**Device observation.** On a Samsung SM-A528B running Android 14, 11 synthetic instrumentation tests passed across Quick Tour, Credits & GPA, Marks and Courses in a separate debug package without Internet permission. This run did not exercise live refresh or open GitHub.

**Owner decision.** The owner subsequently superseded the earlier restriction and requested foreground use of the existing Sync action in two daily windows beginning at midnight and noon IST. The existing verification and cooldown still apply. A successful manual sync satisfies the window. A separate per-account DataStore marker consumes the automatic attempt before dispatch, including failure or interruption. This change does not establish institutional approval.

**Offline and device evidence.** Five fake-clock tests with temporary DataStore files passed, including simultaneous opens and reopening after interruption. The SM-A528B accepted the signed local 1.0.19 update from `app/build/outputs/apk/release/app-release.apk` in place. Installed SHA-256 matched `8f71c516dc27ed65710588800551f75b7240907a718698d3af0e2785d6b0dace`. The archived verified build remains separate. No live foreground sync was exercised.

### Marks calculator preferences · 1.0.19 local update

**Decision.** A published T3 zero alone cannot establish whether the course uses T3. Automatic uses three tests when a supported course reports a positive T3 score, a positive maximum or a class average. Otherwise it uses two where applicable. This is a calculator default, not a conclusion about the course. Published zeros remain visible. Profile overrides apply only to supported methods. Lab totals still use their component maxima internally.

**Device observation.** The SM-A528B passed the isolated offline Marks test with synthetic courses. Best 2 of 3 persisted through an activity and database reopen, the published 0/30 remained visible, and the lab retained its 31/40 total without a Sum option.

### Per-course methods · local 1.0.19

**Decision and device observation.** A calculator method selected explicitly stays with the profile, semester and course until Reset restores the current Profile preference. The isolated SM-A528B test used two synthetic courses and verified independent selections after reopening, a changed Profile preference and resetting one course without losing the other selection.

**Participant report.** The owner reported that portal advisors permitted syncing despite an expired or invalid certificate. The certificate condition was not independently checked. The app still requires valid server authentication before sync.

### Source licensing · 1.0.20

**Owner decision.** Adopt PolyForm Strict 1.0.0 and grant students permission to build an APK from the unmodified source for their own noncommercial use. The [license](LICENSE.md) contains the official text and the [README](README.md#license) records the additional permission.

### 1.0.21 · Semester sync

**Participant report.** The owner estimated about 34 seconds for the earlier sequential sync. Early paired tests also included a login failure before academic reads started and a manual verification fallback. The cause of the failure was not established.

**Device observation.** On a Galaxy A52s, two runs with a 400 ms pause between groups and a four-second secondary delay took 24.678 s and 23.988 s. With a three-second delay the two runs took 23.916 s and 23.082 s. Both completed on the first attempt. Portal response times varied. These measurements come from the instrumented test builds and cannot predict performance for every student.

**Decision.** Keep the three-second delay, bounded paired reads, runtime warm-up and five-minute cooldown. Remove experimental timing and failure logs from the release. The browser still starts each sync with a fresh private session. Retain manual verification and stop on denial or connection failure.

### Local app updater · 1.0.22

**Device observation.** An isolated API 37 emulator using the new updater with a temporary older debug version detected, downloaded and verified the public v1.0.21 APK. Android resolved the installer intent. The final user confirmation was not exercised. A separate USB upgrade on the Galaxy A52s installed the signed local 1.0.22 APK with a matching checksum.

### Planner lock recovery · audit #2

**Source review before patch.** Both encrypted login decryption and identity derivation require an unlocked device. A read exception was collapsed to null by verifiedAccount. Dashboard reload distinguishes loadError, but the alarm and resume reconciliation paths independently read credentials. A DataStore IOException also became empty preferences. Both paths fed the signed-out branch, cancelling visible notifications and the single alarm and removing armed, delivered, count and trigger keys. The per-account opt-in itself survived. A later read cannot arm past entries. Room exceptions instead aborted the operation, leaving a consumed alarm without a retry. A post could also precede a failed tracking write. No device reproduction claimed.

**Decision.** Gate reads and completion on explicit account availability. Defer private delivery and preserve tracking on uncertainty. Use a temporary unlock listener plus bounded, non-waking system alarms independent of the process. Keep the 24-hour window and rebuild from current offline data on every attempt.

**Lifecycle review.** Dashboard startup, resume, login, semester selection, backup import, manual edits, widget completion, permission changes and system broadcasts converge on the same reminder manager. Backups merge planner rows and exclude reminder settings. Untimed, completed, removed, rescheduled and portal items cannot qualify under an old token. A title or course edit keeps the token. Disabled reminders clear tracking. Denied app, runtime or channel permission removes arming while retaining valid delivery history. Returning permission schedules eligible future items. A successful absent login or confirmed mismatch clears obsolete reminders. Missing selection, an exception or a locked device cannot authorize that cleanup. A recognized invalidated key or corrupt authentication tag stops retries and leaves account recovery to the dashboard.

**Platform evidence and limits.** The regular alarm remains an inexact RTC wakeup. A consumed broadcast pre-arms a separate [non-waking elapsed-time alarm](https://developer.android.com/reference/android/app/AlarmManager#ELAPSED_REALTIME). Consecutive retry delays are 1, 5, 15, 60, 180, 360, 360 and 458 minutes (23 h 59 min nominal total). New system events and later scheduled reminders can start a new sequence. The nearest future armed occurrence can be recovered from persisted tokens without reading titles. The receiver uses an eight-second deadline under the [broadcast execution guidance](https://developer.android.com/develop/background-work/background-tasks/broadcasts). A blocked OS call may outlive cancellation. No retry sleeps under a mutex.

[Doze](https://developer.android.com/training/monitoring-device-state/doze-standby), standby, battery policies and OEM restrictions can delay delivery beyond the 24-hour cutoff. The listener disappears with the process. PendingIntent alarms can restart it. [Reboot removes alarms](https://developer.android.com/develop/background-work/services/alarms), so normal BOOT_COMPLETED reconciles after [first unlock](https://developer.android.com/privacy-and-security/direct-boot). Package replacement, date, timezone and clock changes reread current state. [Force-stop](https://developer.android.com/about/versions/15/behavior-changes-all) can suppress background delivery and cancel pending intents. Expect recovery on next launch. No timing guarantee applies to a stopped or restricted app.

**Delivery boundary.** Android notification posting and DataStore are separate transactions. Commit each successful post before continuing. A stable tag, only-alert-once and comparison with visible content protect retries. If the process dies or a write fails just after posting and the notification disappears before the next read, a repeat remains possible. Exactly-once delivery across that boundary cannot be proven. If storage stays unreadable through retry exhaustion, another system event or a successful app resume is needed.

### DEF-REM-001 · unlock broadcast

**External emulator evidence.** Antigravity's disposable API 37.1 audit found that a locked alarm preserved tracking but the active Planner listener missed both SystemUI unlock broadcasts. The retry delivered later. The same registration flag appeared in widget and dashboard recovery. These two exposures were identified by source inspection.

**Decision.** Follow [Android broadcast guidance](https://developer.android.com/develop/background-work/background-tasks/broadcasts) for privileged senders with separate UIDs. Export only the three dynamic USER_PRESENT listeners. Preserve the private action receivers, account checks, lock checks and independent retry. A live process is necessary for this fast path.

### DEF-REM-001 retest and DEF-REM-002

**External evidence.** Antigravity observed immediate unlock recovery in all five non-cached API 37.1 trials after the listener correction. The cached process missed prompt delivery twice. A live process alone is insufficient. [Android 14 behaviour changes](https://developer.android.com/about/versions/14/behavior-changes-all) document queuing of context-registered broadcasts for cached apps. The observed time to caching is device-specific.

**Assessment.** Close the listener registration defect for this tested build. Keep cached recovery latency open for physical validation. The eight nominal retry delays total 23 h 59 min. A delayed final alarm can exceed the 24-hour delivery window. Simply shortening the late delays without extending the attempt budget also ends recovery earlier. No scheduling change made during evidence review.
