---
name: Daily Reminders
description: A painted day above a timeline that stays in place as reminders are completed.
colors:
  primary: "#A43A21"
  primary-container: "#F7E3DB"
  secondary: "#663D9A"
  secondary-container: "#EDE3EA"
  success: "#096957"
  rose: "#A83A68"
  contrast: "#285F99"
  canvas: "#FFF8F3"
  ink: "#30243D"
  muted: "#54495E"
  panel: "#FFFFFF"
  divider: "#D6CED0"
  night-primary: "#FFB98B"
  night-primary-container: "#302B3A"
  night-secondary: "#C9AEFF"
  night-secondary-container: "#2A2847"
  night-success: "#79E2C3"
  night-rose: "#FF9DB9"
  night-contrast: "#88CCFF"
  night-canvas: "#111329"
  night-ink: "#FAF8FF"
  night-muted: "#B0B0BE"
  night-panel: "#1D1F35"
  night-divider: "#393C51"
  pure-black: "#000000"
typography:
  displayLarge: {fontFamily: Outfit, fontSize: 56px, lineHeight: 64px, fontWeight: 600, letterSpacing: -1.5px}
  displayMedium: {fontFamily: Outfit, fontSize: 46px, lineHeight: 54px, fontWeight: 600, letterSpacing: -1.2px}
  displaySmall: {fontFamily: Outfit, fontSize: 36px, lineHeight: 44px, fontWeight: 600, letterSpacing: -0.8px}
  headlineLarge: {fontFamily: Outfit, fontSize: 40px, lineHeight: 48px, fontWeight: 600, letterSpacing: -1px}
  headlineMedium: {fontFamily: Outfit, fontSize: 30px, lineHeight: 36px, fontWeight: 600, letterSpacing: -0.6px}
  headlineSmall: {fontFamily: Outfit, fontSize: 24px, lineHeight: 30px, fontWeight: 600, letterSpacing: -0.4px}
  titleLarge: {fontFamily: Outfit, fontSize: 22px, lineHeight: 28px, fontWeight: 600, letterSpacing: -0.3px}
  titleMedium: {fontFamily: Outfit, fontSize: 16px, lineHeight: 22px, fontWeight: 600}
  titleSmall: {fontFamily: Outfit, fontSize: 14px, lineHeight: 20px, fontWeight: 600}
  bodyLarge: {fontFamily: Outfit, fontSize: 16px, lineHeight: 24px, fontWeight: 400}
  bodyMedium: {fontFamily: Outfit, fontSize: 14px, lineHeight: 20px, fontWeight: 400}
  bodySmall: {fontFamily: Outfit, fontSize: 13px, lineHeight: 18px, fontWeight: 400}
  labelLarge: {fontFamily: Outfit, fontSize: 15px, lineHeight: 20px, fontWeight: 500}
  labelMedium: {fontFamily: Outfit, fontSize: 13px, lineHeight: 18px, fontWeight: 500}
  labelSmall: {fontFamily: Outfit, fontSize: 11px, lineHeight: 16px, fontWeight: 500, letterSpacing: 0.2px}
  editorTitle: {fontFamily: Outfit, fontSize: 26px, lineHeight: 34px, fontWeight: 600}
rounded:
  extraSmall: 8px
  small: 12px
  medium: 16px
  action: 18px
  large: 22px
  extraLarge: 28px
spacing:
  tight: 4px
  related: 8px
  row: 12px
  editor: 16px
  panel: 18px
  screen: 24px
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.panel}"
    typography: "{typography.labelLarge}"
    rounded: "{rounded.action}"
    height: 54px
  button-snooze:
    backgroundColor: "{colors.night-primary-container}"
    textColor: "{colors.night-primary}"
    typography: "{typography.labelLarge}"
    rounded: "{rounded.medium}"
    height: 48px
  button-text:
    textColor: "{colors.night-primary}"
    typography: "{typography.labelLarge}"
    height: 48px
  button-add:
    backgroundColor: "{colors.night-primary}"
    textColor: "{colors.night-canvas}"
    rounded: "{rounded.action}"
    size: 54px
  editor-title:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.ink}"
    typography: "{typography.editorTitle}"
    rounded: "{rounded.medium}"
  dock:
    backgroundColor: "{colors.night-panel}"
    textColor: "{colors.night-muted}"
    typography: "{typography.labelMedium}"
    height: 79px
  day-type:
    backgroundColor: "{colors.night-secondary-container}"
    textColor: "{colors.night-secondary}"
    typography: "{typography.labelLarge}"
    padding: 6px 14px
  panel:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.ink}"
    rounded: "{rounded.large}"
  agenda-row:
    backgroundColor: "{colors.night-canvas}"
    textColor: "{colors.night-ink}"
    typography: "{typography.titleMedium}"
    height: 82px
  day-meter:
    textColor: "{colors.night-ink}"
    typography: "{typography.labelLarge}"
    height: 48px
---

# Design System: Daily Reminders

## Overview

**Creative North Star: "A day is a place you return to."**

The painted scene changes as you complete reminders. The timeline stays put so you can see what comes next. The date, count and actions stay readable while the artwork loads.

Use the same type, colors and symbols in details, settings and alarms. Give the controls room first. The scene can shrink or disappear on a short screen.

**Key Characteristics:**

- A day and night illustration for each theme.
- Aligned times, linked symbols and a separate completion control.
- A visible way back after completing a reminder or changing dates.

## Colors

