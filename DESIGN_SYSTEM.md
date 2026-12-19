# MSRITian design system

The semester notebook is the main visual landmark. Use blue for the cover, active controls, focus and progress. Keep course data on neutral surfaces. Pair every attendance ring with text indicating whether the course meets its target. Preserve the distinction between zero, unavailable and pending marks.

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

## Type and interaction

Bundle [Inter](https://github.com/google/fonts/tree/main/ofl/inter) with its SIL Open Font License. Use a large, bold leading title and one variable sans family for forms, academic figures, navigation and controls. Preserve Android font scaling and flexible row heights. [Apple’s San Francisco license](https://developer.apple.com/fonts/) restricts embedding on Android.

Use grouped surfaces, short headings and rounded actions with at least 48 dp touch targets. Give immediate pressed feedback and keep the primary action visually distinct. The inset tab bar follows system insets. Keep the last content row reachable above the dock and the keyboard. Pulling down starts one foreground sync. Keep a visible alternative for people who cannot use the gesture.

The native app controls the frame around the private browser. The official portal controls its own sign-in page and verification UI.

### Floating navigation · 0.14.0

Keep the page behind the dock live. Draw the page layer into the bar's local bounds, soften it with a 1.65 dp blur, then apply a curved refraction profile along the rim. The surface tint varies from 15% near the bevel to 46% in the center. Tab icons, labels, focus, selection and touch handling sit above this effect. The lens is static and follows content directly. Do not animate a separate copy of the page.

### Dashboard hierarchy · 0.14.1

Lead Home with Welcome back and the synced first name when available. Keep semester information in Profile. Use one percentage and one short next step per course. Leave chart details hidden until selection. Pair the Planner bell with Add item and give the bell a distinct off state, an accessible name and a touch target of at least 48 dp.

### Home timetable card · 1.0.13

Keep the timetable in its own grouped card below the calendar. The header holds the title, the selected date and previous and next day arrows with 48 dp touch targets. Each class shows its start time above its end time on the left, then the course name and a muted batch and room line. Mark the class in progress with a thin accent bar, an accent start time and the text In progress. Dim finished classes. Use hairline dividers that start at the course text. Home does not repeat course attendance warnings, because Academics owns them.

## To-do and Archive motion

Keep a 48 dp touch target around the visible ring. Use one secondary haptic. The ring pops and fills with a spring (damping ratio 0.55, stiffness 300). Begin the exit after 180 ms while the title strike is visible. Swipe right to complete or left in Archive to restore. Use a 0.85 damping ratio and 200 stiffness for the slide and collapse. Start collapsing the row and its gap 120 ms into the exit. Fade over the last 40% of travel. A widget checkbox checks and dims its row locally until removal.

Long-press or use Select to enter Archive selection. Announce the count and checkbox states. Use a 2 dp accent border, light accent-container tint and filled selection circle. Transition selection over 150 ms and bring in the glass controls over 220 ms. Stagger confirmed removals by 40 ms through the sixth row. When system animation is disabled, snap directly to the result and preserve haptics, confirmations and announcements.

## Forecast and attendance controls

Use the shared glass slider with a 48 dp touch area, a transparent pill thumb with a contrasting glass rim and a continuous rounded track. Show the current value outside the track. Give every course its own expanded card and retain its SEE target or manual grade. Show an unavailable CGPA when prior credits are incomplete.

Use the Profile target (50–100%, default 85%) for both attendance recovery and absence allowances. The separate 75% benchmark filter retains its fixed meaning.

## In-app sync

Center the refresh pill 76 dp below the top safe inset, clear of the header controls. Match the navigation pill’s 64 dp minimum height and fit the width to a 30 dp dot ring and a single title-medium label. Keep the page interactive and sample its live layer through the navigation lens. Use a dark tint, a fine static highlight along the upper rim and a soft shadow in both themes. Give the leading white dot the largest radius and brightest soft halo. Taper both through each of the seven trailing dots. Move them together and apart around a rotating ring while the label gently pulses. Blur and fade between real stage labels as the pill changes width.

Use a polite live region. Back and the accessibility cancel action stop a cancellable read. Reveal the full portal for input or recovery. After the save succeeds, gather the dots into a softly lit white disc and trace a dark rounded check inside it, announce Updated, confirm once with strong touch feedback and dismiss after 900 ms. With animations disabled, show static dots and snap to each label and the final check. Preserve announcements, feedback and the completion interval.
