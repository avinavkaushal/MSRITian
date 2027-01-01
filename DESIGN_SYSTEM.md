# MSRITian design system

Use blue for active controls, focus and progress. Keep course data on neutral surfaces. Pair every attendance ring with text indicating whether the course meets its target. Preserve the distinction between zero, unavailable and pending marks.

## Colour

| Role | Light | Dark |
| --- | --- | --- |
| Background | #FCFCFC | #000000 |
| Surface, overlay, code | #FFFFFF | #111111 |
| Raised surface | #FCFCFC | #111111 |
| Text | #27272A | #F5F5F5 |
| Muted text | #71717B | #818181 |
| Divider | #E4E4E7 | #191919 |
| Input outline | #D4D4D8 | #1E1E1E |
| Subtle surface | #FAFAFA | #111111 |
| Highlight, message | #F4F4F5 | #141414 |
| Accent, action | #1B4ED8 | #346BF1 |
| Error | #FB2C36 | #FB414A |
| Warning | #FE9A00 | #FE9A00 |

White labels on blue actions have contrast ratios of 6.71 to 1 in light mode and 4.65 to 1 in dark mode. Muted labels on the light background and dark surface reach 4.71 and 4.85 to 1 respectively. Use solid text for small critical information. Orange on white measures 2.13 to 1, so pair orange indicators with explicit text in the normal foreground colour.

## Shared glass header

Draw one row below the status inset. The dashboard records the scrolling page in a graphics layer and draws the header as its sibling. Keep both lenses and text out of the recorded content. Reserve matching space on both sides of the centre, including when a button is absent or Done needs extra width. Anchor the 48 dp actions inside the safe horizontal insets. Leave unavailable slots empty.

| Destination | Leading | Centre | Trailing |
|---|---|---|---|
| Home | | Home after the greeting exits | Sync |
| Academics, including Resources | | Academics | Sync |
| Planner To-do | Archive | Planner | Reminder switch |
| Planner Week | | Planner | |
| Profile | | Profile | Settings |
| Course or marks detail | Back | Course name | View syllabus when available |
| Archive | Back | Archive | |
| Favourites | Back | Favourites | Import PDF |
| Syllabus | Back | Syllabus | |
| Question papers | Back | Question papers | Refresh listings |
| Settings | Back | Settings | Theme shortcut |
| Credits & GPA | Back | Credits & GPA | |
| Archive or Favourites selection | Done | Count selected | |

Show the course name once in the Attendance and Marks detail header. Centre the course code under the title at rest and inside the glass pill while scrolling. Keep the course type and update date in the body. Align the first metadata row 16 dp below the Back button, as in Archive. The heading is one line with ellipsis and a full accessible label. Tap it to return the active scroll container to the top. Retain the 38 sp Home greeting. Segments and filters belong to scrolling content. Measure Attendance, Marks and Resources together and use the largest common size that fits. Question papers uses the same list for controls, results and empty searches. If a connection fails with no cached papers, show the library connection message and Retry. Keep cached papers searchable when a refresh fails. Keep selection and deletion actions at the bottom. Done exits selection without leaving the page.

Start the title as plain text. Drive scale from 0.92 to 1 and fade the glass with scroll distance. Keep the lens blur constant at a given size. Use header frost 1.78 and dock frost 1.0. Fade the Home greeting over the last 36 dp before it crosses the status inset. Use a 94% surface on API 30–32. Fade the theme background from 98% opacity to transparent 12 dp below the status inset. Preserve extra contrast behind the clock at large font scales. Never blur a rectangular strip across the status bar.

Use the page transition progress for both title baselines, side icons and scroll glass on detail entry, Back and predictive gestures. Separate the two labels by one scaled line and reverse the same animation on cancellation. When two different icons share one slot, fade out the outgoing glyph before revealing its replacement. Hide the Favourites import hint while sync owns the action. Keep actions and accessibility owned by the current page until navigation commits. Press feedback scales controls to 0.94. Snap when animations are disabled.

The search dock follows its detail page horizontally, including during a cancelled Back gesture. Reserve room for the offline warning and Retry below an empty paper search. On short screens the controls, results and warning scroll together. Keep the query and filter choices through configuration changes.

Show branch and semester only beside Change. In Syllabus and Question papers, centre the same context under the title inside the scrolling glass pill. Sync temporarily replaces both lines. On Home, reserve room at the end of the greeting for Sync. Keep 16 dp between the resting Archive action and the first card in normal and selection modes.

## Type and interaction

Home and Attendance use the month and year as the only calendar heading. In month view, center the month and both arrows across the card and align Today or Latest and Week to the right on the next row. Share the shortcut row, weekday labels, Week/Month toggle and a 300 ms height transition aligned to the selected week. Default to week, snap with motion off, and keep monthly attendance totals explicitly labelled in week view. Place week arrows beside the date range below the Attendance grid and month arrows beside the heading. Left advances and right goes back. Keep gestures inside the date grid and preserve day taps and vertical scrolling.

Anchor tour highlights to the actual header, page or sheet control. Show a brief Archive glow and scale pulse on confirmed completion, preserving the polite announcement with motion off. Center an empty Favourites group between the header and dock independently of Undo. PDF selection status has its own bordered panel, a 15 sp message, then Dismiss and the available action.