The tokens show Rooftops in Light and Dark. Choose Rooftops, Christmas, Lagoon or Blossom independently of Follow system, Light, Dark or Pure black. Use `AgendaTheme` and `MaterialTheme.colorScheme` for controls. [Adding a theme](docs/themes.md) is the canonical recipe for palettes, artwork, widget colors and notification accents. The [design panel](.impeccable/design.json) illustrates the controls and includes interpolated swatches for reference.

- **Primary** switches from brick to apricot for main actions, selected destinations and the daily meter.
- **Secondary** switches from violet to lilac for day type and reading. Rose and blue distinguish reminder symbols.
- **Success** maps to Material tertiary. Deep green or mint marks completed items and full days in History.
- **Neutrals** pair plum ink with warm paper by day and pale text with deep blue by night. Pure black changes the base to black and keeps separate night panels.

**The Completion Rule.** Pair the success color with a check and an outcome label. A symbol's tint alone carries no status.

## Typography

Use bundled Outfit for the Compose interface. In the portable tokens, read type dimensions as sp and layout dimensions as dp. The px previews assume mdpi and default text size. Heights are minimums for text controls.

- Use `displayMedium` for Today and `headlineMedium` for longer headings or tight space. Reminders and History use a 37 sp masthead at regular scale.
- Use `titleLarge` for sections and `titleMedium` for reminder names. Pair `bodySmall` status text with `labelLarge` actions. Keep time and period together in the accessible name.
- Use tabular figures for the ringing time. Reader text adjusts from 18 to 30 sp with 1.45× line spacing.

## Layout

- **Phone.** Start Today with a full-width 16∶9 scene, at least 180 dp tall. Inset the timeline 21 dp at the start and 18 dp at the end. Give times at least 52 dp and widen the column as the text grows. Put Anytime in its own group.
- **Large text.** Below 312 dp of row space or at 135% text and above, move the time below the title and hide the linked symbols. Let the week scroll horizontally. Keep touch targets at least 48 dp.
- **Larger windows.** Use a rail from 600 × 500 dp when space permits. After navigation, center a single column up to 680 dp wide. Split Today at 960 dp of available width, or from 708 dp when wider than tall. Let the overview and agenda scroll independently at 44% and 56% of the split, within 1140 dp.

## Elevation & Depth

Keep the timeline flat. Group related settings and saved schedules on `surfaceContainerLow` with inset dividers. Use the inverse surface for the Undo snackbar. Fade the lower fifth of the illustration into the canvas and shade behind the text. Mirror the scene for right-to-left layouts. See [artwork and licenses](docs/artwork.md).

## Shapes

Use medium corners for fields, action corners for Add, Save and Done, and large corners for grouped panels. Center line icons in 42 dp tinted circles along a 1.5 dp connector. A 48 dp target surrounds the small completion mark.

## Components

- **Today.** Tap the date to choose a day. Tap the scene or count to show the local week. Show one segment per reminder through 14, then a continuous bar. Count Done and Done late together and report skips separately. Offer Back to today on other dates.
- **Completion.** Open details from the row. Tap the trailing circle or swipe toward the end to complete an eligible routine today. Offer Undo above navigation and on the completed row. Animate the check and text over 210 ms, the meter over 460 ms and the scene over 600 ms. A brief effect on progress or replay ends after 1500 ms.
- **Navigation.** Label Today, Reminders and History. Move Add into the rail on larger windows. When Add is absent, share the dock among the tabs. Fade and slide between destinations. Keep input available and respect Android's animation scale.
- **Quick add and editor.** Offer editable samples on first use. Keep the draft's date, time and title together. More options carries them into the editor. Cancel leaves the schedule unchanged. Group repeat, alert and duration with time. Keep calendar sharing separate and Save clear of the keyboard and gesture bar.
- **Reading.** Give each passage a multiline field and show the round count. After the final round, offer Mark done separately from saving reading progress.
- **Details.** Keep checklist steps and completion near the top of the sheet. Put moving, skipping and adding a single occurrence under This occurrence. Keep these actions separate from editing the schedule.
- **Reminders.** Keep search, filters and count beside the list. Use the options menu for import, reordering and samples. Confirm archive and deletion.
- **History.** Open on Activity. Slide the indicator as the selected tab changes. Week ends on the selected date. Each day opens its records. Switch chart columns to labeled rows before targets shrink. Journal has its own search and date filter. Export through Android's document picker.
- **Settings.** Preview Appearance with today's counts and mark each selection with a check. Group Alerts & sounds, Schedule & calendar and Data & backup. Keep Android access and diagnostics with alert settings.
- **Home screen widget.** Use the same counts, symbols and colors as Today. Reserve space for the Add button and show the next reminder before the overflow count. Fall back to the summary when a row cannot fit. Android 8 launchers use system text weights.
- **Alarm.** Keep the time, name and available Done and Snooze actions prominent. The illustration stays still. Slide to stop silences the alarm and leaves the reminder pending. Support the accessibility action, Enter and Space.

## Do's and Don'ts

### Do

- Do announce one progress summary, preserve the full date and keep decorative art out of accessibility focus.
- Do check six reminders at 411 × 891 dp and 200% text at 320 × 560 dp. Exercise completion, Undo, cancel, Back, schedule editing and activity recreation.
- Do check the signing certificate against the previous release before sideloading an update.

### Don't

- Don't reorder completed rows or hide important actions behind gestures.
- Don't log completion when someone snoozes, stops an alarm or finishes a reading round.
- Don't depend on animation, color or an illustration to communicate a state.
