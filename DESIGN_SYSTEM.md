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