Use AppFilterChip for filters and individual options. Give each pill a 38 dp minimum face, 48 dp touch target, 16 dp side padding and an 8 dp gap. Wrap rows and labels as needed. Animate control to accentContainer and textPrimary to onAccentContainer over 150 ms when motion is enabled. Leave CIE target presets and existing segmented duration controls segmented.

Use a 320 dp maximum alert panel with 24 dp minimum side margins, 34 dp corners and a thin light rim. Set Inter titles at 18 sp semibold and messages at 15 sp. Neutral action pills have a 48 dp minimum height and a 10 dp gap. Place Cancel before the action and stack long labels. Use error ink for destructive actions. Keep scrollable reports bounded and actions reachable.

Bundle [Inter](https://github.com/google/fonts/tree/main/ofl/inter) with its SIL Open Font License. Use a compact centred screen heading and one variable sans family for forms, academic figures, navigation and controls. Preserve Android font scaling and flexible row heights. [Apple’s San Francisco license](https://developer.apple.com/fonts/) restricts embedding on Android.

Use grouped surfaces, short headings and rounded actions with at least 48 dp touch targets. Give immediate pressed feedback and keep the primary action visually distinct. The inset tab bar follows system insets. Keep the last content row reachable above the dock and the keyboard. Use the header Sync semester button for manual sync. Pulling down in Academics only scrolls.

Use the same segmented control for Academics, Planner, paper scope, appearance, CIE presets, timetable durations and PDF navigation. Keep each control in its existing layout. Page selectors scroll with the content. Use a 40 dp capsule with a 3 dp inset inside a minimum 48 dp touch row. The solid thumb uses the dock springs and its label lens during interaction. Commit a drag once on release. Custom values outside the presets have no resting thumb. Keep a distinct track in dark sheets and preserve tab and radio semantics.

Semester sync uses two clockwise arrows on Home and Academics. A single arrow refreshes the paper catalogue. The outlined Settings crescent opens toward two stars in the upper left. Keep the shortcut live above the theme wipe so the morph is visible in both directions.

The native app controls the frame around the private browser. The official portal controls its own sign-in page and verification UI.

### Floating navigation · 0.14.0

Keep the page behind the dock live. Draw the page layer into the bar's local bounds, soften it with a 1.65 dp blur, then apply a curved refraction profile along the rim. The surface tint varies from 15% near the bevel to 46% in the center. Tab icons, labels, focus, selection and touch handling sit above this effect. The lens is static and follows content directly. Do not animate a separate copy of the page.

### Dashboard hierarchy · 0.14.1

Lead Home with Welcome back and the synced first name when available. Keep semester information in Profile. Use one percentage and one short next step per course. Leave chart details hidden until selection. Place the Planner bell opposite Archive and give the bell a distinct off state, an accessible name and a touch target of at least 48 dp.

### Home timetable card · 1.0.13

Keep the timetable in its own grouped card below the calendar. The header holds the title, the selected date and previous and next day arrows with 48 dp touch targets. Each class shows its start time above its end time on the left, then the course name and a muted batch and room line. Mark the class in progress with a thin accent bar, an accent start time and the text In progress. Dim finished classes. Use hairline dividers that start at the course text. Home does not repeat course attendance warnings, because Academics owns them.

## To-do and Archive motion

Keep a 48 dp touch target around the visible ring. Use one secondary haptic. The ring pops and fills with a spring (damping ratio 0.55, stiffness 300). Begin the exit after 180 ms while the title strike is visible. Swipe right to complete or left in Archive to restore. Use a 0.85 damping ratio and 200 stiffness for the slide and collapse. Start collapsing the row and its gap 120 ms into the exit. Fade over the last 40% of travel. A widget checkbox checks and dims its row locally until removal.

Long-press or use Select to enter Archive selection. Announce the count and checkbox states. Use a 2 dp accent border, light accent-container tint and filled selection circle. Transition selection over 150 ms and bring in the glass controls over 220 ms. Stagger confirmed removals by 40 ms through the sixth row. When system animation is disabled, snap directly to the result and preserve haptics, confirmations and announcements.

## Forecast and attendance controls

Use the shared glass slider with a 48 dp touch area, a transparent pill thumb with a contrasting glass rim and a continuous rounded track. Show the current value outside the track. Give every course its own expanded card and retain its SEE target or manual grade. Show an unavailable CGPA when prior credits are incomplete.

Use the Profile target (50–100%, default 85%) for both attendance recovery and absence allowances. The separate 75% benchmark filter retains its fixed meaning.

## In-app sync

Keep one centre pill across navigation. Replace the heading with the current stage, including when Home still shows the greeting. Spring the width with damping ratio 0.8 and stiffness 380. Fade and blur the changing text while preserving the dot orbit and check animation. Rotate and fade the right action into Cancel sync even when the usual slot is empty. Disable and dim it while saving and during the 900 ms Updated interval. Restore the current page action when the status clears.

Announce status changes through a polite live region. Only Cancel sync cancels a cancellable read. Back handles selection and page navigation. Preserve the portal recovery and input flow. With animations disabled show static dots and the check immediately. Keep the completion feedback and interval.
